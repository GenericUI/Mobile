package com.nexustools.genericui.android

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.TextView
import com.nexustools.genericui.component.action.styled.StyledButton
import com.nexustools.genericui.component.form.CheckBox
import com.nexustools.genericui.component.form.TextField
import com.nexustools.genericui.component.form.styled.StyledTextArea
import com.nexustools.genericui.component.form.styled.StyledTextField
import com.nexustools.genericui.component.layout.Column
import com.nexustools.genericui.component.layout.styled.StyledContainer
import com.nexustools.genericui.component.shell.Application
import com.nexustools.genericui.component.shell.Window
import com.nexustools.genericui.component.typography.Label
import com.nexustools.genericui.core.GenericUI
import com.nexustools.genericui.enums.bootstrap.BorderRadiusStyle
import com.nexustools.genericui.enums.bootstrap.BootstrapType
import com.nexustools.genericui.enums.bootstrap.FontWeight
import com.nexustools.genericui.enums.css.CssBorderStyle
import com.nexustools.genericui.enums.css.CssGenericFontFamily
import com.nexustools.genericui.geometry.EdgeInsets
import com.nexustools.genericui.style.color.RgbaColor
import com.nexustools.genericui.style.css.ComputedStyle
import com.nexustools.genericui.style.css.CssBackgroundImage
import com.nexustools.genericui.style.css.CssCustomPropertyValue
import com.nexustools.genericui.style.css.CssFilter
import com.nexustools.genericui.style.css.CssFontFamily
import com.nexustools.genericui.style.css.CssLength
import com.nexustools.genericui.style.gradient.Gradient.GradientStop
import com.nexustools.genericui.style.gradient.Gradient.LinearGradient
import org.robolectric.Robolectric
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.GraphicsMode
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import com.nexustools.knode.jest.dsl.JestSuite
import com.nexustools.knode.jest.dsl.JestSuiteNode
import com.nexustools.knode.jest.dsl.jestSuite
import com.nexustools.knode.jest.dsl.expect

private class AndroidStyledContainerAndTextInputTestProvider : java.util.function.Supplier<Any> {
    override fun get(): Any = jestSuite("AndroidStyledContainerAndTextInputTest") {
    lateinit var context: Context

    fun createSplitTextureBackdrop(
        onExistingSurfaceUpdated: () -> Unit = {}
    ): Pair<FrameLayout, android.view.TextureView> {
        val host = FrameLayout(context)
        val splitColorView = android.view.View(context).apply {
            background = object : android.graphics.drawable.Drawable() {
                private val paint = android.graphics.Paint()
                override fun draw(canvas: android.graphics.Canvas) {
                    val b = bounds
                    val mid = b.left + b.width() / 2f
                    paint.color = Color.RED
                    canvas.drawRect(b.left.toFloat(), b.top.toFloat(), mid, b.bottom.toFloat(), paint)
                    paint.color = Color.BLUE
                    canvas.drawRect(mid, b.top.toFloat(), b.right.toFloat(), b.bottom.toFloat(), paint)
                }
                override fun setAlpha(alpha: Int) {}
                override fun setColorFilter(colorFilter: android.graphics.ColorFilter?) {}
                @Deprecated("Deprecated in Java")
                override fun getOpacity(): Int = android.graphics.PixelFormat.OPAQUE
            }
        }
        host.addView(
            splitColorView,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        )
        val tv = android.view.TextureView(context).apply {
            surfaceTextureListener = object : android.view.TextureView.SurfaceTextureListener {
                override fun onSurfaceTextureAvailable(surface: android.graphics.SurfaceTexture, width: Int, height: Int) {}
                override fun onSurfaceTextureSizeChanged(surface: android.graphics.SurfaceTexture, width: Int, height: Int) {}
                override fun onSurfaceTextureDestroyed(surface: android.graphics.SurfaceTexture): Boolean = true
                override fun onSurfaceTextureUpdated(surface: android.graphics.SurfaceTexture) {
                    onExistingSurfaceUpdated()
                }
            }
        }
        host.addView(
            tv,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        )
        return host to tv
    }

    beforeEach {

        Application.current?.dispose()
        GenericUI.activeFactory = null
        context = RuntimeEnvironment.getApplication()
        AndroidViewHandle.activeContext = context
        AndroidPreferenceStoreImpl.applicationContext = context

    }

    afterEach {

        Application.current?.dispose()
        GenericUI.activeFactory = null
        AndroidViewHandle.activeContext = null
        AndroidPreferenceStoreImpl.applicationContext = null

    }


    it("styledContainerPreservesGradientAndTransparentBackgroundAndMarshalsMutationsToMainThread") {

        val factory = AndroidNativeFactory(context)
        GenericUI.initialize(factory)

        val hudContainer = StyledContainer().apply {
            addClass("card")
            bootstrap.borderRadius = BorderRadiusStyle.ROUNDED
            style.backgroundColor = RgbaColor.TRANSPARENT
        }
        val hudImpl = AndroidStyledContainerImpl("card").apply {
            addClass("card")
            applyComponentBootstrap(com.nexustools.genericui.style.bootstrap.ComponentBootstrap().apply { borderRadius = BorderRadiusStyle.ROUNDED })
            applyComponentStyle(hudContainer.style)
            setStyledVisuals(hudContainer.resolveVisualSpec())
        }
        val hudView = hudImpl.ensureAndroidView(context)
        shadowOf(context.mainLooper).idle()
        expect(hudView).toBeNotNull(); if (hudView == null) throw AssertionError("Expected hudView to be non-null")
        val hudBg = hudView.background as? GradientDrawable
        expect(hudBg).toBeNotNull(); if (hudBg == null) throw AssertionError("Expected hudBg to be non-null")
        expect(hudBg.color?.defaultColor ?: Color.TRANSPARENT).toEqual(Color.TRANSPARENT)

        // Calling applyPaddingInternal later must not apply an opaque card surface drawable
        hudImpl.applyPaddingInternal(com.nexustools.genericui.geometry.EdgeInsets(4, 4, 4, 4))
        shadowOf(context.mainLooper).idle()
        val hudBgAfterPadding = hudView.background as? GradientDrawable
        expect(hudBgAfterPadding).toBeNotNull(); if (hudBgAfterPadding == null) throw AssertionError("Expected hudBgAfterPadding to be non-null")
        expect(hudBgAfterPadding.color?.defaultColor ?: Color.TRANSPARENT).toEqual(Color.TRANSPARENT)

        val gradientImpl = AndroidStyledContainerImpl()
        val gradient = LinearGradient(
            angleDegrees = 90f,
            stops = listOf(
                GradientStop(RgbaColor(200, 30, 50, 255), 0f),
                GradientStop(RgbaColor(30, 80, 220, 255), 1f)
            )
        )
        val gradView = gradientImpl.ensureAndroidView(context)
        expect(gradView).toBeNotNull(); if (gradView == null) throw AssertionError("Expected gradView to be non-null")

        val latch = CountDownLatch(1)
        val bgThread = Thread {
            gradientImpl.setStyledVisuals(
                com.nexustools.genericui.style.css.StyledVisualSpec(
                    backgroundGradient = gradient
                )
            )
            latch.countDown()
        }
        bgThread.start()
        expect(latch.await(5, TimeUnit.SECONDS)).toBe(true)
        shadowOf(context.mainLooper).idle()

        val gradDrawable = gradView.background as? GradientDrawable
        expect(gradDrawable).toBeNotNull(); if (gradDrawable == null) throw AssertionError("Expected gradDrawable to be non-null")
        expect(gradDrawable.gradientType).toEqual(GradientDrawable.LINEAR_GRADIENT)
        expect(gradDrawable.colors?.size).toEqual(2)

        // Triggering syncAndroidView via applyPaddingInternal must NOT clobber the linear gradient
        gradientImpl.applyPaddingInternal(com.nexustools.genericui.geometry.EdgeInsets(8, 8, 8, 8))
        shadowOf(context.mainLooper).idle()
        val afterSyncDrawable = gradView.background as? GradientDrawable
        expect(afterSyncDrawable).toBeNotNull(); if (afterSyncDrawable == null) throw AssertionError("Expected afterSyncDrawable to be non-null")
        expect(afterSyncDrawable.gradientType).toEqual(GradientDrawable.LINEAR_GRADIENT)

    }

    @GraphicsMode(GraphicsMode.Mode.NATIVE)

    it("styledContainerAndStyledButtonApplyBackdropBlurAcrossHierarchyIncludingTextureView") {

        val parent = AndroidFlexContainerView(context).apply {
            isLayered = true
        }
        val (splitBackdrop, _) = createSplitTextureBackdrop()
        splitBackdrop.layoutParams = AndroidFlexContainerView.LayoutParams(200, 100).apply {
            isLayerItem = true
            layerFill = true
            layerZIndex = 0
        }
        parent.addView(splitBackdrop)

        val overlayImpl = AndroidStyledContainerImpl()
        overlayImpl.setStyledVisuals(
            com.nexustools.genericui.style.css.StyledVisualSpec(
                backgroundColor = RgbaColor(0, 0, 0, 0),
                backdropBlurPx = 6f,
                backdropFilter = com.nexustools.genericui.style.css.CssFilter.blur(
                    com.nexustools.genericui.style.css.CssLength.px(6)
                )
            )
        )
        val overlayView = overlayImpl.ensureAndroidView(context) as AndroidFlexContainerView
        overlayView.layoutParams = AndroidFlexContainerView.LayoutParams(200, 100).apply {
            isLayerItem = true
            layerFill = true
            layerZIndex = 10
        }
        parent.addView(overlayView)

        val wSpec = android.view.View.MeasureSpec.makeMeasureSpec(200, android.view.View.MeasureSpec.EXACTLY)
        val hSpec = android.view.View.MeasureSpec.makeMeasureSpec(100, android.view.View.MeasureSpec.EXACTLY)
        parent.measure(wSpec, hSpec)
        parent.layout(0, 0, 200, 100)
        shadowOf(context.mainLooper).idle()

        expect(overlayImpl.nativeWidget.attributes.containsKey("backdropBlurPx")).toBe(true)
        val bmp = android.graphics.Bitmap.createBitmap(200, 100, android.graphics.Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(bmp)
        parent.draw(canvas)

        // Near x=99 (left of the red/blue seam at x=100), blur should pull blue from the right half.
        val seamPixel = bmp.getPixel(99, 50)
        val redCh = Color.red(seamPixel)
        val blueCh = Color.blue(seamPixel)
        expect(blueCh > 0).toBe(true)
        expect(redCh < 255).toBe(true)

        // Deeply nested StyledButton inside an unblurred wrapper over the split TextureView root
        var existingListenerCalls = 0
        val nestedRoot = AndroidFlexContainerView(context).apply { isLayered = true }
        val (bgSplit, bgTextureView) = createSplitTextureBackdrop { existingListenerCalls++ }
        val originalListener = bgTextureView.surfaceTextureListener
        bgSplit.layoutParams = AndroidFlexContainerView.LayoutParams(200, 100).apply {
            isLayerItem = true
            layerFill = true
            layerZIndex = 0
        }
        nestedRoot.addView(bgSplit)

        val hudWrapper = AndroidFlexContainerView(context).apply {
            isLayered = false
        }
        hudWrapper.layoutParams = AndroidFlexContainerView.LayoutParams(200, 100).apply {
            isLayerItem = true
            layerFill = true
            layerZIndex = 10
        }
        val btnImpl = AndroidStyledButtonImpl()
        btnImpl.setBaseVisuals(
            com.nexustools.genericui.style.css.StyledVisualSpec(
                backgroundColor = RgbaColor(0, 0, 0, 0),
                borderWidthPx = 0f,
                backdropBlurPx = 8f,
                backdropFilter = com.nexustools.genericui.style.css.CssFilter.blur(
                    com.nexustools.genericui.style.css.CssLength.px(8)
                )
            )
        )
        val resolvedBtn = btnImpl.resolveCurrentVisuals()
        expect(resolvedBtn.backdropBlurPx).toEqual(8f)
        expect(resolvedBtn.backdropFilter).toBeNotNull()
        expect(btnImpl.nativeWidget.attributes.containsKey("backdropBlurPx")).toBe(true)
        expect(btnImpl.nativeWidget.attributes.containsKey("backdropFilter")).toBe(true)

        val btnView = btnImpl.ensureAndroidView(context) as AndroidStyledButtonView
        btnView.layoutParams = AndroidFlexContainerView.LayoutParams(200, 100)
        hudWrapper.addView(btnView)
        nestedRoot.addView(hudWrapper)

        nestedRoot.measure(wSpec, hSpec)
        nestedRoot.layout(0, 0, 200, 100)
        shadowOf(context.mainLooper).idle()

        val btnBmp = android.graphics.Bitmap.createBitmap(200, 100, android.graphics.Bitmap.Config.ARGB_8888)
        val btnCanvas = android.graphics.Canvas(btnBmp)
        nestedRoot.draw(btnCanvas)
        val btnSeam = btnBmp.getPixel(99, 50)
        expect(Color.blue(btnSeam) > 0).toBe(true)
        expect(Color.red(btnSeam) < 255).toBe(true)

        // Verify TextureView listener relay wraps and preserves existing SurfaceTextureListener
        expect(bgTextureView.surfaceTextureListener !== originalListener).toBe(true)
        val mockSt = android.graphics.SurfaceTexture(0)
        bgTextureView.surfaceTextureListener?.onSurfaceTextureUpdated(mockSt)
        expect(existingListenerCalls).toEqual(1)
        mockSt.release()

    }


    it("textInputConstructedWithActiveContextCreatesSingleEditTextWithMultilineState") {

        val input = AndroidTextInputImpl(multiline = true)
        shadowOf(context.mainLooper).idle()

        val host = input.nativeWidget.androidView as? FrameLayout
        expect(host).toBeNotNull(); if (host == null) throw AssertionError("Expected host to be non-null")
        expect(host.childCount).toEqual(1)
        val editText = host.getChildAt(0) as? android.widget.EditText
        expect(editText).toBeNotNull(); if (editText == null) throw AssertionError("Expected editText to be non-null")
        expect(editText.gravity).toEqual(Gravity.TOP or Gravity.START)
        expect(editText.minLines).toEqual(3)

    }


    it("styledTextFieldAndTextAreaRealizeWithVisualSpecsPillBorderStatesAndIgnoreBootstrapType") {

        val factory = AndroidNativeFactory(context)
        GenericUI.initialize(factory)

        val gradient = LinearGradient(
            angleDegrees = 90f,
            stops = listOf(
                GradientStop(RgbaColor(18, 28, 52, 230), 0f),
                GradientStop(RgbaColor(50, 80, 140, 230), 1f)
            )
        )
        val styledField = StyledTextField(placeholder = "Search...").apply {
            bootstrap.type = BootstrapType.DANGER
            style.backgroundImage = CssBackgroundImage.fromGradient(gradient)
            style.setBorder(width = CssLength.px(2f), style = CssBorderStyle.SOLID, color = RgbaColor(100, 180, 255, 255))
            bootstrap.borderRadius = BorderRadiusStyle.PILL
            style.color = RgbaColor(240, 245, 255, 255)
            style.setCustomProperty("--placeholder-color", CssCustomPropertyValue.Color(RgbaColor(150, 175, 210, 255)))
            style.fontFamily = CssFontFamily.generic(CssGenericFontFamily.MONOSPACE)
            style.fontSize = CssLength.px(16f)
            style.fontWeight = FontWeight.BOLD
            style.padding = com.nexustools.genericui.style.css.CssEdgeLengths.fromEdgeInsets(
                EdgeInsets(top = 6, right = 14, bottom = 6, left = 14)
            )
            style.backdropFilter = CssFilter.blur(CssLength.px(6))
        }
        val styledArea = StyledTextArea(placeholder = "Description...").apply {
            style.backgroundColor = RgbaColor(28, 32, 42, 255)
            style.setCustomProperty("--placeholder-color", CssCustomPropertyValue.Color(RgbaColor(135, 145, 165, 255)))
        }

        val host = Column().apply {
            addChild(styledField)
            addChild(styledArea)
        }
        val win = Window("Styled TextInput Android").apply { setContent(host) }
        win.show(factory)
        styledField.applyComputedStyle(
            (styledField.computedStyle ?: ComputedStyle.EMPTY).copy(
                hoverStyle = ComputedStyle(backgroundColor = RgbaColor(40, 60, 100, 255)),
                focusStyle = ComputedStyle(
                    borderColor = RgbaColor(255, 210, 80, 255),
                    focusRingColor = RgbaColor(255, 210, 80, 255),
                    focusRingWidth = CssLength.px(2f)
                ),
                disabledStyle = ComputedStyle(backgroundColor = RgbaColor(70, 70, 80, 255))
            )
        )
        shadowOf(context.mainLooper).idle()

        val fieldImpl = styledField.nativeImpl as? AndroidStyledTextInputImpl
        val areaImpl = styledArea.nativeImpl as? AndroidStyledTextInputImpl
        expect(fieldImpl).toBeNotNull(); if (fieldImpl == null) throw AssertionError("Expected fieldImpl to be non-null")
        expect(areaImpl).toBeNotNull(); if (areaImpl == null) throw AssertionError("Expected areaImpl to be non-null")
        expect(fieldImpl.nativeWidget.attributes["bootstrapTintColor"]).toBeNull()
        expect(fieldImpl.snapshotForStyledVisuals().type).toBeNull()

        val fieldHost = fieldImpl.nativeWidget.androidView as? FrameLayout
        expect(fieldHost).toBeNotNull(); if (fieldHost == null) throw AssertionError("Expected fieldHost to be non-null")
        val fieldEdit = fieldHost.getChildAt(0) as? EditText
        expect(fieldEdit).toBeNotNull(); if (fieldEdit == null) throw AssertionError("Expected fieldEdit to be non-null")
        expect(fieldEdit.currentTextColor).toEqual(RgbaColor(240, 245, 255, 255).toArgbInt())
        expect(fieldEdit.currentHintTextColor).toEqual(RgbaColor(150, 175, 210, 255).toArgbInt())
        expect(fieldImpl.nativeWidget.attributes.containsKey("backdropBlurPx")).toBe(true)
        expect(fieldImpl.nativeWidget.attributes["borderRadiusPx"]?.toFloatOrNull()).toEqual(999f)
        expect(fieldEdit.background).toBeNull()

        fieldImpl.setHoveredState(true)
        shadowOf(context.mainLooper).idle()
        expect(fieldImpl.resolveCurrentVisuals().backgroundColor).toEqual(RgbaColor(40, 60, 100, 255))
        fieldImpl.setHoveredState(false)

        fieldImpl.setFocusedState(true)
        shadowOf(context.mainLooper).idle()
        expect(fieldImpl.resolveCurrentVisuals().borderColor).toEqual(RgbaColor(255, 210, 80, 255))
        expect(fieldImpl.resolveCurrentVisuals().focusRingColor).toEqual(RgbaColor(255, 210, 80, 255))

        styledField.isEnabled = false
        shadowOf(context.mainLooper).idle()
        expect(fieldImpl.resolveCurrentVisuals().backgroundColor).toEqual(RgbaColor(70, 70, 80, 255))

        val areaHost = areaImpl.nativeWidget.androidView as? FrameLayout
        expect(areaHost).toBeNotNull(); if (areaHost == null) throw AssertionError("Expected areaHost to be non-null")
        val areaEdit = areaHost.getChildAt(0) as? EditText
        expect(areaEdit).toBeNotNull(); if (areaEdit == null) throw AssertionError("Expected areaEdit to be non-null")
        expect(areaEdit.gravity).toEqual(Gravity.TOP or Gravity.START)
        expect(areaEdit.minLines).toEqual(3)
        val areaBg = areaHost.background as? GradientDrawable
        expect(areaBg).toBeNotNull(); if (areaBg == null) throw AssertionError("Expected areaBg to be non-null")

        win.dispose()

    }


    it("labelTargetClickDelegatesAndroidFocusToTargetViews") {

        val controller = Robolectric.buildActivity(android.app.Activity::class.java).setup()
        val activity = controller.get()
        AndroidViewHandle.activeContext = activity
        val factory = AndroidNativeFactory(activity)
        GenericUI.initialize(factory)

        val styledField = StyledTextField(placeholder = "Email")
        val plainField = TextField(placeholder = "Notes")
        val checkBox = CheckBox("Agree")
        val styledBtn = StyledButton("Submit")

        val styledLabel = Label("Email", target = styledField)
        val plainLabel = Label("Notes", target = plainField)
        val checkLabel = Label("Agree", target = checkBox)
        val btnLabel = Label("Submit", target = styledBtn)

        val rootCol = Column().apply {
            addChild(styledLabel)
            addChild(styledField)
            addChild(plainLabel)
            addChild(plainField)
            addChild(checkLabel)
            addChild(checkBox)
            addChild(btnLabel)
            addChild(styledBtn)
        }
        val win = Window("Android Label Focus").apply { setContent(rootCol) }
        win.show(factory)
        val winAndroidView = (win.ensureNativeImpl() as AndroidBaseNativeImpl).ensureAndroidView(activity)
        expect(winAndroidView).toBeNotNull(); if (winAndroidView == null) throw AssertionError("Expected winAndroidView to be non-null")
        activity.setContentView(winAndroidView)
        shadowOf(activity.mainLooper).idle()

        val styledLabelView = (styledLabel.nativeImpl as AndroidTextImpl).nativeWidget.androidView as TextView
        val plainLabelView = (plainLabel.nativeImpl as AndroidTextImpl).nativeWidget.androidView as TextView
        val checkLabelView = (checkLabel.nativeImpl as AndroidTextImpl).nativeWidget.androidView as TextView
        val btnLabelView = (btnLabel.nativeImpl as AndroidTextImpl).nativeWidget.androidView as TextView

        val styledEditText = ((styledField.nativeImpl as AndroidStyledTextInputImpl).nativeWidget.androidView as FrameLayout).getChildAt(0) as EditText
        val plainEditText = ((plainField.nativeImpl as AndroidTextInputImpl).nativeWidget.androidView as FrameLayout).getChildAt(0) as EditText
        val checkBoxView = (checkBox.nativeImpl as AndroidCheckboxImpl).nativeWidget.androidView as View
        val btnView = (styledBtn.nativeImpl as AndroidStyledButtonImpl).nativeWidget.androidView as View

        expect(styledLabelView.isClickable).toBe(true)

        styledLabelView.performClick()
        shadowOf(activity.mainLooper).idle()
        expect(styledField.isFocused).toBe(true)
        expect(styledEditText.hasFocus()).toBe(true)

        plainLabelView.performClick()
        shadowOf(activity.mainLooper).idle()
        expect(plainField.isFocused).toBe(true)
        expect(plainEditText.hasFocus()).toBe(true)

        checkLabelView.performClick()
        shadowOf(activity.mainLooper).idle()
        expect(checkBox.isFocused).toBe(true)
        expect(checkBoxView.hasFocus()).toBe(true)

        btnLabelView.performClick()
        shadowOf(activity.mainLooper).idle()
        expect(styledBtn.isFocused).toBe(true)
        expect(btnView.hasFocus()).toBe(true)

        // Clearing target detaches focus delegation
        styledField.isFocused = false
        styledLabel.target = null
        styledLabelView.performClick()
        shadowOf(activity.mainLooper).idle()
        expect(styledField.isFocused).toBe(false)

        win.dispose()
        controller.pause().stop().destroy()

    }
    }
}

@JestSuite
val androidStyledContainerAndTextInputSuite: JestSuiteNode = MobileRobolectricJestSandbox.suite(
    name = "AndroidStyledContainerAndTextInputTest",
    providerClassName = AndroidStyledContainerAndTextInputTestProvider::class.java.name,
    sdk = 35
)
