package com.nexustools.genericui.android

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import com.nexustools.genericui.component.dialog.SelectedFile
import com.nexustools.knode.buffer.KNodeBuffer
import com.nexustools.knode.io.KNodeReadable
import com.nexustools.knode.io.KNodeWritable
import com.nexustools.knode.loop.KNodeEventLoop
import com.nexustools.knode.modules.stream.Readable
import com.nexustools.knode.modules.stream.Writable
import com.nexustools.knode.promise.KNodePromise
import com.nexustools.knode.runtime.KNodePlatformLock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.InputStream
import java.io.OutputStream
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Helper for creating [SelectedFile] instances backed by Android Storage Access Framework
 * (`content://`) URIs using `ContentResolver` and [DocumentsContract] streams and queries.
 */
object AndroidDocumentUriHelper {

    fun createSelectedFile(
        uriString: String,
        isDirectory: Boolean,
        contextProvider: () -> Context? = {
            AndroidFileBrowserDialogImpl.activeHostActivity
                ?: AndroidViewHandle.activeContext
                ?: AndroidPreferenceStoreImpl.applicationContext
        }
    ): SelectedFile {
        if (!uriString.startsWith("content://")) {
            val fallbackName = uriString.substringAfterLast('/').substringAfterLast('\\').ifBlank { uriString }
            return SelectedFile(
                name = fallbackName,
                pathOrUri = uriString,
                isDirectory = isDirectory
            )
        }

        val parsedUri = try {
            Uri.parse(uriString)
        } catch (_: Throwable) {
            null
        }
        if (parsedUri == null) {
            val fallbackName = Uri.decode(uriString)
                .substringAfterLast('/')
                .substringAfterLast(':')
                .ifBlank { uriString }
            return SelectedFile(
                name = fallbackName,
                pathOrUri = uriString,
                isDirectory = isDirectory
            )
        }

        val ctx = contextProvider()
        val metadata = if (ctx != null) queryMetadata(ctx, parsedUri) else null
        val uriFallbackSegment = parsedUri.lastPathSegment
            ?.takeIf { it.isNotBlank() }
            ?: Uri.decode(uriString)
        val resolvedName = metadata?.displayName
            ?.takeIf { it.isNotBlank() }
            ?: uriFallbackSegment.substringAfterLast('/').substringAfterLast(':').ifBlank { uriString }
        val resolvedSize = metadata?.sizeBytes ?: 0L
        val resolvedMime = metadata?.mimeType

        return SelectedFile(
            name = resolvedName,
            pathOrUri = uriString,
            sizeBytes = resolvedSize,
            mimeType = resolvedMime,
            isDirectory = isDirectory,
            bytesReader = {
                withContext(Dispatchers.IO) {
                    val activeCtx = contextProvider() ?: return@withContext ByteArray(0)
                    try {
                        activeCtx.contentResolver.openInputStream(parsedUri)?.use { it.readBytes() } ?: ByteArray(0)
                    } catch (_: Throwable) {
                        ByteArray(0)
                    }
                }
            },
            bytesWriter = { bytes ->
                withContext(Dispatchers.IO) {
                    val activeCtx = contextProvider()
                        ?: throw IllegalStateException("No Android Context available to write $uriString")
                    val output = openWritableOutputStream(activeCtx, parsedUri, append = false)
                        ?: throw IllegalStateException("Unable to open output stream for $uriString")
                    output.use { it.write(bytes) }
                }
            },
            childrenLister = if (isDirectory) {
                {
                    withContext(Dispatchers.IO) {
                        val activeCtx = contextProvider() ?: return@withContext emptyList()
                        listTreeChildren(activeCtx, parsedUri, contextProvider)
                    }
                }
            } else {
                null
            },
            readableOpener = {
                withContext(Dispatchers.IO) {
                    val activeCtx = contextProvider() ?: return@withContext null
                    val stream = try {
                        activeCtx.contentResolver.openInputStream(parsedUri)
                    } catch (_: Throwable) {
                        null
                    } ?: return@withContext null
                    ContentUriReadable(stream)
                }
            },
            writableOpener = { append ->
                val activeCtx = contextProvider()
                    ?: throw IllegalStateException("No Android Context available to open $uriString for writing")
                val stream = withContext(Dispatchers.IO) {
                    openWritableOutputStream(activeCtx, parsedUri, append = append)
                } ?: throw IllegalStateException("Unable to open output stream for $uriString")
                ContentUriWritable(stream)
            }
        )
    }

    private fun openWritableOutputStream(ctx: Context, uri: Uri, append: Boolean): OutputStream? {
        if (append) {
            try {
                ctx.contentResolver.openOutputStream(uri, "wa")?.let { return it }
            } catch (err: Exception) {
                android.util.Log.d("GenericUI", "SAF provider rejected 'wa' stream mode for $uri", err)
            }
        } else {
            try {
                ctx.contentResolver.openOutputStream(uri, "wt")?.let { return it }
            } catch (err: Exception) {
                android.util.Log.d("GenericUI", "SAF provider rejected 'wt' stream mode for $uri", err)
            }
        }
        return try {
            ctx.contentResolver.openOutputStream(uri, "w")
        } catch (_: Throwable) {
            try {
                ctx.contentResolver.openOutputStream(uri)
            } catch (_: Throwable) {
                null
            }
        }
    }

    private fun queryMetadata(ctx: Context, uri: Uri): UriMetadata {
        var displayName: String? = null
        var sizeBytes = 0L
        try {
            ctx.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (nameIdx >= 0 && !cursor.isNull(nameIdx)) {
                        displayName = cursor.getString(nameIdx)
                    }
                    val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) {
                        sizeBytes = cursor.getLong(sizeIdx).coerceAtLeast(0L)
                    }
                }
            }
        } catch (err: SecurityException) {
            android.util.Log.w("GenericUI", "Permission denied querying metadata for $uri", err)
        } catch (err: IllegalArgumentException) {
            android.util.Log.w("GenericUI", "Invalid URI querying metadata for $uri", err)
        } catch (err: UnsupportedOperationException) {
            android.util.Log.d("GenericUI", "Metadata query unsupported for $uri", err)
        } catch (err: RuntimeException) {
            android.util.Log.w("GenericUI", "SAF metadata query failed for $uri", err)
        }
        val mimeType = try {
            ctx.contentResolver.getType(uri)
        } catch (err: RuntimeException) {
            android.util.Log.d("GenericUI", "SAF getType failed for $uri", err)
            null
        }
        return UriMetadata(displayName = displayName, sizeBytes = sizeBytes, mimeType = mimeType)
    }

    private fun listTreeChildren(
        ctx: Context,
        treeUri: Uri,
        contextProvider: () -> Context?
    ): List<SelectedFile> {
        val docId = try {
            if (DocumentsContract.isDocumentUri(ctx, treeUri)) {
                DocumentsContract.getDocumentId(treeUri)
            } else {
                DocumentsContract.getTreeDocumentId(treeUri)
            }
        } catch (err: RuntimeException) {
            android.util.Log.d("GenericUI", "Failed to extract document ID for SAF tree $treeUri", err)
            return emptyList()
        }
        val childrenUri = try {
            DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, docId)
        } catch (err: RuntimeException) {
            android.util.Log.d("GenericUI", "Failed to build child documents URI for SAF tree $treeUri", err)
            return emptyList()
        }
        val result = ArrayList<SelectedFile>()
        try {
            ctx.contentResolver.query(
                childrenUri,
                arrayOf(
                    DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                    DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                    DocumentsContract.Document.COLUMN_MIME_TYPE,
                    DocumentsContract.Document.COLUMN_SIZE
                ),
                null,
                null,
                null
            )?.use { cursor ->
                val idIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                val nameIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                val mimeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
                val sizeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)
                while (cursor.moveToNext()) {
                    if (idIdx < 0 || cursor.isNull(idIdx)) continue
                    val childId = cursor.getString(idIdx)
                    val childUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, childId)
                    val childMime = if (mimeIdx >= 0 && !cursor.isNull(mimeIdx)) cursor.getString(mimeIdx) else null
                    val childIsDir = childMime == DocumentsContract.Document.MIME_TYPE_DIR
                    val childName = if (nameIdx >= 0 && !cursor.isNull(nameIdx)) cursor.getString(nameIdx) else childId
                    val childSize = if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) cursor.getLong(sizeIdx).coerceAtLeast(0L) else 0L
                    val resolved = createSelectedFile(childUri.toString(), childIsDir, contextProvider)
                    result.add(
                        if (resolved.name == childId && !childName.isNullOrBlank()) {
                            SelectedFile(
                                name = childName,
                                pathOrUri = childUri.toString(),
                                sizeBytes = childSize,
                                mimeType = childMime,
                                isDirectory = childIsDir,
                                bytesReader = { resolved.readBytes() },
                                bytesWriter = { data -> resolved.writeBytes(data) },
                                readableOpener = { resolved.openReadable() },
                                writableOpener = { append -> resolved.openWritable(append) }
                            )
                        } else {
                            resolved
                        }
                    )
                }
            }
        } catch (err: SecurityException) {
            android.util.Log.w("GenericUI", "Permission denied listing SAF tree $treeUri", err)
        } catch (err: IllegalArgumentException) {
            android.util.Log.w("GenericUI", "Invalid SAF tree URI $treeUri", err)
        } catch (err: UnsupportedOperationException) {
            android.util.Log.d("GenericUI", "SAF tree listing unsupported for $treeUri", err)
        } catch (err: RuntimeException) {
            android.util.Log.w("GenericUI", "SAF tree listing failed for $treeUri", err)
        }
        return result
    }

    private data class UriMetadata(
        val displayName: String?,
        val sizeBytes: Long,
        val mimeType: String?
    )

    private class ContentUriReadable(
        private val inputStream: InputStream
    ) : Readable(), KNodeReadable {
        private val ioLock = KNodePlatformLock()
        private val closed = AtomicBoolean(false)
        private var reading = false
        private var eofReached = false

        override fun constructRead(size: Int) {
            triggerPump(size)
        }

        private fun triggerPump(size: Int) {
            val toRead = size.coerceIn(1024, 65536)
            val shouldStart = ioLock.withLock {
                if (reading || eofReached || closed.get() || isDisposed) {
                    false
                } else {
                    reading = true
                    true
                }
            }
            if (!shouldStart) return

            val loop = KNodeEventLoop.current()
            loop.addRef()
            KNodePromise.async(CoroutineScope(Dispatchers.IO), loop) {
                val buffer = ByteArray(toRead)
                val count = inputStream.read(buffer)
                when {
                    count < 0 -> null
                    count == 0 -> KNodeBuffer.EMPTY
                    else -> KNodeBuffer.wrap(buffer, 0, count)
                }
            }.then { chunk ->
                try {
                    if (chunk == null) {
                        ioLock.withLock {
                            reading = false
                            eofReached = true
                        }
                        closeStream()
                        push(null)
                    } else {
                        ioLock.withLock {
                            reading = false
                        }
                        val wantMore = if (chunk.length > 0) push(chunk) else !isPaused
                        val canContinue = ioLock.withLock {
                            !eofReached && !closed.get() && !isDisposed
                        }
                        if (wantMore && canContinue && !isPaused) {
                            triggerPump(toRead)
                        }
                    }
                    Unit
                } finally {
                    loop.removeRef()
                }
            }.catchError { err ->
                try {
                    ioLock.withLock {
                        reading = false
                    }
                    closeStream()
                    destroy(err)
                } finally {
                    loop.removeRef()
                }
            }
        }

        override fun dispose() {
            closeStream()
            super.dispose()
        }

        override fun close(): KNodePromise<Unit> {
            closeStream()
            return super.close()
        }

        private fun closeStream() {
            if (closed.compareAndSet(false, true)) {
                try {
                    inputStream.close()
                } catch (err: java.io.IOException) {
                    android.util.Log.w("GenericUI", "Error closing content URI InputStream", err)
                }
            }
        }
    }

    private class ContentUriWritable(
        private val outputStream: OutputStream
    ) : Writable(), KNodeWritable {
        private val closed = AtomicBoolean(false)

        override fun writeChunk(chunk: KNodeBuffer): KNodePromise<Unit> {
            val loop = KNodeEventLoop.current()
            return KNodePromise.async(CoroutineScope(Dispatchers.IO), loop) {
                outputStream.write(chunk.toByteArray())
            }
        }

        override fun finalWrite(): KNodePromise<Unit> {
            val loop = KNodeEventLoop.current()
            return KNodePromise.async(CoroutineScope(Dispatchers.IO), loop) {
                outputStream.flush()
                if (closed.compareAndSet(false, true)) {
                    outputStream.close()
                }
            }
        }

        override fun close(): KNodePromise<Unit> {
            if (closed.compareAndSet(false, true)) {
                try {
                    outputStream.close()
                } catch (err: java.io.IOException) {
                    android.util.Log.w("GenericUI", "Error closing content URI OutputStream", err)
                }
            }
            return super.close()
        }
    }
}
