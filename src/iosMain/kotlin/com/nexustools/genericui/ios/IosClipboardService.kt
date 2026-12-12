package com.nexustools.genericui.ios

import com.nexustools.genericui.system.ClipboardService
import platform.UIKit.UIPasteboard
import kotlin.concurrent.Volatile

/**
 * iOS & iPadOS implementation of [ClipboardService] backed by `UIPasteboard.generalPasteboard`.
 */
internal class IosClipboardService : ClipboardService {

    @Volatile
    override var isDisposed: Boolean = false
        private set

    override fun hasText(): Boolean {
        check(!isDisposed) { "IosClipboardService has been disposed." }
        return !getText().isNullOrEmpty()
    }

    override fun getText(): String? {
        check(!isDisposed) { "IosClipboardService has been disposed." }
        return UIPasteboard.generalPasteboard.string
    }

    override fun setText(text: String) {
        check(!isDisposed) { "IosClipboardService has been disposed." }
        UIPasteboard.generalPasteboard.string = text
    }

    override fun clear() {
        check(!isDisposed) { "IosClipboardService has been disposed." }
        UIPasteboard.generalPasteboard.items = emptyList<Any>()
    }

    override fun dispose() {
        isDisposed = true
    }
}
