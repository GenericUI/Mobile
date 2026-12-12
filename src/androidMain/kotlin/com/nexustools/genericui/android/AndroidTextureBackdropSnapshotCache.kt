package com.nexustools.genericui.android

import android.graphics.Bitmap
import android.graphics.SurfaceTexture
import android.os.SystemClock
import android.view.TextureView
import java.lang.ref.WeakReference
import java.util.WeakHashMap
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Shared, throttled, asynchronous [TextureView] snapshot cache for backdrop-blur hosts.
 *
 * Ensures multiple frosted overlay views over a single [TextureView] share one downsampled bitmap,
 * never call `TextureView.getBitmap()` synchronously during `onDraw`/`dispatchDraw`, avoid captures
 * while all observers are effectively hidden, and retain the last valid frame if capture fails.
 */
object AndroidTextureBackdropSnapshotCache {

    private const val MAX_SNAPSHOT_SIDE_PX: Int = 160
    private const val BASE_CAPTURE_INTERVAL_MS: Long = 100L
    private const val MAX_BACKOFF_SHIFT: Int = 4

    private class SnapshotEntry(
        textureView: TextureView
    ) {
        val textureRef = WeakReference(textureView)
        var cachedBitmap: Bitmap? = null
        var scratchBitmap: Bitmap? = null
        var lastCaptureElapsedMs: Long = 0L
        var consecutiveFailures: Int = 0
        var captureScheduled: Boolean = false
        var captureSuppressed: Boolean = false
        val observers = LinkedHashSet<WeakReference<AndroidHardwareBackdropBlurController>>()

        val captureRunnable = Runnable {
            captureScheduled = false
            val tv = textureRef.get() ?: return@Runnable
            performScheduledCapture(tv, this)
        }
    }

    private val lock = Any()
    private val entries = WeakHashMap<TextureView, SnapshotEntry>()

    fun registerObserver(
        tv: TextureView,
        controller: AndroidHardwareBackdropBlurController
    ) {
        synchronized(lock) {
            val entry = entries.getOrPut(tv) { SnapshotEntry(tv) }
            pruneObservers(entry)
            if (entry.observers.none { it.get() === controller }) {
                entry.observers.add(WeakReference(controller))
            }
        }
        val existing = tv.surfaceTextureListener
        if (existing is SurfaceUpdateRelayListener) {
            existing.bindTextureView(tv)
        } else {
            tv.surfaceTextureListener = SurfaceUpdateRelayListener(existing, WeakReference(tv))
        }
    }

    fun unregisterObserver(
        tv: TextureView,
        controller: AndroidHardwareBackdropBlurController
    ) {
        val entryToCleanup: SnapshotEntry?
        synchronized(lock) {
            val entry = entries[tv] ?: return
            entry.observers.removeAll { it.get() == null || it.get() === controller }
            if (entry.observers.isEmpty()) {
                entries.remove(tv)
                entryToCleanup = entry
            } else {
                entryToCleanup = null
            }
        }
        if (entryToCleanup != null) {
            entryToCleanup.captureScheduled = false
            try {
                tv.removeCallbacks(entryToCleanup.captureRunnable)
            } catch (_: Throwable) {
            }
            recycleEntryBitmaps(entryToCleanup)
        }
    }

    fun getCachedBitmap(tv: TextureView): Bitmap? {
        val entry: SnapshotEntry
        var shouldSchedule = false
        val cached: Bitmap?
        synchronized(lock) {
            entry = entries.getOrPut(tv) { SnapshotEntry(tv) }
            if (entry.captureSuppressed) return null
            cached = entry.cachedBitmap?.takeIf { !it.isRecycled }
            if (cached == null || isSnapshotStaleLocked(entry, SystemClock.elapsedRealtime())) {
                shouldSchedule = hasVisibleObserverLocked(entry)
            }
        }
        if (shouldSchedule) {
            scheduleCaptureIfNeeded(tv, entry)
        }
        return cached
    }

    fun setCaptureSuppressed(tv: TextureView, suppressed: Boolean) {
        val entry: SnapshotEntry
        val shouldSchedule: Boolean
        val runnableToCancel: Runnable?
        synchronized(lock) {
            entry = entries[tv] ?: if (suppressed) {
                entries.getOrPut(tv) { SnapshotEntry(tv) }
            } else {
                return
            }
            if (entry.captureSuppressed == suppressed) return
            entry.captureSuppressed = suppressed
            if (suppressed) {
                entry.captureScheduled = false
                runnableToCancel = entry.captureRunnable
                shouldSchedule = false
            } else {
                runnableToCancel = null
                shouldSchedule = hasVisibleObserverLocked(entry)
            }
        }
        if (runnableToCancel != null) {
            try { tv.removeCallbacks(runnableToCancel) } catch (_: Throwable) {}
        }
        if (shouldSchedule) {
            scheduleCaptureIfNeeded(tv, entry)
        }
    }

    fun invalidate(tv: TextureView) {
        val observersCopy: List<AndroidHardwareBackdropBlurController>
        val bitmapToRecycle: Bitmap?
        val runnableToCancel: Runnable
        synchronized(lock) {
            val entry = entries[tv] ?: return
            pruneObservers(entry)
            bitmapToRecycle = entry.cachedBitmap
            entry.cachedBitmap = null
            entry.lastCaptureElapsedMs = 0L
            entry.consecutiveFailures = 0
            entry.captureScheduled = false
            runnableToCancel = entry.captureRunnable
            observersCopy = entry.observers.mapNotNull { it.get() }.filter { it.isActivelyVisibleForBackdrop() }
        }
        try { tv.removeCallbacks(runnableToCancel) } catch (_: Throwable) {}
        if (bitmapToRecycle != null && !bitmapToRecycle.isRecycled) {
            try { bitmapToRecycle.recycle() } catch (_: Throwable) {}
        }
        for (observer in observersCopy) {
            observer.onObservedTextureFrameUpdated()
        }
    }

    internal fun onTextureFrameAvailable(tv: TextureView) {
        val entry: SnapshotEntry
        val shouldSchedule: Boolean
        synchronized(lock) {
            entry = entries[tv] ?: return
            pruneObservers(entry)
            shouldSchedule = !entry.captureSuppressed && hasVisibleObserverLocked(entry)
        }
        if (shouldSchedule) {
            scheduleCaptureIfNeeded(tv, entry)
        }
    }

    internal fun hasEntryFor(tv: TextureView): Boolean = synchronized(lock) { entries.containsKey(tv) }

    internal fun snapshotCaptureIntervalMs(consecutiveFailures: Int): Long =
        BASE_CAPTURE_INTERVAL_MS * (1L shl consecutiveFailures.coerceIn(0, MAX_BACKOFF_SHIFT))

    private fun isSnapshotStaleLocked(entry: SnapshotEntry, nowMs: Long): Boolean {
        if (entry.lastCaptureElapsedMs <= 0L) return true
        val intervalMs = snapshotCaptureIntervalMs(entry.consecutiveFailures)
        return (nowMs - entry.lastCaptureElapsedMs) >= intervalMs
    }

    private fun hasVisibleObserverLocked(entry: SnapshotEntry): Boolean =
        entry.observers.any { ref -> ref.get()?.isActivelyVisibleForBackdrop() == true }

    private fun pruneObservers(entry: SnapshotEntry) {
        entry.observers.removeAll { it.get() == null }
    }

    private fun scheduleCaptureIfNeeded(tv: TextureView, entry: SnapshotEntry) {
        if (!tv.isAttachedToWindow || !tv.isAvailable || tv.width <= 0 || tv.height <= 0) {
            return
        }
        val delayMs: Long
        synchronized(lock) {
            if (entry.captureSuppressed || entry.captureScheduled) return
            if (!hasVisibleObserverLocked(entry)) return
            val nowMs = SystemClock.elapsedRealtime()
            val intervalMs = snapshotCaptureIntervalMs(entry.consecutiveFailures)
            delayMs = if (entry.lastCaptureElapsedMs <= 0L) {
                0L
            } else {
                (intervalMs - (nowMs - entry.lastCaptureElapsedMs)).coerceAtLeast(0L)
            }
            entry.captureScheduled = true
        }
        val posted = try {
            if (delayMs <= 0L) {
                tv.postOnAnimation(entry.captureRunnable)
                true
            } else {
                tv.postDelayed(entry.captureRunnable, delayMs)
            }
        } catch (_: Throwable) {
            false
        }
        if (!posted) {
            synchronized(lock) {
                entry.captureScheduled = false
            }
        }
    }

    private fun performScheduledCapture(tv: TextureView, entry: SnapshotEntry) {
        if (!tv.isAttachedToWindow || !tv.isAvailable || tv.width <= 0 || tv.height <= 0) {
            return
        }
        val observersCopy: List<AndroidHardwareBackdropBlurController>
        val scratch: Bitmap
        synchronized(lock) {
            if (entries[tv] !== entry || entry.captureSuppressed) return
            pruneObservers(entry)
            observersCopy = entry.observers.mapNotNull { it.get() }.filter { it.isActivelyVisibleForBackdrop() }
            if (observersCopy.isEmpty()) return

            val tw = tv.width
            val th = tv.height
            val scale = if (max(tw, th) > MAX_SNAPSHOT_SIDE_PX) {
                MAX_SNAPSHOT_SIDE_PX.toFloat() / max(tw, th).toFloat()
            } else {
                1f
            }
            val capW = max(1, (tw * scale).roundToInt())
            val capH = max(1, (th * scale).roundToInt())
            var candidate = entry.scratchBitmap
            if (candidate == null || candidate.width != capW || candidate.height != capH || candidate.isRecycled) {
                candidate?.let { old -> if (!old.isRecycled) old.recycle() }
                candidate = Bitmap.createBitmap(capW, capH, Bitmap.Config.ARGB_8888)
                entry.scratchBitmap = candidate
            }
            scratch = candidate
        }

        val captured = try {
            tv.getBitmap(scratch)
        } catch (_: Throwable) {
            null
        }

        val nowMs = SystemClock.elapsedRealtime()
        var notifyObservers = false
        synchronized(lock) {
            if (entries[tv] !== entry) return
            entry.lastCaptureElapsedMs = nowMs
            if (captured != null && !captured.isRecycled) {
                if (captured === entry.scratchBitmap) {
                    val prevCached = entry.cachedBitmap
                    entry.cachedBitmap = captured
                    entry.scratchBitmap = prevCached?.takeIf { !it.isRecycled }
                } else {
                    val prevCached = entry.cachedBitmap
                    if (prevCached !== captured && prevCached != null && !prevCached.isRecycled) {
                        prevCached.recycle()
                    }
                    entry.cachedBitmap = captured
                }
                entry.consecutiveFailures = 0
                notifyObservers = true
            } else {
                entry.consecutiveFailures += 1
            }
        }

        if (notifyObservers) {
            for (observer in observersCopy) {
                observer.onObservedTextureFrameUpdated()
            }
        }
    }

    private fun recycleEntryBitmaps(entry: SnapshotEntry) {
        val prevCached = entry.cachedBitmap
        val prevScratch = entry.scratchBitmap
        entry.cachedBitmap = null
        entry.scratchBitmap = null
        if (prevCached != null && !prevCached.isRecycled) {
            try { prevCached.recycle() } catch (_: Throwable) {}
        }
        if (prevScratch != null && prevScratch !== prevCached && !prevScratch.isRecycled) {
            try { prevScratch.recycle() } catch (_: Throwable) {}
        }
    }

    private class SurfaceUpdateRelayListener(
        private val delegate: TextureView.SurfaceTextureListener?,
        private var textureRef: WeakReference<TextureView>
    ) : TextureView.SurfaceTextureListener {

        fun bindTextureView(tv: TextureView) {
            if (textureRef.get() !== tv) {
                textureRef = WeakReference(tv)
            }
        }

        override fun onSurfaceTextureAvailable(surface: SurfaceTexture, width: Int, height: Int) {
            delegate?.onSurfaceTextureAvailable(surface, width, height)
            textureRef.get()?.let { onTextureFrameAvailable(it) }
        }

        override fun onSurfaceTextureSizeChanged(surface: SurfaceTexture, width: Int, height: Int) {
            delegate?.onSurfaceTextureSizeChanged(surface, width, height)
            textureRef.get()?.let { onTextureFrameAvailable(it) }
        }

        override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean {
            return delegate?.onSurfaceTextureDestroyed(surface) ?: true
        }

        override fun onSurfaceTextureUpdated(surface: SurfaceTexture) {
            delegate?.onSurfaceTextureUpdated(surface)
            textureRef.get()?.let { onTextureFrameAvailable(it) }
        }
    }
}
