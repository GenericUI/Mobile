package com.nexustools.genericui.android

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import android.view.View.MeasureSpec
import android.view.ViewGroup
import android.widget.Button
import android.widget.FrameLayout
import android.widget.OverScroller
import android.widget.TextView
import androidx.core.view.NestedScrollingParent
import com.nexustools.genericui.animation.Animator
import com.nexustools.genericui.component.layout.LayerAlignment
import com.nexustools.genericui.component.shell.Application
import com.nexustools.genericui.core.GenericUI
import com.nexustools.genericui.core.NativeFactory
import com.nexustools.genericui.enums.bootstrap.AlignSelf
import com.nexustools.genericui.enums.bootstrap.FlexDirection
import com.nexustools.genericui.enums.bootstrap.FlexWrap
import com.nexustools.genericui.enums.bootstrap.JustifyContent
import com.nexustools.genericui.enums.bootstrap.OverflowBehavior
import com.nexustools.genericui.enums.css.CssPosition
import com.nexustools.genericui.event.PointerDragManager
import com.nexustools.genericui.event.PopupMouseCaptureManager
import com.nexustools.genericui.style.css.CssLength
import com.nexustools.knode.jest.dsl.JestSuite
import com.nexustools.knode.jest.dsl.JestSuiteNode
import com.nexustools.knode.jest.dsl.expect
import com.nexustools.knode.jest.dsl.jestSuite
import com.nexustools.genericui.tests.android.AndroidHostTestKit

private class Wave9FlexHostActivity : GenericUiFragmentActivity() {
    override fun createFragment() = com.nexustools.genericui.component.fragment.Fragment()
}

private class Wave9NestedScrollParent(context: Context) : FrameLayout(context), NestedScrollingParent {
    var preScrollCalls = 0
    override fun onStartNestedScroll(child: View, target: View, nestedScrollAxes: Int): Boolean = true
    override fun onNestedScrollAccepted(child: View, target: View, axes: Int) {}
    override fun onStopNestedScroll(target: View) {}
    override fun onNestedPreScroll(target: View, dx: Int, dy: Int, consumed: IntArray) {
        preScrollCalls++
        consumed[0] = dx / 4
        consumed[1] = dy / 4
    }
    override fun onNestedScroll(target: View, dxConsumed: Int, dyConsumed: Int, dxUnconsumed: Int, dyUnconsumed: Int) {}
    override fun onNestedFling(target: View, velocityX: Float, velocityY: Float, consumed: Boolean): Boolean = false
    override fun onNestedPreFling(target: View, velocityX: Float, velocityY: Float): Boolean = false
    override fun getNestedScrollAxes(): Int = View.SCROLL_AXIS_VERTICAL or View.SCROLL_AXIS_HORIZONTAL
}

private class Wave9LeafView(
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

@JestSuite
val wave9AndroidFlexContainerViewSuite: JestSuiteNode = jestSuite("Wave9AndroidFlexContainerViewTest") {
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

    it("androidFlexContainerViewCoversComputeScrollAbsorbEdgeDrawPointerIndexAndWheel") {
        val controller = AndroidHostTestKit.buildActivity(Wave9FlexHostActivity::class.java).setup()
        try {
            val activity = controller.get()
            val nestedParent = Wave9NestedScrollParent(activity)
            activity.setContentView(nestedParent)

            val flex = AndroidFlexContainerView(activity).apply {
                flexDirection = FlexDirection.COLUMN
                setOverflowPolicy(OverflowBehavior.SCROLL, OverflowBehavior.SCROLL)
                overScrollMode = View.OVER_SCROLL_ALWAYS
            }
            val bigChild = Wave9LeafView(activity, 400, 400)
            flex.addView(bigChild, ViewGroup.LayoutParams(400, 400))
            // Force plain ViewGroup.LayoutParams directly so lpOf(child) hits non-LayoutParams wrapping branch
            bigChild.layoutParams = ViewGroup.LayoutParams(400, 400)

            nestedParent.addView(flex, FrameLayout.LayoutParams(120, 120))
            nestedParent.measure(
                MeasureSpec.makeMeasureSpec(120, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(120, MeasureSpec.EXACTLY)
            )
            nestedParent.layout(0, 0, 120, 120)

            // Trigger smooth scroll and advance clock so computeScroll() actually moves scrollX/scrollY
            flex.setScrollPosition(50, 60, smooth = true)
            Thread.sleep(30)
            flex.computeScroll()

            // Touch down while scroller is active (aborts animation), plus invalid pointer index on MOVE
            val t0 = SystemClock.uptimeMillis()
            val moveNoDown = MotionEvent.obtain(t0, t0, MotionEvent.ACTION_MOVE, 10f, 10f, 0)
            flex.onInterceptTouchEvent(moveNoDown)
            flex.onTouchEvent(moveNoDown)
            moveNoDown.recycle()

            flex.setScrollPosition(10, 10, smooth = true)
            val down = MotionEvent.obtain(t0, t0 + 5L, MotionEvent.ACTION_DOWN, 60f, 60f, 0)
            flex.onTouchEvent(down)
            down.recycle()

            // Send ACTION_MOVE whose sole pointerId (9) doesn't match activePointerId (0) -> ptrIndex < 0
            val badProps = arrayOf(MotionEvent.PointerProperties().apply { id = 9 })
            val badCoords = arrayOf(MotionEvent.PointerCoords().apply { x = 20f; y = 20f })
            val badPtrMove = MotionEvent.obtain(
                t0, t0 + 15L, MotionEvent.ACTION_MOVE,
                1, badProps, badCoords, 0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_TOUCHSCREEN, 0
            )
            flex.onTouchEvent(badPtrMove)
            badPtrMove.recycle()

            // Pull all 4 edges via touch move and draw BEFORE ACTION_UP releases EdgeEffects
            val dragStart = MotionEvent.obtain(t0, t0 + 20L, MotionEvent.ACTION_DOWN, 60f, 60f, 0)
            val drag1 = MotionEvent.obtain(t0, t0 + 30L, MotionEvent.ACTION_MOVE, 20f, 20f, 0)
            val pullNeg = MotionEvent.obtain(t0, t0 + 40L, MotionEvent.ACTION_MOVE, 300f, 300f, 0)
            val pullPos = MotionEvent.obtain(t0, t0 + 50L, MotionEvent.ACTION_MOVE, -500f, -500f, 0)
            flex.onTouchEvent(dragStart)
            flex.onTouchEvent(drag1)
            flex.onTouchEvent(pullNeg)
            flex.onTouchEvent(pullPos)

            val bmp = Bitmap.createBitmap(120, 120, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)
            flex.draw(canvas)
            bmp.recycle()

            val dragUp = MotionEvent.obtain(t0, t0 + 60L, MotionEvent.ACTION_UP, -500f, -500f, 0)
            flex.onTouchEvent(dragUp)
            dragStart.recycle(); drag1.recycle(); pullNeg.recycle(); pullPos.recycle(); dragUp.recycle()

            // Fling overshoot to hit EdgeEffect.onAbsorb for left/right/top/bottom in computeScroll()
            val scrollerField = AndroidFlexContainerView::class.java
                .getDeclaredField("scroller")
                .apply { isAccessible = true }
            val scroller = scrollerField.get(flex) as OverScroller
            flex.scrollTo(20, 20)
            scroller.fling(20, 20, -4000, -4000, -200, 400, -200, 400)
            Thread.sleep(40)
            flex.computeScroll()

            flex.scrollTo(20, 20)
            scroller.fling(20, 20, 4000, 4000, 0, 400, 0, 400)
            Thread.sleep(40)
            flex.computeScroll()

            // Generic pointer scroll wheel event with non-zero AXIS_VSCROLL and AXIS_HSCROLL -> nested pre-scroll
            val wheelProps = arrayOf(MotionEvent.PointerProperties().apply { id = 0 })
            val wheelCoords = arrayOf(MotionEvent.PointerCoords().apply {
                x = 50f
                y = 50f
                setAxisValue(MotionEvent.AXIS_VSCROLL, -1f)
                setAxisValue(MotionEvent.AXIS_HSCROLL, 1f)
            })
            val wheelEv = MotionEvent.obtain(
                t0, t0 + 80L, MotionEvent.ACTION_SCROLL,
                1, wheelProps, wheelCoords, 0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_MOUSE, 0
            )
            expect(flex.onGenericMotionEvent(wheelEv)).toBe(true)
            expect(nestedParent.preScrollCalls).toBeGreaterThan(0)
            wheelEv.recycle()
        } finally {
            controller.pause().stop().destroy()
        }
    }

    it("androidFlexContainerViewCoversSingleRowColumnLayeredAndOutOfFlowMeasureAndLayout") {
        // 1. SingleRow (NOWRAP): shrinkCandidate with WRAP_CONTENT height (AT_MOST & UNSPECIFIED), weighted child (UNSPECIFIED), AlignSelf.START, JustifyContent.BETWEEN remainder
        val singleRow = AndroidFlexContainerView(context).apply {
            flexDirection = FlexDirection.ROW
            flexWrap = FlexWrap.NOWRAP
            justifyContent = JustifyContent.BETWEEN
        }
        singleRow.addView(
            TextView(context).apply { text = "VeryLongSingleRowShrinkLabelTextForOverflow" },
            AndroidFlexContainerView.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { alignSelf = AlignSelf.START }
        )
        singleRow.addView(
            Wave9LeafView(context, 40, 20),
            AndroidFlexContainerView.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { weight = 1f }
        )
        singleRow.addView(
            Wave9LeafView(context, 40, 20),
            AndroidFlexContainerView.LayoutParams(40, 20)
        )
        singleRow.measure(
            MeasureSpec.makeMeasureSpec(120, MeasureSpec.AT_MOST),
            MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED)
        )
        singleRow.measure(
            MeasureSpec.makeMeasureSpec(181, MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(80, MeasureSpec.AT_MOST)
        )
        singleRow.layout(0, 0, 181, 80)

        // 2. Column: fillHeight + selfFillsHeight, weighted child under UNSPECIFIED width, weighted child under AT_MOST height, JustifyContent.BETWEEN fractional remainder
        val col = AndroidFlexContainerView(context).apply {
            flexDirection = FlexDirection.COLUMN
            justifyContent = JustifyContent.BETWEEN
            layoutParams = AndroidFlexContainerView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            ).apply { fillHeight = true }
        }
        col.addView(
            Wave9LeafView(context, 40, 20),
            AndroidFlexContainerView.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            ).apply { fillHeight = true }
        )
        col.addView(
            Wave9LeafView(context, 40, 20),
            AndroidFlexContainerView.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { weight = 1f }
        )
        col.addView(
            Wave9LeafView(context, 40, 20),
            AndroidFlexContainerView.LayoutParams(40, 20)
        )
        col.measure(
            MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED),
            MeasureSpec.makeMeasureSpec(150, MeasureSpec.AT_MOST)
        )
        val colAtMost = AndroidFlexContainerView(context).apply {
            flexDirection = FlexDirection.COLUMN
            justifyContent = JustifyContent.AROUND
        }
        colAtMost.addView(
            Wave9LeafView(context, 30, 15),
            AndroidFlexContainerView.LayoutParams(30, 15)
        )
        colAtMost.addView(
            Wave9LeafView(context, 30, 15),
            AndroidFlexContainerView.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { weight = 1f }
        )
        colAtMost.addView(
            Wave9LeafView(context, 30, 15),
            AndroidFlexContainerView.LayoutParams(30, 15)
        )
        colAtMost.measure(
            MeasureSpec.makeMeasureSpec(120, MeasureSpec.AT_MOST),
            MeasureSpec.makeMeasureSpec(101, MeasureSpec.AT_MOST)
        )
        colAtMost.measure(
            MeasureSpec.makeMeasureSpec(120, MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(101, MeasureSpec.EXACTLY)
        )
        colAtMost.layout(0, 0, 120, 101)

        // 3. Layered: fill-width-only & fill-height-only probes, float WRAP_CONTENT, Button with StateListAnimator + layerZIndex, leftPercent/topPercent BOTTOM_START
        val layeredW = AndroidFlexContainerView(context).apply {
            isLayered = true
            layoutParams = AndroidFlexContainerView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { fillWidth = true }
        }
        layeredW.addView(
            Wave9LeafView(context, 40, 20),
            AndroidFlexContainerView.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                isLayerItem = true
                layerFill = true
            }
        )
        layeredW.addView(
            Button(context).apply { text = "Z" },
            AndroidFlexContainerView.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                isLayerItem = true
                layerFloat = true
                layerZIndex = 3
                layerLeftPercent = 25f
                layerTopPercent = 75f
                layerAlignment = LayerAlignment.BOTTOM_START
            }
        )
        layeredW.measure(
            MeasureSpec.makeMeasureSpec(200, MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(150, MeasureSpec.AT_MOST)
        )
        layeredW.layout(0, 0, 200, 150)

        val layeredH = AndroidFlexContainerView(context).apply {
            isLayered = true
            layoutParams = AndroidFlexContainerView.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            ).apply { fillHeight = true }
        }
        layeredH.addView(
            Wave9LeafView(context, 40, 20),
            AndroidFlexContainerView.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                isLayerItem = true
                layerFill = true
            }
        )
        layeredH.measure(
            MeasureSpec.makeMeasureSpec(200, MeasureSpec.AT_MOST),
            MeasureSpec.makeMeasureSpec(150, MeasureSpec.EXACTLY)
        )
        layeredH.layout(0, 0, 200, 150)

        // 4. Out-of-flow (ABSOLUTE/FIXED) containing block ancestor walk + UNSPECIFIED measure + fillWidth/fillHeight/wrap layout
        val outerRoot = FrameLayout(context)
        val midFrame = FrameLayout(context)
        val innerFlex = AndroidFlexContainerView(context).apply {
            flexDirection = FlexDirection.COLUMN
            cssPosition = CssPosition.STATIC
        }
        midFrame.addView(innerFlex, FrameLayout.LayoutParams(200, 200))
        outerRoot.addView(midFrame, FrameLayout.LayoutParams(200, 200))

        val absFill = Wave9LeafView(context, 30, 20)
        innerFlex.addView(
            absFill,
            AndroidFlexContainerView.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                cssPosition = CssPosition.ABSOLUTE
                fillWidth = true
                fillHeight = true
            }
        )
        val absWrap = Wave9LeafView(context, 35, 25)
        innerFlex.addView(
            absWrap,
            AndroidFlexContainerView.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                cssPosition = CssPosition.FIXED
            }
        )
        innerFlex.measure(
            MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED),
            MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED)
        )
        outerRoot.measure(
            MeasureSpec.makeMeasureSpec(200, MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(200, MeasureSpec.EXACTLY)
        )
        outerRoot.layout(0, 0, 200, 200)
    }
}
