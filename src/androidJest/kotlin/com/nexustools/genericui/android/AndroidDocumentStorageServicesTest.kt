package com.nexustools.genericui.android

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.pm.ProviderInfo
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import com.nexustools.genericui.component.shell.Application
import com.nexustools.genericui.component.system.SystemTrayIcon
import com.nexustools.genericui.core.GenericUI
import com.nexustools.genericui.exception.SystemTrayUnsupportedException
import com.nexustools.knode.buffer.KNodeBuffer
import com.nexustools.knode.buffer.KNodeBufferEncoding
import com.nexustools.knode.jest.dsl.JestSuite
import com.nexustools.knode.jest.dsl.JestSuiteNode
import com.nexustools.knode.jest.dsl.expect
import com.nexustools.knode.jest.dsl.jestSuite
import com.nexustools.genericui.tests.android.AndroidHostTestKit
import java.io.File

private class TestSafDocumentProvider : ContentProvider() {
    val backingFiles = LinkedHashMap<String, File>()
    val mimeTypes = LinkedHashMap<String, String>()
    val treeChildrenRows = mutableListOf<Array<Any?>>()

    override fun onCreate(): Boolean = true

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?
    ): Cursor? {
        val uriStr = uri.toString()
        if (uriStr.endsWith("/children")) {
            val cols = arrayOf(
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_MIME_TYPE,
                DocumentsContract.Document.COLUMN_SIZE
            )
            return MatrixCursor(cols).apply {
                for (row in treeChildrenRows) {
                    addRow(row)
                }
            }
        }
        val docId = uri.lastPathSegment ?: "doc"
        val file = backingFiles[docId]
        val cols = arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)
        return MatrixCursor(cols).apply {
            if (file != null) {
                addRow(arrayOf<Any?>(docId, file.length()))
            } else {
                addRow(arrayOf<Any?>(docId, 0L))
            }
        }
    }

    override fun getType(uri: Uri): String? =
        mimeTypes[uri.lastPathSegment] ?: "application/octet-stream"

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor? {
        val docId = uri.lastPathSegment ?: return null
        val file = backingFiles[docId] ?: return null
        val pfdMode = when {
            mode.contains("wa") -> ParcelFileDescriptor.MODE_WRITE_ONLY or ParcelFileDescriptor.MODE_CREATE or ParcelFileDescriptor.MODE_APPEND
            mode.contains("wt") || mode.contains("w") -> ParcelFileDescriptor.MODE_WRITE_ONLY or ParcelFileDescriptor.MODE_CREATE or ParcelFileDescriptor.MODE_TRUNCATE
            else -> ParcelFileDescriptor.MODE_READ_ONLY
        }
        return ParcelFileDescriptor.open(file, pfdMode)
    }

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0
}

@JestSuite
val androidDocumentStorageServicesSuite: JestSuiteNode = jestSuite("AndroidDocumentStorageServicesTest") {
    lateinit var appContext: Context

    beforeEach {
        Application.current?.dispose()
        GenericUI.activeFactory = null
        appContext = AndroidHostTestKit.application()
        AndroidViewHandle.activeContext = appContext
        AndroidPreferenceStoreImpl.applicationContext = appContext
        AndroidFileBrowserDialogImpl.activeHostActivity = null
    }

    afterEach {
        Application.current?.dispose()
        GenericUI.activeFactory = null
        AndroidViewHandle.activeContext = null
        AndroidPreferenceStoreImpl.applicationContext = null
        AndroidFileBrowserDialogImpl.activeHostActivity = null
    }

    it("androidDocumentUriHelperReadsWritesStreamsAndListsTreeChildrenViaSaf") {
        // 1. Non-content URI fallback
        val localFile = AndroidDocumentUriHelper.createSelectedFile("/storage/emulated/0/notes.txt", isDirectory = false)
        expect(localFile.name).toEqual("notes.txt")
        expect(localFile.pathOrUri).toEqual("/storage/emulated/0/notes.txt")
        expect(localFile.isDirectory).toBe(false)

        // 2. content:// URI without context falls back cleanly and throws on write
        val missingCtxFile = AndroidDocumentUriHelper.createSelectedFile(
            uriString = "content://com.nexustools.missing/document/primary%3Adoc.bin",
            isDirectory = false,
            contextProvider = { null }
        )
        expect(missingCtxFile.name).toEqual("doc.bin")
        val emptyRead = missingCtxFile.readBytes()
        expect(emptyRead.size).toBe(0)
        val nullReadable = missingCtxFile.openReadable()
        expect(nullReadable).toBeNull()

        var writeWithoutCtxError: Throwable? = null
        try {
            missingCtxFile.writeBytes(byteArrayOf(1, 2))
        } catch (t: Throwable) {
            writeWithoutCtxError = t
        }
        expect(writeWithoutCtxError is IllegalStateException).toBe(true)

        var openWritableWithoutCtxError: Throwable? = null
        try {
            missingCtxFile.openWritable(append = false)
        } catch (t: Throwable) {
            openWritableWithoutCtxError = t
        }
        expect(openWritableWithoutCtxError is IllegalStateException).toBe(true)

        // 3. Register real Robolectric ContentProvider for SAF document & tree operations
        val authority = "com.nexustools.testdocs"
        val provider = TestSafDocumentProvider()
        val tempDir = File(appContext.cacheDir, "saf_test_${System.nanoTime()}").apply { mkdirs() }
        try {
            val docFile = File(tempDir, "payload.txt").apply {
                writeText("Initial SAF Content")
            }
            provider.backingFiles["payload.txt"] = docFile
            provider.mimeTypes["payload.txt"] = "text/plain"
            provider.treeChildrenRows.add(
                arrayOf<Any?>(
                    "payload.txt",
                    "payload.txt",
                    "text/plain",
                    docFile.length()
                )
            )
            provider.treeChildrenRows.add(
                arrayOf<Any?>(
                    "subdir",
                    "Subfolder",
                    DocumentsContract.Document.MIME_TYPE_DIR,
                    0L
                )
            )

            val info = ProviderInfo().apply {
                this.authority = authority
                this.packageName = appContext.packageName
            }
            provider.attachInfo(appContext, info)
            AndroidHostTestKit.registerContentProvider(authority, provider)

            val docUri = DocumentsContract.buildDocumentUri(authority, "payload.txt")
            val safSelected = AndroidDocumentUriHelper.createSelectedFile(
                uriString = docUri.toString(),
                isDirectory = false,
                contextProvider = { appContext }
            )
            expect(safSelected.name).toEqual("payload.txt")
            expect(safSelected.mimeType).toEqual("text/plain")
            expect(safSelected.sizeBytes).toEqual(docFile.length())

            val readBytes = safSelected.readBytes()
            expect(readBytes.decodeToString()).toEqual("Initial SAF Content")

            safSelected.writeBytes("Updated SAF".encodeToByteArray())
            expect(docFile.readText()).toEqual("Updated SAF")

            // Open readable KNode stream and readAll
            val readable = safSelected.openReadable()
            expect(readable).toBeNotNull()
            if (readable != null) {
                val streamed = readable.readAll().await().toString(KNodeBufferEncoding.UTF8)
                expect(streamed).toEqual("Updated SAF")
                readable.close().await()
            }

            // Open writable KNode stream with append = true and verify appended content
            val writable = safSelected.openWritable(append = true)
            writable.write(KNodeBuffer.from("+Appended"))
            writable.end().await()
            writable.close().await()
            expect(docFile.readText()).toEqual("Updated SAF+Appended")

            // Tree directory listing
            val treeUri = DocumentsContract.buildTreeDocumentUri(authority, "root")
            val treeDir = AndroidDocumentUriHelper.createSelectedFile(
                uriString = treeUri.toString(),
                isDirectory = true,
                contextProvider = { appContext }
            )
            expect(treeDir.isDirectory).toBe(true)
            val children = treeDir.listChildren()
            expect(children.size).toBe(2)
            expect(children[0].name).toEqual("payload.txt")
            expect(children[0].isDirectory).toBe(false)
            expect(children[1].isDirectory).toBe(true)
        } finally {
            tempDir.deleteRecursively()
        }
    }

    it("androidUserDirectoryNativeImplSupportsFilesystemAndInMemoryModesAndDispose") {
        // 1. Filesystem config & cache directories backed by Robolectric Context
        val configDir = AndroidUserDirectoryNativeImpl(
            appName = "Test:App/Name",
            subdirectory = "/prefs/v1/",
            isCache = false,
            context = appContext
        )
        expect(configDir.usesFileSystemBasePath).toBe(true)
        expect(configDir.ensureDirectoryExists()).toBe(true)
        expect(configDir.writeBytes("settings.json", "{\"theme\":\"dark\"}".encodeToByteArray())).toBe(true)
        expect(configDir.exists("settings.json")).toBe(true)
        expect(configDir.fileSize("settings.json")).toBeGreaterThan(0L)
        expect(configDir.readBytes("settings.json")?.decodeToString()).toEqual("{\"theme\":\"dark\"}")
        expect(configDir.readBytes("missing.json")).toBeNull()
        expect(configDir.listFiles()).toEqual(listOf("settings.json"))
        expect(configDir.totalByteSize()).toEqual(configDir.fileSize("settings.json"))
        expect(configDir.resolveFilePath("settings.json").endsWith("settings.json")).toBe(true)
        expect(configDir.delete("settings.json")).toBe(true)
        expect(configDir.delete("settings.json")).toBe(false)
        expect(configDir.exists("settings.json")).toBe(false)

        configDir.writeBytes("a.bin", byteArrayOf(1, 2, 3))
        configDir.writeBytes("b.bin", byteArrayOf(4, 5))
        expect(configDir.clearAll()).toEqual(2)
        expect(configDir.listFiles().isEmpty()).toBe(true)
        configDir.dispose()
        expect(configDir.isDisposed).toBe(true)
        expect(configDir.ensureDirectoryExists()).toBe(false)
        expect(configDir.writeBytes("c.bin", byteArrayOf(1))).toBe(false)
        expect(configDir.readBytes("c.bin")).toBeNull()
        expect(configDir.exists("c.bin")).toBe(false)
        expect(configDir.fileSize("c.bin")).toBe(0L)
        expect(configDir.delete("c.bin")).toBe(false)
        expect(configDir.listFiles().isEmpty()).toBe(true)
        expect(configDir.clearAll()).toBe(0)
        expect(configDir.totalByteSize()).toBe(0L)

        // 2. Cache directory with Robolectric Context
        val cacheDir = AndroidUserDirectoryNativeImpl(
            appName = "TestApp",
            subdirectory = "thumbs",
            isCache = true,
            context = appContext
        )
        expect(cacheDir.usesFileSystemBasePath).toBe(true)
        expect(cacheDir.writeBytes("thumb.png", byteArrayOf(9, 8, 7, 6))).toBe(true)
        expect(cacheDir.clearAll()).toEqual(1)
        cacheDir.dispose()

        // 3. Null context in-memory fallback (both config and cache)
        val memDir = AndroidUserDirectoryNativeImpl(
            appName = "MemApp",
            subdirectory = "sub",
            isCache = true,
            context = null
        )
        expect(memDir.usesFileSystemBasePath).toBe(false)
        expect(memDir.directoryPath).toEqual("android-cache://MemApp/sub")
        expect(memDir.ensureDirectoryExists()).toBe(true)
        expect(memDir.resolveFilePath("k.txt")).toEqual("android-cache://MemApp/sub/k.txt")
        expect(memDir.writeBytes("k.txt", "abc".encodeToByteArray())).toBe(true)
        expect(memDir.exists("k.txt")).toBe(true)
        expect(memDir.fileSize("k.txt")).toEqual(3L)
        expect(memDir.totalByteSize()).toEqual(3L)
        expect(memDir.listFiles()).toEqual(listOf("k.txt"))
        expect(memDir.readBytes("k.txt")?.decodeToString()).toEqual("abc")
        expect(memDir.delete("k.txt")).toBe(true)
        expect(memDir.delete("k.txt")).toBe(false)
        memDir.writeBytes("m1", byteArrayOf(1))
        memDir.writeBytes("m2", byteArrayOf(2, 3))
        expect(memDir.clearAll()).toEqual(2)
        expect(memDir.totalByteSize()).toEqual(0L)
        memDir.dispose()
    }

    it("androidUiTimerImplSchedulesFiresCancelsIntervalsAndClearsOnMainLooper") {
        val timer = AndroidUiTimerImpl()

        var timeoutCount = 0
        val t1 = timer.setTimeout(50) { timeoutCount++ }
        expect(t1).toBeGreaterThan(0)
        expect(timer.isTimerActive(t1)).toBe(true)

        val cancelledTimeout = timer.setTimeout(50) { timeoutCount += 100 }
        timer.clearTimer(cancelledTimeout)
        expect(timer.isTimerActive(cancelledTimeout)).toBe(false)

        var intervalCount = 0
        val intervalId = timer.setInterval(40) { intervalCount++ }
        expect(intervalId).toBeGreaterThan(0)

        AndroidHostTestKit.idleLooperFor(Looper.getMainLooper(), 60L)
        expect(timeoutCount).toEqual(1)
        expect(timer.isTimerActive(t1)).toBe(false)
        expect(intervalCount).toEqual(1)

        AndroidHostTestKit.idleLooperFor(Looper.getMainLooper(), 80L)
        expect(intervalCount).toBeGreaterThanOrEqual(2)

        val countBeforeClear = intervalCount
        timer.clearAllTimers()
        AndroidHostTestKit.idleLooperFor(Looper.getMainLooper(), 120L)
        expect(intervalCount).toEqual(countBeforeClear)

        timer.dispose()
        expect(timer.isDisposed).toBe(true)
        expect(timer.setTimeout(10) {}).toEqual(-1)
        expect(timer.setInterval(10) {}).toEqual(-1)
    }

    it("androidSystemTrayAndSystemTrayIconFailFastWithSystemTrayUnsupportedException") {
        val factory = AndroidNativeFactory()
        expect(factory.supportsSystemTray).toBe(false)
        val tray = factory.createSystemTray()
        expect(tray is AndroidSystemTrayImpl).toBe(true)

        var iconErr: Throwable? = null
        try {
            tray.setOnTrayIconClicked { }
        } catch (t: Throwable) {
            iconErr = t
        }
        expect(iconErr is SystemTrayUnsupportedException).toBe(true)

        val trayIcon = SystemTrayIcon(iconPathOrUrl = "tray.png", tooltip = "App")
        var showErr: Throwable? = null
        try {
            trayIcon.attachTrayNativeImpl(factory)
        } catch (t: Throwable) {
            showErr = t
        }
        expect(showErr is SystemTrayUnsupportedException).toBe(true)
        trayIcon.dispose()
        tray.dispose()
        expect(tray.isDisposed).toBe(true)
    }
}
