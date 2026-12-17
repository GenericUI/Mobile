@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package com.nexustools.genericui.ios

import com.nexustools.genericui.core.NativeImpl
import com.nexustools.genericui.enums.bootstrap.AlignItems
import com.nexustools.genericui.enums.bootstrap.FlexDirection
import com.nexustools.genericui.enums.bootstrap.OverflowBehavior
import com.nexustools.genericui.geometry.EdgeInsets
import com.nexustools.genericui.mobile.gesture.MobileFlingPhysics
import com.nexustools.genericui.nativeimpl.layout.ScrollViewNativeImpl
import kotlinx.cinterop.CValue
import kotlinx.cinterop.useContents
import platform.CoreGraphics.CGPointMake
import platform.CoreGraphics.CGRect
import platform.CoreGraphics.CGRectMake
import platform.CoreGraphics.CGSize
import platform.CoreGraphics.CGSizeMake
import platform.UIKit.UIScrollView
import platform.UIKit.UIScrollViewContentInsetAdjustmentBehavior
import platform.UIKit.UIView
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Native UIKit `UIScrollView` implementation of [ScrollViewNativeImpl], integrating
 * [UikitFlexContainerView] content hosting, [UikitScrollViewDelegate], and [MobileFlingPhysics].
 */
internal class IosScrollViewImpl(
    val scrollView: UIScrollView = ScrollHostView(frame = CGRectMake(0.0, 0.0, 360.0, 480.0))
) : IosBaseContainerNativeImpl(
    nativeWidget = UikitViewHandle(scrollView),
    componentClassPrefix = "scroll-view"
), ScrollViewNativeImpl<UikitViewHandle> {

    internal class ScrollHostView(
        frame: CValue<CGRect> = CGRectMake(0.0, 0.0, 360.0, 480.0)
    ) : UIScrollView(frame = frame) {
        var onLayoutSubviews: (() -> Unit)? = null
        var sizeThatFitsHandler: ((CValue<CGSize>) -> CValue<CGSize>)? = null
        var lastLaidOutViewportWidthPt: Double = -1.0
        var lastLaidOutViewportHeightPt: Double = -1.0
        var contentDirty: Boolean = true

        init {
            contentInsetAdjustmentBehavior =
                UIScrollViewContentInsetAdjustmentBehavior.UIScrollViewContentInsetAdjustmentNever
        }

        fun markContentDirty() {
            contentDirty = true
        }

        fun needsLayoutSync(): Boolean {
            if (contentDirty) return true
            val (bw, bh) = bounds.useContents { size.width to size.height }
            return abs(bw - lastLaidOutViewportWidthPt) > 0.25 ||
                abs(bh - lastLaidOutViewportHeightPt) > 0.25
        }

        override fun layoutSubviews() {
            super.layoutSubviews()
            // Scroll-offset-only ticks mutate bounds.origin without changing bounds.size; return in O(1).
            if (!needsLayoutSync()) return
            onLayoutSubviews?.invoke()
        }

        override fun sizeThatFits(size: CValue<CGSize>): CValue<CGSize> =
            sizeThatFitsHandler?.invoke(size) ?: super.sizeThatFits(size)
    }

    private val contentHost = UikitFlexContainerView(CGRectMake(0.0, 0.0, 360.0, 480.0)).apply {
        flexDirection = FlexDirection.COLUMN
        alignItems = AlignItems.STRETCH
        setOverflowPolicy(OverflowBehavior.VISIBLE, OverflowBehavior.VISIBLE)
    }
    private val delegateBridge = UikitScrollViewDelegate()
    val flingPhysics: MobileFlingPhysics = MobileFlingPhysics()
    private var isSyncingContentSize: Boolean = false
    private var fallbackContentDirty: Boolean = true
    private var fallbackLastW: Double = -1.0
    private var fallbackLastH: Double = -1.0
    private var explicitScrollInsets: EdgeInsets = EdgeInsets.ZERO
    private var consumerPaddingInsets: EdgeInsets = EdgeInsets(0, 0, 0, 0)
    internal var autoGlassContentInsetLeftPt: Double = 0.0
        private set
    internal var autoGlassContentInsetRightPt: Double = 0.0
        private set

    override val participatesInGlassUnderscroll: Boolean get() = true

    init {
        overflowY = OverflowBehavior.AUTO
        scrollView.contentInsetAdjustmentBehavior =
            UIScrollViewContentInsetAdjustmentBehavior.UIScrollViewContentInsetAdjustmentNever
        scrollView.addSubview(contentHost)
        scrollView.delegate = delegateBridge
        scrollView.showsVerticalScrollIndicator = true
        scrollView.showsHorizontalScrollIndicator = true
        syncOverflowPolicy(OverflowBehavior.VISIBLE, OverflowBehavior.AUTO)
        (scrollView as? ScrollHostView)?.let { host ->
            host.onLayoutSubviews = { syncContentSize() }
            host.sizeThatFitsHandler = { sz ->
                val (szW, szH) = sz.useContents { width to height }
                val canScrollH = overflowX == OverflowBehavior.AUTO || overflowX == OverflowBehavior.SCROLL
                val canScrollV = overflowY == OverflowBehavior.AUTO || overflowY == OverflowBehavior.SCROLL
                val measureW = if (canScrollH && !canScrollV) UIKIT_UNBOUNDED_MEASURE_PT else szW
                val fitted = contentHost.sizeThatFits(CGSizeMake(measureW, UIKIT_UNBOUNDED_MEASURE_PT))
                fitted.useContents {
                    val outW = if (szW > 0.0 && szW < UIKIT_UNBOUNDED_THRESHOLD_PT && !canScrollH) {
                        min(width, szW)
                    } else {
                        width
                    }
                    val outH = if (szH > 0.0 && szH < UIKIT_UNBOUNDED_THRESHOLD_PT && !canScrollV) {
                        min(height, szH)
                    } else if (szH > 0.0 && szH < UIKIT_UNBOUNDED_THRESHOLD_PT) {
                        min(height, szH)
                    } else {
                        height
                    }
                    CGSizeMake(outW, outH)
                }
            }
        }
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

    private fun markDirty() {
        fallbackContentDirty = true
        (scrollView as? ScrollHostView)?.markContentDirty()
    }

    private fun needsSyncContentSize(): Boolean {
        val host = scrollView as? ScrollHostView
        if (host != null) return host.needsLayoutSync()
        if (fallbackContentDirty) return true
        val (bw, bh) = scrollView.bounds.useContents { size.width to size.height }
        return abs(bw - fallbackLastW) > 0.25 || abs(bh - fallbackLastH) > 0.25
    }

    override fun contentContainerView(): UIView = contentHost

    override fun resolveTargetFlexContainerView(): UikitFlexContainerView? = contentHost

    private fun applyEffectiveContentHostPadding() {
        val target = EdgeInsets(
            top = consumerPaddingInsets.top,
            right = consumerPaddingInsets.right + autoGlassContentInsetRightPt.roundToInt(),
            bottom = consumerPaddingInsets.bottom,
            left = consumerPaddingInsets.left + autoGlassContentInsetLeftPt.roundToInt()
        )
        if (contentHost.paddingInsets != target) {
            contentHost.paddingInsets = target
            contentHost.setNeedsLayout()
            markDirty()
        }
    }

    override fun applyPaddingInternal(padding: EdgeInsets) {
        super.applyPaddingInternal(padding)
        consumerPaddingInsets = padding
        applyEffectiveContentHostPadding()
        invalidateUikitLayoutHierarchy(scrollView)
    }

    override fun addChildNative(childImpl: NativeImpl<*>, index: Int) {
        super.addChildNative(childImpl, index)
        markDirty()
        invalidateUikitLayoutHierarchy(scrollView)
    }

    override fun removeChildNative(childImpl: NativeImpl<*>) {
        super.removeChildNative(childImpl)
        markDirty()
        invalidateUikitLayoutHierarchy(scrollView)
    }

    override fun clearChildrenNative() {
        super.clearChildrenNative()
        markDirty()
        invalidateUikitLayoutHierarchy(scrollView)
    }

    override fun applyOverflowAxesInternal(x: OverflowBehavior, y: OverflowBehavior) {
        syncOverflowPolicy(x, y)
    }

    override fun applyOverflowAxesInternal(
        x: OverflowBehavior,
        y: OverflowBehavior,
        isImplicitDefault: Boolean
    ) {
        syncOverflowPolicy(x, y)
    }

    override fun syncOverflowPolicy(
        overflowX: OverflowBehavior,
        overflowY: OverflowBehavior,
        isImplicitDefault: Boolean
    ) {
        syncOverflowPolicy(overflowX, overflowY)
    }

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
        if (UikitEnvironment.supportsLiquidGlassEffect()) {
            scrollView.topEdgeEffect.hidden = !canScrollV
            scrollView.bottomEdgeEffect.hidden = !canScrollV
            scrollView.leftEdgeEffect.hidden = !canScrollH
            scrollView.rightEdgeEffect.hidden = !canScrollH
        }
        if (overflowY == OverflowBehavior.CLIP) {
            scrollView.setContentOffset(CGPointMake(scrollView.contentOffset.useContents { x }, 0.0), animated = false)
        }
        markDirty()
        invalidateUikitLayoutHierarchy(scrollView)
    }

    override fun setScrollPosition(x: Int, y: Int, smooth: Boolean) {
        val allowsX = overflowX == OverflowBehavior.AUTO || overflowX == OverflowBehavior.SCROLL || overflowX == OverflowBehavior.HIDDEN
        val allowsY = overflowY == OverflowBehavior.AUTO || overflowY == OverflowBehavior.SCROLL || overflowY == OverflowBehavior.HIDDEN
        if (!allowsX && !allowsY) {
            cachedScrollX = 0
            cachedScrollY = 0
            scrollView.setContentOffset(CGPointMake(0.0, 0.0), animated = false)
            return
        }
        if (needsSyncContentSize()) {
            syncContentSize()
        }
        val (bw, bh) = scrollView.bounds.useContents { size.width to size.height }
        val (cw, ch) = scrollView.contentSize.useContents { width to height }
        val (insetTop, insetBottom, insetLeft, insetRight) = scrollView.contentInset.useContents {
            doubleArrayOf(top, bottom, left, right)
        }
        val minX = -insetLeft
        val maxX = max(minX, cw + insetRight - bw)
        val minY = -insetTop
        val maxY = max(minY, ch + insetBottom - bh)
        val tx = if (allowsX) x.toDouble().coerceIn(minX, maxX) else 0.0
        val ty = if (allowsY) y.toDouble().coerceIn(minY, maxY) else minY
        cachedScrollX = tx.roundToInt()
        cachedScrollY = ty.roundToInt()
        scrollView.setContentOffset(CGPointMake(tx, ty), animated = smooth)
    }

    override fun getScrollX(): Int =
        scrollView.contentOffset.useContents { x.roundToInt() }

    override fun getScrollY(): Int =
        scrollView.contentOffset.useContents { y.roundToInt() }

    override fun getScrollWidth(): Int {
        if (needsSyncContentSize()) {
            syncContentSize()
        }
        return scrollView.contentSize.useContents { width.roundToInt() }
    }

    override fun getScrollHeight(): Int {
        if (needsSyncContentSize()) {
            syncContentSize()
        }
        return scrollView.contentSize.useContents { height.roundToInt() }
    }

    override fun setOnScroll(listener: ((scrollX: Int, scrollY: Int) -> Unit)?) {
        scrollListener = listener
    }

    override fun endBatchAttach() {
        super<IosBaseContainerNativeImpl>.endBatchAttach()
        markDirty()
        invalidateUikitLayoutHierarchy(scrollView)
    }

    override fun scrollTo(x: Int, y: Int) {
        setScrollPosition(x, y, smooth = false)
    }

    override fun scrollToBottom() {
        if (overflowY == OverflowBehavior.CLIP) return
        if (needsSyncContentSize()) {
            syncContentSize()
        }
        val maxY = scrollView.contentSize.useContents {
            val viewH = scrollView.bounds.useContents { size.height }
            val (insetTop, insetBottom) = scrollView.contentInset.useContents { top to bottom }
            max(-insetTop, height + insetBottom - viewH)
        }
        scrollView.setContentOffset(CGPointMake(0.0, maxY), animated = true)
    }

    private fun syncHorizontalGlassPaddingFromRegistry(): Boolean {
        val meta = UikitViewLayoutRegistry.get(scrollView)
        val nextLeft = meta.autoGlassContentInsetLeftPt.coerceAtLeast(0.0)
        val nextRight = meta.autoGlassContentInsetRightPt.coerceAtLeast(0.0)
        if (abs(autoGlassContentInsetLeftPt - nextLeft) > 0.25 ||
            abs(autoGlassContentInsetRightPt - nextRight) > 0.25
        ) {
            autoGlassContentInsetLeftPt = nextLeft
            autoGlassContentInsetRightPt = nextRight
            applyEffectiveContentHostPadding()
            return true
        }
        return false
    }

    override fun setScrollContentInsets(insets: EdgeInsets) {
        if (explicitScrollInsets == insets) return
        explicitScrollInsets = insets
        syncGlassContentInsetsIfNeeded()
    }

    override fun getScrollContentInsets(): EdgeInsets = explicitScrollInsets

    override fun syncGlassContentInsetsIfNeeded() {
        val horizontalChanged = syncHorizontalGlassPaddingFromRegistry()
        syncUikitScrollViewGlassContentInsets(
            scrollView = scrollView,
            explicitInsets = explicitScrollInsets,
            includeHorizontalAutoInsets = false
        )
        if (horizontalChanged && !isSyncingContentSize) {
            invalidateUikitLayoutHierarchy(scrollView)
        }
    }

    private fun syncContentSize() {
        if (isSyncingContentSize) return
        val (bw, bh) = scrollView.bounds.useContents { size.width to size.height }
        if (bw <= 0.0) return
        isSyncingContentSize = true
        try {
            syncHorizontalGlassPaddingFromRegistry()
            val canScrollH = overflowX == OverflowBehavior.AUTO || overflowX == OverflowBehavior.SCROLL
            val canScrollV = overflowY == OverflowBehavior.AUTO || overflowY == OverflowBehavior.SCROLL
            val measureW = if (canScrollH && !canScrollV) UIKIT_UNBOUNDED_MEASURE_PT else bw
            val fitted = contentHost.sizeThatFits(
                CGSizeMake(measureW, UIKIT_UNBOUNDED_MEASURE_PT)
            )
            val (fittedW, fittedH) = fitted.useContents { width to height }
            val initialW = if (canScrollH) max(bw, fittedW) else bw
            val initialH = max(bh, fittedH)

            val prevHost = contentHost.frame
            val hostChanged = prevHost.useContents {
                abs(size.width - initialW) > 0.5 || abs(size.height - initialH) > 0.5
            }
            if (hostChanged) {
                contentHost.setFrame(CGRectMake(0.0, 0.0, initialW, initialH))
            }
            val dirty = (scrollView as? ScrollHostView)?.contentDirty ?: fallbackContentDirty
            if (hostChanged || dirty) {
                contentHost.setNeedsLayout()
                contentHost.layoutIfNeeded()
            }

            // Use actual post-layout contentHost extents so wrapped text or nested containers never clip at bottom.
            val finalW = if (canScrollH) max(bw, max(initialW, contentHost.contentWidthPt)) else bw
            val finalH = max(bh, max(initialH, contentHost.contentHeightPt))
            if (abs(finalW - initialW) > 0.5 || abs(finalH - initialH) > 0.5) {
                contentHost.setFrame(CGRectMake(0.0, 0.0, finalW, finalH))
            }

            val (curCW, curCH) = scrollView.contentSize.useContents { width to height }
            if (abs(curCW - finalW) > 0.5 || abs(curCH - finalH) > 0.5) {
                scrollView.setContentSize(CGSizeMake(finalW, finalH))
            }
            syncGlassContentInsetsIfNeeded()

            fallbackLastW = bw
            fallbackLastH = bh
            fallbackContentDirty = false
            (scrollView as? ScrollHostView)?.let { host ->
                host.lastLaidOutViewportWidthPt = bw
                host.lastLaidOutViewportHeightPt = bh
                host.contentDirty = false
            }
        } finally {
            isSyncingContentSize = false
        }
    }
}
