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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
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
            val fallbackName = uriString.substringAfterLast('/').substringAfterLast(':').ifBlank { uriString }
            return SelectedFile(
                name = fallbackName,
                pathOrUri = uriString,
                isDirectory = isDirectory
            )
        }

        val ctx = contextProvider()
        val metadata = if (ctx != null) queryMetadata(ctx, parsedUri) else null
        val resolvedName = metadata?.displayName
            ?.takeIf { it.isNotBlank() }
            ?: uriString.substringAfterLast('/').substringAfterLast(':').ifBlank { uriString }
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
            } catch (_: Throwable) {
            }
        } else {
            try {
                ctx.contentResolver.openOutputStream(uri, "wt")?.let { return it }
            } catch (_: Throwable) {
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
        } catch (_: Throwable) {
        }
        val mimeType = try {
            ctx.contentResolver.getType(uri)
        } catch (_: Throwable) {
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
        } catch (_: Throwable) {
            return emptyList()
        }
        val childrenUri = try {
            DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, docId)
        } catch (_: Throwable) {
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
        } catch (_: Throwable) {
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
        private val closed = AtomicBoolean(false)

        override fun constructRead(size: Int) {
            val toRead = size.coerceIn(1024, 65536)
            CoroutineScope(Dispatchers.IO).launch {
                val buffer = ByteArray(toRead)
                val count = try {
                    inputStream.read(buffer)
                } catch (t: Throwable) {
                    closeStream()
                    destroy(t)
                    return@launch
                }
                if (count < 0) {
                    closeStream()
                    push(null)
                } else if (count > 0) {
                    push(KNodeBuffer.wrap(buffer, 0, count))
                }
            }
        }

        override fun close(): KNodePromise<Unit> {
            closeStream()
            return super.close()
        }

        private fun closeStream() {
            if (closed.compareAndSet(false, true)) {
                try {
                    inputStream.close()
                } catch (_: Throwable) {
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
                } catch (_: Throwable) {
                }
            }
            return super.close()
        }
    }
}
