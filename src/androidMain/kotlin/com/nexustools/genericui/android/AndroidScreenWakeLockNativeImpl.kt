package com.nexustools.genericui.android

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.PowerManager
import android.view.WindowManager
import com.nexustools.genericui.nativeimpl.system.ScreenWakeLockNativeImpl
import com.nexustools.genericui.system.WakeLockKind

/**
 * Android implementation of [ScreenWakeLockNativeImpl] using `WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON`
 * on the active [Activity] window (plus best-effort `PowerManager.PARTIAL_WAKE_LOCK`).
 */
internal class AndroidScreenWakeLockNativeImpl(
    private val contextProvider: () -> Context? = { AndroidViewHandle.activeContext }
) : ScreenWakeLockNativeImpl {

    private val lock = Any()

    @Volatile
    override var isDisposed: Boolean = false
        private set

    @Volatile
    private var heldState: Boolean = false

    @Volatile
    private var currentKind: WakeLockKind? = null

    private var cpuWakeLock: PowerManager.WakeLock? = null

    override val isHeld: Boolean
        get() = !isDisposed && heldState

    override fun acquire(reason: String, kind: WakeLockKind) {
        synchronized(lock) {
            if (isDisposed) return
            val cleanReason = reason.ifBlank { "GenericUI" }
            currentKind = kind
            heldState = true
            applyWakeLockState(enabled = true, reason = cleanReason, kind = kind)
        }
    }

    override fun release() {
        synchronized(lock) {
            if (!heldState && cpuWakeLock == null && currentKind == null) return
            val prevKind = currentKind ?: WakeLockKind.SCREEN_BRIGHT
            heldState = false
            currentKind = null
            applyWakeLockState(enabled = false, reason = "GenericUI", kind = prevKind)
        }
    }

    private fun unwrapActivity(context: Context?): Activity? {
        var current: Context? = context
        var depth = 0
        while (current != null && depth < 16) {
            if (current is Activity) return current
            current = (current as? ContextWrapper)?.baseContext
            depth++
        }
        return null
    }

    private fun applyWakeLockState(enabled: Boolean, reason: String, kind: WakeLockKind) {
        val ctx = contextProvider() ?: AndroidViewHandle.activeContext
        val activity = AndroidActivityRegistry.resolveActiveActivity() ?: unwrapActivity(ctx)
        val keepScreenOn = enabled && kind != WakeLockKind.PARTIAL_CPU
        if (activity != null) {
            AndroidViewHandle.runOnMainThread {
                val window = activity.window ?: return@runOnMainThread
                if (keepScreenOn) {
                    window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                } else {
                    window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                }
            }
        }

        val resolvedCtx = ctx ?: activity
        if (enabled && resolvedCtx != null) {
            if (cpuWakeLock == null) {
                val pm = resolvedCtx.getSystemService(Context.POWER_SERVICE) as? PowerManager
                cpuWakeLock = pm?.newWakeLock(
                    PowerManager.PARTIAL_WAKE_LOCK,
                    "GenericUI:$reason"
                )?.apply {
                    setReferenceCounted(false)
                }
            }
            val wl = cpuWakeLock
            if (wl != null && !wl.isHeld) {
                try {
                    wl.acquire()
                } catch (se: SecurityException) {
                    android.util.Log.w("AndroidScreenWakeLock", "Missing WAKE_LOCK permission for PowerManager wake lock", se)
                }
            }
        } else {
            val wl = cpuWakeLock
            if (wl != null && wl.isHeld) {
                try {
                    wl.release()
                } catch (re: RuntimeException) {
                    android.util.Log.w("AndroidScreenWakeLock", "Failed releasing PowerManager wake lock", re)
                }
            }
        }
    }

    override fun dispose() {
        synchronized(lock) {
            if (isDisposed) return
            release()
            isDisposed = true
            cpuWakeLock = null
        }
    }
}
