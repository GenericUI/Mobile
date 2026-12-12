package com.nexustools.genericui.ios

import com.nexustools.genericui.nativeimpl.system.ScreenWakeLockNativeImpl
import com.nexustools.genericui.system.WakeLockKind
import platform.Foundation.NSThread
import platform.UIKit.UIApplication
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue
import kotlin.concurrent.Volatile

/**
 * iOS & iPadOS implementation of [ScreenWakeLockNativeImpl] backed by
 * `UIApplication.sharedApplication.idleTimerDisabled`.
 */
internal class IosScreenWakeLockNativeImpl : ScreenWakeLockNativeImpl {

    @Volatile
    override var isDisposed: Boolean = false
        private set

    @Volatile
    private var heldState: Boolean = false

    @Volatile
    private var currentKind: WakeLockKind? = null

    override val isHeld: Boolean
        get() = !isDisposed && heldState

    override fun acquire(reason: String, kind: WakeLockKind) {
        if (isDisposed) return
        heldState = true
        currentKind = kind
        applyIdleTimerDisabled(kind != WakeLockKind.PARTIAL_CPU)
    }

    override fun release() {
        if (!heldState && currentKind == null) return
        heldState = false
        currentKind = null
        applyIdleTimerDisabled(false)
    }

    private fun applyIdleTimerDisabled(disabled: Boolean) {
        val apply = {
            UIApplication.sharedApplication.setIdleTimerDisabled(disabled)
            Unit
        }
        if (NSThread.isMainThread) {
            apply()
        } else {
            dispatch_async(dispatch_get_main_queue()) {
                apply()
            }
        }
    }

    override fun dispose() {
        if (!isDisposed) {
            release()
            isDisposed = true
        }
    }
}
