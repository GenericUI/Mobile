package com.nexustools.genericui.android

import com.nexustools.genericui.component.action.Button
import com.nexustools.genericui.component.dock.DockHeaderAction
import com.nexustools.genericui.component.fragment.Fragment
import com.nexustools.genericui.component.fragment.FragmentBundle
import com.nexustools.genericui.component.fragment.FragmentLaunchCoordinator
import com.nexustools.genericui.component.shell.Application
import com.nexustools.genericui.component.system.PreferenceChangeListener
import com.nexustools.genericui.component.tabs.TabBarStyle
import com.nexustools.genericui.component.tabs.TabIconPlacement
import com.nexustools.genericui.component.tabs.TabPosition
import com.nexustools.genericui.component.typography.Text
import com.nexustools.genericui.core.GenericUI
import com.nexustools.genericui.core.GenericUiAppDescriptor
import com.nexustools.genericui.core.NativeFactory
import com.nexustools.genericui.enums.bootstrap.AlignItems
import com.nexustools.genericui.enums.bootstrap.BootstrapFlexGrow
import com.nexustools.genericui.enums.bootstrap.BootstrapHeight
import com.nexustools.genericui.enums.bootstrap.BootstrapOpacity
import com.nexustools.genericui.enums.bootstrap.BootstrapPointerEvents
import com.nexustools.genericui.enums.bootstrap.BootstrapType
import com.nexustools.genericui.enums.bootstrap.BootstrapVisibility
import com.nexustools.genericui.enums.bootstrap.BootstrapWidth
import com.nexustools.genericui.enums.bootstrap.DisplayMode
import com.nexustools.genericui.enums.bootstrap.FlexDirection
import com.nexustools.genericui.enums.bootstrap.FlexWrap
import com.nexustools.genericui.enums.bootstrap.JustifyContent
import com.nexustools.genericui.enums.bootstrap.OverflowBehavior
import com.nexustools.genericui.enums.bootstrap.PositionMode
import com.nexustools.genericui.enums.bootstrap.ShadowElevation
import com.nexustools.genericui.enums.bootstrap.SpacingScale
import com.nexustools.genericui.enums.css.CssDisplay
import com.nexustools.genericui.enums.css.CssPointerEvents
import com.nexustools.genericui.enums.css.CssPosition
import com.nexustools.genericui.enums.css.CssVisibility
import com.nexustools.genericui.enums.ui.ObjectFit
import com.nexustools.genericui.enums.ui.Orientation
import com.nexustools.genericui.enums.window.DisplayCutoutMode
import com.nexustools.genericui.enums.window.WindowState
import com.nexustools.genericui.event.KeyEvent
import com.nexustools.genericui.event.PointerEvent
import com.nexustools.genericui.event.WheelEvent
import com.nexustools.genericui.geometry.EdgeInsets
import com.nexustools.genericui.exception.NativeUninitializedException
import com.nexustools.genericui.geometry.Rect
import com.nexustools.genericui.geometry.Size
import com.nexustools.genericui.image.ImageBuffer
import com.nexustools.genericui.image.ImageColorSpace
import com.nexustools.genericui.image.PixelFormat
import com.nexustools.genericui.permission.PermissionId
import com.nexustools.genericui.style.bootstrap.ComponentBootstrap
import com.nexustools.genericui.style.color.BootstrapColorPalette
import com.nexustools.genericui.style.color.ImageTintMode
import com.nexustools.genericui.style.color.RgbaColor
import com.nexustools.genericui.style.css.ComponentStyle
import com.nexustools.genericui.style.css.ComputedStyle
import com.nexustools.genericui.style.css.CssAspectRatio
import com.nexustools.genericui.style.css.CssCornerRadii
import com.nexustools.genericui.style.css.CssEdgeLengths
import com.nexustools.genericui.style.css.CssFilter
import com.nexustools.genericui.style.css.CssFontFamily
import com.nexustools.genericui.style.css.CssLength
import com.nexustools.genericui.style.css.CssTransform
import com.nexustools.genericui.style.css.CssTransformOp
import com.nexustools.genericui.style.css.StyledVisualSpec
import com.nexustools.genericui.style.policy.StyleEngineMode
import com.nexustools.genericui.util.db.DatabaseColumnSpec
import com.nexustools.genericui.util.db.DatabaseColumnType
import com.nexustools.genericui.util.db.DatabaseFilter
import com.nexustools.genericui.util.db.DatabaseQuery
import com.nexustools.genericui.util.db.DatabaseRecord
import com.nexustools.genericui.util.db.DatabaseSortDirection
import com.nexustools.genericui.util.db.DatabaseTableSchema
import com.nexustools.genericui.window.TitleBar
import com.nexustools.genericui.window.WindowConfiguration
import com.nexustools.knode.codecs.BinaryValue
import com.nexustools.knode.jest.dsl.JestSuite
import com.nexustools.knode.jest.dsl.JestSuiteNode
import com.nexustools.knode.jest.dsl.expect
import com.nexustools.knode.jest.dsl.jestSuite

private class HeadlessSampleFragment : Fragment()
private class HeadlessSampleActivity : GenericUiFragmentActivity() {
    override fun createFragment(): Fragment = HeadlessSampleFragment()
}

private class HeadlessTestableBaseNativeImpl(
    prefix: String = "",
    tagName: String = ""
) : AndroidBaseNativeImpl(
    viewClassName = "android.view.View",
    componentClassPrefix = prefix,
    initialTagName = tagName
) {
    fun allowsAesthetic(): Boolean = allowsSystemAestheticStyles()
    fun allowsTypography(): Boolean = allowsSystemTypographyStyles()
    fun defaultPadding(): EdgeInsets = resolveDefaultPaddingPx()
    fun spacingScale(scale: SpacingScale?): Int? = spacingScaleToPx(scale)
    fun consumePendingFocus(): Boolean = consumePendingFocusSync()
    fun borderRadiusPx(defaultDp: Float = 6f): Float = resolveEffectiveBorderRadiusPx(defaultDp)
}

@JestSuite
val androidHeadlessNativeImplCoverageSuite: JestSuiteNode = jestSuite("AndroidHeadlessNativeImplCoverageTest") {
    var savedActiveFactory: NativeFactory? = null

    beforeEach {
        savedActiveFactory = GenericUI.activeFactory
        Application.current?.dispose()
        GenericUI.activeFactory = null
        AndroidViewHandle.activeContext = null
        AndroidPreferenceStoreImpl.applicationContext = null
        AndroidFileBrowserDialogImpl.activeHostActivity = null
        AndroidActivityRegistry.clear()
    }

    afterEach {
        Application.current?.dispose()
        GenericUI.activeFactory = savedActiveFactory
        AndroidViewHandle.activeContext = null
        AndroidPreferenceStoreImpl.applicationContext = null
        AndroidFileBrowserDialogImpl.activeHostActivity = null
        AndroidActivityRegistry.clear()
    }

    it("headlessBaseNativeImplCoversBootstrapStylesComputedStylesFocusEventsAndSubtreeEngine") {
        val parent = HeadlessTestableBaseNativeImpl(prefix = "vstack")
        parent.setAttribute("data-style-engine", "custom")
        val child = HeadlessTestableBaseNativeImpl(prefix = "panel")
        parent.nativeWidget.addChild(child.nativeWidget)

        expect(parent.resolveExplicitStyleEngineMode()).toEqual(StyleEngineMode.CUSTOM)
        expect(child.isInCustomStyleEngineSubtree()).toBe(true)
        expect(child.allowsAesthetic()).toBe(true)
        expect(child.allowsTypography()).toBe(true)

        expect(child.spacingScale(SpacingScale.ZERO)).toEqual(0)
        expect(child.spacingScale(SpacingScale.ONE)).toEqual(4)
        expect(child.spacingScale(SpacingScale.TWO)).toEqual(8)
        expect(child.spacingScale(SpacingScale.THREE)).toEqual(16)
        expect(child.spacingScale(SpacingScale.FOUR)).toEqual(24)
        expect(child.spacingScale(SpacingScale.FIVE)).toEqual(48)
        expect(child.spacingScale(SpacingScale.AUTO)).toBeNull()

        val card = HeadlessTestableBaseNativeImpl(prefix = "card")
        expect(card.defaultPadding()).toEqual(EdgeInsets(12, 12, 12, 12))
        val toast = HeadlessTestableBaseNativeImpl(prefix = "toast")
        expect(toast.defaultPadding()).toEqual(EdgeInsets(8, 12, 8, 12))
        expect(child.defaultPadding()).toEqual(EdgeInsets.ZERO)

        child.beginBatchAttach()
        child.setClass("one two")
        child.addClass("three")
        child.addClass("   ")
        child.removeClass("two")
        child.removeClass("")
        expect(child.hasClass("one three")).toBe(true)
        expect(child.hasClass("")).toBe(false)
        expect(child.getClass()).toEqual("one three")
        expect(child.getClasses()).toEqual(setOf("one", "three"))
        child.endBatchAttach()
        child.endBatchAttach() // depth == 0 no-op branch

        val bs = ComponentBootstrap().apply {
            type = BootstrapType.INFO
            width = BootstrapWidth.W_75
            height = BootstrapHeight.H_50
            opacity = BootstrapOpacity.OPACITY_75
            visibility = BootstrapVisibility.INVISIBLE
            shadow = ShadowElevation.SMALL
            margin = SpacingScale.ONE
            padding = SpacingScale.TWO
            position = PositionMode.FIXED
            flexGrow = BootstrapFlexGrow.GROW_1
            pointerEvents = BootstrapPointerEvents.NONE
        }
        child.applyComponentBootstrap(bs)
        expect(child.nativeWidget.attributes["layoutWidth"]).toEqual("75%")
        expect(child.nativeWidget.attributes["layoutHeight"]).toEqual("50%")
        expect(child.nativeWidget.attributes["visibility"]).toEqual("INVISIBLE")
        expect(child.nativeWidget.attributes["elevation"]).toEqual("2.0")
        expect(child.resolveEffectiveCssPosition()).toEqual(CssPosition.FIXED)
        expect(child.getPaddingScale()).toEqual(SpacingScale.TWO)
        expect(child.getMargin()).toEqual(EdgeInsets(4, 4, 4, 4))
        expect(child.getPadding()).toEqual(EdgeInsets(8, 8, 8, 8))

        // Clear bootstrap width/height and switch to Visibility.VISIBLE + DisplayMode.NONE
        child.applyComponentBootstrap(ComponentBootstrap().apply {
            width = null
            height = null
            visibility = BootstrapVisibility.VISIBLE
            display = DisplayMode.NONE
            shadow = ShadowElevation.NONE
        })
        expect(child.isVisible()).toBe(false)
        expect(child.nativeWidget.attributes["visibility"]).toEqual("VISIBLE")
        child.setVisible(true)
        expect(child.isVisible()).toBe(true)

        // Switching parent to native strips aesthetic/typography attributes on child
        parent.setAttribute("data-style-engine", "native")
        child.onStyleEngineModeChanged()
        expect(child.isInCustomStyleEngineSubtree()).toBe(false)
        expect(child.allowsAesthetic()).toBe(false)

        // sanitizeIncomingStyledVisuals
        val plain = HeadlessTestableBaseNativeImpl(prefix = "plain")
        plain.applyComponentBootstrap(ComponentBootstrap().apply {
            type = BootstrapType.PRIMARY
            outline = true
        })
        val primaryColor = BootstrapColorPalette.resolveColor(BootstrapType.PRIMARY, AndroidViewHandle.isDarkTheme())
        val sanitized = plain.sanitizeIncomingStyledVisuals(
            StyledVisualSpec(textColor = primaryColor, borderColor = primaryColor, borderWidthPx = 1f)
        )
        expect(sanitized.textColor).toBeNull()
        expect(sanitized.borderColor).toBeNull()

        // ComponentStyle & ComputedStyle
        val styled = AndroidStyledContainerImpl()
        styled.applyComponentStyle(
            ComponentStyle().apply {
                backgroundColor = RgbaColor(12, 34, 56, 255)
                color = RgbaColor(240, 240, 240, 255)
                borderColor = RgbaColor(80, 90, 100, 255)
                borderWidth = CssEdgeLengths.all(CssLength.px(2f))
                borderRadius = CssCornerRadii.px(10f)
                fontFamily = CssFontFamily.named("SansSerif")
                fontSize = CssLength.px(15f)
                lineHeight = CssLength.px(22f)
                letterSpacing = CssLength.px(0.5f)
                flexDirection = FlexDirection.ROW
                flexWrap = FlexWrap.WRAP
                alignItems = AlignItems.CENTER
                justifyContent = JustifyContent.BETWEEN
                gap = CssLength.px(8f)
                width = CssLength.px(200f)
                height = CssLength.px(100f)
                padding = CssEdgeLengths.all(CssLength.px(6f))
                margin = CssEdgeLengths.all(CssLength.px(4f))
                aspectRatio = CssAspectRatio(4f, 3f)
                flexGrow = 1.5f
                flexShrink = 0.25f
                flexBasis = CssLength.AUTO
                visibility = CssVisibility.HIDDEN
                transform = CssTransform(listOf(CssTransformOp.Scale(1.2f, 1.2f)))
            }
        )
        expect(styled.nativeWidget.attributes["aspectRatio"]).toEqual("4.0 / 3.0")
        expect(styled.nativeWidget.attributes["flexBasis"]).toEqual("auto")
        expect(styled.resolveEffectiveTransform().operations.size).toEqual(1)

        styled.applyComputedStyle(
            ComputedStyle(
                opacity = 0.6f,
                overflowX = OverflowBehavior.AUTO,
                overflowY = OverflowBehavior.SCROLL,
                display = CssDisplay.NONE,
                pointerEvents = CssPointerEvents.NONE,
                zIndex = 5,
                width = CssLength.percent(100f),
                height = CssLength.AUTO,
                aspectRatio = CssAspectRatio.AUTO
            )
        )
        expect(styled.isVisible()).toBe(false)
        // baseComponentStyle.width = 200px takes precedence over baseComputedStyle.width in syncAndroidView()
        expect(styled.nativeWidget.fillMaxWidth).toBe(false)
        expect(styled.nativeWidget.layerZIndex).toEqual(5)

        val percentStyled = AndroidStyledContainerImpl()
        percentStyled.applyComputedStyle(
            ComputedStyle(
                display = CssDisplay.NONE,
                zIndex = 6,
                width = CssLength.percent(100f),
                height = CssLength.AUTO
            )
        )
        expect(percentStyled.isVisible()).toBe(false)
        expect(percentStyled.nativeWidget.fillMaxWidth).toBe(true)
        expect(percentStyled.nativeWidget.layerZIndex).toEqual(6)
        percentStyled.dispose()

        // Focus, tooltip, preferred size, bounds, callbacks, transitions
        child.setTooltipText("Tip")
        expect(child.getTooltipText()).toEqual("Tip")
        child.applyPreferredSizeInternal(Size(150, 75))
        expect(child.getBounds()).toEqual(Rect(0, 0, 150, 75))
        child.applyPreferredSizeInternal(null)
        expect(child.nativeWidget.hasExplicitPreferredWidth).toBe(false)
        expect(child.borderRadiusPx(6f)).toBeCloseTo(6f, 2)

        child.setFocusedState(true)
        expect(child.isFocusedState()).toBe(true)
        expect(child.consumePendingFocus()).toBe(true)
        child.setFocusable(false)
        expect(child.isFocusable()).toBe(false)
        expect(child.isFocusedState()).toBe(false)

        var clicks = 0
        var enters = 0
        var leaves = 0
        var ctxMenus = 0
        child.setOnClick { clicks++ }
        child.setOnDoubleClick {}
        child.setOnContextMenu { ctxMenus++ }
        child.setOnPointerDown {}
        child.setOnPointerMove {}
        child.setOnPointerUp {}
        child.setOnPointerEnter { enters++ }
        child.setOnPointerLeave { leaves++ }
        child.setOnWheel {}
        child.setOnKeyDown {}
        child.setOnKeyUp {}
        child.setOnLayoutSizeChanged { _, _ -> }
        child.setOnLayoutSizeChanged(null)

        expect(child.performClick()).toBe(true)
        child.dispatchClick()
        expect(clicks).toEqual(2)
        expect(child.performLongPress(3f, 4f)).toBe(true)
        child.dispatchContextMenu(PointerEvent(1f, 2f, button = 2))
        expect(ctxMenus).toEqual(2)
        child.dispatchPointerEnter(PointerEvent())
        child.dispatchPointerLeave(PointerEvent())
        expect(enters).toEqual(1)
        expect(leaves).toEqual(1)
        expect(child.supportsNativeTransitions()).toBe(true)

        child.setAttribute("data-stacking-mode", "layered")
        expect(child.nativeWidget.isLayeredContainer).toBe(true)
        child.setAttribute("data-stacking-mode", null)

        parent.dispose()
        child.dispose()
        card.dispose()
        toast.dispose()
        plain.dispose()
        styled.dispose()
    }

    it("headlessWindowAndActivityRegistryCoverMenuBarTitleBarStateAndBundleJson") {
        val win = AndroidWindowImpl()
        val caps = win.getTitleCapabilities()
        expect(caps.isSupported).toBe(true)
        expect(caps.titleBarRendersAsNavbar).toBe(true)

        val resizes = mutableListOf<WindowConfiguration>()
        val focuses = mutableListOf<Boolean>()
        var closeAllowed = false
        win.setOnWindowResize { resizes.add(it) }
        win.setOnWindowFocusChanged { focuses.add(it) }
        win.setOnWindowCloseRequested { closeAllowed }

        win.setTitle("Headless Win")
        expect(win.getTitle()).toEqual("Headless Win")
        win.setMinWindowSize(Size(400, 300))
        expect(win.getMinWindowSize()).toEqual(Size(400, 300))
        win.setWindowSize(Size(800, 600))
        expect(resizes.last().widthPx).toEqual(800)
        win.setMinWindowSize(null)
        expect(win.getMinWindowSize()).toBeNull()

        val lead = Button("Lead")
        val tb = TitleBar(
            showWindowTitle = false,
            showWindowIcon = true,
            iconPath = "res://drawable/ic_win"
        ).apply {
            addLeading(lead)
        }
        win.applyTitleBarInstructions(tb)
        expect(win.getTitleBarInstructions()).toEqual(tb)

        val menuBar = AndroidMenuBarImpl()
        val menu = AndroidMenuImpl().apply { setLabel("Edit") }
        var itemClicks = 0
        val item = AndroidMenuItemImpl(checkable = true).apply {
            setLabel("Undo")
            setOnClick { itemClicks++ }
        }
        menu.addChildNative(item, -1)
        menu.addChildNative(AndroidDividerImpl(), -1)
        menuBar.addChildNative(menu, -1)
        win.setMenuBarNative(menuBar)
        expect(win.synthesizedMenuBarNavbar).toBeNotNull()
        win.mobileMenuBarDropdownButton?.performClick()
        win.mobileMenuBarPopupMenu?.triggerItemAt(0)
        expect(itemClicks).toEqual(1)

        val navBar = AndroidNavbarImpl()
        win.setNavBarNative(navBar)
        val bottomNav = AndroidBottomNavigationBarImpl()
        win.setBottomNavigationBarNative(bottomNav)

        val fsChild = AndroidContainerImpl()
        win.setFullscreenElement(fsChild, DisplayCutoutMode.SHORT_EDGES)
        expect(win.isFullscreen()).toBe(true)
        expect(win.getFullscreenElement()).toBe(fsChild)
        win.setWindowState(WindowState.NORMAL)
        expect(win.isFullscreen()).toBe(false)
        win.setWindowState(WindowState.FULLSCREEN)
        expect(win.isFullscreen()).toBe(true)
        win.setFullscreen(false)

        win.configureAsToolModalWindow(null, showInTaskbar = false, minimizable = false, alwaysOnTopOfOwner = true)
        expect(win.nativeWidget.attributes["tool-modal"]).toEqual("true")
        win.showWindow()
        expect(focuses).toEqual(listOf(true))
        win.closeWindow()
        expect(win.isVisible()).toBe(true)
        closeAllowed = true
        win.closeWindow()
        expect(win.isVisible()).toBe(false)
        win.dispose()
        fsChild.dispose()

        // ActivityRegistry pure-Kotlin registration & JSON bundle serialization
        AndroidActivityRegistry.register(HeadlessSampleFragment::class, HeadlessSampleActivity::class.java, isMain = true)
        expect(AndroidActivityRegistry.isRegistered(HeadlessSampleFragment::class)).toBe(true)
        expect(AndroidActivityRegistry.getActivityClass(HeadlessSampleFragment::class)).toEqual(HeadlessSampleActivity::class.java)
        expect(AndroidActivityRegistry.requireActivityClass(HeadlessSampleFragment::class)).toEqual(HeadlessSampleActivity::class.java)
        expect(AndroidActivityRegistry.registeredFragmentClasses().contains(HeadlessSampleFragment::class)).toBe(true)
        AndroidActivityRegistry.installAsPlatformLauncher()
        expect(FragmentLaunchCoordinator.platformLauncher === AndroidActivityRegistry).toBe(true)

        var providerRuns = 0
        val desc = GenericUiAppDescriptor(
            appName = "HeadlessDesc",
            resourceRegistryInstaller = { providerRuns++ },
            providerInstallers = listOf { providerRuns++ }
        )
        AndroidActivityRegistry.ensureDescriptorProvidersInstalled(desc)
        AndroidActivityRegistry.ensureDescriptorProvidersInstalled(desc)
        expect(providerRuns).toEqual(2)

        val bundle = FragmentBundle().apply {
            putString("s", "a\nb\"c\\d\t\r")
            putInt("i", 7)
            putLong("l", 123L)
            putDouble("d", 1.25)
            putBoolean("b", true)
            put("list", listOf("x", "y"))
            putString("n", null)
        }
        val json = AndroidActivityRegistry.serializeFragmentBundleToJson(bundle)
        val decoded = AndroidActivityRegistry.deserializeFragmentBundleFromJson(json)
        expect(decoded.getString("s")).toEqual("a\nb\"c\\d\t\r")
        expect(decoded.getInt("i")).toEqual(7)
        expect(decoded.getLong("l")).toEqual(123L)
        expect(decoded.getDouble("d") ?: 0.0).toBeCloseTo(1.25, 3)
        expect(decoded.getBoolean("b")).toBe(true)

        expect(AndroidActivityRegistry.resolveActiveActivity()).toBeNull()
        expect(AndroidActivityRegistry.requestRuntimePermissions(emptyArray()) {}).toBe(false)
        AndroidActivityRegistry.dispatchPermissionResults(5000, arrayOf("p"), intArrayOf(0))
        AndroidActivityRegistry.unregister(HeadlessSampleFragment::class)
        expect(AndroidActivityRegistry.isRegistered(HeadlessSampleFragment::class)).toBe(false)
    }

    it("headlessWidgetsImageTabsLazyGridDockStyledControlsPrefsDbAndDialogsCoverStateWiring") {
        // 1. AndroidImageImpl
        val img = AndroidImageImpl()
        var loads = 0
        img.setOnLoad { loads++ }
        img.setOnError {}
        img.setFallbackText("Alt")
        img.setAntialiasing(false)
        expect(img.isAntialiasing()).toBe(false)
        expect(img.isLoading()).toBe(false)
        img.setObjectFit(ObjectFit.COVER)
        expect(img.getObjectFit()).toEqual(ObjectFit.COVER)
        img.setTintColor(RgbaColor(10, 20, 30, 255))
        expect(img.getTintColor()).toEqual(RgbaColor(10, 20, 30, 255))
        img.setTintMode(ImageTintMode.MONOCOLOR_AUTO_THEME)
        expect(img.getTintMode()).toEqual(ImageTintMode.MONOCOLOR_AUTO_THEME)
        val buf = ImageBuffer(4, 4, PixelFormat.RGBA_8888, ImageColorSpace.SRGB)
        img.setImageBuffer(buf)
        expect(loads).toEqual(1)
        expect(img.getSourceUrl()?.startsWith("memory://")).toBe(true)
        img.setSourceUrl(img.getSourceUrl())
        expect(loads).toEqual(2)
        img.setImageBuffer(null)
        img.setSourceUrl(null)
        img.setPlaceholderUrl(null)
        expect(img.getPlaceholderUrl()).toBeNull()
        img.applyPreferredSizeInternal(Size(100, 100))
        expect(img.getResolvedDecodeTargetDimensions().first).toEqual(200)
        img.dispose()

        // 2. AndroidTabImpl & AndroidTabContainerImpl
        val tab = AndroidTabImpl(initialClosable = true)
        tab.setTabIdNative("t1")
        tab.setIconNative("res://drawable/ic_file")
        tab.setIconSizePxNative(24)
        tab.setIconPlacementNative(TabIconPlacement.TOP)
        tab.setTintImageToThemeNative(false)
        tab.setTooltipNative("File Tab")
        tab.setClosableNative(false)
        tab.setSelectedNative(true)
        tab.setBadgeNative(null, null)
        val customHdr = AndroidTextImpl().apply { setText("H") }
        tab.setCustomHeaderComponentNative(customHdr)
        expect(tab.tabIdVal).toEqual("t1")
        expect(tab.iconSizePxVal).toEqual(24)
        expect(tab.iconPlacementVal).toEqual(TabIconPlacement.TOP)
        expect(tab.tintImageToThemeVal).toBe(false)
        expect(tab.closableVal).toBe(false)
        expect(tab.selectedVal).toBe(true)
        expect(tab.customHeaderImpl).toBe(customHdr)
        tab.setCustomHeaderComponentNative(null)

        val tabContainer = AndroidTabContainerImpl()
        var selectedIdx = -1
        tabContainer.setOnTabSelected { selectedIdx = it }
        tabContainer.setOnTabCloseRequested { true }
        tabContainer.addTabNative(tab, AndroidContainerImpl(), 0)
        tabContainer.addTabNative("Second", AndroidContainerImpl(), -1)
        tabContainer.addButtonTabNative(AndroidTabImpl(false).apply { setTitleNative("+") }, -1)
        tabContainer.updateTabNative(1, AndroidTabImpl(true).apply { setTitleNative("Updated") })
        tabContainer.setTabTitleNative(1, "Renamed")
        tabContainer.setTabPositionNative(TabPosition.BOTTOM)
        tabContainer.setTabBarStyleNative(TabBarStyle.PILLS)
        tabContainer.setFullWidthTabsNative(true)
        tabContainer.setSelectedTabIndex(1, fadeTransition = true)
        expect(selectedIdx).toEqual(1)
        expect(tabContainer.getSelectedTabIndex()).toEqual(1)
        tabContainer.removeTabNative(1)
        tabContainer.dispose()

        // 3. AndroidLazyListImpl & AndroidLazyGridImpl
        val lazyList = AndroidLazyListImpl()
        expect(lazyList.viewportPool.mountedCount).toEqual(0)
        lazyList.estimatedItemExtentPx = 40
        lazyList.setOnItemExtentMeasured { _, _ -> }
        lazyList.beginViewportScrollScope()
        val c1 = AndroidTextImpl().apply { setText("A") }
        lazyList.addChildNative(c1, 0)
        lazyList.endViewportScrollScope()
        lazyList.updateViewportMetrics(10f, 100f, 0, 2, 0f, 50f, 150f)
        expect(lazyList.firstVisibleIndex).toEqual(0)
        expect(lazyList.lastVisibleIndex).toEqual(2)
        // totalItemCount defaults to 0, so mountedItemIndices is empty until setItemCount is supplied
        expect(lazyList.mountedItemIndices).toEqual(emptySet<Int>())
        lazyList.setItemCount(5) { idx -> AndroidTextImpl().apply { setText("Item$idx") } }
        lazyList.updateViewportMetrics(10f, 100f, 0, 2, 0f, 50f, 150f)
        expect(lazyList.mountedItemIndices).toEqual(setOf(0, 1, 2))
        lazyList.notifyItemRangeChanged(0, 1)
        lazyList.removeChildNative(c1)
        lazyList.clearChildrenNative()
        lazyList.dispose()

        val lazyGrid = AndroidLazyGridImpl()
        expect(lazyGrid.viewportPool.mountedCount).toEqual(0)
        lazyGrid.setColumns(3)
        lazyGrid.setEstimatedRowExtent(80f, overscanRows = 1)
        expect(lazyGrid.estimatedRowHeightPx).toEqual(80)
        lazyGrid.setOnViewportScrollChanged { _, _ -> }
        lazyGrid.setItemCount(6) { idx -> AndroidTextImpl().apply { setText("G$idx") } }
        lazyGrid.updateViewportMetrics(0f, 160f, 0, 5, 0f, 0f, 160f)
        lazyGrid.scrollToIndex(3)
        expect(lazyGrid.firstVisibleIndex).toBeGreaterThanOrEqual(0)
        expect(lazyGrid.lastVisibleIndex).toBeGreaterThanOrEqual(0)
        expect(lazyGrid.mountedItemIndices.isNotEmpty()).toBe(true)
        lazyGrid.dispose()

        // 4. AndroidDockPanelImpl
        val dock = AndroidDockPanelImpl()
        var collapsedVal: Boolean? = null
        dock.setOnCollapsedChanged { collapsedVal = it }
        dock.setIcon("res://drawable/ic_dock")
        dock.setCollapsed(true)
        expect(dock.isCollapsed()).toBe(true)
        dock.setFloating(true)
        expect(dock.isFloating()).toBe(true)
        val actions = listOf(DockHeaderAction(id = "act", label = "Act", onClick = {}))
        dock.setHeaderActions(actions)
        expect(dock.getHeaderActions().size).toEqual(1)
        expect(collapsedVal).toBeNull()
        dock.dispose()

        // 5. AndroidTextInputImpl, AndroidButtonImpl, AndroidStyledTextInputImpl, AndroidStyledButtonImpl
        val textInput = AndroidTextInputImpl()
        var textVal = ""
        textInput.setOnValueChanged { textVal = it }
        textInput.setOnSubmit {}
        textInput.setPlaceholder("Enter")
        expect(textInput.getPlaceholder()).toEqual("Enter")
        textInput.setValue("abc")
        expect(textInput.getValue()).toEqual("abc")
        expect(textVal).toEqual("abc")
        textInput.setReadOnly(true)
        textInput.setPasswordMode(true)
        textInput.setMultiline(true)
        textInput.setFocusable(false)
        textInput.dispose()

        val btn = AndroidButtonImpl()
        btn.setText("Click")
        btn.setIcon("res://drawable/ic_ok")
        expect(btn.getText()).toEqual("Click")
        expect(btn.getIcon()).toEqual("res://drawable/ic_ok")
        btn.dispose()

        val styledInput = AndroidStyledTextInputImpl()
        styledInput.setBaseVisuals(StyledVisualSpec(borderRadiusPx = 8f, padding = EdgeInsets(4, 6, 4, 6)))
        styledInput.setHoverVisuals(StyledVisualSpec(opacity = 0.9f))
        styledInput.setFocusVisuals(StyledVisualSpec(focusRingWidthPx = 2f))
        styledInput.setActiveVisuals(StyledVisualSpec(opacity = 0.8f))
        styledInput.setDisabledVisuals(StyledVisualSpec(opacity = 0.5f))
        expect(styledInput.getBaseVisuals().borderRadiusPx).toEqual(8f)
        expect(styledInput.getHoverVisuals()).toBeNotNull()
        expect(styledInput.getFocusVisuals()).toBeNotNull()
        expect(styledInput.getActiveVisuals()).toBeNotNull()
        expect(styledInput.getDisabledVisuals()).toBeNotNull()
        styledInput.setHoveredState(true)
        styledInput.setFocusedState(true)
        styledInput.setActivePressedState(true)
        expect(styledInput.isHoveredState()).toBe(true)
        expect(styledInput.isFocusedState()).toBe(true)
        expect(styledInput.isActivePressedState()).toBe(true)
        styledInput.setEnabled(false)
        expect(styledInput.isHoveredState()).toBe(false)
        styledInput.dispose()

        val styledBtn = AndroidStyledButtonImpl()
        styledBtn.setBaseVisuals(StyledVisualSpec(backgroundColor = RgbaColor(10, 20, 30, 255), padding = EdgeInsets(4, 8, 4, 8)))
        styledBtn.setHoverVisuals(StyledVisualSpec(opacity = 0.9f))
        styledBtn.setFocusVisuals(StyledVisualSpec(borderWidthPx = 2f))
        styledBtn.setActiveVisuals(StyledVisualSpec(opacity = 0.8f))
        styledBtn.setDisabledVisuals(StyledVisualSpec(opacity = 0.5f))
        expect(styledBtn.getBaseVisuals().padding).toEqual(EdgeInsets(4, 8, 4, 8))
        expect(styledBtn.getHoverVisuals()).toBeNotNull()
        expect(styledBtn.getFocusVisuals()).toBeNotNull()
        expect(styledBtn.getActiveVisuals()).toBeNotNull()
        expect(styledBtn.getDisabledVisuals()).toBeNotNull()
        expect(styledBtn.getStyledVisuals()).toBeNotNull()
        expect(styledBtn.getComputedStyle()).toBeNull()
        styledBtn.setHoveredState(true)
        styledBtn.setFocusedState(true)
        styledBtn.setActivePressedState(true)
        expect(styledBtn.isHoveredState()).toBe(true)
        expect(styledBtn.isFocusedState()).toBe(true)
        expect(styledBtn.isActivePressedState()).toBe(true)
        styledBtn.setEnabled(false)
        expect(styledBtn.isActivePressedState()).toBe(false)
        styledBtn.dispose()

        // 6. AndroidPreferenceStoreImpl fallback store (headless)
        val prefs = AndroidPreferenceStoreImpl(appName = "HeadlessPrefs_${System.nanoTime()}", context = null)
        val prefEvents = mutableListOf<String?>()
        val prefListener = PreferenceChangeListener { _, k, _ -> prefEvents.add(k) }
        prefs.addChangeListener(prefListener)
        prefs.writeValue("k1", BinaryValue.ofString("v1"))
        prefs.writeValue("k2", BinaryValue.ofInt(10))
        expect(prefs.contains("k1")).toBe(true)
        expect(prefs.keys()).toEqual(setOf("k1", "k2"))
        expect(prefs.readValue("k1")?.asString()).toEqual("v1")
        expect(prefs.flush()).toBe(true)
        prefs.remove("k1")
        expect(prefs.contains("k1")).toBe(false)
        prefs.clear()
        expect(prefs.keys().isEmpty()).toBe(true)
        prefs.removeChangeListener(prefListener)
        prefs.dispose()

        // 7. AndroidStandardDialogsImpl headless fail-closed cancel paths + PermissionManager uninitialized guard
        val dialogs = AndroidStandardDialogsImpl()
        var alertOk = false
        var confirmOk: Boolean? = null
        var promptOk: String? = "sentinel"
        var choiceOk: Int? = 99
        var colorOk: RgbaColor? = RgbaColor(1, 2, 3, 255)
        dialogs.showAlert(null, "T", "M", BootstrapType.INFO, "OK") { alertOk = true }
        dialogs.showConfirm(null, "T", "M", "Y", "N", BootstrapType.PRIMARY) { confirmOk = it }
        dialogs.showPrompt(null, "T", "M", "def", "ph", "Y", "N") { promptOk = it }
        dialogs.showChoice(null, "T", "M", listOf("A", "B"), 1) { choiceOk = it }
        dialogs.showColorChooser(null, "T", RgbaColor(1, 2, 3, 255)) { colorOk = it }
        expect(alertOk).toBe(true)
        expect(confirmOk).toEqual(false)
        expect(promptOk).toBeNull()
        expect(choiceOk).toBeNull()
        expect(colorOk).toBeNull()
        dialogs.dispose()

        val prevAppCtx = AndroidPreferenceStoreImpl.applicationContext
        val prevViewCtx = AndroidViewHandle.activeContext
        val prevDialogAct = AndroidFileBrowserDialogImpl.activeHostActivity
        val prevFragAct = AndroidActivityRegistry.resolveActiveActivity() as? GenericUiFragmentActivity
        try {
            AndroidPreferenceStoreImpl.applicationContext = null
            AndroidViewHandle.activeContext = null
            AndroidFileBrowserDialogImpl.activeHostActivity = null
            AndroidActivityRegistry.setActiveFragmentActivity(null)
            val uninitPerms = AndroidPermissionManagerImpl(null)
            var threwUninit = false
            try {
                uninitPerms.checkPermission(PermissionId("camera"))
            } catch (_: NativeUninitializedException) {
                threwUninit = true
            }
            expect(threwUninit).toBe(true)
            uninitPerms.dispose()
        } finally {
            AndroidPreferenceStoreImpl.applicationContext = prevAppCtx
            AndroidViewHandle.activeContext = prevViewCtx
            AndroidFileBrowserDialogImpl.activeHostActivity = prevDialogAct
            AndroidActivityRegistry.setActiveFragmentActivity(prevFragAct)
        }
    }

    it("headlessDatabaseNativeImplCoversInMemoryCrudSchemaEvolutionAndQueries") {
        val db = AndroidDatabaseNativeImpl(databaseName = "HeadlessDb", filePath = ":memory:", version = 1, context = null)
        try {
            val schema = DatabaseTableSchema(
                tableName = "notes",
                primaryKeyColumn = "id",
                columns = listOf(
                    DatabaseColumnSpec("id", DatabaseColumnType.STRING, primaryKey = true, nullable = false),
                    DatabaseColumnSpec("title", DatabaseColumnType.STRING, nullable = false),
                    DatabaseColumnSpec("rank", DatabaseColumnType.INT64, nullable = false),
                    DatabaseColumnSpec("blob", DatabaseColumnType.BLOB, nullable = true)
                )
            )
            expect(db.defineTable(schema)).toBe(true)
            expect(db.tables().contains("notes")).toBe(true)
            expect(
                db.putRecord(
                    "notes",
                    DatabaseRecord("n1")
                        .withString("id", "n1")
                        .withString("title", "First")
                        .withLong("rank", 10L)
                        .withBytes("blob", byteArrayOf(1, 2))
                )
            ).toBe(true)
            expect(
                db.putRecord(
                    "notes",
                    DatabaseRecord("n2")
                        .withString("id", "n2")
                        .withString("title", "Second")
                        .withLong("rank", 20L)
                )
            ).toBe(true)
            expect(db.count(DatabaseQuery(table = "notes"))).toEqual(2L)
            val rows = db.query(
                DatabaseQuery(table = "notes")
                    .where(DatabaseFilter.gte("rank", 15L))
                    .orderBy("rank", DatabaseSortDirection.DESCENDING)
                    .limit(5)
            )
            expect(rows.size).toEqual(1)
            expect(rows[0].getString("title")).toEqual("Second")
            expect(db.deleteWhere(DatabaseQuery(table = "notes").where(DatabaseFilter.eq("id", "n1")))).toEqual(1)
            expect(db.dropTable("notes")).toBe(true)
        } finally {
            db.dispose()
        }
    }
}
