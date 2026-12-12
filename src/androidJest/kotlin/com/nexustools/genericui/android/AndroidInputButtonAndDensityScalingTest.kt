package com.nexustools.genericui.android

import android.app.Activity
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.text.InputType
import android.text.method.PasswordTransformationMethod
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.TextView
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import com.nexustools.genericui.component.action.Button
import com.nexustools.genericui.component.action.styled.StyledButton
import com.nexustools.genericui.component.form.PasswordField
import com.nexustools.genericui.component.form.TextField
import com.nexustools.genericui.component.form.styled.StyledTextField
import com.nexustools.genericui.component.layout.Column
import com.nexustools.genericui.component.layout.HStack
import com.nexustools.genericui.component.layout.styled.StyledContainer
import com.nexustools.genericui.component.media.Image
import com.nexustools.genericui.component.shell.Application
import com.nexustools.genericui.component.shell.Window
import com.nexustools.genericui.component.typography.Text
import com.nexustools.genericui.core.GenericUI
import com.nexustools.genericui.enums.bootstrap.BootstrapSize
import com.nexustools.genericui.enums.bootstrap.BootstrapType
import com.nexustools.genericui.enums.bootstrap.FontWeight
import com.nexustools.genericui.enums.css.CssFontStyle
import com.nexustools.genericui.style.color.BootstrapColorPalette
import com.nexustools.genericui.style.css.ComponentStyle
import com.nexustools.genericui.style.css.CssCornerRadii
import com.nexustools.genericui.style.css.CssFontFamily
import com.nexustools.genericui.style.css.CssLength
import com.nexustools.genericui.style.theme.ThemeConfig
import com.nexustools.knode.jest.dsl.JestSuite
import com.nexustools.knode.jest.dsl.JestSuiteNode
import com.nexustools.knode.jest.dsl.expect
import com.nexustools.knode.jest.dsl.jestSuite
import com.nexustools.genericui.tests.android.AndroidHostTestKit

@JestSuite
val androidInputButtonAndDensityScalingSuite: JestSuiteNode = jestSuite("AndroidInputButtonAndDensityScalingTest") {
    lateinit var context: Context

    beforeEach {
        Application.current?.dispose()
        GenericUI.activeFactory = null
        GenericUI.defaultThemeConfig = ThemeConfig.DEFAULT
        context = AndroidHostTestKit.application()
        AndroidViewHandle.activeContext = context
        AndroidPreferenceStoreImpl.applicationContext = context
    }

    afterEach {
        Application.current?.dispose()
        GenericUI.activeFactory = null
        GenericUI.defaultThemeConfig = ThemeConfig.DEFAULT
        AndroidViewHandle.activeContext = null
        AndroidPreferenceStoreImpl.applicationContext = null
    }

    it("passwordFieldRetainsMaskingTogglePersistenceAndCustomTypefaceAcrossSyncs") {
        val factory = AndroidNativeFactory(context)
        GenericUI.initialize(factory)

        val barePassword = PasswordField(placeholder = "PIN")
        val labeledPassword = PasswordField(placeholder = "Password", label = "Password")
        val styledLabeledPassword = StyledTextField(
            placeholder = "Secret",
            passwordMode = true,
            label = "Secret"
        ).apply {
            style.fontFamily = CssFontFamily.named("sans-serif")
            style.fontWeight = FontWeight.BOLD
        }

        val root = Column().apply {
            addChild(barePassword)
            addChild(labeledPassword)
            addChild(styledLabeledPassword)
        }
        val win = Window("PasswordField Verification").apply { setContent(root) }
        win.show(factory)
        AndroidHostTestKit.idleLooper(context.mainLooper)

        // Bare PasswordField
        val bareImpl = barePassword.nativeImpl as AndroidTextInputImpl
        val bareHost = bareImpl.nativeWidget.androidView as FrameLayout
        val bareEdit = bareHost.getChildAt(0) as EditText
        expect(bareEdit.inputType).toEqual(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD)
        expect(bareEdit.transformationMethod is PasswordTransformationMethod).toBe(true)

        // Simulate user toggling visibility on bare field and triggering unrelated syncs
        bareEdit.transformationMethod = null
        bareImpl.setPlaceholder("Updated PIN")
        bareImpl.setFocusedState(true)
        AndroidHostTestKit.idleLooper(context.mainLooper)
        expect(bareEdit.transformationMethod).toBeNull()

        // Labeled PasswordField (TextInputLayout + TextInputEditText)
        val labeledImpl = labeledPassword.nativeImpl as AndroidTextInputImpl
        val labeledHost = labeledImpl.nativeWidget.androidView as FrameLayout
        val til = labeledHost.getChildAt(0) as TextInputLayout
        val labeledEdit = til.editText as TextInputEditText
        expect(labeledEdit.inputType).toEqual(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD)
        expect(labeledEdit.transformationMethod is PasswordTransformationMethod).toBe(true)
        expect(til.endIconMode).toEqual(TextInputLayout.END_ICON_PASSWORD_TOGGLE)

        // Simulate user toggling password visibility and triggering unrelated syncs
        labeledEdit.transformationMethod = null
        labeledImpl.setPlaceholder("Enter password")
        labeledImpl.setEnabled(true)
        labeledImpl.setFocusedState(true)
        AndroidHostTestKit.idleLooper(context.mainLooper)
        expect(labeledEdit.transformationMethod).toBeNull()
        expect(til.endIconMode).toEqual(TextInputLayout.END_ICON_PASSWORD_TOGGLE)

        // StyledTextField password mode preserves custom Typeface instead of resetting to MONOSPACE
        val styledImpl = styledLabeledPassword.nativeImpl as AndroidStyledTextInputImpl
        val styledHost = styledImpl.nativeWidget.androidView as FrameLayout
        val styledTil = styledHost.getChildAt(0) as TextInputLayout
        val styledEdit = styledTil.editText as TextInputEditText
        expect(styledEdit.inputType).toEqual(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD)
        expect(styledEdit.transformationMethod is PasswordTransformationMethod).toBe(true)
        expect(styledTil.endIconMode).toEqual(TextInputLayout.END_ICON_PASSWORD_TOGGLE)
        expect(styledEdit.typeface?.isBold == true).toBe(true)
        expect(styledEdit.typeface !== Typeface.MONOSPACE).toBe(true)

        win.dispose()
    }

    it("labeledTextInputUsesOutlinedBoxStyleAndBalancedEditTextPadding") {
        val factory = AndroidNativeFactory(context)
        GenericUI.initialize(factory)

        val plainLabeled = TextField(placeholder = "user@example.com", label = "Email")
        val styledLabeled = StyledTextField(placeholder = "Token", passwordMode = true, label = "API Token")

        val root = Column().apply {
            addChild(plainLabeled)
            addChild(styledLabeled)
        }
        val win = Window("Outlined TextInput").apply { setContent(root) }
        win.show(factory)
        AndroidHostTestKit.idleLooper(context.mainLooper)

        val plainHost = (plainLabeled.nativeImpl as AndroidTextInputImpl).nativeWidget.androidView as FrameLayout
        val plainTil = plainHost.getChildAt(0) as TextInputLayout
        val plainEdit = plainTil.editText as TextInputEditText
        expect(plainTil.boxBackgroundMode).toEqual(TextInputLayout.BOX_BACKGROUND_OUTLINE)
        expect(plainEdit.paddingLeft).toEqual(AndroidViewHandle.dpToPx(14))
        expect(plainEdit.paddingRight).toEqual(AndroidViewHandle.dpToPx(14))
        expect(plainEdit.paddingTop).toEqual(AndroidViewHandle.dpToPx(12))
        expect(plainEdit.paddingBottom).toEqual(AndroidViewHandle.dpToPx(12))
        expect(plainEdit.paddingTop <= AndroidViewHandle.dpToPx(16)).toBe(true)
        expect(plainEdit.paddingBottom <= AndroidViewHandle.dpToPx(16)).toBe(true)
        expect(plainEdit.gravity and Gravity.VERTICAL_GRAVITY_MASK).toEqual(Gravity.CENTER_VERTICAL)

        val styledHost = (styledLabeled.nativeImpl as AndroidStyledTextInputImpl).nativeWidget.androidView as FrameLayout
        val styledTil = styledHost.getChildAt(0) as TextInputLayout
        val styledEdit = styledTil.editText as TextInputEditText
        expect(styledTil.boxBackgroundMode).toEqual(TextInputLayout.BOX_BACKGROUND_OUTLINE)
        expect(styledEdit.paddingLeft).toEqual(AndroidViewHandle.dpToPx(14))
        expect(styledEdit.paddingTop).toEqual(AndroidViewHandle.dpToPx(12))
        expect(styledEdit.paddingBottom).toEqual(AndroidViewHandle.dpToPx(12))
        expect(styledEdit.paddingTop <= AndroidViewHandle.dpToPx(16)).toBe(true)
        expect(styledEdit.paddingBottom <= AndroidViewHandle.dpToPx(16)).toBe(true)
        expect(styledEdit.gravity and Gravity.VERTICAL_GRAVITY_MASK).toEqual(Gravity.CENTER_VERTICAL)

        win.dispose()
    }

    it("styledButtonDefaultsPaddingMinHeightBoldTypographyAndThemeForeground") {
        val factory = AndroidNativeFactory(context)
        GenericUI.initialize(factory)

        val styledBtn = StyledButton("Sign In").apply {
            bootstrap.fontWeight = FontWeight.BOLD
        }
        val italicStyledBtn = StyledButton("Details", size = BootstrapSize.LG).apply {
            style.fontStyle = CssFontStyle.ITALIC
            style.fontFamily = CssFontFamily.named("sans-serif")
            style.minWidth = CssLength.dp(140)
            style.minHeight = CssLength.dp(50)
        }

        val root = Column().apply {
            addChild(styledBtn)
            addChild(italicStyledBtn)
        }
        val win = Window("StyledButton Defaults").apply { setContent(root) }
        win.show(factory)
        AndroidHostTestKit.idleLooper(context.mainLooper)

        val btnImpl = styledBtn.nativeImpl as AndroidStyledButtonImpl
        val btnView = btnImpl.nativeWidget.androidView as AndroidStyledButtonView
        expect(btnView.paddingLeft).toEqual(AndroidViewHandle.dpToPx(16))
        expect(btnView.paddingRight).toEqual(AndroidViewHandle.dpToPx(16))
        expect(btnView.paddingTop).toEqual(AndroidViewHandle.dpToPx(8))
        expect(btnView.paddingBottom).toEqual(AndroidViewHandle.dpToPx(8))
        expect(btnView.minHeight >= AndroidViewHandle.dpToPx(38)).toBe(true)
        expect(btnView.minimumHeight >= AndroidViewHandle.dpToPx(38)).toBe(true)
        expect(btnView.typeface?.isBold == true).toBe(true)
        val expectedDefaultFg = AndroidControlTintRenderUtil.resolveContrastingForeground(
            type = BootstrapType.NONE,
            darkMode = AndroidViewHandle.isDarkTheme(),
            outline = false,
            themeConfig = BootstrapColorPalette.activeThemeConfig
        ).toArgbInt()
        expect(btnView.currentTextColor).toEqual(expectedDefaultFg)

        val italicView = (italicStyledBtn.nativeImpl as AndroidStyledButtonImpl).nativeWidget.androidView as AndroidStyledButtonView
        expect(italicView.minWidth).toEqual(AndroidViewHandle.dpToPx(140))
        expect(italicView.minHeight).toEqual(AndroidViewHandle.dpToPx(50))
        expect(italicView.typeface?.isItalic == true).toBe(true)

        win.dispose()
    }

    it("linkButtonsUseCompactPaddingZeroMinHeightAndTransparentStyledFill") {
        val factory = AndroidNativeFactory(context)
        GenericUI.initialize(factory)

        val plainLink = Button("Forgot Password?", BootstrapType.LINK)
        val styledLink = StyledButton("Forgot Password?", type = BootstrapType.LINK)

        val root = Column().apply {
            addChild(plainLink)
            addChild(styledLink)
        }
        val win = Window("Link Buttons").apply { setContent(root) }
        win.show(factory)
        AndroidHostTestKit.idleLooper(context.mainLooper)

        val compactPad = AndroidViewHandle.dpToPx(4)
        val expectedLinkFg = BootstrapColorPalette.resolveColor(
            BootstrapType.PRIMARY,
            AndroidViewHandle.isDarkTheme(),
            BootstrapColorPalette.activeThemeConfig
        ).toArgbInt()

        val plainView = (plainLink.nativeImpl as AndroidButtonImpl).nativeWidget.androidView as TextView
        expect(plainView.paddingLeft).toEqual(compactPad)
        expect(plainView.paddingRight).toEqual(compactPad)
        expect(plainView.paddingTop).toEqual(compactPad)
        expect(plainView.paddingBottom).toEqual(compactPad)
        expect(plainView.minHeight).toEqual(0)
        expect(plainView.minimumHeight).toEqual(0)
        val plainRipple = plainView.background as? RippleDrawable
        expect(plainRipple).toBeNotNull()
        val plainShape = plainRipple?.getDrawable(0) as? GradientDrawable
        expect(plainShape?.color?.defaultColor).toEqual(Color.TRANSPARENT)
        expect(plainView.currentTextColor).toEqual(expectedLinkFg)

        val styledImpl = styledLink.nativeImpl as AndroidStyledButtonImpl
        val styledView = styledImpl.nativeWidget.androidView as AndroidStyledButtonView
        val styledVisuals = styledImpl.getStyledVisuals()
        expect(styledVisuals.backgroundColor?.toArgbInt()).toEqual(Color.TRANSPARENT)
        expect(styledVisuals.textColor?.toArgbInt()).toEqual(expectedLinkFg)
        expect(styledView.paddingLeft).toEqual(compactPad)
        expect(styledView.paddingRight).toEqual(compactPad)
        expect(styledView.paddingTop).toEqual(compactPad)
        expect(styledView.paddingBottom).toEqual(compactPad)
        expect(styledView.minHeight).toEqual(0)
        expect(styledView.minimumHeight).toEqual(0)
        val styledBg = styledView.background as? GradientDrawable
        expect(styledBg).toBeNotNull()
        expect(styledBg?.color?.defaultColor ?: Color.TRANSPARENT).toEqual(Color.TRANSPARENT)
        expect(styledView.currentTextColor).toEqual(expectedLinkFg)

        win.dispose()
    }

    it("density4xScalesCssGapWidthBorderRadiusAndImagesWithoutDoubleScaling") {
        val controller = AndroidHostTestKit.buildActivity(Activity::class.java).setup()
        val activity = controller.get()
        AndroidViewHandle.activeContext = activity
        val metrics = activity.resources.displayMetrics
        val origDensity = metrics.density
        val origScaledDensity = metrics.scaledDensity
        val origDensityDpi = metrics.densityDpi

        metrics.density = 4.0f
        metrics.scaledDensity = 4.0f
        metrics.densityDpi = 640

        try {
            val factory = AndroidNativeFactory(activity)
            GenericUI.initialize(factory)

            val dpGapStack = HStack().apply {
                style.gap = CssLength.dp(12)
            }
            val pxGapStack = HStack(20)
            val sizedBox = StyledContainer().apply {
                style.width = CssLength.dp(24)
                style.borderRadius = CssCornerRadii.all(CssLength.dp(24))
            }
            val sizedImage = Image().apply {
                style.width = CssLength.dp(24)
                style.height = CssLength.dp(24)
            }
            val spacedText = Text("Hello").apply {
                style.fontSize = CssLength.sp(14)
                style.letterSpacing = CssLength.dp(1.4f)
            }

            val root = Column().apply {
                addChild(dpGapStack)
                addChild(pxGapStack)
                addChild(sizedBox)
                addChild(sizedImage)
                addChild(spacedText)
            }
            val win = Window("Density 4.0 Scaling").apply { setContent(root) }
            win.show(factory)
            AndroidHostTestKit.idleLooper(activity.mainLooper)

            val dpGapImpl = dpGapStack.nativeImpl as AndroidContainerImpl
            val dpGapView = dpGapImpl.nativeWidget.androidView as AndroidFlexContainerView
            expect(dpGapImpl.nativeWidget.gapPx).toEqual(48)
            expect(dpGapView.gapPx).toEqual(48)

            // Clearing style.gap must clear explicitGapDp instead of keeping stale values
            dpGapStack.style.gap = null
            dpGapImpl.applyComponentStyle(ComponentStyle())
            AndroidHostTestKit.idleLooper(activity.mainLooper)
            expect(dpGapImpl.nativeWidget.gapPx).toEqual(0)
            expect(dpGapView.gapPx).toEqual(0)

            val pxGapImpl = pxGapStack.nativeImpl as AndroidContainerImpl
            val pxGapView = pxGapImpl.nativeWidget.androidView as AndroidFlexContainerView
            expect(pxGapImpl.nativeWidget.gapPx).toEqual(80)
            expect(pxGapView.gapPx).toEqual(80)

            val boxImpl = sizedBox.nativeImpl as AndroidStyledContainerImpl
            val boxView = boxImpl.nativeWidget.androidView as View
            val boxLp = AndroidFlexContainerView.buildLayoutParamsFor(boxImpl.nativeWidget)
            expect(boxImpl.nativeWidget.bounds.width).toEqual(24)
            expect(boxLp.width).toEqual(96)
            val boxBg = boxView.background as? GradientDrawable
            expect(boxBg).toBeNotNull()
            expect(boxBg?.cornerRadius).toEqual(96f)

            val imgImpl = sizedImage.nativeImpl as AndroidImageImpl
            val (decodeW, decodeH) = imgImpl.getResolvedDecodeTargetDimensions()
            expect(decodeW).toEqual(192)
            expect(decodeH).toEqual(192)

            val textView = (spacedText.nativeImpl as AndroidTextImpl).nativeWidget.androidView as TextView
            expect(textView.letterSpacing).toEqual(0.1f)

            win.dispose()
        } finally {
            metrics.density = origDensity
            metrics.scaledDensity = origScaledDensity
            metrics.densityDpi = origDensityDpi
            controller.pause().stop().destroy()
        }
    }
}
