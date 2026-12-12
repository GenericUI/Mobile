package com.nexustools.genericui.android

import android.content.Context
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.View.MeasureSpec
import androidx.core.widget.NestedScrollView
import com.nexustools.genericui.component.action.Button
import com.nexustools.genericui.component.layout.ScrollView
import com.nexustools.genericui.component.layout.VStack
import com.nexustools.genericui.component.shell.Application
import com.nexustools.genericui.component.shell.Window
import com.nexustools.genericui.component.typography.Text
import com.nexustools.genericui.core.GenericUI
import com.nexustools.genericui.enums.bootstrap.BootstrapWidth
import com.nexustools.genericui.enums.bootstrap.OverflowBehavior
import com.nexustools.genericui.enums.bootstrap.SpacingScale
import com.nexustools.genericui.event.PopupMouseCaptureManager
import com.nexustools.genericui.enums.css.CssUnit
import com.nexustools.genericui.style.css.ComponentStyle
import com.nexustools.genericui.style.css.CssLength
import com.nexustools.knode.jest.dsl.JestSuite
import com.nexustools.knode.jest.dsl.JestSuiteNode
import com.nexustools.knode.jest.dsl.expect
import com.nexustools.knode.jest.dsl.jestSuite
import com.nexustools.genericui.tests.android.AndroidHostTestKit
import kotlin.math.roundToInt

@JestSuite
val androidOverflowAndScrollbarSuite: JestSuiteNode = jestSuite("AndroidOverflowAndScrollbarTest") {
    lateinit var context: Context
    var savedDensity: Float = 1f
    var savedScaledDensity: Float = 1f

    beforeEach {
        PopupMouseCaptureManager.clear()
        Application.current?.dispose()
        GenericUI.activeFactory = null
        context = AndroidHostTestKit.application()
        savedDensity = context.resources.displayMetrics.density
        @Suppress("DEPRECATION")
        savedScaledDensity = context.resources.displayMetrics.scaledDensity
        AndroidViewHandle.activeContext = context
        AndroidPreferenceStoreImpl.applicationContext = context
    }

    afterEach {
        context.resources.displayMetrics.density = savedDensity
        @Suppress("DEPRECATION")
        context.resources.displayMetrics.scaledDensity = savedScaledDensity
        PopupMouseCaptureManager.clear()
        Application.current?.dispose()
        GenericUI.activeFactory = null
        AndroidViewHandle.activeContext = null
        AndroidPreferenceStoreImpl.applicationContext = null
    }

    it("flexContainerEnforcesVisibleHiddenClipAutoScrollAndScrollbarMetrics") {
        val flex = AndroidFlexContainerView(context)
        val child = View(context)
        flex.addView(child, AndroidFlexContainerView.LayoutParams(180, 600))

        // VISIBLE: unclipped, scrollbars off
        flex.setOverflowPolicy(OverflowBehavior.VISIBLE, OverflowBehavior.VISIBLE)
        expect(flex.clipChildren).toBe(false)
        expect(flex.clipToPadding).toBe(false)
        expect(flex.isVerticalScrollBarEnabled).toBe(false)
        expect(flex.isHorizontalScrollBarEnabled).toBe(false)

        val wSpec = MeasureSpec.makeMeasureSpec(200, MeasureSpec.EXACTLY)
        val hSpec = MeasureSpec.makeMeasureSpec(200, MeasureSpec.EXACTLY)
        flex.measure(wSpec, hSpec)
        flex.layout(0, 0, 200, 200)

        // CLIP: clips children & padding, disables scrollbars, blocks programmatic scrollTo/setScrollPosition
        flex.setOverflowPolicy(OverflowBehavior.CLIP, OverflowBehavior.CLIP)
        expect(flex.clipChildren).toBe(true)
        expect(flex.clipToPadding).toBe(true)
        expect(flex.isVerticalScrollBarEnabled).toBe(false)
        flex.setScrollPosition(0, 100)
        expect(flex.scrollY).toEqual(0)

        // AUTO: clips, vertical scrollbar enabled & fading enabled, real scroll metrics
        flex.setOverflowPolicy(OverflowBehavior.HIDDEN, OverflowBehavior.AUTO)
        flex.measure(wSpec, hSpec)
        flex.layout(0, 0, 200, 200)
        expect(flex.clipChildren).toBe(true)
        expect(flex.isVerticalScrollBarEnabled).toBe(true)
        expect(flex.isHorizontalScrollBarEnabled).toBe(false)
        expect(flex.isScrollbarFadingEnabled).toBe(true)
        expect(flex.isNestedScrollingEnabled).toBe(true)
        expect(flex.computeVerticalScrollExtent()).toEqual(200)
        expect(flex.computeVerticalScrollRange() >= 600).toBe(true)
        expect(flex.canScrollVertically(1)).toBe(true)
        expect(flex.canScrollVertically(-1)).toBe(false)

        flex.setScrollPosition(0, 150)
        expect(flex.scrollY).toEqual(150)
        expect(flex.computeVerticalScrollOffset()).toEqual(150)
        expect(flex.canScrollVertically(-1)).toBe(true)

        // SCROLL: persistent non-fading scrollbars
        flex.setOverflowPolicy(OverflowBehavior.HIDDEN, OverflowBehavior.SCROLL)
        expect(flex.isVerticalScrollBarEnabled).toBe(true)
        expect(flex.isScrollbarFadingEnabled).toBe(false)

        // Switching back to CLIP clamps scroll back to 0
        flex.setOverflowPolicy(OverflowBehavior.CLIP, OverflowBehavior.CLIP)
        expect(flex.scrollY).toEqual(0)
    }

    it("containerNativeImplSyncsPairedOverflowOnScrollTouchDragAndDisplayMetrics") {
        val metrics = context.resources.displayMetrics
        metrics.density = 2.0f
        metrics.scaledDensity = 2.5f
        val resolveCtx = AndroidViewHandle.resolveContext(context = context)
        expect(CssLength(10f, CssUnit.DP).resolvePx(resolveCtx)).toEqual(20f)
        expect(CssLength(10f, CssUnit.SP).resolvePx(resolveCtx)).toEqual(25f)

        val container = AndroidContainerImpl()
        val tallChild = AndroidStyledComponentImpl().apply {
            applyComponentStyle(
                ComponentStyle().apply {
                    width = CssLength.px(160f)
                    height = CssLength.px(500f)
                }
            )
        }
        container.addChildNative(tallChild, -1)
        container.ensureAndroidView(context)
        AndroidHostTestKit.idleLooper(context.mainLooper)

        // CSS paired axis rule: overflowX = SCROLL, overflowY = VISIBLE -> overflowY = AUTO
        container.applyComponentStyle(
            ComponentStyle().apply {
                overflowX = OverflowBehavior.SCROLL
                overflowY = OverflowBehavior.VISIBLE
            }
        )
        AndroidHostTestKit.idleLooper(context.mainLooper)

        val flex = container.nativeWidget.androidView as AndroidFlexContainerView
        expect(flex.overflowX).toEqual(OverflowBehavior.SCROLL)
        expect(flex.overflowY).toEqual(OverflowBehavior.AUTO)

        flex.measure(
            MeasureSpec.makeMeasureSpec(240, MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(200, MeasureSpec.EXACTLY)
        )
        flex.layout(0, 0, 240, 200)

        var lastScrollY = -1
        container.setOnScroll { _, sy -> lastScrollY = sy }

        // Programmatic scroll & wheel event
        container.setScrollPosition(0, 40)
        AndroidHostTestKit.idleLooper(context.mainLooper)
        expect(container.getScrollY() > 0).toBe(true)
        expect(lastScrollY > 0).toBe(true)

        val now = SystemClock.uptimeMillis()
        val wheelDown = MotionEvent.obtain(now, now, MotionEvent.ACTION_SCROLL, 50f, 50f, 0)
        try {
            flex.onGenericMotionEvent(wheelDown)
        } finally {
            wheelDown.recycle()
        }

        // Verify dp->px scaled extent/scroll height
        val expectedMinHeightDp = (500f / metrics.density).roundToInt()
        expect(container.getScrollHeight() >= expectedMinHeightDp).toBe(true)

        container.dispose()
    }

    it("scrollViewKeepsInnerFlexVisibleAndHandlesTouchDragEvenInsideAutoFlex") {
        val factory = AndroidNativeFactory(context)
        GenericUI.initialize(factory)

        val root = VStack(SpacingScale.S2).apply {
            bootstrap.width = BootstrapWidth.W_100
        }
        val scroll = ScrollView().apply {
            bootstrap.width = BootstrapWidth.W_100
        }
        // Non-overflowing child container with overflowY = AUTO inside the ScrollView:
        // its maxScrollY == 0, so it must NOT steal vertical drags from the outer NestedScrollView.
        val chipButton = Button("Scrollable Chip").apply {
            bootstrap.width = BootstrapWidth.W_100
            style.height = CssLength.px(60f)
        }
        val innerSection = VStack(SpacingScale.S1).apply {
            bootstrap.width = BootstrapWidth.W_100
            style.overflowY = OverflowBehavior.AUTO
            addChild(chipButton)
            for (idx in 0 until 12) {
                addChild(
                    Text("Row Item $idx").apply {
                        style.height = CssLength.px(60f)
                    }
                )
            }
        }
        scroll.addChild(innerSection)
        root.addChild(scroll, 1f)

        val window = Window(title = "ScrollTouchTest")
        window.setContent(root)
        window.show(factory)
        AndroidHostTestKit.idleLooper(context.mainLooper)

        val scrollImpl = scroll.nativeImpl as AndroidScrollViewImpl
        val nativeScroll = scrollImpl.nativeWidget.androidView as NestedScrollView
        val innerFlex = scrollImpl.nativeWidget.childHostViewGroup as AndroidFlexContainerView
        val innerSectionFlex = (innerSection.nativeImpl as AndroidBaseNativeImpl)
            .nativeWidget.androidView as AndroidFlexContainerView
        val chipView = (chipButton.nativeImpl as AndroidBaseNativeImpl).nativeWidget.androidView!!

        expect(innerFlex.overflowX).toEqual(OverflowBehavior.VISIBLE)
        expect(innerFlex.overflowY).toEqual(OverflowBehavior.VISIBLE)
        expect(innerSectionFlex.overflowY).toEqual(OverflowBehavior.AUTO)

        val rootView = (root.nativeImpl as AndroidBaseNativeImpl).nativeWidget.androidView!!
        rootView.measure(
            MeasureSpec.makeMeasureSpec(360, MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(240, MeasureSpec.EXACTLY)
        )
        rootView.layout(0, 0, 360, 240)
        expect(innerFlex.height > 240).toBe(true)

        fun dispatchVerticalDrag(startX: Float, ys: List<Float>) {
            val downTime = SystemClock.uptimeMillis()
            val down = MotionEvent.obtain(downTime, downTime, MotionEvent.ACTION_DOWN, startX, ys.first(), 0).apply {
                source = android.view.InputDevice.SOURCE_TOUCHSCREEN
            }
            try {
                nativeScroll.dispatchTouchEvent(down)
            } finally {
                down.recycle()
            }
            for ((stepIdx, yPos) in ys.drop(1).withIndex()) {
                val move = MotionEvent.obtain(downTime, downTime + ((stepIdx + 1) * 16L), MotionEvent.ACTION_MOVE, startX, yPos, 0).apply {
                    source = android.view.InputDevice.SOURCE_TOUCHSCREEN
                }
                try {
                    nativeScroll.dispatchTouchEvent(move)
                } finally {
                    move.recycle()
                }
            }
            val up = MotionEvent.obtain(downTime, downTime + 200L, MotionEvent.ACTION_UP, startX, ys.last(), 0).apply {
                source = android.view.InputDevice.SOURCE_TOUCHSCREEN
            }
            try {
                nativeScroll.dispatchTouchEvent(up)
            } finally {
                up.recycle()
            }
            AndroidHostTestKit.idleLooper(context.mainLooper)
        }

        // First drag starts directly on clickable Button child inside the ScrollView.
        val buttonMidX = (chipView.left + chipView.right) / 2f
        val buttonMidY = ((chipView.top + chipView.bottom) / 2f).coerceIn(1f, 220f)
        dispatchVerticalDrag(buttonMidX, (0..6).map { idx -> (buttonMidY - (idx * 10f)).coerceAtLeast(0f) })
        val afterButtonDragY = nativeScroll.scrollY
        expect(afterButtonDragY > 0).toBe(true)

        // Second drag on non-clickable Text content inside non-overflowing overflow=AUTO container scrolls further.
        dispatchVerticalDrag(180f, (0..8).map { idx -> 220f - (idx * 20f) })
        expect(nativeScroll.scrollY > afterButtonDragY).toBe(true)
        window.dispose()
    }
}
