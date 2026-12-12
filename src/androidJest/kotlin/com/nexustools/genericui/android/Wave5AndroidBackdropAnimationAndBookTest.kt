package com.nexustools.genericui.android

import android.content.Context
import android.graphics.Color
import android.graphics.RenderNode
import android.graphics.SurfaceTexture
import android.graphics.drawable.ColorDrawable
import android.os.Looper
import android.view.TextureView
import android.view.View
import android.view.View.MeasureSpec
import com.nexustools.genericui.animation.AnimationSpec
import com.nexustools.genericui.animation.Animator
import com.nexustools.genericui.component.shell.Application
import com.nexustools.genericui.core.GenericUI
import com.nexustools.genericui.core.NativeFactory
import com.nexustools.genericui.enums.document.PrintPageOrientation
import com.nexustools.genericui.enums.document.PrintPageSize
import com.nexustools.genericui.event.PointerDragManager
import com.nexustools.genericui.event.PopupMouseCaptureManager
import com.nexustools.genericui.style.css.CssFilter
import com.nexustools.genericui.style.css.CssLength
import com.nexustools.genericui.style.transition.CssTimingFunction
import com.nexustools.knode.jest.dsl.JestSuite
import com.nexustools.knode.jest.dsl.JestSuiteNode
import com.nexustools.knode.jest.dsl.expect
import com.nexustools.knode.jest.dsl.jestSuite
import com.nexustools.genericui.tests.android.AndroidHostTestKit
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

private class Wave5BackdropHostActivity : GenericUiFragmentActivity() {
    override fun createFragment() = com.nexustools.genericui.component.fragment.Fragment()
}

@JestSuite
val wave5AndroidBackdropAnimationAndBookSuite: JestSuiteNode = jestSuite("Wave5AndroidBackdropAnimationAndBookTest") {
    lateinit var context: Context
    var savedActiveFactory: NativeFactory? = null

    fun cleanupStaticState() {
        Animator.cancelAllAnimations()
        AndroidHostTestKit.resetChoreographer()
        Application.current?.dispose()
        GenericUI.activeFactory = savedActiveFactory
        AndroidActivityRegistry.clear()
        AndroidViewHandle.activeContext = null
        AndroidPreferenceStoreImpl.applicationContext = null
        AndroidFileBrowserDialogImpl.activeHostActivity = null
        AndroidFileBrowserDialogImpl.activeDialogInstance = null
        PopupMouseCaptureManager.clear()
        PointerDragManager.cancelActiveDrag()
    }

    beforeEach {
        savedActiveFactory = GenericUI.activeFactory
        cleanupStaticState()
        context = AndroidHostTestKit.application()
        AndroidViewHandle.activeContext = context
        AndroidPreferenceStoreImpl.applicationContext = context
    }

    afterEach {
        cleanupStaticState()
    }

    it("androidAnimationNativeImplCoversPreStartCancelBackgroundVBlankAndDisposeWithScheduledFrame") {
        val scheduler = AndroidAnimationNativeImpl { context }
        try {
            // Cancel on background thread BEFORE main looper runs startOnMain
            AndroidHostTestKit.setChoreographerPaused(true)
            val cancelLatch = CountDownLatch(1)
            var finishedState: Boolean? = null
            val startLatch = CountDownLatch(1)
            Thread {
                val handle = scheduler.startAnimation(
                    spec = AnimationSpec(durationMs = 250, timingFunction = CssTimingFunction.LINEAR),
                    target = null,
                    onUpdate = {},
                    onComplete = {
                        finishedState = it
                        cancelLatch.countDown()
                    }
                )
                handle.cancel()
                startLatch.countDown()
            }.start()
            expect(startLatch.await(2, TimeUnit.SECONDS)).toBe(true)
            AndroidHostTestKit.idleMainLooper()
            expect(cancelLatch.await(2, TimeUnit.SECONDS)).toBe(true)
            expect(finishedState).toEqual(true)

            // Schedule VBlank from background thread while Choreographer is paused, then dispose while frameScheduled == true
            val vblankLatch = CountDownLatch(1)
            var watcherId = -1
            Thread {
                watcherId = scheduler.watchVBlank { _, _, _ -> }
                vblankLatch.countDown()
            }.start()
            expect(vblankLatch.await(2, TimeUnit.SECONDS)).toBe(true)
            AndroidHostTestKit.idleMainLooper()
            expect(scheduler.isChoreographerFrameScheduled).toBe(true)
            scheduler.dispose()
            expect(scheduler.isChoreographerFrameScheduled).toBe(false)
            scheduler.unwatchVBlank(watcherId)
        } finally {
            AndroidHostTestKit.resetChoreographer()
            scheduler.dispose()
        }

        // Null-context refresh rate fallback
        val noCtxScheduler = AndroidAnimationNativeImpl { null }
        expect(noCtxScheduler.getRefreshRateHz()).toEqual(60.0)
        noCtxScheduler.dispose()
    }

    it("androidHardwareBackdropBlurAndTextureSnapshotCacheCoverHardwareApi31LayeredZOrderAndCapture") {
        val controller = AndroidHostTestKit.buildActivity(Wave5BackdropHostActivity::class.java).setup()
        try {
            val activity = controller.get()
            AndroidHostTestKit.idleMainLooper()

            // Layered AndroidFlexContainerView root with z-indexed sibling + TextureView
            val layeredRoot = AndroidFlexContainerView(activity).apply {
                isLayered = true
            }
            val tv = TextureView(activity)
            val texSurface = SurfaceTexture(0)
            tv.setSurfaceTexture(texSurface)
            layeredRoot.addView(
                tv,
                AndroidFlexContainerView.LayoutParams(120, 120).apply {
                    isLayerItem = true
                    layerZIndex = 1
                }
            )
            val bgBox = View(activity).apply { setBackgroundColor(Color.RED) }
            layeredRoot.addView(
                bgBox,
                AndroidFlexContainerView.LayoutParams(120, 120).apply {
                    isLayerItem = true
                    layerZIndex = 0
                }
            )
            val blurView = AndroidFlexContainerView(activity).apply {
                backdropBlurPx = 8f
                backdropCornerRadiusPx = 10f
                backdropFilter = CssFilter(blur = CssLength.px(8f), brightness = 1.1f)
                backdropOverlayDrawable = ColorDrawable(Color.argb(30, 255, 255, 255))
            }
            layeredRoot.addView(
                blurView,
                AndroidFlexContainerView.LayoutParams(80, 60).apply {
                    isLayerItem = true
                    layerZIndex = 2
                }
            )
            activity.setContentView(layeredRoot)
            layeredRoot.measure(
                MeasureSpec.makeMeasureSpec(120, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(120, MeasureSpec.EXACTLY)
            )
            layeredRoot.layout(0, 0, 120, 120)
            blurView.layout(20, 20, 100, 80)

            // Hardware RecordingCanvas exercises drawHardwareApi31 (RenderNode + RenderEffect) + layered z-order
            val hostNode = RenderNode("Wave5BlurHost")
            hostNode.setPosition(0, 0, 120, 120)
            val recCanvas = hostNode.beginRecording(120, 120)
            try {
                layeredRoot.draw(recCanvas)
            } finally {
                hostNode.endRecording()
            }
            hostNode.discardDisplayList()

            // Exercise AndroidTextureBackdropSnapshotCache suppression, detached capture, and multi-observer unregister
            val detachedTv = TextureView(activity)
            AndroidTextureBackdropSnapshotCache.setCaptureSuppressed(detachedTv, false)
            AndroidTextureBackdropSnapshotCache.setCaptureSuppressed(detachedTv, true)
            expect(AndroidTextureBackdropSnapshotCache.hasEntryFor(detachedTv)).toBe(true)
            AndroidTextureBackdropSnapshotCache.setCaptureSuppressed(detachedTv, false)

            val secondObserver = AndroidHardwareBackdropBlurController(bgBox)
            AndroidTextureBackdropSnapshotCache.registerObserver(tv, secondObserver)
            AndroidTextureBackdropSnapshotCache.getCachedBitmap(tv)
            AndroidHostTestKit.idleLooperFor(Looper.getMainLooper(), 150L)

            // Unregister one observer while another remains (covers entryToCleanup = null branch)
            AndroidTextureBackdropSnapshotCache.unregisterObserver(tv, secondObserver)
            expect(AndroidTextureBackdropSnapshotCache.hasEntryFor(tv)).toBe(true)

            blurView.backdropController.release()
            secondObserver.release()
            texSurface.release()
        } finally {
            controller.pause().stop().destroy()
        }
    }

    it("androidBookContainerImplHandlesNullAndContextPrintPaths") {
        AndroidViewHandle.activeContext = null
        AndroidPreferenceStoreImpl.applicationContext = null
        val nullBook = AndroidBookContainerImpl(null)
        expect(nullBook.printBook("NoCtxBook", PrintPageSize.LETTER, PrintPageOrientation.PORTRAIT, 10f)).toBe(true)
        nullBook.dispose()

        AndroidViewHandle.activeContext = context
        AndroidPreferenceStoreImpl.applicationContext = context
        val book = AndroidBookContainerImpl(context)
        book.setDocumentTitle("Wave5Book")
        expect(book.printBook("Wave5Book", PrintPageSize.B5, PrintPageOrientation.LANDSCAPE, 8f)).toBe(true)
        book.dispose()
    }
}
