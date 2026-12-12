package com.nexustools.genericui.android

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.os.Bundle
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import android.view.View.MeasureSpec
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.TextView
import com.nexustools.genericui.animation.Animator
import com.nexustools.genericui.component.action.Button
import com.nexustools.genericui.component.fragment.Fragment
import com.nexustools.genericui.component.fragment.FragmentBundle
import com.nexustools.genericui.component.fragment.helper.FragmentHostFragment
import com.nexustools.genericui.component.layout.LayerAlignment
import com.nexustools.genericui.component.layout.VStack
import com.nexustools.genericui.component.navigation.BottomNavigationBar
import com.nexustools.genericui.component.navigation.Navbar
import com.nexustools.genericui.component.shell.Application
import com.nexustools.genericui.core.GenericUI
import com.nexustools.genericui.core.NativeFactory
import com.nexustools.genericui.enums.bootstrap.AlignItems
import com.nexustools.genericui.enums.bootstrap.BootstrapHeight
import com.nexustools.genericui.enums.bootstrap.BootstrapOpacity
import com.nexustools.genericui.enums.bootstrap.BootstrapType
import com.nexustools.genericui.enums.bootstrap.BootstrapVisibility
import com.nexustools.genericui.enums.bootstrap.BootstrapWidth
import com.nexustools.genericui.enums.bootstrap.FlexDirection
import com.nexustools.genericui.enums.bootstrap.FlexWrap
import com.nexustools.genericui.enums.bootstrap.FontWeight
import com.nexustools.genericui.enums.bootstrap.JustifyContent
import com.nexustools.genericui.enums.bootstrap.OverflowBehavior
import com.nexustools.genericui.enums.bootstrap.ShadowElevation
import com.nexustools.genericui.enums.bootstrap.SpacingScale
import com.nexustools.genericui.enums.bootstrap.TextAlignment
import com.nexustools.genericui.enums.bootstrap.TextOverflow
import com.nexustools.genericui.enums.bootstrap.TextTransform
import com.nexustools.genericui.enums.css.CssDisplay
import com.nexustools.genericui.enums.css.CssFontStyle
import com.nexustools.genericui.enums.css.CssPosition
import com.nexustools.genericui.enums.css.CssTextDecoration
import com.nexustools.genericui.enums.css.CssWhiteSpace
import com.nexustools.genericui.enums.window.DisplayCutoutMode
import com.nexustools.genericui.event.PointerDragManager
import com.nexustools.genericui.event.PointerEvent
import com.nexustools.genericui.event.PopupMouseCaptureManager
import com.nexustools.genericui.style.bootstrap.ComponentBootstrap
import com.nexustools.genericui.style.color.RgbaColor
import com.nexustools.genericui.style.css.ComponentStyle
import com.nexustools.genericui.style.css.ComputedStyle
import com.nexustools.genericui.style.css.CssCornerRadii
import com.nexustools.genericui.style.css.CssEdgeLengths
import com.nexustools.genericui.style.css.CssFontFamily
import com.nexustools.genericui.style.css.CssLength
import com.nexustools.genericui.style.css.CssProperty
import com.nexustools.genericui.style.css.CssTransform
import com.nexustools.genericui.style.css.CssTransformOp
import com.nexustools.genericui.style.css.CssTransitionProperty
import com.nexustools.genericui.style.theme.ThemeConfig
import com.nexustools.genericui.style.transition.CssTimingFunction
import com.nexustools.genericui.style.transition.CssTransitionSpec
import com.nexustools.genericui.window.TitleBar
import com.nexustools.genericui.window.WindowPresentationMode
import com.nexustools.knode.jest.dsl.JestSuite
import com.nexustools.knode.jest.dsl.JestSuiteNode
import com.nexustools.knode.jest.dsl.expect
import com.nexustools.knode.jest.dsl.jestSuite
import com.nexustools.genericui.tests.android.AndroidHostTestKit

private class CovCoreActivity : GenericUiFragmentActivity() {
    var rootFragment: CovCoreFragment? = null

    override fun createFragment(): Fragment = CovCoreFragment().also { rootFragment = it }
}

private class CovCoreFragment : Fragment() {
    var handleBack: Boolean = false
    val nav = Navbar(brandTitle = "CovBrand")
    val bottomNav = BottomNavigationBar().apply {
        addItem("home", "Home")
        addItem("settings", "Settings")
        selectedItemId = "home"
    }

    override fun onCreate(savedState: FragmentBundle?) {
        pageTitle = "CovPage"
        setTitleBar(TitleBar(showWindowTitle = true))
        setNavBar(nav)
        setBottomNavigationBar(bottomNav)
        addChild(VStack())
    }

    override fun onBackPressed(): Boolean = handleBack
}

private class CovTestableBaseImpl(
    prefix: String = "",
    tagName: String = ""
) : AndroidBaseNativeImpl("android.view.View", prefix, initialTagName = tagName) {
    fun exposeAllowsBackdropBlur(): Boolean = allowsBackdropBlur()
}

@JestSuite
val androidCoreFlexTextAndActivityCoverageSuite: JestSuiteNode = jestSuite("AndroidCoreFlexTextAndActivityCoverageTest") {
    lateinit var context: Context
    var savedFactory: NativeFactory? = null

    beforeEach {
        savedFactory = GenericUI.activeFactory
        Animator.cancelAllAnimations()
        PopupMouseCaptureManager.clear()
        PointerDragManager.cancelActiveDrag(PointerEvent())
        Application.current?.dispose()
        GenericUI.activeFactory = null
        GenericUI.defaultThemeConfig = ThemeConfig.DEFAULT
        AndroidActivityRegistry.clear()
        AndroidFileBrowserDialogImpl.activeHostActivity = null
        AndroidFileBrowserDialogImpl.activeDialogInstance = null
        context = AndroidHostTestKit.application()
        AndroidViewHandle.activeContext = context
        AndroidPreferenceStoreImpl.applicationContext = context
    }

    afterEach {
        Animator.cancelAllAnimations()
        PopupMouseCaptureManager.clear()
        PointerDragManager.cancelActiveDrag(PointerEvent())
        Application.current?.dispose()
        GenericUI.activeFactory = savedFactory
        GenericUI.defaultThemeConfig = ThemeConfig.DEFAULT
        AndroidActivityRegistry.clear()
        AndroidFileBrowserDialogImpl.activeHostActivity = null
        AndroidFileBrowserDialogImpl.activeDialogInstance = null
        AndroidViewHandle.activeContext = null
        AndroidPreferenceStoreImpl.applicationContext = null
    }

    it("androidTextImplCoversHeadingsBadgesDecorationsTransformsAndCustomSurfaces") {
        // Headings h1..h6 via tagName, classPrefix, and data-heading-level
        for (lvl in 1..6) {
            val hTag = AndroidTextImpl(tagName = "h$lvl")
            hTag.setText("Heading $lvl")
            AndroidHostTestKit.idleLooper(context.mainLooper)
            expect(hTag.getText()).toEqual("Heading $lvl")
            hTag.dispose()

            val hPrefix = AndroidTextImpl(tagName = "span", classPrefix = "h$lvl")
            hPrefix.setText("Prefix $lvl")
            AndroidHostTestKit.idleLooper(context.mainLooper)
            hPrefix.dispose()
        }

        // Badge styling with custom colors, borders, padding, font size
        val badge = AndroidTextImpl(tagName = "span", classPrefix = "badge").apply {
            setAttribute("data-heading-level", "2")
            applyComponentBootstrap(
                ComponentBootstrap().apply {
                    type = BootstrapType.DANGER
                    textTransform = TextTransform.CAPITALIZE
                    textOverflow = TextOverflow.ELLIPSIS
                }
            )
            setText("hello world")
            AndroidHostTestKit.idleLooper(context.mainLooper)
            expect(getText()).toEqual("Hello World")
        }
        val badgeTv = badge.nativeWidget.androidView as TextView
        expect(badgeTv.text.toString()).toEqual("Hello World")

        val styledBadge = AndroidTextImpl(tagName = "span", classPrefix = "badge").apply {
            applyComponentStyle(
                ComponentStyle().apply {
                    backgroundColor = RgbaColor(10, 20, 30, 255)
                    color = RgbaColor(240, 240, 240, 255)
                    borderColor = RgbaColor(200, 100, 50, 255)
                    borderWidth = CssEdgeLengths.all(CssLength.px(2f))
                    borderRadius = CssCornerRadii.px(8f)
                    fontSize = CssLength.px(13f)
                }
            )
            setText("Custom Badge")
        }
        AndroidHostTestKit.idleLooper(context.mainLooper)
        expect(styledBadge.getMaxLines()).toBeNull()
        styledBadge.dispose()
        badge.dispose()

        // Normal text: maxLines, WRAP vs ELLIPSIS, UNDERLINE, LINE_THROUGH, letterSpacing, custom surface, alignments
        val textImpl = AndroidTextImpl(tagName = "p").apply {
            setMaxLines(2)
            expect(getMaxLines()).toEqual(2)
            applyComponentStyle(
                ComponentStyle().apply {
                    whiteSpace = CssWhiteSpace.NOWRAP
                    textOverflow = TextOverflow.WRAP
                    textDecoration = CssTextDecoration.UNDERLINE
                    fontStyle = CssFontStyle.ITALIC
                    fontFamily = CssFontFamily.named("sans-serif")
                    fontSize = CssLength.px(16f)
                    letterSpacing = CssLength.px(1.6f)
                    textAlign = TextAlignment.CENTER
                    backgroundColor = RgbaColor(250, 250, 250, 255)
                    borderColor = RgbaColor(120, 120, 120, 255)
                    borderWidth = CssEdgeLengths.all(CssLength.px(1f))
                    borderRadius = CssCornerRadii.px(4f)
                    padding = CssEdgeLengths(
                        top = CssLength.px(4f),
                        right = CssLength.px(8f),
                        bottom = CssLength.px(4f),
                        left = CssLength.px(8f)
                    )
                }
            )
            setText("Underlined Centered")
        }
        AndroidHostTestKit.idleLooper(context.mainLooper)
        val tv = textImpl.nativeWidget.androidView as TextView
        expect((tv.paintFlags and Paint.UNDERLINE_TEXT_FLAG) != 0).toBe(true)

        textImpl.setMaxLines(null)
        textImpl.applyComponentBootstrap(
            ComponentBootstrap().apply {
                textColorType = BootstrapType.INFO
                fontWeight = FontWeight.SEMIBOLD
            }
        )
        textImpl.applyComponentStyle(
            ComponentStyle().apply {
                textDecoration = CssTextDecoration.LINE_THROUGH
                textOverflow = TextOverflow.ELLIPSIS
                textAlign = TextAlignment.END
            }
        )
        AndroidHostTestKit.idleLooper(context.mainLooper)
        expect((tv.paintFlags and Paint.STRIKE_THRU_TEXT_FLAG) != 0).toBe(true)

        // Also cover computed style fallback and without custom surface
        val plain = AndroidTextImpl(tagName = "span").apply {
            applyComponentBootstrap(
                ComponentBootstrap().apply {
                    textColorType = BootstrapType.WARNING
                }
            )
            applyComputedStyle(
                ComputedStyle(
                    textAlign = TextAlignment.CENTER,
                    textTransform = TextTransform.CAPITALIZE,
                    textOverflow = TextOverflow.ELLIPSIS
                )
            )
            setText("computed text")
        }
        AndroidHostTestKit.idleLooper(context.mainLooper)
        expect(plain.getText()).toEqual("Computed Text")
        plain.dispose()
        textImpl.dispose()
    }

    it("androidBaseNativeImplCoversTransitionsDragCaptureStyleEngineAndBootstrapVariants") {
        val controller = AndroidHostTestKit.buildActivity(CovCoreActivity::class.java).setup()
        val activity = controller.get()
        try {
            val base = CovTestableBaseImpl(prefix = "btn")
            expect(base.exposeAllowsBackdropBlur()).toBe(false)
            val styledContainer = AndroidStyledContainerImpl()
            val styledComp = AndroidStyledComponentImpl()
            val styledBtn = AndroidStyledButtonImpl()
            val styledInput = AndroidStyledTextInputImpl()
            expect(styledContainer.nativeWidget).toBeNotNull()
            styledContainer.dispose()
            styledComp.dispose()
            styledBtn.dispose()
            styledInput.dispose()

            val view = base.ensureAndroidView(activity)!!
            val host = FrameLayout(activity)
            host.addView(view, FrameLayout.LayoutParams(200, 100))
            activity.setContentView(host)
            host.measure(MeasureSpec.makeMeasureSpec(200, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(100, MeasureSpec.EXACTLY))
            host.layout(0, 0, 200, 100)
            AndroidHostTestKit.idleLooper(activity.mainLooper)

            // Style engine toggling: custom -> apply surface -> native restores saved background
            base.setAttribute("data-style-engine", "custom")
            base.applyComponentStyle(
                ComponentStyle().apply {
                    backgroundColor = RgbaColor(40, 80, 120, 255)
                    borderColor = RgbaColor(10, 20, 30, 255)
                    borderWidth = CssEdgeLengths.all(CssLength.px(2f))
                    borderRadius = CssCornerRadii.px(6f)
                    textAlign = TextAlignment.JUSTIFY
                    display = CssDisplay.NONE
                }
            )
            AndroidHostTestKit.idleLooper(activity.mainLooper)
            base.setVisible(true)
            base.setAttribute("data-style-engine", "native")
            AndroidHostTestKit.idleLooper(activity.mainLooper)

            // Aspect ratio attribute formats (colon, slash, percent) + bootstrap variants
            base.setAttribute("data-bs-aspect-ratio", "16:9")
            AndroidHostTestKit.idleLooper(activity.mainLooper)
            base.setAttribute("data-bs-aspect-ratio", "4/3")
            AndroidHostTestKit.idleLooper(activity.mainLooper)
            base.setAttribute("data-bs-aspect-ratio", "56.25%")
            AndroidHostTestKit.idleLooper(activity.mainLooper)
            base.applyComponentBootstrap(
                ComponentBootstrap().apply {
                    width = BootstrapWidth.W_AUTO
                    height = BootstrapHeight.H_100
                    opacity = BootstrapOpacity.OPACITY_25
                    visibility = BootstrapVisibility.VISIBLE
                    shadow = ShadowElevation.LARGE
                }
            )
            AndroidHostTestKit.idleLooper(activity.mainLooper)
            base.applyComponentBootstrap(
                ComponentBootstrap().apply {
                    width = BootstrapWidth.W_25
                    height = BootstrapHeight.H_AUTO
                    opacity = BootstrapOpacity.OPACITY_75
                    visibility = BootstrapVisibility.INVISIBLE
                    shadow = ShadowElevation.DEFAULT
                }
            )
            AndroidHostTestKit.idleLooper(activity.mainLooper)
            base.applyComponentBootstrap(
                ComponentBootstrap().apply {
                    opacity = BootstrapOpacity.OPACITY_0
                    visibility = BootstrapVisibility.VISIBLE
                }
            )
            AndroidHostTestKit.idleLooper(activity.mainLooper)
            base.applyComponentBootstrap(
                ComponentBootstrap().apply {
                    opacity = BootstrapOpacity.OPACITY_100
                }
            )
            AndroidHostTestKit.idleLooper(activity.mainLooper)

            // Immediate transform transition (0ms) + interrupting in-flight transform & opacity transitions
            var immediateDone = false
            expect(
                base.runNativeTransition(
                    property = "transform",
                    fromValue = null,
                    toValue = "translate(12px, 8px) scale(1.25) rotate(30deg)",
                    spec = CssTransitionSpec(CssTransitionProperty.Property(CssProperty.TRANSFORM), CssLength.ms(0f), CssTimingFunction.LINEAR),
                    onComplete = { immediateDone = true }
                )
            ).toBe(true)
            AndroidHostTestKit.idleLooper(activity.mainLooper)
            expect(immediateDone).toBe(true)

            var t1Done = false
            var t2Done = false
            base.runNativeTransition(
                property = "transform",
                fromValue = "translate(0px, 0px)",
                toValue = "translate(40px, 0px)",
                spec = CssTransitionSpec(CssTransitionProperty.Property(CssProperty.TRANSFORM), CssLength.ms(200f), CssTimingFunction.EASE_IN_OUT),
                onComplete = { t1Done = true }
            )
            // Second transition cancels first immediately via cancelHook
            base.runNativeTransition(
                property = "transform",
                fromValue = null,
                toValue = "translate(80px, 10px)",
                spec = CssTransitionSpec(CssTransitionProperty.Property(CssProperty.TRANSFORM), CssLength.ms(100f), CssTimingFunction.LINEAR),
                onComplete = { t2Done = true }
            )
            AndroidHostTestKit.idleLooperFor(activity.mainLooper, 250L)
            expect(t1Done).toBe(true)
            expect(t2Done).toBe(true)

            // Opacity transition cancelled via applyOpacityInternal
            var opCancelled = false
            base.runNativeTransition(
                property = "opacity",
                fromValue = "0.1",
                toValue = "0.9",
                spec = CssTransitionSpec(CssTransitionProperty.Property(CssProperty.OPACITY), CssLength.ms(300f), CssTimingFunction.LINEAR),
                onComplete = { opCancelled = true }
            )
            base.applyOpacityInternal(0.4f)
            AndroidHostTestKit.idleLooper(activity.mainLooper)
            expect(opCancelled).toBe(true)

            // Touch + PointerDragManager ownership + ACTION_UP long press + PopupMouseCaptureManager
            var contextCount = 0
            base.setOnContextMenu { contextCount++ }
            base.setOnPointerDown {
                PointerDragManager.startDrag(
                    target = Button("drag"),
                    initialEvent = it,
                    onDragMove = {},
                    onDragEnd = { _, _ -> }
                )
            }
            AndroidHostTestKit.idleLooper(activity.mainLooper)

            val t0 = SystemClock.uptimeMillis()
            val d1 = MotionEvent.obtain(t0, t0, MotionEvent.ACTION_DOWN, 10f, 10f, 0)
            val m1 = MotionEvent.obtain(t0, t0 + 16L, MotionEvent.ACTION_MOVE, 20f, 20f, 0)
            val c1 = MotionEvent.obtain(t0, t0 + 32L, MotionEvent.ACTION_CANCEL, 20f, 20f, 0)
            view.dispatchTouchEvent(d1)
            view.dispatchTouchEvent(m1)
            view.dispatchTouchEvent(c1)
            d1.recycle(); m1.recycle(); c1.recycle()

            // ACTION_DOWN -> ACTION_UP with drag completing on up
            val d2 = MotionEvent.obtain(t0, t0 + 100L, MotionEvent.ACTION_DOWN, 10f, 10f, 0)
            val u2 = MotionEvent.obtain(t0, t0 + 120L, MotionEvent.ACTION_UP, 15f, 15f, 0)
            view.dispatchTouchEvent(d2)
            view.dispatchTouchEvent(u2)
            d2.recycle(); u2.recycle()

            // ACTION_UP long press without move (held >= 500ms within slop)
            base.setOnPointerDown(null)
            val d3 = MotionEvent.obtain(t0, t0 + 200L, MotionEvent.ACTION_DOWN, 10f, 10f, 0)
            val u3 = MotionEvent.obtain(t0, t0 + 800L, MotionEvent.ACTION_UP, 11f, 11f, 0)
            view.dispatchTouchEvent(d3)
            view.dispatchTouchEvent(u3)
            d3.recycle(); u3.recycle()
            expect(contextCount).toBeGreaterThanOrEqual(1)

            // PopupMouseCaptureManager interception
            var popupDismissed = false
            val popupComp = VStack()
            PopupMouseCaptureManager.registerPopup(popupComp, hitTester = { _, _, _ -> false }) {
                popupDismissed = true
            }
            val d4 = MotionEvent.obtain(t0, t0 + 900L, MotionEvent.ACTION_DOWN, 5f, 5f, 0)
            val u4 = MotionEvent.obtain(t0, t0 + 910L, MotionEvent.ACTION_UP, 5f, 5f, 0)
            view.dispatchTouchEvent(d4)
            view.dispatchTouchEvent(u4)
            d4.recycle(); u4.recycle()
            expect(popupDismissed).toBe(true)

            // Dispose while a transition is still in-flight cancels it cleanly
            var disposeCompleted = false
            base.runNativeTransition(
                property = "opacity",
                fromValue = "1.0",
                toValue = "0.2",
                spec = CssTransitionSpec(CssTransitionProperty.Property(CssProperty.OPACITY), CssLength.ms(500f), CssTimingFunction.LINEAR),
                onComplete = { disposeCompleted = true }
            )
            base.dispose()
            AndroidHostTestKit.idleLooper(activity.mainLooper)
            expect(disposeCompleted).toBe(true)
        } finally {
            controller.pause().stop().destroy()
        }
    }

    it("androidFlexContainerViewCoversLayeredMeasurePlacementOutOfFlowEdgeEffectsAndTransforms") {
        val layered = AndroidFlexContainerView(context).apply {
            isLayered = true
            cssPosition = CssPosition.RELATIVE
        }

        // Fill child + floating children covering alignment modes and percent offsets
        val fillChild = View(context).apply {
            layoutParams = AndroidFlexContainerView.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                isLayerItem = true
                layerFill = true
                layerZIndex = 2
            }
        }
        val pctChild = View(context).apply {
            layoutParams = AndroidFlexContainerView.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                widthPercent = 50f
                heightPercent = 40f
                layerFloat = true
                layerLeftPercent = 50f
                layerTopPercent = 50f
                layerAlignment = LayerAlignment.CENTER
                cssTransform = CssTransform(
                    listOf(
                        CssTransformOp.Translate(CssLength.percent(-50f), CssLength.percent(-50f)),
                        CssTransformOp.Rotate(CssLength.deg(15f)),
                        CssTransformOp.Scale(1.1f, 1.1f)
                    )
                )
            }
        }
        val edgePinnedChild = View(context).apply {
            layoutParams = AndroidFlexContainerView.LayoutParams(30, 20).apply {
                layerFloat = true
                layerLeftPercent = 100f
                layerTopPercent = 100f
                layerAlignment = LayerAlignment.BOTTOM_END
            }
        }
        val absChild = View(context).apply {
            layoutParams = AndroidFlexContainerView.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                cssPosition = CssPosition.ABSOLUTE
                cssLeft = CssLength.px(10f)
                cssRight = CssLength.px(10f)
                cssTop = CssLength.px(8f)
                cssBottom = CssLength.px(8f)
                fillWidth = true
                fillHeight = true
            }
        }
        layered.addView(fillChild)
        layered.addView(pctChild)
        layered.addView(edgePinnedChild)
        layered.addView(absChild)

        // First measure AT_MOST / UNSPECIFIED so fillChildren probe path runs
        layered.measure(MeasureSpec.makeMeasureSpec(300, MeasureSpec.AT_MOST), MeasureSpec.makeMeasureSpec(200, MeasureSpec.AT_MOST))
        layered.measure(MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED), MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED))
        // Then measure EXACTLY and layout
        layered.measure(MeasureSpec.makeMeasureSpec(300, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(200, MeasureSpec.EXACTLY))
        layered.layout(0, 0, 300, 200)

        expect(fillChild.width).toEqual(300)
        expect(fillChild.height).toEqual(200)
        expect(pctChild.width).toEqual(150)
        expect(pctChild.height).toEqual(80)

        // Test wrapped row & single row & column with justifyContent EVENLY/AROUND/BETWEEN
        val row = AndroidFlexContainerView(context).apply {
            flexDirection = FlexDirection.ROW
            flexWrap = FlexWrap.WRAP
            justifyContent = JustifyContent.END
            alignItems = AlignItems.CENTER
            gapPx = 4
        }
        repeat(4) {
            row.addView(View(context), AndroidFlexContainerView.LayoutParams(100, 30))
        }
        row.measure(MeasureSpec.makeMeasureSpec(220, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(200, MeasureSpec.EXACTLY))
        row.layout(0, 0, 220, 200)

        // Test scrollable flex container overscroll edge effects + draw + generic motion scroll
        val scroller = AndroidFlexContainerView(context).apply {
            flexDirection = FlexDirection.COLUMN
            setOverflowPolicy(OverflowBehavior.SCROLL, OverflowBehavior.SCROLL)
            gapPx = 8
        }
        scroller.addView(View(context), AndroidFlexContainerView.LayoutParams(500, 500))
        scroller.measure(MeasureSpec.makeMeasureSpec(150, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(150, MeasureSpec.EXACTLY))
        scroller.layout(0, 0, 150, 150)

        val t0 = SystemClock.uptimeMillis()
        val down = MotionEvent.obtain(t0, t0, MotionEvent.ACTION_DOWN, 75f, 75f, 0)
        // Drag far down+right (negative delta -> pull left/top edge effects)
        val move1 = MotionEvent.obtain(t0, t0 + 16L, MotionEvent.ACTION_MOVE, 140f, 140f, 0)
        // Drag far up+left past max scroll -> pull right/bottom edge effects
        val move2 = MotionEvent.obtain(t0, t0 + 32L, MotionEvent.ACTION_MOVE, -600f, -600f, 0)
        val up = MotionEvent.obtain(t0, t0 + 48L, MotionEvent.ACTION_UP, -600f, -600f, 0)
        scroller.onInterceptTouchEvent(down)
        scroller.onTouchEvent(down)
        scroller.onTouchEvent(move1)
        scroller.onTouchEvent(move2)
        scroller.onTouchEvent(up)
        down.recycle(); move1.recycle(); move2.recycle(); up.recycle()

        val wheelScroll = MotionEvent.obtain(
            t0,
            t0 + 64L,
            MotionEvent.ACTION_SCROLL,
            50f,
            50f,
            0
        )
        wheelScroll.source = InputDevice.SOURCE_CLASS_POINTER
        scroller.onGenericMotionEvent(wheelScroll)
        wheelScroll.recycle()

        val bmp = Bitmap.createBitmap(150, 150, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        scroller.draw(canvas)
        bmp.recycle()
    }

    it("genericUiFragmentActivityCoversPipMultiWindowBackPressNewIntentConfigAndDragCleanup") {
        val controller = AndroidHostTestKit.buildActivity(CovCoreActivity::class.java).setup()
        val activity = controller.get()
        try {
            AndroidHostTestKit.idleLooper(activity.mainLooper)
            val frag = activity.rootFragment!!

            // BottomNavigationBar selection callback
            val bn = activity.bottomNavigationView!!
            val secondMenuItem = bn.menu.getItem(1)
            bn.selectedItemId = secondMenuItem.itemId
            AndroidHostTestKit.idleLooper(activity.mainLooper)

            // Navbar with items vs without items
            frag.nav.addChild(Button("Item1"))
            activity.syncFragmentChrome(frag)
            AndroidHostTestKit.idleLooper(activity.mainLooper)

            // Picture-in-Picture & Multi-Window mode transitions + CutoutMode branches
            frag.setFullscreen(true, DisplayCutoutMode.SHORT_EDGES)
            val cfg = Configuration(activity.resources.configuration).apply {
                orientation = Configuration.ORIENTATION_LANDSCAPE
            }
            activity.onPictureInPictureModeChanged(true, cfg)
            expect(frag.presentationMode).toEqual(WindowPresentationMode.COMPACT_FLOATING)
            expect(activity.ignoreSystemBarInsets()).toBe(true)
            activity.onPictureInPictureModeChanged(false, cfg)

            frag.setFullscreen(true, DisplayCutoutMode.NEVER)
            activity.syncFragmentChrome(frag)
            frag.setFullscreen(false, DisplayCutoutMode.DEFAULT)
            activity.onMultiWindowModeChanged(true, cfg)
            activity.onConfigurationChanged(cfg)
            AndroidHostTestKit.idleLooper(activity.mainLooper)

            // onNewIntent & onSaveInstanceState
            val newIntent = Intent(activity, CovCoreActivity::class.java).apply {
                putExtra("extraKey", "extraVal")
            }
            controller.newIntent(newIntent)
            expect(activity.intent).toBe(newIntent)
            val saved = Bundle()
            controller.saveInstanceState(saved)

            // Back press: unhandled -> handled
            frag.handleBack = false
            @Suppress("DEPRECATION")
            activity.onBackPressed()
            frag.handleBack = true
            @Suppress("DEPRECATION")
            activity.onBackPressed()

            // Global PointerDragManager up & cancel via Activity.dispatchTouchEvent
            PointerDragManager.startDrag(
                target = Button("winDrag"),
                initialEvent = PointerEvent(),
                onDragMove = {},
                onDragEnd = { _, _ -> }
            )
            val t0 = SystemClock.uptimeMillis()
            val upEv = MotionEvent.obtain(t0, t0, MotionEvent.ACTION_UP, 25f, 25f, 0)
            activity.dispatchTouchEvent(upEv)
            upEv.recycle()
            expect(PointerDragManager.isDragging).toBe(false)

            PointerDragManager.startDrag(
                target = Button("winDrag2"),
                initialEvent = PointerEvent(),
                onDragMove = {},
                onDragEnd = { _, _ -> }
            )
            val cancelEv = MotionEvent.obtain(t0, t0 + 16L, MotionEvent.ACTION_CANCEL, 25f, 25f, 0)
            activity.dispatchTouchEvent(cancelEv)
            cancelEv.recycle()
            expect(PointerDragManager.isDragging).toBe(false)

            // FragmentHostFragment softInputMode & activeFragment switch
            val hostFrag = FragmentHostFragment(appTitle = "HostCov")
            val childA = Fragment().apply { pageTitle = "A"; addChild(VStack()) }
            val childB = Fragment().apply { pageTitle = "B"; addChild(VStack()) }
            hostFrag.setRootFragment(childA)
            activity.attachHostedFragment(hostFrag)
            hostFrag.pushFragment(childB)
            AndroidHostTestKit.idleLooper(activity.mainLooper)
            expect(activity.hostedFragment).toBe(hostFrag)
        } finally {
            controller.pause().stop().destroy()
        }
    }
}
