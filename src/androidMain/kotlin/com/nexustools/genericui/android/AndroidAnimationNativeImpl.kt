package com.nexustools.genericui.android

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.Context
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.Choreographer
import android.view.Display
import android.view.WindowManager
import android.view.animation.LinearInterpolator
import android.view.animation.PathInterpolator
import com.nexustools.genericui.animation.AnimationSpec
import com.nexustools.genericui.core.NativeImpl
import com.nexustools.genericui.nativeimpl.system.DefaultAnimationNativeImpl
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Android (`:mobile:androidMain`) [com.nexustools.genericui.nativeimpl.system.AnimationNativeImpl]
 * backed by `android.animation.ValueAnimator` (with `PathInterpolator` / `LinearInterpolator`) for
 * timed animations and `android.view.Choreographer` (`frameTimeNanos / 1_000_000.0`) for VBlank
 * scheduling.
 *
 * Gracefully falls back to [DefaultAnimationNativeImpl]'s VBlank/virtual clock when running in
 * headless JVM host tests without a main `Looper` or when system animators are disabled.
 */
internal class AndroidAnimationNativeImpl(
    private val contextProvider: () -> Context? = {
        AndroidViewHandle.activeContext ?: AndroidPreferenceStoreImpl.applicationContext
    }
) : DefaultAnimationNativeImpl() {

    private val vblankLock = Any()
    private var wantsVBlankActive: Boolean = false
    private var frameScheduled: Boolean = false
    private var pendingDelayedPost: Runnable? = null
    private var lastFrameWallNs: Long = 0L
    private var rapidSyntheticFrameCount: Int = 0

    private val isRobolectricRuntime: Boolean by lazy {
        val fingerprintMatch = try {
            Build.FINGERPRINT?.equals("robolectric", ignoreCase = true) == true
        } catch (_: Throwable) {
            false
        }
        if (fingerprintMatch) return@lazy true
        try {
            Class.forName("org.robolectric.RuntimeEnvironment")
            true
        } catch (_: Throwable) {
            false
        }
    }

    internal val isChoreographerFrameScheduled: Boolean
        get() = synchronized(vblankLock) { frameScheduled }

    private val frameCallback = Choreographer.FrameCallback { frameTimeNanos ->
        val nowWallNs = System.nanoTime()
        var deferNextFrame = isRobolectricRuntime
        val shouldTick = synchronized(vblankLock) {
            frameScheduled = false
            val wallDelta = nowWallNs - lastFrameWallNs
            if (!deferNextFrame && lastFrameWallNs != 0L && wallDelta in 0L until 250_000L) {
                rapidSyntheticFrameCount++
                if (rapidSyntheticFrameCount >= 64) {
                    rapidSyntheticFrameCount = 0
                    deferNextFrame = true
                }
            } else {
                rapidSyntheticFrameCount = 0
            }
            lastFrameWallNs = nowWallNs
            wantsVBlankActive && !isDisposed
        }
        if (!shouldTick) return@FrameCallback
        onNativeVBlankTick(frameTimeNanos / 1_000_000.0)
        scheduleNextFrameIfNeeded(delayedFallback = deferNextFrame)
    }

    override fun getRefreshRateHz(): Double = try {
        val ctx = contextProvider()
        var resolved: Double? = null
        if (ctx != null) {
            val dm = ctx.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager
            val dmRate = dm?.getDisplay(Display.DEFAULT_DISPLAY)?.refreshRate?.toDouble()
            if (dmRate != null && dmRate > 0.0) {
                resolved = dmRate
            } else if (Build.VERSION.SDK_INT >= 30) {
                val dispRate = ctx.display?.refreshRate?.toDouble()
                if (dispRate != null && dispRate > 0.0) resolved = dispRate
            }
            if (resolved == null) {
                @Suppress("DEPRECATION")
                val wm = ctx.getSystemService(Context.WINDOW_SERVICE) as? WindowManager
                @Suppress("DEPRECATION")
                val wmRate = wm?.defaultDisplay?.refreshRate?.toDouble()
                if (wmRate != null && wmRate > 0.0) resolved = wmRate
            }
        }
        resolved ?: 60.0
    } catch (_: Throwable) {
        60.0
    }

    override fun startNativeTimedAnimation(
        id: Int,
        spec: AnimationSpec,
        target: NativeImpl<*>?,
        onProgress: (easedProgress: Float) -> Unit,
        onFinished: (cancelled: Boolean) -> Unit
    ): (() -> Unit)? {
        val mainLooper = try {
            Looper.getMainLooper()
        } catch (_: Throwable) {
            null
        } ?: return null
        val mainThread = try {
            mainLooper.thread
        } catch (_: Throwable) {
            null
        } ?: return null
        if (!mainThread.isAlive) return null
        if (!areNativeAnimatorsEnabled()) return null

        val cancelled = AtomicBoolean(false)
        val finished = AtomicBoolean(false)
        val animator = try {
            ValueAnimator.ofFloat(0f, 1f).apply {
                duration = spec.durationMs.toLong().coerceAtLeast(0L)
                startDelay = spec.delayMs.toLong().coerceAtLeast(0L)
                interpolator = if (spec.timingFunction.isLinear) {
                    LinearInterpolator()
                } else {
                    PathInterpolator(
                        spec.timingFunction.x1.coerceIn(0f, 1f),
                        spec.timingFunction.y1,
                        spec.timingFunction.x2.coerceIn(0f, 1f),
                        spec.timingFunction.y2
                    )
                }
                addUpdateListener { anim ->
                    if (!cancelled.get()) {
                        val value = (anim.animatedValue as? Float) ?: 0f
                        onProgress(value)
                    }
                }
                addListener(object : AnimatorListenerAdapter() {
                    private var wasCancelled = false

                    override fun onAnimationCancel(animation: Animator) {
                        wasCancelled = true
                    }

                    override fun onAnimationEnd(animation: Animator) {
                        if (finished.compareAndSet(false, true)) {
                            onFinished(wasCancelled || cancelled.get())
                        }
                    }
                })
            }
        } catch (_: Throwable) {
            null
        } ?: return null

        val startOnMain: () -> Unit = {
            if (!cancelled.get() && !isDisposed) {
                try {
                    animator.start()
                } catch (_: Throwable) {
                    if (finished.compareAndSet(false, true)) {
                        onFinished(true)
                    }
                }
            } else if (finished.compareAndSet(false, true)) {
                onFinished(true)
            }
        }

        if (Looper.myLooper() === mainLooper) {
            startOnMain()
        } else {
            val handler = try {
                Handler(mainLooper)
            } catch (_: Throwable) {
                null
            }
            if (handler == null || !handler.post(startOnMain)) {
                return null
            }
        }

        return {
            if (cancelled.compareAndSet(false, true)) {
                val cancelAction: () -> Unit = {
                    try {
                        animator.cancel()
                    } catch (err: IllegalStateException) {
                        android.util.Log.d("GenericUI", "Animator cancel skipped", err)
                    }
                    if (finished.compareAndSet(false, true)) {
                        onFinished(true)
                    }
                }
                if (Looper.myLooper() === mainLooper) {
                    cancelAction()
                } else {
                    val handler = try {
                        Handler(mainLooper)
                    } catch (_: Throwable) {
                        null
                    }
                    if (handler == null || !handler.post(cancelAction)) {
                        if (finished.compareAndSet(false, true)) {
                            onFinished(true)
                        }
                    }
                }
            }
        }
    }

    override fun onActiveVBlankWorkChanged(hasActiveWork: Boolean) {
        if (hasActiveWork && !isDisposed) {
            synchronized(vblankLock) {
                wantsVBlankActive = true
            }
            scheduleNextFrameIfNeeded()
        } else {
            val wasScheduled = synchronized(vblankLock) {
                wantsVBlankActive = false
                val prev = frameScheduled
                frameScheduled = false
                prev
            }
            if (wasScheduled) {
                removeChoreographerCallback()
            }
        }
    }

    private fun scheduleNextFrameIfNeeded(delayedFallback: Boolean = false) {
        val shouldSchedule = synchronized(vblankLock) {
            wantsVBlankActive && !isDisposed && !frameScheduled
        }
        if (!shouldSchedule) return
        val mainLooper = try {
            Looper.getMainLooper()
        } catch (_: Throwable) {
            null
        } ?: return
        val mainThread = try {
            mainLooper.thread
        } catch (_: Throwable) {
            null
        } ?: return
        if (!mainThread.isAlive) return

        val postCallback: () -> Unit = {
            val stillNeeded = synchronized(vblankLock) {
                if (wantsVBlankActive && !isDisposed && !frameScheduled) {
                    frameScheduled = true
                    true
                } else {
                    false
                }
            }
            if (stillNeeded) {
                val posted = try {
                    Choreographer.getInstance().postFrameCallback(frameCallback)
                    true
                } catch (_: Throwable) {
                    false
                }
                if (!posted) {
                    synchronized(vblankLock) {
                        frameScheduled = false
                    }
                }
            }
        }

        if (delayedFallback) {
            val minDelay = if (isRobolectricRuntime) 17L else 1L
            val delayMs = (1000.0 / getRefreshRateHz().coerceAtLeast(1.0)).toLong().coerceAtLeast(minDelay)
            try {
                val handler = Handler(mainLooper)
                val prev = synchronized(vblankLock) {
                    val existing = pendingDelayedPost
                    pendingDelayedPost = null
                    existing
                }
                if (prev != null) {
                    handler.removeCallbacks(prev)
                }
                val delayedRunnable = Runnable {
                    synchronized(vblankLock) {
                        pendingDelayedPost = null
                    }
                    postCallback()
                }
                synchronized(vblankLock) {
                    pendingDelayedPost = delayedRunnable
                }
                handler.postDelayed(delayedRunnable, delayMs)
            } catch (err: IllegalStateException) {
                android.util.Log.w("GenericUI", "Unable to schedule delayed Choreographer frame", err)
            }
        } else if (Looper.myLooper() === mainLooper) {
            postCallback()
        } else {
            try {
                Handler(mainLooper).post(postCallback)
            } catch (err: IllegalStateException) {
                android.util.Log.w("GenericUI", "Unable to post Choreographer frame callback", err)
            }
        }
    }

    private fun removeChoreographerCallback() {
        val pending = synchronized(vblankLock) {
            val p = pendingDelayedPost
            pendingDelayedPost = null
            p
        }
        val mainLooper = try {
            Looper.getMainLooper()
        } catch (_: Throwable) {
            null
        } ?: return
        val removeAction: () -> Unit = {
            if (pending != null) {
                try {
                    Handler(mainLooper).removeCallbacks(pending)
                } catch (err: IllegalStateException) {
                    android.util.Log.d("GenericUI", "Unable to remove pending frame runnable", err)
                }
            }
            try {
                Choreographer.getInstance().removeFrameCallback(frameCallback)
            } catch (err: IllegalStateException) {
                android.util.Log.d("GenericUI", "Unable to remove Choreographer callback", err)
            }
        }
        if (Looper.myLooper() === mainLooper) {
            removeAction()
        } else {
            try {
                Handler(mainLooper).post(removeAction)
            } catch (err: IllegalStateException) {
                android.util.Log.d("GenericUI", "Unable to post Choreographer callback removal", err)
            }
        }
    }

    private fun areNativeAnimatorsEnabled(): Boolean = try {
        if (Build.VERSION.SDK_INT >= 26) {
            ValueAnimator.areAnimatorsEnabled()
        } else {
            true
        }
    } catch (_: Throwable) {
        false
    }

    override fun dispose() {
        val needsCleanup = synchronized(vblankLock) {
            wantsVBlankActive = false
            val prevScheduled = frameScheduled
            val hasPending = pendingDelayedPost != null
            frameScheduled = false
            prevScheduled || hasPending
        }
        super.dispose()
        if (needsCleanup) {
            removeChoreographerCallback()
        }
    }
}
