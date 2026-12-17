@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package com.nexustools.genericui.ios

import com.nexustools.genericui.component.action.Button
import com.nexustools.genericui.component.action.FloatingActionButton
import com.nexustools.genericui.component.action.IconButton
import com.nexustools.genericui.component.action.ToggleButton
import com.nexustools.genericui.component.composite.Composite
import com.nexustools.genericui.component.dialog.DialogWindow
import com.nexustools.genericui.component.form.CheckBox
import com.nexustools.genericui.component.form.TextField
import com.nexustools.genericui.component.form.styled.StyledSlider
import com.nexustools.genericui.component.form.styled.StyledTextArea
import com.nexustools.genericui.component.form.styled.StyledTextField
import com.nexustools.genericui.component.layout.Column
import com.nexustools.genericui.component.layout.Container
import com.nexustools.genericui.component.layout.FlexBox
import com.nexustools.genericui.component.layout.ScrollView
import com.nexustools.genericui.component.layout.VStack
import com.nexustools.genericui.component.shell.Window
import com.nexustools.genericui.component.surface.Card
import com.nexustools.genericui.component.surface.styled.StyledComponent
import com.nexustools.genericui.component.tabs.Tab
import com.nexustools.genericui.component.tabs.TabContainer
import com.nexustools.genericui.component.tabs.TabIconPlacement
import com.nexustools.genericui.component.tabs.TabPosition
import com.nexustools.genericui.component.typography.Badge
import com.nexustools.genericui.component.typography.Label
import com.nexustools.genericui.core.GenericUI
import com.nexustools.genericui.core.GenericUiAppDescriptor
import com.nexustools.genericui.enums.bootstrap.BorderRadiusStyle
import com.nexustools.genericui.enums.bootstrap.BootstrapHeight
import com.nexustools.genericui.enums.bootstrap.BootstrapPointerEvents
import com.nexustools.genericui.enums.bootstrap.BootstrapSize
import com.nexustools.genericui.enums.bootstrap.BootstrapType
import com.nexustools.genericui.enums.bootstrap.BootstrapWidth
import com.nexustools.genericui.enums.bootstrap.FlexWrap
import com.nexustools.genericui.enums.bootstrap.FontWeight
import com.nexustools.genericui.enums.bootstrap.SpacingScale
import com.nexustools.genericui.enums.bootstrap.TextAlignment
import com.nexustools.genericui.enums.bootstrap.TextTransform
import com.nexustools.genericui.enums.css.CssBorderStyle
import com.nexustools.genericui.enums.css.CssFontStyle
import com.nexustools.genericui.enums.css.CssGenericFontFamily
import com.nexustools.genericui.enums.css.CssPosition
import com.nexustools.genericui.enums.css.CssTextDecoration
import com.nexustools.genericui.enums.ui.ThemeMode
import com.nexustools.genericui.geometry.EdgeInsets
import com.nexustools.genericui.geometry.Size
import com.nexustools.genericui.ipados.IpadosNativeFactory
import com.nexustools.genericui.style.bootstrap.ComponentBootstrap
import com.nexustools.genericui.style.color.BootstrapColorPalette
import com.nexustools.genericui.style.color.RgbaColor
import com.nexustools.genericui.style.css.ComponentStyle
import com.nexustools.genericui.style.css.ComputedStyle
import com.nexustools.genericui.style.css.CssBackgroundImage
import com.nexustools.genericui.style.css.CssCornerRadii
import com.nexustools.genericui.style.css.CssCustomPropertyValue
import com.nexustools.genericui.style.css.CssEdgeLengths
import com.nexustools.genericui.style.css.CssFontFamily
import com.nexustools.genericui.style.css.CssLength
import com.nexustools.genericui.style.css.StyledVisualSpec
import com.nexustools.genericui.style.gradient.Gradient.GradientStop
import com.nexustools.genericui.style.gradient.Gradient.LinearGradient
import com.nexustools.genericui.style.policy.StyleEngineMode
import com.nexustools.genericui.style.theme.ThemeColorSet
import com.nexustools.genericui.style.theme.ThemeConfig
import kotlinx.cinterop.DoubleVar
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.useContents
import kotlinx.cinterop.value
import platform.CoreGraphics.CGRectMake
import platform.CoreGraphics.CGSizeMake
import platform.Foundation.valueForKey
import platform.UIKit.NSTextAlignmentCenter
import platform.UIKit.UIBlurEffect
import platform.UIKit.UIButton
import platform.UIKit.UIButtonConfigurationCornerStyleCapsule
import platform.UIKit.UIButtonConfigurationSize
import platform.UIKit.UIControlStateNormal
import platform.UIKit.UIGlassEffect
import platform.UIKit.UILabel
import platform.UIKit.UISegmentedControl
import platform.UIKit.UITabBar
import platform.UIKit.UITapGestureRecognizer
import platform.UIKit.UITextBorderStyle
import platform.UIKit.UIUserInterfaceStyle
import platform.UIKit.UIView
import platform.UIKit.UIVisualEffectView
import com.nexustools.knode.jest.dsl.JestSuite
import com.nexustools.knode.jest.dsl.JestSuiteNode
import com.nexustools.knode.jest.dsl.jestSuite
import com.nexustools.knode.jest.dsl.expect

private fun assertRedGreenBlue(color: platform.UIKit.UIColor, er: Double, eg: Double, eb: Double) = memScoped {
    val r = alloc<DoubleVar>()
    val g = alloc<DoubleVar>()
    val b = alloc<DoubleVar>()
    val a = alloc<DoubleVar>()
    expect(color.getRed(r.ptr, green = g.ptr, blue = b.ptr, alpha = a.ptr)).toBe(true)
    expect(kotlin.math.abs(r.value - er) < 0.02).toBe(true)
    expect(kotlin.math.abs(g.value - eg) < 0.02).toBe(true)
    expect(kotlin.math.abs(b.value - eb) < 0.02).toBe(true)
}

@JestSuite
val iosSystemThemeAndControlTintSuite: JestSuiteNode = jestSuite("IosSystemThemeAndControlTintTest") {
    afterEach {

        com.nexustools.genericui.component.shell.Application.current?.setThemeConfig(ThemeConfig.DEFAULT)
        GenericUI.defaultThemeConfig = ThemeConfig.DEFAULT

    }


    it("buttonUsesSystemDefaultWhenNoneAndNativeUiButtonConfigurationWhenTyped") {

        com.nexustools.genericui.component.shell.Application.current?.dispose()
        val btn = IosButtonImpl()
        btn.setText("Done")
        val bs = ComponentBootstrap().apply { type = BootstrapType.NONE }
        btn.applyComponentBootstrap(bs)
        val uiButton = btn.nativeWidget.uiView as UIButton
        val useGlass = UikitEnvironment.supportsLiquidGlassButtonConfiguration()
        if (useGlass) {
            val noneConfig = uiButton.configuration
            expect(noneConfig).toBeNotNull()
            expect(noneConfig?.title).toEqual("Done")
        } else {
            expect(uiButton.titleForState(UIControlStateNormal)).toEqual("Done")
            expect(uiButton.configuration).toBeNull()
        }
        expect(uiButton.backgroundImageForState(UIControlStateNormal)).toBeNull()

        val customPrimary = RgbaColor(195, 38, 88, 255)
        val app = IosApplicationImpl()
        val customTheme = ThemeConfig(
            lightColors = ThemeColorSet(primary = customPrimary),
            darkColors = ThemeColorSet(primary = customPrimary)
        )
        app.setThemeConfig(customTheme)
        expect(app.getThemeConfig()).toEqual(customTheme)

        bs.type = BootstrapType.PRIMARY
        btn.applyComponentBootstrap(bs)
        val filledConfig = (uiButton.configuration).also { expect(it).toBeNotNull() }!!
        expect(filledConfig.title).toEqual("Done")
        expect(uiButton.backgroundImageForState(UIControlStateNormal)).toBeNull()
        val filledBg = filledConfig.baseBackgroundColor
        expect(filledBg).toBeNotNull()
        assertRedGreenBlue(
            filledBg!!,
            195.0 / 255.0,
            38.0 / 255.0,
            88.0 / 255.0
        )
        expect(filledConfig.baseForegroundColor).toBeNotNull()

        bs.outline = true
        bs.borderRadius = BorderRadiusStyle.PILL
        bs.size = BootstrapSize.LARGE
        btn.applyComponentBootstrap(bs)
        val outlineConfig = (uiButton.configuration).also { expect(it).toBeNotNull() }!!
        expect(outlineConfig.cornerStyle).toEqual(UIButtonConfigurationCornerStyleCapsule)
        expect(outlineConfig.buttonSize).toEqual(UIButtonConfigurationSize.UIButtonConfigurationSizeLarge)
        if (!useGlass) {
            expect(outlineConfig.background.strokeWidth).toEqual(1.5)
            val outlineStroke = outlineConfig.background.strokeColor
            expect(outlineStroke).toBeNotNull()
            assertRedGreenBlue(
                outlineStroke!!,
                195.0 / 255.0,
                38.0 / 255.0,
                88.0 / 255.0
            )
        } else {
            assertRedGreenBlue(
                uiButton.tintColor!!,
                195.0 / 255.0,
                38.0 / 255.0,
                88.0 / 255.0
            )
        }
        val outlineFg = outlineConfig.baseForegroundColor
        expect(outlineFg).toBeNotNull()
        assertRedGreenBlue(
            outlineFg!!,
            195.0 / 255.0,
            38.0 / 255.0,
            88.0 / 255.0
        )

        bs.type = BootstrapType.LINK
        bs.outline = false
        bs.borderRadius = null
        btn.applyComponentBootstrap(bs)
        val linkConfig = (uiButton.configuration).also { expect(it).toBeNotNull() }!!
        val linkFg = linkConfig.baseForegroundColor
        expect(linkFg).toBeNotNull()
        assertRedGreenBlue(
            linkFg!!,
            195.0 / 255.0,
            38.0 / 255.0,
            88.0 / 255.0
        )

        bs.type = BootstrapType.NONE
        btn.applyComponentBootstrap(bs)
        if (useGlass) {
            expect(uiButton.configuration).toBeNotNull()
            expect(uiButton.configuration?.title).toEqual("Done")
        } else {
            expect(uiButton.configuration).toBeNull()
            expect(uiButton.titleForState(UIControlStateNormal)).toEqual("Done")
        }
        expect(uiButton.backgroundImageForState(UIControlStateNormal)).toBeNull()
        btn.dispose()
        app.dispose()

    }


    it("standardControlsIgnoreAestheticAndTypographyComponentStyleOverridesWhileStyledHonorsThem") {

        val style = ComponentStyle().apply {
            backgroundColor = RgbaColor(255, 0, 0, 255)
            color = RgbaColor(0, 255, 0, 255)
            borderColor = RgbaColor(0, 0, 255, 255)
            borderWidth = CssEdgeLengths.all(CssLength.px(4f))
            borderRadius = CssCornerRadii.px(12f)
            fontFamily = CssFontFamily.named("Monospace")
            fontSize = CssLength.px(22f)
            fontWeight = FontWeight.BOLD
            fontStyle = CssFontStyle.ITALIC
        }

        val stdBtn = IosButtonImpl()
        stdBtn.applyComponentStyle(style)
        expect(stdBtn.nativeWidget.uiView.backgroundColor).toBeNull()
        expect(stdBtn.nativeWidget.caLayer.cornerRadius).toEqual(0.0)

        val stdContainer = IosContainerImpl()
        stdContainer.applyComponentStyle(style)
        expect(stdContainer.nativeWidget.uiView.backgroundColor).toBeNull()
        expect(stdContainer.nativeWidget.caLayer.cornerRadius).toEqual(0.0)

        val styledBtn = IosStyledButtonImpl()
        styledBtn.applyComponentStyle(style)
        expect(styledBtn.nativeWidget.uiView.backgroundColor).toBeNotNull()
        expect(styledBtn.nativeWidget.caLayer.cornerRadius).toEqual(12.0)
        assertRedGreenBlue(styledBtn.nativeWidget.uiView.backgroundColor!!, 1.0, 0.0, 0.0)

        val styledContainer = IosStyledContainerImpl()
        styledContainer.applyComponentStyle(style)
        expect(styledContainer.nativeWidget.uiView.backgroundColor).toBeNotNull()
        expect(styledContainer.nativeWidget.caLayer.cornerRadius).toEqual(12.0)
        assertRedGreenBlue(styledContainer.nativeWidget.uiView.backgroundColor!!, 1.0, 0.0, 0.0)

    }


    it("textAndMarkdownViewHonorTypographyAndBootstrapStyles") {

        val text = IosTextImpl()
        text.setText("hello ios")
        val typoStyle = ComponentStyle().apply {
            color = RgbaColor(35, 145, 235, 255)
            fontFamily = CssFontFamily.named("Serif")
            fontSize = CssLength.px(19f)
            fontWeight = FontWeight.BOLD
            fontStyle = CssFontStyle.ITALIC
            textAlign = TextAlignment.CENTER
            textDecoration = CssTextDecoration.UNDERLINE
            textTransform = TextTransform.UPPERCASE
        }
        text.applyComponentStyle(typoStyle)
        expect(text.label.attributedText?.string ?: text.label.text).toEqual("HELLO IOS")
        expect(text.label.textAlignment).toEqual(NSTextAlignmentCenter)
        expect(text.label.font.pointSize).toEqual(19.0)

        val md = IosMarkdownViewImpl()
        md.setMarkdown("ios markdown")
        md.applyComponentStyle(typoStyle)
        expect(md.textView.attributedText.string.trim()).toEqual("IOS MARKDOWN")
        expect(md.textView.textAlignment).toEqual(NSTextAlignmentCenter)
        expect(md.textView.editable).toBe(false)

    }


    it("tableColumnWeightsAndLazyGridMinColumnWidthAreHonored") {

        val table = IosTableImpl()
        table.setHeaders(listOf("A", "B", "C"))
        table.setColumnWeights(floatArrayOf(1f, 2f, 3f))
        expect(table.getColumnWeights()).toEqual(floatArrayOf(1f, 2f, 3f))

        val grid = IosLazyGridImpl()
        grid.setColumns(4)
        grid.setMinColumnWidthPx(150)
        expect(grid.getMinColumnWidthPx()).toEqual(150)
        expect(grid.resolveEffectiveColumns(availableWidthPx = 350)).toEqual(2)
        expect(grid.resolveEffectiveColumns(availableWidthPx = 700)).toEqual(4)

    }


    it("textInputSupportsLabelAndFactoryProvidesDensityScale") {

        val factory = IosNativeFactory()
        expect(factory.displayDensityScale > 0f).toBe(true)

        val input = IosTextInputImpl()
        expect(input.getLabel()).toBeNull()
        input.setLabel("Server Address")
        expect(input.getLabel()).toEqual("Server Address")
        val captionView = input.nativeWidget.uiView.subviews
            .filterIsInstance<UILabel>()
            .firstOrNull { (it.valueForKey("accessibilityIdentifier") as? String) == "textinput-caption-label" }
        expect(captionView).toBeNotNull(); if (captionView == null) throw AssertionError("Expected captionView to be non-null")
        expect(captionView.text).toEqual("Server Address")
        expect(captionView.hidden).toBe(false)

        input.setLabel(null)
        expect(input.getLabel()).toBeNull()
        expect(input.nativeWidget.uiView.subviews
                .filterIsInstance<UILabel>()
                .none { (it.valueForKey("accessibilityIdentifier") as? String) == "textinput-caption-label" }).toBe(true)

    }


    it("launcherCreateRootViewControllerReturnsGenericUiRootViewController") {

        val descriptor = GenericUiAppDescriptor(
            appId = "com.nexustools.genericui.iosdemo",
            appName = "IosDemo",
            windowTitle = "iOS Demo"
        )
        val vc = IosLauncher.createRootViewController(descriptor)
        expect(vc is GenericUiRootViewController).toBe(true)
        expect(vc.view).toBeNotNull()
        IosLauncher.activeApplication?.dispose()

    }


    it("strictBootstrapTypePolicyPermitsButtonsAndNonControlsOnlyWhileStyledControlsIgnoreBootstrapType") {

        com.nexustools.genericui.component.shell.Application.current?.dispose()
        val prevFactory = GenericUI.activeFactory
        val factory = IosNativeFactory()
        GenericUI.initialize(factory)

        val customPrimary = RgbaColor(195, 38, 88, 255)
        val app = IosApplicationImpl()
        try {
            app.setThemeConfig(
                ThemeConfig(
                    lightColors = ThemeColorSet(primary = customPrimary),
                    darkColors = ThemeColorSet(primary = customPrimary)
                )
            )

            // Button & StyledButton DO reflect BootstrapType
            val btn = IosButtonImpl()
            btn.applyComponentBootstrap(ComponentBootstrap().apply { type = BootstrapType.PRIMARY })
            expect(btn.button.configuration).toBeNotNull()
            val btnBg = btn.button.configuration?.baseBackgroundColor
            expect(btnBg).toBeNotNull()
            assertRedGreenBlue(
                btnBg!!,
                195.0 / 255.0,
                38.0 / 255.0,
                88.0 / 255.0
            )
            btn.dispose()

            // Non-control Bootstrap components (Badge, Card) DO reflect BootstrapType
            val badge = IosTextImpl(classPrefix = "badge")
            badge.applyComponentBootstrap(ComponentBootstrap().apply { type = BootstrapType.DANGER })
            expect(badge.nativeWidget.uiView.backgroundColor).toBeNotNull()

            val card = factory.createContainer("card", "genericui:card") as IosCardImpl
            card.applyComponentBootstrap(ComponentBootstrap().apply { type = BootstrapType.PRIMARY })
            if (UikitEnvironment.supportsLiquidGlassEffect()) {
                val glass = card.effectView.effect as? UIGlassEffect
                expect(glass).toBeNotNull()
                expect(glass?.tintColor).toBeNotNull()
            } else {
                expect(card.effectView.effect is UIBlurEffect).toBe(true)
            }
            card.dispose()

            // DropdownButton MUST ignore BootstrapType on iOS
            val dropdown = IosDropdownImpl()
            dropdown.setLabel("Actions")
            dropdown.applyComponentBootstrap(ComponentBootstrap().apply { type = BootstrapType.PRIMARY })
            expect(dropdown.button.backgroundImageForState(UIControlStateNormal)).toBeNull()
            expect(dropdown.button.configuration).toBeNull()

            val pb = IosProgressBarImpl()
            pb.setProgress(0.5f)
            pb.applyComponentBootstrap(ComponentBootstrap().apply { type = BootstrapType.DANGER })
            expect(pb.progressView.progressTintColor).toBeNull()
            expect(pb.nativeWidget.uiView.backgroundColor).toBeNull()

            val slider = IosRangeSliderImpl()
            slider.applyComponentBootstrap(ComponentBootstrap().apply { type = BootstrapType.DANGER })
            expect(slider.slider.minimumTrackTintColor).toBeNull()
            expect(slider.nativeWidget.uiView.backgroundColor).toBeNull()

            val tc = IosTabContainerImpl()
            tc.applyComponentBootstrap(
                ComponentBootstrap().apply {
                    type = BootstrapType.DANGER
                    backgroundType = BootstrapType.WARNING
                }
            )
            expect(tc.defaultTabPosition).toEqual(TabPosition.BOTTOM)
            expect(tc.bottomTabBar is UITabBar).toBe(true)
            expect(tc.bottomTabBar.hidden).toBe(false)
            expect(tc.segmentedControl.hidden).toBe(true)
            expect(tc.nativeWidget.uiView.backgroundColor).toBeNull()

            val t0 = IosTabImpl().apply {
                setTitleNative("Home")
                setIconNative("house")
            }
            val t1 = IosTabImpl().apply { setTitleNative("Profile") }
            tc.addTabNative(t0, IosContainerImpl(), -1)
            tc.addTabNative(t1, IosContainerImpl(), -1)
            expect(tc.bottomTabBar.items?.size ?: 0).toEqual(2)
            expect(tc.bottomTabBar.selectedItem?.tag?.toInt()).toEqual(0)
            val firstTabItem = tc.bottomTabBar.items?.firstOrNull() as? platform.UIKit.UITabBarItem
            expect(firstTabItem?.image).toBeNotNull()
            firstTabItem?.image?.size?.useContents {
                expect(width).toBeGreaterThanOrEqual(18.0)
                expect(width).toBeLessThanOrEqual(40.0)
                expect(height).toBeGreaterThanOrEqual(16.0)
                expect(height).toBeLessThanOrEqual(32.0)
            }

            tc.setSelectedTabIndex(1, fadeTransition = false)
            expect(tc.getSelectedTabIndex()).toEqual(1)
            expect(tc.bottomTabBar.selectedItem?.tag?.toInt()).toEqual(1)

            tc.setTabPositionNative(TabPosition.TOP)
            expect(tc.bottomTabBar.hidden).toBe(true)
            expect(tc.richTabBarContainer.hidden).toBe(false)
            expect(tc.segmentedControl.hidden).toBe(true)
            tc.richTabBarContainer.frame.useContents {
                expect(size.height).toBeGreaterThanOrEqual(44.0)
                expect(origin.y).toEqual(0.0)
            }

            tc.setTabPositionNative(TabPosition.BOTTOM)
            expect(tc.bottomTabBar.hidden).toBe(false)
            expect(tc.richTabBarContainer.hidden).toBe(true)
            expect(tc.segmentedControl.hidden).toBe(true)
            tc.bottomTabBar.frame.useContents {
                expect(size.height).toBeGreaterThanOrEqual(49.0)
                expect(origin.y).toBeGreaterThan(0.0)
            }
            tc.dispose()

            val ipadosTc = IpadosNativeFactory().createTabContainer() as IosTabContainerImpl
            expect(ipadosTc.defaultTabPosition).toEqual(TabPosition.TOP)
            expect(ipadosTc.bottomTabBar.hidden).toBe(true)
            expect(ipadosTc.segmentedControl.hidden).toBe(false)
            val s0 = IosTabImpl().apply { setTitleNative("Home") }
            val s1 = IosTabImpl().apply { setTitleNative("Profile") }
            ipadosTc.addTabNative(s0, IosContainerImpl(), -1)
            ipadosTc.addTabNative(s1, IosContainerImpl(), -1)
            ipadosTc.setSelectedTabIndex(1, fadeTransition = false)
            expect(ipadosTc.segmentedControl.numberOfSegments.toInt()).toEqual(2)
            expect(ipadosTc.segmentedControl.titleForSegmentAtIndex(0uL)).toEqual("Home")
            expect(ipadosTc.segmentedControl.titleForSegmentAtIndex(1uL)).toEqual("Profile")
            expect(ipadosTc.segmentedControl.selectedSegmentIndex.toInt()).toEqual(1)
            ipadosTc.segmentedControl.frame.useContents {
                expect(size.height).toEqual(32.0)
                expect(origin.y).toEqual(0.0)
            }
            ipadosTc.dispose()

            // StyledComponent / StyledContainer / Composite / StyledSlider / Text(non-badge) / Controls MUST ignore BootstrapType
            val composite = object : Composite() {}.apply { bootstrap.type = BootstrapType.DANGER }
            val styledSlider = StyledSlider().apply { bootstrap.type = BootstrapType.DANGER }
            val styledCompComp = StyledComponent().apply { bootstrap.type = BootstrapType.DANGER }
            val host = Column().apply {
                addChild(composite)
                addChild(styledSlider)
                addChild(styledCompComp)
            }
            val win = Window("iOSPolicy").apply { setContent(host) }
            win.show(factory)

            val compositeImpl = composite.ensureNativeImpl() as IosStyledContainerImpl
            expect(compositeImpl.nativeWidget.uiView.backgroundColor).toBeNull()

            val sliderImpl = styledSlider.ensureNativeImpl() as IosStyledContainerImpl
            expect(sliderImpl.nativeWidget.uiView.backgroundColor).toBeNull()

            val scImpl = styledCompComp.ensureNativeImpl() as IosStyledComponentImpl
            expect(scImpl.nativeWidget.uiView.backgroundColor).toBeNull()
            expect(scImpl.resolveCurrentVisuals().backgroundColor).toBeNull()
            win.dispose()

            val untinted = listOf<IosBaseNativeImpl>(
                IosDropdownImpl(),
                IosScrollViewImpl(),
                IosCheckboxImpl(),
                IosContainerImpl(),
                IosStyledContainerImpl(),
                IosStyledComponentImpl(),
                IosStyledTextInputImpl(),
                IosTextImpl()
            )
            val untintedBs = ComponentBootstrap().apply {
                type = BootstrapType.DANGER
                backgroundType = BootstrapType.SUCCESS
                borderType = BootstrapType.WARNING
            }
            for (ctrl in untinted) {
                ctrl.applyComponentBootstrap(untintedBs)
                val bg = ctrl.nativeWidget.uiView.backgroundColor
                expect(bg == null || bg == platform.UIKit.UIColor.clearColor).toBe(true)
                expect(ctrl.nativeWidget.caLayer.borderWidth).toEqual(0.0)
            }
        } finally {
            app.dispose()
            if (prevFactory != null) GenericUI.initialize(prevFactory)
        }

    }


    it("iosStyledComponentProximalRelativeWindowAbsoluteSignedTransformZPositionAndPointerEventsPassThrough") {

        val factory = IosNativeFactory()
        val sc = factory.createStyledComponent("styled-component", "genericui:styled-component") as IosStyledComponentImpl
        sc.setStyledVisuals(StyledVisualSpec(backgroundColor = RgbaColor(20, 40, 60, 255)))
        sc.setHoverVisuals(StyledVisualSpec(backgroundColor = RgbaColor(40, 80, 120, 255)))
        sc.setActiveVisuals(StyledVisualSpec(backgroundColor = RgbaColor(10, 15, 20, 255)))
        sc.setDisabledVisuals(StyledVisualSpec(backgroundColor = RgbaColor(128, 128, 128, 255)))
        expect(sc.resolveCurrentVisuals().backgroundColor).toEqual(RgbaColor(20, 40, 60, 255))
        sc.setHoveredState(true)
        expect(sc.resolveCurrentVisuals().backgroundColor).toEqual(RgbaColor(40, 80, 120, 255))
        sc.setActivePressedState(true)
        expect(sc.resolveCurrentVisuals().backgroundColor).toEqual(RgbaColor(10, 15, 20, 255))
        sc.setEnabled(false)
        expect(sc.resolveCurrentVisuals().backgroundColor).toEqual(RgbaColor(128, 128, 128, 255))
        sc.setEnabled(true)

        // pointer-events: none sets userInteractionEnabled = false and preserves it across setEnabled(true)
        sc.applyComponentBootstrap(ComponentBootstrap().apply { setPointerEvents(BootstrapPointerEvents.NONE) })
        expect(sc.nativeWidget.uiView.userInteractionEnabled).toBe(false)
        sc.setEnabled(true)
        expect(sc.nativeWidget.uiView.userInteractionEnabled).toBe(false)

        // Proximal position: relative ancestor + signed transform + zPosition + subview ordering
        val relAncestor = IosContainerImpl()
        relAncestor.applyComponentStyle(ComponentStyle().apply {
            position = CssPosition.RELATIVE
            width = CssLength.px(400f)
            height = CssLength.px(300f)
        })
        relAncestor.nativeWidget.uiView.setFrame(CGRectMake(0.0, 0.0, 400.0, 300.0))

        val staticMid = IosContainerImpl()
        staticMid.applyComponentStyle(ComponentStyle().apply {
            margin = CssEdgeLengths.px(50, 0, 0, 20)
            width = CssLength.px(300f)
            height = CssLength.px(200f)
        })

        val lowerZ = IosStyledComponentImpl()
        lowerZ.applyComponentStyle(ComponentStyle().apply {
            position = CssPosition.ABSOLUTE
            top = CssLength.px(20f)
            right = CssLength.px(10f)
            zIndex = 5
            width = CssLength.px(80f)
            height = CssLength.px(30f)
        })

        val upperZ = IosStyledComponentImpl()
        upperZ.applyComponentStyle(ComponentStyle().apply {
            position = CssPosition.ABSOLUTE
            top = CssLength.px(20f)
            right = CssLength.px(10f)
            zIndex = 25
            width = CssLength.px(80f)
            height = CssLength.px(30f)
            transform = com.nexustools.genericui.style.css.CssTransform(
                listOf(
                    com.nexustools.genericui.style.css.CssTransformOp.Translate(CssLength.px(-10f), CssLength.px(-5f)),
                    com.nexustools.genericui.style.css.CssTransformOp.Scale(1.25f, 1.25f)
                )
            )
        })

        staticMid.addChildNative(upperZ, -1)
        staticMid.addChildNative(lowerZ, -1)
        relAncestor.addChildNative(staticMid, -1)

        relAncestor.nativeWidget.uiView.layoutIfNeeded()
        staticMid.nativeWidget.uiView.layoutIfNeeded()

        expect(upperZ.nativeWidget.caLayer.zPosition).toEqual(25.0)
        expect(lowerZ.nativeWidget.caLayer.zPosition).toEqual(5.0)
        // Highest zIndex must be last subview on UIView for hitTest priority
        val managedSubs = staticMid.nativeWidget.uiView.subviews
        expect(managedSubs.last()).toEqual(upperZ.nativeWidget.uiView)

        // Signed transform applied cleanly as CGAffineTransform (tx = -10, ty = -5, a = 1.25)
        upperZ.nativeWidget.uiView.transform.useContents {
            expect(kotlin.math.abs((a) - (1.25)) <= (0.01)).toBe(true)
            expect(kotlin.math.abs((tx) - (-10.0)) <= (0.01)).toBe(true)
            expect(kotlin.math.abs((ty) - (-5.0)) <= (0.01)).toBe(true)
        }
        // Center frame matches proximal relative (right: 10, top: 20 inside 400x300 minus mid origin (20, 50)) -> local origin (290, -30), center (330, -15)
        upperZ.nativeWidget.uiView.center.useContents {
            expect(kotlin.math.abs((x) - (330.0)) <= (0.5)).toBe(true)
            expect(kotlin.math.abs((y) - (-15.0)) <= (0.5)).toBe(true)
        }

        // Window-level position: absolute anchored to IosWindowImpl contentHostView
        val win = IosWindowImpl()
        win.setWindowSize(Size(800, 600))
        val winAbs = IosStyledComponentImpl()
        winAbs.applyComponentStyle(ComponentStyle().apply {
            position = CssPosition.ABSOLUTE
            top = CssLength.px(20f)
            left = CssLength.percent(50f)
            width = CssLength.px(100f)
            height = CssLength.px(40f)
            transform = com.nexustools.genericui.style.css.CssTransform(
                listOf(
                    com.nexustools.genericui.style.css.CssTransformOp.Translate(CssLength.percent(-50f), CssLength.ZERO)
                )
            )
        })
        win.addChildNative(winAbs, -1)
        val contentHost = winAbs.nativeWidget.uiView.superview!!
        contentHost.layoutIfNeeded()
        winAbs.nativeWidget.uiView.transform.useContents {
            expect(kotlin.math.abs((tx) - (-50.0)) <= (0.01)).toBe(true)
        }
        win.dispose()

    }


    it("iosStyledTextFieldAndTextAreaSupportVisualSpecsPillGradientStatesAndIgnoreBootstrapType") {

        com.nexustools.genericui.component.shell.Application.current?.dispose()
        val prevFactory = GenericUI.activeFactory
        val factory = IosNativeFactory()
        GenericUI.initialize(factory)

        try {
            val gradient = LinearGradient(
                angleDegrees = 90f,
                stops = listOf(
                    GradientStop(RgbaColor(20, 32, 60, 235), 0f),
                    GradientStop(RgbaColor(55, 85, 145, 235), 1f)
                )
            )
            val styledField = StyledTextField(placeholder = "Search...").apply {
                bootstrap.type = BootstrapType.DANGER
                style.backgroundImage = CssBackgroundImage.fromGradient(gradient)
                style.setBorder(width = CssLength.px(2f), style = CssBorderStyle.SOLID, color = RgbaColor(90, 175, 255, 255))
                bootstrap.borderRadius = BorderRadiusStyle.PILL
                style.color = RgbaColor(245, 248, 255, 255)
                style.setCustomProperty("--placeholder-color", CssCustomPropertyValue.Color(RgbaColor(155, 180, 215, 255)))
                style.fontFamily = CssFontFamily.generic(CssGenericFontFamily.MONOSPACE)
                style.fontSize = CssLength.px(16f)
                style.fontWeight = FontWeight.BOLD
                style.padding = CssEdgeLengths.fromEdgeInsets(EdgeInsets(top = 6, right = 14, bottom = 6, left = 14))
            }
            val styledArea = StyledTextArea(placeholder = "Bio...").apply {
                style.backgroundColor = RgbaColor(24, 28, 36, 255)
                style.setCustomProperty("--placeholder-color", CssCustomPropertyValue.Color(RgbaColor(140, 150, 170, 255)))
            }

            val host = Column().apply {
                addChild(styledField)
                addChild(styledArea)
            }
            val win = Window("iOS StyledTextField").apply { setContent(host) }
            win.show(factory)

            val fieldImpl = styledField.nativeImpl as? IosStyledTextInputImpl
            val areaImpl = styledArea.nativeImpl as? IosStyledTextInputImpl
            expect(fieldImpl).toBeNotNull(); if (fieldImpl == null) throw AssertionError("Expected fieldImpl to be non-null")
            expect(areaImpl).toBeNotNull(); if (areaImpl == null) throw AssertionError("Expected areaImpl to be non-null")
            styledField.applyComputedStyle(
                (styledField.computedStyle ?: ComputedStyle.EMPTY).copy(
                    hoverStyle = ComputedStyle(backgroundColor = RgbaColor(35, 55, 95, 255)),
                    focusStyle = ComputedStyle(
                        borderColor = RgbaColor(255, 200, 90, 255),
                        focusRingWidth = CssLength.px(2f),
                        focusRingColor = RgbaColor(255, 200, 90, 255)
                    ),
                    disabledStyle = ComputedStyle(backgroundColor = RgbaColor(64, 68, 78, 255))
                )
            )
            expect(fieldImpl.textField.borderStyle).toEqual(UITextBorderStyle.UITextBorderStyleNone)
            expect(fieldImpl.textField.attributedPlaceholder).toBeNotNull()
            expect(fieldImpl.nativeWidget.uiView.layer.cornerRadius > 0.0).toBe(true)
            expect(fieldImpl.resolveCurrentVisuals().backgroundColor).toBeNull() // base uses gradient, BootstrapType.DANGER ignored
            expect(fieldImpl.resolveCurrentVisuals().backgroundGradient).toBeNotNull()

            fieldImpl.setHoveredState(true)
            expect(fieldImpl.resolveCurrentVisuals().backgroundColor).toEqual(RgbaColor(35, 55, 95, 255))
            fieldImpl.setHoveredState(false)

            fieldImpl.setFocusedState(true)
            expect(fieldImpl.resolveCurrentVisuals().borderColor).toEqual(RgbaColor(255, 200, 90, 255))
            expect(fieldImpl.resolveCurrentVisuals().focusRingColor).toEqual(RgbaColor(255, 200, 90, 255))

            styledField.isEnabled = false
            expect(fieldImpl.resolveCurrentVisuals().backgroundColor).toEqual(RgbaColor(64, 68, 78, 255))

            expect(areaImpl.nativeWidget.uiView.backgroundColor).toBeNotNull()
            win.dispose()
        } finally {
            com.nexustools.genericui.component.shell.Application.current?.dispose()
            if (prevFactory != null) GenericUI.initialize(prevFactory) else GenericUI.activeFactory = null
        }

    }


    it("iosLabelTargetWiresTapGestureRecognizerAndDelegatesFocus") {

        com.nexustools.genericui.component.shell.Application.current?.dispose()
        val prevFactory = GenericUI.activeFactory
        val factory = IosNativeFactory()
        GenericUI.initialize(factory)

        try {
            val styledField = StyledTextField(placeholder = "Email")
            val plainField = TextField(placeholder = "Notes")
            val checkBox = CheckBox("Subscribe")

            val styledLabel = Label("Email", target = styledField)
            val plainLabel = Label("Notes", target = plainField)
            val cbLabel = Label("Subscribe", target = checkBox)

            val host = Column().apply {
                addChild(styledLabel)
                addChild(styledField)
                addChild(plainLabel)
                addChild(plainField)
                addChild(cbLabel)
                addChild(checkBox)
            }
            val win = Window("iOS Label Target").apply { setContent(host) }
            win.show(factory)

            val styledLabelImpl = styledLabel.nativeImpl as IosTextImpl
            val cbLabelImpl = cbLabel.nativeImpl as IosTextImpl

            expect(styledLabelImpl.label.userInteractionEnabled).toBe(true)
            expect(cbLabelImpl.label.userInteractionEnabled).toBe(true)
            expect(styledLabelImpl.label.gestureRecognizers.orEmpty().any { it is UITapGestureRecognizer }).toBe(true)
            expect(cbLabelImpl.label.gestureRecognizers.orEmpty().any { it is UITapGestureRecognizer }).toBe(true)
            expect(styledLabel.getAttribute("for")).toBeNull()

            styledLabel.triggerClick()
            expect(styledField.isFocused).toBe(true)
            expect((styledField.nativeImpl as IosStyledTextInputImpl).isFocusedState()).toBe(true)

            plainLabel.triggerClick()
            expect(plainField.isFocused).toBe(true)
            expect((plainField.nativeImpl as IosTextInputImpl).isFocusedState()).toBe(true)

            cbLabel.triggerClick()
            expect(checkBox.isFocused).toBe(true)
            expect((checkBox.nativeImpl as IosCheckboxImpl).isFocusedState()).toBe(true)

            styledField.isFocused = false
            styledLabel.target = null
            expect(styledLabelImpl.label.gestureRecognizers.orEmpty().none { it is UITapGestureRecognizer }).toBe(true)
            styledLabel.triggerClick()
            expect(styledField.isFocused).toBe(false)

            win.dispose()
        } finally {
            com.nexustools.genericui.component.shell.Application.current?.dispose()
            if (prevFactory != null) GenericUI.initialize(prevFactory) else GenericUI.activeFactory = null
        }

    }

    it("iosStyleEngineModeNativeStopsInheritanceAndResetsCustomStyling", timeoutMs = 10_000L) {
        val customRoot = IosContainerImpl().apply {
            setAttribute("data-style-engine", "custom")
        }
        val inheritedChild = IosContainerImpl()
        val nativeBoundary = IosContainerImpl().apply {
            setAttribute("data-style-engine", "native")
        }
        val childUnderNative = IosContainerImpl()
        customRoot.addChildNative(inheritedChild)
        customRoot.addChildNative(nativeBoundary)
        nativeBoundary.addChildNative(childUnderNative)

        inheritedChild.applyComponentStyle(ComponentStyle().apply {
            backgroundColor = RgbaColor(30, 140, 220, 255)
            borderRadius = CssCornerRadii.px(10f)
        })
        childUnderNative.applyComponentStyle(ComponentStyle().apply {
            backgroundColor = RgbaColor(210, 30, 30, 255)
            borderRadius = CssCornerRadii.px(10f)
        })

        expect(inheritedChild.isInCustomStyleEngineSubtree()).toBe(true)
        expect(inheritedChild.nativeWidget.uiView.backgroundColor).toBeNotNull()
        expect(inheritedChild.nativeWidget.uiView.layer.cornerRadius).toEqual(10.0)
        expect(nativeBoundary.isInCustomStyleEngineSubtree()).toBe(false)
        expect(childUnderNative.isInCustomStyleEngineSubtree()).toBe(false)
        expect(childUnderNative.nativeWidget.uiView.backgroundColor).toBeNull()

        // Dynamically switching inheritedChild to native stops inheritance and resets custom UIKit styling
        inheritedChild.setAttribute("data-style-engine", StyleEngineMode.NATIVE.name.lowercase())
        expect(inheritedChild.isInCustomStyleEngineSubtree()).toBe(false)
        expect(inheritedChild.nativeWidget.uiView.backgroundColor).toBeNull()
        expect(inheritedChild.nativeWidget.uiView.layer.cornerRadius).toEqual(0.0)
    }

    it("shortLabelButtonSizingEnforcesSizeFloorsAndNonStyledButtonSubclassesIgnoreAestheticCss") {
        com.nexustools.genericui.component.shell.Application.current?.dispose()
        val prevFactory = GenericUI.activeFactory
        val factory = IosNativeFactory()
        GenericUI.initialize(factory)

        try {
            val labels = listOf("1", "2", "3", "4", "10", "Custom...")
            val box = FlexBox().apply {
                flexWrap = FlexWrap.WRAP
                bootstrap.width = BootstrapWidth.W_100
                style.gap = CssLength.px(8)
            }
            val sizeChecks = listOf(
                BootstrapSize.EXTRA_SMALL to (32.0 to 28.0),
                BootstrapSize.SMALL to (36.0 to 32.0),
                BootstrapSize.MEDIUM to (44.0 to 40.0),
                BootstrapSize.LARGE to (52.0 to 46.0)
            )
            val createdButtons = mutableListOf<Pair<Button, Pair<Double, Double>>>()
            for ((bsSize, floors) in sizeChecks) {
                for (text in labels) {
                    val b = Button(text = text, size = bsSize, type = BootstrapType.SECONDARY)
                    box.addChild(b)
                    createdButtons += b to floors
                }
            }

            val iconBtn = IconButton(icon = "plus").apply {
                style.backgroundColor = RgbaColor(255, 0, 0, 255)
                style.borderColor = RgbaColor(0, 0, 255, 255)
                style.borderWidth = CssEdgeLengths.all(CssLength.px(4f))
                style.borderRadius = CssCornerRadii.px(20f)
            }
            val toggleBtn = ToggleButton(text = "Auto", selected = false).apply {
                style.backgroundColor = RgbaColor(255, 0, 0, 255)
                style.borderColor = RgbaColor(0, 0, 255, 255)
                style.borderWidth = CssEdgeLengths.all(CssLength.px(4f))
                style.borderRadius = CssCornerRadii.px(20f)
            }
            val fabBtn = FloatingActionButton(icon = "plus").apply {
                style.backgroundColor = RgbaColor(255, 0, 0, 255)
                style.borderColor = RgbaColor(0, 0, 255, 255)
                style.borderWidth = CssEdgeLengths.all(CssLength.px(4f))
                style.borderRadius = CssCornerRadii.px(20f)
            }
            val badge = Badge(text = "NEW", type = BootstrapType.SUCCESS, pill = true).apply {
                style.backgroundColor = RgbaColor(255, 0, 0, 255)
                style.borderColor = RgbaColor(0, 0, 255, 255)
                style.borderWidth = CssEdgeLengths.all(CssLength.px(4f))
            }

            val root = VStack(SpacingScale.S2).apply {
                bootstrap.width = BootstrapWidth.W_100
                addChild(box)
                addChild(iconBtn)
                addChild(toggleBtn)
                addChild(fabBtn)
                addChild(badge)
            }
            val win = Window("ShortLabelsAndButtonSubclasses").apply { setContent(root) }
            win.show(factory)
            val rootView = (root.nativeImpl as IosBaseNativeImpl).nativeWidget.uiView
            rootView.setFrame(CGRectMake(0.0, 0.0, 390.0, 800.0))
            rootView.setNeedsLayout()
            rootView.layoutIfNeeded()
            (box.nativeImpl as IosBaseNativeImpl).nativeWidget.uiView.layoutIfNeeded()

            for ((btn, floors) in createdButtons) {
                val nativeBtn = (btn.nativeImpl as IosButtonImpl).button
                val fitted = nativeBtn.sizeThatFits(CGSizeMake(UIKIT_UNBOUNDED_MEASURE_PT, UIKIT_UNBOUNDED_MEASURE_PT))
                fitted.useContents {
                    expect(width >= floors.first).toBe(true)
                    expect(height >= floors.second).toBe(true)
                    if (btn.text == "Custom...") {
                        expect(width >= 70.0).toBe(true)
                    }
                }
                nativeBtn.frame.useContents {
                    expect(size.width >= floors.first).toBe(true)
                    expect(size.height >= floors.second).toBe(true)
                }
            }

            for (subBtn in listOf(iconBtn, toggleBtn, fabBtn)) {
                val impl = subBtn.nativeImpl as IosButtonImpl
                expect(impl.nativeWidget.uiView.backgroundColor).toBeNull()
                expect(impl.nativeWidget.caLayer.borderWidth).toEqual(0.0)
                expect(impl.nativeWidget.caLayer.cornerRadius).not.toEqual(20.0)
            }

            // Badge renders semantic pill background & ignores unsupported CSS background-color/border outside Alien
            val badgeImpl = badge.nativeImpl as IosTextImpl
            expect(badgeImpl.label.backgroundColor).toBeNotNull()
            val expectedSuccess = BootstrapColorPalette.resolveColor(BootstrapType.SUCCESS, UikitGeometryAndColorUtil.isDarkActive())
            assertRedGreenBlue(
                badgeImpl.label.backgroundColor!!,
                expectedSuccess.r / 255.0,
                expectedSuccess.g / 255.0,
                expectedSuccess.b / 255.0
            )
            expect(badgeImpl.nativeWidget.caLayer.borderWidth).toEqual(0.0)

            win.dispose()
        } finally {
            com.nexustools.genericui.component.shell.Application.current?.dispose()
            if (prevFactory != null) GenericUI.initialize(prevFactory) else GenericUI.activeFactory = null
        }
    }

    it("iosCardAndDialogUseNativeLiquidGlassAndIgnoreUnsupportedCssAesthetics") {
        com.nexustools.genericui.component.shell.Application.current?.dispose()
        val prevFactory = GenericUI.activeFactory
        val factory = IosNativeFactory()
        GenericUI.initialize(factory)

        try {
            val card = Card().apply {
                style.backgroundColor = RgbaColor(255, 0, 0, 255)
                style.borderColor = RgbaColor(0, 255, 0, 255)
                style.borderWidth = CssEdgeLengths.all(CssLength.px(5f))
                style.borderRadius = CssCornerRadii.px(4f)
                style.padding = CssEdgeLengths.px(16)
            }
            val host = Column().apply {
                bootstrap.width = BootstrapWidth.W_100
                addChild(card)
            }
            val win = Window("CardAndDialogGlass").apply { setContent(host) }
            win.show(factory)

            val cardImpl = card.nativeImpl as? IosCardImpl
            expect(cardImpl).toBeNotNull()
            if (cardImpl == null) throw AssertionError("Expected IosCardImpl for Card")
            expect(cardImpl.nativeWidget.uiView.backgroundColor).toBeNull()
            expect(cardImpl.nativeWidget.caLayer.borderWidth).toEqual(0.0)
            expect(cardImpl.effectView).toBeInstanceOf(UIVisualEffectView::class)
            expect(cardImpl.nativeWidget.uiView.subviews.indexOf(cardImpl.effectView)).toEqual(0)

            if (UikitEnvironment.supportsLiquidGlassEffect()) {
                expect(cardImpl.effectView.cornerConfiguration).toBeNotNull()
                expect(cardImpl.effectView.clipsToBounds).toBe(false)
                expect(cardImpl.effectView.layer.cornerRadius).toEqual(0.0)
                expect(cardImpl.nativeWidget.uiView.clipsToBounds).toBe(false)
                val noneGlass = cardImpl.effectView.effect as? UIGlassEffect
                expect(noneGlass).toBeNotNull()
                expect(noneGlass?.tintColor).toBeNull()

                card.bootstrap.type = BootstrapType.INFO
                val tintedGlass = cardImpl.effectView.effect as? UIGlassEffect
                expect(tintedGlass).toBeNotNull()
                expect(tintedGlass?.tintColor).toBeNotNull()
            } else {
                expect(cardImpl.effectView.layer.cornerRadius).toEqual(16.0)
                expect(cardImpl.effectView.clipsToBounds).toEqual(true)
                expect(cardImpl.effectView.effect).toBeInstanceOf(UIBlurEffect::class)
            }

            val dialog = DialogWindow(title = "Glass Modal", modal = true).apply {
                addChild(Container().apply { style.height = CssLength.px(80) })
            }
            dialog.open(win)
            val dlgImpl = dialog.nativeImpl as IosDialogWindowImpl
            dlgImpl.viewController.view.setFrame(CGRectMake(0.0, 0.0, 390.0, 844.0))
            dlgImpl.viewController.view.layoutIfNeeded()

            expect(dlgImpl.cardContainerView.clipsToBounds).toBe(false)
            expect(dlgImpl.cardContainerView.layer.borderWidth).toEqual(0.0)
            if (UikitEnvironment.supportsLiquidGlassEffect()) {
                expect(dlgImpl.cardEffectView.cornerConfiguration).toBeNotNull()
                expect(dlgImpl.cardEffectView.clipsToBounds).toBe(false)
                expect(dlgImpl.cardEffectView.layer.cornerRadius).toEqual(0.0)
                expect(dlgImpl.cardEffectView.effect).toBeInstanceOf(UIGlassEffect::class)
                expect(dlgImpl.closeHeaderButton.configuration).toBeNotNull()
            } else {
                expect(dlgImpl.cardEffectView.clipsToBounds).toEqual(true)
                expect(dlgImpl.cardEffectView.layer.cornerRadius).toEqual(24.0)
                expect(dlgImpl.cardEffectView.effect).toBeInstanceOf(UIBlurEffect::class)
            }
            dialog.close()
            win.dispose()
        } finally {
            com.nexustools.genericui.component.shell.Application.current?.dispose()
            if (prevFactory != null) GenericUI.initialize(prevFactory) else GenericUI.activeFactory = null
        }
    }

    it("ios26LiquidGlassScrollUnderlapLayersScrollViewUnderFloatingTabBarAndTrailingButton") {
        if (!UikitEnvironment.supportsLiquidGlassEffect()) return@it

        com.nexustools.genericui.component.shell.Application.current?.dispose()
        val prevFactory = GenericUI.activeFactory
        val factory = IosNativeFactory()
        GenericUI.initialize(factory)

        try {
            val tabContainer = TabContainer(tabPosition = TabPosition.BOTTOM).apply {
                bootstrap.width = BootstrapWidth.W_100
                bootstrap.height = BootstrapHeight.H_100
            }

            val scroll = ScrollView().apply {
                bootstrap.width = BootstrapWidth.W_100
            }
            val listContent = VStack(SpacingScale.S2).apply {
                bootstrap.width = BootstrapWidth.W_100
                for (i in 1..12) {
                    addChild(
                        Container().apply {
                            bootstrap.width = BootstrapWidth.W_100
                            style.height = CssLength.px(80)
                        }
                    )
                }
            }
            scroll.addChild(listContent)

            val logoutButton = Button(text = "LOG OUT", type = BootstrapType.DANGER).apply {
                bootstrap.width = BootstrapWidth.W_100
            }

            val accountColumn = VStack(SpacingScale.S3).apply {
                bootstrap.width = BootstrapWidth.W_100
                bootstrap.height = BootstrapHeight.H_100
                style.padding = CssEdgeLengths.px(16)
                addChild(scroll, 1f)
                addChild(logoutButton)
            }

            tabContainer.addTab(
                Tab(tabId = "account", title = "Account", icon = "person.circle", iconPlacement = TabIconPlacement.TOP),
                accountColumn
            )

            val root = Container().apply {
                bootstrap.width = BootstrapWidth.W_100
                bootstrap.height = BootstrapHeight.H_100
                addChild(tabContainer)
            }
            val win = Window("ScrollUnderlapTest").apply { setContent(root) }
            win.show(factory)

            val tcImpl = tabContainer.nativeImpl as IosTabContainerImpl
            val tcHost = tcImpl.nativeWidget.uiView as UikitFlexContainerView
            tcHost.setFrame(CGRectMake(0.0, 0.0, 402.0, 778.0))
            tcHost.setNeedsLayout()
            tcHost.layoutIfNeeded()
            tcImpl.tabContentHost.setNeedsLayout()
            tcImpl.tabContentHost.layoutIfNeeded()
            val acctView = accountColumn.nativeImpl!!.nativeWidget as UikitViewHandle
            acctView.uiView.setNeedsLayout()
            acctView.uiView.layoutIfNeeded()

            // tabContentHost spans full TabContainer height underneath floating UITabBar
            val tcContentH = tcImpl.tabContentHost.frame.useContents { size.height }
            expect(tcContentH).toEqual(778.0)
            val tcSubs = tcHost.subviews
            expect(tcSubs.indexOf(tcImpl.bottomTabBar)).toBeGreaterThan(tcSubs.indexOf(tcImpl.tabContentHost))

            val tabBarFrame = tcImpl.bottomTabBar.frame
            val tabBarTopY = tabBarFrame.useContents { origin.y }
            val tabBarH = tabBarFrame.useContents { size.height }
            expect(tabBarH).toBeGreaterThanOrEqual(49.0)

            val scrollImpl = scroll.nativeImpl as IosScrollViewImpl
            val scrollFrame = scrollImpl.scrollView.frame
            val logoutView = (logoutButton.nativeImpl as IosButtonImpl).button
            val logoutFrame = logoutView.frame

            // scrollView extends underneath BOTH logoutButton and bottomTabBar down to bottom of VStack (778pt)
            val scrollBottomY = scrollFrame.useContents { origin.y + size.height }
            expect(scrollBottomY).toBeCloseTo(778.0, 1)

            // logoutButton sits cleanly above bottomTabBar with no overlap, and above scrollView in subviews
            val logoutH = logoutFrame.useContents { size.height }
            val logoutBottomY = logoutFrame.useContents { origin.y + size.height }
            expect(logoutBottomY).toBeLessThanOrEqual(tabBarTopY + 0.5)
            val acctSubs = acctView.uiView.subviews
            expect(acctSubs.indexOf(logoutView)).toBeGreaterThan(acctSubs.indexOf(scrollImpl.scrollView))

            // scrollView.contentInset.bottom >= logoutButtonHeight + tabBarHeight
            val insetBottom = scrollImpl.scrollView.contentInset.useContents { bottom }
            val indicatorBottom = scrollImpl.scrollView.verticalScrollIndicatorInsets.useContents { bottom }
            expect(insetBottom).toBeGreaterThanOrEqual(logoutH + tabBarH)
            expect(indicatorBottom).toBeCloseTo(insetBottom, 1)

            win.dispose()
        } finally {
            com.nexustools.genericui.component.shell.Application.current?.dispose()
            if (prevFactory != null) GenericUI.initialize(prevFactory) else GenericUI.activeFactory = null
        }
    }

    it("darkModeProminentGlassLightFillButtonsOverrideInterfaceStyleAndNativeBadgeIgnoresWhiteStyleColor") {
        com.nexustools.genericui.component.shell.Application.current?.dispose()
        val prevFactory = GenericUI.activeFactory
        val prevDefaultConfig = GenericUI.defaultThemeConfig
        val factory = IosNativeFactory()
        GenericUI.initialize(factory)

        val handlerDarkTheme = ThemeConfig(
            mode = ThemeMode.DARK,
            darkColors = ThemeColorSet(
                primary = RgbaColor.fromHex("#B8C6EE"),
                secondary = RgbaColor.fromHex("#A9AAB5"),
                success = RgbaColor.fromHex("#4EA889"),
                danger = RgbaColor.fromHex("#F2B8B5"),
                warning = RgbaColor.fromHex("#FFB74D"),
                dark = RgbaColor(24, 28, 36)
            )
        )
        val app = IosApplicationImpl()
        try {
            app.setThemeConfig(handlerDarkTheme)
            val useGlass = UikitEnvironment.supportsLiquidGlassButtonConfiguration()

            val lightFillTypes = listOf(
                BootstrapType.PRIMARY,
                BootstrapType.SECONDARY,
                BootstrapType.SUCCESS,
                BootstrapType.DANGER,
                BootstrapType.WARNING
            )
            for (semType in lightFillTypes) {
                val btn = IosButtonImpl()
                btn.setText("Action")
                btn.applyComponentBootstrap(ComponentBootstrap().apply { type = semType })
                val fg = btn.button.configuration?.baseForegroundColor
                expect(fg).toBeNotNull()
                assertRedGreenBlue(fg!!, 33.0 / 255.0, 37.0 / 255.0, 41.0 / 255.0)
                if (useGlass) {
                    expect(btn.button.overrideUserInterfaceStyle).toEqual(UIUserInterfaceStyle.UIUserInterfaceStyleLight)
                } else {
                    expect(btn.button.overrideUserInterfaceStyle).toEqual(UIUserInterfaceStyle.UIUserInterfaceStyleUnspecified)
                }
                btn.dispose()
            }

            // Dark-filled semantic button keeps white foreground and UIUserInterfaceStyleUnspecified
            val darkBtn = IosButtonImpl()
            darkBtn.setText("Dark")
            val darkBs = ComponentBootstrap().apply { type = BootstrapType.DARK }
            darkBtn.applyComponentBootstrap(darkBs)
            val darkFg = darkBtn.button.configuration?.baseForegroundColor
            expect(darkFg).toBeNotNull()
            assertRedGreenBlue(darkFg!!, 1.0, 1.0, 1.0)
            expect(darkBtn.button.overrideUserInterfaceStyle).toEqual(UIUserInterfaceStyle.UIUserInterfaceStyleUnspecified)
            darkBtn.dispose()

            // Transitioning from filled light-fill button to outline / NONE / LINK resets overrideUserInterfaceStyle
            val mutableBtn = IosButtonImpl()
            mutableBtn.setText("Toggle")
            val mutableBs = ComponentBootstrap().apply { type = BootstrapType.PRIMARY }
            mutableBtn.applyComponentBootstrap(mutableBs)
            if (useGlass) {
                expect(mutableBtn.button.overrideUserInterfaceStyle).toEqual(UIUserInterfaceStyle.UIUserInterfaceStyleLight)
            }

            mutableBs.outline = true
            mutableBtn.applyComponentBootstrap(mutableBs)
            expect(mutableBtn.button.overrideUserInterfaceStyle).toEqual(UIUserInterfaceStyle.UIUserInterfaceStyleUnspecified)

            mutableBs.outline = false
            mutableBs.type = BootstrapType.NONE
            mutableBtn.applyComponentBootstrap(mutableBs)
            expect(mutableBtn.button.overrideUserInterfaceStyle).toEqual(UIUserInterfaceStyle.UIUserInterfaceStyleUnspecified)

            mutableBs.type = BootstrapType.LINK
            mutableBtn.applyComponentBootstrap(mutableBs)
            expect(mutableBtn.button.overrideUserInterfaceStyle).toEqual(UIUserInterfaceStyle.UIUserInterfaceStyleUnspecified)

            // Refresh via onThemeChanged when ThemeConfig switches back to dark-saturated primary
            mutableBs.type = BootstrapType.PRIMARY
            mutableBtn.applyComponentBootstrap(mutableBs)
            if (useGlass) {
                expect(mutableBtn.button.overrideUserInterfaceStyle).toEqual(UIUserInterfaceStyle.UIUserInterfaceStyleLight)
            }
            app.setThemeConfig(
                ThemeConfig(
                    mode = ThemeMode.DARK,
                    darkColors = ThemeColorSet(primary = RgbaColor(13, 110, 253))
                )
            )
            mutableBtn.onThemeChanged()
            expect(mutableBtn.button.overrideUserInterfaceStyle).toEqual(UIUserInterfaceStyle.UIUserInterfaceStyleUnspecified)
            mutableBtn.dispose()

            // Restore Handler palette and verify native Badge ignores style.color = WHITE when !allowAesthetic
            app.setThemeConfig(handlerDarkTheme)
            val badgeImpl = IosTextImpl(classPrefix = "badge").apply {
                setAttribute("componentRole", "badge")
                setText("ACTIVE")
                applyComponentBootstrap(ComponentBootstrap().apply { type = BootstrapType.SUCCESS })
                applyComponentStyle(ComponentStyle().apply { color = RgbaColor.WHITE })
            }
            expect(badgeImpl.label.textColor).toBeNotNull()
            assertRedGreenBlue(badgeImpl.label.textColor!!, 33.0 / 255.0, 37.0 / 255.0, 41.0 / 255.0)
            badgeImpl.applyComponentBootstrap(ComponentBootstrap().apply {
                type = BootstrapType.NONE
                backgroundType = BootstrapType.WARNING
            })
            expect(badgeImpl.label.textColor).toBeNotNull()
            assertRedGreenBlue(badgeImpl.label.textColor!!, 33.0 / 255.0, 37.0 / 255.0, 41.0 / 255.0)
            badgeImpl.onThemeChanged()
            badgeImpl.dispose()
        } finally {
            app.dispose()
            GenericUI.defaultThemeConfig = prevDefaultConfig
            if (prevFactory != null) GenericUI.initialize(prevFactory) else GenericUI.activeFactory = null
        }
    }
}
