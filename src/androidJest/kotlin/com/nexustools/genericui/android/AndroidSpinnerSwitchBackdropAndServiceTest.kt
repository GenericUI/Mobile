package com.nexustools.genericui.android

import android.content.Context
import android.graphics.Canvas
import android.os.Build
import android.view.TextureView
import android.view.View
import android.widget.FrameLayout
import android.widget.ProgressBar
import androidx.appcompat.widget.SwitchCompat
import com.nexustools.genericui.component.shell.Application
import com.nexustools.genericui.core.GenericUI
import com.nexustools.genericui.style.css.CssFilter
import com.nexustools.genericui.style.css.CssLength
import com.nexustools.knode.jest.dsl.JestSuite
import com.nexustools.knode.jest.dsl.JestSuiteNode
import com.nexustools.knode.jest.dsl.jestSuite
import com.nexustools.knode.jest.dsl.expect
import com.nexustools.genericui.tests.android.AndroidHostTestKit

private class TestThemeSwitchActivity : GenericUiFragmentActivity() {
    override fun createFragment(): com.nexustools.genericui.component.fragment.Fragment =
        com.nexustools.genericui.component.fragment.Fragment()
}

private class TestDummyBackgroundService : GenericUiAndroidService()

@JestSuite
val androidSpinnerSwitchBackdropAndServiceSuite: JestSuiteNode = jestSuite("AndroidSpinnerSwitchBackdropAndServiceTest") {
    lateinit var context: Context

    beforeEach {
        Application.current?.dispose()
        GenericUI.activeFactory = null
        context = AndroidHostTestKit.application()
        AndroidViewHandle.activeContext = context
        AndroidPreferenceStoreImpl.applicationContext = context
    }

    afterEach {
        Application.current?.dispose()
        GenericUI.activeFactory = null
        AndroidViewHandle.activeContext = null
        AndroidPreferenceStoreImpl.applicationContext = null
    }

    it("serviceInitializationDoesNotOverwriteLiveActivityActiveContext") {
        val controller = AndroidHostTestKit.buildActivity(TestThemeSwitchActivity::class.java).setup()
        try {
            val activity = controller.get()
            AndroidHostTestKit.idleLooper(activity.mainLooper)
            expect(AndroidViewHandle.activeContext === activity).toBe(true)

            val svcController = AndroidHostTestKit.buildService(TestDummyBackgroundService::class.java).create()
            try {
                AndroidHostTestKit.idleLooper(activity.mainLooper)
                expect(AndroidViewHandle.activeContext === activity).toBe(true)
                expect(AndroidPreferenceStoreImpl.applicationContext).toBeNotNull()
            } finally {
                svcController.destroy()
            }
        } finally {
            controller.pause().stop().destroy()
        }
    }

    it("switchCompatMeasuresCleanlyInsideFlexContainerWithUnthemedAndThemedContexts") {
        // Even if activeContext points to unthemed Application, SwitchCompat must not NPE on measure
        val switchImpl = AndroidCheckboxImpl(switchStyle = true)
        switchImpl.setLabel("Optical Audio Receiver")
        val flex = AndroidFlexContainerView(context)
        val switchView = (switchImpl.ensureAndroidView(context) as? SwitchCompat)
            .also { expect(it).toBeNotNull() }!!
        expect(switchView.showText).toBe(false)
        expect(switchView.textOn).toBeNotNull()
        expect(switchView.textOff).toBeNotNull()

        flex.addView(switchView)
        flex.measure(
            View.MeasureSpec.makeMeasureSpec(800, View.MeasureSpec.AT_MOST),
            View.MeasureSpec.makeMeasureSpec(400, View.MeasureSpec.AT_MOST)
        )
        flex.layout(0, 0, flex.measuredWidth, flex.measuredHeight)
        expect(switchView.measuredWidth > 0).toBe(true)
        expect(switchView.measuredHeight > 0).toBe(true)
    }

    it("spinnerHonorLargeExplicitDimensionsPast48dpAndClearsMaxSizeBounds") {
        val spinner = AndroidSpinnerImpl()
        spinner.applyPreferredSizeInternal(com.nexustools.genericui.geometry.Size(76, 76))
        val flex = AndroidFlexContainerView(context)
        val pb = (spinner.ensureAndroidView(context) as? ProgressBar)
            .also { expect(it).toBeNotNull() }!!
        val lp = AndroidFlexContainerView.buildLayoutParamsFor(spinner.nativeWidget)
        flex.addView(pb, lp)
        flex.measure(
            View.MeasureSpec.makeMeasureSpec(400, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(400, View.MeasureSpec.EXACTLY)
        )
        val expectedPx = AndroidViewHandle.dpToPx(76)
        expect(pb.measuredWidth).toEqual(expectedPx)
        expect(pb.measuredHeight).toEqual(expectedPx)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            expect(pb.maxWidth).toEqual(Int.MAX_VALUE)
            expect(pb.maxHeight).toEqual(Int.MAX_VALUE)
        }
    }

    it("textureBackdropCacheRegistersRelayWithoutSyncGetBitmapAndStopsWhenAncestorHidden") {
        val activityController = AndroidHostTestKit.buildActivity(TestThemeSwitchActivity::class.java).setup()
        try {
            val activity = activityController.get()
            val root = FrameLayout(activity)
            val textureView = TextureView(activity)
            val hudAncestor = FrameLayout(activity).apply {
                alpha = 1f
                visibility = View.VISIBLE
            }
            val glassHost = View(activity)
            hudAncestor.addView(glassHost, FrameLayout.LayoutParams(120, 60))
            root.addView(textureView, FrameLayout.LayoutParams(400, 300))
            root.addView(hudAncestor, FrameLayout.LayoutParams(400, 300))
            activity.setContentView(root)
            AndroidHostTestKit.idleLooper(activity.mainLooper)

            root.measure(
                View.MeasureSpec.makeMeasureSpec(400, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(300, View.MeasureSpec.EXACTLY)
            )
            root.layout(0, 0, 400, 300)

            val blurCtrl = AndroidHardwareBackdropBlurController(glassHost).apply {
                backdropFilter = CssFilter.blur(CssLength.px(12f))
            }
            expect(blurCtrl.isActivelyVisibleForBackdrop()).toBe(true)

            val bmp = android.graphics.Bitmap.createBitmap(120, 60, android.graphics.Bitmap.Config.ARGB_8888)
            blurCtrl.drawBackdropIfActive(Canvas(bmp))
            expect(AndroidTextureBackdropSnapshotCache.hasEntryFor(textureView)).toBe(true)

            // Fading ancestor HUD (how YoutubePlayerOverlay hides chrome) must disable backdrop capture
            hudAncestor.alpha = 0f
            expect(blurCtrl.isActivelyVisibleForBackdrop()).toBe(false)

            hudAncestor.alpha = 1f
            expect(blurCtrl.isActivelyVisibleForBackdrop()).toBe(true)

            // Suppressing capture & invalidating cache clears any stale snapshot for source switches
            AndroidTextureBackdropSnapshotCache.setCaptureSuppressed(textureView, true)
            AndroidTextureBackdropSnapshotCache.invalidate(textureView)
            expect(AndroidTextureBackdropSnapshotCache.getCachedBitmap(textureView)).toBeNull()
            AndroidTextureBackdropSnapshotCache.setCaptureSuppressed(textureView, false)

            blurCtrl.release()
            bmp.recycle()
        } finally {
            activityController.pause().stop().destroy()
        }
    }
}
