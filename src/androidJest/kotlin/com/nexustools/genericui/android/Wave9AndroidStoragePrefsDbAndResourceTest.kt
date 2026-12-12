package com.nexustools.genericui.android

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ProviderInfo
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import com.nexustools.genericui.animation.Animator
import com.nexustools.genericui.component.shell.Application
import com.nexustools.genericui.core.GenericUI
import com.nexustools.genericui.core.NativeFactory
import com.nexustools.genericui.event.PointerDragManager
import com.nexustools.genericui.event.PopupMouseCaptureManager
import com.nexustools.genericui.resources.ResourceID
import com.nexustools.genericui.resources.ResourceType
import com.nexustools.genericui.util.db.DatabaseColumnSpec
import com.nexustools.genericui.util.db.DatabaseColumnType
import com.nexustools.genericui.util.db.DatabaseFilter
import com.nexustools.genericui.util.db.DatabaseQuery
import com.nexustools.genericui.util.db.DatabaseRecord
import com.nexustools.genericui.util.db.DatabaseTableSchema
import com.nexustools.genericui.util.db.DatabaseValue
import com.nexustools.knode.codecs.BinaryJson
import com.nexustools.knode.codecs.BinaryValue
import com.nexustools.knode.jest.dsl.JestSuite
import com.nexustools.knode.jest.dsl.JestSuiteNode
import com.nexustools.knode.jest.dsl.expect
import com.nexustools.knode.jest.dsl.jestSuite
import com.nexustools.knode.modules.stream.Readable
import com.nexustools.knode.modules.stream.Writable
import kotlinx.coroutines.runBlocking
import com.nexustools.genericui.tests.android.AndroidHostTestKit
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream

private class Wave9FilesDirOnlyContext(base: Context) : ContextWrapper(base) {
    override fun getDatabasePath(name: String?): File? = null
}

private class Wave9BrokenResourceContext(base: Context) : ContextWrapper(base) {
    override fun getPackageName(): String? = null
    override fun getClassLoader(): ClassLoader {
        throw SecurityException("no classloader")
    }
    override fun getResources(): android.content.res.Resources {
        throw IllegalStateException("no resources")
    }
}

private class Wave9FailingSafProvider : ContentProvider() {
    var throwOnQuery = false
    var throwOnGetType = false
    var fallbackFile: File? = null

    override fun onCreate(): Boolean = true

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?
    ): Cursor? {
        if (throwOnQuery) throw IllegalStateException("query failure")
        val uriStr = uri.toString()
        if (uriStr.endsWith("/children")) {
            val cols = arrayOf(
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_MIME_TYPE,
                DocumentsContract.Document.COLUMN_SIZE
            )
            return MatrixCursor(cols).apply {
                addRow(arrayOf<Any?>("child_id_1", "Pretty Child Name.txt", "text/plain", 42L))
            }
        }
        return null
    }

    override fun getType(uri: Uri): String? {
        if (throwOnGetType) throw IllegalStateException("getType failure")
        return null
    }

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor? {
        val f = fallbackFile
        if (f != null && mode == "w") {
            return ParcelFileDescriptor.open(
                f,
                ParcelFileDescriptor.MODE_WRITE_ONLY or ParcelFileDescriptor.MODE_CREATE or ParcelFileDescriptor.MODE_TRUNCATE
            )
        }
        throw FileNotFoundException("mode $mode unsupported")
    }

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0
}

@JestSuite
val wave9AndroidStoragePrefsDbAndResourceSuite: JestSuiteNode = jestSuite("Wave9AndroidStoragePrefsDbAndResourceTest") {
    lateinit var context: Context
    var savedActiveFactory: NativeFactory? = null

    fun cleanupStaticState() {
        Application.current?.dispose()
        GenericUI.activeFactory = savedActiveFactory
        AndroidActivityRegistry.clear()
        AndroidViewHandle.activeContext = null
        AndroidPreferenceStoreImpl.applicationContext = null
        AndroidFileBrowserDialogImpl.activeHostActivity = null
        AndroidFileBrowserDialogImpl.activeDialogInstance = null
        Animator.cancelAllAnimations()
        PopupMouseCaptureManager.clear()
        PointerDragManager.cancelActiveDrag()
    }

    beforeEach {
        savedActiveFactory = GenericUI.activeFactory
        cleanupStaticState()
        context = AndroidHostTestKit.application()
        AndroidViewHandle.activeContext = context
        AndroidPreferenceStoreImpl.applicationContext = context
    }

    afterEach {
        cleanupStaticState()
    }

    it("androidDatabaseNativeImplCoversDefaultCtorNullContextMemoryFilesDirUpgradeAndTypedFilters") {
        // 1. Null context :memory: database -> SQLiteDatabase.create(null)
        AndroidViewHandle.activeContext = null
        AndroidPreferenceStoreImpl.applicationContext = null
        val nullMemDb = AndroidDatabaseNativeImpl(
            databaseName = "Wave9NullMem",
            filePath = ":memory:",
            version = 1
        )
        val defaultCtorDb = AndroidDatabaseNativeImpl()
        defaultCtorDb.dispose()

        runBlocking {
            val schema = DatabaseTableSchema(
                tableName = "w9_items",
                primaryKeyColumn = "key",
                columns = listOf(
                    DatabaseColumnSpec("key", DatabaseColumnType.STRING, primaryKey = true, nullable = false),
                    DatabaseColumnSpec("i64", DatabaseColumnType.INT64, nullable = true),
                    DatabaseColumnSpec("f64", DatabaseColumnType.FLOAT64, nullable = true),
                    DatabaseColumnSpec("flag", DatabaseColumnType.BOOLEAN, nullable = true),
                    DatabaseColumnSpec("raw", DatabaseColumnType.BLOB, nullable = true)
                )
            )
            expect(nullMemDb.defineTable(schema)).toBe(true)
            expect(
                nullMemDb.putRecord(
                    "w9_items",
                    DatabaseRecord(
                        key = "r1",
                        values = mapOf(
                            "i64" to DatabaseValue.of(99L),
                            "f64" to DatabaseValue.of(2.5),
                            "flag" to DatabaseValue.of(true),
                            "raw" to DatabaseValue.of(byteArrayOf(4, 5, 6))
                        )
                    )
                )
            ).toBe(true)

            // Typed WHERE filters in executeSelectCursor (STRING, INT64, FLOAT64, BOOLEAN, BLOB)
            expect(nullMemDb.query(DatabaseQuery(table = "w9_items", filter = DatabaseFilter.eq("key", "r1"))).size).toEqual(1)
            expect(nullMemDb.query(DatabaseQuery(table = "w9_items", filter = DatabaseFilter.eq("i64", 99L))).size).toEqual(1)
            expect(nullMemDb.query(DatabaseQuery(table = "w9_items", filter = DatabaseFilter.eq("f64", 2.5))).size).toEqual(1)
            expect(nullMemDb.query(DatabaseQuery(table = "w9_items", filter = DatabaseFilter.eq("flag", true))).size).toEqual(1)
            expect(nullMemDb.query(DatabaseQuery(table = "w9_items", filter = DatabaseFilter.eq("raw", DatabaseValue.of(byteArrayOf(4, 5, 6))))).size).toEqual(1)
        }
        nullMemDb.dispose()

        // 2. ContextWrapper returning null getDatabasePath -> falls back to filesDir + reopen at version 2 -> onUpgrade + querySqliteTableColumns
        AndroidViewHandle.activeContext = context
        AndroidPreferenceStoreImpl.applicationContext = context
        val filesDirCtx = Wave9FilesDirOnlyContext(context)
        val dbName = "Wave9Upgrade_${System.nanoTime()}"
        val dbV1 = AndroidDatabaseNativeImpl(
            databaseName = dbName,
            filePath = "relative_upgrade.db",
            version = 1,
            context = filesDirCtx
        )
        runBlocking {
            val s = DatabaseTableSchema(
                tableName = "u_tbl",
                primaryKeyColumn = "key",
                columns = listOf(
                    DatabaseColumnSpec("key", DatabaseColumnType.STRING, primaryKey = true, nullable = false),
                    DatabaseColumnSpec("v", DatabaseColumnType.INT64, nullable = true)
                )
            )
            expect(dbV1.defineTable(s)).toBe(true)
            expect(dbV1.putRecord("u_tbl", DatabaseRecord(key = "a", values = mapOf("v" to DatabaseValue.of(1L))))).toBe(true)
        }
        dbV1.dispose()

        val dbV2 = AndroidDatabaseNativeImpl(
            databaseName = dbName,
            filePath = "relative_upgrade.db",
            version = 2,
            context = filesDirCtx
        )
        runBlocking {
            // Define table with a new column -> existing table already exists -> missingCols triggers ensureRecordColumnsExist
            val s2 = DatabaseTableSchema(
                tableName = "u_tbl",
                primaryKeyColumn = "key",
                columns = listOf(
                    DatabaseColumnSpec("key", DatabaseColumnType.STRING, primaryKey = true, nullable = false),
                    DatabaseColumnSpec("v", DatabaseColumnType.INT64, nullable = true),
                    DatabaseColumnSpec("extra_col", DatabaseColumnType.STRING, nullable = true)
                )
            )
            expect(dbV2.defineTable(s2)).toBe(true)
            expect(
                dbV2.putRecord(
                    "u_tbl",
                    DatabaseRecord(key = "b", values = mapOf("v" to DatabaseValue.of(2L), "extra_col" to DatabaseValue.of("hi")))
                )
            ).toBe(true)
        }
        dbV2.dispose()
        File(context.filesDir, "$dbName.db").delete()
    }

    it("androidDocumentUriHelperCoversFailingSafStreamsTreeDocAndStreamErrors") {
        val authority = "com.nexustools.wave9.saf"
        val provider = Wave9FailingSafProvider()
        val tmpFile = File.createTempFile("wave9_saf_", ".txt")
        provider.fallbackFile = tmpFile
        provider.attachInfo(
            context,
            ProviderInfo().apply {
                this.authority = authority
                this.packageName = context.packageName
            }
        )
        AndroidHostTestKit.registerContentProvider(authority, provider)

        try {
            // 1. Failing query/getType + openInputStream error + "wt" fallback to "w"
            provider.throwOnQuery = true
            provider.throwOnGetType = true
            val docUri = DocumentsContract.buildDocumentUri(authority, "child_id_1")
            val sf = AndroidDocumentUriHelper.createSelectedFile(docUri.toString(), isDirectory = false)
            runBlocking {
                expect(sf.readBytes().size).toEqual(0)
                expect(sf.openReadable()).toBeNull()
                // writeBytes tries "wt" (throws) -> falls back to "w" (succeeds!)
                sf.writeBytes("wave9".toByteArray())
                expect(tmpFile.readText()).toEqual("wave9")
            }

            // Clear fallbackFile -> openOutputStream returns null -> throws IllegalStateException
            provider.fallbackFile = null
            runBlocking {
                var threwWrite = false
                try {
                    sf.writeBytes(byteArrayOf(1))
                } catch (_: Throwable) {
                    threwWrite = true
                }
                expect(threwWrite).toBe(true)

                var threwOpenW = false
                try {
                    sf.openWritable(append = true)
                } catch (_: Throwable) {
                    threwOpenW = true
                }
                expect(threwOpenW).toBe(true)
            }

            // 2. Tree document listing where child resolved.name == childId so pretty display name wrapper is created
            provider.throwOnQuery = false
            val treeUri = DocumentsContract.buildTreeDocumentUri(authority, "root_tree")
            val treeDocUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, "root_tree")
            val dirFile = AndroidDocumentUriHelper.createSelectedFile(treeDocUri.toString(), isDirectory = true)
            runBlocking {
                val children = dirFile.listChildren()
                expect(children.size).toEqual(1)
                expect(children[0].name).toEqual("Pretty Child Name.txt")
                expect(children[0].readBytes().size).toEqual(0)
                expect(children[0].openReadable()).toBeNull()
            }

            // 3. ContentUriReadable / ContentUriWritable throwing streams via reflection
            val readableCls = Class.forName("com.nexustools.genericui.android.AndroidDocumentUriHelper\$ContentUriReadable")
            val writableCls = Class.forName("com.nexustools.genericui.android.AndroidDocumentUriHelper\$ContentUriWritable")
            val badIn = object : InputStream() {
                override fun read(): Int = throw IOException("read boom")
                override fun read(b: ByteArray, off: Int, len: Int): Int = throw IOException("read chunk boom")
                override fun close() = throw IOException("close in boom")
            }
            val badOut = object : OutputStream() {
                override fun write(b: Int) = throw IOException("write boom")
                override fun close() = throw IOException("close out boom")
            }
            val readableInst = readableCls.getDeclaredConstructor(InputStream::class.java)
                .apply { isAccessible = true }
                .newInstance(badIn) as Readable
            runBlocking {
                var readFailed = false
                try {
                    readableInst.readAll().await()
                } catch (_: Throwable) {
                    readFailed = true
                }
                expect(readFailed).toBe(true)
                try {
                    readableInst.close().await()
                } catch (_: Throwable) {
                }
            }

            val writableInst = writableCls.getDeclaredConstructor(OutputStream::class.java)
                .apply { isAccessible = true }
                .newInstance(badOut) as Writable
            runBlocking {
                try {
                    writableInst.close().await()
                } catch (_: Throwable) {
                }
            }
        } finally {
            tmpFile.delete()
        }
    }

    it("androidPreferenceStoreAndResourceResolverCoverFallbackDisposeLegacyErrorsAndNullPkg") {
        // 1. AndroidPreferenceStoreImpl: fallbackMap flushed in dispose(), legacy corrupt primary + valid backup, corrupt unmarked JSON, invalid double/json meta
        val appName = "Wave9Prefs_${System.nanoTime()}"
        val cleanName = AndroidPreferenceStoreImpl.sanitizePrefsName(appName)
        AndroidPreferenceStoreImpl.applicationContext = null
        AndroidViewHandle.activeContext = null

        val noCtxStore = AndroidPreferenceStoreImpl(appName = appName, context = null)
        noCtxStore.writeValue("buffered_key", BinaryValue.ofString("buffered_val"))
        // Restore context before dispose() so dispose() flushes fallbackMap (line 216)
        AndroidPreferenceStoreImpl.applicationContext = context
        noCtxStore.dispose()

        // Seed legacy directory with corrupt primary .bson + valid .bson.old backup
        val legacyDir = File(context.filesDir, "genericui-prefs/$cleanName").apply { mkdirs() }
        File(legacyDir, "bak_only.bson").writeBytes(byteArrayOf(0x7F, 0x7F, 0x00))
        File(legacyDir, "bak_only.bson.old").writeBytes(BinaryJson.encodeValue(BinaryValue.ofString("from_backup")))
        File(legacyDir, ".sharedprefs-migrated").writeText("1")

        val migratedStore = AndroidPreferenceStoreImpl(appName = appName, context = context)
        expect(migratedStore.readValue("buffered_key")?.asString()).toEqual("buffered_val")
        expect(migratedStore.readValue("bak_only")?.asString()).toEqual("from_backup")

        // Seed invalid KIND_DOUBLE, invalid KIND_JSON, and malformed unmarked JSON string
        val rawPrefs = context.getSharedPreferences(cleanName, Context.MODE_PRIVATE)
        val metaPrefs = context.getSharedPreferences("${cleanName}_genericui_kinds", Context.MODE_PRIVATE)
        metaPrefs.edit()
            .putString("bad_dbl", "D")
            .putString("bad_json", "J")
            .commit()
        rawPrefs.edit()
            .putString("bad_dbl", "not-a-double")
            .putString("bad_json", "{broken_json")
            .putString("bad_unmarked", "{broken_unmarked}")
            .commit()
        expect(migratedStore.readValue("bad_dbl")?.asString()).toEqual("not-a-double")
        expect(migratedStore.readValue("bad_json")?.asString()).toEqual("{broken_json")
        expect(migratedStore.readValue("bad_unmarked")?.asString()).toEqual("{broken_unmarked}")
        migratedStore.dispose()

        // 2. AndroidResourceResolverImpl: broken context (null pkgName, throwing classLoader/resources) + mipmap fallback
        val brokenResolver = AndroidResourceResolverImpl(Wave9BrokenResourceContext(context))
        val missingRes = ResourceID(0x7F019999, ResourceType.DRAWABLE, "w9_missing", "app/drawable/w9_missing.png")
        expect(brokenResolver.resolveString(missingRes)).toBeNull()
        expect(brokenResolver.resolveColor(missingRes)).toBeNull()
        expect(brokenResolver.resolveDimenPx(missingRes)).toBeNull()
        expect(brokenResolver.resolveBytes(missingRes)).toBeNull()
        expect(brokenResolver.resolveUrl(missingRes).isNotEmpty()).toBe(true)
        runBlocking {
            expect(brokenResolver.openResourceStream(missingRes)).toBeNull()
        }
    }
}
