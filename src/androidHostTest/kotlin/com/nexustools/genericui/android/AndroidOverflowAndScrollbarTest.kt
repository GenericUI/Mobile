package com.nexustools.genericui.android

import android.content.Context
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.View.MeasureSpec
import com.nexustools.genericui.component.shell.Application
import com.nexustools.genericui.core.GenericUI
import com.nexustools.genericui.enums.bootstrap.OverflowBehavior
import com.nexustools.genericui.enums.css.CssUnit
import com.nexustools.genericui.style.css.ComponentStyle
import com.nexustools.genericui.style.css.CssLength
import com.nexustools.knode.jest.dsl.JestSuite
import com.nexustools.knode.jest.dsl.JestSuiteNode
import com.nexustools.knode.jest.dsl.expect
import com.nexustools.knode.jest.dsl.jestSuite
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import kotlin.math.roundToInt

private class AndroidOverflowAndScrollbarTestProvider : java.util.function.Supplier<Any> {
    override fun get(): Any = jestSuite("AndroidOverflowAndScrollbarTest") {
    lateinit var context: Context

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
        shadowOf(context.mainLooper).idle()

        // CSS paired axis rule: overflowX = SCROLL, overflowY = VISIBLE -> overflowY = AUTO
        container.applyComponentStyle(
            ComponentStyle().apply {
                overflowX = OverflowBehavior.SCROLL
                overflowY = OverflowBehavior.VISIBLE
            }
        )
        shadowOf(context.mainLooper).idle()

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
        shadowOf(context.mainLooper).idle()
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
    }
}

@JestSuite
val androidOverflowAndScrollbarSuite: JestSuiteNode = MobileRobolectricJestSandbox.suite(
    name = "AndroidOverflowAndScrollbarTest",
    providerClassName = AndroidOverflowAndScrollbarTestProvider::class.java.name
)
