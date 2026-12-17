@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package com.nexustools.genericui.ios

import com.nexustools.genericui.component.action.Button
import com.nexustools.genericui.component.action.styled.StyledButton
import com.nexustools.genericui.component.dialog.DialogWindow
import com.nexustools.genericui.component.fragment.Fragment
import com.nexustools.genericui.component.fragment.helper.FragmentHostSystem
import com.nexustools.genericui.component.layout.Container
import com.nexustools.genericui.component.layout.FlexBox
import com.nexustools.genericui.component.layout.HStack
import com.nexustools.genericui.component.layout.ScrollView
import com.nexustools.genericui.component.layout.Spacer
import com.nexustools.genericui.component.layout.VStack
import com.nexustools.genericui.component.shell.Window
import com.nexustools.genericui.component.surface.Card
import com.nexustools.genericui.component.tabs.Tab
import com.nexustools.genericui.component.tabs.TabContainer
import com.nexustools.genericui.component.tabs.TabIconPlacement
import com.nexustools.genericui.component.tabs.TabPosition
import com.nexustools.genericui.component.typography.Text
import com.nexustools.genericui.core.GenericUI
import com.nexustools.genericui.enums.bootstrap.AlignItems
import com.nexustools.genericui.enums.bootstrap.BootstrapHeight
import com.nexustools.genericui.enums.bootstrap.BootstrapSize
import com.nexustools.genericui.enums.bootstrap.BootstrapType
import com.nexustools.genericui.enums.bootstrap.BootstrapWidth
import com.nexustools.genericui.enums.bootstrap.FlexWrap
import com.nexustools.genericui.enums.bootstrap.JustifyContent
import com.nexustools.genericui.enums.bootstrap.SpacingScale
import com.nexustools.genericui.enums.css.CssWhiteSpace
import com.nexustools.genericui.geometry.EdgeInsets
import com.nexustools.genericui.geometry.Size
import com.nexustools.genericui.style.bootstrap.ComponentBootstrap
import com.nexustools.genericui.style.css.ComponentStyle
import com.nexustools.genericui.style.css.CssEdgeLengths
import com.nexustools.genericui.style.css.CssLength
import com.nexustools.knode.jest.dsl.JestSuite
import com.nexustools.knode.jest.dsl.JestSuiteNode
import com.nexustools.knode.jest.dsl.expect
import com.nexustools.knode.jest.dsl.jestSuite
import kotlinx.cinterop.useContents
import platform.CoreGraphics.CGPointMake
import platform.CoreGraphics.CGRectMake
import platform.UIKit.UIScrollView
import platform.UIKit.UIView
import kotlin.math.abs

private fun forceTreeLayout(view: UIView) {
    view.setNeedsLayout()
    view.layoutIfNeeded()
    for (sub in view.subviews.filterIsInstance<UIView>()) {
        forceTreeLayout(sub)
    }
}

@JestSuite
val iosFlexLayoutAndScrollViewSuite: JestSuiteNode = jestSuite("IosFlexLayoutAndScrollViewTest") {

    it("fragmentHostSystemStageContainerFillsParentHeightInsteadOf44pt") {
        val prevFactory = GenericUI.activeFactory
        val factory = IosNativeFactory()
        GenericUI.initialize(factory)

        val win = Window("HostLayout")
        try {
            val hostRoot = Container()
            hostRoot.bootstrap.width = BootstrapWidth.W_100
            hostRoot.bootstrap.height = BootstrapHeight.H_100
            val hostSystem = FragmentHostSystem(hostRoot, appTitle = "Test")

            val childFrag = object : Fragment() {}
            childFrag.bootstrap.width = BootstrapWidth.W_100
            childFrag.bootstrap.height = BootstrapHeight.H_100
            val innerBox = VStack(SpacingScale.S2).apply {
                bootstrap.width = BootstrapWidth.W_100
                style.padding = CssEdgeLengths.px(16)
                style.minHeight = CssLength.px(200f)
            }
            childFrag.addChild(innerBox)

            win.setContent(hostRoot)
            win.show(factory)
            hostSystem.setRootFragment(childFrag, route = "home")

            val winImpl = win.nativeImpl as IosWindowImpl
            winImpl.setWindowSize(Size(402, 778))
            val contentHost = winImpl.resolveTargetFlexContainerView()!!
            contentHost.setFrame(CGRectMake(0.0, 0.0, 402.0, 778.0))
            forceTreeLayout(contentHost)

            val stageView = (hostSystem.stageContainer.nativeImpl as IosBaseNativeImpl).nativeWidget.uiView
            stageView.frame.useContents {
                expect(size.width >= 400.0).toBe(true)
                expect(size.height >= 700.0).toBe(true)
            }

            val fragView = (childFrag.nativeImpl as IosBaseNativeImpl).nativeWidget.uiView
            fragView.frame.useContents {
                expect(size.width >= 400.0).toBe(true)
                expect(size.height >= 700.0).toBe(true)
            }
        } finally {
            hostRootSafeCleanup(win)
            if (prevFactory != null) GenericUI.initialize(prevFactory)
        }
    }

    it("bootstrapNullPaddingDoesNotOverwriteStylePaddingAndAppliesWidthMaxWidthAndGap") {
        val parent = IosContainerImpl()
        val parentFlex = parent.nativeWidget.uiView as UikitFlexContainerView
        parentFlex.setFrame(CGRectMake(0.0, 0.0, 520.0, 600.0))

        val paddedCol = IosContainerImpl()
        paddedCol.applyComponentStyle(ComponentStyle().apply {
            padding = CssEdgeLengths.px(16f)
            gap = CssLength.px(12f)
        })
        // Re-applying ComponentBootstrap with null padding/gap must NOT wipe inline style padding or gap
        paddedCol.applyComponentBootstrap(ComponentBootstrap().apply {
            width = BootstrapWidth.W_100
            alignItems = AlignItems.CENTER
        })

        val card = IosStyledContainerImpl()
        card.applyComponentStyle(ComponentStyle().apply {
            width = CssLength.percent(100f)
            maxWidth = CssLength.px(440f)
            height = CssLength.px(180f)
            padding = CssEdgeLengths.px(20f)
        })
        card.applyComponentBootstrap(ComponentBootstrap().apply {
            width = BootstrapWidth.W_100
        })

        val secondRow = IosStyledComponentImpl()
        secondRow.applyComponentStyle(ComponentStyle().apply {
            height = CssLength.px(60f)
        })
        secondRow.applyComponentBootstrap(ComponentBootstrap().apply {
            width = BootstrapWidth.W_100
        })

        paddedCol.addChildNative(card, -1)
        paddedCol.addChildNative(secondRow, -1)
        parent.addChildNative(paddedCol, -1)

        forceTreeLayout(parentFlex)

        val paddedFlex = paddedCol.nativeWidget.uiView as UikitFlexContainerView
        expect(paddedFlex.paddingInsets).toEqual(EdgeInsets(16, 16, 16, 16))
        expect(paddedFlex.itemGapPt).toEqual(12.0)

        // Content width inside paddedCol is 520 - 32 = 488; card maxWidth is 440 -> width 440 centered at x = 16 + (488 - 440)/2 = 40
        card.nativeWidget.uiView.frame.useContents {
            expect(abs(size.width - 440.0) < 0.5).toBe(true)
            expect(abs(origin.x - 40.0) < 0.5).toBe(true)
            expect(abs(origin.y - 16.0) < 0.5).toBe(true)
            expect(abs(size.height - 180.0) < 0.5).toBe(true)
        }
        // secondRow uses full content width (488) and sits after card + gap (16 + 180 + 12 = 208)
        secondRow.nativeWidget.uiView.frame.useContents {
            expect(abs(size.width - 488.0) < 0.5).toBe(true)
            expect(abs(origin.x - 16.0) < 0.5).toBe(true)
            expect(abs(origin.y - 208.0) < 0.5).toBe(true)
        }

        parent.dispose()
    }

    it("iosScrollViewResizesContentHostAndTextInputStretchesToContainerWidth") {
        val scrollImpl = IosScrollViewImpl()
        scrollImpl.scrollView.setFrame(CGRectMake(0.0, 0.0, 402.0, 778.0))

        val col = IosContainerImpl()
        col.applyComponentBootstrap(ComponentBootstrap().apply {
            width = BootstrapWidth.W_100
            padding = SpacingScale.S3
            gap = SpacingScale.S2
        })

        val input = IosTextInputImpl()
        input.setLabel("Email Address")
        input.setPlaceholder("Email Address")
        input.applyComponentBootstrap(ComponentBootstrap().apply {
            width = BootstrapWidth.W_100
        })

        col.addChildNative(input, -1)
        scrollImpl.addChildNative(col, -1)

        forceTreeLayout(scrollImpl.scrollView)

        scrollImpl.resolveTargetFlexContainerView()!!.frame.useContents {
            expect(abs(size.width - 402.0) < 0.5).toBe(true)
            expect(size.height >= 778.0).toBe(true)
        }
        scrollImpl.scrollView.contentSize.useContents {
            expect(abs(width - 402.0) < 0.5).toBe(true)
            expect(height >= 778.0).toBe(true)
        }

        // Input container stretches to 402 - 32 = 370 (not stuck at 240pt!)
        input.nativeWidget.uiView.frame.useContents {
            expect(abs(size.width - 370.0) < 0.5).toBe(true)
            expect(size.height >= 60.0).toBe(true)
        }
        input.textField.frame.useContents {
            expect(abs(size.width - 370.0) < 0.5).toBe(true)
        }
        input.captionLabel!!.frame.useContents {
            expect(abs(size.width - 370.0) < 0.5).toBe(true)
        }

        scrollImpl.dispose()
    }

    it("iosTabContainerAndRootViewControllerRespectResizedBoundsAndSafeAreaInsets") {
        val rootVc = GenericUiRootViewController()
        // Root view must NOT be UikitFlexContainerView fighting IosWindowImpl.layoutWindowRegions()
        expect(rootVc.hostView is UIScrollView).toBe(false)

        val winImpl = IosWindowImpl(rootVc)
        val tabContainer = IosTabContainerImpl()
        val tabPage = IosStyledComponentImpl()
        tabContainer.addTabNative("Setup", tabPage, 0)

        winImpl.addChildNative(tabContainer, -1)
        rootVc.hostView.setFrame(CGRectMake(0.0, 0.0, 402.0, 874.0))
        rootVc.safeAreaTracker.updateSystemBarInsets(EdgeInsets(top = 62, right = 0, bottom = 34, left = 0))
        rootVc.onLayoutSubviews?.invoke()

        forceTreeLayout(rootVc.hostView)

        val contentHost = winImpl.resolveTargetFlexContainerView()!!
        val glassEnabled = UikitEnvironment.supportsLiquidGlassEffect()
        contentHost.frame.useContents {
            if (glassEnabled) {
                expect(abs(origin.y) < 0.5).toBe(true)
                expect(abs(size.width - 402.0) < 0.5).toBe(true)
                expect(abs(size.height - 874.0) < 0.5).toBe(true)
            } else {
                expect(abs(origin.y - 62.0) < 0.5).toBe(true)
                expect(abs(size.width - 402.0) < 0.5).toBe(true)
                expect(abs(size.height - 778.0) < 0.5).toBe(true)
            }
        }
        if (glassEnabled) {
            val hostMeta = UikitViewLayoutRegistry.get(contentHost)
            expect(abs(hostMeta.inheritedGlassOverlayTopPt - 62.0) < 0.5).toBe(true)
            expect(abs(hostMeta.inheritedGlassOverlayBottomPt - 34.0) < 0.5).toBe(true)
        }
        // Make tabContainer fill window height and verify non-scrollable tabContentHost stays cleanly inside safe area without double-counting
        tabContainer.applyComponentBootstrap(ComponentBootstrap().apply {
            width = BootstrapWidth.W_100
            height = BootstrapHeight.H_100
        })
        forceTreeLayout(rootVc.hostView)

        val expectedTabContainerH = if (glassEnabled) 874.0 else 778.0
        tabContainer.nativeWidget.uiView.frame.useContents {
            expect(abs(size.width - 402.0) < 0.5).toBe(true)
            expect(abs(size.height - expectedTabContainerH) < 0.5).toBe(true)
        }
        tabContainer.tabContentHost.frame.useContents {
            expect(abs(size.width - 402.0) < 0.5).toBe(true)
            expect(size.height >= 740.0).toBe(true)
        }
        tabPage.nativeWidget.uiView.frame.useContents {
            expect(abs(size.width - 402.0) < 0.5).toBe(true)
            expect(size.height >= 740.0).toBe(true)
        }

        winImpl.dispose()
    }

    it("hstackWeightedChildDoesNotInflateHeightToScreenOrCrushNowrapButtons") {
        val prevFactory = GenericUI.activeFactory
        val factory = IosNativeFactory()
        GenericUI.initialize(factory)
        val win = Window("HStackTest")
        try {
            val parentCol = VStack(SpacingScale.S2).apply {
                bootstrap.width = BootstrapWidth.W_100
                bootstrap.height = BootstrapHeight.H_100
            }
            val row = HStack(SpacingScale.S2).apply {
                bootstrap.width = BootstrapWidth.W_100
            }
            val titleCol = VStack(SpacingScale.S1).apply {
                addChild(Text("NexusTools Org").apply { style.fontSize = CssLength.px(16) })
                addChild(Text("NET-MAIN-01").apply { style.fontSize = CssLength.px(12) })
            }
            val selectBtn = StyledButton("SELECT ➔", BootstrapType.PRIMARY, BootstrapSize.SM).apply {
                style.whiteSpace = CssWhiteSpace.NOWRAP
                style.padding = CssEdgeLengths.px(8, 12)
            }
            val roleBtn = StyledButton("ROLE ▾", BootstrapType.SECONDARY, BootstrapSize.SM, outline = true).apply {
                style.whiteSpace = CssWhiteSpace.NOWRAP
                style.padding = CssEdgeLengths.px(8, 12)
            }
            row.addChild(titleCol, 1f)
            row.addChild(roleBtn)
            row.addChild(selectBtn)
            parentCol.addChild(row)

            win.setContent(parentCol)
            win.show(factory)
            val winImpl = win.nativeImpl as IosWindowImpl
            val contentHost = winImpl.resolveTargetFlexContainerView()!!
            contentHost.setFrame(CGRectMake(0.0, 0.0, 354.0, 600.0))
            forceTreeLayout(contentHost)

            val rowView = (row.nativeImpl as IosBaseNativeImpl).nativeWidget.uiView
            rowView.frame.useContents {
                expect(size.width > 340.0 && size.width <= 354.5).toBe(true)
                expect(size.height < 120.0).toBe(true)
            }
            val selectW = (selectBtn.nativeImpl as IosBaseNativeImpl).nativeWidget.uiView.frame.useContents { size.width }
            val roleW = (roleBtn.nativeImpl as IosBaseNativeImpl).nativeWidget.uiView.frame.useContents { size.width }
            val titleW = (titleCol.nativeImpl as IosBaseNativeImpl).nativeWidget.uiView.frame.useContents { size.width }
            expect(selectW >= 60.0).toBe(true)
            expect(roleW >= 50.0).toBe(true)
            expect(titleW >= 80.0).toBe(true)
        } finally {
            hostRootSafeCleanup(win)
            prevFactory?.let { GenericUI.initialize(it) }
        }
    }

    it("flexBoxWrapPacksMultipleLinesInSizeThatFitsAndLayoutSubviews") {
        val prevFactory = GenericUI.activeFactory
        val factory = IosNativeFactory()
        GenericUI.initialize(factory)
        val win = Window("FlexWrapTest")
        try {
            val hostCol = VStack(SpacingScale.S0).apply {
                bootstrap.width = BootstrapWidth.W_100
                bootstrap.height = BootstrapHeight.H_100
            }
            val box = FlexBox().apply {
                flexWrap = FlexWrap.WRAP
                bootstrap.width = BootstrapWidth.W_100
                style.rowGap = CssLength.px(8)
                style.columnGap = CssLength.px(8)
            }
            val buttons = (1..4).map { idx ->
                StyledButton("Chip Option $idx", BootstrapType.SECONDARY, BootstrapSize.SM, outline = true).apply {
                    style.width = CssLength.px(110)
                    style.height = CssLength.px(36)
                    box.addChild(this)
                }
            }
            hostCol.addChild(box)

            win.setContent(hostCol)
            win.show(factory)
            val winImpl = win.nativeImpl as IosWindowImpl
            val contentHost = winImpl.resolveTargetFlexContainerView()!!
            contentHost.setFrame(CGRectMake(0.0, 0.0, 260.0, 400.0))
            forceTreeLayout(contentHost)

            val boxView = (box.nativeImpl as IosBaseNativeImpl).nativeWidget.uiView
            val boxH = boxView.frame.useContents { size.height }
            expect(boxH >= 78.0 && boxH <= 90.0).toBe(true)

            val b0Y = (buttons[0].nativeImpl as IosBaseNativeImpl).nativeWidget.uiView.frame.useContents { origin.y }
            val b2Y = (buttons[2].nativeImpl as IosBaseNativeImpl).nativeWidget.uiView.frame.useContents { origin.y }
            expect(b2Y > b0Y + 35.0).toBe(true)
        } finally {
            hostRootSafeCleanup(win)
            prevFactory?.let { GenericUI.initialize(it) }
        }
    }

    it("spacerFillDoesNotClaimFullRowWidthAgainstSiblingButtons") {
        val prevFactory = GenericUI.activeFactory
        val factory = IosNativeFactory()
        GenericUI.initialize(factory)
        val win = Window("SpacerFillTest")
        try {
            val row = HStack(SpacingScale.S2).apply {
                bootstrap.width = BootstrapWidth.W_100
            }
            val leftLabel = Text("HEADER").apply { style.whiteSpace = CssWhiteSpace.NOWRAP }
            val spacer = Spacer.fill()
            val btn1 = StyledButton("CREATE ORG", BootstrapType.PRIMARY, BootstrapSize.SM).apply {
                style.whiteSpace = CssWhiteSpace.NOWRAP
                style.padding = CssEdgeLengths.px(6, 10)
            }
            val btn2 = StyledButton("JOIN CODE", BootstrapType.SECONDARY, BootstrapSize.SM, outline = true).apply {
                style.whiteSpace = CssWhiteSpace.NOWRAP
                style.padding = CssEdgeLengths.px(6, 10)
            }
            row.addChild(leftLabel)
            row.addChild(spacer, 1f)
            row.addChild(btn1)
            row.addChild(btn2)

            win.setContent(row)
            win.show(factory)
            val winImpl = win.nativeImpl as IosWindowImpl
            val contentHost = winImpl.resolveTargetFlexContainerView()!!
            contentHost.setFrame(CGRectMake(0.0, 0.0, 354.0, 60.0))
            forceTreeLayout(contentHost)

            val b1Rect = (btn1.nativeImpl as IosBaseNativeImpl).nativeWidget.uiView.frame.useContents { origin.x to size.width }
            val b2Rect = (btn2.nativeImpl as IosBaseNativeImpl).nativeWidget.uiView.frame.useContents { origin.x to size.width }
            expect(b1Rect.second >= 60.0).toBe(true)
            expect(b2Rect.second >= 60.0).toBe(true)
            expect(b2Rect.first + b2Rect.second <= 354.5).toBe(true)
            expect(b1Rect.first < b2Rect.first).toBe(true)
        } finally {
            hostRootSafeCleanup(win)
            prevFactory?.let { GenericUI.initialize(it) }
        }
    }

    it("scrollViewUpdatesContentSizeOnDynamicDescendantClearAndAdd") {
        val prevFactory = GenericUI.activeFactory
        val factory = IosNativeFactory()
        GenericUI.initialize(factory)
        val win = Window("ScrollDynamicTest")
        try {
            val scroll = ScrollView().apply {
                bootstrap.width = BootstrapWidth.W_100
                bootstrap.height = BootstrapHeight.H_100
            }
            val list = VStack(SpacingScale.S2).apply {
                bootstrap.width = BootstrapWidth.W_100
            }
            scroll.addChild(list)

            val root = Container().apply {
                bootstrap.width = BootstrapWidth.W_100
                bootstrap.height = BootstrapHeight.H_100
                addChild(scroll)
            }
            win.setContent(root)
            win.show(factory)
            val scrollImpl = scroll.nativeImpl as IosScrollViewImpl
            val nativeScroll = scrollImpl.scrollView
            nativeScroll.setFrame(CGRectMake(0.0, 0.0, 360.0, 220.0))
            forceTreeLayout(nativeScroll)

            for (i in 1..6) {
                list.addChild(
                    Container().apply {
                        style.width = CssLength.PERCENT_100
                        style.height = CssLength.px(80)
                    }
                )
            }
            forceTreeLayout(nativeScroll)
            val populatedContentH = nativeScroll.contentSize.useContents { height }
            expect(populatedContentH >= 500.0).toBe(true)

            list.clearChildren()
            forceTreeLayout(nativeScroll)
            val clearedContentH = nativeScroll.contentSize.useContents { height }
            val clearedListH = (list.nativeImpl as IosBaseNativeImpl).nativeWidget.uiView.frame.useContents { size.height }
            expect(clearedContentH <= 220.5).toBe(true)
            expect(clearedListH < 10.0).toBe(true)
        } finally {
            hostRootSafeCleanup(win)
            prevFactory?.let { GenericUI.initialize(it) }
        }
    }

    it("tabContainerWithTopIconsRendersRichTabBarAndSizesContent") {
        val prevFactory = GenericUI.activeFactory
        val factory = IosNativeFactory()
        GenericUI.initialize(factory)
        val win = Window("RichTabBarTest")
        try {
            val tabs = TabContainer(tabPosition = TabPosition.TOP).apply {
                fullWidthTabs = true
                bootstrap.width = BootstrapWidth.W_100
                bootstrap.height = BootstrapHeight.H_100
            }
            val setupPage = VStack(SpacingScale.S2).apply {
                addChild(Text("Setup Body"))
            }
            val handlerPage = VStack(SpacingScale.S2).apply {
                addChild(Text("Handler Body"))
            }
            tabs.addTab(
                Tab(
                    tabId = "setup",
                    title = "Setup",
                    icon = "plus.circle",
                    iconSizePx = 48,
                    iconPlacement = TabIconPlacement.TOP
                ),
                setupPage
            )
            tabs.addTab(
                Tab(
                    tabId = "handler",
                    title = "Handler",
                    icon = "shippingbox",
                    iconSizePx = 48,
                    iconPlacement = TabIconPlacement.TOP
                ),
                handlerPage
            )

            val root = Container().apply {
                bootstrap.width = BootstrapWidth.W_100
                bootstrap.height = BootstrapHeight.H_100
                addChild(tabs)
            }
            win.setContent(root)
            win.show(factory)
            val impl = tabs.nativeImpl as IosTabContainerImpl
            val host = impl.nativeWidget.uiView as UikitFlexContainerView
            host.setFrame(CGRectMake(0.0, 0.0, 402.0, 778.0))
            forceTreeLayout(host)

            val contentY = impl.tabContentHost.frame.useContents { origin.y }
            val contentH = impl.tabContentHost.frame.useContents { size.height }
            val richBarH = impl.richTabBarContainer.frame.useContents { size.height }
            expect(richBarH).toBeGreaterThanOrEqual(56.0)
            expect(richBarH).toBeLessThanOrEqual(64.0)
            if (UikitEnvironment.supportsLiquidGlassEffect()) {
                expect(contentY).toEqual(0.0)
                expect(contentH).toBeGreaterThanOrEqual(770.0)
                val setupView = (setupPage.nativeImpl as IosBaseNativeImpl).nativeWidget.uiView
                expect(UikitViewLayoutRegistry.get(setupView).inheritedGlassOverlayTopPt).toBeGreaterThanOrEqual(56.0)
            } else {
                expect(contentY).toBeGreaterThanOrEqual(56.0)
                expect(contentY).toBeLessThanOrEqual(64.0)
                expect(contentH).toBeGreaterThanOrEqual(700.0)
            }
        } finally {
            hostRootSafeCleanup(win)
            prevFactory?.let { GenericUI.initialize(it) }
        }
    }

    it("dialogWindowRendersHeaderCloseScrollBodyAndPinnedFooterWithinSafeBounds") {
        val prevFactory = GenericUI.activeFactory
        val factory = IosNativeFactory()
        GenericUI.initialize(factory)
        val win = Window("DialogHost")
        var dialog: DialogWindow? = null
        try {
            win.setContent(Container().apply {
                bootstrap.width = BootstrapWidth.W_100
                bootstrap.height = BootstrapHeight.H_100
            })
            win.show(factory)

            dialog = DialogWindow(title = "Edit Settings", modal = true)
            for (i in 1..12) {
                dialog.addChild(
                    Container().apply {
                        style.width = CssLength.PERCENT_100
                        style.height = CssLength.px(90)
                    }
                )
            }
            dialog.addRightButton("Save", BootstrapType.PRIMARY) {}
            dialog.open(win)

            val dlgImpl = dialog.nativeImpl as IosDialogWindowImpl
            val dlgVc = dlgImpl.viewController
            dlgVc.view.setFrame(CGRectMake(0.0, 0.0, 402.0, 874.0))
            forceTreeLayout(dlgVc.view)

            expect(dlgImpl.headerBarView.hidden).toBe(false)
            expect(dlgImpl.titleHeaderLabel.text).toEqual("Edit Settings")
            expect(dlgImpl.closeHeaderButton.hidden).toBe(false)

            val cardH = dlgImpl.cardContainerView.frame.useContents { size.height }
            val cardW = dlgImpl.cardContainerView.frame.useContents { size.width }
            val bodyH = dlgImpl.bodyScrollContainer.frame.useContents { size.height }
            val scrollContentH = dlgImpl.bodyScrollContainer.contentSize.useContents { height }
            val footerY = dlgImpl.footerBarHost.frame.useContents { origin.y }
            val footerH = dlgImpl.footerBarHost.frame.useContents { size.height }
            val footerSubviewsCount = dlgImpl.footerBarHost.subviews.size
            val ok = !dlgImpl.footerBarHost.hidden &&
                cardW in 320.0..390.0 &&
                cardH <= 860.0 &&
                scrollContentH > bodyH + 100.0 &&
                footerY + footerH <= cardH + 0.5 &&
                footerH >= 36.0
            val diag = "footerHidden=${dlgImpl.footerBarHost.hidden},fSubs=$footerSubviewsCount,cardW=$cardW,cardH=$cardH,bodyH=$bodyH,scrollH=$scrollContentH,footerY=$footerY,footerH=$footerH"
            expect(if (ok) "OK" else diag).toEqual("OK")
        } finally {
            try {
                dialog?.close()
            } catch (_: Throwable) {
            }
            hostRootSafeCleanup(win)
            prevFactory?.let { GenericUI.initialize(it) }
        }
    }

    it("cardLiquidGlassBackdropNeverParticipatesInFlexLayoutOrInflatesAcrossPasses") {
        val prevFactory = GenericUI.activeFactory
        val factory = IosNativeFactory()
        GenericUI.initialize(factory)
        val win = Window("CardBackdropStability")
        try {
            val b1 = Button("Switch Organization", BootstrapType.PRIMARY, BootstrapSize.SM, outline = true).apply {
                bootstrap.width = BootstrapWidth.W_100
            }
            val b2 = Button("Join With Invite Code", BootstrapType.SECONDARY, BootstrapSize.SM, outline = true).apply {
                bootstrap.width = BootstrapWidth.W_100
            }
            val b3 = Button("Delete Organization", BootstrapType.DANGER, BootstrapSize.SM, outline = true).apply {
                bootstrap.width = BootstrapWidth.W_100
            }
            val innerCol = VStack(SpacingScale.S2).apply {
                bootstrap.width = BootstrapWidth.W_100
                addChild(Text("CURRENT ORGANIZATION"))
                addChild(Text("NexusTools Facility"))
                addChild(b1)
                addChild(b2)
                addChild(b3)
            }
            val card = Card().apply {
                bootstrap.width = BootstrapWidth.W_100
                style.padding = CssEdgeLengths.px(14)
                addChild(innerCol)
            }
            val cardsStack = VStack(SpacingScale.S3).apply {
                bootstrap.width = BootstrapWidth.W_100
                addChild(card)
            }
            val scroll = ScrollView().apply {
                bootstrap.width = BootstrapWidth.W_100
                bootstrap.height = BootstrapHeight.H_100
                addChild(cardsStack)
            }
            val root = VStack(SpacingScale.S3).apply {
                bootstrap.width = BootstrapWidth.W_100
                bootstrap.height = BootstrapHeight.H_100
                style.padding = CssEdgeLengths.px(12)
                addChild(scroll, 1f)
            }
            win.setContent(root)
            win.show(factory)

            val winImpl = win.nativeImpl as IosWindowImpl
            winImpl.setWindowSize(Size(402, 778))
            val contentHost = winImpl.resolveTargetFlexContainerView()!!
            contentHost.setFrame(CGRectMake(0.0, 0.0, 402.0, 778.0))

            val cardImpl = card.nativeImpl as IosCardImpl
            val cardView = cardImpl.nativeWidget.uiView
            val innerColView = (innerCol.nativeImpl as IosBaseNativeImpl).nativeWidget.uiView

            forceTreeLayout(contentHost)
            val h1 = cardView.frame.useContents { size.height }
            forceTreeLayout(contentHost)
            val h2 = cardView.frame.useContents { size.height }
            forceTreeLayout(contentHost)
            val h3 = cardView.frame.useContents { size.height }

            expect(abs(h3 - h1)).toBeLessThanOrEqual(1.0)
            expect(abs(h3 - h2)).toBeLessThanOrEqual(1.0)
            expect(h3).toBeLessThan(260.0)

            val colH = innerColView.frame.useContents { size.height }
            expect(colH).toBeGreaterThanOrEqual(h3 - 30.0)

            for (btn in listOf(b1, b2, b3)) {
                val btnH = (btn.nativeImpl as IosBaseNativeImpl).nativeWidget.uiView.frame.useContents { size.height }
                expect(btnH).toBeGreaterThanOrEqual(32.0)
            }

            expect(sameObjCObject(cardView.subviews.firstOrNull(), cardImpl.effectView)).toBe(true)
            val (cw, ch) = cardView.bounds.useContents { size.width to size.height }
            cardImpl.effectView.frame.useContents {
                expect(abs(origin.x)).toBeLessThanOrEqual(0.25)
                expect(abs(origin.y)).toBeLessThanOrEqual(0.25)
                expect(abs(size.width - cw)).toBeLessThanOrEqual(0.25)
                expect(abs(size.height - ch)).toBeLessThanOrEqual(0.25)
            }
        } finally {
            hostRootSafeCleanup(win)
            prevFactory?.let { GenericUI.initialize(it) }
        }
    }

    it("unmanagedUikitChromeSubviewsDoNotPolluteFlexChildrenOrShiftContentOffScreen") {
        val prevFactory = GenericUI.activeFactory
        val factory = IosNativeFactory()
        GenericUI.initialize(factory)
        val win = Window("UnmanagedChromeIsolation")
        var dialog: DialogWindow? = null
        try {
            val contentView = VStack(SpacingScale.S2).apply {
                bootstrap.width = BootstrapWidth.W_100
                bootstrap.height = BootstrapHeight.H_100
                addChild(Text("Visible Top Content"))
            }
            win.setContent(contentView)
            win.show(factory)

            val winImpl = win.nativeImpl as IosWindowImpl
            val contentHost = winImpl.resolveTargetFlexContainerView()!!
            winImpl.rootViewController.safeAreaTracker.updateSystemBarInsets(EdgeInsets(top = 62, right = 0, bottom = 34, left = 0))
            winImpl.rootViewController.hostView.setFrame(CGRectMake(0.0, 0.0, 402.0, 874.0))
            winImpl.rootViewController.onLayoutSubviews?.invoke()

            // Simulate iOS 26+ UIScrollEdgeEffect injecting internal passthrough chrome views via raw addSubview/insertSubview.
            val topEdgeChrome = UIView(frame = CGRectMake(0.0, 0.0, 402.0, 874.0)).apply {
                userInteractionEnabled = true
            }
            val bottomEdgeChrome = UIView(frame = CGRectMake(0.0, 0.0, 402.0, 874.0)).apply {
                userInteractionEnabled = true
            }
            contentHost.insertSubview(topEdgeChrome, atIndex = 0L)
            contentHost.addSubview(bottomEdgeChrome)
            forceTreeLayout(winImpl.rootViewController.hostView)

            val managed = contentHost.managedChildren()
            val contentUiView = (contentView.nativeImpl as IosBaseNativeImpl).nativeWidget.uiView
            expect(managed.size).toEqual(1)
            expect(sameObjCObject(managed.firstOrNull(), contentUiView)).toBe(true)
            expect(contentHost.isManagedChild(topEdgeChrome)).toBe(false)
            expect(contentHost.isManagedChild(bottomEdgeChrome)).toBe(false)

            // Managed content stays within the safe viewport at y = 62.0 (never pushed off-screen to y = 936 by 874pt chrome views).
            contentUiView.frame.useContents {
                expect(origin.y).toBeLessThanOrEqual(62.5)
                expect(abs(size.width - 402.0)).toBeLessThanOrEqual(0.5)
                expect(size.height).toBeGreaterThanOrEqual(770.0)
            }

            // hitTest ignores unmanaged internal chrome views and hits the managed child.
            val hit = contentHost.hitTest(CGPointMake(20.0, 20.0), withEvent = null)
            expect(sameObjCObject(hit, contentUiView) || hit === contentUiView || !sameObjCObject(hit, topEdgeChrome)).toBe(true)
            expect(sameObjCObject(hit, bottomEdgeChrome)).toBe(false)
            val contentHit = contentHost.hitTest(CGPointMake(20.0, 80.0), withEvent = null)
            expect(contentHit != null && contentHit.isDescendantOfView(contentUiView)).toBe(true)
            expect(sameObjCObject(contentHit, topEdgeChrome)).toBe(false)
            expect(sameObjCObject(contentHit, bottomEdgeChrome)).toBe(false)

            // Raw subviews in dialog footerFlexHost also do not trigger a false visible footer.
            dialog = DialogWindow(title = "Chrome Footer Guard").apply {
                addChild(Text("Dialog body"))
            }
            dialog.open(win)
            val dlgImpl = dialog.nativeImpl as IosDialogWindowImpl
            val footerChrome = UIView(frame = CGRectMake(0.0, 0.0, 320.0, 48.0))
            dlgImpl.footerBarHost.insertSubview(footerChrome, atIndex = 0L)
            forceTreeLayout(dlgImpl.viewController.view)
            expect(dlgImpl.footerBarHost.isManagedChild(footerChrome)).toBe(false)
            expect(dlgImpl.footerBarHost.managedChildren().size).toEqual(0)
            expect(dlgImpl.footerBarHost.hidden).toBe(true)
        } finally {
            try {
                dialog?.close()
            } catch (_: Throwable) {
            }
            hostRootSafeCleanup(win)
            prevFactory?.let { GenericUI.initialize(it) }
        }
    }
}

private fun hostRootSafeCleanup(win: Window) {
    try {
        win.dispose()
    } catch (_: Throwable) {
    }
}
