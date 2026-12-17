@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package com.nexustools.genericui.ios

import com.nexustools.genericui.apple.AppleUiThreadDispatcherNativeImpl
import com.nexustools.genericui.component.action.Button
import com.nexustools.genericui.component.form.Select
import com.nexustools.genericui.component.form.SelectOption
import com.nexustools.genericui.component.fragment.Fragment
import com.nexustools.genericui.component.fragment.helper.FragmentHostSystem
import com.nexustools.genericui.component.layout.Container
import com.nexustools.genericui.component.layout.LayeredContainer
import com.nexustools.genericui.component.layout.ScrollView
import com.nexustools.genericui.component.layout.VStack
import com.nexustools.genericui.component.shell.Application
import com.nexustools.genericui.component.shell.Window
import com.nexustools.genericui.component.surface.Card
import com.nexustools.genericui.component.tabs.Tab
import com.nexustools.genericui.component.tabs.TabContainer
import com.nexustools.genericui.component.tabs.TabPosition
import com.nexustools.genericui.core.GenericUI
import com.nexustools.genericui.enums.bootstrap.BorderRadiusStyle
import com.nexustools.genericui.enums.bootstrap.BootstrapHeight
import com.nexustools.genericui.enums.bootstrap.BootstrapType
import com.nexustools.genericui.enums.bootstrap.BootstrapWidth
import com.nexustools.genericui.enums.bootstrap.OverflowBehavior
import com.nexustools.genericui.enums.bootstrap.SpacingScale
import com.nexustools.genericui.enums.ui.ThemeMode
import com.nexustools.genericui.geometry.EdgeInsets
import com.nexustools.genericui.style.css.ComponentStyle
import com.nexustools.genericui.style.css.CssEdgeLengths
import com.nexustools.genericui.style.css.CssLength
import com.nexustools.genericui.style.theme.SystemThemeDetector
import com.nexustools.genericui.threading.GenericUiThreading
import com.nexustools.knode.jest.dsl.JestSuite
import com.nexustools.knode.jest.dsl.JestSuiteNode
import com.nexustools.knode.jest.dsl.expect
import com.nexustools.knode.jest.dsl.jestSuite
import kotlinx.cinterop.useContents
import platform.CoreFoundation.CFRunLoopRunInMode
import platform.CoreFoundation.kCFRunLoopDefaultMode
import platform.CoreGraphics.CGPointMake
import platform.CoreGraphics.CGRectMake
import platform.UIKit.UIButtonConfigurationCornerStyleCapsule
import platform.UIKit.UIButtonConfigurationCornerStyleDynamic
import platform.UIKit.UIView
import kotlin.math.abs

private fun forceRecursiveLayout(view: UIView) {
    view.setNeedsLayout()
    view.layoutIfNeeded()
    for (sub in view.subviews.filterIsInstance<UIView>()) {
        forceRecursiveLayout(sub)
    }
}

@JestSuite
val iosGlassLayoutThreadingAndClippingSuite: JestSuiteNode = jestSuite("IosGlassLayoutThreadingAndClippingTest") {

    it("appleUiQueueThrowingTaskDoesNotStrandUiDrainScheduled") {
        val dispatcher = AppleUiThreadDispatcherNativeImpl()
        var secondRan = false
        var thirdRan = false

        dispatcher.dispatchToUi {
            throw IllegalStateException("boom")
        }
        dispatcher.dispatchToUi {
            secondRan = true
        }

        var caughtMessage: String? = null
        try {
            dispatcher.drainUiQueue()
        } catch (e: IllegalStateException) {
            caughtMessage = e.message
        }
        expect(caughtMessage).toEqual("boom")

        // Pump main runloop so the re-scheduled dispatch_async drains task 2.
        CFRunLoopRunInMode(kCFRunLoopDefaultMode, 0.05, false)
        dispatcher.drainUiQueue()
        expect(secondRan).toBe(true)

        // Verify uiDrainScheduled was cleared and subsequent tasks schedule normally.
        dispatcher.dispatchToUi {
            thirdRan = true
        }
        CFRunLoopRunInMode(kCFRunLoopDefaultMode, 0.05, false)
        dispatcher.drainUiQueue()
        expect(thirdRan).toBe(true)
    }

    it("offMainThreadFragmentContainerAndTabContainerMarshalOntoUiThreadWithoutDeadlock") {
        Application.current?.dispose()
        val prevFactory = GenericUI.activeFactory
        val factory = IosNativeFactory()
        GenericUI.initialize(factory)

        val win = Window("OffMainMarshalingTest")
        try {
            val vStack = VStack(SpacingScale.S2).apply {
                bootstrap.width = BootstrapWidth.W_100
            }
            val tabContainer = TabContainer(tabPosition = TabPosition.BOTTOM).apply {
                bootstrap.width = BootstrapWidth.W_100
                style.height = CssLength.px(240)
            }
            val fragmentRoot = Container().apply {
                bootstrap.width = BootstrapWidth.W_100
                style.height = CssLength.px(240)
            }
            val hostSystem = FragmentHostSystem(fragmentRoot, appTitle = "MarshalHost")
            val frag1 = object : Fragment() {}
            val frag2 = object : Fragment() {}

            val root = VStack(SpacingScale.S2).apply {
                bootstrap.width = BootstrapWidth.W_100
                addChild(vStack)
                addChild(tabContainer)
                addChild(fragmentRoot)
            }
            win.setContent(root)
            win.show(factory)

            var ranOnLogic = false
            var sawNonUiOnLogic = false
            GenericUiThreading.runOnLogic {
                ranOnLogic = GenericUiThreading.isOnLogicThread()
                sawNonUiOnLogic = !GenericUiThreading.isOnUiThread()

                vStack.addChild(Button("One"))
                vStack.addChild(Button("Two"))
                vStack.clearChildren()
                vStack.addChild(Button("Three"))

                tabContainer.addTab(Tab(tabId = "t1", title = "Tab 1"), Container())
                tabContainer.addTab(Tab(tabId = "t2", title = "Tab 2"), Container())
                tabContainer.selectedIndex = 1

                hostSystem.setRootFragment(frag1)
                hostSystem.pushFragment(frag2)
                hostSystem.popBackStack()
            }
            GenericUiThreading.flushAllQueues()

            expect(ranOnLogic).toBe(true)
            expect(sawNonUiOnLogic).toBe(true)
            expect(vStack.children.size).toEqual(1)
            expect(vStack.children.first().nativeImpl).toBeNotNull()
            expect(tabContainer.entries.size).toEqual(2)
            expect(tabContainer.selectedIndex).toEqual(1)
            expect(hostSystem.currentFragment === frag1).toBe(true)
        } finally {
            win.dispose()
            Application.current?.dispose()
            if (prevFactory != null) GenericUI.initialize(prevFactory) else GenericUI.activeFactory = null
        }
    }

    it("implicitDefaultNativeContainersStayUnclippedWhileExplicitOverflowAndGlassButtonsBehaveCorrectly") {
        Application.current?.dispose()
        val prevFactory = GenericUI.activeFactory
        val factory = IosNativeFactory()
        GenericUI.initialize(factory)

        val win = Window("UnclippedGlassContainers")
        try {
            val implicitStack = VStack(SpacingScale.S2).apply {
                bootstrap.width = BootstrapWidth.W_100
            }
            val implicitCard = Card().apply {
                bootstrap.width = BootstrapWidth.W_100
                addChild(Button("Tap Me", type = BootstrapType.PRIMARY))
            }
            val explicitHidden = Container().apply {
                bootstrap.width = BootstrapWidth.W_100
                style.overflow = OverflowBehavior.HIDDEN
            }
            val roundedButton = Button("Qty", type = BootstrapType.SECONDARY).apply {
                bootstrap.borderRadius = BorderRadiusStyle.LARGE
            }
            val pillButton = Button("Pill", type = BootstrapType.PRIMARY).apply {
                bootstrap.borderRadius = BorderRadiusStyle.PILL
            }
            implicitStack.addChild(implicitCard)
            implicitStack.addChild(explicitHidden)
            implicitStack.addChild(roundedButton)
            implicitStack.addChild(pillButton)

            win.setContent(implicitStack)
            win.show(factory)

            val stackImpl = implicitStack.nativeImpl as IosContainerImpl
            val stackFlex = stackImpl.nativeWidget.uiView as UikitFlexContainerView
            expect(stackFlex.clipsToBounds).toBe(false)
            expect(stackFlex.scrollEnabled).toBe(false)

            val cardImpl = implicitCard.nativeImpl as IosCardImpl
            val cardFlex = cardImpl.nativeWidget.uiView as UikitFlexContainerView
            expect(cardFlex.clipsToBounds).toBe(false)
            if (UikitEnvironment.supportsLiquidGlassEffect()) {
                expect(cardImpl.effectView.cornerConfiguration).toBeNotNull()
                expect(cardImpl.effectView.clipsToBounds).toBe(false)
            }

            val explicitFlex = (explicitHidden.nativeImpl as IosContainerImpl).nativeWidget.uiView as UikitFlexContainerView
            expect(explicitFlex.clipsToBounds).toBe(true)

            // Direct syncOverflowPolicy(HIDDEN, HIDDEN) preserves strict clipping
            stackImpl.syncOverflowPolicy(OverflowBehavior.HIDDEN, OverflowBehavior.HIDDEN)
            expect(stackFlex.clipsToBounds).toBe(true)

            if (UikitEnvironment.supportsLiquidGlassButtonConfiguration()) {
                val roundedCfg = (roundedButton.nativeImpl as IosButtonImpl).button.configuration!!
                expect(roundedCfg.cornerStyle).toEqual(UIButtonConfigurationCornerStyleDynamic)
                expect(roundedCfg.background.cornerRadius != UikitGeometryAndColorUtil.resolveBorderRadiusPt(BorderRadiusStyle.LARGE)).toBe(true)

                val pillCfg = (pillButton.nativeImpl as IosButtonImpl).button.configuration!!
                expect(pillCfg.cornerStyle).toEqual(UIButtonConfigurationCornerStyleCapsule)
            }
        } finally {
            win.dispose()
            Application.current?.dispose()
            if (prevFactory != null) GenericUI.initialize(prevFactory) else GenericUI.activeFactory = null
        }
    }

    it("uikitFlexContainerPreservesLogicalChildrenOrderAcrossBringSubviewToFront") {
        val container = IosContainerImpl()
        val flex = container.nativeWidget.uiView as UikitFlexContainerView
        flex.setFrame(CGRectMake(0.0, 0.0, 320.0, 400.0))

        val c0 = IosStyledComponentImpl().apply {
            applyComponentStyle(ComponentStyle().apply { height = CssLength.px(40f) })
        }
        val c1 = IosStyledComponentImpl().apply {
            applyComponentStyle(ComponentStyle().apply { height = CssLength.px(60f) })
        }
        val c2 = IosStyledComponentImpl().apply {
            applyComponentStyle(ComponentStyle().apply { height = CssLength.px(50f) })
        }
        container.addChildNative(c0, -1)
        container.addChildNative(c1, -1)
        container.addChildNative(c2, -1)
        forceRecursiveLayout(flex)

        val v0 = c0.nativeWidget.uiView
        val v1 = c1.nativeWidget.uiView
        val v2 = c2.nativeWidget.uiView

        val y0Initial = v0.frame.useContents { origin.y }
        val y1Initial = v1.frame.useContents { origin.y }
        val y2Initial = v2.frame.useContents { origin.y }
        expect(y0Initial < y1Initial && y1Initial < y2Initial).toBe(true)

        // Mutate UIKit z-order via bringSubviewToFront and re-layout repeatedly.
        flex.bringSubviewToFront(v0)
        forceRecursiveLayout(flex)
        forceRecursiveLayout(flex)

        val y0After = v0.frame.useContents { origin.y }
        val y1After = v1.frame.useContents { origin.y }
        val y2After = v2.frame.useContents { origin.y }
        expect(abs(y0After - y0Initial)).toBeLessThanOrEqual(0.5)
        expect(abs(y1After - y1Initial)).toBeLessThanOrEqual(0.5)
        expect(abs(y2After - y2Initial)).toBeLessThanOrEqual(0.5)
        expect(sameObjCObject(flex.subviews.lastOrNull(), v0)).toBe(true)

        // hitTest still respects front-to-back z-order when views overlap.
        val hit = flex.hitTest(CGPointMake(10.0, y0After + 10.0), withEvent = null)
        expect(sameObjCObject(hit, v0)).toBe(true)

        container.dispose()
    }

    it("ios26SelectGlassHeaderUnderlapNestedTabOverlayAndScrollHorizontalBleed") {
        if (!UikitEnvironment.supportsLiquidGlassEffect()) return@it

        Application.current?.dispose()
        val prevFactory = GenericUI.activeFactory
        val factory = IosNativeFactory()
        GenericUI.initialize(factory)

        val win = Window("GlassHeaderAndNestedTabs")
        try {
            val select = Select(
                options = listOf(
                    SelectOption(value = "all", label = "All Items"),
                    SelectOption(value = "active", label = "Active")
                ),
                selectedValue = "all"
            ).apply {
                bootstrap.width = BootstrapWidth.W_100
            }

            val paddedScroll = ScrollView().apply {
                bootstrap.width = BootstrapWidth.W_100
            }
            val innerStack = VStack(SpacingScale.S2).apply {
                bootstrap.width = BootstrapWidth.W_100
                for (i in 1..10) {
                    addChild(Card().apply {
                        bootstrap.width = BootstrapWidth.W_100
                        style.height = CssLength.px(72)
                    })
                }
            }
            paddedScroll.addChild(innerStack)

            val innerTabPage = VStack(SpacingScale.S2).apply {
                bootstrap.width = BootstrapWidth.W_100
                bootstrap.height = BootstrapHeight.H_100
                style.padding = CssEdgeLengths.px(16)
                addChild(select)
                addChild(paddedScroll, 1f)
            }

            val innerTabs = TabContainer(tabPosition = TabPosition.TOP).apply {
                bootstrap.width = BootstrapWidth.W_100
                bootstrap.height = BootstrapHeight.H_100
                addTab(Tab(tabId = "list", title = "List"), innerTabPage)
                addTab(Tab(tabId = "grid", title = "Grid"), Container())
            }

            val outerTabs = TabContainer(tabPosition = TabPosition.BOTTOM).apply {
                bootstrap.width = BootstrapWidth.W_100
                bootstrap.height = BootstrapHeight.H_100
                addTab(Tab(tabId = "browse", title = "Browse"), innerTabs)
                addTab(Tab(tabId = "settings", title = "Settings"), Container())
            }

            val root = Container().apply {
                bootstrap.width = BootstrapWidth.W_100
                bootstrap.height = BootstrapHeight.H_100
                addChild(outerTabs)
            }
            win.setContent(root)
            win.show(factory)

            val selectImpl = select.nativeImpl as IosSelectImpl
            expect(selectImpl.button.configuration).toBeNotNull()
            SystemThemeDetector.overrideDetectedTheme = ThemeMode.DARK
            SystemThemeDetector.notifySystemThemeChanged(ThemeMode.DARK)
            expect(selectImpl.button.tintColor).toBeNotNull()
            SystemThemeDetector.overrideDetectedTheme = ThemeMode.LIGHT
            SystemThemeDetector.notifySystemThemeChanged(ThemeMode.LIGHT)
            expect(selectImpl.button.tintColor).toBeNotNull()
            SystemThemeDetector.overrideDetectedTheme = null

            val outerHost = (outerTabs.nativeImpl as IosTabContainerImpl).nativeWidget.uiView
            outerHost.setFrame(CGRectMake(0.0, 0.0, 402.0, 778.0))
            forceRecursiveLayout(outerHost)

            val innerPageView = (innerTabPage.nativeImpl as IosContainerImpl).nativeWidget.uiView as UikitFlexContainerView
            val pageW = innerPageView.bounds.useContents { size.width }
            val pageH = innerPageView.bounds.useContents { size.height }
            expect(pageW).toEqual(402.0)
            expect(pageH).toEqual(778.0)

            val scrollImpl = paddedScroll.nativeImpl as IosScrollViewImpl
            val scrollFrame = scrollImpl.scrollView.frame
            // ScrollView bleeds horizontally edge-to-edge despite innerTabPage 16pt padding
            expect(scrollFrame.useContents { origin.x }).toEqual(0.0)
            expect(scrollFrame.useContents { size.width }).toEqual(402.0)
            expect(scrollImpl.autoGlassContentInsetLeftPt).toEqual(16.0)
            expect(scrollImpl.autoGlassContentInsetRightPt).toEqual(16.0)

            // Leading-only Select header triggers underlap + composes outer bottom tab bar + inner top segmented bar
            expect(scrollFrame.useContents { origin.y }).toEqual(0.0)
            expect(scrollFrame.useContents { size.height }).toEqual(778.0)
            val selectFrame = selectImpl.button.frame
            val selectBottom = selectFrame.useContents { origin.y + size.height }
            val insetTop = scrollImpl.scrollView.contentInset.useContents { top }
            val insetBottom = scrollImpl.scrollView.contentInset.useContents { bottom }
            val outerBottomBarH = (outerTabs.nativeImpl as IosTabContainerImpl).bottomTabBar.frame.useContents { size.height }
            val selectYAtRest = selectFrame.useContents { origin.y }
            expect(selectYAtRest).toBeGreaterThanOrEqual(32.0 + 16.0 - 0.5)
            expect(insetTop).toBeGreaterThanOrEqual(selectBottom)
            expect(insetBottom).toBeGreaterThanOrEqual(outerBottomBarH)

            // Select stays above scrollView in z-order AND at its top flex position across re-layouts
            val selectIdxInSubs = innerPageView.subviews.indexOf(selectImpl.button)
            val scrollIdxInSubs = innerPageView.subviews.indexOf(scrollImpl.scrollView)
            expect(selectIdxInSubs).toBeGreaterThan(scrollIdxInSubs)

            val selectYBefore = selectFrame.useContents { origin.y }
            forceRecursiveLayout(outerHost)
            val selectYAfter = selectImpl.button.frame.useContents { origin.y }
            expect(abs(selectYAfter - selectYBefore)).toBeLessThanOrEqual(0.5)
        } finally {
            SystemThemeDetector.overrideDetectedTheme = null
            win.dispose()
            Application.current?.dispose()
            if (prevFactory != null) GenericUI.initialize(prevFactory) else GenericUI.activeFactory = null
        }
    }

    it("iosWindowPropagatesTopAndBottomSafeAreaUnderscrollAndRespectsImeInsets") {
        if (!UikitEnvironment.supportsLiquidGlassEffect()) return@it

        Application.current?.dispose()
        val prevFactory = GenericUI.activeFactory
        val factory = IosNativeFactory()
        GenericUI.initialize(factory)

        val win = Window("WindowSafeAreaUnderscroll")
        try {
            val select = Select(
                options = listOf(SelectOption(value = "all", label = "All Items")),
                selectedValue = "all"
            ).apply {
                bootstrap.width = BootstrapWidth.W_100
            }
            val scrollView = ScrollView().apply {
                bootstrap.width = BootstrapWidth.W_100
            }
            val cardStack = VStack(SpacingScale.S2).apply {
                bootstrap.width = BootstrapWidth.W_100
                for (i in 1..10) {
                    addChild(Card().apply {
                        bootstrap.width = BootstrapWidth.W_100
                        style.height = CssLength.px(72)
                    })
                }
            }
            scrollView.addChild(cardStack)

            val page = VStack(SpacingScale.S2).apply {
                bootstrap.width = BootstrapWidth.W_100
                bootstrap.height = BootstrapHeight.H_100
                style.padding = CssEdgeLengths.px(12)
                addChild(select)
                addChild(scrollView, 1f)
            }

            val tabs = TabContainer(tabPosition = TabPosition.BOTTOM).apply {
                bootstrap.width = BootstrapWidth.W_100
                bootstrap.height = BootstrapHeight.H_100
                addTab(Tab(tabId = "home", title = "Home"), page)
                addTab(Tab(tabId = "other", title = "Other"), Container())
            }
            val root = Container().apply {
                bootstrap.width = BootstrapWidth.W_100
                bootstrap.height = BootstrapHeight.H_100
                addChild(tabs)
            }
            win.setContent(root)
            win.show(factory)

            val winImpl = win.nativeImpl as IosWindowImpl
            val rootVc = winImpl.rootViewController
            rootVc.safeAreaTracker.updateSystemBarInsets(EdgeInsets(top = 62, right = 0, bottom = 34, left = 0))
            rootVc.hostView.setFrame(CGRectMake(0.0, 0.0, 402.0, 874.0))
            rootVc.onLayoutSubviews?.invoke()
            forceRecursiveLayout(rootVc.hostView)

            val contentHost = winImpl.resolveTargetFlexContainerView()!!
            val tabsImpl = tabs.nativeImpl as IosTabContainerImpl
            val tabsHost = tabsImpl.nativeWidget.uiView
            val scrollImpl = scrollView.nativeImpl as IosScrollViewImpl
            val scrollUi = scrollImpl.scrollView
            val selectUi = (select.nativeImpl as IosSelectImpl).button

            expect(abs(contentHost.frame.useContents { origin.y })).toBeLessThanOrEqual(0.5)
            expect(abs(contentHost.frame.useContents { size.height } - 874.0)).toBeLessThanOrEqual(0.5)
            expect(abs(tabsHost.frame.useContents { origin.y })).toBeLessThanOrEqual(0.5)
            expect(abs(tabsHost.frame.useContents { size.height } - 874.0)).toBeLessThanOrEqual(0.5)
            expect(abs(tabsImpl.tabContentHost.frame.useContents { size.height } - 874.0)).toBeLessThanOrEqual(0.5)
            expect(abs(scrollUi.frame.useContents { origin.y })).toBeLessThanOrEqual(0.5)
            expect(abs(scrollUi.frame.useContents { size.height } - 874.0)).toBeLessThanOrEqual(0.5)

            val selectInHost = selectUi.convertRect(selectUi.bounds, toView = rootVc.hostView)
            val selectY = selectInHost.useContents { origin.y }
            val selectBottom = selectInHost.useContents { origin.y + size.height }
            expect(selectY).toBeGreaterThanOrEqual(62.0)

            val bottomBarBottom = tabsImpl.bottomTabBar.convertRect(tabsImpl.bottomTabBar.bounds, toView = rootVc.hostView)
                .useContents { origin.y + size.height }
            val bottomBarH = tabsImpl.bottomTabBar.frame.useContents { size.height }
            expect(bottomBarBottom).toBeLessThanOrEqual(874.0 - 34.0 + 0.5)

            expect(scrollUi.contentInset.useContents { top }).toBeGreaterThanOrEqual(selectBottom)
            expect(scrollUi.contentInset.useContents { bottom }).toBeGreaterThanOrEqual(34.0 + bottomBarH)

            // IME visibility shrinks contentHostView above keyboard and clears safe-area bottom overlay inset
            rootVc.safeAreaTracker.updateImeKeyboardInsets(EdgeInsets(top = 0, right = 0, bottom = 266, left = 0))
            rootVc.onLayoutSubviews?.invoke()
            forceRecursiveLayout(rootVc.hostView)
            expect(abs(contentHost.frame.useContents { size.height } - (874.0 - 266.0))).toBeLessThanOrEqual(0.5)
            expect(abs(UikitViewLayoutRegistry.get(contentHost).inheritedGlassOverlayBottomPt)).toBeLessThanOrEqual(0.5)
        } finally {
            win.dispose()
            Application.current?.dispose()
            if (prevFactory != null) GenericUI.initialize(prevFactory) else GenericUI.activeFactory = null
        }
    }

    it("layeredFillFragmentLayerPropagatesGlassOverlayInsetsToDescendantScrollView") {
        if (!UikitEnvironment.supportsLiquidGlassEffect()) return@it
        Application.current?.dispose()
        val prevFactory = GenericUI.activeFactory
        val factory = IosNativeFactory()
        GenericUI.initialize(factory)

        val win = Window("LayeredFillGlass")
        try {
            val scrollView = ScrollView().apply {
                bootstrap.width = BootstrapWidth.W_100
                bootstrap.height = BootstrapHeight.H_100
                addChild(Container().apply {
                    bootstrap.width = BootstrapWidth.W_100
                    style.height = CssLength.px(1200)
                })
            }
            val fragLayer = VStack().apply {
                bootstrap.width = BootstrapWidth.W_100
                bootstrap.height = BootstrapHeight.H_100
                addChild(scrollView)
            }
            val stage = LayeredContainer().apply {
                bootstrap.width = BootstrapWidth.W_100
                bootstrap.height = BootstrapHeight.H_100
                style.position = com.nexustools.genericui.enums.css.CssPosition.RELATIVE
                addFillLayer(fragLayer)
            }
            val hostRoot = VStack().apply {
                bootstrap.width = BootstrapWidth.W_100
                bootstrap.height = BootstrapHeight.H_100
                addChild(stage, 1f)
            }
            win.setContent(hostRoot)
            win.show(factory)

            val winImpl = win.nativeImpl as IosWindowImpl
            val rootVc = winImpl.rootViewController
            rootVc.safeAreaTracker.updateSystemBarInsets(EdgeInsets(top = 62, right = 0, bottom = 34, left = 0))
            rootVc.hostView.setFrame(CGRectMake(0.0, 0.0, 402.0, 874.0))
            rootVc.onLayoutSubviews?.invoke()
            forceRecursiveLayout(rootVc.hostView)

            val fragUi = (fragLayer.nativeImpl as IosBaseNativeImpl).nativeWidget.uiView
            val scrollUi = (scrollView.nativeImpl as IosScrollViewImpl).scrollView
            fragUi.convertRect(fragUi.bounds, toView = rootVc.hostView).useContents {
                expect(abs(origin.y)).toBeLessThanOrEqual(0.5)
                expect(abs(size.height - 874.0)).toBeLessThanOrEqual(0.5)
            }
            scrollUi.convertRect(scrollUi.bounds, toView = rootVc.hostView).useContents {
                expect(abs(origin.y)).toBeLessThanOrEqual(0.5)
                expect(abs(size.height - 874.0)).toBeLessThanOrEqual(0.5)
            }
            expect(scrollUi.contentInset.useContents { top }).toBeGreaterThanOrEqual(62.0 - 0.5)
            expect(scrollUi.contentInset.useContents { bottom }).toBeGreaterThanOrEqual(34.0 - 0.5)
        } finally {
            win.dispose()
            Application.current?.dispose()
            if (prevFactory != null) GenericUI.initialize(prevFactory) else GenericUI.activeFactory = null
        }
    }

    it("ios26ScrollEdgeEffectsHideOnNonScrollingFlexContainersAndMatchScrollAxes") {
        if (!UikitEnvironment.supportsLiquidGlassEffect()) return@it

        val flexContainer = UikitFlexContainerView(CGRectMake(0.0, 0.0, 360.0, 640.0))
        expect(flexContainer.topEdgeEffect.hidden).toBe(true)
        expect(flexContainer.bottomEdgeEffect.hidden).toBe(true)
        expect(flexContainer.leftEdgeEffect.hidden).toBe(true)
        expect(flexContainer.rightEdgeEffect.hidden).toBe(true)

        flexContainer.setOverflowPolicy(OverflowBehavior.VISIBLE, OverflowBehavior.AUTO)
        expect(flexContainer.topEdgeEffect.hidden).toBe(false)
        expect(flexContainer.bottomEdgeEffect.hidden).toBe(false)
        expect(flexContainer.leftEdgeEffect.hidden).toBe(true)
        expect(flexContainer.rightEdgeEffect.hidden).toBe(true)

        val scrollImpl = IosScrollViewImpl()
        expect(scrollImpl.scrollView.topEdgeEffect.hidden).toBe(false)
        expect(scrollImpl.scrollView.bottomEdgeEffect.hidden).toBe(false)
        expect(scrollImpl.scrollView.leftEdgeEffect.hidden).toBe(true)
        expect(scrollImpl.scrollView.rightEdgeEffect.hidden).toBe(true)

        scrollImpl.syncOverflowPolicy(OverflowBehavior.AUTO, OverflowBehavior.CLIP)
        expect(scrollImpl.scrollView.topEdgeEffect.hidden).toBe(true)
        expect(scrollImpl.scrollView.bottomEdgeEffect.hidden).toBe(true)
        expect(scrollImpl.scrollView.leftEdgeEffect.hidden).toBe(false)
        expect(scrollImpl.scrollView.rightEdgeEffect.hidden).toBe(false)
        scrollImpl.dispose()
    }
}
