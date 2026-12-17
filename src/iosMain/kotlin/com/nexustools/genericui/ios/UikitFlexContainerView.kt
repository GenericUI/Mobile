@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package com.nexustools.genericui.ios

import com.nexustools.genericui.apple.AppleReentrantLock
import com.nexustools.genericui.enums.bootstrap.AlignItems
import com.nexustools.genericui.enums.bootstrap.AlignSelf
import com.nexustools.genericui.enums.bootstrap.FlexDirection
import com.nexustools.genericui.enums.bootstrap.JustifyContent
import com.nexustools.genericui.enums.bootstrap.OverflowBehavior
import com.nexustools.genericui.enums.css.CssPosition
import com.nexustools.genericui.enums.css.CssUnit
import com.nexustools.genericui.geometry.EdgeInsets
import com.nexustools.genericui.style.css.CssLength
import com.nexustools.genericui.style.css.CssResolveContext
import com.nexustools.genericui.style.css.CssTransform
import com.nexustools.genericui.style.css.CssTransformOp
import com.nexustools.genericui.style.policy.StyleEngineMode
import kotlinx.cinterop.CValue
import kotlinx.cinterop.useContents
import platform.CoreGraphics.CGAffineTransform
import platform.CoreGraphics.CGAffineTransformIsIdentity
import platform.CoreGraphics.CGAffineTransformMakeTranslation
import platform.CoreGraphics.CGAffineTransformRotate
import platform.CoreGraphics.CGAffineTransformScale
import platform.CoreGraphics.CGPoint
import platform.CoreGraphics.CGPointMake
import platform.CoreGraphics.CGRect
import platform.CoreGraphics.CGRectMake
import platform.CoreGraphics.CGSize
import platform.CoreGraphics.CGSizeMake
import platform.CoreGraphics.CGSizeZero
import platform.UIKit.UIButton
import platform.UIKit.UICollectionView
import platform.UIKit.UIColor
import platform.UIKit.UIEvent
import platform.UIKit.UIFocusUpdateContext
import platform.UIKit.UILabel
import platform.UIKit.UIEdgeInsetsMake
import platform.UIKit.UIScrollView
import platform.UIKit.UIScrollViewContentInsetAdjustmentBehavior
import platform.UIKit.UISegmentedControl
import platform.UIKit.UISwitch
import platform.UIKit.UITabBar
import platform.UIKit.UIView
import platform.UIKit.UIVisualEffectView
import platform.UIKit.UIWindow
import platform.UIKit.nextFocusedView
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

internal const val UIKIT_UNBOUNDED_MEASURE_PT: Double = 1_000_000.0
internal const val UIKIT_UNBOUNDED_THRESHOLD_PT: Double = 99_999.0

internal fun syncUikitScrollViewGlassContentInsets(
    scrollView: UIScrollView,
    explicitInsets: EdgeInsets = EdgeInsets.ZERO,
    includeHorizontalAutoInsets: Boolean = true
) {
    val meta = UikitViewLayoutRegistry.get(scrollView)
    val autoTop = meta.autoGlassContentInsetTopPt.coerceAtLeast(0.0)
    val autoBottom = meta.autoGlassContentInsetBottomPt.coerceAtLeast(0.0)
    val autoLeft = if (includeHorizontalAutoInsets) meta.autoGlassContentInsetLeftPt.coerceAtLeast(0.0) else 0.0
    val autoRight = if (includeHorizontalAutoInsets) meta.autoGlassContentInsetRightPt.coerceAtLeast(0.0) else 0.0
    val targetTop = autoTop + explicitInsets.top.coerceAtLeast(0).toDouble()
    val targetBottom = autoBottom + explicitInsets.bottom.coerceAtLeast(0).toDouble()
    val targetLeft = autoLeft + explicitInsets.left.coerceAtLeast(0).toDouble()
    val targetRight = autoRight + explicitInsets.right.coerceAtLeast(0).toDouble()
    val (prevTop, prevBottom, prevLeft, prevRight) = scrollView.contentInset.useContents {
        doubleArrayOf(top, bottom, left, right)
    }
    if (abs(prevTop - targetTop) > 0.25 ||
        abs(prevBottom - targetBottom) > 0.25 ||
        abs(prevLeft - targetLeft) > 0.25 ||
        abs(prevRight - targetRight) > 0.25
    ) {
        val (curX, curY) = scrollView.contentOffset.useContents { x to y }
        val atInitialTop = abs(curY + prevTop) <= 0.5 || (prevTop == 0.0 && abs(curY) <= 0.5)
        val targetInsets = UIEdgeInsetsMake(targetTop, targetLeft, targetBottom, targetRight)
        scrollView.contentInset = targetInsets
        scrollView.verticalScrollIndicatorInsets = targetInsets
        scrollView.horizontalScrollIndicatorInsets = targetInsets
        if (atInitialTop && targetTop > 0.0) {
            scrollView.setContentOffset(CGPointMake(curX, -targetTop), animated = false)
        } else if (prevTop > 0.0 && targetTop == 0.0 && curY < 0.0) {
            scrollView.setContentOffset(CGPointMake(curX, 0.0), animated = false)
        }
    }
}

internal fun invalidateUikitLayoutHierarchy(view: UIView) {
    var cur: UIView? = view
    var depth = 0
    while (cur != null && cur !is UIWindow && depth < 24) {
        (cur as? IosScrollViewImpl.ScrollHostView)?.markContentDirty()
        cur.setNeedsLayout()
        cur = cur.superview
        depth++
    }
}

private data class UikitFlexLine(
    val indices: List<Int>,
    val width: Double,
    val height: Double
)

internal data class UikitNodeLayoutMetadata(
    val position: CssPosition = CssPosition.STATIC,
    val top: CssLength? = null,
    val right: CssLength? = null,
    val bottom: CssLength? = null,
    val left: CssLength? = null,
    val width: CssLength? = null,
    val height: CssLength? = null,
    val minWidth: CssLength? = null,
    val maxWidth: CssLength? = null,
    val minHeight: CssLength? = null,
    val maxHeight: CssLength? = null,
    val flexGrow: Float = 0f,
    val flexShrink: Float = 1f,
    val flexBasis: CssLength? = null,
    val alignSelf: AlignSelf? = null,
    val fillMaxWidth: Boolean = false,
    val fillMaxHeight: Boolean = false,
    val widthFraction: Float? = null,
    val heightFraction: Float? = null,
    val preferredHeightPt: Double? = null,
    val whiteSpaceNowrap: Boolean = false,
    val margin: EdgeInsets = EdgeInsets.ZERO,
    val zIndex: Int = 0,
    val transform: CssTransform = CssTransform.IDENTITY,
    val pointerEventsNone: Boolean = false,
    val explicitPointerEventsAuto: Boolean = false,
    val styleEngineMode: StyleEngineMode = StyleEngineMode.INHERIT,
    val inheritedGlassOverlayTopPt: Double = 0.0,
    val inheritedGlassOverlayBottomPt: Double = 0.0,
    val inheritedGlassOverlayLeftPt: Double = 0.0,
    val inheritedGlassOverlayRightPt: Double = 0.0,
    val autoGlassContentInsetTopPt: Double = 0.0,
    val autoGlassContentInsetBottomPt: Double = 0.0,
    val autoGlassContentInsetLeftPt: Double = 0.0,
    val autoGlassContentInsetRightPt: Double = 0.0
) {
    fun isOutOfFlow(): Boolean =
        position == CssPosition.ABSOLUTE || position == CssPosition.FIXED
}

internal object UikitViewLayoutRegistry {
    private val lock = AppleReentrantLock()
    private val map = LinkedHashMap<UIView, UikitNodeLayoutMetadata>()

    fun get(view: UIView): UikitNodeLayoutMetadata = lock.withLock {
        map[view] ?: UikitNodeLayoutMetadata()
    }

    fun update(view: UIView, transform: (UikitNodeLayoutMetadata) -> UikitNodeLayoutMetadata): UikitNodeLayoutMetadata =
        lock.withLock {
            val next = transform(map[view] ?: UikitNodeLayoutMetadata())
            map[view] = next
            next
        }

    fun remove(view: UIView) {
        lock.withLock {
            map.remove(view)
        }
    }

    fun buildCgAffineTransform(tf: CssTransform, widthPt: Double, heightPt: Double): CValue<CGAffineTransform> {
        if (tf.isIdentity) return CGAffineTransformMakeTranslation(0.0, 0.0)
        val ctx = UikitEnvironment.resolveContext(widthPt.toFloat())
        val m = tf.toAffineMatrix2D(widthPt.toFloat(), heightPt.toFloat(), ctx)
        var result = CGAffineTransformMakeTranslation(m.tx.toDouble(), m.ty.toDouble())
        val rotDeg = tf.operations
            .filterIsInstance<CssTransformOp.Rotate>()
            .sumOf { (it.angle.resolveDegrees() ?: 0f).toDouble() }
        if (rotDeg != 0.0) {
            result = CGAffineTransformRotate(result, rotDeg * PI / 180.0)
        }
        val (sx, sy) = tf.resolveScale()
        if (sx != 1f || sy != 1f) {
            result = CGAffineTransformScale(result, sx.toDouble(), sy.toDouble())
        }
        return result
    }
}

/**
 * Genuine `platform.UIKit.UIScrollView` container subclass performing real `layoutSubviews()`
 * flexbox-aligned geometry distribution, per-axis CSS `overflow` scrolling & clipping,
 * `VISIBLE` overflow `hitTest` pass-through, proximal `position: relative` / window-root `position: absolute`
 * positioning, signed `CGAffineTransform` application, `zPosition` / subview z-order stacking,
 * and `sizeThatFits(...)` measurement for child `UIView`s.
 */
class UikitFlexContainerView(
    frame: CValue<CGRect> = CGRectMake(0.0, 0.0, 0.0, 0.0)
) : UIScrollView(frame = frame) {

    var flexDirection: FlexDirection = FlexDirection.COLUMN
    var justifyContent: JustifyContent = JustifyContent.START
    var alignItems: AlignItems = AlignItems.STRETCH
    var paddingInsets: EdgeInsets = EdgeInsets(0, 0, 0, 0)
    var itemGapPt: Double = 0.0
    var rowGapPt: Double? = null
    var columnGapPt: Double? = null
    var wrapLines: Boolean = false
    var isFlexDisplay: Boolean = false
    var explicitBoundsOverride: CValue<CGRect>? = null
    var isWindowRootHost: Boolean = false
    var isLayeredHost: Boolean = false
    internal var backdropChromeView: UIView? = null
        set(value) {
            field = value
            if (value != null) {
                removeLogicalChild(value)
            }
        }
    internal var onLayoutSubviewsCallback: (() -> Unit)? = null

    var overflowX: OverflowBehavior = OverflowBehavior.VISIBLE
        private set
    var overflowY: OverflowBehavior = OverflowBehavior.VISIBLE
        private set
    private var suppressImplicitClip: Boolean = false
    var onScrollListener: ((scrollX: Int, scrollY: Int) -> Unit)? = null

    internal var contentWidthPt: Double = 0.0
        private set
    internal var contentHeightPt: Double = 0.0
        private set

    internal val scrollDelegate: UikitScrollViewDelegate = UikitScrollViewDelegate()

    private val logicalChildren = mutableListOf<UIView>()
    private val preferredChildSizes = LinkedHashMap<UIView, Pair<Double, Double>>()
    private var activeResolveCtx: CssResolveContext? = null

    internal fun addManagedChild(view: UIView) {
        if (sameObjCObject(view, backdropChromeView)) return
        logicalChildren.removeAll { sameObjCObject(it, view) }
        logicalChildren.add(view)
        addSubview(view)
    }

    internal fun insertManagedChild(view: UIView, index: Int) {
        if (sameObjCObject(view, backdropChromeView)) return
        logicalChildren.removeAll { sameObjCObject(it, view) }
        val clamped = index.coerceIn(0, logicalChildren.size)
        logicalChildren.add(clamped, view)
        val nextManaged = (clamped + 1 until logicalChildren.size)
            .asSequence()
            .map { logicalChildren[it] }
            .firstOrNull { sameObjCObject(it.superview, this) }
        if (nextManaged != null) {
            insertSubview(view, belowSubview = nextManaged)
        } else {
            addSubview(view)
        }
    }

    internal fun removeManagedChild(view: UIView) {
        logicalChildren.removeAll { sameObjCObject(it, view) }
        preferredChildSizes.remove(view)
        if (sameObjCObject(view.superview, this)) {
            view.removeFromSuperview()
        }
    }

    internal fun clearManagedChildren() {
        val snapshot = logicalChildren.toList()
        logicalChildren.clear()
        for (child in snapshot) {
            preferredChildSizes.remove(child)
            if (sameObjCObject(child.superview, this)) {
                child.removeFromSuperview()
            }
        }
    }

    internal fun managedChildren(): List<UIView> = activeLogicalChildren()

    internal fun isManagedChild(view: UIView): Boolean =
        logicalChildren.any { sameObjCObject(it, view) }

    internal fun removeLogicalChild(view: UIView) {
        logicalChildren.removeAll { sameObjCObject(it, view) }
    }

    private fun activeLogicalChildren(): List<UIView> {
        logicalChildren.removeAll {
            !sameObjCObject(it.superview, this) || sameObjCObject(it, backdropChromeView)
        }
        return logicalChildren.toList()
    }

    init {
        contentInsetAdjustmentBehavior = UIScrollViewContentInsetAdjustmentBehavior.UIScrollViewContentInsetAdjustmentNever
        delegate = scrollDelegate
        scrollDelegate.onScrolled = { ox, oy, _, _ ->
            if (!allowsProgrammaticScrollX() && abs(ox) > 0.5f) {
                setContentOffset(CGPointMake(0.0, contentOffset.useContents { y }), animated = false)
            } else if (!allowsProgrammaticScrollY() && abs(oy) > 0.5f) {
                setContentOffset(CGPointMake(contentOffset.useContents { x }, 0.0), animated = false)
            } else {
                onScrollListener?.invoke(ox.roundToInt(), oy.roundToInt())
            }
        }
        applyOverflowPolicy()
    }

    fun setOverflowPolicy(
        overflowX: OverflowBehavior,
        overflowY: OverflowBehavior,
        suppressImplicitClip: Boolean = false
    ) {
        if (this.overflowX == overflowX &&
            this.overflowY == overflowY &&
            this.suppressImplicitClip == suppressImplicitClip
        ) {
            return
        }
        this.overflowX = overflowX
        this.overflowY = overflowY
        this.suppressImplicitClip = suppressImplicitClip
        applyOverflowPolicy()
        setNeedsLayout()
    }

    private fun canUserScrollX(): Boolean =
        !suppressImplicitClip && (overflowX == OverflowBehavior.AUTO || overflowX == OverflowBehavior.SCROLL)

    private fun canUserScrollY(): Boolean =
        !suppressImplicitClip && (overflowY == OverflowBehavior.AUTO || overflowY == OverflowBehavior.SCROLL)

    private fun allowsProgrammaticScrollX(): Boolean =
        !suppressImplicitClip && (overflowX == OverflowBehavior.AUTO || overflowX == OverflowBehavior.SCROLL || overflowX == OverflowBehavior.HIDDEN)

    private fun allowsProgrammaticScrollY(): Boolean =
        !suppressImplicitClip && (overflowY == OverflowBehavior.AUTO || overflowY == OverflowBehavior.SCROLL || overflowY == OverflowBehavior.HIDDEN)

    private fun applyOverflowPolicy() {
        val shouldClip = !suppressImplicitClip &&
            (overflowX != OverflowBehavior.VISIBLE || overflowY != OverflowBehavior.VISIBLE)
        clipsToBounds = shouldClip || layer.cornerRadius > 0.0
        val canScrollH = canUserScrollX()
        val canScrollV = canUserScrollY()
        scrollEnabled = canScrollH || canScrollV
        showsHorizontalScrollIndicator = canScrollH
        showsVerticalScrollIndicator = canScrollV
        alwaysBounceHorizontal = !suppressImplicitClip && overflowX == OverflowBehavior.SCROLL
        alwaysBounceVertical = !suppressImplicitClip && overflowY == OverflowBehavior.SCROLL
        if (UikitEnvironment.supportsLiquidGlassEffect()) {
            topEdgeEffect.hidden = !canScrollV
            bottomEdgeEffect.hidden = !canScrollV
            leftEdgeEffect.hidden = !canScrollH
            rightEdgeEffect.hidden = !canScrollH
        }
        syncScrollContentSizeAndClampOffset()
    }

    fun setScrollPosition(xPt: Double, yPt: Double, smooth: Boolean = false) {
        val (bw, bh) = bounds.useContents { size.width to size.height }
        val (insetTop, insetBottom, insetLeft, insetRight) = contentInset.useContents {
            doubleArrayOf(top, bottom, left, right)
        }
        val minX = -insetLeft
        val minY = -insetTop
        val maxX = if (allowsProgrammaticScrollX()) max(minX, contentWidthPt + insetRight - bw) else minX
        val maxY = if (allowsProgrammaticScrollY()) max(minY, contentHeightPt + insetBottom - bh) else minY
        val targetX = if (allowsProgrammaticScrollX()) xPt.coerceIn(minX, maxX) else minX
        val targetY = if (allowsProgrammaticScrollY()) yPt.coerceIn(minY, maxY) else minY
        setContentOffset(CGPointMake(targetX, targetY), animated = smooth)
    }

    private fun syncScrollContentSizeAndClampOffset() {
        val (bw, bh) = bounds.useContents { size.width to size.height }
        val targetW = if (allowsProgrammaticScrollX()) max(bw, contentWidthPt) else bw
        val targetH = if (allowsProgrammaticScrollY()) max(bh, contentHeightPt) else bh
        val (curCW, curCH) = contentSize.useContents { width to height }
        if (abs(curCW - targetW) > 0.5 || abs(curCH - targetH) > 0.5) {
            setContentSize(CGSizeMake(targetW, targetH))
        }
        val (ox, oy) = contentOffset.useContents { x to y }
        val (insetTop, insetBottom, insetLeft, insetRight) = contentInset.useContents {
            doubleArrayOf(top, bottom, left, right)
        }
        val minX = -insetLeft
        val minY = -insetTop
        val maxX = if (allowsProgrammaticScrollX()) max(minX, targetW + insetRight - bw) else minX
        val maxY = if (allowsProgrammaticScrollY()) max(minY, targetH + insetBottom - bh) else minY
        val clampedX = if (allowsProgrammaticScrollX()) ox.coerceIn(minX, maxX) else minX
        val clampedY = if (allowsProgrammaticScrollY()) oy.coerceIn(minY, maxY) else minY
        if (abs(ox - clampedX) > 0.5 || abs(oy - clampedY) > 0.5) {
            setContentOffset(CGPointMake(clampedX, clampedY), animated = false)
        }
    }

    override fun hitTest(point: CValue<CGPoint>, withEvent: UIEvent?): UIView? {
        val selfMeta = UikitViewLayoutRegistry.get(this)
        if (hidden || !userInteractionEnabled || selfMeta.pointerEventsNone ||
            (alpha <= 0.01 && !selfMeta.explicitPointerEventsAuto)
        ) {
            return null
        }
        if (clipsToBounds && !pointInside(point, withEvent = withEvent)) {
            return null
        }
        val ordered = subviews.filterIsInstance<UIView>().asReversed()
        for (sub in ordered) {
            if (!isManagedChild(sub) || sub.hidden || !sub.userInteractionEnabled) continue
            val subMeta = UikitViewLayoutRegistry.get(sub)
            if (subMeta.pointerEventsNone) continue
            if (sub.alpha <= 0.01 && !subMeta.explicitPointerEventsAuto) continue
            val localPoint = convertPoint(point, toView = sub)
            val hit = sub.hitTest(localPoint, withEvent = withEvent)
            if (hit != null) return hit
            if (subMeta.explicitPointerEventsAuto && sub.alpha <= 0.01 &&
                sub.pointInside(localPoint, withEvent = withEvent)
            ) {
                return sub
            }
        }
        return if (pointInside(point, withEvent = withEvent)) this else null
    }

    fun setChildPreferredSize(child: UIView, widthPt: Double, heightPt: Double) {
        preferredChildSizes[child] = widthPt to heightPt
        setNeedsLayout()
    }

    fun removeChildMetadata(child: UIView) {
        preferredChildSizes.remove(child)
    }

    override fun canBecomeFocused(): Boolean =
        UikitFocusRegistry.isEffectivelyFocusable(this) && super.canBecomeFocused()

    override fun shouldUpdateFocusInContext(context: UIFocusUpdateContext): Boolean {
        val nextView = context.nextFocusedView
        if (nextView != null && !UikitFocusRegistry.isEffectivelyFocusable(nextView)) {
            return false
        }
        return super.shouldUpdateFocusInContext(context)
    }

    override fun sizeThatFits(size: CValue<CGSize>): CValue<CGSize> {
        val prevCtx = activeResolveCtx
        if (prevCtx == null) {
            activeResolveCtx = UikitEnvironment.resolveContext()
        }
        try {
            val availW = size.useContents { width }
            val availH = size.useContents { height }
            val allowW = availW > 0.0 && availW < UIKIT_UNBOUNDED_THRESHOLD_PT
            val allowH = availH > 0.0 && availH < UIKIT_UNBOUNDED_THRESHOLD_PT
            val selfMeta = UikitViewLayoutRegistry.get(this)
            val explicitSelfW = resolveExplicitWidthPt(selfMeta, availW, allowW)
            val explicitSelfH = resolveExplicitHeightPt(selfMeta, availH, allowH)

            val padW = (paddingInsets.left + paddingInsets.right).toDouble()
            val padH = (paddingInsets.top + paddingInsets.bottom).toDouble()
            val innerAvailW = when {
                explicitSelfW != null -> max(0.0, explicitSelfW - padW)
                allowW -> max(0.0, availW - padW)
                else -> UIKIT_UNBOUNDED_MEASURE_PT
            }
            // Indefinite (`auto`) height containers MUST NOT resolve child `height: 100%` against parent viewport height.
            val innerAvailH = if (explicitSelfH != null) {
                max(0.0, explicitSelfH - padH)
            } else {
                UIKIT_UNBOUNDED_MEASURE_PT
            }

            val isRow = flexDirection == FlexDirection.ROW || flexDirection == FlexDirection.ROW_REVERSE
            val isReverse = flexDirection == FlexDirection.ROW_REVERSE || flexDirection == FlexDirection.COLUMN_REVERSE
            val visibleChildren = activeLogicalChildren()
                .filter { !it.hidden && !UikitViewLayoutRegistry.get(it).isOutOfFlow() }
            val ordered = if (isReverse) visibleChildren.asReversed() else visibleChildren

            var mainSum = 0.0
            var crossMax = 0.0
            if (ordered.isNotEmpty()) {
                val colGap = columnGapPt ?: itemGapPt
                val rGap = rowGapPt ?: itemGapPt
                if (isRow && wrapLines) {
                    val measuredW = DoubleArray(ordered.size)
                    val measuredH = DoubleArray(ordered.size)
                    val mMain = DoubleArray(ordered.size)
                    val mCross = DoubleArray(ordered.size)
                    for (i in ordered.indices) {
                        val child = ordered[i]
                        val m = UikitViewLayoutRegistry.get(child).margin
                        val fit = measureChild(
                            child = child,
                            maxWidth = innerAvailW,
                            maxHeight = innerAvailH,
                            isRowContainer = true,
                            containerAlignItems = alignItems,
                            forIntrinsicMeasure = true
                        )
                        measuredW[i] = fit.first
                        measuredH[i] = fit.second
                        mMain[i] = (m.left + m.right).toDouble()
                        mCross[i] = (m.top + m.bottom).toDouble()
                    }
                    val wrapLimitW = if (explicitSelfW != null || allowW) innerAvailW else UIKIT_UNBOUNDED_MEASURE_PT
                    val lines = packFlexLines(ordered, measuredW, measuredH, mMain, mCross, wrapLimitW, colGap)
                    mainSum = lines.maxOfOrNull { it.width } ?: 0.0
                    crossMax = if (lines.isEmpty()) 0.0 else {
                        lines.sumOf { it.height } + rGap * max(0, lines.size - 1)
                    }
                } else if (isRow) {
                    val gapPt = colGap
                    val widths = DoubleArray(ordered.size)
                    val heights = DoubleArray(ordered.size)
                    val isWeightedChild = BooleanArray(ordered.size)
                    var fixedUsedW = gapPt * max(0, ordered.size - 1)
                    var totalGrow = 0.0
                    for (i in ordered.indices) {
                        val child = ordered[i]
                        val meta = UikitViewLayoutRegistry.get(child)
                        val m = meta.margin
                        val isWeighted = meta.flexGrow > 0f && hasZeroOrPercentFlexBasis(meta)
                        isWeightedChild[i] = isWeighted
                        if (isWeighted && (explicitSelfW != null || allowW)) {
                            totalGrow += meta.flexGrow.toDouble()
                            fixedUsedW += (m.left + m.right).toDouble()
                        } else {
                            val fit = measureChild(
                                child = child,
                                maxWidth = innerAvailW,
                                maxHeight = innerAvailH,
                                isRowContainer = true,
                                containerAlignItems = alignItems,
                                forIntrinsicMeasure = true
                            )
                            widths[i] = fit.first
                            heights[i] = fit.second
                            fixedUsedW += fit.first + m.left + m.right
                        }
                    }
                    if (totalGrow > 0.0 && (explicitSelfW != null || allowW)) {
                        val availForWeighted = max(0.0, innerAvailW - fixedUsedW)
                        for (i in ordered.indices) {
                            if (!isWeightedChild[i]) continue
                            val child = ordered[i]
                            val meta = UikitViewLayoutRegistry.get(child)
                            val shareW = clampDimension(
                                availForWeighted * (meta.flexGrow.toDouble() / totalGrow),
                                meta.minWidth,
                                meta.maxWidth,
                                innerAvailW,
                                allowPercent = true
                            )
                            val fit = measureChild(
                                child = child,
                                maxWidth = shareW,
                                maxHeight = innerAvailH,
                                isRowContainer = true,
                                containerAlignItems = alignItems,
                                forIntrinsicMeasure = true
                            )
                            widths[i] = shareW
                            heights[i] = fit.second
                        }
                    }
                    mainSum = gapPt * max(0, ordered.size - 1)
                    for (i in ordered.indices) {
                        val m = UikitViewLayoutRegistry.get(ordered[i]).margin
                        mainSum += widths[i] + m.left + m.right
                        crossMax = max(crossMax, heights[i] + m.top + m.bottom)
                    }
                } else {
                    val gapPt = rGap
                    for ((index, child) in ordered.withIndex()) {
                        val m = UikitViewLayoutRegistry.get(child).margin
                        val childSize = measureChild(
                            child = child,
                            maxWidth = innerAvailW,
                            maxHeight = innerAvailH,
                            isRowContainer = false,
                            containerAlignItems = alignItems,
                            forIntrinsicMeasure = true
                        )
                        if (index > 0) mainSum += gapPt
                        mainSum += childSize.second + m.top + m.bottom
                        crossMax = max(crossMax, childSize.first + m.left + m.right)
                    }
                }
            }
            val rawW = explicitSelfW ?: ((if (isRow) mainSum else crossMax) + padW)
            val rawH = explicitSelfH ?: ((if (isRow) crossMax else mainSum) + padH)
            val clampedW = clampDimension(rawW, selfMeta.minWidth, selfMeta.maxWidth, availW, allowW)
            val clampedH = clampDimension(rawH, selfMeta.minHeight, selfMeta.maxHeight, availH, allowH)
            return CGSizeMake(clampedW, clampedH)
        } finally {
            activeResolveCtx = prevCtx
        }
    }

    override fun layoutSubviews() {
        super.layoutSubviews()
        val prevCtx = activeResolveCtx
        if (prevCtx == null) {
            activeResolveCtx = UikitEnvironment.resolveContext()
        }
        try {
            layoutSubviewsWithCachedContext()
        } finally {
            activeResolveCtx = prevCtx
        }
    }

    private fun layoutSubviewsWithCachedContext() {
        val totalW = bounds.useContents { size.width }
        val totalH = bounds.useContents { size.height }
        backdropChromeView?.let { chrome ->
            chrome.setFrame(bounds)
            if (chrome !is UIVisualEffectView || (!UikitEnvironment.supportsLiquidGlassEffect() && layer.cornerRadius > 0.0)) {
                chrome.layer.cornerRadius = layer.cornerRadius
                chrome.layer.maskedCorners = layer.maskedCorners
                chrome.clipsToBounds = clipsToBounds
            }
        }
        IosBaseNativeImpl.resolveImplForView(this)?.onContainerLayoutSubviews()
        onLayoutSubviewsCallback?.invoke()
        if (totalW <= 0.0 && totalH <= 0.0) return

        val contentX = paddingInsets.left.toDouble()
        val contentY = paddingInsets.top.toDouble()
        val contentW = max(0.0, totalW - paddingInsets.left - paddingInsets.right)
        val contentH = max(0.0, totalH - paddingInsets.top - paddingInsets.bottom)

        val visibleChildren = activeLogicalChildren().filter { !it.hidden }
        if (visibleChildren.isEmpty()) {
            updateScrollExtents(emptyList(), totalW, totalH)
            return
        }

        // Only reset non-identity transforms before assigning frames so UIKit frame geometry stays exact without redundant churn.
        for (i in visibleChildren.indices) {
            val child = visibleChildren[i]
            if (!CGAffineTransformIsIdentity(child.transform)) {
                child.transform = CGAffineTransformMakeTranslation(0.0, 0.0)
            }
        }

        val flowChildren = visibleChildren.filterNot { UikitViewLayoutRegistry.get(it).isOutOfFlow() }
        val outOfFlowChildren = visibleChildren.filter { UikitViewLayoutRegistry.get(it).isOutOfFlow() }

        val isRow = flexDirection == FlexDirection.ROW || flexDirection == FlexDirection.ROW_REVERSE
        val isReverse = flexDirection == FlexDirection.ROW_REVERSE || flexDirection == FlexDirection.COLUMN_REVERSE
        val ordered = if (isReverse) flowChildren.asReversed() else flowChildren

        val colGapPt = columnGapPt ?: itemGapPt
        val rowGapPtEff = rowGapPt ?: itemGapPt
        val gapPt = if (isRow) colGapPt else rowGapPtEff

        val selfMeta = UikitViewLayoutRegistry.get(this)
        val selfImpl = IosBaseNativeImpl.resolveImplForView(this)
        val inCustomEngine = selfImpl?.isInCustomStyleEngineSubtree() == true ||
            selfMeta.styleEngineMode == StyleEngineMode.CUSTOM
        val glassActive = !isRow && !wrapLines && !inCustomEngine &&
            ordered.isNotEmpty() && UikitEnvironment.supportsLiquidGlassEffect()
        val glassTop = if (glassActive) selfMeta.inheritedGlassOverlayTopPt.coerceAtLeast(0.0) else 0.0
        val glassBottom = if (glassActive) selfMeta.inheritedGlassOverlayBottomPt.coerceAtLeast(0.0) else 0.0
        val glassLeft = if (glassActive) selfMeta.inheritedGlassOverlayLeftPt.coerceAtLeast(0.0) else 0.0
        val glassRight = if (glassActive) selfMeta.inheritedGlassOverlayRightPt.coerceAtLeast(0.0) else 0.0
        val effectiveContentX = contentX + glassLeft
        val effectiveContentW = max(0.0, contentW - glassLeft - glassRight)

        val intrinsicWidths = DoubleArray(ordered.size)
        val measuredWidths = DoubleArray(ordered.size)
        val measuredHeights = DoubleArray(ordered.size)
        val marginMains = DoubleArray(ordered.size)
        val marginCrosses = DoubleArray(ordered.size)

        val availableMain = if (isRow) contentW else max(0.0, contentH - glassTop - glassBottom)
        val availableCross = if (isRow) contentH else effectiveContentW

        for (i in ordered.indices) {
            val child = ordered[i]
            val childMeta = UikitViewLayoutRegistry.get(child)
            val m = childMeta.margin
            marginMains[i] = if (isRow) (m.left + m.right).toDouble() else (m.top + m.bottom).toDouble()
            marginCrosses[i] = if (isRow) (m.top + m.bottom).toDouble() else (m.left + m.right).toDouble()

            if (!isRow) {
                val effAlign = effectiveChildAlign(childMeta.alignSelf, alignItems)
                val explicitCross = resolveExplicitWidthPt(childMeta, effectiveContentW, effectiveContentW > 0.0)
                val targetCrossW = if (explicitCross != null) {
                    explicitCross
                } else if (effAlign == AlignItems.STRETCH && preferredChildSizes[child] == null) {
                    clampDimension(
                        max(0.0, effectiveContentW - m.left - m.right),
                        childMeta.minWidth,
                        childMeta.maxWidth,
                        effectiveContentW,
                        allowPercent = true
                    )
                } else {
                    null
                }
                val fit = measureChild(
                    child = child,
                    maxWidth = targetCrossW ?: effectiveContentW,
                    maxHeight = availableMain,
                    isRowContainer = false,
                    containerAlignItems = effAlign,
                    forIntrinsicMeasure = targetCrossW == null
                )
                measuredWidths[i] = targetCrossW ?: fit.first
                intrinsicWidths[i] = measuredWidths[i]
                measuredHeights[i] = resolveFlexBasisPtOrNull(childMeta, availableMain) ?: fit.second
            } else {
                val fit = measureChild(
                    child = child,
                    maxWidth = contentW,
                    maxHeight = contentH,
                    isRowContainer = true,
                    containerAlignItems = alignItems,
                    forIntrinsicMeasure = true
                )
                intrinsicWidths[i] = fit.first
                measuredWidths[i] = resolveFlexBasisPtOrNull(childMeta, availableMain) ?: fit.first
                measuredHeights[i] = fit.second
            }
        }

        if (isRow && wrapLines && ordered.isNotEmpty()) {
            val lines = packFlexLines(ordered, measuredWidths, measuredHeights, marginMains, marginCrosses, contentW, colGapPt)
            var yCursor = 0.0
            for (line in lines) {
                val lineFree = max(0.0, contentW - line.width)
                var xCursor = when (justifyContent) {
                    JustifyContent.CENTER -> lineFree / 2.0
                    JustifyContent.END -> lineFree
                    JustifyContent.AROUND -> if (line.indices.isNotEmpty()) lineFree / (line.indices.size * 2.0) else 0.0
                    JustifyContent.EVENLY -> lineFree / (line.indices.size + 1.0)
                    else -> 0.0
                }
                val extraGap = when (justifyContent) {
                    JustifyContent.BETWEEN -> if (line.indices.size > 1) lineFree / (line.indices.size - 1) else 0.0
                    JustifyContent.AROUND -> if (line.indices.isNotEmpty()) lineFree / line.indices.size else 0.0
                    JustifyContent.EVENLY -> lineFree / (line.indices.size + 1.0)
                    else -> 0.0
                }
                for (idx in line.indices) {
                    val child = ordered[idx]
                    val meta = UikitViewLayoutRegistry.get(child)
                    val m = meta.margin
                    val effAlign = effectiveChildAlign(meta.alignSelf, alignItems)
                    val childW = measuredWidths[idx]
                    val explicitCross = resolveExplicitHeightPt(meta, line.height, line.height > 0.0)
                    val h = if (effAlign == AlignItems.STRETCH &&
                        preferredChildSizes[child] == null &&
                        explicitCross == null &&
                        (child is UikitFlexContainerView || meta.fillMaxHeight)
                    ) {
                        clampDimension(max(0.0, line.height - m.top - m.bottom), meta.minHeight, meta.maxHeight, line.height, true)
                    } else {
                        measuredHeights[idx]
                    }
                    val yOff = when (effAlign) {
                        AlignItems.CENTER -> (line.height - h) / 2.0
                        AlignItems.END -> line.height - h - m.bottom
                        else -> m.top.toDouble()
                    }
                    assignChildFrameAndInvalidateIfNeeded(
                        child,
                        CGRectMake(contentX + xCursor + m.left, contentY + yCursor + yOff, childW, h)
                    )
                    xCursor += childW + m.left + m.right + colGapPt + extraGap
                }
                yCursor += line.height + rowGapPtEff
            }
            layoutOutOfFlowChildren(outOfFlowChildren, totalW, totalH)
            applyZOrderAndTransforms(visibleChildren)
            updateScrollExtents(visibleChildren, totalW, totalH)
            return
        }

        val totalMarginMain = marginMains.sum()
        val totalGapMain = gapPt * max(0, ordered.size - 1)
        val initialMainItems = (0 until ordered.size).sumOf { if (isRow) measuredWidths[it] else measuredHeights[it] }
        var freeMain = availableMain - initialMainItems - totalMarginMain - totalGapMain

        // Flex grow distribution with iterative clamp redistribution
        if (freeMain > 0.5 && ordered.isNotEmpty()) {
            val frozen = BooleanArray(ordered.size)
            var remainingGrowFree = freeMain
            repeat(4) {
                if (remainingGrowFree <= 0.5) return@repeat
                val activeGrow = ordered.indices.sumOf { i ->
                    if (frozen[i]) 0.0 else UikitViewLayoutRegistry.get(ordered[i]).flexGrow.coerceAtLeast(0f).toDouble()
                }
                if (activeGrow <= 0.0) return@repeat
                var clampedAny = false
                var consumed = 0.0
                for (i in ordered.indices) {
                    if (frozen[i]) continue
                    val child = ordered[i]
                    val meta = UikitViewLayoutRegistry.get(child)
                    val g = meta.flexGrow.toDouble()
                    if (g <= 0.0) continue
                    val delta = remainingGrowFree * (g / activeGrow)
                    if (isRow) {
                        val target = measuredWidths[i] + delta
                        val clamped = clampDimension(target, meta.minWidth, meta.maxWidth, contentW, allowPercent = true)
                        consumed += clamped - measuredWidths[i]
                        measuredWidths[i] = clamped
                        if (abs(clamped - target) > 0.25) {
                            frozen[i] = true
                            clampedAny = true
                        }
                    } else {
                        val target = measuredHeights[i] + delta
                        val clamped = clampDimension(target, meta.minHeight, meta.maxHeight, availableMain, allowPercent = true)
                        consumed += clamped - measuredHeights[i]
                        measuredHeights[i] = clamped
                        if (abs(clamped - target) > 0.25) {
                            frozen[i] = true
                            clampedAny = true
                        }
                    }
                }
                remainingGrowFree = max(0.0, remainingGrowFree - consumed)
                if (!clampedAny) return@repeat
            }
            val newMainItems = (0 until ordered.size).sumOf { if (isRow) measuredWidths[it] else measuredHeights[it] }
            freeMain = max(0.0, availableMain - newMainItems - totalMarginMain - totalGapMain)
        } else if (freeMain < -0.5 && ordered.isNotEmpty()) {
            val mainScrolls = if (isRow) canUserScrollX() else canUserScrollY()
            if (!mainScrolls && isFlexDisplay) {
                var remainingOverflow = -freeMain
                // Pass 1 preserves whiteSpaceNowrap unweighted controls; Pass 2 shrinks everything if still overflowing.
                for (pass in 0..1) {
                    if (remainingOverflow <= 0.5) break
                    val totalShrinkWeight = ordered.indices.sumOf { i ->
                        val meta = UikitViewLayoutRegistry.get(ordered[i])
                        val s = meta.flexShrink.coerceAtLeast(0f).toDouble()
                        if (s <= 0.0) return@sumOf 0.0
                        val minFloor = resolveShrinkMinFloor(meta, intrinsicWidths[i], availableMain, isRow, protectNowrap = (pass == 0))
                        val cur = if (isRow) measuredWidths[i] else measuredHeights[i]
                        if (cur <= minFloor + 0.25) 0.0 else s * max(1.0, cur - minFloor)
                    }
                    if (totalShrinkWeight <= 0.0) continue
                    var reduced = 0.0
                    for (i in ordered.indices) {
                        val meta = UikitViewLayoutRegistry.get(ordered[i])
                        val s = meta.flexShrink.coerceAtLeast(0f).toDouble()
                        if (s <= 0.0) continue
                        val minFloor = resolveShrinkMinFloor(meta, intrinsicWidths[i], availableMain, isRow, protectNowrap = (pass == 0))
                        val cur = if (isRow) measuredWidths[i] else measuredHeights[i]
                        if (cur <= minFloor + 0.25) continue
                        val capacity = s * max(1.0, cur - minFloor)
                        val share = remainingOverflow * (capacity / totalShrinkWeight)
                        val next = max(minFloor, cur - share)
                        reduced += (cur - next)
                        if (isRow) {
                            measuredWidths[i] = next
                        } else {
                            measuredHeights[i] = next
                        }
                    }
                    remainingOverflow = max(0.0, remainingOverflow - reduced)
                }
                val newMainItems = (0 until ordered.size).sumOf { if (isRow) measuredWidths[it] else measuredHeights[it] }
                freeMain = max(0.0, availableMain - newMainItems - totalMarginMain - totalGapMain)
            } else {
                freeMain = 0.0
            }
        } else {
            freeMain = max(0.0, freeMain)
        }

        // In ROW containers, re-measure child heights if width changed significantly after grow/shrink.
        if (isRow) {
            for (i in ordered.indices) {
                val child = ordered[i]
                val childMeta = UikitViewLayoutRegistry.get(child)
                if (preferredChildSizes[child] == null &&
                    resolveExplicitHeightPt(childMeta, contentH, contentH > 0.0) == null &&
                    abs(measuredWidths[i] - intrinsicWidths[i]) > 0.5 &&
                    measuredWidths[i] > 0.5
                ) {
                    val remeasured = measureChild(
                        child = child,
                        maxWidth = measuredWidths[i],
                        maxHeight = UIKIT_UNBOUNDED_MEASURE_PT,
                        isRowContainer = true,
                        containerAlignItems = effectiveChildAlign(childMeta.alignSelf, alignItems),
                        forIntrinsicMeasure = true
                    )
                    measuredHeights[i] = remeasured.second
                }
            }
        }

        var cursor = glassTop + when (justifyContent) {
            JustifyContent.CENTER -> freeMain / 2.0
            JustifyContent.END -> freeMain
            JustifyContent.AROUND -> if (ordered.isNotEmpty()) freeMain / (ordered.size * 2.0) else 0.0
            JustifyContent.EVENLY -> freeMain / (ordered.size + 1.0)
            else -> 0.0
        }
        val extraGap = when (justifyContent) {
            JustifyContent.BETWEEN -> if (ordered.size > 1) freeMain / (ordered.size - 1) else 0.0
            JustifyContent.AROUND -> if (ordered.isNotEmpty()) freeMain / ordered.size else 0.0
            JustifyContent.EVENLY -> freeMain / (ordered.size + 1.0)
            else -> 0.0
        }

        if (isRow) {
            val rowGlassPropagate = !wrapLines && !inCustomEngine && UikitEnvironment.supportsLiquidGlassEffect()
            val rowTop = if (rowGlassPropagate) selfMeta.inheritedGlassOverlayTopPt.coerceAtLeast(0.0) else 0.0
            val rowBottom = if (rowGlassPropagate) selfMeta.inheritedGlassOverlayBottomPt.coerceAtLeast(0.0) else 0.0
            val rowLeft = if (rowGlassPropagate) selfMeta.inheritedGlassOverlayLeftPt.coerceAtLeast(0.0) else 0.0
            val rowRight = if (rowGlassPropagate) selfMeta.inheritedGlassOverlayRightPt.coerceAtLeast(0.0) else 0.0
            val hasRowGlass = rowTop > 0.0 || rowBottom > 0.0 || rowLeft > 0.0 || rowRight > 0.0
            for (i in ordered.indices) {
                val child = ordered[i]
                val childMeta = UikitViewLayoutRegistry.get(child)
                val m = childMeta.margin
                val effAlign = effectiveChildAlign(childMeta.alignSelf, alignItems)
                val childW = measuredWidths[i]
                val childH = measuredHeights[i]
                val explicitCross = resolveExplicitHeightPt(childMeta, contentH, contentH > 0.0)
                val shouldStretchChild = effAlign == AlignItems.STRETCH &&
                    preferredChildSizes[child] == null &&
                    (child is UikitFlexContainerView || childMeta.fillMaxHeight || explicitCross != null)
                val h = if (shouldStretchChild && (explicitCross == null || childMeta.fillMaxHeight)) {
                    clampDimension(
                        max(0.0, contentH - m.top - m.bottom),
                        childMeta.minHeight,
                        childMeta.maxHeight,
                        contentH,
                        allowPercent = true
                    )
                } else {
                    explicitCross ?: childH
                }
                val yOff = when (effAlign) {
                    AlignItems.CENTER -> (contentH - h) / 2.0
                    AlignItems.END -> contentH - h - m.bottom
                    else -> m.top.toDouble()
                }
                val x = contentX + cursor + m.left
                val targetLeft = if (i == 0) rowLeft else 0.0
                val targetRight = if (i == ordered.lastIndex) rowRight else 0.0
                val directScroll = hasRowGlass && isScrollableChild(child)
                val wrapperScroll = hasRowGlass && !directScroll && child !is UikitTabContentHostView && hasDescendantScrollable(child)
                val overlayChanged = when {
                    directScroll -> applyAutoGlassContentInsets(child, rowTop, rowBottom, targetLeft, targetRight)
                    wrapperScroll -> applyInheritedGlassOverlay(child, rowTop, rowBottom, targetLeft, targetRight)
                    else -> {
                        clearStaleGlassInsetsIfNeeded(child)
                        false
                    }
                }
                assignChildFrameAndInvalidateIfNeeded(
                    child,
                    CGRectMake(x, contentY + yOff, childW, h),
                    forceRelayout = overlayChanged
                )
                if (directScroll) {
                    syncGlassContentInsetsForView(child)
                }
                cursor += childW + m.left + m.right + gapPt + extraGap
            }
            layoutOutOfFlowChildren(outOfFlowChildren, totalW, totalH)
            applyZOrderAndTransforms(visibleChildren)
            updateScrollExtents(visibleChildren, totalW, totalH)
            return
        }

        val childXs = DoubleArray(ordered.size)
        val childYs = DoubleArray(ordered.size)
        val childWs = DoubleArray(ordered.size)
        val childHs = DoubleArray(ordered.size)
        for (i in ordered.indices) {
            val child = ordered[i]
            val childMeta = UikitViewLayoutRegistry.get(child)
            val m = childMeta.margin
            val effAlign = effectiveChildAlign(childMeta.alignSelf, alignItems)
            val childW = measuredWidths[i]
            val childH = measuredHeights[i]
            val explicitCross = resolveExplicitWidthPt(childMeta, effectiveContentW, effectiveContentW > 0.0)
            val w = if (effAlign == AlignItems.STRETCH &&
                preferredChildSizes[child] == null &&
                (explicitCross == null || childMeta.fillMaxWidth)
            ) {
                clampDimension(
                    max(0.0, effectiveContentW - m.left - m.right),
                    childMeta.minWidth,
                    childMeta.maxWidth,
                    effectiveContentW,
                    allowPercent = true
                )
            } else {
                childW
            }
            val xOff = when (effAlign) {
                AlignItems.CENTER -> (effectiveContentW - w) / 2.0
                AlignItems.END -> effectiveContentW - w - m.right
                else -> m.left.toDouble()
            }
            childXs[i] = effectiveContentX + xOff
            childYs[i] = contentY + cursor + m.top
            childWs[i] = w
            childHs[i] = childH
            cursor += childH + m.top + m.bottom + gapPt + extraGap
        }

        var underlapIdx = -1
        var underlapIsDirectScroll = false
        var underlapLeadingAllGlass = false
        var underlapTrailingAllGlass = false
        val hasInheritedGlassOverlay = glassTop > 0.0 || glassBottom > 0.0 || glassLeft > 0.0 || glassRight > 0.0
        if (glassActive) {
            for (i in ordered.indices) {
                val child = ordered[i]
                val meta = UikitViewLayoutRegistry.get(child)
                val isFlexible = meta.flexGrow > 0f || meta.fillMaxHeight || ordered.size == 1
                if (!isFlexible) continue
                val directScroll = isScrollableChild(child)
                val wrapperScroll = !directScroll && (hasDescendantScrollable(child) || (child is UikitTabContentHostView && hasInheritedGlassOverlay))
                if (!directScroll && !wrapperScroll) continue
                val leadingAllGlass = (0 until i).all { j -> isFloatingGlassChrome(ordered[j]) }
                val trailingAllGlass = (i + 1 until ordered.size).all { j -> isFloatingGlassChrome(ordered[j]) }
                if (!leadingAllGlass && !trailingAllGlass) continue
                if ((leadingAllGlass && i > 0) || (trailingAllGlass && i < ordered.lastIndex) || hasInheritedGlassOverlay) {
                    underlapIdx = i
                    underlapIsDirectScroll = directScroll
                    underlapLeadingAllGlass = leadingAllGlass
                    underlapTrailingAllGlass = trailingAllGlass
                    break
                }
            }
        }

        if (underlapIdx >= 0) {
            val leadingAllGlass = underlapLeadingAllGlass
            val trailingAllGlass = underlapTrailingAllGlass
            val normalTopY = childYs[underlapIdx]
            val extendedTopY = if (leadingAllGlass) 0.0 else normalTopY
            val autoTop = if (leadingAllGlass) {
                max(0.0, normalTopY)
            } else {
                0.0
            }
            val hasTrailingGlass = trailingAllGlass && (underlapIdx < ordered.lastIndex || glassBottom > 0.0)
            val extendedBottomY = if (hasTrailingGlass) {
                totalH
            } else {
                normalTopY + childHs[underlapIdx]
            }
            val autoBottom = when {
                trailingAllGlass && underlapIdx < ordered.lastIndex -> {
                    var lowestTrailingY = totalH
                    for (j in underlapIdx + 1 until ordered.size) {
                        if (childYs[j] < lowestTrailingY) {
                            lowestTrailingY = childYs[j]
                        }
                    }
                    max(0.0, (totalH - lowestTrailingY) + max(gapPt, 8.0))
                }
                trailingAllGlass && glassBottom > 0.0 -> glassBottom + paddingInsets.bottom.toDouble()
                else -> 0.0
            }

            childYs[underlapIdx] = extendedTopY
            childHs[underlapIdx] = max(0.0, extendedBottomY - extendedTopY)

            val targetChild = ordered[underlapIdx]
            val padLeft = paddingInsets.left.toDouble()
            val padRight = paddingInsets.right.toDouble()
            val targetIsIosScrollView = underlapIsDirectScroll &&
                (IosBaseNativeImpl.resolveImplForView(targetChild) is IosScrollViewImpl)
            val shouldBleedHorizontally = targetIsIosScrollView &&
                (padLeft > 0.0 || padRight > 0.0 || glassLeft > 0.0 || glassRight > 0.0) &&
                childWs[underlapIdx] >= effectiveContentW - 1.0
            val autoLeft = if (shouldBleedHorizontally) padLeft + glassLeft else 0.0
            val autoRight = if (shouldBleedHorizontally) padRight + glassRight else 0.0
            if (shouldBleedHorizontally) {
                childXs[underlapIdx] = 0.0
                childWs[underlapIdx] = totalW
            }

            val targetIsTabContentHost = targetChild is UikitTabContentHostView
            val prevMeta = UikitViewLayoutRegistry.get(targetChild)
            val targetNeedsRelay = if (targetIsTabContentHost) {
                // IosTabContainerImpl composes parent + own tab bar overlay directly onto tabContentHost.
                false
            } else if (underlapIsDirectScroll) {
                abs(prevMeta.autoGlassContentInsetTopPt - autoTop) > 0.25 ||
                    abs(prevMeta.autoGlassContentInsetBottomPt - autoBottom) > 0.25 ||
                    abs(prevMeta.autoGlassContentInsetLeftPt - autoLeft) > 0.25 ||
                    abs(prevMeta.autoGlassContentInsetRightPt - autoRight) > 0.25
            } else {
                abs(prevMeta.inheritedGlassOverlayTopPt - autoTop) > 0.25 ||
                    abs(prevMeta.inheritedGlassOverlayBottomPt - autoBottom) > 0.25 ||
                    abs(prevMeta.inheritedGlassOverlayLeftPt - autoLeft) > 0.25 ||
                    abs(prevMeta.inheritedGlassOverlayRightPt - autoRight) > 0.25
            }
            if (!targetIsTabContentHost && targetNeedsRelay) {
                UikitViewLayoutRegistry.update(targetChild) {
                    if (underlapIsDirectScroll) {
                        it.copy(
                            autoGlassContentInsetTopPt = autoTop,
                            autoGlassContentInsetBottomPt = autoBottom,
                            autoGlassContentInsetLeftPt = autoLeft,
                            autoGlassContentInsetRightPt = autoRight
                        )
                    } else {
                        it.copy(
                            inheritedGlassOverlayTopPt = autoTop,
                            inheritedGlassOverlayBottomPt = autoBottom,
                            inheritedGlassOverlayLeftPt = autoLeft,
                            inheritedGlassOverlayRightPt = autoRight
                        )
                    }
                }
            }

            for (i in ordered.indices) {
                val child = ordered[i]
                if (i != underlapIdx) {
                    clearStaleGlassInsetsIfNeeded(child)
                }
                assignChildFrameAndInvalidateIfNeeded(
                    child,
                    CGRectMake(childXs[i], childYs[i], childWs[i], childHs[i]),
                    forceRelayout = (i == underlapIdx && targetNeedsRelay)
                )
                if (i == underlapIdx && underlapIsDirectScroll) {
                    syncGlassContentInsetsForView(child)
                }
            }

            layoutOutOfFlowChildren(outOfFlowChildren, totalW, totalH)
            applyZOrderAndTransforms(visibleChildren)
            // Keep leading and trailing floating glass siblings above the underlapping scrollable layer.
            val targetZ = UikitViewLayoutRegistry.get(targetChild).zIndex
            for (i in ordered.indices) {
                if (i != underlapIdx && isFloatingGlassChrome(ordered[i]) &&
                    UikitViewLayoutRegistry.get(ordered[i]).zIndex >= targetZ
                ) {
                    bringSubviewToFront(ordered[i])
                }
            }
            updateScrollExtents(visibleChildren, totalW, totalH)
            return
        }

        for (i in ordered.indices) {
            val child = ordered[i]
            clearStaleGlassInsetsIfNeeded(child)
            assignChildFrameAndInvalidateIfNeeded(
                child,
                CGRectMake(childXs[i], childYs[i], childWs[i], childHs[i])
            )
        }

        layoutOutOfFlowChildren(outOfFlowChildren, totalW, totalH)
        applyZOrderAndTransforms(visibleChildren)
        updateScrollExtents(visibleChildren, totalW, totalH)
    }

    private fun isScrollableChild(v: UIView): Boolean {
        val impl = IosBaseNativeImpl.resolveImplForView(v)
        if (impl?.participatesInGlassUnderscroll == true ||
            impl is IosScrollViewImpl ||
            impl is IosLazyListImpl ||
            impl is IosLazyGridImpl
        ) {
            return true
        }
        if (v is IosScrollViewImpl.ScrollHostView || v is UICollectionView) {
            return true
        }
        if (v is UikitFlexContainerView) {
            return v.overflowY == OverflowBehavior.AUTO || v.overflowY == OverflowBehavior.SCROLL
        }
        return v is UIScrollView && v.scrollEnabled
    }

    private fun isFloatingGlassChrome(v: UIView): Boolean {
        if (v.hidden) return false
        val impl = IosBaseNativeImpl.resolveImplForView(v)
        if (impl?.isFloatingGlassChrome == true) {
            return true
        }
        if (impl is IosCardImpl ||
            impl is IosScrollViewImpl ||
            impl is IosLazyListImpl ||
            impl is IosLazyGridImpl ||
            impl is IosTextInputImpl ||
            impl is IosStyledTextInputImpl ||
            impl is IosTextImpl ||
            impl is IosImageImpl
        ) {
            return false
        }
        if (v is UIButton) {
            return impl is IosButtonImpl || impl is IosSelectImpl || (impl == null && v.configuration != null)
        }
        if (v is UISegmentedControl || v is UITabBar) {
            return true
        }
        if (v is UikitFlexContainerView) {
            if (impl is IosStyledContainerImpl) return false
            if (v.backdropChromeView != null || v.layer.borderWidth > 0.0) return false
            val bg = v.backgroundColor
            if (bg != null && bg != UIColor.clearColor) return false
            if (v.overflowY == OverflowBehavior.AUTO || v.overflowY == OverflowBehavior.SCROLL) return false
            var hasInteractiveGlass = false
            for (subView in v.activeLogicalChildren()) {
                if (subView.hidden) continue
                if (subView is UikitFlexContainerView &&
                    subView.activeLogicalChildren().none { !it.hidden } &&
                    (subView.backgroundColor == null || subView.backgroundColor == UIColor.clearColor) &&
                    subView.backdropChromeView == null
                ) {
                    continue
                }
                if (!isFloatingGlassChrome(subView)) return false
                hasInteractiveGlass = true
            }
            return hasInteractiveGlass
        }
        return false
    }

    private fun isFullBleedFillOutOfFlowChild(meta: UikitNodeLayoutMetadata): Boolean {
        if (!meta.isOutOfFlow()) return false
        val topZero = meta.top == null || abs(resolveCssLengthPtOrNull(meta.top, 100.0, true) ?: -1.0) <= 0.5
        val leftZero = meta.left == null || abs(resolveCssLengthPtOrNull(meta.left, 100.0, true) ?: -1.0) <= 0.5
        val bottomZero = meta.bottom != null && abs(resolveCssLengthPtOrNull(meta.bottom, 100.0, true) ?: -1.0) <= 0.5
        val rightZero = meta.right != null && abs(resolveCssLengthPtOrNull(meta.right, 100.0, true) ?: -1.0) <= 0.5
        val fillsH = meta.fillMaxHeight ||
            (meta.top != null && topZero && bottomZero) ||
            (meta.height != null &&
                abs((resolveCssLengthPtOrNull(meta.height, 1000.0, true) ?: 0.0) - 1000.0) <= 1.0 &&
                abs((resolveCssLengthPtOrNull(meta.height, 500.0, true) ?: 0.0) - 500.0) <= 1.0)
        val fillsW = meta.fillMaxWidth ||
            (meta.left != null && leftZero && rightZero) ||
            (meta.width != null &&
                abs((resolveCssLengthPtOrNull(meta.width, 1000.0, true) ?: 0.0) - 1000.0) <= 1.0 &&
                abs((resolveCssLengthPtOrNull(meta.width, 500.0, true) ?: 0.0) - 500.0) <= 1.0)
        return topZero && leftZero && fillsH && fillsW
    }

    private fun hasDescendantScrollable(v: UIView): Boolean {
        if (isScrollableChild(v)) return true
        val impl = IosBaseNativeImpl.resolveImplForView(v)
        if (impl is IosTabContainerImpl) return true
        if (v is UikitTabContentHostView) {
            val activeTabView = v.subviews.filterIsInstance<UIView>().firstOrNull { !it.hidden }
                ?: return false
            return hasDescendantScrollable(activeTabView)
        }
        if (v !is UikitFlexContainerView) return false
        if (impl is IosCardImpl || impl is IosStyledContainerImpl) return false
        if (v.backdropChromeView != null) return false
        val subs = v.activeLogicalChildren().filter { !it.hidden }
        if (subs.isEmpty()) return false
        val vIsRow = v.flexDirection == FlexDirection.ROW || v.flexDirection == FlexDirection.ROW_REVERSE
        for (i in subs.indices) {
            val sub = subs[i]
            val meta = UikitViewLayoutRegistry.get(sub)
            if (meta.isOutOfFlow()) {
                if (isFullBleedFillOutOfFlowChild(meta) && hasDescendantScrollable(sub)) {
                    return true
                }
                continue
            }
            if (vIsRow && !v.wrapLines) {
                if (hasDescendantScrollable(sub)) return true
                continue
            }
            val isFlexible = meta.flexGrow > 0f || meta.fillMaxHeight || subs.size == 1
            if (isFlexible && hasDescendantScrollable(sub)) {
                val leadingOk = (0 until i).all { j ->
                    UikitViewLayoutRegistry.get(subs[j]).isOutOfFlow() || isFloatingGlassChrome(subs[j])
                }
                val trailingOk = (i + 1 until subs.size).all { j ->
                    UikitViewLayoutRegistry.get(subs[j]).isOutOfFlow() || isFloatingGlassChrome(subs[j])
                }
                if (leadingOk || trailingOk) return true
            }
        }
        return false
    }

    private fun applyAutoGlassContentInsets(
        view: UIView,
        top: Double,
        bottom: Double,
        left: Double,
        right: Double
    ): Boolean {
        val prevMeta = UikitViewLayoutRegistry.get(view)
        val changed = abs(prevMeta.autoGlassContentInsetTopPt - top) > 0.25 ||
            abs(prevMeta.autoGlassContentInsetBottomPt - bottom) > 0.25 ||
            abs(prevMeta.autoGlassContentInsetLeftPt - left) > 0.25 ||
            abs(prevMeta.autoGlassContentInsetRightPt - right) > 0.25 ||
            prevMeta.inheritedGlassOverlayTopPt != 0.0 ||
            prevMeta.inheritedGlassOverlayBottomPt != 0.0 ||
            prevMeta.inheritedGlassOverlayLeftPt != 0.0 ||
            prevMeta.inheritedGlassOverlayRightPt != 0.0
        if (changed) {
            UikitViewLayoutRegistry.update(view) {
                it.copy(
                    autoGlassContentInsetTopPt = top,
                    autoGlassContentInsetBottomPt = bottom,
                    autoGlassContentInsetLeftPt = left,
                    autoGlassContentInsetRightPt = right,
                    inheritedGlassOverlayTopPt = 0.0,
                    inheritedGlassOverlayBottomPt = 0.0,
                    inheritedGlassOverlayLeftPt = 0.0,
                    inheritedGlassOverlayRightPt = 0.0
                )
            }
        }
        return changed
    }

    private fun applyInheritedGlassOverlay(
        view: UIView,
        top: Double,
        bottom: Double,
        left: Double,
        right: Double
    ): Boolean {
        val prevMeta = UikitViewLayoutRegistry.get(view)
        val changed = abs(prevMeta.inheritedGlassOverlayTopPt - top) > 0.25 ||
            abs(prevMeta.inheritedGlassOverlayBottomPt - bottom) > 0.25 ||
            abs(prevMeta.inheritedGlassOverlayLeftPt - left) > 0.25 ||
            abs(prevMeta.inheritedGlassOverlayRightPt - right) > 0.25
        if (changed) {
            UikitViewLayoutRegistry.update(view) {
                it.copy(
                    inheritedGlassOverlayTopPt = top,
                    inheritedGlassOverlayBottomPt = bottom,
                    inheritedGlassOverlayLeftPt = left,
                    inheritedGlassOverlayRightPt = right
                )
            }
        }
        return changed
    }

    private fun clearStaleGlassInsetsIfNeeded(view: UIView) {
        if (view is UikitTabContentHostView) return
        val meta = UikitViewLayoutRegistry.get(view)
        if (meta.autoGlassContentInsetTopPt != 0.0 ||
            meta.autoGlassContentInsetBottomPt != 0.0 ||
            meta.autoGlassContentInsetLeftPt != 0.0 ||
            meta.autoGlassContentInsetRightPt != 0.0 ||
            meta.inheritedGlassOverlayTopPt != 0.0 ||
            meta.inheritedGlassOverlayBottomPt != 0.0 ||
            meta.inheritedGlassOverlayLeftPt != 0.0 ||
            meta.inheritedGlassOverlayRightPt != 0.0
        ) {
            UikitViewLayoutRegistry.update(view) {
                it.copy(
                    autoGlassContentInsetTopPt = 0.0,
                    autoGlassContentInsetBottomPt = 0.0,
                    autoGlassContentInsetLeftPt = 0.0,
                    autoGlassContentInsetRightPt = 0.0,
                    inheritedGlassOverlayTopPt = 0.0,
                    inheritedGlassOverlayBottomPt = 0.0,
                    inheritedGlassOverlayLeftPt = 0.0,
                    inheritedGlassOverlayRightPt = 0.0
                )
            }
            syncGlassContentInsetsForView(view)
        }
    }

    private fun syncGlassContentInsetsForView(view: UIView) {
        val impl = IosBaseNativeImpl.resolveImplForView(view)
        impl?.syncGlassContentInsetsIfNeeded()
        if (view is UikitFlexContainerView &&
            impl !is IosScrollViewImpl &&
            impl !is IosLazyListImpl &&
            impl !is IosLazyGridImpl &&
            (view.overflowY == OverflowBehavior.AUTO || view.overflowY == OverflowBehavior.SCROLL)
        ) {
            syncUikitScrollViewGlassContentInsets(view)
        }
    }

    private fun hasZeroOrPercentFlexBasis(meta: UikitNodeLayoutMetadata): Boolean {
        val basis = meta.flexBasis ?: return false
        return !basis.isKeyword
    }

    private fun resolveFlexBasisPtOrNull(meta: UikitNodeLayoutMetadata, availableMain: Double): Double? {
        val basis = meta.flexBasis ?: return null
        if (basis.isKeyword) return null
        val allowPercent = availableMain > 0.0 && availableMain < UIKIT_UNBOUNDED_THRESHOLD_PT
        val raw = resolveCssLengthPtOrNull(basis, availableMain, allowPercent) ?: return null
        val minLen = if (flexDirection == FlexDirection.ROW || flexDirection == FlexDirection.ROW_REVERSE) meta.minWidth else meta.minHeight
        val maxLen = if (flexDirection == FlexDirection.ROW || flexDirection == FlexDirection.ROW_REVERSE) meta.maxWidth else meta.maxHeight
        return clampDimension(raw, minLen, maxLen, availableMain, allowPercent)
    }

    private fun resolveShrinkMinFloor(
        meta: UikitNodeLayoutMetadata,
        intrinsicWidth: Double,
        availableMain: Double,
        isRow: Boolean,
        protectNowrap: Boolean
    ): Double {
        val explicitMin = resolveCssLengthPtOrNull(
            if (isRow) meta.minWidth else meta.minHeight,
            availableMain,
            allowPercent = availableMain > 0.0
        )
        if (explicitMin != null) return max(0.0, explicitMin)
        if (protectNowrap && isRow && meta.whiteSpaceNowrap && meta.flexGrow <= 0f) {
            return min(intrinsicWidth, availableMain)
        }
        return 0.0
    }

    private fun packFlexLines(
        ordered: List<UIView>,
        measuredW: DoubleArray,
        measuredH: DoubleArray,
        marginMain: DoubleArray,
        marginCross: DoubleArray,
        maxLineW: Double,
        colGap: Double
    ): List<UikitFlexLine> {
        val lines = mutableListOf<UikitFlexLine>()
        var currentIndices = mutableListOf<Int>()
        var curW = 0.0
        var curH = 0.0
        val limit = if (maxLineW < UIKIT_UNBOUNDED_THRESHOLD_PT) maxLineW else Double.POSITIVE_INFINITY
        for (i in ordered.indices) {
            val itemW = measuredW[i] + marginMain[i]
            val itemH = measuredH[i] + marginCross[i]
            val gapNeeded = if (currentIndices.isNotEmpty()) colGap else 0.0
            if (currentIndices.isNotEmpty() && curW + gapNeeded + itemW > limit + 0.5) {
                lines += UikitFlexLine(currentIndices, curW, curH)
                currentIndices = mutableListOf(i)
                curW = itemW
                curH = itemH
            } else {
                currentIndices += i
                curW += gapNeeded + itemW
                curH = max(curH, itemH)
            }
        }
        if (currentIndices.isNotEmpty()) {
            lines += UikitFlexLine(currentIndices, curW, curH)
        }
        return lines
    }

    private fun updateScrollExtents(visibleChildren: List<UIView>, totalW: Double, totalH: Double) {
        var maxRight = paddingInsets.left.toDouble()
        var maxBottom = paddingInsets.top.toDouble()
        for (child in visibleChildren) {
            val m = UikitViewLayoutRegistry.get(child).margin
            child.frame.useContents {
                maxRight = max(maxRight, origin.x + size.width + m.right)
                maxBottom = max(maxBottom, origin.y + size.height + m.bottom)
            }
        }
        contentWidthPt = max(totalW, maxRight + paddingInsets.right)
        contentHeightPt = max(totalH, maxBottom + paddingInsets.bottom)
        syncScrollContentSizeAndClampOffset()
    }

    private fun resolveContainingBlock(childPosition: CssPosition): Triple<UIView, Double, Double> {
        if (childPosition == CssPosition.FIXED) {
            if (isWindowRootHost || superview == null) return Triple(this, 0.0, 0.0)
        } else {
            val selfIsBlock = isWindowRootHost ||
                isLayeredHost ||
                UikitViewLayoutRegistry.get(this).position != CssPosition.STATIC ||
                superview !is UIView
            if (selfIsBlock) return Triple(this, 0.0, 0.0)
        }

        var offX = frame.useContents { origin.x }
        var offY = frame.useContents { origin.y }
        var cur: UIView? = superview
        while (cur != null) {
            val isWinHost = (cur as? UikitFlexContainerView)?.isWindowRootHost == true
            val isLayered = (cur as? UikitFlexContainerView)?.isLayeredHost == true
            val isPositioned = isLayered || UikitViewLayoutRegistry.get(cur).position != CssPosition.STATIC
            val next = cur.superview
            if (isWinHost || (childPosition != CssPosition.FIXED && isPositioned) || next == null) {
                return Triple(cur, offX, offY)
            }
            cur.frame.useContents {
                offX += origin.x
                offY += origin.y
            }
            cur = next
        }
        return Triple(this, 0.0, 0.0)
    }

    private fun resolveCssLengthPtOrNull(
        len: CssLength?,
        refPt: Double,
        allowPercent: Boolean = true
    ): Double? {
        if (len == null || len.isKeyword) return null
        if (!allowPercent && len.isPercentage) return null
        val baseCtx = activeResolveCtx ?: UikitEnvironment.resolveContext()
        val ctx = if (len.isPercentage) {
            baseCtx.copy(referenceBasisPx = refPt.toFloat())
        } else {
            baseCtx
        }
        return len.resolvePx(ctx)?.toDouble()?.takeIf { it.isFinite() }
    }

    private fun resolveCssLengthPt(len: CssLength, refPt: Double): Double =
        resolveCssLengthPtOrNull(len, refPt, allowPercent = true) ?: 0.0

    private fun clampDimension(
        raw: Double,
        minLen: CssLength?,
        maxLen: CssLength?,
        refPt: Double,
        allowPercent: Boolean
    ): Double {
        var out = max(0.0, raw)
        resolveCssLengthPtOrNull(maxLen, refPt, allowPercent)?.let { maxVal ->
            out = min(out, max(0.0, maxVal))
        }
        resolveCssLengthPtOrNull(minLen, refPt, allowPercent)?.let { minVal ->
            out = max(out, max(0.0, minVal))
        }
        return out
    }

    private fun effectiveMainGapPt(isRow: Boolean): Double =
        (if (isRow) columnGapPt else rowGapPt) ?: itemGapPt

    private fun effectiveChildAlign(alignSelf: AlignSelf?, containerAlign: AlignItems): AlignItems =
        when (alignSelf) {
            AlignSelf.START -> AlignItems.START
            AlignSelf.CENTER -> AlignItems.CENTER
            AlignSelf.END -> AlignItems.END
            AlignSelf.STRETCH -> AlignItems.STRETCH
            AlignSelf.BASELINE -> AlignItems.BASELINE
            AlignSelf.AUTO, null -> containerAlign
        }

    private fun resolveExplicitWidthPt(
        meta: UikitNodeLayoutMetadata,
        availW: Double,
        allowPercent: Boolean
    ): Double? {
        val raw = resolveCssLengthPtOrNull(meta.width, availW, allowPercent)
            ?: when {
                meta.fillMaxWidth && allowPercent -> (availW - meta.margin.left - meta.margin.right).coerceAtLeast(0.0)
                meta.widthFraction != null && allowPercent -> (availW * meta.widthFraction.toDouble()).coerceAtLeast(0.0)
                else -> return null
            }
        return clampDimension(raw, meta.minWidth, meta.maxWidth, availW, allowPercent)
    }

    private fun resolveExplicitHeightPt(
        meta: UikitNodeLayoutMetadata,
        availH: Double,
        allowPercent: Boolean
    ): Double? {
        val raw = resolveCssLengthPtOrNull(meta.height, availH, allowPercent)
            ?: meta.preferredHeightPt
            ?: when {
                meta.fillMaxHeight && allowPercent -> (availH - meta.margin.top - meta.margin.bottom).coerceAtLeast(0.0)
                meta.heightFraction != null && allowPercent -> (availH * meta.heightFraction.toDouble()).coerceAtLeast(0.0)
                else -> return null
            }
        return clampDimension(raw, meta.minHeight, meta.maxHeight, availH, allowPercent)
    }

    private fun assignChildFrameAndInvalidateIfNeeded(
        child: UIView,
        targetFrame: CValue<CGRect>,
        forceRelayout: Boolean = false
    ) {
        val prevFrame = child.frame
        var frameChanged = false
        var sizeChanged = false
        prevFrame.useContents {
            val prevX = origin.x
            val prevY = origin.y
            val prevW = size.width
            val prevH = size.height
            targetFrame.useContents {
                sizeChanged = abs(prevW - size.width) > 0.25 || abs(prevH - size.height) > 0.25
                frameChanged = sizeChanged || abs(prevX - origin.x) > 0.25 || abs(prevY - origin.y) > 0.25
            }
        }
        if (frameChanged) {
            child.setFrame(targetFrame)
        }
        if (sizeChanged || forceRelayout) {
            child.setNeedsLayout()
            child.layoutIfNeeded()
        }
    }

    private fun layoutOutOfFlowChildren(outOfFlow: List<UIView>, fallbackW: Double, fallbackH: Double) {
        if (outOfFlow.isEmpty()) return
        val selfMeta = UikitViewLayoutRegistry.get(this)
        val selfImpl = IosBaseNativeImpl.resolveImplForView(this)
        val inCustomEngine = selfImpl?.isInCustomStyleEngineSubtree() == true ||
            selfMeta.styleEngineMode == StyleEngineMode.CUSTOM
        val propagateGlass = !inCustomEngine && UikitEnvironment.supportsLiquidGlassEffect()
        for (child in outOfFlow) {
            val meta = UikitViewLayoutRegistry.get(child)
            val (cbView, offX, offY) = resolveContainingBlock(meta.position)
            val cbSize = cbView.bounds.useContents {
                (size.width.takeIf { it > 0.0 } ?: fallbackW) to (size.height.takeIf { it > 0.0 } ?: fallbackH)
            }
            val cbW = cbSize.first
            val cbH = cbSize.second

            val leftPt = resolveCssLengthPtOrNull(meta.left, cbW, true)
            val rightPt = resolveCssLengthPtOrNull(meta.right, cbW, true)
            val topPt = resolveCssLengthPtOrNull(meta.top, cbH, true)
            val bottomPt = resolveCssLengthPtOrNull(meta.bottom, cbH, true)

            val explicit = preferredChildSizes[child]
            val resolvedMetaW = resolveExplicitWidthPt(meta, cbW, cbW > 0.0)
            val resolvedMetaH = resolveExplicitHeightPt(meta, cbH, cbH > 0.0)
            val fit = measureChild(child, cbW, cbH, isRowContainer = false, containerAlignItems = AlignItems.START)
            val rawW = when {
                explicit != null -> explicit.first
                resolvedMetaW != null -> resolvedMetaW
                leftPt != null && rightPt != null -> (cbW - leftPt - rightPt - meta.margin.left - meta.margin.right).coerceAtLeast(0.0)
                else -> fit.first
            }
            val rawH = when {
                explicit != null -> explicit.second
                resolvedMetaH != null -> resolvedMetaH
                topPt != null && bottomPt != null -> (cbH - topPt - bottomPt - meta.margin.top - meta.margin.bottom).coerceAtLeast(0.0)
                else -> fit.second
            }
            val targetW = clampDimension(rawW, meta.minWidth, meta.maxWidth, cbW, cbW > 0.0)
            val targetH = clampDimension(rawH, meta.minHeight, meta.maxHeight, cbH, cbH > 0.0)

            val ancX = when {
                leftPt != null -> leftPt + meta.margin.left
                rightPt != null -> cbW - targetW - rightPt - meta.margin.right
                else -> paddingInsets.left.toDouble() + meta.margin.left + offX
            }
            val ancY = when {
                topPt != null -> topPt + meta.margin.top
                bottomPt != null -> cbH - targetH - bottomPt - meta.margin.bottom
                else -> paddingInsets.top.toDouble() + meta.margin.top + offY
            }

            var overlayChanged = false
            var directScrollFullBleed = false
            if (isFullBleedFillOutOfFlowChild(meta) && sameObjCObject(cbView, this)) {
                val targetTop = if (propagateGlass) selfMeta.inheritedGlassOverlayTopPt.coerceAtLeast(0.0) else 0.0
                val targetBottom = if (propagateGlass) selfMeta.inheritedGlassOverlayBottomPt.coerceAtLeast(0.0) else 0.0
                val targetLeft = if (propagateGlass) selfMeta.inheritedGlassOverlayLeftPt.coerceAtLeast(0.0) else 0.0
                val targetRight = if (propagateGlass) selfMeta.inheritedGlassOverlayRightPt.coerceAtLeast(0.0) else 0.0
                directScrollFullBleed = isScrollableChild(child)
                overlayChanged = if (directScrollFullBleed) {
                    applyAutoGlassContentInsets(child, targetTop, targetBottom, targetLeft, targetRight)
                } else {
                    applyInheritedGlassOverlay(child, targetTop, targetBottom, targetLeft, targetRight)
                }
            }

            assignChildFrameAndInvalidateIfNeeded(
                child,
                CGRectMake(ancX - offX, ancY - offY, targetW, targetH),
                forceRelayout = overlayChanged
            )
            if (directScrollFullBleed) {
                syncGlassContentInsetsForView(child)
            }
        }
    }

    private fun applyZOrderAndTransforms(visibleChildren: List<UIView>) {
        // Stable z-order sort only when any managed subview uses non-zero zIndex.
        val rawSubviews = subviews
        var hasNonZeroZ = false
        for (i in 0 until rawSubviews.size) {
            val v = rawSubviews[i] as? UIView ?: continue
            if (!isManagedChild(v)) continue
            if (UikitViewLayoutRegistry.get(v).zIndex != 0) {
                hasNonZeroZ = true
                break
            }
        }
        if (hasNonZeroZ) {
            val allManaged = rawSubviews.filterIsInstance<UIView>().filter { isManagedChild(it) }
            if (allManaged.size > 1) {
                val desiredOrder = allManaged.withIndex()
                    .sortedWith(compareBy({ UikitViewLayoutRegistry.get(it.value).zIndex }, { it.index }))
                    .map { it.value }
                val needsReorder = desiredOrder.indices.any { !sameObjCObject(desiredOrder[it], allManaged[it]) }
                if (needsReorder) {
                    for (view in desiredOrder) {
                        bringSubviewToFront(view)
                    }
                }
            }
        }
        for (i in visibleChildren.indices) {
            val child = visibleChildren[i]
            val meta = UikitViewLayoutRegistry.get(child)
            val targetZ = meta.zIndex.toDouble()
            if (child.layer.zPosition != targetZ) {
                child.layer.zPosition = targetZ
            }
            val tf = meta.transform
            if (!tf.isIdentity) {
                val dims = child.bounds.useContents { size.width to size.height }
                child.transform = UikitViewLayoutRegistry.buildCgAffineTransform(tf, dims.first, dims.second)
            }
        }
    }

    private fun measureChild(
        child: UIView,
        maxWidth: Double,
        maxHeight: Double,
        isRowContainer: Boolean = false,
        containerAlignItems: AlignItems = AlignItems.START,
        forIntrinsicMeasure: Boolean = false
    ): Pair<Double, Double> {
        preferredChildSizes[child]?.let { return it }
        if (child is UILabel && child.text.isNullOrEmpty() && child.attributedText == null) {
            val meta = UikitViewLayoutRegistry.get(child)
            val allowW = maxWidth > 0.0 && maxWidth < UIKIT_UNBOUNDED_THRESHOLD_PT
            val allowH = maxHeight > 0.0 && maxHeight < UIKIT_UNBOUNDED_THRESHOLD_PT
            val ew = resolveExplicitWidthPt(meta, maxWidth, allowW) ?: 0.0
            val eh = resolveExplicitHeightPt(meta, maxHeight, allowH) ?: 0.0
            if (ew == 0.0 && eh == 0.0) return 0.0 to 0.0
        }
        val meta = UikitViewLayoutRegistry.get(child)
        val allowPercentW = maxWidth > 0.0 && maxWidth < UIKIT_UNBOUNDED_THRESHOLD_PT
        val allowPercentH = maxHeight > 0.0 && maxHeight < UIKIT_UNBOUNDED_THRESHOLD_PT
        val explicitW = resolveExplicitWidthPt(meta, maxWidth, allowPercentW)
        val explicitH = resolveExplicitHeightPt(meta, maxHeight, allowPercentH)
        if (explicitW != null && explicitH != null) {
            return explicitW to explicitH
        }

        val availForChildW = max(1.0, maxWidth - meta.margin.left - meta.margin.right)
        val availForChildH = if (allowPercentH) max(1.0, maxHeight - meta.margin.top - meta.margin.bottom) else UIKIT_UNBOUNDED_MEASURE_PT
        val effAlign = effectiveChildAlign(meta.alignSelf, containerAlignItems)
        val stretchCrossW = !forIntrinsicMeasure && !isRowContainer && effAlign == AlignItems.STRETCH && allowPercentW && explicitW == null
        val maxBoundW = resolveCssLengthPtOrNull(meta.maxWidth, maxWidth, allowPercentW)?.let { max(1.0, it) }
        val measureW = when {
            explicitW != null -> max(1.0, explicitW)
            maxBoundW != null && allowPercentW -> min(availForChildW, maxBoundW)
            allowPercentW -> availForChildW
            maxBoundW != null -> maxBoundW
            else -> UIKIT_UNBOUNDED_MEASURE_PT
        }
        val measureH = when {
            explicitH != null -> max(1.0, explicitH)
            child is UILabel || child is UIButton || child is UISwitch -> UIKIT_UNBOUNDED_MEASURE_PT
            !isRowContainer -> UIKIT_UNBOUNDED_MEASURE_PT
            else -> availForChildH
        }

        val existingW = child.frame.useContents { size.width }
        val existingH = child.frame.useContents { size.height }
        val fit = child.sizeThatFits(CGSizeMake(measureW, measureH))
        return fit.useContents {
            val rawW = when {
                explicitW != null -> explicitW
                stretchCrossW -> measureW
                width > 0.0 -> if (allowPercentW && child is UILabel) min(width, measureW) else width
                child is UikitFlexContainerView -> 0.0
                existingW > 0.0 -> existingW
                else -> if (allowPercentW) min(44.0, measureW) else 44.0
            }
            val rawH = when {
                explicitH != null -> explicitH
                height > 0.0 -> height
                child is UikitFlexContainerView -> 0.0
                existingH > 0.0 -> existingH
                else -> 44.0
            }
            val clampedW = clampDimension(rawW, meta.minWidth, meta.maxWidth, maxWidth, allowPercentW)
            val clampedH = clampDimension(rawH, meta.minHeight, meta.maxHeight, maxHeight, allowPercentH)
            clampedW to clampedH
        }
    }
}
