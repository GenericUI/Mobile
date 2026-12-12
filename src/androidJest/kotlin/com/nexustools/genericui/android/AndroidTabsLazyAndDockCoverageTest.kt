package com.nexustools.genericui.android

import android.content.Context
import android.util.Base64
import android.view.KeyEvent
import android.view.View
import android.view.View.MeasureSpec
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.Button as AndroidWidgetButton
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import com.nexustools.genericui.component.action.Button
import com.nexustools.genericui.component.dock.DockHeaderAction
import com.nexustools.genericui.component.shell.Application
import com.nexustools.genericui.component.tabs.TabBarStyle
import com.nexustools.genericui.component.tabs.TabIconPlacement
import com.nexustools.genericui.component.tabs.TabPosition
import com.nexustools.genericui.component.typography.Text
import com.nexustools.genericui.core.GenericUI
import com.nexustools.genericui.core.NativeFactory
import com.nexustools.genericui.enums.ui.Orientation
import com.nexustools.genericui.image.ImageBuffer
import com.nexustools.genericui.image.ImageColorSpace
import com.nexustools.genericui.image.ImageEncodeOptions
import com.nexustools.genericui.image.ImageFormat
import com.nexustools.genericui.image.ImageLoader
import com.nexustools.genericui.image.PixelFormat
import com.nexustools.genericui.style.color.RgbaColor
import com.nexustools.genericui.window.TitleBar
import com.nexustools.knode.jest.dsl.JestSuite
import com.nexustools.knode.jest.dsl.JestSuiteNode
import com.nexustools.knode.jest.dsl.expect
import com.nexustools.knode.jest.dsl.jestSuite
import com.nexustools.genericui.tests.android.AndroidHostTestKit

@JestSuite
val androidTabsLazyAndDockCoverageSuite: JestSuiteNode = jestSuite("AndroidTabsLazyAndDockCoverageTest") {
    lateinit var context: Context
    var savedActiveFactory: NativeFactory? = null

    beforeEach {
        savedActiveFactory = GenericUI.activeFactory
        Application.current?.dispose()
        GenericUI.activeFactory = null
        context = AndroidHostTestKit.application()
        AndroidViewHandle.activeContext = context
        AndroidPreferenceStoreImpl.applicationContext = context
    }

    afterEach {
        Application.current?.dispose()
        GenericUI.activeFactory = savedActiveFactory
        AndroidViewHandle.activeContext = null
        AndroidPreferenceStoreImpl.applicationContext = null
    }

    it("androidTabContainerAndTabImplCoverSelectionCloseVetoInlineEditCompactTabsAndAsyncIcons") {
        val codec = AndroidBitmapImageCodecImpl(context)
        val iconBuf = ImageBuffer(4, 4, PixelFormat.RGBA_8888, ImageColorSpace.SRGB).apply {
            setPixel(1, 1, RgbaColor(255, 255, 255, 1f))
        }
        val pngBytes = codec.encode(iconBuf, ImageEncodeOptions(format = ImageFormat.PNG))!!
        val dataUri = "data:image/png;base64,${Base64.encodeToString(pngBytes, Base64.NO_WRAP)}"
        val memIconUri = "memory://tab_icon_${System.nanoTime()}"
        ImageLoader.registerMemoryBuffer(memIconUri, iconBuf)

        val container = AndroidTabContainerImpl()
        val rootView = container.ensureAndroidView(context)
        AndroidHostTestKit.idleLooper(context.mainLooper)
        expect(rootView).toBeNotNull()
        expect(container.supportsNativeFadeTransition).toBe(true)

        val selectedIndices = mutableListOf<Int>()
        var allowClose = false
        var closeRequests = 0
        container.setOnTabSelected { selectedIndices.add(it) }
        container.setOnTabCloseRequested {
            closeRequests++
            allowClose
        }

        val t0 = AndroidTabImpl(initialClosable = true).apply {
            setTabIdNative("tab0")
            setTitleNative("Editor")
            setEditableNative(true)
            setDirtyNative(true)
            setIconNative(dataUri)
            setIconSizePxNative(16)
            setBadgeNative("2", "info")
        }
        val c0 = AndroidContainerImpl()
        val t1 = AndroidTabImpl(initialClosable = true).apply {
            setTabIdNative("tab1")
            setTitleNative("Preview")
            setIconNative(memIconUri)
            setIconPlacementNative(TabIconPlacement.TOP)
            setTintImageToThemeNative(false)
        }
        val c1 = AndroidContainerImpl()

        container.addTabNative(t0, c0, -1)
        container.addTabNative(t1, c1, -1)
        container.addTabNative("PlainTab", AndroidContainerImpl(), 1)
        container.addTabNative("TopTab", AndroidContainerImpl(), 0)
        val actionTab = AndroidTabImpl(initialClosable = false).apply {
            setTabIdNative("add")
            setTitleNative("+")
        }
        container.addButtonTabNative(actionTab, -1)
        container.setFullWidthTabsNative(true)
        container.setTabBarStyleNative(TabBarStyle.UNDERLINE)
        container.setTabPositionNative(TabPosition.TOP)
        AndroidHostTestKit.idleLooper(context.mainLooper)

        val tabLayout = container.tabLayout!!
        expect(tabLayout.tabCount).toEqual(5)

        // Select real tab via TabLayout & button tab (which restores previous selection)
        tabLayout.getTabAt(1)?.select()
        AndroidHostTestKit.idleLooper(context.mainLooper)
        expect(container.getSelectedTabIndex()).toEqual(1)

        val actionTabItem = tabLayout.getTabAt(4)
        actionTabItem?.select()
        AndroidHostTestKit.idleLooper(context.mainLooper)
        // Button tab does not steal selectedIndexVal
        expect(container.getSelectedTabIndex()).toEqual(1)

        // Exercise interactive custom view on tab0 (now at index 1 after inserting TopTab at 0):
        // long-click -> edit -> Enter key commits new title; close button vetoed then allowed
        val customView = tabLayout.getTabAt(1)?.customView as? ViewGroup
        expect(customView).toBeNotNull()
        if (customView != null) {
            val tv = (0 until customView.childCount).map { customView.getChildAt(it) }.filterIsInstance<TextView>().firstOrNull()
            val edit = (0 until customView.childCount).map { customView.getChildAt(it) }.filterIsInstance<EditText>().firstOrNull()
            val closeBtn = (0 until customView.childCount).map { customView.getChildAt(it) }.filterIsInstance<AndroidWidgetButton>().firstOrNull()
            var editedTitle = ""
            t0.setOnTitleEdited { editedTitle = it }
            tv?.performLongClick()
            edit?.setText("UpdatedEditor")
            edit?.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_ENTER))
            if (edit?.visibility == View.VISIBLE) {
                edit.onEditorAction(EditorInfo.IME_ACTION_DONE)
            }
            AndroidHostTestKit.idleLooper(context.mainLooper)
            expect(editedTitle).toEqual("UpdatedEditor")

            // Close vetoed
            closeBtn?.performClick()
            expect(closeRequests).toEqual(1)
            expect(tabLayout.tabCount).toEqual(5)
            // Close allowed
            allowClose = true
            closeBtn?.performClick()
            AndroidHostTestKit.idleLooper(context.mainLooper)
            expect(tabLayout.tabCount).toEqual(4)
        }

        // Standalone AndroidTabImpl coverage: clear icon, badge, customHeader, close button, edit via Enter
        val standalone = AndroidTabImpl(initialClosable = true).apply {
            setTabIdNative("solo")
            setTitleNative("Solo")
            setEditableNative(true)
            setIconNative(dataUri)
            setBadgeNative("9", "warning")
            setTooltipNative("Solo Tip")
        }
        val soloView = standalone.ensureAndroidView(context) as ViewGroup
        AndroidHostTestKit.idleLooper(context.mainLooper)
        var soloClosed = 0
        var soloEdited = ""
        standalone.setOnCloseClicked { soloClosed++ }
        standalone.setOnTitleEdited { soloEdited = it }
        val soloClose = (0 until soloView.childCount).map { soloView.getChildAt(it) }.filterIsInstance<AndroidWidgetButton>().firstOrNull()
        soloClose?.performClick()
        expect(soloClosed).toEqual(1)

        standalone.beginInlineTitleEdit()
        val soloEdit = (0 until soloView.childCount).map { soloView.getChildAt(it) }.filterIsInstance<EditText>().firstOrNull()
        soloEdit?.setText("SoloRenamed")
        soloEdit?.onEditorAction(EditorInfo.IME_ACTION_DONE)
        expect(soloEdited).toEqual("SoloRenamed")

        standalone.setIconNative(null)
        standalone.setBadgeNative(null, null)
        standalone.setCustomHeaderComponentNative(AndroidTextImpl().apply { setText("Custom") })
        standalone.setCustomHeaderComponentNative(null)
        AndroidHostTestKit.idleLooper(context.mainLooper)

        standalone.dispose()
        container.dispose()
        codec.dispose()
    }

    it("androidLazyListAndLazyGridCoverHorizontalVerticalAddRemoveExtentsAndScroll") {
        // 1. AndroidLazyListImpl horizontal + manual child mutations + item extent measurement + scroll scope
        val lazyList = AndroidLazyListImpl()
        lazyList.setOrientation(Orientation.HORIZONTAL)
        val hView = lazyList.ensureAndroidView(context)!!
        AndroidHostTestKit.idleLooper(context.mainLooper)

        val measuredExtents = mutableListOf<Pair<Int, Float>>()
        var scrollCallbackCount = 0
        lazyList.setOnItemExtentMeasured { idx, ext -> measuredExtents.add(idx to ext) }
        lazyList.setOnViewportScrollChanged { _, _ -> scrollCallbackCount++ }

        lazyList.beginViewportScrollScope()
        val child0 = AndroidTextImpl().apply {
            setText("Col 0")
            setAttribute("data-lazy-index", "0")
            applyPreferredSizeInternal(com.nexustools.genericui.geometry.Size(80, 40))
        }
        val child1 = AndroidTextImpl().apply {
            setText("Col 1")
            setAttribute("data-lazy-index", "1")
            applyPreferredSizeInternal(com.nexustools.genericui.geometry.Size(90, 40))
        }
        lazyList.addChildNative(child0, 0)
        lazyList.addChildNative(child1, 1)
        lazyList.endViewportScrollScope()
        AndroidHostTestKit.idleLooper(context.mainLooper)

        hView.measure(MeasureSpec.makeMeasureSpec(200, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(100, MeasureSpec.EXACTLY))
        hView.layout(0, 0, 200, 100)
        AndroidHostTestKit.idleLooper(context.mainLooper)
        expect(measuredExtents.isNotEmpty()).toBe(true)

        // Invoke TAG_VIEW_SCROLL_CALLBACK & scrollToIndex in horizontal mode
        @Suppress("UNCHECKED_CAST")
        (hView.getTag(GenericUiFragmentActivity.TAG_VIEW_SCROLL_CALLBACK) as? (() -> Unit))?.invoke()
        lazyList.setItemCount(10) { idx -> AndroidTextImpl().apply { setText("H$idx") } }
        lazyList.scrollToIndex(4)
        AndroidHostTestKit.idleLooper(context.mainLooper)
        expect(scrollCallbackCount).toBeGreaterThan(0)

        lazyList.removeChildNative(child0)
        lazyList.clearChildrenNative()
        lazyList.setOrientation(Orientation.VERTICAL)
        AndroidHostTestKit.idleLooper(context.mainLooper)
        lazyList.dispose()

        // 2. AndroidLazyGridImpl
        val grid = AndroidLazyGridImpl()
        val gridView = grid.ensureAndroidView(context)!!
        AndroidHostTestKit.idleLooper(context.mainLooper)

        var gridScrollEvents = 0
        grid.setOnViewportScrollChanged { _, _ -> gridScrollEvents++ }
        grid.setColumns(4)
        grid.setMinColumnWidthPx(100)
        grid.setEstimatedRowExtent(60f, overscanRows = 1)
        expect(grid.estimatedRowHeightPx).toEqual(60)
        expect(grid.resolveEffectiveColumns(250)).toEqual(2)

        val host = FrameLayout(context)
        host.addView(gridView, FrameLayout.LayoutParams(250, 200))
        host.measure(MeasureSpec.makeMeasureSpec(250, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(200, MeasureSpec.EXACTLY))
        host.layout(0, 0, 250, 200)
        AndroidHostTestKit.idleLooper(context.mainLooper)

        grid.setItemCount(12) { idx ->
            AndroidTextImpl().apply { setText("Cell $idx") }
        }
        AndroidHostTestKit.idleLooper(context.mainLooper)
        expect(grid.mountedItemIndices.isNotEmpty()).toBe(true)
        expect(grid.firstVisibleIndex).toEqual(0)
        expect(grid.lastVisibleIndex).toBeGreaterThanOrEqual(0)

        grid.updateViewportMetrics(
            scrollOffsetPx = 60f,
            viewportExtentPx = 200f,
            firstActiveIndex = 2,
            lastActiveIndex = 7,
            leadingSpacerPx = 60f,
            trailingSpacerPx = 120f,
            totalContentExtentPx = 360f
        )
        grid.scrollToIndex(6)
        AndroidHostTestKit.idleLooper(context.mainLooper)
        expect(gridScrollEvents).toBeGreaterThan(0)

        @Suppress("UNCHECKED_CAST")
        (gridView.getTag(GenericUiFragmentActivity.TAG_VIEW_SCROLL_CALLBACK) as? (() -> Unit))?.invoke()
        grid.setItemCount(0) { AndroidTextImpl() }
        expect(grid.mountedItemIndices.isEmpty()).toBe(true)
        grid.dispose()
    }

    it("androidDockPanelImplCoversCollapseFloatingHeaderActionsAndTitleBarInstructions") {
        val panel = AndroidDockPanelImpl()
        val view = panel.ensureAndroidView(context) as LinearLayout
        AndroidHostTestKit.idleLooper(context.mainLooper)

        var metadataChanges = 0
        var collapsedCallbackValue: Boolean? = null
        var action1Clicks = 0
        var action2Clicks = 0
        panel.onPanelMetadataChanged = { metadataChanges++ }
        panel.setOnCollapsedChanged { collapsedCallbackValue = it }

        panel.setTitle("Inspector")
        panel.setIcon("res://drawable/loading")
        panel.setFloating(true)
        expect(panel.isFloating()).toBe(true)
        expect(panel.isCollapsed()).toBe(false)

        val leadComp = Button("L")
        val centerComp = Text("C")
        val trailComp = Button("T")
        val tb = TitleBar(
            showWindowTitle = true,
            showWindowIcon = true,
            heightPx = 32
        ).apply {
            addLeading(leadComp)
            addCenter(centerComp)
            addTrailing(trailComp)
        }
        panel.applyTitleBarInstructions(tb)
        expect(panel.getTitleBarInstructions()).toEqual(tb)

        val actions = listOf(
            DockHeaderAction(id = "a1", label = "Sync", tooltip = "Sync now", onClick = { action1Clicks++ }),
            DockHeaderAction(id = "a2", label = "Clear", iconSvgOrPath = "res://drawable/loading", onClick = { action2Clicks++ })
        )
        panel.setHeaderActions(actions)
        expect(panel.getHeaderActions().size).toEqual(2)
        AndroidHostTestKit.idleLooper(context.mainLooper)

        // Click header action buttons & collapse toggle inside headerBar
        val headerBar = view.getChildAt(0) as LinearLayout
        val allButtons = mutableListOf<AndroidWidgetButton>()
        fun collectButtons(vg: ViewGroup) {
            for (i in 0 until vg.childCount) {
                val c = vg.getChildAt(i)
                if (c is AndroidWidgetButton) allButtons.add(c)
                else if (c is ViewGroup) collectButtons(c)
            }
        }
        collectButtons(headerBar)
        // Find Sync, Clear (empty text with tooltip), and collapse toggle ("▾")
        allButtons.firstOrNull { it.text?.toString() == "Sync" }?.performClick()
        allButtons.firstOrNull { it.contentDescription?.toString() == "Clear" }?.performClick()
        allButtons.firstOrNull { it.text?.toString() == "▾" }?.performClick()
        AndroidHostTestKit.idleLooper(context.mainLooper)

        expect(action1Clicks).toEqual(1)
        expect(action2Clicks).toEqual(1)
        expect(panel.isCollapsed()).toBe(true)
        expect(collapsedCallbackValue).toEqual(true)

        val bodyView = view.getChildAt(1)
        expect(bodyView.visibility).toEqual(View.GONE)

        // Expand again & clear icon/titlebar
        panel.setCollapsed(false)
        panel.setIcon(null)
        panel.applyTitleBarInstructions(TitleBar(showWindowTitle = false, showWindowIcon = false))
        AndroidHostTestKit.idleLooper(context.mainLooper)
        expect(bodyView.visibility).toEqual(View.VISIBLE)
        expect(metadataChanges).toBeGreaterThanOrEqual(4)

        panel.dispose()
    }
}
