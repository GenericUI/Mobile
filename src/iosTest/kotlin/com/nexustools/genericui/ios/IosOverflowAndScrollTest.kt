@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package com.nexustools.genericui.ios

import com.nexustools.genericui.enums.bootstrap.OverflowBehavior
import com.nexustools.genericui.style.css.ComponentStyle
import com.nexustools.genericui.style.css.CssLength
import com.nexustools.knode.jest.dsl.JestSuite
import com.nexustools.knode.jest.dsl.JestSuiteNode
import com.nexustools.knode.jest.dsl.expect
import com.nexustools.knode.jest.dsl.jestSuite
import kotlinx.cinterop.useContents
import platform.CoreGraphics.CGPointMake
import platform.CoreGraphics.CGRectMake
import platform.UIKit.UIScrollView

@JestSuite
val iosOverflowAndScrollSuite: JestSuiteNode = jestSuite("IosOverflowAndScrollTest") {
    it("uikitFlexContainerIsUiScrollViewAndEnforcesVisibleHiddenClipAndHitTest") {
        val container = IosContainerImpl()
        val flex = container.nativeWidget.uiView as UikitFlexContainerView
        expect(flex is UIScrollView).toBe(true)

        flex.setFrame(CGRectMake(0.0, 0.0, 200.0, 120.0))

        val tallChild = IosStyledComponentImpl()
        tallChild.applyComponentStyle(
            ComponentStyle().apply {
                width = CssLength.px(180f)
                height = CssLength.px(320f)
            }
        )
        container.addChildNative(tallChild, -1)
        flex.layoutIfNeeded()

        // Default VISIBLE: unclipped, scroll disabled, hitTest reaches child past container height
        container.syncOverflowPolicy(OverflowBehavior.VISIBLE, OverflowBehavior.VISIBLE)
        flex.layoutIfNeeded()
        expect(flex.clipsToBounds).toBe(false)
        expect(flex.scrollEnabled).toBe(false)
        expect(flex.showsVerticalScrollIndicator).toBe(false)
        val outsideHit = flex.hitTest(CGPointMake(50.0, 250.0), withEvent = null)
        expect(outsideHit).toEqual(tallChild.nativeWidget.uiView)

        // HIDDEN: clips bounds, disables user scroll, blocks overflowing hitTest outside 120pt
        container.syncOverflowPolicy(OverflowBehavior.HIDDEN, OverflowBehavior.HIDDEN)
        flex.layoutIfNeeded()
        expect(flex.clipsToBounds).toBe(true)
        expect(flex.scrollEnabled).toBe(false)
        expect(flex.hitTest(CGPointMake(50.0, 250.0), withEvent = null)).toBeNull()

        // CLIP: clips bounds, disables scroll, and forces setScrollPosition to remain 0
        container.setScrollPosition(0, 80)
        expect(container.getScrollY()).toEqual(80)
        container.syncOverflowPolicy(OverflowBehavior.CLIP, OverflowBehavior.CLIP)
        expect(flex.clipsToBounds).toBe(true)
        expect(flex.scrollEnabled).toBe(false)
        expect(container.getScrollY()).toEqual(0)
        container.setScrollPosition(0, 60)
        expect(container.getScrollY()).toEqual(0)

        container.dispose()
    }

    it("uikitFlexContainerAutoVsScrollIndicatorsBouncePairedAxesAndOnScroll") {
        val container = IosContainerImpl()
        val flex = container.nativeWidget.uiView as UikitFlexContainerView
        flex.setFrame(CGRectMake(0.0, 0.0, 200.0, 120.0))

        val largeChild = IosStyledComponentImpl()
        largeChild.applyComponentStyle(
            ComponentStyle().apply {
                width = CssLength.px(360f)
                height = CssLength.px(420f)
            }
        )
        container.addChildNative(largeChild, -1)
        flex.layoutIfNeeded()

        var observedX = -1
        var observedY = -1
        container.setOnScroll { sx, sy ->
            observedX = sx
            observedY = sy
        }

        // CSS axis pairing: overflowX = SCROLL with overflowY = VISIBLE coerces overflowY to AUTO
        container.applyComponentStyle(
            ComponentStyle().apply {
                overflowX = OverflowBehavior.SCROLL
                overflowY = OverflowBehavior.VISIBLE
            }
        )
        flex.layoutIfNeeded()
        expect(flex.overflowX).toEqual(OverflowBehavior.SCROLL)
        expect(flex.overflowY).toEqual(OverflowBehavior.AUTO)
        expect(flex.scrollEnabled).toBe(true)
        expect(flex.showsHorizontalScrollIndicator).toBe(true)
        expect(flex.showsVerticalScrollIndicator).toBe(true)
        expect(flex.alwaysBounceHorizontal).toBe(true)
        expect(flex.alwaysBounceVertical).toBe(false)

        container.setScrollPosition(40, 75)
        flex.layoutIfNeeded()
        expect(container.getScrollX()).toEqual(40)
        expect(container.getScrollY()).toEqual(75)
        expect(observedX).toEqual(40)
        expect(observedY).toEqual(75)
        expect(container.getScrollWidth() >= 360).toBe(true)
        expect(container.getScrollHeight() >= 420).toBe(true)
        flex.contentSize.useContents {
            expect(width >= 360.0).toBe(true)
            expect(height >= 420.0).toBe(true)
        }

        container.dispose()
    }
}
