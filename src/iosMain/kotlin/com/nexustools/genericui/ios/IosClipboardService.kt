package com.nexustools.genericui.ios

import com.nexustools.genericui.system.ClipboardService
import com.nexustools.genericui.threading.PlatformReentrantLock
import com.nexustools.genericui.threading.withLock
import platform.UIKit.UIPasteboard

/**
 * iOS & iPadOS implementation of [ClipboardService] backed by `UIPasteboard.generalPasteboard`
 * with an in-memory fallback buffer when headless processes cannot read back pasteboard writes.
 */
internal class IosClipboardService : ClipboardService {

    private val lock = PlatformReentrantLock()
    private var fallbackBuffer: String? = null
    private var disposedState: Boolean = false

    override val isDisposed: Boolean
        get() = lock.withLock { disposedState }

    override fun hasText(): Boolean = lock.withLock {
        check(!disposedState) { "IosClipboardService has been disposed." }
        !(UIPasteboard.generalPasteboard.string ?: fallbackBuffer).isNullOrEmpty()
    }

    override fun getText(): String? = lock.withLock {
        check(!disposedState) { "IosClipboardService has been disposed." }
        UIPasteboard.generalPasteboard.string ?: fallbackBuffer
    }

    override fun setText(text: String) = lock.withLock {
        check(!disposedState) { "IosClipboardService has been disposed." }
        fallbackBuffer = text
        UIPasteboard.generalPasteboard.string = text
    }

    override fun clear() = lock.withLock {
        check(!disposedState) { "IosClipboardService has been disposed." }
        fallbackBuffer = null
        UIPasteboard.generalPasteboard.items = emptyList<Any>()
    }

    override fun dispose() = lock.withLock {
        disposedState = true
        fallbackBuffer = null
    }
}
