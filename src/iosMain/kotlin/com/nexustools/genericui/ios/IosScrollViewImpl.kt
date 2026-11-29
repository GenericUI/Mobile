@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package com.nexustools.genericui.ios

import com.nexustools.genericui.enums.bootstrap.OverflowBehavior
import com.nexustools.genericui.mobile.gesture.MobileFlingPhysics
import com.nexustools.genericui.nativeimpl.layout.ScrollViewNativeImpl
import kotlinx.cinterop.useContents
import platform.CoreGraphics.CGPointMake
import platform.CoreGraphics.CGRectMake
import platform.CoreGraphics.CGSizeMake
import platform.UIKit.UIScrollView
import platform.UIKit.UIView
import kotlin.math.roundToInt

/**
 * Native UIKit `UIScrollView` implementation of [ScrollViewNativeImpl], integrating
 * [UikitFlexContainerView] content hosting, [UikitScrollViewDelegate], and [MobileFlingPhysics].
 */
class IosScrollViewImpl(
    val scrollView: UIScrollView = UIScrollView(frame = CGRectMake(0.0, 0.0, 360.0, 480.0))
) : IosBaseContainerNativeImpl(
    nativeWidget = UikitViewHandle(scrollView),
    componentClassPrefix = "scroll-view"
), ScrollViewNativeImpl<UikitViewHandle> {

    private val contentHost = UikitFlexContainerView(CGRectMake(0.0, 0.0, 360.0, 480.0))
    private val delegateBridge = UikitScrollViewDelegate()
    val flingPhysics: MobileFlingPhysics = MobileFlingPhysics()

    init {
        overflowY = OverflowBehavior.AUTO
        scrollView.addSubview(contentHost)
        scrollView.delegate = delegateBridge
        scrollView.showsVerticalScrollIndicator = true
        scrollView.showsHorizontalScrollIndicator = true
        delegateBridge.onScrolled = { ox, oy, _, _ ->
            val sx = ox.roundToInt()
            val sy = oy.roundToInt()
            cachedScrollX = sx
            cachedScrollY = sy
            scrollListener?.invoke(sx, sy)
        }
        delegateBridge.onWillEndDragging = { _, vy ->
            flingPhysics.predictFlingDistancePx(vy * 1000f)
        }
    }

    override fun contentContainerView(): UIView = contentHost

    override fun syncOverflowPolicy(overflowX: OverflowBehavior, overflowY: OverflowBehavior) {
        this.overflowX = overflowX
        this.overflowY = overflowY
        this.overflowBehavior = if (overflowY != OverflowBehavior.VISIBLE) overflowY else overflowX
        scrollView.clipsToBounds = overflowX != OverflowBehavior.VISIBLE || overflowY != OverflowBehavior.VISIBLE
        val canScrollH = overflowX == OverflowBehavior.AUTO || overflowX == OverflowBehavior.SCROLL
        val canScrollV = overflowY == OverflowBehavior.AUTO || overflowY == OverflowBehavior.SCROLL
        scrollView.scrollEnabled = canScrollH || canScrollV
        scrollView.showsHorizontalScrollIndicator = canScrollH
        scrollView.showsVerticalScrollIndicator = canScrollV
        scrollView.alwaysBounceHorizontal = overflowX == OverflowBehavior.SCROLL
        scrollView.alwaysBounceVertical = overflowY == OverflowBehavior.SCROLL
        if (overflowY == OverflowBehavior.CLIP) {
            scrollView.setContentOffset(CGPointMake(scrollView.contentOffset.useContents { x }, 0.0), animated = false)
        }
    }

    override fun setScrollPosition(x: Int, y: Int, smooth: Boolean) {
        if (overflowY == OverflowBehavior.CLIP || overflowY == OverflowBehavior.VISIBLE) {
            cachedScrollX = 0
            cachedScrollY = 0
            scrollView.setContentOffset(CGPointMake(0.0, 0.0), animated = false)
            return
        }
        syncContentSize()
        val (bw, bh) = scrollView.bounds.useContents { size.width to size.height }
        val (cw, ch) = scrollView.contentSize.useContents { width to height }
        val tx = x.toDouble().coerceIn(0.0, (cw - bw).coerceAtLeast(0.0))
        val ty = y.toDouble().coerceIn(0.0, (ch - bh).coerceAtLeast(0.0))
        cachedScrollX = tx.roundToInt()
        cachedScrollY = ty.roundToInt()
        scrollView.setContentOffset(CGPointMake(tx, ty), animated = smooth)
    }

    override fun getScrollX(): Int =
        scrollView.contentOffset.useContents { x.roundToInt() }

    override fun getScrollY(): Int =
        scrollView.contentOffset.useContents { y.roundToInt() }

    override fun getScrollWidth(): Int {
        syncContentSize()
        return scrollView.contentSize.useContents { width.roundToInt() }
    }

    override fun getScrollHeight(): Int {
        syncContentSize()
        return scrollView.contentSize.useContents { height.roundToInt() }
    }

    override fun setOnScroll(listener: ((scrollX: Int, scrollY: Int) -> Unit)?) {
        scrollListener = listener
    }

    override fun endBatchAttach() {
        super<IosBaseContainerNativeImpl>.endBatchAttach()
        syncContentSize()
    }

    override fun scrollTo(x: Int, y: Int) {
        setScrollPosition(x, y, smooth = false)
    }

    override fun scrollToBottom() {
        if (overflowY == OverflowBehavior.CLIP) return
        syncContentSize()
        val maxY = scrollView.contentSize.useContents {
            val viewH = scrollView.bounds.useContents { size.height }
            (height - viewH).coerceAtLeast(0.0)
        }
        scrollView.setContentOffset(CGPointMake(0.0, maxY), animated = true)
    }

    private fun syncContentSize() {
        val viewportSize = scrollView.bounds.useContents { CGSizeMake(size.width.coerceAtLeast(320.0), 10000.0) }
        val fitted = contentHost.sizeThatFits(viewportSize)
        fitted.useContents {
            contentHost.setFrame(CGRectMake(0.0, 0.0, width, height))
            scrollView.setContentSize(CGSizeMake(width, height))
        }
    }
}
