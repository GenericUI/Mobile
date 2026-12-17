package com.nexustools.genericui.android

import com.nexustools.genericui.component.composite.Composite
import com.nexustools.genericui.component.feedback.Alert
import com.nexustools.genericui.component.feedback.ProgressBar
import com.nexustools.genericui.component.form.styled.StyledSlider
import com.nexustools.genericui.component.layout.VStack
import com.nexustools.genericui.component.shell.Window
import com.nexustools.genericui.component.surface.Card
import com.nexustools.genericui.component.surface.styled.StyledComponent
import com.nexustools.genericui.component.typography.Badge
import com.nexustools.genericui.core.GenericUI
import com.nexustools.genericui.enums.bootstrap.BorderRadiusStyle
import com.nexustools.genericui.enums.bootstrap.BootstrapPointerEvents
import com.nexustools.genericui.enums.bootstrap.BootstrapType
import com.nexustools.genericui.enums.bootstrap.FontWeight
import com.nexustools.genericui.enums.bootstrap.TextAlignment
import com.nexustools.genericui.enums.bootstrap.TextTransform
import com.nexustools.genericui.enums.css.CssFontStyle
import com.nexustools.genericui.enums.css.CssPosition
import com.nexustools.genericui.enums.css.CssTextDecoration
import com.nexustools.genericui.style.bootstrap.ComponentBootstrap
import com.nexustools.genericui.style.color.BootstrapColorPalette
import com.nexustools.genericui.style.color.RgbaColor
import com.nexustools.genericui.style.css.ComponentStyle
import com.nexustools.genericui.style.css.CssCornerRadii
import com.nexustools.genericui.style.css.CssEdgeLengths
import com.nexustools.genericui.style.css.CssFontFamily
import com.nexustools.genericui.style.css.CssLength
import com.nexustools.genericui.style.css.StyledVisualSpec
import com.nexustools.genericui.style.policy.StyleEngineMode
import com.nexustools.genericui.style.theme.ThemeColorSet
import com.nexustools.genericui.style.theme.ThemeConfig
import com.nexustools.knode.jest.dsl.JestSuite
import com.nexustools.knode.jest.dsl.JestSuiteNode
import com.nexustools.knode.jest.dsl.jestSuite

@JestSuite
val androidSystemThemeAndControlTintSuite: JestSuiteNode = jestSuite("AndroidSystemThemeAndControlTintTest") {
    afterEach {

        com.nexustools.genericui.component.shell.Application.current?.setThemeConfig(ThemeConfig.DEFAULT)
        GenericUI.defaultThemeConfig = ThemeConfig.DEFAULT

    }


    it("buttonUsesSystemDefaultWhenNoneAndNativeTintAttributesWhenTyped") {

        com.nexustools.genericui.component.shell.Application.current?.dispose()
        val btn = AndroidButtonImpl()
        btn.setText("Confirm")
        val bs = ComponentBootstrap().apply { type = BootstrapType.NONE }
        btn.applyComponentBootstrap(bs)
        expect(btn.nativeWidget.attributes["materialButtonStyle"]).toEqual("systemDefault")
        expect(btn.nativeWidget.attributes["useSystemControlAppearance"]).toEqual("true")
        expect(btn.nativeWidget.attributes["nativeButtonTinted"]).toBeNull()
        expect(btn.nativeWidget.attributes["offscreenSpriteTinted"]).toBeNull()
        expect(btn.nativeWidget.attributes["bootstrapTintColor"]).toBeNull()

        val customPrimary = RgbaColor(200, 40, 90, 255)
        val app = AndroidApplicationImpl()
        val customTheme = ThemeConfig(
            lightColors = ThemeColorSet(primary = customPrimary),
            darkColors = ThemeColorSet(primary = customPrimary)
        )
        app.setThemeConfig(customTheme)
        expect(app.getThemeConfig()).toEqual(customTheme)
        expect(app.nativeApplication.attributes["themePrimaryColor"]).toEqual(customPrimary.toHex())

        bs.type = BootstrapType.PRIMARY
        btn.applyComponentBootstrap(bs)
        expect(btn.nativeWidget.attributes["materialButtonStyle"]).toEqual("filled-primary")
        expect(btn.nativeWidget.attributes["useSystemControlAppearance"]).toEqual("false")
        expect(btn.nativeWidget.attributes["nativeButtonTinted"]).toEqual("true")
        expect(btn.nativeWidget.attributes["offscreenSpriteTinted"]).toBeNull()
        expect(btn.nativeWidget.attributes["bootstrapTintColor"]).toEqual(customPrimary.toHex())
        val expectedFg = BootstrapColorPalette.resolveForegroundOn(
            BootstrapType.PRIMARY,
            AndroidViewHandle.isDarkTheme(),
            customTheme
        )
        expect(btn.nativeWidget.attributes["bootstrapForegroundColor"]).toEqual(expectedFg.toHex())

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

        val stdBtn = AndroidButtonImpl()
        stdBtn.applyComponentStyle(style)
        expect(stdBtn.nativeWidget.attributes["backgroundColor"]).toBeNull()
        expect(stdBtn.nativeWidget.attributes["borderRadiusPx"]).toBeNull()
        expect(stdBtn.nativeWidget.attributes["fontSizePx"]).toBeNull()

        val stdContainer = AndroidContainerImpl()
        stdContainer.applyComponentStyle(style)
        expect(stdContainer.nativeWidget.attributes["backgroundColor"]).toBeNull()
        expect(stdContainer.nativeWidget.attributes["borderRadiusPx"]).toBeNull()

        val styledBtn = AndroidStyledButtonImpl()
        styledBtn.applyComponentStyle(style)
        expect(styledBtn.nativeWidget.attributes["backgroundColor"]).toEqual(RgbaColor(255, 0, 0, 255).toCssRgbaString())
        expect(styledBtn.nativeWidget.attributes["borderRadiusPx"]).toEqual("12.0")

        val styledContainer = AndroidStyledContainerImpl()
        styledContainer.applyComponentStyle(style)
        expect(styledContainer.nativeWidget.attributes["backgroundColor"]).toEqual(RgbaColor(255, 0, 0, 255).toCssRgbaString())
        expect(styledContainer.nativeWidget.attributes["borderRadiusPx"]).toEqual("12.0")

    }


    it("textAndMarkdownViewHonorTypographyAndBootstrapStyles") {

        val text = AndroidTextImpl()
        text.setText("hello android")
        val typoStyle = ComponentStyle().apply {
            color = RgbaColor(30, 140, 230, 255)
            fontFamily = CssFontFamily.named("Serif")
            fontSize = CssLength.px(18f)
            fontWeight = FontWeight.BOLD
            fontStyle = CssFontStyle.ITALIC
            textAlign = TextAlignment.CENTER
            textDecoration = CssTextDecoration.UNDERLINE
            textTransform = TextTransform.UPPERCASE
        }
        text.applyComponentStyle(typoStyle)
        expect(text.getText()).toEqual("HELLO ANDROID")
        expect(text.nativeWidget.attributes["fontSizePx"]).toEqual("18.0")
        expect(text.nativeWidget.attributes["textAlign"]).toEqual("center")

        val md = AndroidMarkdownViewImpl()
        md.setMarkdown("markdown body")
        md.applyComponentStyle(typoStyle)
        expect(md.nativeWidget.attributes["renderedText"]).toEqual("MARKDOWN BODY")
        expect(md.nativeWidget.attributes["fontSizePx"]).toEqual("18.0")

    }


    it("tableColumnWeightsAndLazyGridMinColumnWidthAreHonored") {

        val table = AndroidTableImpl()
        table.setHeaders(listOf("ColA", "ColB", "ColC"))
        table.setColumnWeights(floatArrayOf(1f, 2f, 3f))
        expect(table.getColumnWeights()).toEqual(floatArrayOf(1f, 2f, 3f))
        expect(table.nativeWidget.attributes["columnWeights"]).toEqual("1.0,2.0,3.0")

        val grid = AndroidLazyGridImpl()
        grid.setColumns(4)
        grid.setMinColumnWidthPx(160)
        expect(grid.getMinColumnWidthPx()).toEqual(160)
        expect(grid.resolveEffectiveColumns(availableWidthPx = 350)).toEqual(2)
        expect(grid.resolveEffectiveColumns(availableWidthPx = 700)).toEqual(4)

    }


    it("pillOutlinedButtonConfiguresNativeAttributesAndTextInputStoresLabel") {

        val factory = AndroidNativeFactory()
        expect(factory.displayDensityScale > 0f).toBe(true)

        val customPrimary = RgbaColor(200, 40, 90, 255)
        val app = AndroidApplicationImpl()
        app.setThemeConfig(
            ThemeConfig(
                lightColors = ThemeColorSet(primary = customPrimary),
                darkColors = ThemeColorSet(primary = customPrimary)
            )
        )

        val pillOutlineBtn = AndroidButtonImpl()
        pillOutlineBtn.setText("Music")
        pillOutlineBtn.applyComponentBootstrap(
            ComponentBootstrap().apply {
                type = BootstrapType.PRIMARY
                outline = true
                borderRadius = BorderRadiusStyle.PILL
            }
        )

        expect(pillOutlineBtn.nativeWidget.attributes["materialButtonStyle"]).toEqual("outlined-primary")
        expect(pillOutlineBtn.nativeWidget.attributes["useSystemControlAppearance"]).toEqual("false")
        expect(pillOutlineBtn.nativeWidget.attributes["nativeButtonTinted"]).toEqual("true")
        expect(pillOutlineBtn.nativeWidget.attributes["offscreenSpriteTinted"]).toBeNull()
        expect(pillOutlineBtn.nativeWidget.attributes["bootstrapTintColor"]).toEqual(customPrimary.toHex())
        expect(pillOutlineBtn.nativeWidget.attributes["bootstrapForegroundColor"]).toEqual(customPrimary.toHex())
        expect(pillOutlineBtn.currentStyleSnapshot().borderRadius).toEqual(BorderRadiusStyle.PILL)
        expect(pillOutlineBtn.nativeWidget.attributes["enumClasses"].orEmpty().contains("rounded-pill")).toBe(true)

        val input = AndroidTextInputImpl()
        expect(input.getLabel()).toBeNull()
        input.setLabel("Server Address")
        expect(input.getLabel()).toEqual("Server Address")
        expect(input.nativeWidget.attributes["label"]).toEqual("Server Address")
        input.setLabel("   ")
        expect(input.getLabel()).toBeNull()
        expect(input.nativeWidget.attributes["label"]).toBeNull()

    }


    it("strictBootstrapTypePolicyPermitsButtonsAndNonControlsOnlyWhileStyledControlsIgnoreBootstrapType") {

        com.nexustools.genericui.component.shell.Application.current?.dispose()
        val prevFactory = GenericUI.activeFactory
        val factory = AndroidNativeFactory()
        GenericUI.initialize(factory)

        val customPrimary = RgbaColor(200, 40, 90, 255)
        val app = AndroidApplicationImpl()
        try {
            app.setThemeConfig(
                ThemeConfig(
                    lightColors = ThemeColorSet(primary = customPrimary),
                    darkColors = ThemeColorSet(primary = customPrimary)
                )
            )

            // Button & StyledButton DO reflect BootstrapType
            val button = AndroidButtonImpl()
            button.applyComponentBootstrap(ComponentBootstrap().apply { type = BootstrapType.PRIMARY })
            expect(button.nativeWidget.attributes["materialButtonStyle"]).toEqual("filled-primary")
            expect(button.nativeWidget.attributes["nativeButtonTinted"]).toEqual("true")
            expect(button.nativeWidget.attributes["bootstrapTintColor"]).toEqual(customPrimary.toHex())

            val styledBtn = AndroidStyledButtonImpl()
            styledBtn.applyComponentBootstrap(ComponentBootstrap().apply { type = BootstrapType.PRIMARY })
            expect(styledBtn.nativeWidget.attributes["bootstrapTintColor"]).toEqual(customPrimary.toHex())

            // Bootstrap non-controls (Badge, Alert, Card) DO reflect BootstrapType
            val badge = AndroidTextImpl("span", "badge").apply {
                setText("New")
                applyComponentBootstrap(ComponentBootstrap().apply { type = BootstrapType.DANGER })
            }
            expect(badge.nativeWidget.attributes["useSystemControlAppearance"]).toEqual("false")

            val card = AndroidContainerImpl("card", "genericui:card").apply {
                applyComponentBootstrap(ComponentBootstrap().apply { type = BootstrapType.PRIMARY })
                applyComponentStyle(
                    ComponentStyle().apply {
                        backgroundColor = RgbaColor(10, 240, 30, 255)
                        borderColor = RgbaColor(240, 220, 10, 255)
                        borderWidth = CssEdgeLengths.all(CssLength.px(5f))
                        borderRadius = CssCornerRadii.px(24f)
                    }
                )
            }
            expect(card.nativeWidget.attributes["useSystemControlAppearance"]).toEqual("false")
            expect(card.nativeWidget.attributes["bootstrapTintColor"]).toEqual(customPrimary.toHex())
            expect(card.nativeWidget.attributes["backgroundColor"]).toBeNull()
            expect(card.nativeWidget.attributes["borderColor"]).toBeNull()
            expect(card.nativeWidget.attributes["borderWidthPx"]).toBeNull()
            expect(card.nativeWidget.attributes["borderRadiusPx"]).toBeNull()

            // Inside Alien (custom style engine), Card honors full CSS overrides
            card.setAttribute("data-style-engine", "custom")
            card.applyComponentStyle(
                ComponentStyle().apply {
                    backgroundColor = RgbaColor(10, 240, 30, 255)
                    borderColor = RgbaColor(240, 220, 10, 255)
                }
            )
            expect(card.nativeWidget.attributes["backgroundColor"]).toEqual(RgbaColor(10, 240, 30, 255).toCssRgbaString())
            expect(card.nativeWidget.attributes["borderColor"]).toEqual(RgbaColor(240, 220, 10, 255).toCssRgbaString())

            val alert = AndroidContainerImpl("alert").apply {
                setAttribute("data-genericui-tag", "genericui:alert")
                applyComponentBootstrap(ComponentBootstrap().apply { type = BootstrapType.WARNING })
            }
            expect(alert.nativeWidget.attributes["useSystemControlAppearance"]).toEqual("false")

            // DropdownButton & SplitDropdownButton MUST ignore BootstrapType on Android
            val dropdown = AndroidDropdownImpl()
            dropdown.setLabel("Options")
            dropdown.applyComponentBootstrap(ComponentBootstrap().apply { type = BootstrapType.PRIMARY })
            expect(dropdown.nativeWidget.attributes["materialButtonStyle"]).toEqual("systemDefault")
            expect(dropdown.nativeWidget.attributes["useSystemControlAppearance"]).toEqual("true")
            expect(dropdown.nativeWidget.attributes["nativeButtonTinted"]).toBeNull()
            expect(dropdown.nativeWidget.attributes["offscreenSpriteTinted"]).toBeNull()
            expect(dropdown.nativeWidget.attributes["bootstrapTintColor"]).toBeNull()

            // StyledComponent / StyledContainer / Composite / StyledSlider MUST ignore BootstrapType on Android
            val styledComp = AndroidStyledComponentImpl().apply {
                applyComponentBootstrap(
                    ComponentBootstrap().apply {
                        type = BootstrapType.DANGER
                        backgroundType = BootstrapType.SUCCESS
                    }
                )
            }
            expect(styledComp.nativeWidget.attributes["useSystemControlAppearance"]).toEqual("true")
            expect(styledComp.resolveCurrentVisuals().backgroundColor).toBeNull()

            val styledContainer = AndroidStyledContainerImpl().apply {
                applyComponentBootstrap(
                    ComponentBootstrap().apply {
                        type = BootstrapType.DANGER
                        backgroundType = BootstrapType.SUCCESS
                    }
                )
            }
            expect(styledContainer.nativeWidget.attributes["useSystemControlAppearance"]).toEqual("true")
            expect(styledContainer.getStyledVisuals().backgroundColor).toBeNull()

            val composite = object : Composite() {}.apply { bootstrap.type = BootstrapType.DANGER }
            val slider = StyledSlider().apply { bootstrap.type = BootstrapType.DANGER }
            val host = VStack().apply {
                addChild(composite)
                addChild(slider)
            }
            val window = Window("AndroidPolicy").apply { setContent(host) }
            window.show(factory)

            val compositeImpl = composite.ensureNativeImpl() as AndroidStyledContainerImpl
            expect(compositeImpl.nativeWidget.attributes["useSystemControlAppearance"]).toEqual("true")
            expect(compositeImpl.getStyledVisuals().backgroundColor).toBeNull()

            val sliderImpl = slider.ensureNativeImpl() as AndroidStyledContainerImpl
            expect(sliderImpl.nativeWidget.attributes["useSystemControlAppearance"]).toEqual("true")
            expect(sliderImpl.getStyledVisuals().backgroundColor).toBeNull()
            window.dispose()

            val nonButtonControls = listOf<AndroidBaseNativeImpl>(
                AndroidDropdownImpl(),
                AndroidProgressBarImpl(),
                AndroidSpinnerImpl(),
                AndroidScrollViewImpl(),
                AndroidTabContainerImpl(),
                AndroidCheckboxImpl(),
                AndroidRangeSliderImpl(),
                AndroidSelectImpl(),
                AndroidTextInputImpl(),
                AndroidStyledTextInputImpl(),
                AndroidContainerImpl(),
                AndroidStyledContainerImpl(),
                AndroidStyledComponentImpl()
            )
            val ctrlBs = ComponentBootstrap().apply {
                type = BootstrapType.DANGER
                backgroundType = BootstrapType.WARNING
            }
            for (ctrl in nonButtonControls) {
                ctrl.applyComponentBootstrap(ctrlBs)
                expect(ctrl.nativeWidget.attributes["useSystemControlAppearance"]).toEqual("true")
                expect(ctrl.nativeWidget.attributes["bootstrapTintColor"]).toBeNull()
                expect(ctrl.nativeWidget.attributes["bootstrapForegroundColor"]).toBeNull()
            }

            // Verify StyledComponent state transitions work cleanly
            val interactiveSc = AndroidStyledComponentImpl()
            interactiveSc.setStyledVisuals(StyledVisualSpec(backgroundColor = RgbaColor(10, 20, 30, 255)))
            interactiveSc.setHoverVisuals(StyledVisualSpec(backgroundColor = RgbaColor(20, 40, 60, 255)))
            interactiveSc.setActiveVisuals(StyledVisualSpec(backgroundColor = RgbaColor(5, 10, 15, 255)))
            interactiveSc.setDisabledVisuals(StyledVisualSpec(backgroundColor = RgbaColor(90, 90, 90, 255)))
            expect(interactiveSc.resolveCurrentVisuals().backgroundColor).toEqual(RgbaColor(10, 20, 30, 255))
            interactiveSc.setHoveredState(true)
            expect(interactiveSc.resolveCurrentVisuals().backgroundColor).toEqual(RgbaColor(20, 40, 60, 255))
            interactiveSc.setActivePressedState(true)
            expect(interactiveSc.resolveCurrentVisuals().backgroundColor).toEqual(RgbaColor(5, 10, 15, 255))
            interactiveSc.setEnabled(false)
            expect(interactiveSc.resolveCurrentVisuals().backgroundColor).toEqual(RgbaColor(90, 90, 90, 255))
        } finally {
            app.dispose()
            if (prevFactory != null) GenericUI.initialize(prevFactory)
        }

    }

    it("styleEngineModeNativeStopsInheritanceAndResetsCustomStyling", timeoutMs = 10_000L) {
        val prevFactory = GenericUI.activeFactory
        val factory = AndroidNativeFactory()
        GenericUI.initialize(factory)
        try {
            val customRoot = AndroidContainerImpl().apply {
                setAttribute("data-style-engine", "custom")
            }
            val inheritedChild = AndroidContainerImpl().apply {
                applyComponentStyle(ComponentStyle().apply {
                    backgroundColor = RgbaColor(20, 120, 220, 255)
                    borderRadius = CssCornerRadii.px(8f)
                })
            }
            val nativeBoundary = AndroidContainerImpl().apply {
                setAttribute("data-style-engine", "native")
            }
            val childUnderNative = AndroidContainerImpl().apply {
                applyComponentStyle(ComponentStyle().apply {
                    backgroundColor = RgbaColor(200, 40, 40, 255)
                })
            }
            customRoot.addChildNative(inheritedChild)
            customRoot.addChildNative(nativeBoundary)
            nativeBoundary.addChildNative(childUnderNative)

            expect(inheritedChild.isInCustomStyleEngineSubtree()).toBe(true)
            expect(inheritedChild.nativeWidget.attributes["useSystemControlAppearance"]).toEqual("false")
            expect(inheritedChild.nativeWidget.attributes["bootstrapTintColor"]).toEqual(RgbaColor(20, 120, 220, 255).toHex())
            expect(nativeBoundary.isInCustomStyleEngineSubtree()).toBe(false)
            expect(childUnderNative.isInCustomStyleEngineSubtree()).toBe(false)
            expect(childUnderNative.nativeWidget.attributes["bootstrapTintColor"]).toBeNull()

            // Dynamically switching an already-custom child to StyleEngineMode.NATIVE resets its custom styling
            inheritedChild.setAttribute("data-style-engine", StyleEngineMode.NATIVE.name.lowercase())
            expect(inheritedChild.isInCustomStyleEngineSubtree()).toBe(false)
            expect(inheritedChild.nativeWidget.attributes["backgroundColor"]).toBeNull()
            expect(inheritedChild.nativeWidget.attributes["bootstrapTintColor"]).toBeNull()
            expect(inheritedChild.nativeWidget.attributes["useSystemControlAppearance"]).toEqual("true")
        } finally {
            if (prevFactory != null) GenericUI.initialize(prevFactory) else GenericUI.activeFactory = null
        }
    }
}
