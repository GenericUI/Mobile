@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package com.nexustools.genericui.ios

import com.nexustools.genericui.component.action.Button
import com.nexustools.genericui.component.action.styled.StyledButton
import com.nexustools.genericui.component.form.Select
import com.nexustools.genericui.component.form.SelectOption
import com.nexustools.genericui.component.fragment.Fragment
import com.nexustools.genericui.component.fragment.helper.CompactChromePlacement
import com.nexustools.genericui.component.fragment.helper.TabbedChromeMode
import com.nexustools.genericui.component.fragment.helper.TabbedChromeStyle
import com.nexustools.genericui.component.fragment.helper.TabbedFragment
import com.nexustools.genericui.component.fragment.helper.TabbedFragmentConfig
import com.nexustools.genericui.component.fragment.helper.TabItemSpec
import com.nexustools.genericui.component.layout.Container
import com.nexustools.genericui.component.layout.LayeredContainer
import com.nexustools.genericui.component.layout.ScrollView
import com.nexustools.genericui.component.layout.VStack
import com.nexustools.genericui.component.layout.styled.StyledContainer
import com.nexustools.genericui.component.shell.Application
import com.nexustools.genericui.component.shell.FragmentApplication
import com.nexustools.genericui.component.shell.SplitPane
import com.nexustools.genericui.component.shell.Window
import com.nexustools.genericui.component.tabs.Tab
import com.nexustools.genericui.component.tabs.TabContainer
import com.nexustools.genericui.component.tabs.TabPosition
import com.nexustools.genericui.core.GenericUI
import com.nexustools.genericui.enums.bootstrap.BootstrapHeight
import com.nexustools.genericui.enums.bootstrap.BootstrapWidth
import com.nexustools.genericui.enums.bootstrap.SpacingScale
import com.nexustools.genericui.enums.ui.GlassSurfaceStyle
import com.nexustools.genericui.enums.ui.Orientation
import com.nexustools.genericui.geometry.EdgeInsets
import com.nexustools.genericui.geometry.Size
import com.nexustools.genericui.ipados.IpadosNativeFactory
import com.nexustools.genericui.ipados.IpadosWindowImpl
import com.nexustools.genericui.style.css.CssLength
import com.nexustools.genericui.window.WindowConfiguration
import com.nexustools.knode.jest.dsl.JestSuite
import com.nexustools.knode.jest.dsl.JestSuiteNode
import com.nexustools.knode.jest.dsl.expect
import com.nexustools.knode.jest.dsl.jestSuite
import kotlinx.cinterop.useContents
import platform.CoreGraphics.CGRectMake
import platform.UIKit.UIButtonConfigurationCornerStyleCapsule
import platform.UIKit.UIControlStateNormal
import platform.UIKit.UIGlassEffect
import platform.UIKit.UIImageRenderingMode
import platform.UIKit.UIView
import kotlin.math.abs

private fun forceRecursiveLayoutTree(view: UIView) {
    view.setNeedsLayout()
    view.layoutIfNeeded()
    for (sub in view.subviews.filterIsInstance<UIView>()) {
        forceRecursiveLayoutTree(sub)
    }
}

private class CustomUnderscrollViewImpl : IosBaseNativeImpl(
    nativeWidget = UikitViewHandle(UIView(frame = CGRectMake(0.0, 0.0, 320.0, 480.0))),
    componentClassPrefix = "custom-underscroll"
) {
    override val participatesInGlassUnderscroll: Boolean get() = true

    var syncCalls: Int = 0
    var lastAutoTopPt: Double = 0.0
    var lastAutoBottomPt: Double = 0.0

    override fun syncGlassContentInsetsIfNeeded() {
        syncCalls++
        val meta = UikitViewLayoutRegistry.get(uiView)
        lastAutoTopPt = meta.autoGlassContentInsetTopPt
        lastAutoBottomPt = meta.autoGlassContentInsetBottomPt
    }
}

@JestSuite
val iosGlassBottomBarAndUnderscrollSuite: JestSuiteNode = jestSuite("IosGlassBottomBarAndUnderscrollTest") {

    it("iosWindowImplReportsWidthDpEqualToWindowPointsRegardlessOfScale") {
        val winImpl = IosWindowImpl()
        val resizes = mutableListOf<WindowConfiguration>()
        winImpl.setOnWindowResize { resizes.add(it) }

        winImpl.setWindowSize(Size(402, 874))
        expect(resizes.last().widthDp).toEqual(402)
        expect(resizes.last().heightDp).toEqual(874)
        expect(resizes.last().widthPx).toEqual(402)
        expect(resizes.last().heightPx).toEqual(874)

        winImpl.setWindowSize(Size(1024, 768))
        expect(resizes.last().widthDp).toEqual(1024)
        expect(resizes.last().heightDp).toEqual(768)

        winImpl.dispose()
    }

    it("glassSurfaceAppearanceCreatesCapsuleGlassBackdropAndRespectsCustomEngine") {
        val container = Container().apply {
            style.width = CssLength.px(160)
            style.height = CssLength.px(44)
        }
        val styledBox = StyledContainer().apply {
            style.width = CssLength.px(200)
            style.height = CssLength.px(44)
        }
        val glassBtn = Button(text = "", icon = "chevron.left").apply {
            style.width = CssLength.px(44)
            style.height = CssLength.px(44)
        }
        val styledGlassBtn = StyledButton(text = "", icon = "square.on.square").apply {
            style.width = CssLength.px(44)
            style.height = CssLength.px(44)
        }
        val select = Select(options = listOf(SelectOption("a", "A")), selectedValue = "a")
        Application.current?.dispose()
        val prevFactory = GenericUI.activeFactory
        val factory = IosNativeFactory()
        GenericUI.initialize(factory)
        val hostWin = Window("GlassAppearanceTest")
        try {
            val hostRoot = VStack().apply {
                addChild(container)
                addChild(styledBox)
                addChild(glassBtn)
                addChild(styledGlassBtn)
                addChild(select)
            }
            hostWin.setContent(hostRoot)
            hostWin.show(factory)

            val containerImpl = container.nativeImpl as IosContainerImpl
            container.glassSurfaceStyle = GlassSurfaceStyle.REGULAR
            container.glassSurfaceCornerRadiusPx = 999f
            container.isFloatingGlassChrome = true
            containerImpl.uiViewForTest().setFrame(CGRectMake(0.0, 0.0, 160.0, 44.0))
            forceRecursiveLayoutTree(containerImpl.uiViewForTest())

            val backdrop = containerImpl.glassBackdropEffectView
            expect(backdrop).toBeNotNull()
            expect(backdrop?.userInteractionEnabled).toBe(false)
            if (UikitEnvironment.supportsLiquidGlassEffect()) {
                expect(backdrop?.effect is UIGlassEffect).toBe(true)
                expect(backdrop?.cornerConfiguration).toBeNotNull()
            }

            // Switching to StyleEngineMode.CUSTOM removes native glass backdrop
            container.setAttribute("data-style-engine", "custom")
            expect(containerImpl.glassBackdropEffectView).toBeNull()

            // Switching back restores it, and NONE clears it
            container.setAttribute("data-style-engine", "native")
            expect(containerImpl.glassBackdropEffectView).toBeNotNull()
            container.glassSurfaceStyle = GlassSurfaceStyle.NONE
            expect(containerImpl.glassBackdropEffectView).toBeNull()

            // StyledContainer & StyledButton circular 44pt glass capsule + Custom guard
            val styledImpl = styledBox.nativeImpl as IosStyledContainerImpl
            styledBox.glassSurfaceStyle = GlassSurfaceStyle.REGULAR
            styledBox.glassSurfaceCornerRadiusPx = 999f
            styledBox.isFloatingGlassChrome = true
            styledImpl.nativeWidget.uiView.setFrame(CGRectMake(0.0, 0.0, 200.0, 44.0))
            forceRecursiveLayoutTree(styledImpl.nativeWidget.uiView)
            expect(styledImpl.glassBackdropEffectView).toBeNotNull()
            styledBox.setAttribute("data-style-engine", "custom")
            expect(styledImpl.glassBackdropEffectView).toBeNull()

            val btnImpl = glassBtn.nativeImpl as IosButtonImpl
            glassBtn.glassSurfaceStyle = GlassSurfaceStyle.REGULAR
            glassBtn.glassSurfaceCornerRadiusPx = 999f
            glassBtn.isFloatingGlassChrome = true
            if (UikitEnvironment.supportsLiquidGlassButtonConfiguration()) {
                expect(btnImpl.button.configuration?.cornerStyle).toEqual(UIButtonConfigurationCornerStyleCapsule)
            }

            val styledBtnImpl = styledGlassBtn.nativeImpl as IosStyledButtonImpl
            styledGlassBtn.glassSurfaceStyle = GlassSurfaceStyle.REGULAR
            styledGlassBtn.glassSurfaceCornerRadiusPx = 999f
            styledBtnImpl.button.setFrame(CGRectMake(0.0, 0.0, 44.0, 44.0))
            forceRecursiveLayoutTree(styledBtnImpl.button)
            expect(styledBtnImpl.glassBackdropEffectView).toBeNotNull()
            if (UikitEnvironment.supportsLiquidGlassEffect()) {
                expect(styledBtnImpl.glassBackdropEffectView?.effect is UIGlassEffect).toBe(true)
                expect(styledBtnImpl.glassBackdropEffectView?.cornerConfiguration).toBeNotNull()
            }

            // IosSelectImpl respects StyleEngineMode.CUSTOM
            val selectImpl = select.nativeImpl as IosSelectImpl
            select.setAttribute("data-style-engine", "custom")
            expect(selectImpl.button.configuration?.background?.strokeWidth).toEqual(1.0)
        } finally {
            hostWin.dispose()
            Application.current?.dispose()
            if (prevFactory != null) GenericUI.initialize(prevFactory) else GenericUI.activeFactory = null
        }
    }

    it("bottomFloatingGlassBarBleedsStageAndDeliversUnderscrollInsetsToScrollAndCustomViews") {
        if (!UikitEnvironment.supportsLiquidGlassEffect()) return@it

        Application.current?.dispose()
        val prevFactory = GenericUI.activeFactory
        val factory = IosNativeFactory()
        GenericUI.initialize(factory)

        val customUnderscroll = CustomUnderscrollViewImpl()
        UikitViewLayoutRegistry.update(customUnderscroll.nativeWidget.uiView) {
            it.copy(fillMaxWidth = true, fillMaxHeight = true, flexGrow = 1f)
        }
        val customTabPage = VStack().apply {
            bootstrap.width = BootstrapWidth.W_100
            bootstrap.height = BootstrapHeight.H_100
        }

        try {
            val win = Window("BottomGlassBarUnderscroll")
            try {
            val scrollView = ScrollView().apply {
                bootstrap.width = BootstrapWidth.W_100
                bootstrap.height = BootstrapHeight.H_100
                scrollContentInsets = EdgeInsets(top = 6, right = 0, bottom = 10, left = 0)
                addChild(VStack(SpacingScale.S2).apply {
                    bootstrap.width = BootstrapWidth.W_100
                    for (i in 1..12) {
                        addChild(Container().apply {
                            bootstrap.width = BootstrapWidth.W_100
                            style.height = CssLength.px(80)
                        })
                    }
                })
            }

            val scrollTabPage = Fragment().apply {
                bootstrap.width = BootstrapWidth.W_100
                bootstrap.height = BootstrapHeight.H_100
                addChild(scrollView)
            }

            val tabbed = TabbedFragment(
                config = TabbedFragmentConfig(
                    chromeMode = TabbedChromeMode.HYBRID,
                    mobileBreakpointWidthPx = 600,
                    glassChromeOnApple = true
                )
            )
            tabbed.openTab(
                TabItemSpec(
                    tabId = "t1",
                    title = "Home",
                    fragmentFactory = { scrollTabPage }
                ),
                selectImmediately = true
            )

            win.setContent(tabbed)
            win.show(factory)

            val winImpl = win.nativeImpl as IosWindowImpl
            val rootVc = winImpl.rootViewController
            rootVc.safeAreaTracker.updateSystemBarInsets(EdgeInsets(top = 59, right = 0, bottom = 34, left = 0))
            rootVc.hostView.setFrame(CGRectMake(0.0, 0.0, 402.0, 874.0))
            tabbed.onConfigurationChanged(
                WindowConfiguration(
                    widthPx = 402,
                    heightPx = 874,
                    smallestScreenWidthDp = 402,
                    densityScale = 3f,
                    widthDp = 402,
                    heightDp = 874
                )
            )
            rootVc.onLayoutSubviews?.invoke()
            forceRecursiveLayoutTree(rootVc.hostView)

            expect(tabbed.isCompactHybridChromeActive).toBe(true)

            val tabbedView = (tabbed.nativeImpl as IosBaseNativeImpl).nativeWidget.uiView as UikitFlexContainerView
            val stageView = (tabbed.stageContainer.nativeImpl as IosBaseNativeImpl).nativeWidget.uiView
            val barView = (tabbed.compactChromeBarContainer.nativeImpl as IosBaseNativeImpl).nativeWidget.uiView

            // Stage bleeds edge-to-edge 0..totalH underneath top safe area & bottom floating bar
            expect(abs(stageView.frame.useContents { origin.y })).toBeLessThanOrEqual(0.5)
            expect(abs(stageView.frame.useContents { size.height } - 874.0)).toBeLessThanOrEqual(0.5)

            // Floating bottom bar sits cleanly above safeAreaBottom and in front of stageContainer
            val barFrame = barView.frame
            val barBottom = barFrame.useContents { origin.y + size.height }
            val barHeight = barFrame.useContents { size.height }
            expect(barBottom).toBeLessThanOrEqual(874.0 - 34.0 + 0.5)
            val stageIdx = tabbedView.subviews.indexOf(stageView)
            val barIdx = tabbedView.subviews.indexOf(barView)
            expect(barIdx).toBeGreaterThan(stageIdx)

            // ScrollView receives composed auto + explicit insets
            val scrollImpl = scrollView.nativeImpl as IosScrollViewImpl
            expect(scrollImpl.participatesInGlassUnderscroll).toBe(true)
            val insetTop = scrollImpl.scrollView.contentInset.useContents { top }
            val insetBottom = scrollImpl.scrollView.contentInset.useContents { bottom }
            expect(insetTop).toBeGreaterThanOrEqual(59.0 + 6.0 - 0.5)
            expect(insetBottom).toBeGreaterThanOrEqual(34.0 + barHeight + 10.0 - 0.5)
            } finally {
                win.dispose()
                Application.current?.dispose()
            }

            // Custom IosBaseNativeImpl with participatesInGlassUnderscroll = true receives autoGlassContentInset*Pt
            // both inside IosTabContainerImpl and inside a VStack with a floating bottom glass bar
            val customDirectTabs = TabContainer(tabPosition = TabPosition.BOTTOM).apply {
                bootstrap.width = BootstrapWidth.W_100
                bootstrap.height = BootstrapHeight.H_100
            }
            val auxWin1 = Window("CustomDirectTabsTest")
            val auxHost1 = VStack().apply {
                bootstrap.width = BootstrapWidth.W_100
                bootstrap.height = BootstrapHeight.H_100
                addChild(customDirectTabs)
            }
            val tabsImpl: IosTabContainerImpl
            try {
                auxWin1.setContent(auxHost1)
                auxWin1.show(factory)
                tabsImpl = customDirectTabs.nativeImpl as IosTabContainerImpl
                tabsImpl.addTabNative(IosTabImpl(), customUnderscroll, -1)
                tabsImpl.nativeWidget.uiView.setFrame(CGRectMake(0.0, 0.0, 402.0, 874.0))
                forceRecursiveLayoutTree(tabsImpl.nativeWidget.uiView)
                expect(customUnderscroll.syncCalls).toBeGreaterThan(0)
                expect(customUnderscroll.lastAutoBottomPt).toBeGreaterThan(0.0)
            } finally {
                auxWin1.dispose()
            }

            val customInFlex = CustomUnderscrollViewImpl()
            UikitViewLayoutRegistry.update(customInFlex.nativeWidget.uiView) {
                it.copy(fillMaxWidth = true, flexGrow = 1f)
            }
            val floatingBottomBar = StyledContainer().apply {
                bootstrap.width = BootstrapWidth.W_100
                style.height = CssLength.px(58)
            }
            customTabPage.addChild(floatingBottomBar)
            val auxWin2 = Window("CustomFlexUnderscrollTest")
            try {
                auxWin2.setContent(customTabPage)
                auxWin2.show(factory)
                val flexParentImpl = customTabPage.nativeImpl as IosContainerImpl
                val floatingBarImpl = floatingBottomBar.nativeImpl as IosStyledContainerImpl
                floatingBottomBar.glassSurfaceStyle = GlassSurfaceStyle.REGULAR
                floatingBottomBar.glassSurfaceCornerRadiusPx = 999f
                floatingBottomBar.isFloatingGlassChrome = true
                flexParentImpl.addChildNative(customInFlex, 0)
                flexParentImpl.uiViewForTest().setFrame(CGRectMake(0.0, 0.0, 402.0, 874.0))
                forceRecursiveLayoutTree(flexParentImpl.uiViewForTest())
                expect(customInFlex.syncCalls).toBeGreaterThan(0)
                expect(customInFlex.lastAutoBottomPt).toBeGreaterThanOrEqual(58.0)
            } finally {
                auxWin2.dispose()
            }

            // IosLazyListImpl & IosLazyGridImpl participate in underscroll and compose explicit insets
            val lazyListImpl = IosLazyListImpl()
            expect(lazyListImpl.participatesInGlassUnderscroll).toBe(true)
            UikitViewLayoutRegistry.update(lazyListImpl.collectionView) {
                it.copy(autoGlassContentInsetTopPt = 20.0, autoGlassContentInsetBottomPt = 40.0)
            }
            lazyListImpl.setScrollContentInsets(EdgeInsets(top = 5, right = 4, bottom = 12, left = 4))
            expect(lazyListImpl.getScrollContentInsets()).toEqual(EdgeInsets(top = 5, right = 4, bottom = 12, left = 4))
            expect(lazyListImpl.collectionView.contentInset.useContents { top }).toEqual(25.0)
            expect(lazyListImpl.collectionView.contentInset.useContents { bottom }).toEqual(52.0)

            val lazyGridImpl = IosLazyGridImpl()
            expect(lazyGridImpl.participatesInGlassUnderscroll).toBe(true)
            UikitViewLayoutRegistry.update(lazyGridImpl.collectionView) {
                it.copy(autoGlassContentInsetTopPt = 16.0, autoGlassContentInsetBottomPt = 32.0)
            }
            lazyGridImpl.setScrollContentInsets(EdgeInsets(top = 4, right = 2, bottom = 8, left = 2))
            expect(lazyGridImpl.collectionView.contentInset.useContents { top }).toEqual(20.0)
            expect(lazyGridImpl.collectionView.contentInset.useContents { bottom }).toEqual(40.0)

            lazyListImpl.dispose()
            lazyGridImpl.dispose()
        } finally {
            Application.current?.dispose()
            if (prevFactory != null) GenericUI.initialize(prevFactory) else GenericUI.activeFactory = null
        }
    }

    it("fragmentApplicationHostsHybridChromiumTabbedFragmentInCompactBottomBarWithoutManualConfigChange") {
        Application.current?.dispose()
        val prevFactory = GenericUI.activeFactory
        val prevExternal = UikitEnvironment.isExternallyHostedRootViewController
        val prevKeyWin = UikitEnvironment.registeredKeyWindow
        val prevRootVc = UikitEnvironment.registeredRootViewController
        val factory = IosNativeFactory()
        GenericUI.initialize(factory)
        try {
            val tabbed = TabbedFragment(
                config = TabbedFragmentConfig(
                    chromeMode = TabbedChromeMode.HYBRID,
                    chromeStyle = TabbedChromeStyle.CHROMIUM,
                    glassChromeOnApple = true
                )
            )
            tabbed.openTab(
                TabItemSpec(
                    tabId = "t1",
                    title = "Home",
                    fragmentFactory = { Fragment() }
                ),
                selectImmediately = true
            )
            val app = FragmentApplication(initialFragment = tabbed, title = "HybridCompactTest")
            app.run(factory)

            val winImpl = app.mainWindow.nativeImpl as IosWindowImpl
            val cfg = winImpl.getCurrentWindowConfiguration()
            expect(cfg.widthDp).toEqual(winImpl.getWindowSize().width)
            expect(cfg.heightDp).toEqual(winImpl.getWindowSize().height)
            expect(tabbed.isCompactHybridChromeActive).toBe(true)
            expect(tabbed.resolvedCompactChromePlacement).toEqual(CompactChromePlacement.BOTTOM)
        } finally {
            Application.current?.dispose()
            UikitEnvironment.isExternallyHostedRootViewController = prevExternal
            UikitEnvironment.registeredKeyWindow = prevKeyWin
            UikitEnvironment.registeredRootViewController = prevRootVc
            if (prevFactory != null) GenericUI.initialize(prevFactory) else GenericUI.activeFactory = null
        }
    }

    it("iosWindowHandleViewportResizedDispatchesInitialConfigurationOnceAndGuardsExternalSetWindowSize") {
        val prevExternal = UikitEnvironment.isExternallyHostedRootViewController
        try {
            UikitEnvironment.isExternallyHostedRootViewController = false
            val winImpl = IosWindowImpl()
            val resizes = mutableListOf<WindowConfiguration>()
            winImpl.setOnWindowResize { resizes.add(it) }

            val initial = winImpl.getWindowSize()
            val currentCfg = winImpl.getCurrentWindowConfiguration()
            expect(currentCfg.widthDp).toEqual(initial.width)
            expect(currentCfg.heightDp).toEqual(initial.height)

            // First viewport callback matching readInitialScreenSize() dispatches once
            winImpl.rootViewController.onViewportResized?.invoke(initial.width, initial.height)
            expect(resizes.size).toEqual(1)
            expect(resizes[0].widthDp).toEqual(initial.width)
            expect(resizes[0].heightDp).toEqual(initial.height)

            // Repeated identical viewport callback does not re-dispatch
            winImpl.rootViewController.onViewportResized?.invoke(initial.width, initial.height)
            expect(resizes.size).toEqual(1)

            // Distinct viewport resize dispatches again
            winImpl.rootViewController.onViewportResized?.invoke(initial.width + 20, initial.height)
            expect(resizes.size).toEqual(2)
            expect(resizes[1].widthDp).toEqual(initial.width + 20)
            winImpl.dispose()

            // Externally hosted IosWindowImpl ignores setWindowSize, whereas IpadosWindowImpl still allows it
            UikitEnvironment.isExternallyHostedRootViewController = true
            val extIosWin = IosWindowImpl()
            extIosWin.rootViewController.hostView.setFrame(CGRectMake(0.0, 0.0, 393.0, 852.0))
            val extResizes = mutableListOf<WindowConfiguration>()
            extIosWin.setOnWindowResize { extResizes.add(it) }
            extIosWin.showWindow()
            expect(extIosWin.getWindowSize()).toEqual(Size(393, 852))
            expect(extResizes.size).toEqual(1)
            extIosWin.setWindowSize(Size(900, 900))
            expect(extIosWin.getWindowSize()).toEqual(Size(393, 852))
            extIosWin.dispose()

            val extIpadosWin = IpadosWindowImpl()
            extIpadosWin.showWindow()
            extIpadosWin.setWindowSize(Size(900, 700))
            expect(extIpadosWin.getWindowSize()).toEqual(Size(900, 700))
            extIpadosWin.dispose()
        } finally {
            UikitEnvironment.isExternallyHostedRootViewController = prevExternal
        }
    }

    it("iosStyledButtonAndIosButtonDecodeDataSvgUtf8IconsToNonNullUiImage") {
        val svgDataUriEncoded =
            "data:image/svg+xml;utf8,%3Csvg%20xmlns%3D%22http%3A%2F%2Fwww.w3.org%2F2000%2Fsvg%22%20viewBox%3D%220%200%2024%2024%22%3E%3Ccircle%20cx%3D%2212%22%20cy%3D%2212%22%20r%3D%228%22%20stroke%3D%22%23000%22%20fill%3D%22none%22%2F%3E%3C%2Fsvg%3E"
        val svgDataUriRaw =
            "data:image/svg+xml;utf8,<svg xmlns=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 24 24\"><rect x=\"4\" y=\"4\" width=\"16\" height=\"16\" fill=\"#000\"/></svg>"

        expect(UikitGeometryAndColorUtil.isIconSourceUri(svgDataUriEncoded)).toBe(true)
        expect(UikitGeometryAndColorUtil.resolveSymbolName(svgDataUriEncoded)).toBeNull()

        val styledBtnImpl = IosStyledButtonImpl()
        val nativeBtnImpl = IosButtonImpl()
        try {
            styledBtnImpl.setIcon(svgDataUriRaw)
            val styledImg = styledBtnImpl.button.imageForState(UIControlStateNormal)
            expect(styledImg).toBeNotNull()
            expect(styledImg?.renderingMode).toEqual(UIImageRenderingMode.UIImageRenderingModeAlwaysTemplate)

            styledBtnImpl.setTintImageToTheme(false)
            expect(styledBtnImpl.button.imageForState(UIControlStateNormal)?.renderingMode)
                .toEqual(UIImageRenderingMode.UIImageRenderingModeAlwaysOriginal)

            nativeBtnImpl.setIcon(svgDataUriEncoded)
            val nativeImg = nativeBtnImpl.button.configuration?.image
                ?: nativeBtnImpl.button.imageForState(UIControlStateNormal)
            expect(nativeImg).toBeNotNull()
            expect(nativeImg?.renderingMode).toEqual(UIImageRenderingMode.UIImageRenderingModeAlwaysTemplate)

            nativeBtnImpl.setTintImageToTheme(false)
            val originalNativeImg = nativeBtnImpl.button.configuration?.image
                ?: nativeBtnImpl.button.imageForState(UIControlStateNormal)
            expect(originalNativeImg?.renderingMode).toEqual(UIImageRenderingMode.UIImageRenderingModeAlwaysOriginal)
        } finally {
            styledBtnImpl.dispose()
            nativeBtnImpl.dispose()
        }
    }

    it("underscrollPropagatesThroughLayeredContainerFillScrollViewAndRowSplitPane") {
        if (!UikitEnvironment.supportsLiquidGlassEffect()) return@it

        Application.current?.dispose()
        val prevFactory = GenericUI.activeFactory
        val factory = IosNativeFactory()
        GenericUI.initialize(factory)

        try {
            // 1. LayeredContainer direct ScrollView fill layer
            val layeredScroll = ScrollView().apply {
                bootstrap.width = BootstrapWidth.W_100
                bootstrap.height = BootstrapHeight.H_100
                addChild(VStack(SpacingScale.S2).apply {
                    bootstrap.width = BootstrapWidth.W_100
                    for (i in 1..10) {
                        addChild(Container().apply {
                            bootstrap.width = BootstrapWidth.W_100
                            style.height = CssLength.px(80)
                        })
                    }
                })
            }
            val layered = LayeredContainer().apply {
                bootstrap.width = BootstrapWidth.W_100
                bootstrap.height = BootstrapHeight.H_100
                style.flexGrow = 1f
                addFillLayer(layeredScroll)
            }
            val bottomBar1 = StyledContainer().apply {
                bootstrap.width = BootstrapWidth.W_100
                style.height = CssLength.px(58)
            }
            val host1 = VStack().apply {
                bootstrap.width = BootstrapWidth.W_100
                bootstrap.height = BootstrapHeight.H_100
                addChild(layered)
                addChild(bottomBar1)
            }
            val win1 = Window("LayeredUnderscrollTest")
            try {
                win1.setContent(host1)
                win1.show(factory)
                bottomBar1.glassSurfaceStyle = GlassSurfaceStyle.REGULAR
                bottomBar1.glassSurfaceCornerRadiusPx = 999f
                bottomBar1.isFloatingGlassChrome = true

                val winImpl = win1.nativeImpl as IosWindowImpl
                winImpl.rootViewController.hostView.setFrame(CGRectMake(0.0, 0.0, 402.0, 874.0))
                winImpl.rootViewController.onLayoutSubviews?.invoke()
                forceRecursiveLayoutTree(winImpl.rootViewController.hostView)

                val scrollImpl = layeredScroll.nativeImpl as IosScrollViewImpl
                expect(scrollImpl.scrollView.contentInset.useContents { bottom }).toBeGreaterThanOrEqual(58.0)
            } finally {
                win1.dispose()
                Application.current?.dispose()
            }

            // 2. FlexDirection.ROW SplitPane wrapping ScrollView & CustomUnderscrollViewImpl
            val splitScroll = ScrollView().apply {
                bootstrap.width = BootstrapWidth.W_100
                bootstrap.height = BootstrapHeight.H_100
                addChild(VStack(SpacingScale.S2).apply {
                    bootstrap.width = BootstrapWidth.W_100
                    for (i in 1..10) {
                        addChild(Container().apply {
                            bootstrap.width = BootstrapWidth.W_100
                            style.height = CssLength.px(80)
                        })
                    }
                })
            }
            val customInSplit = CustomUnderscrollViewImpl()
            UikitViewLayoutRegistry.update(customInSplit.nativeWidget.uiView) {
                it.copy(fillMaxWidth = true, fillMaxHeight = true, flexGrow = 1f)
            }
            val customPaneHost = VStack().apply {
                bootstrap.width = BootstrapWidth.W_100
                bootstrap.height = BootstrapHeight.H_100
            }
            val splitPane = SplitPane(orientation = Orientation.HORIZONTAL, dividerPosition = 0.5f).apply {
                bootstrap.width = BootstrapWidth.W_100
                bootstrap.height = BootstrapHeight.H_100
                style.flexGrow = 1f
                setPanes(splitScroll, customPaneHost)
            }
            val bottomBar2 = StyledContainer().apply {
                bootstrap.width = BootstrapWidth.W_100
                style.height = CssLength.px(58)
            }
            val host2 = VStack().apply {
                bootstrap.width = BootstrapWidth.W_100
                bootstrap.height = BootstrapHeight.H_100
                addChild(splitPane)
                addChild(bottomBar2)
            }
            val win2 = Window("RowSplitPaneUnderscrollTest")
            try {
                win2.setContent(host2)
                win2.show(factory)
                (customPaneHost.nativeImpl as IosContainerImpl).addChildNative(customInSplit, 0)
                bottomBar2.glassSurfaceStyle = GlassSurfaceStyle.REGULAR
                bottomBar2.glassSurfaceCornerRadiusPx = 999f
                bottomBar2.isFloatingGlassChrome = true

                val winImpl = win2.nativeImpl as IosWindowImpl
                winImpl.rootViewController.hostView.setFrame(CGRectMake(0.0, 0.0, 402.0, 874.0))
                winImpl.rootViewController.onLayoutSubviews?.invoke()
                forceRecursiveLayoutTree(winImpl.rootViewController.hostView)

                val splitScrollImpl = splitScroll.nativeImpl as IosScrollViewImpl
                expect(splitScrollImpl.scrollView.contentInset.useContents { bottom }).toBeGreaterThanOrEqual(58.0)
                expect(customInSplit.syncCalls).toBeGreaterThan(0)
                expect(customInSplit.lastAutoBottomPt).toBeGreaterThanOrEqual(58.0)
            } finally {
                win2.dispose()
                Application.current?.dispose()
            }
        } finally {
            Application.current?.dispose()
            if (prevFactory != null) GenericUI.initialize(prevFactory) else GenericUI.activeFactory = null
        }
    }
}

private fun IosContainerImpl.uiViewForTest(): UIView = nativeWidget.uiView
