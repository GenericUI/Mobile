package com.nexustools.genericui.android

import android.content.res.Configuration
import android.view.View
import com.nexustools.genericui.component.fragment.Fragment
import com.nexustools.genericui.component.fragment.helper.CompactChromePlacement
import com.nexustools.genericui.component.fragment.helper.TabItemSpec
import com.nexustools.genericui.component.fragment.helper.TabbedChromeMode
import com.nexustools.genericui.component.fragment.helper.TabbedFragment
import com.nexustools.genericui.component.fragment.helper.TabbedFragmentConfig
import com.nexustools.genericui.component.layout.Container
import com.nexustools.genericui.component.shell.Application
import com.nexustools.genericui.core.GenericUI
import com.nexustools.genericui.geometry.Size
import com.nexustools.genericui.mobile.layout.MobileAdaptiveFragmentCoordinator
import com.nexustools.genericui.mobile.layout.MobileDeviceFormFactor
import com.nexustools.genericui.tests.android.AndroidHostTestKit
import com.nexustools.genericui.window.WindowConfiguration
import com.nexustools.knode.jest.dsl.JestSuite
import com.nexustools.knode.jest.dsl.JestSuiteNode
import com.nexustools.knode.jest.dsl.expect
import com.nexustools.knode.jest.dsl.jestSuite
import kotlin.math.roundToInt

private class FoldableHybridTabbedFragment : TabbedFragment(
    config = TabbedFragmentConfig(
        chromeMode = TabbedChromeMode.HYBRID,
        mobileBreakpointWidthPx = 600,
        compactChromePlacement = CompactChromePlacement.TOP
    )
) {
    val recordedConfigs = mutableListOf<WindowConfiguration>()
    val recordedResizes = mutableListOf<Pair<Int, Int>>()

    init {
        openTab(
            TabItemSpec(
                tabId = "tab1",
                title = "Tab 1",
                fragmentFactory = { Fragment().apply { addChild(Container()) } }
            ),
            selectImmediately = true
        )
        openTab(
            TabItemSpec(
                tabId = "tab2",
                title = "Tab 2",
                fragmentFactory = { Fragment().apply { addChild(Container()) } }
            ),
            selectImmediately = false
        )
    }

    override fun onResize(viewportWidth: Int, viewportHeight: Int) {
        recordedResizes.add(viewportWidth to viewportHeight)
        super.onResize(viewportWidth, viewportHeight)
    }

    override fun onConfigurationChanged(newConfig: WindowConfiguration) {
        recordedConfigs.add(newConfig)
        super.onConfigurationChanged(newConfig)
    }
}

private class FoldableResizeTestActivity : GenericUiFragmentActivity() {
    val tabbedFragment: FoldableHybridTabbedFragment = FoldableHybridTabbedFragment()

    override fun createFragment(): Fragment = tabbedFragment
}

@JestSuite
val androidFoldableResizeConfigurationSuite: JestSuiteNode = jestSuite("AndroidFoldableResizeConfigurationTest") {

    beforeEach {
        Application.current?.dispose()
        GenericUI.activeFactory = null
        AndroidViewHandle.activeContext = null
        AndroidPreferenceStoreImpl.applicationContext = null
        AndroidFileBrowserDialogImpl.activeHostActivity = null
        AndroidActivityRegistry.clear()
        AndroidHostTestKit.setQualifiers("w412dp-h915dp-420dpi")
    }

    afterEach {
        AndroidHostTestKit.setQualifiers("w320dp-h470dp-mdpi")
        Application.current?.dispose()
        GenericUI.activeFactory = null
        AndroidViewHandle.activeContext = null
        AndroidPreferenceStoreImpl.applicationContext = null
        AndroidFileBrowserDialogImpl.activeHostActivity = null
        AndroidActivityRegistry.clear()
    }

    it("foldableViewportTransitions412To840To412At2625DensityToggleTabbedHybridCollapseAndExpand") {
        val density = 2.625f
        val phoneWidthPx = (412f * density).roundToInt() // 1082px -> 412dp
        val phoneHeightPx = (915f * density).roundToInt() // 2402px -> 915dp
        val unfoldedWidthPx = (840f * density).roundToInt() // 2205px -> 840dp
        val unfoldedHeightPx = (800f * density).roundToInt() // 2100px -> 800dp

        // Verify coordinator evaluation directly at 2.625f density
        val coordinator = MobileAdaptiveFragmentCoordinator()
        val phoneEval = coordinator.evaluateConfiguration(phoneWidthPx, phoneHeightPx, density)
        expect(phoneEval.widthDp).toEqual(412)
        expect(coordinator.formFactor).toEqual(MobileDeviceFormFactor.PHONE)

        val tabletEval = coordinator.evaluateConfiguration(unfoldedWidthPx, unfoldedHeightPx, density)
        expect(tabletEval.widthDp).toEqual(840)
        expect(tabletEval.heightDp).toEqual(800)
        expect(coordinator.formFactor).toEqual(MobileDeviceFormFactor.FOLDABLE_UNFOLDED)

        val controller = AndroidHostTestKit.buildActivity(FoldableResizeTestActivity::class.java).setup()
        try {
            val activity = controller.get()
            AndroidHostTestKit.idleLooper(activity.mainLooper)

            val frag = activity.tabbedFragment

            expect(frag.recordedConfigs.last().widthDp).toEqual(412)
            expect(frag.recordedResizes.last()).toEqual(412 to 915)
            expect(frag.isCompactHybridChromeActive).toBe(true)
            expect(frag.compactChromeBarContainer.isVisible).toBe(true)
            expect(frag.desktopTabStripContainer.isVisible).toBe(false)

            // Unfold to 840dp (2205px @ 2.625f) via Robolectric ViewRootImpl resize -> expands HYBRID chrome
            AndroidHostTestKit.setQualifiers("w840dp-h800dp-420dpi")
            AndroidHostTestKit.dispatchWindowResized(activity)
            AndroidHostTestKit.idleLooper(activity.mainLooper)

            expect(frag.recordedConfigs.last().widthDp).toEqual(840)
            expect(frag.recordedResizes.last()).toEqual(840 to 800)
            expect(frag.isCompactHybridChromeActive).toBe(false)
            expect(frag.desktopTabStripContainer.isVisible).toBe(true)
            expect(frag.compactChromeBarContainer.isVisible).toBe(false)

            // Redundant window resize at identical (840dp, 800dp) must deduplicate cleanly
            val countBeforeDup = frag.recordedResizes.size
            AndroidHostTestKit.dispatchWindowResized(activity)
            AndroidHostTestKit.idleLooper(activity.mainLooper)
            expect(frag.recordedResizes.size).toEqual(countBeforeDup)

            // Multi-window / configuration change back to 412dp collapses HYBRID chrome cleanly
            AndroidHostTestKit.setQualifiers("w412dp-h915dp-420dpi")
            AndroidHostTestKit.dispatchWindowResized(activity)
            val cfg = Configuration(activity.resources.configuration).apply {
                screenWidthDp = 412
                screenHeightDp = 915
                densityDpi = 420
            }
            activity.onMultiWindowModeChanged(false, cfg)
            AndroidHostTestKit.idleLooper(activity.mainLooper)

            expect(frag.recordedConfigs.last().widthDp).toEqual(412)
            expect(frag.recordedResizes.last()).toEqual(412 to 915)
            expect(frag.isCompactHybridChromeActive).toBe(true)
            expect(frag.compactChromeBarContainer.isVisible).toBe(true)
            expect(frag.desktopTabStripContainer.isVisible).toBe(false)

            // AndroidWindowImpl reports live density on resize
            val winImpl = AndroidWindowImpl()
            val winResizes = mutableListOf<WindowConfiguration>()
            winImpl.setOnWindowResize { winResizes.add(it) }
            winImpl.setWindowSize(Size(unfoldedWidthPx, unfoldedHeightPx))
            expect(winResizes.last().densityScale).toEqual(density)
            expect(winResizes.last().widthDp).toEqual(840)
        } finally {
            controller.pause().stop().destroy()
        }
    }
}
