package com.nexustools.genericui.android

import com.nexustools.genericui.core.Disposable

/**
 * Abstraction over Android display frame scheduling for VBlank-synchronized canvas rendering.
 *
 * Production execution uses [android.view.Choreographer], whereas unit tests can inject
 * a deterministic clock via [AndroidFrameClockProvider].
 */
interface AndroidFrameClock {
    /**
     * Requests a callback on the next frame, receiving the frame timestamp in milliseconds.
     */
    fun scheduleFrame(onFrame: (timestampMs: Double) -> Unit): Disposable
}
