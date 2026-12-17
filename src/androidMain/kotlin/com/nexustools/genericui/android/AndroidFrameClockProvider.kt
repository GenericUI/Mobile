package com.nexustools.genericui.android

import android.os.Handler
import android.os.Looper
import android.view.Choreographer
import com.nexustools.genericui.core.Disposable
import kotlin.concurrent.Volatile

/**
 * Registry providing the active [AndroidFrameClock] used by Android VBlank-driven components.
 */
object AndroidFrameClockProvider {
    @Volatile
    private var customClock: AndroidFrameClock? = null

    @Volatile
    private var hostEnvironmentDefaultClock: AndroidFrameClock? = null

    private val productionClock: AndroidFrameClock = ChoreographerAndroidFrameClock()

    fun getClock(): AndroidFrameClock = customClock ?: hostEnvironmentDefaultClock ?: productionClock

    fun hasCustomClock(): Boolean = customClock != null

    fun overrideForTesting(clock: AndroidFrameClock) {
        customClock = clock
    }

    fun reset() {
        customClock = null
    }

    fun installHostEnvironmentDefaultClock(clock: AndroidFrameClock?) {
        hostEnvironmentDefaultClock = clock
    }

    private class ChoreographerAndroidFrameClock : AndroidFrameClock {
        override fun scheduleFrame(onFrame: (timestampMs: Double) -> Unit): Disposable {
            val mainLooper = Looper.getMainLooper()
                ?: error("Choreographer requires a prepared main Looper; install a test clock via AndroidFrameClockProvider.overrideForTesting.")
            var cancelled = false
            var postedCallback: Choreographer.FrameCallback? = null
            val frameCallback = Choreographer.FrameCallback { frameTimeNanos ->
                if (!cancelled) {
                    onFrame(frameTimeNanos / 1_000_000.0)
                }
            }
            val postCallback = {
                if (!cancelled) {
                    postedCallback = frameCallback
                    Choreographer.getInstance().postFrameCallback(frameCallback)
                }
            }
            if (Thread.currentThread() === mainLooper.thread) {
                postCallback()
            } else {
                Handler(mainLooper).post(postCallback)
            }
            return object : Disposable {
                override var isDisposed: Boolean = false
                override fun dispose() {
                    if (isDisposed) return
                    isDisposed = true
                    cancelled = true
                    val cb = postedCallback ?: return
                    if (Thread.currentThread() === mainLooper.thread) {
                        Choreographer.getInstance().removeFrameCallback(cb)
                    } else {
                        Handler(mainLooper).post {
                            Choreographer.getInstance().removeFrameCallback(cb)
                        }
                    }
                }
            }
        }
    }
}
