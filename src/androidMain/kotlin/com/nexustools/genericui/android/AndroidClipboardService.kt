package com.nexustools.genericui.android

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import com.nexustools.genericui.exception.NativeUninitializedException
import com.nexustools.genericui.system.ClipboardService

/**
 * Android [ClipboardManager] implementation of [ClipboardService] using the active [Context].
 */
internal class AndroidClipboardService(
    private val contextProvider: () -> Context? = { AndroidViewHandle.activeContext }
) : ClipboardService {

    @Volatile
    override var isDisposed: Boolean = false
        private set

    private fun resolveClipboardContextAndManager(): Pair<Context, ClipboardManager> {
        val ctx = AndroidActivityRegistry.resolveActiveActivity()
            ?: AndroidViewHandle.activeContext
            ?: contextProvider()
            ?: AndroidPreferenceStoreImpl.applicationContext
            ?: throw NativeUninitializedException("AndroidClipboardService", "clipboard")
        val manager = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            ?: throw NativeUninitializedException("AndroidClipboardService", "clipboard")
        return ctx to manager
    }

    override fun getText(): String? {
        check(!isDisposed) { "AndroidClipboardService has been disposed." }
        val (ctx, cm) = resolveClipboardContextAndManager()
        val clip = cm.primaryClip ?: return null
        if (clip.itemCount <= 0) return null
        return clip.getItemAt(0)?.coerceToText(ctx)?.toString()
    }

    override fun setText(text: String) {
        check(!isDisposed) { "AndroidClipboardService has been disposed." }
        val (_, cm) = resolveClipboardContextAndManager()
        cm.setPrimaryClip(ClipData.newPlainText("GenericUI", text))
    }

    override fun clear() {
        check(!isDisposed) { "AndroidClipboardService has been disposed." }
        val (_, cm) = resolveClipboardContextAndManager()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            cm.clearPrimaryClip()
        } else {
            cm.setPrimaryClip(ClipData.newPlainText("GenericUI", ""))
        }
    }

    override fun dispose() {
        isDisposed = true
    }
}
