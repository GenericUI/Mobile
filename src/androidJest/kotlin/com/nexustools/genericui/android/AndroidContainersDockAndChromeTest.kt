package com.nexustools.genericui.android

import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.view.View
import android.view.View.MeasureSpec
import android.view.ViewGroup
import android.widget.LinearLayout
import com.nexustools.genericui.component.fragment.Fragment
import com.nexustools.genericui.component.shell.Application
import com.nexustools.genericui.component.typography.Text
import com.nexustools.genericui.core.GenericUI
import com.nexustools.genericui.enums.bootstrap.OverflowBehavior
import com.nexustools.genericui.enums.css.CssBorderStyle
import com.nexustools.genericui.enums.dock.DockGroupMode
import com.nexustools.genericui.enums.dock.DockPosition
import com.nexustools.genericui.geometry.Rect
import com.nexustools.genericui.style.color.RgbaColor
import com.nexustools.genericui.style.css.ComputedStyle
import com.nexustools.genericui.style.css.CssFilter
import com.nexustools.genericui.style.css.CssEdgeLengths
import com.nexustools.genericui.style.css.CssLength
import com.nexustools.genericui.style.css.StyledVisualSpec
import com.nexustools.genericui.style.gradient.Gradient.Gradient
import com.nexustools.genericui.style.gradient.Gradient.GradientStop
import com.nexustools.genericui.style.gradient.Gradient.LinearGradient
import com.nexustools.genericui.style.gradient.Gradient.RadialGradient
import com.nexustools.knode.jest.dsl.JestSuite
import com.nexustools.knode.jest.dsl.JestSuiteNode
import com.nexustools.knode.jest.dsl.expect
import com.nexustools.knode.jest.dsl.jestSuite
import com.nexustools.genericui.tests.android.AndroidHostTestKit

private class DockAndChromeHostActivity : GenericUiFragmentActivity() {
    override fun createFragment(): Fragment = Fragment().apply {
        pageTitle = "Dock Host"
        addChild(Text("Central Workspace"))
    }
}

@JestSuite
val androidContainersDockAndChromeSuite: JestSuiteNode = jestSuite("AndroidContainersDockAndChromeTest") {
    beforeEach {
        Application.current?.dispose()
        GenericUI.activeFactory = null
        AndroidViewHandle.activeContext = null
        AndroidPreferenceStoreImpl.applicationContext = null
        AndroidFileBrowserDialogImpl.activeHostActivity = null
        AndroidActivityRegistry.clear()
    }

    afterEach {
        Application.current?.dispose()
        GenericUI.activeFactory = null
        AndroidViewHandle.activeContext = null
        AndroidPreferenceStoreImpl.applicationContext = null
        AndroidFileBrowserDialogImpl.activeHostActivity = null
        AndroidActivityRegistry.clear()
    }

    it("androidBaseContainerNativeImplManagesChildrenScrollHardwareLayerAndSync") {
        val controller = AndroidHostTestKit.buildActivity(DockAndChromeHostActivity::class.java).setup()
        val activity = controller.get()
        AndroidHostTestKit.idleLooper(activity.mainLooper)
        AndroidViewHandle.activeContext = activity

        val container = AndroidBaseContainerNativeImpl()
        val rootView = container.ensureAndroidView(activity) as? AndroidFlexContainerView
        expect(rootView).toBeNotNull()

        val childA = AndroidTextImpl().apply { setText("Alpha") }
        val childB = AndroidTextImpl().apply { setText("Beta") }
        val childC = AndroidTextImpl().apply { setText("Gamma") }

        container.addChildNative(childA, -1)
        container.addChildNative(childC, -1)
        container.addChildNative(childB, 1) // insert at index 1
        expect(container.nativeWidget.children.size).toEqual(3)
        expect(rootView!!.childCount).toEqual(3)

        // Re-adding childA moves it cleanly without duplicating
        container.addChildNative(childA, 2)
        expect(rootView.childCount).toEqual(3)

        // Overflow & Scroll position clamping
        container.syncOverflowPolicy(OverflowBehavior.CLIP, OverflowBehavior.CLIP)
        container.setScrollPosition(120, 240, smooth = false)
        expect(container.getScrollX()).toEqual(0)
        expect(container.getScrollY()).toEqual(0)

        var lastScrollX = -1
        var lastScrollY = -1
        container.setOnScroll { sx, sy ->
            lastScrollX = sx
            lastScrollY = sy
        }
        container.syncOverflowPolicy(OverflowBehavior.AUTO, OverflowBehavior.AUTO)
        container.setScrollPosition(40, 80, smooth = true)
        expect(container.getScrollX()).toEqual(40)
        expect(container.getScrollY()).toEqual(80)
        expect(container.getScrollWidth()).toBeGreaterThanOrEqual(0)
        expect(container.getScrollHeight()).toBeGreaterThanOrEqual(0)

        // Trigger flexView scroll listener callback directly
        rootView.onScrollListener?.invoke(AndroidViewHandle.dpToPx(24), AndroidViewHandle.dpToPx(64))
        expect(lastScrollX).toEqual(24)
        expect(lastScrollY).toEqual(64)

        container.setOnScroll(null)
        rootView.onScrollListener?.invoke(0, 0)

        // Hardware layer cache toggle
        container.enableHardwareLayerCache(true)
        expect(rootView.layerType).toEqual(View.LAYER_TYPE_HARDWARE)
        container.enableHardwareLayerCache(false)
        expect(rootView.layerType).toEqual(View.LAYER_TYPE_NONE)

        container.removeChildNative(childB)
        expect(container.nativeWidget.children.size).toEqual(2)
        container.clearChildrenNative()
        expect(container.nativeWidget.children.isEmpty()).toBe(true)

        container.dispose()
        controller.pause().stop().destroy()
    }

    it("androidDockWorkspaceGroupAndFloatingDockWindowCoordinateModesAndPanels") {
        val controller = AndroidHostTestKit.buildActivity(DockAndChromeHostActivity::class.java).setup()
        val activity = controller.get()
        AndroidHostTestKit.idleLooper(activity.mainLooper)
        AndroidViewHandle.activeContext = activity

        // 1. AndroidDockGroupImpl across TABBED, HORIZONTAL_SPLIT, VERTICAL_SPLIT
        val group = AndroidDockGroupImpl()
        val groupView = group.ensureAndroidView(activity) as? LinearLayout
        expect(groupView).toBeNotNull()

        val panel1 = AndroidDockPanelImpl().apply { setTitle("Layers") }
        val panel2 = AndroidDockPanelImpl().apply { setTitle("Channels") }
        val panel3 = AndroidDockPanelImpl().apply { setTitle("Paths") }

        group.addChildNative(panel1, -1)
        group.addChildNative(panel2, -1)
        group.addChildNative(panel3, -1)
        expect(group.getGroupMode()).toEqual(DockGroupMode.TABBED)
        expect(group.getActivePanelIndex()).toEqual(0)

        group.setActivePanelIndex(1)
        expect(group.getActivePanelIndex()).toEqual(1)
        expect(group.nativeWidget.attributes["activePanelIndex"]).toEqual("1")

        group.setGroupMode(DockGroupMode.HORIZONTAL_SPLIT)
        expect(group.getGroupMode()).toEqual(DockGroupMode.HORIZONTAL_SPLIT)
        group.setGroupMode(DockGroupMode.VERTICAL_SPLIT)
        expect(group.getGroupMode()).toEqual(DockGroupMode.VERTICAL_SPLIT)

        group.setGroupMode(DockGroupMode.TABBED)
        group.setActivePanelIndex(2)
        group.removeChildNative(panel3)
        expect(group.getActivePanelIndex()).toEqual(1)

        // 2. AndroidDockWorkspaceImpl in MOBILE_DRAWERS and DESKTOP_INLINE modes
        val workspace = AndroidDockWorkspaceImpl()
        val wsView = workspace.ensureAndroidView(activity)
        expect(wsView).toBeNotNull()

        val centerDoc = AndroidContainerImpl()
        workspace.setCentralDocumentNative(centerDoc)

        val leftArea = AndroidDockAreaImpl().apply { setPosition(DockPosition.LEFT) }
        leftArea.addChildNative(group, -1)
        val rightArea = AndroidDockAreaImpl().apply { setPosition(DockPosition.RIGHT) }
        val topArea = AndroidDockAreaImpl().apply { setPosition(DockPosition.TOP) }
        val bottomArea = AndroidDockAreaImpl().apply { setPosition(DockPosition.BOTTOM) }

        workspace.attachDockAreaNative(DockPosition.LEFT, leftArea)
        workspace.attachDockAreaNative(DockPosition.RIGHT, rightArea)
        workspace.attachDockAreaNative(DockPosition.TOP, topArea)
        workspace.attachDockAreaNative(DockPosition.BOTTOM, bottomArea)
        AndroidHostTestKit.idleLooper(activity.mainLooper)

        workspace.setWindowModeNative("DESKTOP_INLINE")
        expect(workspace.nativeWidget.attributes["windowMode"]).toEqual("DESKTOP_INLINE")
        AndroidHostTestKit.idleLooper(activity.mainLooper)

        workspace.setWindowModeNative("MOBILE_DRAWERS")
        leftArea.setCollapsed(true)
        AndroidHostTestKit.idleLooper(activity.mainLooper)
        expect(leftArea.isCollapsed()).toBe(true)

        // 3. AndroidDockWindowImpl floating tool palette
        val dockWindow = AndroidDockWindowImpl()
        expect(dockWindow.isToolModalWindow).toBe(true)
        expect(dockWindow.hasTaskbarEntry).toBe(false)
        expect(dockWindow.isMinimizable).toBe(false)
        expect(dockWindow.isAlwaysOnTopOfOwner).toBe(true)

        var closeRequested = 0
        dockWindow.setTitle("Brushes")
        dockWindow.setWindowBounds(Rect(20, 80, 240, 300))
        dockWindow.setOnDockWindowCloseRequested { closeRequested++ }
        dockWindow.attachToOwnerWindow(activity.activityWindowImpl)
        expect(dockWindow.ownerWindow === activity.activityWindowImpl).toBe(true)
        expect(dockWindow.nativeWidget.attributes["broughtToFront"]).toEqual("true")

        dockWindow.showDockWindow()
        AndroidHostTestKit.idleLooper(activity.mainLooper)
        expect(dockWindow.isVisible()).toBe(true)

        dockWindow.setWindowBounds(Rect(30, 90, 260, 320))
        dockWindow.hideDockWindow()
        AndroidHostTestKit.idleLooper(activity.mainLooper)
        expect(dockWindow.isVisible()).toBe(false)

        dockWindow.dispose()
        workspace.dispose()
        controller.pause().stop().destroy()
    }

    it("androidStyledVisualUtilBuildsGradientsBordersBackdropAndStateVisuals") {
        val controller = AndroidHostTestKit.buildActivity(DockAndChromeHostActivity::class.java).setup()
        val activity = controller.get()
        AndroidHostTestKit.idleLooper(activity.mainLooper)
        AndroidViewHandle.activeContext = activity

        // Linear gradient angles across all 8 octants + dashed/dotted/solid borders + radial gradient
        for (angle in listOf(0f, 45f, 90f, 135f, 180f, 225f, 270f, 315f)) {
            val spec = StyledVisualSpec(
                borderRadiusPx = 8f,
                borderWidthPx = 2f,
                borderColor = RgbaColor(20, 40, 60),
                borderStyle = when (angle.toInt()) {
                    45 -> CssBorderStyle.DASHED
                    90 -> CssBorderStyle.DOTTED
                    else -> CssBorderStyle.SOLID
                },
                backgroundGradient = LinearGradient(
                    angleDegrees = angle,
                    stops = listOf(
                        GradientStop(RgbaColor(255, 0, 0), 0f),
                        GradientStop(RgbaColor(0, 0, 255), 1f)
                    )
                )
            )
            val drawable = AndroidStyledVisualUtil.buildGradientDrawable(spec)
            expect(drawable.gradientType).toEqual(GradientDrawable.LINEAR_GRADIENT)
        }

        val radialSpec = StyledVisualSpec(
            backgroundGradient = RadialGradient(
                stops = listOf(
                    GradientStop(RgbaColor(255, 255, 255), 0f),
                    GradientStop(RgbaColor(0, 0, 0), 1f)
                )
            )
        )
        expect(AndroidStyledVisualUtil.buildGradientDrawable(radialSpec).gradientType)
            .toEqual(GradientDrawable.RADIAL_GRADIENT)

        // Backdrop attribute tracking & override resolution
        expect(AndroidStyledVisualUtil.isBackdropAttributeName("backdrop-filter")).toBe(true)
        expect(AndroidStyledVisualUtil.isBackdropAttributeName("-webkit-backdrop-filter")).toBe(true)
        expect(AndroidStyledVisualUtil.isBackdropAttributeName("backdropBlurPx")).toBe(true)
        expect(AndroidStyledVisualUtil.isBackdropAttributeName("data-other")).toBe(false)

        val attrs = linkedMapOf<String, String>()
        AndroidStyledVisualUtil.recordBackdropAttributeOverride(attrs, "backdrop-filter", "blur(10px)")
        AndroidStyledVisualUtil.recordBackdropAttributeOverride(attrs, "backdropBlurPx", "12")
        val resolvedWithOverrides = AndroidStyledVisualUtil.resolveStateVisuals(
            computedBase = StyledVisualSpec(backgroundColor = RgbaColor(10, 20, 30)),
            baseVisuals = null,
            computedStyle = ComputedStyle(
                hoverStyle = ComputedStyle(backgroundColor = RgbaColor(40, 50, 60)),
                focusStyle = ComputedStyle(borderColor = RgbaColor(255, 200, 0), borderWidth = CssEdgeLengths.all(CssLength.px(2))),
                activeStyle = ComputedStyle(opacity = 0.8f),
                disabledStyle = ComputedStyle(opacity = 0.4f)
            ),
            attributes = attrs,
            isEnabled = true,
            hovered = true,
            focused = true,
            activePressed = true
        )
        expect(resolvedWithOverrides.backdropBlurPx).toEqual(12f)
        expect(resolvedWithOverrides.opacity).toEqual(0.8f)

        val disabledResolved = AndroidStyledVisualUtil.resolveStateVisuals(
            computedBase = StyledVisualSpec(),
            baseVisuals = null,
            computedStyle = ComputedStyle(disabledStyle = ComputedStyle(opacity = 0.3f)),
            attributes = emptyMap(),
            isEnabled = false,
            hovered = true,
            focused = true,
            activePressed = true
        )
        expect(disabledResolved.opacity).toEqual(0.3f)

        AndroidStyledVisualUtil.recordBackdropAttributeOverride(attrs, "backdrop-filter", null)
        AndroidStyledVisualUtil.recordBackdropAttributeOverride(attrs, "backdropBlurPx", null)
        expect(attrs.isEmpty()).toBe(true)

        // Backdrop controller spec & formatCssFilter
        val blurHost = AndroidFlexContainerView(activity)
        val blurCtrl = AndroidHardwareBackdropBlurController(blurHost)
        val filterSpec = StyledVisualSpec(
            borderRadiusPx = 6f,
            backdropFilter = CssFilter.parse("blur(8px) brightness(1.1) contrast(1.2) saturate(1.3) drop-shadow(1px 2px 4px rgba(0, 0, 0, 0.5))")
        )
        AndroidStyledVisualUtil.applyBackdropControllerSpec(blurCtrl, filterSpec, ColorDrawable(Color.TRANSPARENT))
        expect(blurCtrl.backdropBlurPx).toBeGreaterThan(0f)
        expect(blurCtrl.backdropFilter).toBeNotNull()

        AndroidStyledVisualUtil.applyBackdropControllerSpec(blurCtrl, StyledVisualSpec(), null)
        expect(blurCtrl.backdropBlurPx).toEqual(0f)
        expect(blurCtrl.backdropFilter).toBeNull()

        expect(AndroidStyledVisualUtil.formatCssFilter(CssFilter.NONE)).toEqual("none")
        expect(AndroidStyledVisualUtil.formatCssFilter(filterSpec.backdropFilter!!).contains("blur(")).toBe(true)

        controller.pause().stop().destroy()
    }

    it("androidMenuContextMenuAndNavbarManageItemsSubmenusAndBrandSync") {
        val controller = AndroidHostTestKit.buildActivity(DockAndChromeHostActivity::class.java).setup()
        val activity = controller.get()
        AndroidHostTestKit.idleLooper(activity.mainLooper)
        AndroidViewHandle.activeContext = activity

        // 1. AndroidMenuImpl
        val menu = AndroidMenuImpl()
        var menuChanges = 0
        menu.onMenuChanged = { menuChanges++ }
        menu.setLabel("File")
        menu.setIcon("res://drawable/ic_file")
        expect(menu.getLabel()).toEqual("File")
        expect(menu.getIcon()).toEqual("res://drawable/ic_file")

        var openClicks = 0
        val openItem = AndroidMenuItemImpl().apply {
            setLabel("Open")
            setOnClick { openClicks++ }
        }
        val sep = AndroidDividerImpl()
        val subMenu = AndroidMenuImpl().apply { setLabel("Recent") }

        menu.addChildNative(openItem, -1)
        menu.addChildNative(sep, -1)
        menu.addChildNative(subMenu, -1)
        expect(menu.getItemLabels()).toEqual(listOf("Open", "---", "Recent"))
        expect(menu.getSeparatorCount()).toEqual(1)
        expect(menu.getSubmenus().size).toEqual(1)
        expect(menu.triggerItemAt(0)).toBe(true)
        expect(openClicks).toEqual(1)
        expect(menu.triggerItemAt(1)).toBe(false) // separator
        expect(menu.triggerItemAt(99)).toBe(false)

        openItem.setEnabled(false)
        expect(menu.triggerItemAt(0)).toBe(false)
        openItem.setEnabled(true)

        subMenu.setLabel("Recent Projects")
        expect(menuChanges).toBeGreaterThan(0)
        menu.removeChildNative(subMenu)
        expect(menu.items.size).toEqual(2)
        menu.clearChildrenNative()
        expect(menu.items.isEmpty()).toBe(true)

        // 2. AndroidContextMenuImpl
        val ctxMenu = AndroidContextMenuImpl()
        var copyClicks = 0
        val copyItem = AndroidMenuItemImpl().apply {
            setLabel("Copy")
            setOnClick { copyClicks++ }
        }
        val ctxSep = AndroidDividerImpl()
        val ctxSub = AndroidMenuImpl().apply { setLabel("More") }
        ctxMenu.addChildNative(copyItem, -1)
        ctxMenu.addChildNative(ctxSep, -1)
        ctxMenu.addChildNative(ctxSub, -1)
        expect(ctxMenu.getItemLabels()).toEqual(listOf("Copy", "---", "More"))
        expect(ctxMenu.getSeparatorCount()).toEqual(1)
        expect(ctxMenu.getSubmenus().size).toEqual(1)

        val anchorBtn = AndroidButtonImpl().apply { setText("Anchor") }
        anchorBtn.ensureAndroidView(activity)
        ctxMenu.showAt(anchorBtn, 120, 240)
        AndroidHostTestKit.idleLooper(activity.mainLooper)
        expect(ctxMenu.isPopupShowing).toBe(true)
        expect(ctxMenu.lastPopupX).toEqual(120)
        expect(ctxMenu.lastPopupY).toEqual(240)
        expect(ctxMenu.triggerItemAt(0)).toBe(true)
        expect(copyClicks).toEqual(1)
        expect(ctxMenu.isPopupShowing).toBe(false)
        expect(ctxMenu.triggerItemAt(1)).toBe(false)
        ctxMenu.removeChildNative(ctxSep)
        ctxMenu.clearChildrenNative()
        expect(ctxMenu.items.isEmpty()).toBe(true)

        // 3. AndroidNavbarImpl
        val navbar = AndroidNavbarImpl()
        var navChanges = 0
        navbar.onNavbarChanged = { navChanges++ }
        navbar.setBrandTitle("Studio")
        navbar.setBrandIcon("res://drawable/logo")
        expect(navbar.getBrandTitle()).toEqual("Studio")
        expect(navbar.getBrandIcon()).toEqual("res://drawable/logo")
        expect(navbar.isBrandVisible()).toBe(true)
        expect(navbar.nativeWidget.attributes["brandTitle"]).toEqual("Studio")
        expect(navbar.nativeWidget.attributes["brandIcon"]).toEqual("res://drawable/logo")

        navbar.setShowBrand(false)
        expect(navbar.getShowBrand()).toEqual(false)
        expect(navbar.isBrandVisible()).toBe(false)
        expect(navbar.nativeWidget.attributes["brandTitle"]).toEqual("")
        expect(navbar.nativeWidget.attributes.containsKey("brandIcon")).toBe(false)

        val navBtn = AndroidButtonImpl().apply { setText("Action") }
        navbar.addChildNative(navBtn, -1)
        expect(navbar.items.size).toEqual(1)
        navbar.removeChildNative(navBtn)
        expect(navbar.items.isEmpty()).toBe(true)
        navbar.addChildNative(navBtn, 0)
        navbar.clearChildrenNative()
        expect(navbar.items.isEmpty()).toBe(true)
        expect(navChanges).toBeGreaterThan(0)

        navbar.dispose()
        ctxMenu.dispose()
        menu.dispose()
        controller.pause().stop().destroy()
    }
}
