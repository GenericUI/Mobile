package com.nexustools.genericui.mobile

import com.nexustools.genericui.component.fragment.Fragment
import com.nexustools.genericui.component.fragment.FragmentBundle
import com.nexustools.genericui.component.fragment.helper.HybridColumnFragment
import com.nexustools.genericui.component.layout.HybridFullscreenPolicy
import com.nexustools.genericui.component.layout.HybridLayoutMode
import com.nexustools.genericui.core.NativeImpl
import com.nexustools.genericui.enums.ui.ThemeMode
import com.nexustools.genericui.event.KeyEvent
import com.nexustools.genericui.event.PointerEvent
import com.nexustools.genericui.event.WheelEvent
import com.nexustools.genericui.geometry.EdgeInsets
import com.nexustools.genericui.geometry.Rect
import com.nexustools.genericui.mobile.layout.MobileAdaptiveFragmentCoordinator
import com.nexustools.genericui.mobile.layout.MobileDeviceFormFactor
import com.nexustools.genericui.mobile.layout.MobileOrientationPosture
import com.nexustools.genericui.mobile.layout.MobileSafeAreaTracker
import com.nexustools.genericui.mobile.system.MobileLazyViewportPool
import com.nexustools.genericui.mobile.system.MobileLifecycleBridge
import com.nexustools.genericui.mobile.system.MobileLifecycleState
import com.nexustools.genericui.style.css.ComputedStyle
import com.nexustools.genericui.window.WindowConfiguration
import com.nexustools.knode.jest.dsl.JestSuite
import com.nexustools.knode.jest.dsl.JestSuiteNode
import com.nexustools.knode.jest.dsl.jestSuite

private class TestPoolItemNativeImpl(val indexId: Int) : NativeImpl<Int> {
    override val nativeWidget: Int = indexId
    override val componentClassPrefix: String = "test-item"
    override var isDisposed: Boolean = false
        private set

    private var classValue: String = ""
    private var visible: Boolean = true
    private var enabled: Boolean = true
    private var tooltip: String? = null

    override fun setClass(className: String) {
        classValue = className
    }

    override fun getClass(): String = classValue

    override fun addClass(className: String) {
        classValue = (getClasses() + className).joinToString(" ")
    }

    override fun removeClass(className: String) {
        classValue = (getClasses() - className).joinToString(" ")
    }

    override fun hasClass(className: String): Boolean = className in getClasses()
    override fun setVisible(visible: Boolean) { this.visible = visible }
    override fun isVisible(): Boolean = visible
    override fun setEnabled(enabled: Boolean) { this.enabled = enabled }
    override fun isEnabled(): Boolean = enabled
    override fun setTooltipText(tooltip: String?) { this.tooltip = tooltip }
    override fun getTooltipText(): String? = tooltip
    override fun getBounds(): Rect = Rect(0, 0, 100, 40)
    override fun applyComputedStyle(style: ComputedStyle) {
        visible = style.opacity?.let { it >= 0f } ?: visible
    }
    override fun setOnClick(listener: (() -> Unit)?) { if (listener == null) tooltip = tooltip }
    override fun setOnDoubleClick(listener: (() -> Unit)?) { if (listener == null) tooltip = tooltip }
    override fun setOnContextMenu(listener: ((PointerEvent) -> Unit)?) { if (listener == null) tooltip = tooltip }
    override fun setOnPointerDown(listener: ((PointerEvent) -> Unit)?) { if (listener == null) tooltip = tooltip }
    override fun setOnPointerMove(listener: ((PointerEvent) -> Unit)?) { if (listener == null) tooltip = tooltip }
    override fun setOnPointerUp(listener: ((PointerEvent) -> Unit)?) { if (listener == null) tooltip = tooltip }
    override fun setOnWheel(listener: ((WheelEvent) -> Unit)?) { if (listener == null) tooltip = tooltip }
    override fun setOnKeyDown(listener: ((KeyEvent) -> Unit)?) { if (listener == null) tooltip = tooltip }
    override fun setOnKeyUp(listener: ((KeyEvent) -> Unit)?) { if (listener == null) tooltip = tooltip }
    override fun dispose() { isDisposed = true }
}

private class RecordingLifecycleFragment(
    val tag: String,
    var handleBack: Boolean = false
) : Fragment() {
    val events = mutableListOf<String>()
    var lastConfig: WindowConfiguration? = null
    var lastSavedString: String? = null

    override fun onCreate(savedState: FragmentBundle?) {
        events.add("create:${savedState?.getString("k") ?: "none"}")
    }

    override fun onRestoreInstanceState(savedState: FragmentBundle) {
        events.add("restore:${savedState.getString("k") ?: "none"}")
    }

    override fun onStart() {
        events.add("start")
    }

    override fun onResume() {
        events.add("resume")
    }

    override fun onPause() {
        events.add("pause")
    }

    override fun onStop() {
        events.add("stop")
    }

    override fun onDestroy() {
        events.add("destroy")
    }

    override fun onSaveInstanceState(outState: FragmentBundle) {
        outState.putString(tag, "saved-$tag")
        lastSavedString = "saved-$tag"
        events.add("save")
    }

    override fun onConfigurationChanged(newConfig: WindowConfiguration) {
        lastConfig = newConfig
        events.add("config:${newConfig.widthPx}x${newConfig.heightPx}")
    }

    override fun onBackPressed(): Boolean {
        events.add("back:$handleBack")
        return handleBack
    }
}

@JestSuite
val mobileLifecycleViewportAndAdaptiveSuite: JestSuiteNode = jestSuite("MobileLifecycleViewportAndAdaptiveTest") {

    it("lazyViewportPoolComputesRangesRecyclesTrimmedScrapAndClearsAll") {
        val pool = MobileLazyViewportPool(overscanItems = 1, maxRecycledScrapCount = 2)

        // Empty / non-positive viewport returns IntRange.EMPTY
        expect(pool.computeVisibleRange(0f, 300f, 50f, totalItemCount = 0)).toEqual(IntRange.EMPTY)
        expect(pool.firstVisibleIndex).toBe(0)
        expect(pool.lastVisibleIndex).toBe(-1)
        expect(pool.computeVisibleRange(0f, 0f, 50f, totalItemCount = 10)).toEqual(IntRange.EMPTY)

        // Single-column range with overscan=1
        val range1 = pool.computeVisibleRange(
            scrollOffsetPx = 100f,
            viewportSizePx = 150f,
            itemExtentPx = 50f,
            totalItemCount = 20,
            columns = 1
        )
        expect(range1).toEqual(1..6)
        expect(pool.firstVisibleIndex).toBe(1)
        expect(pool.lastVisibleIndex).toBe(6)

        // Multi-column grid range
        val gridRange = pool.computeVisibleRange(
            scrollOffsetPx = 50f,
            viewportSizePx = 100f,
            itemExtentPx = 50f,
            totalItemCount = 14,
            columns = 3
        )
        expect(gridRange).toEqual(0..13)

        // updateViewportWindow mounts items, then scrolling out recycles up to maxRecycledScrapCount=2 and disposes overflow
        val createdItems = mutableMapOf<Int, TestPoolItemNativeImpl>()
        val mountedLog = mutableListOf<Int>()
        val unmountedLog = mutableListOf<Int>()

        fun factoryFor(idx: Int): TestPoolItemNativeImpl =
            TestPoolItemNativeImpl(idx).also { createdItems[idx] = it }

        pool.updateViewportWindow(
            visibleRange = 0..4,
            itemFactory = ::factoryFor,
            onMountItem = { idx, _ -> mountedLog.add(idx) },
            onUnmountItem = { idx, _ -> unmountedLog.add(idx) }
        )
        expect(pool.mountedCount).toBe(5)
        expect(pool.mountedIndices).toEqual(setOf(0, 1, 2, 3, 4))
        expect(mountedLog).toEqual(listOf(0, 1, 2, 3, 4))
        expect(pool.getMountedItem(2)).toBe(createdItems[2])
        expect(pool.getMountedItem(99)).toBeNull()

        // Scroll to 4..6 -> indices 0,1,2,3 unmount; 2 go into scrapPool, 2 get disposed
        pool.updateViewportWindow(
            visibleRange = 4..6,
            itemFactory = ::factoryFor,
            onMountItem = { idx, _ -> mountedLog.add(idx) },
            onUnmountItem = { idx, _ -> unmountedLog.add(idx) }
        )
        expect(unmountedLog).toEqual(listOf(0, 1, 2, 3))
        expect(pool.scrapCount).toBe(2)
        expect(createdItems.getValue(0).isDisposed).toBe(false)
        expect(createdItems.getValue(1).isDisposed).toBe(false)
        expect(createdItems.getValue(2).isDisposed).toBe(true)
        expect(createdItems.getValue(3).isDisposed).toBe(true)
        expect(pool.mountedIndices).toEqual(setOf(4, 5, 6))

        // bindExplicitIndex returns existing or mounts new; recycleExplicitIndex unmounts/recycles
        expect(pool.bindExplicitIndex(5, ::factoryFor)).toBe(createdItems[5])
        val explicitNew = pool.bindExplicitIndex(10, ::factoryFor)
        expect(pool.getMountedItem(10)).toBe(explicitNew)
        var explicitUnmounted: NativeImpl<*>? = null
        pool.recycleExplicitIndex(10) { explicitUnmounted = it }
        expect(explicitUnmounted).toBe(explicitNew)
        expect(explicitNew.isDisposed).toBe(true) // scrapPool already at max=2
        pool.recycleExplicitIndex(999) { throw AssertionError("Should not unmount missing index") }

        // onLowMemoryTrim(trimLevel < 60) disposes scrapPool without shrinking config
        pool.onLowMemoryTrim(trimLevel = 40)
        expect(pool.scrapCount).toBe(0)
        expect(createdItems.getValue(0).isDisposed).toBe(true)
        expect(createdItems.getValue(1).isDisposed).toBe(true)
        expect(pool.overscanItems).toBe(1)
        expect(pool.maxRecycledScrapCount).toBe(2)

        // onLowMemoryTrim(trimLevel >= 60) shrinks overscanItems & maxRecycledScrapCount
        pool.overscanItems = 3
        pool.onLowMemoryTrim(trimLevel = 80)
        expect(pool.overscanItems).toBe(1)
        expect(pool.maxRecycledScrapCount).toBe(4)

        // Put one item in scrap via recycleExplicitIndex, then clearAll disposes both mounted & scrap
        pool.recycleExplicitIndex(6)
        expect(pool.scrapCount).toBe(1)
        val clearedMounted = mutableListOf<Int>()
        pool.clearAll { idx, _ -> clearedMounted.add(idx) }
        expect(clearedMounted).toEqual(listOf(4, 5))
        expect(pool.mountedCount).toBe(0)
        expect(pool.scrapCount).toBe(0)
        expect(pool.firstVisibleIndex).toBe(0)
        expect(pool.lastVisibleIndex).toBe(-1)
        expect(createdItems.getValue(4).isDisposed).toBe(true)
        expect(createdItems.getValue(5).isDisposed).toBe(true)
        expect(createdItems.getValue(6).isDisposed).toBe(true)
    }

    it("lifecycleBridgeDrivesAllStatesBackNavigationAndLowMemoryListeners") {
        val bridge = MobileLifecycleBridge()
        expect(bridge.currentState).toEqual(MobileLifecycleState.CREATED)
        expect(MobileLifecycleState.CREATED.isForeground).toBe(false)
        expect(MobileLifecycleState.STARTED.isForeground).toBe(true)
        expect(MobileLifecycleState.RESUMED_ACTIVE.isForeground).toBe(true)
        expect(MobileLifecycleState.PAUSED_INACTIVE.isForeground).toBe(false)
        expect(MobileLifecycleState.STOPPED_BACKGROUND.isForeground).toBe(false)
        expect(MobileLifecycleState.DESTROYED.isForeground).toBe(false)

        val fragA = RecordingLifecycleFragment("a", handleBack = false)
        val bundle = FragmentBundle().apply { putString("k", "boot") }
        bridge.attachFragment(fragA, bundle)
        bridge.attachFragment(fragA, bundle) // duplicate ignored
        expect(fragA.events).toEqual(listOf("create:boot", "restore:boot"))

        bridge.dispatchCreate(bundle)
        bridge.dispatchStart()
        expect(bridge.currentState).toEqual(MobileLifecycleState.STARTED)
        bridge.dispatchResume()
        expect(bridge.currentState).toEqual(MobileLifecycleState.RESUMED_ACTIVE)

        // Attaching fragment while RESUMED_ACTIVE catches it up through create -> start -> resume
        val fragB = RecordingLifecycleFragment("b", handleBack = true)
        bridge.attachFragment(fragB)
        expect(fragB.events).toEqual(listOf("create:none", "start", "resume"))

        // Save state, configuration change, and LIFO back press (fragB consumes it, fragA does not)
        val outBundle = FragmentBundle()
        bridge.dispatchSaveInstanceState(outBundle)
        expect(outBundle.getString("a")).toEqual("saved-a")
        expect(outBundle.getString("b")).toEqual("saved-b")

        val newCfg = WindowConfiguration(widthPx = 1280, heightPx = 720, densityScale = 2f)
        bridge.dispatchConfigurationChanged(newCfg)
        expect(fragA.lastConfig).toEqual(newCfg)
        expect(fragB.lastConfig).toEqual(newCfg)

        expect(bridge.dispatchBackPressed()).toBe(true)
        expect(fragB.events.last()).toEqual("back:true")
        expect(fragA.events.none { it.startsWith("back:") }).toBe(true)

        // Detach fragB while RESUMED_ACTIVE triggers pause -> stop -> destroy
        fragB.events.clear()
        bridge.detachFragment(fragB)
        bridge.detachFragment(fragB) // already detached
        expect(fragB.events).toEqual(listOf("pause", "stop", "destroy"))

        // Remaining fragA returns false on back press
        expect(bridge.dispatchBackPressed()).toBe(false)

        // Low memory listeners
        val trimLevels = mutableListOf<Int>()
        val listener: (Int) -> Unit = { trimLevels.add(it) }
        bridge.addLowMemoryListener(listener)
        bridge.dispatchLowMemoryWarning(60)
        bridge.removeLowMemoryListener(listener)
        bridge.dispatchLowMemoryWarning(80)
        expect(trimLevels).toEqual(listOf(60))

        // Pause -> Stop -> Attach in STARTED -> Detach in PAUSED_INACTIVE -> Destroy
        bridge.dispatchPause()
        expect(bridge.currentState).toEqual(MobileLifecycleState.PAUSED_INACTIVE)
        val fragC = RecordingLifecycleFragment("c")
        bridge.attachFragment(fragC)
        bridge.detachFragment(fragC)
        expect(fragC.events).toEqual(listOf("create:none", "stop", "destroy"))

        bridge.dispatchStop()
        expect(bridge.currentState).toEqual(MobileLifecycleState.STOPPED_BACKGROUND)
        bridge.dispatchDestroy()
        expect(bridge.currentState).toEqual(MobileLifecycleState.DESTROYED)
        expect(fragA.events.contains("destroy")).toBe(true)
        expect(bridge.dispatchBackPressed()).toBe(false)
    }

    it("safeAreaTrackerCombinesMaximumInsetsAndDeduplicatesListenerNotifications") {
        val tracker = MobileSafeAreaTracker()
        expect(tracker.systemBarInsets).toEqual(EdgeInsets.ZERO)
        expect(tracker.displayCutoutInsets).toEqual(EdgeInsets.ZERO)
        expect(tracker.imeKeyboardInsets).toEqual(EdgeInsets.ZERO)
        expect(tracker.isKeyboardVisible).toBe(false)
        expect(tracker.combinedSafeInsets).toEqual(EdgeInsets.ZERO)

        val notifications = mutableListOf<EdgeInsets>()
        val listener: (EdgeInsets) -> Unit = { notifications.add(it) }
        tracker.addListener(listener)

        tracker.updateSystemBarInsets(EdgeInsets(top = 24, right = 0, bottom = 16, left = 0))
        tracker.updateSystemBarInsets(EdgeInsets(top = 24, right = 0, bottom = 16, left = 0)) // duplicate ignored
        expect(notifications.size).toBe(1)

        tracker.updateDisplayCutoutInsets(EdgeInsets(top = 48, right = 12, bottom = 0, left = 12))
        tracker.updateDisplayCutoutInsets(EdgeInsets(top = 48, right = 12, bottom = 0, left = 12)) // duplicate ignored
        expect(notifications.size).toBe(2)

        tracker.updateImeKeyboardInsets(EdgeInsets(top = 0, right = 0, bottom = 300, left = 0))
        tracker.updateImeKeyboardInsets(EdgeInsets(top = 0, right = 0, bottom = 300, left = 0)) // duplicate ignored
        expect(notifications.size).toBe(3)
        expect(tracker.isKeyboardVisible).toBe(true)
        expect(tracker.combinedSafeInsets).toEqual(EdgeInsets(top = 48, right = 12, bottom = 300, left = 12))

        // updateAllInsets with identical values -> no extra notification; with changed values -> 1 notification
        tracker.updateAllInsets(
            EdgeInsets(top = 24, right = 0, bottom = 16, left = 0),
            EdgeInsets(top = 48, right = 12, bottom = 0, left = 12),
            EdgeInsets(top = 0, right = 0, bottom = 300, left = 0)
        )
        expect(notifications.size).toBe(3)

        tracker.updateAllInsets(
            EdgeInsets(top = 20, right = 4, bottom = 16, left = 4),
            EdgeInsets(top = 48, right = 12, bottom = 0, left = 12),
            EdgeInsets.ZERO
        )
        expect(notifications.size).toBe(4)
        expect(tracker.isKeyboardVisible).toBe(false)
        expect(tracker.combinedSafeInsets).toEqual(EdgeInsets(top = 48, right = 12, bottom = 16, left = 12))

        tracker.removeListener(listener)
        tracker.updateImeKeyboardInsets(EdgeInsets(bottom = 260))
        expect(notifications.size).toBe(4)
    }

    it("adaptiveFragmentCoordinatorClassifiesFormFactorsPosturesAndLayoutModes") {
        val coordinator = MobileAdaptiveFragmentCoordinator()

        // Non-positive density defaults to 1f; phone portrait -> SINGLE
        val phonePortrait = coordinator.evaluateConfiguration(
            widthPx = 390,
            heightPx = 844,
            densityScale = 0f,
            themeMode = ThemeMode.LIGHT
        )
        expect(phonePortrait.densityScale).toBe(1f)
        expect(phonePortrait.smallestScreenWidthDp).toBe(390)
        expect(coordinator.formFactor).toEqual(MobileDeviceFormFactor.PHONE)
        expect(coordinator.formFactor.isLargeScreen).toBe(false)
        expect(coordinator.posture).toEqual(MobileOrientationPosture.PORTRAIT)
        expect(coordinator.posture.isLandscapeLike).toBe(false)
        expect(coordinator.posture.isHalfOpenedFoldable).toBe(false)

        val autoPhoneFrag = HybridColumnFragment(
            fullscreenPolicy = HybridFullscreenPolicy.AUTO_FULLSCREEN_ON_PHONE_LANDSCAPE
        )
        val combinedPhoneFrag = HybridColumnFragment(
            fullscreenPolicy = HybridFullscreenPolicy.AUTO_PHONE_LANDSCAPE_AND_TABLET_LOCKED
        )
        val disabledPhoneFrag = HybridColumnFragment(
            fullscreenPolicy = HybridFullscreenPolicy.DISABLED
        )
        expect(coordinator.resolveLayoutMode(autoPhoneFrag, phonePortrait)).toEqual(HybridLayoutMode.SINGLE)

        // Phone landscape -> FULLSCREEN when auto policy enabled, COLUMNS when disabled
        val phoneLandscape = coordinator.evaluateConfiguration(
            widthPx = 2532,
            heightPx = 1170,
            densityScale = 3f
        )
        expect(coordinator.formFactor).toEqual(MobileDeviceFormFactor.PHONE)
        expect(coordinator.posture).toEqual(MobileOrientationPosture.LANDSCAPE)
        expect(coordinator.posture.isLandscapeLike).toBe(true)
        expect(coordinator.resolveLayoutMode(autoPhoneFrag, phoneLandscape)).toEqual(HybridLayoutMode.FULLSCREEN)
        expect(coordinator.resolveLayoutMode(combinedPhoneFrag, phoneLandscape)).toEqual(HybridLayoutMode.FULLSCREEN)
        expect(coordinator.resolveLayoutMode(disabledPhoneFrag, phoneLandscape)).toEqual(HybridLayoutMode.COLUMNS)

        // Foldable unfolded (square-ish large screen) + tabletop half-open posture
        val foldableTabletop = coordinator.evaluateConfiguration(
            widthPx = 1400,
            heightPx = 1300,
            densityScale = 2f,
            isHalfOpenedHinge = true,
            isHorizontalHinge = true
        )
        expect(coordinator.formFactor).toEqual(MobileDeviceFormFactor.FOLDABLE_UNFOLDED)
        expect(coordinator.formFactor.isLargeScreen).toBe(true)
        expect(coordinator.posture).toEqual(MobileOrientationPosture.TABLETOP_HALF_OPEN)
        expect(coordinator.posture.isHalfOpenedFoldable).toBe(true)
        expect(coordinator.posture.isLandscapeLike).toBe(false)
        expect(coordinator.resolveLayoutMode(autoPhoneFrag, foldableTabletop)).toEqual(HybridLayoutMode.COLUMNS)

        // Book half-open posture on narrow/portrait dims still resolves COLUMNS
        val bookHalfOpen = coordinator.evaluateConfiguration(
            widthPx = 800,
            heightPx = 1200,
            densityScale = 2f,
            isHalfOpenedHinge = true,
            isHorizontalHinge = false
        )
        expect(coordinator.posture).toEqual(MobileOrientationPosture.BOOK_HALF_OPEN)
        expect(coordinator.posture.isLandscapeLike).toBe(true)
        expect(coordinator.posture.isHalfOpenedFoldable).toBe(true)
        expect(coordinator.resolveLayoutMode(disabledPhoneFrag, bookHalfOpen)).toEqual(HybridLayoutMode.COLUMNS)

        // Tablet landscape -> COLUMNS even with AUTO_PHONE_LANDSCAPE_AND_TABLET_LOCKED
        val tabletLandscape = coordinator.evaluateConfiguration(
            widthPx = 2400,
            heightPx = 1600,
            densityScale = 2f
        )
        expect(coordinator.formFactor).toEqual(MobileDeviceFormFactor.TABLET)
        expect(coordinator.resolveLayoutMode(combinedPhoneFrag, tabletLandscape)).toEqual(HybridLayoutMode.COLUMNS)

        // dispatchMetricsToFragment forwards evaluated WindowConfiguration to Fragment.onConfigurationChanged
        val recorder = RecordingLifecycleFragment("metrics")
        coordinator.dispatchMetricsToFragment(recorder, widthPx = 1080, heightPx = 1920, densityScale = 3f, themeMode = ThemeMode.DARK)
        expect(recorder.lastConfig?.widthPx).toBe(1080)
        expect(recorder.lastConfig?.heightPx).toBe(1920)
        expect(recorder.lastConfig?.smallestScreenWidthDp).toBe(360)
    }
}
