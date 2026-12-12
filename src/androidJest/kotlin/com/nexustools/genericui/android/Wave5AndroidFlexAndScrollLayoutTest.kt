package com.nexustools.genericui.android

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.View.MeasureSpec
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.core.view.NestedScrollingParent
import com.nexustools.genericui.animation.Animator
import com.nexustools.genericui.component.layout.LayerAlignment
import com.nexustools.genericui.component.shell.Application
import com.nexustools.genericui.core.GenericUI
import com.nexustools.genericui.core.NativeFactory
import com.nexustools.genericui.enums.bootstrap.AlignItems
import com.nexustools.genericui.enums.bootstrap.AlignSelf
import com.nexustools.genericui.enums.bootstrap.FlexDirection
import com.nexustools.genericui.enums.bootstrap.FlexWrap
import com.nexustools.genericui.enums.bootstrap.JustifyContent
import com.nexustools.genericui.enums.bootstrap.OverflowBehavior
import com.nexustools.genericui.event.PointerDragManager
import com.nexustools.genericui.event.PopupMouseCaptureManager
import com.nexustools.genericui.style.css.CssFilter
import com.nexustools.genericui.style.css.CssLength
import com.nexustools.genericui.style.css.CssTransform
import com.nexustools.genericui.style.css.CssTransformOp
import com.nexustools.knode.jest.dsl.JestSuite
import com.nexustools.knode.jest.dsl.JestSuiteNode
import com.nexustools.knode.jest.dsl.expect
import com.nexustools.knode.jest.dsl.jestSuite
import com.nexustools.genericui.tests.android.AndroidHostTestKit

private class Wave5NestedScrollParent(context: Context) : FrameLayout(context), NestedScrollingParent {
    var preScrollConsumedX = 2
    var preScrollConsumedY = 3
    var nestedScrollConsumed = false

    override fun onStartNestedScroll(child: View, target: View, nestedScrollAxes: Int): Boolean = true

    override fun onNestedScrollAccepted(child: View, target: View, axes: Int) {}

    override fun onStopNestedScroll(target: View) {}

    override fun onNestedPreScroll(target: View, dx: Int, dy: Int, consumed: IntArray) {
        consumed[0] = preScrollConsumedX
        consumed[1] = preScrollConsumedY
    }

    override fun onNestedScroll(
        target: View,
        dxConsumed: Int,
        dyConsumed: Int,
        dxUnconsumed: Int,
        dyUnconsumed: Int
    ) {
        nestedScrollConsumed = true
    }

    override fun onNestedFling(target: View, velocityX: Float, velocityY: Float, consumed: Boolean): Boolean = false

    override fun onNestedPreFling(target: View, velocityX: Float, velocityY: Float): Boolean = false

    override fun getNestedScrollAxes(): Int = View.SCROLL_AXIS_VERTICAL or View.SCROLL_AXIS_HORIZONTAL
}

private class Wave5FixedLeafView(
    context: Context,
    private val desiredW: Int,
    private val desiredH: Int
) : View(context) {
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val wMode = MeasureSpec.getMode(widthMeasureSpec)
        val wSize = MeasureSpec.getSize(widthMeasureSpec)
        val hMode = MeasureSpec.getMode(heightMeasureSpec)
        val hSize = MeasureSpec.getSize(heightMeasureSpec)
        val w = when (wMode) {
            MeasureSpec.EXACTLY -> wSize
            MeasureSpec.AT_MOST -> minOf(desiredW, wSize)
            else -> desiredW
        }
        val h = when (hMode) {
            MeasureSpec.EXACTLY -> hSize
            MeasureSpec.AT_MOST -> minOf(desiredH, hSize)
            else -> desiredH
        }
        setMeasuredDimension(w, h)
    }
}

private class Wave5FlexHostActivity : GenericUiFragmentActivity() {
    override fun createFragment() = com.nexustools.genericui.component.fragment.Fragment()
}

@JestSuite
val wave5AndroidFlexAndScrollLayoutSuite: JestSuiteNode = jestSuite("Wave5AndroidFlexAndScrollLayoutTest") {
    lateinit var context: Context
    var savedActiveFactory: NativeFactory? = null

    fun cleanupStaticState() {
        Application.current?.dispose()
        GenericUI.activeFactory = savedActiveFactory
        AndroidActivityRegistry.clear()
        AndroidViewHandle.activeContext = null
        AndroidPreferenceStoreImpl.applicationContext = null
        AndroidFileBrowserDialogImpl.activeHostActivity = null
        AndroidFileBrowserDialogImpl.activeDialogInstance = null
        Animator.cancelAllAnimations()
        PopupMouseCaptureManager.clear()
        PointerDragManager.cancelActiveDrag()
    }

    beforeEach {
        savedActiveFactory = GenericUI.activeFactory
        cleanupStaticState()
        context = AndroidHostTestKit.application()
        AndroidViewHandle.activeContext = context
        AndroidPreferenceStoreImpl.applicationContext = context
    }

    afterEach {
        cleanupStaticState()
    }

    it("androidFlexContainerViewCoversScrollingOverscrollNestedScrollAndEdgeEffects") {
        val hostController = AndroidHostTestKit.buildActivity(Wave5FlexHostActivity::class.java).setup()
        try {
            val activity = hostController.get()
            val nestedParent = Wave5NestedScrollParent(activity)
            activity.setContentView(nestedParent)

            val flex = AndroidFlexContainerView(activity).apply {
                flexDirection = FlexDirection.COLUMN
                setOverflowPolicy(OverflowBehavior.SCROLL, OverflowBehavior.SCROLL)
                overScrollMode = View.OVER_SCROLL_ALWAYS
                backdropFilter = CssFilter(blur = CssLength.px(6))
                backdropBlurPx = 6f
                backdropCornerRadiusPx = 8f
                backdropOverlayDrawable = ColorDrawable(Color.argb(32, 255, 255, 255))
            }
            expect(flex.backdropFilter).toBeNotNull()
            expect(flex.backdropBlurPx).toBeCloseTo(6f, 2)
            expect(flex.backdropCornerRadiusPx).toBeCloseTo(8f, 2)
            expect(flex.backdropOverlayDrawable).toBeNotNull()

            flex.addView(Wave5FixedLeafView(activity, 400, 500), AndroidFlexContainerView.LayoutParams(400, 500))
            nestedParent.addView(flex, FrameLayout.LayoutParams(150, 150))
            nestedParent.measure(
                MeasureSpec.makeMeasureSpec(150, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(150, MeasureSpec.EXACTLY)
            )
            nestedParent.layout(0, 0, 150, 150)

            // Smooth scroll + abortAnimation + computeScroll
            flex.setScrollPosition(40, 60, smooth = true)
            flex.setScrollPosition(20, 30, smooth = true)
            flex.computeScroll()

            // Touch drag past edges to pull left/right/top/bottom EdgeEffects and draw them
            val t0 = SystemClock.uptimeMillis()
            val down = MotionEvent.obtain(t0, t0, MotionEvent.ACTION_DOWN, 75f, 75f, 0)
            val move1 = MotionEvent.obtain(t0, t0 + 20L, MotionEvent.ACTION_MOVE, 20f, 20f, 0)
            val movePullNeg = MotionEvent.obtain(t0, t0 + 40L, MotionEvent.ACTION_MOVE, 200f, 200f, 0)
            val movePullPos = MotionEvent.obtain(t0, t0 + 60L, MotionEvent.ACTION_MOVE, -400f, -400f, 0)
            val up = MotionEvent.obtain(t0, t0 + 80L, MotionEvent.ACTION_UP, -400f, -400f, 0)
            val hoverWheel = MotionEvent.obtain(t0, t0 + 90L, MotionEvent.ACTION_HOVER_MOVE, 50f, 50f, 0)

            flex.onInterceptTouchEvent(down)
            flex.onInterceptTouchEvent(move1)
            flex.onTouchEvent(down)
            flex.onTouchEvent(move1)
            flex.onTouchEvent(movePullNeg)
            flex.onTouchEvent(movePullPos)
            flex.onTouchEvent(up)
            flex.onTouchEvent(hoverWheel)

            // Intercept cancel cleanup
            val down2 = MotionEvent.obtain(t0 + 100L, t0 + 100L, MotionEvent.ACTION_DOWN, 50f, 50f, 0)
            val cancel2 = MotionEvent.obtain(t0 + 110L, t0 + 110L, MotionEvent.ACTION_CANCEL, 50f, 50f, 0)
            flex.onInterceptTouchEvent(down2)
            flex.onInterceptTouchEvent(cancel2)

            // Generic scroll wheel with nested pre-scroll parent
            val scrollWheel = MotionEvent.obtain(t0 + 120L, t0 + 120L, MotionEvent.ACTION_SCROLL, 50f, 50f, 0)
            flex.onGenericMotionEvent(scrollWheel)

            val bmp = Bitmap.createBitmap(150, 150, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)
            flex.draw(canvas)
            bmp.recycle()

            // Shrink content so clamping branch executes on re-measure
            flex.removeAllViews()
            flex.addView(Wave5FixedLeafView(activity, 50, 50), AndroidFlexContainerView.LayoutParams(50, 50))
            flex.measure(
                MeasureSpec.makeMeasureSpec(150, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(150, MeasureSpec.EXACTLY)
            )
            flex.layout(0, 0, 150, 150)

            down.recycle()
            move1.recycle()
            movePullNeg.recycle()
            movePullPos.recycle()
            up.recycle()
            hoverWheel.recycle()
            down2.recycle()
            cancel2.recycle()
            scrollWheel.recycle()
        } finally {
            hostController.pause().stop().destroy()
        }
    }

    it("androidFlexContainerViewCoversMeasureUnspecifiedJustifyGapsBaselineAndLayeredTransforms") {
        // Ratio container with fillWidth / fillHeight
        val ratioView = AndroidFlexContainerView(context).apply {
            isRatioContainer = true
            aspectRatio = 2f
            layoutParams = AndroidFlexContainerView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            ).apply {
                fillWidth = true
                fillHeight = true
            }
        }
        ratioView.addView(Wave5FixedLeafView(context, 40, 20))
        ratioView.measure(
            MeasureSpec.makeMeasureSpec(200, MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(100, MeasureSpec.EXACTLY)
        )
        expect(ratioView.measuredWidth).toEqual(200)
        expect(ratioView.measuredHeight).toEqual(100)

        // Column with UNSPECIFIED, weight, and JustifyContent.BETWEEN with fractional remainder (extraGap > 0f)
        val col = AndroidFlexContainerView(context).apply {
            flexDirection = FlexDirection.COLUMN
            alignItems = AlignItems.BASELINE
            justifyContent = JustifyContent.BETWEEN
            gapPx = 0
        }
        col.addView(
            Wave5FixedLeafView(context, 40, 20),
            AndroidFlexContainerView.LayoutParams(40, 20).apply { alignSelf = AlignSelf.BASELINE }
        )
        col.addView(
            Wave5FixedLeafView(context, 40, 20),
            AndroidFlexContainerView.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { weight = 1f }
        )
        col.addView(
            Wave5FixedLeafView(context, 40, 20),
            AndroidFlexContainerView.LayoutParams(40, 20)
        )
        col.measure(
            MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED),
            MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED)
        )
        col.measure(
            MeasureSpec.makeMeasureSpec(200, MeasureSpec.AT_MOST),
            MeasureSpec.makeMeasureSpec(203, MeasureSpec.EXACTLY)
        )
        col.layout(0, 0, 200, 203)

        // Row with UNSPECIFIED, WRAP, shrink, AlignSelf.START, JustifyContent.AROUND with remainder
        val row = AndroidFlexContainerView(context).apply {
            flexDirection = FlexDirection.ROW
            flexWrap = FlexWrap.WRAP
            justifyContent = JustifyContent.AROUND
        }
        row.addView(
            android.widget.TextView(context).apply { text = "WideShrinkCandidateLabelText" },
            AndroidFlexContainerView.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { alignSelf = AlignSelf.START }
        )
        row.addView(
            Wave5FixedLeafView(context, 60, 25),
            AndroidFlexContainerView.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { weight = 1f }
        )
        row.addView(
            Wave5FixedLeafView(context, 60, 25),
            AndroidFlexContainerView.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        )
        row.measure(
            MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED),
            MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED)
        )
        row.measure(
            MeasureSpec.makeMeasureSpec(101, MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(120, MeasureSpec.AT_MOST)
        )
        row.layout(0, 0, 101, 120)

        // Layered container with fillWidth / fillHeight / TOP_START / layerZIndex
        val layered = AndroidFlexContainerView(context).apply {
            isLayered = true
        }
        layered.addView(
            Wave5FixedLeafView(context, 30, 20),
            AndroidFlexContainerView.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                isLayerItem = true
                fillWidth = true
                fillHeight = true
                layerZIndex = 2
                layerAlignment = LayerAlignment.TOP_START
            }
        )
        layered.addView(
            Wave5FixedLeafView(context, 30, 20),
            AndroidFlexContainerView.LayoutParams(30, 20).apply {
                isLayerItem = true
                layerFloat = true
                layerAlignment = LayerAlignment.BOTTOM_START
            }
        )
        layered.measure(
            MeasureSpec.makeMeasureSpec(120, MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(90, MeasureSpec.EXACTLY)
        )
        layered.layout(0, 0, 120, 90)
        expect(layered.getChildAt(0).measuredWidth).toEqual(120)

        // stripLayeredAlignmentTranslate with 0% x or y offsets
        val topCenterTf = CssTransform(
            listOf(CssTransformOp.Translate(CssLength.percent(-50f), CssLength.px(0)))
        )
        val strippedTopCenter = AndroidFlexContainerView.stripLayeredAlignmentTranslate(
            tf = topCenterTf,
            layerFloat = true,
            layerAlignment = LayerAlignment.TOP_CENTER,
            layerLeftPercent = 50f,
            layerTopPercent = 0f
        )
        expect(strippedTopCenter.operations.isEmpty()).toBe(true)

        val centerStartTf = CssTransform(
            listOf(CssTransformOp.Translate(CssLength.px(0), CssLength.percent(-50f)))
        )
        val strippedCenterStart = AndroidFlexContainerView.stripLayeredAlignmentTranslate(
            tf = centerStartTf,
            layerFloat = true,
            layerAlignment = LayerAlignment.CENTER_START,
            layerLeftPercent = 0f,
            layerTopPercent = 50f
        )
        expect(strippedCenterStart.operations.isEmpty()).toBe(true)
    }

    it("androidScrollViewImplCoversOverflowPoliciesScrollToSmoothScrollMetricsAndScrollToBottom") {
        val hostController = AndroidHostTestKit.buildActivity(Wave5FlexHostActivity::class.java).setup()
        try {
            val activity = hostController.get()
            val svImpl = AndroidScrollViewImpl()
            val sv = svImpl.ensureAndroidView(activity) as androidx.core.widget.NestedScrollView
            val tallChild = AndroidContainerImpl().apply {
                nativeWidget.hasExplicitPreferredWidth = true
                nativeWidget.hasExplicitPreferredHeight = true
                nativeWidget.bounds = com.nexustools.genericui.geometry.Rect(0, 0, 320, 900)
            }
            svImpl.addChildNative(tallChild, -1)
            svImpl.ensureAndroidView(activity)
            activity.setContentView(sv)
            AndroidHostTestKit.idleMainLooper()

            sv.measure(
                MeasureSpec.makeMeasureSpec(200, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(300, MeasureSpec.EXACTLY)
            )
            sv.layout(0, 0, 200, 300)

            svImpl.syncOverflowPolicy(OverflowBehavior.AUTO, OverflowBehavior.AUTO)
            AndroidHostTestKit.idleMainLooper()

            svImpl.scrollTo(10, 80)
            svImpl.setScrollPosition(0, 120, smooth = true)
            svImpl.scrollToBottom()
            AndroidHostTestKit.idleMainLooper()

            expect(svImpl.getScrollX()).toBeGreaterThanOrEqual(0)
            expect(svImpl.getScrollY()).toBeGreaterThanOrEqual(0)
            expect(svImpl.getScrollWidth()).toBeGreaterThan(0)
            expect(svImpl.getScrollHeight()).toBeGreaterThan(0)

            // CLIP policy zeroes scroll
            svImpl.syncOverflowPolicy(OverflowBehavior.CLIP, OverflowBehavior.CLIP)
            AndroidHostTestKit.idleMainLooper()
            svImpl.setScrollPosition(50, 50, smooth = false)
            expect(svImpl.nativeWidget.scrollX).toEqual(0)
            expect(svImpl.nativeWidget.scrollY).toEqual(0)
            svImpl.scrollToBottom()

            svImpl.dispose()
        } finally {
            hostController.pause().stop().destroy()
        }
    }
}
