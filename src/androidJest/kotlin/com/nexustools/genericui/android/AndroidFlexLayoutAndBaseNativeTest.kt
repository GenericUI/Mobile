package com.nexustools.genericui.android

import android.app.Activity
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import android.view.View.MeasureSpec
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ScrollView
import android.widget.TextView
import com.nexustools.genericui.component.layout.LayerAlignment
import com.nexustools.genericui.component.shell.Application
import com.nexustools.genericui.core.GenericUI
import com.nexustools.genericui.core.NativeFactory
import com.nexustools.genericui.enums.bootstrap.AlignItems
import com.nexustools.genericui.enums.bootstrap.AlignSelf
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
import com.nexustools.genericui.event.KeyEvent
import com.nexustools.genericui.event.PointerEvent
import com.nexustools.genericui.event.WheelEvent
import com.nexustools.genericui.geometry.EdgeInsets
import com.nexustools.genericui.geometry.Rect
import com.nexustools.genericui.geometry.Size
import com.nexustools.genericui.style.bootstrap.ComponentBootstrap
import com.nexustools.genericui.style.color.RgbaColor
import com.nexustools.genericui.style.css.ComponentStyle
import com.nexustools.genericui.style.css.ComputedStyle
import com.nexustools.genericui.style.css.CssAspectRatio
import com.nexustools.genericui.style.css.CssCornerRadii
import com.nexustools.genericui.style.css.CssEdgeLengths
import com.nexustools.genericui.style.css.CssFontFamily
import com.nexustools.genericui.style.css.CssLength
import com.nexustools.genericui.style.css.CssProperty
import com.nexustools.genericui.style.css.CssTransform
import com.nexustools.genericui.style.css.CssTransformOp
import com.nexustools.genericui.style.css.CssTransitionProperty
import com.nexustools.genericui.style.css.StyledVisualSpec
import com.nexustools.genericui.style.policy.StyleEngineMode
import com.nexustools.genericui.style.transition.CssTimingFunction
import com.nexustools.genericui.style.transition.CssTransitionSpec
import com.nexustools.knode.jest.dsl.JestSuite
import com.nexustools.knode.jest.dsl.JestSuiteNode
import com.nexustools.knode.jest.dsl.expect
import com.nexustools.knode.jest.dsl.jestSuite
import com.nexustools.genericui.tests.android.AndroidHostTestKit

private class TestableFlexBaseNativeImpl(
    classPrefix: String = "",
    tagName: String = ""
) : AndroidBaseNativeImpl(
    viewClassName = "android.view.View",
    componentClassPrefix = classPrefix,
    initialTagName = tagName
) {
    fun exposeAllowsAesthetic(): Boolean = allowsSystemAestheticStyles()
    fun exposeAllowsTypography(): Boolean = allowsSystemTypographyStyles()
    fun exposeDefaultPadding(): EdgeInsets = resolveDefaultPaddingPx()
    fun exposeSpacingScale(scale: SpacingScale?): Int? = spacingScaleToPx(scale)
    fun exposeConsumePendingFocus(): Boolean = consumePendingFocusSync()
    fun exposeSync() = syncAndroidView()
}

@JestSuite
val androidFlexLayoutAndBaseNativeSuite: JestSuiteNode = jestSuite("AndroidFlexLayoutAndBaseNativeTest") {
    lateinit var context: Context
    var savedActiveFactory: NativeFactory? = null

    beforeEach {
        savedActiveFactory = GenericUI.activeFactory
        Application.current?.dispose()
        GenericUI.activeFactory = null
        context = AndroidHostTestKit.application()
        AndroidViewHandle.activeContext = context
        AndroidPreferenceStoreImpl.applicationContext = context
    }

    afterEach {
        Application.current?.dispose()
        GenericUI.activeFactory = savedActiveFactory
        AndroidViewHandle.activeContext = null
        AndroidPreferenceStoreImpl.applicationContext = null
    }

    it("flexContainerViewCoversLayoutParamsCompanionHelpersAndStripAlignmentTranslate") {
        val flex = AndroidFlexContainerView(context)
        // Setter idempotence and sanitization
        flex.gapPx = -10
        expect(flex.gapPx).toEqual(0)
        flex.gapPx = 12
        flex.gapPx = 12
        expect(flex.gapPx).toEqual(12)

        flex.aspectRatio = -2f
        expect(flex.aspectRatio).toEqual(0f)
        flex.aspectRatio = Float.NaN
        expect(flex.aspectRatio).toEqual(0f)
        flex.aspectRatio = 16f / 9f
        expect(flex.aspectRatio).toBeCloseTo(16f / 9f, 3)

        flex.flexDirection = FlexDirection.ROW
        flex.flexDirection = FlexDirection.ROW
        flex.flexWrap = FlexWrap.WRAP
        flex.flexWrap = FlexWrap.WRAP
        flex.alignItems = AlignItems.CENTER
        flex.alignItems = AlignItems.CENTER
        flex.justifyContent = JustifyContent.BETWEEN
        flex.justifyContent = JustifyContent.BETWEEN
        flex.isLayered = true
        flex.isRatioContainer = true
        flex.cssPosition = CssPosition.RELATIVE

        // Exercise generateDefaultLayoutParams & generateLayoutParams publicly via addView(...)
        val defaultChild = View(context)
        flex.addView(defaultChild)
        val addedDefaultLp = defaultChild.layoutParams as AndroidFlexContainerView.LayoutParams
        expect(addedDefaultLp.width).toEqual(ViewGroup.LayoutParams.WRAP_CONTENT)
        expect(addedDefaultLp.height).toEqual(ViewGroup.LayoutParams.WRAP_CONTENT)

        val marginChild = View(context)
        val srcMargin = ViewGroup.MarginLayoutParams(100, 50).apply { setMargins(1, 2, 3, 4) }
        flex.addView(marginChild, srcMargin)
        val addedMarginLp = marginChild.layoutParams as AndroidFlexContainerView.LayoutParams
        expect(addedMarginLp.width).toEqual(100)
        expect(addedMarginLp.leftMargin).toEqual(1)

        val generateDefaultMethod = AndroidFlexContainerView::class.java
            .getDeclaredMethod("generateDefaultLayoutParams")
            .apply { isAccessible = true }
        val generateParamsMethod = AndroidFlexContainerView::class.java
            .getDeclaredMethod("generateLayoutParams", ViewGroup.LayoutParams::class.java)
            .apply { isAccessible = true }

        val defLp = generateDefaultMethod.invoke(flex) as AndroidFlexContainerView.LayoutParams
        expect(defLp.width).toEqual(ViewGroup.LayoutParams.WRAP_CONTENT)
        expect(defLp.height).toEqual(ViewGroup.LayoutParams.WRAP_CONTENT)

        val fromNull = generateParamsMethod.invoke(flex, null) as AndroidFlexContainerView.LayoutParams
        expect(fromNull.width).toEqual(ViewGroup.LayoutParams.WRAP_CONTENT)

        val fullLp = AndroidFlexContainerView.LayoutParams(120, 60).apply {
            weight = 2f
            fillWidth = true
            fillHeight = true
            alignSelf = AlignSelf.END
            widthPercent = 50f
            heightPercent = 25f
            isLayerItem = true
            layerFill = false
            layerFloat = true
            layerAlignment = LayerAlignment.BOTTOM_END
            layerOffsetXPx = 5
            layerOffsetYPx = 6
            layerLeftPercent = 40f
            layerTopPercent = 60f
            layerRightPx = 8
            layerBottomPx = 9
            layerZIndex = 4
            layerPassThrough = true
            cssPointerEventsNone = true
            cssPosition = CssPosition.ABSOLUTE
            cssTop = CssLength.px(10)
            cssRight = CssLength.px(11)
            cssBottom = CssLength.px(12)
            cssLeft = CssLength.px(13)
            cssTransform = CssTransform(listOf(CssTransformOp.Scale(1.2f, 1.2f)))
        }
        val copiedLp = generateParamsMethod.invoke(flex, fullLp) as AndroidFlexContainerView.LayoutParams
        expect(AndroidFlexContainerView.layoutParamsEqual(copiedLp, fullLp)).toBe(true)
        expect(AndroidFlexContainerView.layoutParamsEqual(ViewGroup.LayoutParams(10, 10), fullLp)).toBe(false)
        copiedLp.layerZIndex = 99
        expect(AndroidFlexContainerView.layoutParamsEqual(copiedLp, fullLp)).toBe(false)

        // Test stripLayeredAlignmentTranslate across all alignments
        val extraScale = CssTransformOp.Scale(1.5f, 1.5f)
        val centerTf = CssTransform(
            listOf(
                CssTransformOp.Translate(CssLength.percent(-50f), CssLength.percent(-50f)),
                extraScale
            )
        )
        val strippedCenter = AndroidFlexContainerView.stripLayeredAlignmentTranslate(
            tf = centerTf,
            layerFloat = true,
            layerAlignment = LayerAlignment.CENTER,
            layerLeftPercent = 50f,
            layerTopPercent = 50f
        )
        expect(strippedCenter.operations.size).toEqual(1)
        expect(strippedCenter.operations[0]).toEqual(extraScale)

        val endTf = CssTransform(
            listOf(CssTransformOp.Translate(CssLength.percent(-100f), CssLength.percent(-100f)))
        )
        val strippedEnd = AndroidFlexContainerView.stripLayeredAlignmentTranslate(
            tf = endTf,
            layerFloat = true,
            layerAlignment = LayerAlignment.BOTTOM_END,
            layerLeftPercent = 100f,
            layerTopPercent = 100f
        )
        expect(strippedEnd.operations.isEmpty()).toBe(true)

        // Non-float and TOP_START preserve transform
        expect(
            AndroidFlexContainerView.stripLayeredAlignmentTranslate(
                tf = centerTf,
                layerFloat = false,
                layerAlignment = LayerAlignment.CENTER,
                layerLeftPercent = 50f,
                layerTopPercent = 50f
            )
        ).toEqual(centerTf)
        expect(
            AndroidFlexContainerView.stripLayeredAlignmentTranslate(
                tf = centerTf,
                layerFloat = true,
                layerAlignment = LayerAlignment.TOP_START,
                layerLeftPercent = 10f,
                layerTopPercent = 10f
            )
        ).toEqual(centerTf)
    }

    it("flexContainerViewMeasuresAndLaysOutColumnRowWrappedLayeredAndOutOfFlowEdges") {
        // 1. Empty column & row & layered containers
        val emptyCol = AndroidFlexContainerView(context).apply { setPadding(6, 4, 6, 4) }
        emptyCol.measure(MeasureSpec.makeMeasureSpec(100, MeasureSpec.AT_MOST), MeasureSpec.makeMeasureSpec(100, MeasureSpec.AT_MOST))
        emptyCol.layout(0, 0, emptyCol.measuredWidth, emptyCol.measuredHeight)
        expect(emptyCol.measuredWidth).toEqual(12)
        expect(emptyCol.measuredHeight).toEqual(8)

        val emptyRow = AndroidFlexContainerView(context).apply {
            flexDirection = FlexDirection.ROW
            setPadding(5, 5, 5, 5)
        }
        emptyRow.measure(MeasureSpec.makeMeasureSpec(100, MeasureSpec.AT_MOST), MeasureSpec.makeMeasureSpec(100, MeasureSpec.AT_MOST))
        emptyRow.layout(0, 0, emptyRow.measuredWidth, emptyRow.measuredHeight)
        expect(emptyRow.measuredWidth).toEqual(10)

        val emptyLayered = AndroidFlexContainerView(context).apply {
            isLayered = true
            setPadding(3, 7, 3, 7)
        }
        emptyLayered.measure(MeasureSpec.makeMeasureSpec(100, MeasureSpec.AT_MOST), MeasureSpec.makeMeasureSpec(100, MeasureSpec.AT_MOST))
        expect(emptyLayered.measuredWidth).toEqual(6)
        expect(emptyLayered.measuredHeight).toEqual(14)

        // 2. Column with GONE child, ScrollView weighted child, and all AlignSelf modes
        val col = AndroidFlexContainerView(context).apply {
            flexDirection = FlexDirection.COLUMN
            alignItems = AlignItems.START
            gapPx = 4
        }
        val goneChild = View(context).apply {
            visibility = View.GONE
            layoutParams = AndroidFlexContainerView.LayoutParams(200, 200)
        }
        val startChild = View(context).apply {
            layoutParams = AndroidFlexContainerView.LayoutParams(50, 20).apply { alignSelf = AlignSelf.START }
        }
        val centerChild = View(context).apply {
            layoutParams = AndroidFlexContainerView.LayoutParams(50, 20).apply { alignSelf = AlignSelf.CENTER }
        }
        val endChild = View(context).apply {
            layoutParams = AndroidFlexContainerView.LayoutParams(50, 20).apply { alignSelf = AlignSelf.END }
        }
        val stretchChild = View(context).apply {
            layoutParams = AndroidFlexContainerView.LayoutParams(50, 20).apply { alignSelf = AlignSelf.STRETCH }
        }
        val scrollWeighted = ScrollView(context).apply {
            layoutParams = AndroidFlexContainerView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { weight = 1f }
        }
        col.addView(goneChild)
        col.addView(startChild)
        col.addView(centerChild)
        col.addView(endChild)
        col.addView(stretchChild)
        col.addView(scrollWeighted)
        col.measure(MeasureSpec.makeMeasureSpec(200, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(300, MeasureSpec.EXACTLY))
        col.layout(0, 0, 200, 300)
        expect(startChild.left).toEqual(0)
        expect(centerChild.left).toEqual(75)
        expect(endChild.right).toEqual(200)
        expect(stretchChild.width).toEqual(200)
        expect(scrollWeighted.height).toBeGreaterThan(150)

        // 3. Single row with JustifyContent.AROUND/EVENLY/BETWEEN and AlignSelf.BASELINE/END/CENTER/STRETCH
        val row = AndroidFlexContainerView(context).apply {
            flexDirection = FlexDirection.ROW
            gapPx = 8
            alignItems = AlignItems.CENTER
        }
        val r1 = View(context).apply {
            layoutParams = AndroidFlexContainerView.LayoutParams(40, 20).apply { alignSelf = AlignSelf.BASELINE }
        }
        val r2 = View(context).apply {
            layoutParams = AndroidFlexContainerView.LayoutParams(40, 20).apply { alignSelf = AlignSelf.END }
        }
        val r3 = View(context).apply {
            layoutParams = AndroidFlexContainerView.LayoutParams(40, 20).apply {
                alignSelf = AlignSelf.STRETCH
                fillHeight = true
                height = ViewGroup.LayoutParams.MATCH_PARENT
            }
        }
        val rWeighted = View(context).apply {
            layoutParams = AndroidFlexContainerView.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                30
            ).apply { weight = 1f }
        }
        row.addView(r1)
        row.addView(r2)
        row.addView(r3)
        row.addView(rWeighted)
        for (jc in JustifyContent.entries) {
            row.justifyContent = jc
            row.measure(MeasureSpec.makeMeasureSpec(300, MeasureSpec.AT_MOST), MeasureSpec.makeMeasureSpec(100, MeasureSpec.EXACTLY))
            row.layout(0, 0, row.measuredWidth, row.measuredHeight)
        }
        expect(r3.height).toEqual(100)
        expect(rWeighted.width).toBeGreaterThan(0)

        // 4. Wrapped row with UNSPECIFIED width & all alignments
        val wrapRow = AndroidFlexContainerView(context).apply {
            flexDirection = FlexDirection.ROW
            flexWrap = FlexWrap.WRAP
            gapPx = 6
            setPadding(4, 4, 4, 4)
        }
        repeat(5) {
            wrapRow.addView(View(context).apply {
                layoutParams = AndroidFlexContainerView.LayoutParams(70, 24)
            })
        }
        for (jc in listOf(JustifyContent.START, JustifyContent.CENTER, JustifyContent.END)) {
            for (ai in listOf(AlignItems.START, AlignItems.CENTER, AlignItems.END)) {
                wrapRow.justifyContent = jc
                wrapRow.alignItems = ai
                wrapRow.measure(MeasureSpec.makeMeasureSpec(160, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(300, MeasureSpec.AT_MOST))
                wrapRow.layout(0, 0, wrapRow.measuredWidth, wrapRow.measuredHeight)
            }
        }
        wrapRow.measure(MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED), MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED))
        expect(wrapRow.measuredWidth).toBeGreaterThan(300)

        // 5. Out-of-flow ABSOLUTE and FIXED children inside nested non-block -> windowRootHost
        val rootHost = AndroidFlexContainerView(context).apply {
            isWindowRootHost = true
        }
        val innerFlow = AndroidFlexContainerView(context).apply {
            layoutParams = AndroidFlexContainerView.LayoutParams(200, 150)
        }
        val stretchedAbs = View(context).apply {
            layoutParams = AndroidFlexContainerView.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                cssPosition = CssPosition.ABSOLUTE
                cssLeft = CssLength.px(10)
                cssRight = CssLength.px(20)
                cssTop = CssLength.px(15)
                cssBottom = CssLength.px(25)
            }
        }
        val fixedPercent = View(context).apply {
            layoutParams = AndroidFlexContainerView.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                cssPosition = CssPosition.FIXED
                widthPercent = 50f
                heightPercent = 20f
                cssRight = CssLength.px(5)
                cssBottom = CssLength.px(5)
            }
        }
        innerFlow.addView(stretchedAbs)
        innerFlow.addView(fixedPercent)
        rootHost.addView(innerFlow)
        rootHost.measure(MeasureSpec.makeMeasureSpec(400, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(300, MeasureSpec.EXACTLY))
        rootHost.layout(0, 0, 400, 300)
        expect(stretchedAbs.width).toEqual(370)
        expect(stretchedAbs.height).toEqual(260)
        expect(fixedPercent.width).toEqual(200)
        expect(fixedPercent.height).toEqual(60)

        // 6. Layered container across all LayerAlignment values + AT_MOST auto sizing
        val layered = AndroidFlexContainerView(context).apply {
            isLayered = true
            setPadding(4, 4, 4, 4)
        }
        for (alignment in LayerAlignment.entries) {
            layered.addView(View(context).apply {
                layoutParams = AndroidFlexContainerView.LayoutParams(20, 10).apply {
                    isLayerItem = true
                    layerFloat = true
                    layerAlignment = alignment
                    layerOffsetXPx = 2
                    layerOffsetYPx = 1
                }
            })
        }
        layered.measure(MeasureSpec.makeMeasureSpec(200, MeasureSpec.AT_MOST), MeasureSpec.makeMeasureSpec(200, MeasureSpec.AT_MOST))
        layered.layout(0, 0, 200, 200)
        expect(layered.childCount).toEqual(LayerAlignment.entries.size)
    }

    it("flexContainerViewCoversEdgeEffectsTouchFlingDragWheelAndDetach") {
        val host = FrameLayout(context)
        val flex = AndroidFlexContainerView(context).apply {
            setOverflowPolicy(OverflowBehavior.AUTO, OverflowBehavior.AUTO)
            overScrollMode = View.OVER_SCROLL_ALWAYS
        }
        val hugeChild = View(context).apply {
            layoutParams = AndroidFlexContainerView.LayoutParams(600, 600)
        }
        flex.addView(hugeChild)
        host.addView(flex, FrameLayout.LayoutParams(200, 200))
        host.measure(MeasureSpec.makeMeasureSpec(200, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(200, MeasureSpec.EXACTLY))
        host.layout(0, 0, 200, 200)

        // HIDDEN allows programmatic scroll while disabling user scroll
        flex.setOverflowPolicy(OverflowBehavior.HIDDEN, OverflowBehavior.HIDDEN)
        expect(flex.canUserScrollX()).toBe(false)
        expect(flex.canUserScrollY()).toBe(false)
        flex.setScrollPosition(50, 60, smooth = false)
        expect(flex.computeHorizontalScrollOffset()).toEqual(50)
        expect(flex.computeVerticalScrollOffset()).toEqual(60)

        flex.setOverflowPolicy(OverflowBehavior.SCROLL, OverflowBehavior.SCROLL)
        expect(flex.canScrollHorizontally(-1)).toBe(true)
        expect(flex.canScrollHorizontally(1)).toBe(true)
        expect(flex.canScrollVertically(-1)).toBe(true)
        expect(flex.canScrollVertically(1)).toBe(true)

        // Pull edge effects past bounds in all 4 directions and draw
        val t0 = SystemClock.uptimeMillis()
        val down = MotionEvent.obtain(t0, t0, MotionEvent.ACTION_DOWN, 100f, 100f, 0)
        flex.onInterceptTouchEvent(down)
        flex.onTouchEvent(down)
        // Drag right/down past 0,0 -> triggers negative unconsumed pull on left/top edge effects
        flex.setScrollPosition(0, 0, smooth = false)
        val moveNeg = MotionEvent.obtain(t0, t0 + 16, MotionEvent.ACTION_MOVE, 180f, 180f, 0)
        flex.onInterceptTouchEvent(moveNeg)
        flex.onTouchEvent(moveNeg)
        // Drag left/up past maxScroll -> triggers positive unconsumed pull on right/bottom edge effects
        flex.setScrollPosition(400, 400, smooth = false)
        val movePos = MotionEvent.obtain(t0, t0 + 32, MotionEvent.ACTION_MOVE, 20f, 20f, 0)
        flex.onTouchEvent(movePos)
        val up = MotionEvent.obtain(t0, t0 + 48, MotionEvent.ACTION_UP, 10f, 10f, 0)
        flex.onTouchEvent(up)
        down.recycle()
        moveNeg.recycle()
        movePos.recycle()
        up.recycle()

        val bmp = Bitmap.createBitmap(200, 200, Bitmap.Config.ARGB_8888)
        flex.draw(Canvas(bmp))
        flex.computeScroll()
        bmp.recycle()

        // Mouse wheel horizontal & vertical scroll (from mid-scroll offset so +dx/+dy are consumed)
        flex.setScrollPosition(100, 100, smooth = false)
        val wheelProps = arrayOf(MotionEvent.PointerProperties().apply { id = 0 })
        val wheelCoords = arrayOf(
            MotionEvent.PointerCoords().apply {
                x = 50f
                y = 50f
                setAxisValue(MotionEvent.AXIS_VSCROLL, -1f)
                setAxisValue(MotionEvent.AXIS_HSCROLL, 1f)
            }
        )
        val wheelEv = MotionEvent.obtain(
            t0,
            t0 + 64,
            MotionEvent.ACTION_SCROLL,
            1,
            wheelProps,
            wheelCoords,
            0,
            0,
            1f,
            1f,
            0,
            0,
            InputDevice.SOURCE_MOUSE,
            0
        )
        expect(flex.onGenericMotionEvent(wheelEv)).toBe(true)
        wheelEv.recycle()

        // cssPointerEventsNone blocks dispatchTouchEvent
        flex.cssPointerEventsNone = true
        val blockedEv = MotionEvent.obtain(t0, t0 + 80, MotionEvent.ACTION_DOWN, 10f, 10f, 0)
        expect(flex.dispatchTouchEvent(blockedEv)).toBe(false)
        blockedEv.recycle()
        flex.cssPointerEventsNone = false

        host.removeView(flex)
    }

    it("baseNativeImplCoversStyleEngineSubtreeSanitizationBootstrapStylesAndFocus") {
        val parent = TestableFlexBaseNativeImpl(classPrefix = "vstack")
        parent.setAttribute("data-style-engine", "custom")
        val child = TestableFlexBaseNativeImpl(classPrefix = "panel")
        parent.nativeWidget.addChild(child.nativeWidget)

        expect(parent.resolveExplicitStyleEngineMode()).toEqual(StyleEngineMode.CUSTOM)
        expect(child.resolveExplicitStyleEngineMode()).toEqual(StyleEngineMode.INHERIT)
        expect(child.isInCustomStyleEngineSubtree()).toBe(true)
        expect(child.exposeAllowsAesthetic()).toBe(true)
        expect(child.exposeAllowsTypography()).toBe(true)

        // Spacing scale helper
        expect(child.exposeSpacingScale(SpacingScale.ZERO)).toEqual(0)
        expect(child.exposeSpacingScale(SpacingScale.ONE)).toEqual(4)
        expect(child.exposeSpacingScale(SpacingScale.TWO)).toEqual(8)
        expect(child.exposeSpacingScale(SpacingScale.THREE)).toEqual(16)
        expect(child.exposeSpacingScale(SpacingScale.FOUR)).toEqual(24)
        expect(child.exposeSpacingScale(SpacingScale.FIVE)).toEqual(48)
        expect(child.exposeSpacingScale(SpacingScale.AUTO)).toBeNull()

        // Card / Toast default paddings
        val card = TestableFlexBaseNativeImpl(classPrefix = "card")
        expect(card.exposeDefaultPadding().left).toBeGreaterThan(0)
        val toast = TestableFlexBaseNativeImpl(classPrefix = "toast")
        expect(toast.exposeDefaultPadding().left).toBeGreaterThan(0)

        // Bootstrap width/height/opacity/visibility/shadow/margin/padding
        val bs = ComponentBootstrap().apply {
            type = BootstrapType.PRIMARY
            width = BootstrapWidth.W_50
            height = BootstrapHeight.H_75
            opacity = BootstrapOpacity.OPACITY_50
            visibility = BootstrapVisibility.INVISIBLE
            shadow = ShadowElevation.LARGE
            margin = SpacingScale.TWO
            padding = SpacingScale.THREE
            position = PositionMode.ABSOLUTE
            flexGrow = BootstrapFlexGrow.GROW_1
            pointerEvents = BootstrapPointerEvents.NONE
        }
        child.applyComponentBootstrap(bs)
        expect(child.nativeWidget.attributes["layoutWidth"]).toEqual("50%")
        expect(child.nativeWidget.attributes["layoutHeight"]).toEqual("75%")
        expect(child.nativeWidget.attributes["visibility"]).toEqual("INVISIBLE")
        expect(child.nativeWidget.attributes["elevation"]).toEqual("12.0")
        expect(child.resolveEffectiveCssPosition()).toEqual(CssPosition.ABSOLUTE)
        expect(child.getPaddingScale()).toEqual(SpacingScale.THREE)

        // Switching parent to native strips aesthetic/typography attributes on child
        parent.setAttribute("data-style-engine", "native")
        child.onStyleEngineModeChanged()
        expect(child.isInCustomStyleEngineSubtree()).toBe(false)
        expect(child.exposeAllowsAesthetic()).toBe(false)

        // sanitizeIncomingStyledVisuals strips semantic bootstrap colors for non-bootstrap-colored controls
        val plain = TestableFlexBaseNativeImpl(classPrefix = "plain-box")
        plain.applyComponentBootstrap(ComponentBootstrap().apply {
            type = BootstrapType.DANGER
            outline = true
        })
        val bgColor = com.nexustools.genericui.style.color.BootstrapColorPalette.resolveColor(
            BootstrapType.DANGER,
            AndroidViewHandle.isDarkTheme()
        )
        val sanitized = plain.sanitizeIncomingStyledVisuals(
            StyledVisualSpec(
                textColor = bgColor,
                borderColor = bgColor,
                borderWidthPx = 1f
            )
        )
        expect(sanitized.textColor).toBeNull()
        expect(sanitized.borderColor).toBeNull()

        // ComponentStyle & ComputedStyle application
        val styled = AndroidStyledContainerImpl()
        styled.applyComponentStyle(
            ComponentStyle().apply {
                backgroundColor = RgbaColor(10, 20, 30, 255)
                color = RgbaColor(220, 230, 240, 255)
                borderColor = RgbaColor(40, 50, 60, 255)
                borderWidth = CssEdgeLengths.all(CssLength.px(2f))
                borderRadius = CssCornerRadii.px(8f)
                fontFamily = CssFontFamily.named("SansSerif")
                fontSize = CssLength.px(16f)
                lineHeight = CssLength.px(20f)
                letterSpacing = CssLength.px(1f)
                flexDirection = FlexDirection.ROW
                flexWrap = FlexWrap.WRAP
                alignItems = AlignItems.CENTER
                justifyContent = JustifyContent.AROUND
                gap = CssLength.px(10f)
                width = CssLength.px(180f)
                height = CssLength.px(90f)
                padding = CssEdgeLengths.all(CssLength.px(6f))
                margin = CssEdgeLengths.all(CssLength.px(4f))
                aspectRatio = CssAspectRatio(16f, 9f)
                flexGrow = 2f
                flexShrink = 0.5f
                flexBasis = CssLength.px(100f)
                visibility = CssVisibility.VISIBLE
            }
        )
        expect(styled.nativeWidget.attributes["aspectRatio"]).toEqual("16.0 / 9.0")
        expect(styled.nativeWidget.attributes["flexBasis"]).toEqual("100.0px")
        expect(styled.getMargin().left).toEqual(4)
        expect(styled.getPadding().left).toEqual(6)

        styled.applyComputedStyle(
            ComputedStyle(
                opacity = 0.75f,
                display = CssDisplay.NONE,
                pointerEvents = CssPointerEvents.NONE,
                zIndex = 7,
                width = CssLength.percent(100f),
                height = CssLength.AUTO,
                aspectRatio = CssAspectRatio.AUTO
            )
        )
        expect(styled.isVisible()).toBe(false)
        // baseComponentStyle.width = 180px takes precedence over baseComputedStyle.width in syncAndroidView()
        expect(styled.nativeWidget.fillMaxWidth).toBe(false)
        expect(styled.nativeWidget.layerZIndex).toEqual(7)

        val percentStyled = AndroidStyledContainerImpl()
        percentStyled.applyComputedStyle(
            ComputedStyle(
                display = CssDisplay.NONE,
                zIndex = 9,
                width = CssLength.percent(100f),
                height = CssLength.AUTO
            )
        )
        expect(percentStyled.isVisible()).toBe(false)
        expect(percentStyled.nativeWidget.fillMaxWidth).toBe(true)
        expect(percentStyled.nativeWidget.layerZIndex).toEqual(9)
        percentStyled.dispose()

        // Focusable / focused state & pendingFocusSync
        val detachedFocus = TestableFlexBaseNativeImpl()
        detachedFocus.nativeWidget.androidView = null
        detachedFocus.setFocusedState(true)
        expect(detachedFocus.exposeConsumePendingFocus()).toBe(true)

        val focusHost = FrameLayout(context)
        val focusTarget = child.ensureAndroidView(context)!!
        focusHost.addView(focusTarget, FrameLayout.LayoutParams(100, 40))
        child.setFocusable(false)
        expect(child.isFocusable()).toBe(false)
        expect(focusTarget.isFocusable).toBe(false)
        child.setFocusable(true)
        expect(child.isFocusable()).toBe(true)
        child.setFocusedState(true)
        AndroidHostTestKit.idleLooper(context.mainLooper)
        expect(child.isFocusedState()).toBe(true)
        child.setFocusedState(false)
        expect(child.isFocusedState()).toBe(false)

        // Tooltip, bounds, class ops
        child.setTooltipText("Help tip")
        expect(child.getTooltipText()).toEqual("Help tip")
        child.setClass("alpha beta")
        child.addClass("gamma")
        child.removeClass("alpha")
        expect(child.hasClass("beta gamma")).toBe(true)
        expect(child.getClass()).toEqual("beta gamma")

        parent.dispose()
        child.dispose()
        card.dispose()
        toast.dispose()
        plain.dispose()
        styled.dispose()
        detachedFocus.dispose()
    }

    it("baseNativeImplCoversPointerHoverLayoutSizeClickContextMenuAndTransitions") {
        val container = AndroidContainerImpl()
        val view = container.ensureAndroidView(context)!!
        val actController = AndroidHostTestKit.buildActivity(Activity::class.java).setup()
        try {
        val host = FrameLayout(actController.get())
        host.addView(view, FrameLayout.LayoutParams(240, 120))
        actController.get().setContentView(host)

        var clicks = 0
        var doubleClicks = 0
        var pointerDowns = 0
        var pointerMoves = 0
        var pointerUps = 0
        var pointerEnters = 0
        var pointerLeaves = 0
        var contextMenus = 0
        var wheels = 0
        var keyDowns = 0
        var keyUps = 0
        val layoutSizes = mutableListOf<Pair<Int, Int>>()

        container.setOnClick { clicks++ }
        container.setOnDoubleClick { doubleClicks++ }
        container.setOnPointerDown { pointerDowns++ }
        container.setOnPointerMove { pointerMoves++ }
        container.setOnPointerUp { pointerUps++ }
        container.setOnPointerEnter { pointerEnters++ }
        container.setOnPointerLeave { pointerLeaves++ }
        container.setOnContextMenu { contextMenus++ }
        container.setOnWheel { wheels++ }
        container.setOnKeyDown { keyDowns++ }
        container.setOnKeyUp { keyUps++ }
        container.setOnLayoutSizeChanged { w, h -> layoutSizes.add(w to h) }

        host.measure(MeasureSpec.makeMeasureSpec(240, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(120, MeasureSpec.EXACTLY))
        host.layout(0, 0, 240, 120)
        AndroidHostTestKit.idleLooper(context.mainLooper)
        expect(layoutSizes.isNotEmpty()).toBe(true)
        expect(container.getBounds().width).toEqual(240)

        val t0 = SystemClock.uptimeMillis()
        val down = MotionEvent.obtain(t0, t0, MotionEvent.ACTION_DOWN, 20f, 20f, 0)
        val moveLong = MotionEvent.obtain(t0, t0 + 600L, MotionEvent.ACTION_MOVE, 21f, 21f, 0)
        val up = MotionEvent.obtain(t0, t0 + 620L, MotionEvent.ACTION_UP, 21f, 21f, 0)
        val cancel = MotionEvent.obtain(t0, t0 + 640L, MotionEvent.ACTION_CANCEL, 21f, 21f, 0)
        view.dispatchTouchEvent(down)
        view.dispatchTouchEvent(moveLong)
        view.dispatchTouchEvent(up)
        view.dispatchTouchEvent(cancel)
        down.recycle()
        moveLong.recycle()
        up.recycle()
        cancel.recycle()

        expect(pointerDowns).toEqual(1)
        expect(pointerMoves).toEqual(1)
        expect(pointerUps).toEqual(1)
        expect(contextMenus).toBeGreaterThanOrEqual(1)

        val hoverEnter = MotionEvent.obtain(t0, t0 + 700L, MotionEvent.ACTION_HOVER_ENTER, 10f, 10f, 0)
        val hoverExit = MotionEvent.obtain(t0, t0 + 716L, MotionEvent.ACTION_HOVER_EXIT, 10f, 10f, 0)
        view.dispatchGenericMotionEvent(hoverEnter)
        view.dispatchGenericMotionEvent(hoverExit)
        hoverEnter.recycle()
        hoverExit.recycle()
        container.dispatchPointerEnter(PointerEvent(1f, 2f))
        container.dispatchPointerLeave(PointerEvent(1f, 2f))
        expect(pointerEnters).toBeGreaterThanOrEqual(2)
        expect(pointerLeaves).toBeGreaterThanOrEqual(2)

        expect(container.performClick()).toBe(true)
        container.dispatchClick()
        expect(clicks).toEqual(2)
        expect(container.performLongPress(5f, 6f)).toBe(true)
        container.dispatchContextMenu(PointerEvent(7f, 8f, button = 2))

        container.setEnabled(false)
        container.dispatchClick()
        expect(clicks).toEqual(2)
        container.setEnabled(true)

        // Transitions: 0ms immediate, scale-only, invalid specs, replacement cancellation
        var zeroDone = false
        expect(
            container.runNativeTransition(
                property = "opacity",
                fromValue = "0.2",
                toValue = "0.8",
                spec = CssTransitionSpec(CssTransitionProperty.Property(CssProperty.OPACITY), CssLength.ms(0f), CssTimingFunction.LINEAR),
                onComplete = { zeroDone = true }
            )
        ).toBe(true)
        expect(zeroDone).toBe(true)
        expect(view.alpha).toBeCloseTo(0.8f, 2)

        var scaleDone = false
        expect(
            container.runNativeTransition(
                property = "scale",
                fromValue = "1.0",
                toValue = "1.5",
                spec = CssTransitionSpec(CssTransitionProperty.Property(CssProperty.TRANSFORM), CssLength.ms(80f), CssTimingFunction.EASE),
                onComplete = { scaleDone = true }
            )
        ).toBe(true)
        AndroidHostTestKit.idleLooperFor(context.mainLooper, 150L)
        expect(scaleDone).toBe(true)
        expect(view.scaleX).toBeCloseTo(1.5f, 2)

        expect(
            container.runNativeTransition(
                property = "opacity",
                fromValue = null,
                toValue = "not-a-float",
                spec = CssTransitionSpec(CssTransitionProperty.Property(CssProperty.OPACITY), CssLength.ms(50f), CssTimingFunction.LINEAR),
                onComplete = {}
            )
        ).toBe(false)
        expect(
            container.runNativeTransition(
                property = "transform",
                fromValue = null,
                toValue = "skew(10deg)",
                spec = CssTransitionSpec(CssTransitionProperty.Property(CssProperty.TRANSFORM), CssLength.ms(50f), CssTimingFunction.LINEAR),
                onComplete = {}
            )
        ).toBe(false)
        expect(
            container.runNativeTransition(
                property = "background-color",
                fromValue = null,
                toValue = "#ff0000",
                spec = CssTransitionSpec(CssTransitionProperty.Property(CssProperty.BACKGROUND_COLOR), CssLength.ms(50f), CssTimingFunction.LINEAR),
                onComplete = {}
            )
        ).toBe(false)

        container.setOnLayoutSizeChanged(null)
        container.dispose()
        } finally {
            actController.pause().stop().destroy()
        }
    }
}
