package com.nexustools.genericui.android

import android.content.Context
import android.view.View
import android.view.ViewGroup
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import com.nexustools.genericui.core.GenericUI
import com.nexustools.genericui.core.NativeImpl
import com.nexustools.genericui.enums.bootstrap.AlignItems
import com.nexustools.genericui.enums.bootstrap.FlexDirection
import com.nexustools.genericui.enums.ui.Orientation
import com.nexustools.genericui.mobile.system.MobileLazyViewportPool
import com.nexustools.genericui.nativeimpl.lazy.LazyListNativeImpl
import com.nexustools.genericui.threading.GenericUiThreading
import java.util.WeakHashMap
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Android scrollable lazy list implementation of [LazyListNativeImpl] backed by
 * [MobileLazyViewportPool], wrapping an [AndroidFlexContainerView] + leading/trailing spacers
 * inside a native [ScrollView] / [HorizontalScrollView] with live scroll listener recycling.
 */
class AndroidLazyListImpl : AndroidBaseContainerNativeImpl("androidx.recyclerview.widget.RecyclerView", "lazy-list"), LazyListNativeImpl<AndroidViewHandle> {
    val viewportPool: MobileLazyViewportPool = MobileLazyViewportPool()
    private val viewportLock = Any()
    private val pendingLogicViewportSync = AtomicBoolean(false)
    private val pendingMainCommit = AtomicBoolean(false)
    private val viewportCommitDirty = AtomicBoolean(false)
    private var logicScrollScopeDepth: Int = 0

    private var orientation: Orientation = Orientation.VERTICAL
    private var totalItemCount: Int = 0
    private var itemFactory: ((Int) -> NativeImpl<*>)? = null
    private var onViewportScrollChangedListener: ((scrollOffsetPx: Float, viewportExtentPx: Float) -> Unit)? = null
    @Volatile
    private var onItemExtentMeasuredListener: ((index: Int, extentPx: Float) -> Unit)? = null
    @Volatile
    private var explicitViewportWindowProvided: Boolean = false
    @Volatile
    private var explicitFirstActiveIndex: Int = 0
    @Volatile
    private var explicitLastActiveIndex: Int = -1
    @Volatile
    private var lastLeadingSpacerPx: Float = 0f
    @Volatile
    private var lastTrailingSpacerPx: Float = 0f
    @Volatile
    private var latestNativeScrollDp: Float = 0f
    @Volatile
    private var latestNativeViewportDp: Float = 0f
    @Volatile
    private var hasLiveNativeScroll: Boolean = false
    @Volatile
    private var lastExplicitScrollOffsetPx: Float = 0f

    private var leadingSpacerView: View? = null
    private var trailingSpacerView: View? = null
    private var itemsHostView: AndroidFlexContainerView? = null
    @Volatile
    private var isUpdatingFromMetrics: Boolean = false
    private var metricsCommitGeneration: Int = 0
    private val viewToLazyIndex = WeakHashMap<View, Int>()
    private val lastReportedExtentsDp = HashMap<Int, Float>()

    init {
        nativeWidget.deferNativeChildMutationsToOwner = true
    }

    var estimatedItemExtentPx: Int = 48

    val firstVisibleIndex: Int
        get() = synchronized(viewportLock) {
            if (explicitViewportWindowProvided) explicitFirstActiveIndex else viewportPool.firstVisibleIndex
        }

    val lastVisibleIndex: Int
        get() = synchronized(viewportLock) {
            if (explicitViewportWindowProvided) explicitLastActiveIndex else viewportPool.lastVisibleIndex
        }

    val mountedItemIndices: Set<Int>
        get() = synchronized(viewportLock) {
            if (explicitViewportWindowProvided) {
                if (totalItemCount <= 0 || explicitLastActiveIndex < explicitFirstActiveIndex) {
                    emptySet()
                } else {
                    (explicitFirstActiveIndex.coerceAtLeast(0)..explicitLastActiveIndex.coerceAtMost(totalItemCount - 1)).toSet()
                }
            } else {
                viewportPool.mountedIndices
            }
        }

    override fun createDefaultAndroidView(context: Context): View? {
        val horizontal = orientation == Orientation.HORIZONTAL
        val leadingSpacer = View(context).also { leadingSpacerView = it }
        val trailingSpacer = View(context).also { trailingSpacerView = it }
        val itemsContainer = AndroidFlexContainerView(context).apply {
            flexDirection = if (horizontal) FlexDirection.ROW else FlexDirection.COLUMN
            alignItems = AlignItems.STRETCH
            addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
                reportMountedItemExtents(this)
            }
        }.also {
            itemsHostView = it
            nativeWidget.childHostViewGroup = it
        }

        val initialLeadPx = AndroidViewHandle.dpToPxFloat(lastLeadingSpacerPx).roundToInt().coerceAtLeast(0)
        val initialTrailPx = AndroidViewHandle.dpToPxFloat(lastTrailingSpacerPx).roundToInt().coerceAtLeast(0)
        val linearWrapper = LinearLayout(context).apply {
            orientation = if (horizontal) LinearLayout.HORIZONTAL else LinearLayout.VERTICAL
            addView(leadingSpacer, spacerLayoutParams(horizontal, initialLeadPx))
            addView(
                itemsContainer,
                LinearLayout.LayoutParams(
                    if (horizontal) ViewGroup.LayoutParams.WRAP_CONTENT else ViewGroup.LayoutParams.MATCH_PARENT,
                    if (horizontal) ViewGroup.LayoutParams.MATCH_PARENT else ViewGroup.LayoutParams.WRAP_CONTENT
                )
            )
            addView(trailingSpacer, spacerLayoutParams(horizontal, initialTrailPx))
        }

        val scroller: ViewGroup = if (horizontal) {
            object : HorizontalScrollView(context) {
                override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
                    val constrainedW = if (MeasureSpec.getMode(widthMeasureSpec) == MeasureSpec.UNSPECIFIED) {
                        val fallbackW = context.resources.displayMetrics.widthPixels.coerceAtLeast(1)
                        MeasureSpec.makeMeasureSpec(fallbackW, MeasureSpec.AT_MOST)
                    } else {
                        widthMeasureSpec
                    }
                    super.onMeasure(constrainedW, heightMeasureSpec)
                }
            }.apply {
                isHorizontalScrollBarEnabled = true
                isFillViewport = true
                setOnScrollChangeListener { v, scrollX, _, _, _ ->
                    onNativeScrolled(scrollX, v.width)
                }
                setTag(GenericUiFragmentActivity.TAG_VIEW_SCROLL_CALLBACK) {
                    onNativeScrolled(this.scrollX, this.width)
                }
            }
        } else {
            object : ScrollView(context) {
                override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
                    val constrainedH = if (MeasureSpec.getMode(heightMeasureSpec) == MeasureSpec.UNSPECIFIED) {
                        val fallbackH = context.resources.displayMetrics.heightPixels.coerceAtLeast(1)
                        MeasureSpec.makeMeasureSpec(fallbackH, MeasureSpec.AT_MOST)
                    } else {
                        heightMeasureSpec
                    }
                    super.onMeasure(widthMeasureSpec, constrainedH)
                }
            }.apply {
                isVerticalScrollBarEnabled = true
                isFillViewport = true
                setOnScrollChangeListener { v, _, scrollY, _, _ ->
                    onNativeScrolled(scrollY, v.height)
                }
                setTag(GenericUiFragmentActivity.TAG_VIEW_SCROLL_CALLBACK) {
                    onNativeScrolled(this.scrollY, this.height)
                }
            }
        }
        scroller.addOnLayoutChangeListener { v, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom ->
            val w = right - left
            val h = bottom - top
            val oldW = oldRight - oldLeft
            val oldH = oldBottom - oldTop
            if (w > 0 && h > 0 && (w != oldW || h != oldH)) {
                val density = v.resources.displayMetrics.density.coerceAtLeast(1f)
                val dpW = (w / density).roundToInt()
                val dpH = (h / density).roundToInt()
                nativeWidget.bounds = nativeWidget.bounds.copy(width = dpW, height = dpH)
                val rawScroll = if (orientation == Orientation.HORIZONTAL) v.scrollX else v.scrollY
                val rawExtent = if (orientation == Orientation.HORIZONTAL) w else h
                val logicalScroll = if (hasLiveNativeScroll) {
                    rawScroll / density
                } else if (orientation == Orientation.HORIZONTAL) {
                    nativeWidget.scrollX.coerceAtLeast(0).toFloat()
                } else {
                    nativeWidget.scrollY.coerceAtLeast(0).toFloat()
                }
                dispatchViewportSync(logicalScroll, rawExtent / density)
            }
        }
        scroller.addView(
            linearWrapper,
            ViewGroup.LayoutParams(
                if (horizontal) ViewGroup.LayoutParams.WRAP_CONTENT else ViewGroup.LayoutParams.MATCH_PARENT,
                if (horizontal) ViewGroup.LayoutParams.MATCH_PARENT else ViewGroup.LayoutParams.WRAP_CONTENT
            )
        )
        return scroller
    }

    private fun spacerLayoutParams(horizontal: Boolean, extentPx: Int): LinearLayout.LayoutParams =
        if (horizontal) {
            LinearLayout.LayoutParams(extentPx.coerceAtLeast(0), ViewGroup.LayoutParams.MATCH_PARENT)
        } else {
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, extentPx.coerceAtLeast(0))
        }

    private fun runViewportSyncIteration(fallbackExtent: Float): Float {
        val latestScroll = if (hasLiveNativeScroll) {
            latestNativeScrollDp.coerceAtLeast(0f)
        } else if (orientation == Orientation.HORIZONTAL) {
            nativeWidget.scrollX.coerceAtLeast(0).toFloat()
        } else {
            nativeWidget.scrollY.coerceAtLeast(0).toFloat()
        }
        val latestExtent = if (hasLiveNativeScroll && latestNativeViewportDp > 0f) {
            latestNativeViewportDp.coerceAtLeast(estimatedItemExtentPx.toFloat())
        } else if (orientation == Orientation.HORIZONTAL) {
            nativeWidget.bounds.width.coerceAtLeast(estimatedItemExtentPx).toFloat()
        } else {
            nativeWidget.bounds.height.coerceAtLeast(estimatedItemExtentPx).toFloat()
        }.coerceAtLeast(fallbackExtent.coerceAtLeast(1f))
        val listener = onViewportScrollChangedListener
        if (listener != null && explicitViewportWindowProvided) {
            listener(latestScroll, latestExtent)
        } else {
            recomputeVisibleWindow()
            listener?.invoke(latestScroll, latestExtent)
        }
        return latestScroll
    }

    private fun dispatchViewportSync(logicalScroll: Float, logicalExtent: Float) {
        if (GenericUI.activeFactory != null &&
            GenericUiThreading.isSplitThreadingEnabled &&
            !GenericUiThreading.isOnLogicThread()
        ) {
            if (pendingLogicViewportSync.compareAndSet(false, true)) {
                GenericUiThreading.postToLogic {
                    var iteration = 0
                    while (true) {
                        pendingLogicViewportSync.set(false)
                        val processedScroll = runViewportSyncIteration(logicalExtent)
                        iteration++
                        if (hasLiveNativeScroll &&
                            abs(latestNativeScrollDp.coerceAtLeast(0f) - processedScroll) > 2f &&
                            pendingLogicViewportSync.compareAndSet(false, true)
                        ) {
                            if (iteration >= 4) {
                                GenericUiThreading.postToLogic {
                                    pendingLogicViewportSync.set(false)
                                    runViewportSyncIteration(logicalExtent)
                                }
                                break
                            }
                            continue
                        }
                        break
                    }
                }
            }
        } else {
            val listener = onViewportScrollChangedListener
            if (listener != null && explicitViewportWindowProvided) {
                listener(logicalScroll, logicalExtent)
            } else {
                recomputeVisibleWindow()
                listener?.invoke(logicalScroll, logicalExtent)
            }
        }
    }

    private fun onNativeScrolled(rawScrollPx: Int, rawViewportPx: Int) {
        if (isUpdatingFromMetrics) return
        val density = try {
            nativeWidget.androidView?.resources?.displayMetrics?.density?.takeIf { it > 0f }
        } catch (_: Throwable) {
            null
        } ?: 1f
        val logicalScroll = (rawScrollPx / density).coerceAtLeast(0f)
        val logicalExtent = (rawViewportPx / density).coerceAtLeast(estimatedItemExtentPx.toFloat())
        latestNativeScrollDp = logicalScroll
        latestNativeViewportDp = logicalExtent
        hasLiveNativeScroll = true
        if (orientation == Orientation.HORIZONTAL) {
            nativeWidget.scrollX = logicalScroll.roundToInt()
        } else {
            nativeWidget.scrollY = logicalScroll.roundToInt()
        }
        dispatchViewportSync(logicalScroll, logicalExtent)
    }

    override fun setOrientation(orientation: Orientation) {
        val changed = this.orientation != orientation
        this.orientation = orientation
        styleSnapshot = styleSnapshot.copy(
            flexDirection = if (orientation == Orientation.HORIZONTAL) FlexDirection.ROW else FlexDirection.COLUMN
        )
        syncNativeBootstrapAppearance()
        if (changed) {
            val ctx = nativeWidget.androidView?.context ?: AndroidViewHandle.activeContext
            if (ctx != null) {
                AndroidViewHandle.runOnMainThread {
                    try {
                        if (nativeWidget.disposed) return@runOnMainThread
                        if (nativeWidget.androidView == null) {
                            ensureOwnAndroidView(ctx)
                            return@runOnMainThread
                        }
                        val rebuilt = createDefaultAndroidView(ctx)
                        if (rebuilt != null) {
                            val oldView = nativeWidget.androidView
                            val parent = oldView?.parent as? ViewGroup
                            val idx = parent?.indexOfChild(oldView) ?: -1
                            val oldLp = oldView?.layoutParams
                            parent?.removeView(oldView)
                            nativeWidget.androidView = rebuilt
                            if (parent != null) {
                                if (idx >= 0) parent.addView(rebuilt, idx, oldLp) else parent.addView(rebuilt, oldLp)
                            }
                            ensureAndroidView(ctx)
                        }
                    } catch (_: Throwable) {
                    }
                }
            }
        }
        recomputeVisibleWindow()
    }

    override fun setEstimatedItemExtent(extentPx: Float, overscanItems: Int) {
        estimatedItemExtentPx = extentPx.roundToInt().coerceAtLeast(1)
        synchronized(viewportLock) {
            viewportPool.overscanItems = overscanItems.coerceAtLeast(0)
        }
    }

    override fun setOnViewportScrollChanged(listener: ((scrollOffsetPx: Float, viewportExtentPx: Float) -> Unit)?) {
        onViewportScrollChangedListener = listener
    }

    override fun setOnItemExtentMeasured(listener: ((index: Int, extentPx: Float) -> Unit)?) {
        onItemExtentMeasuredListener = listener
    }

    override fun beginViewportScrollScope() {
        if (GenericUiThreading.isSplitThreadingEnabled && !GenericUiThreading.isOnLogicThread()) {
            return
        }
        synchronized(viewportLock) {
            logicScrollScopeDepth++
        }
    }

    override fun endViewportScrollScope() {
        if (GenericUiThreading.isSplitThreadingEnabled && !GenericUiThreading.isOnLogicThread()) {
            return
        }
        val shouldCommit = synchronized(viewportLock) {
            if (logicScrollScopeDepth > 0) {
                logicScrollScopeDepth--
            }
            logicScrollScopeDepth == 0 && viewportCommitDirty.getAndSet(false)
        }
        if (shouldCommit) {
            scheduleViewportCommit(immediateIfOutsideScope = true)
        }
    }

    override fun addChildNative(childImpl: NativeImpl<*>, index: Int) {
        val childHandle = childImpl.nativeWidget as? AndroidViewHandle ?: return
        if (nativeWidget.disposed || childHandle.disposed) return
        synchronized(childNativeImpls) {
            childNativeImpls.remove(childImpl)
            if (index < 0 || index >= childNativeImpls.size) {
                childNativeImpls.add(childImpl)
            } else {
                childNativeImpls.add(index, childImpl)
            }
        }
        nativeWidget.addChild(childHandle, index)
        scheduleViewportCommit()
    }

    override fun removeChildNative(childImpl: NativeImpl<*>) {
        synchronized(childNativeImpls) {
            childNativeImpls.remove(childImpl)
        }
        val childHandle = childImpl.nativeWidget as? AndroidViewHandle ?: return
        nativeWidget.removeChild(childHandle)
        scheduleViewportCommit()
    }

    override fun clearChildrenNative() {
        synchronized(childNativeImpls) {
            childNativeImpls.clear()
        }
        nativeWidget.clearChildren()
        scheduleViewportCommit()
    }

    private fun scheduleViewportCommit(immediateIfOutsideScope: Boolean = false) {
        val insideScope = if (immediateIfOutsideScope) {
            false
        } else {
            synchronized(viewportLock) { logicScrollScopeDepth > 0 }
        }
        if (insideScope) {
            viewportCommitDirty.set(true)
            return
        }
        viewportCommitDirty.set(false)
        if (pendingMainCommit.compareAndSet(false, true)) {
            AndroidViewHandle.runOnMainThread {
                pendingMainCommit.set(false)
                commitViewportFrameOnMainThread()
            }
        }
    }

    private fun reportMountedItemExtents(host: AndroidFlexContainerView) {
        val listener = onItemExtentMeasuredListener ?: return
        val density = try {
            host.resources.displayMetrics.density.takeIf { it > 0f }
        } catch (_: Throwable) {
            null
        } ?: 1f
        val horizontal = orientation == Orientation.HORIZONTAL
        val minPlausibleDp = (estimatedItemExtentPx * 0.5f).coerceAtLeast(12f)
        for (i in 0 until host.childCount) {
            val child = host.getChildAt(i) ?: continue
            val rawPx = if (horizontal) child.width else child.height
            if (rawPx <= 0) continue
            val idx = viewToLazyIndex[child] ?: continue
            val extentDp = rawPx / density
            if (extentDp < minPlausibleDp) continue
            val prevDp = lastReportedExtentsDp[idx]
            if (prevDp == null || abs(extentDp - prevDp) > 0.5f) {
                lastReportedExtentsDp[idx] = extentDp
                listener(idx, extentDp)
            }
        }
    }

    private fun commitViewportFrameOnMainThread() {
        try {
            if (nativeWidget.disposed) return
            val host = itemsHostView ?: return
            reportMountedItemExtents(host)

            val ctx = host.context ?: AndroidViewHandle.activeContext
            val liveChildren = snapshotChildNativeImpls()
            val liveHandles = nativeWidget.children
            val useExternalList = explicitViewportWindowProvided || liveChildren.isNotEmpty()
            val orderedLiveViews = ArrayList<Pair<View, AndroidViewHandle>>(liveChildren.size.coerceAtLeast(liveHandles.size))
            if (useExternalList) {
                val handleSet = liveHandles.toHashSet()
                for (childImpl in liveChildren) {
                    val childHandle = childImpl.nativeWidget as? AndroidViewHandle ?: continue
                    if (childHandle.disposed || childHandle.parentHandle !== nativeWidget || childHandle !in handleSet) {
                        continue
                    }
                    if (childHandle.androidView == null && ctx != null) {
                        (childImpl as? AndroidBaseNativeImpl)?.ensureAndroidView(ctx)
                    }
                    val childView = childHandle.androidView ?: continue
                    orderedLiveViews.add(childView to childHandle)
                }
            } else {
                for (childHandle in liveHandles) {
                    val childView = childHandle.androidView ?: continue
                    if (!childHandle.disposed && childHandle.parentHandle === nativeWidget) {
                        orderedLiveViews.add(childView to childHandle)
                    }
                }
            }

            val commitGen = ++metricsCommitGeneration
            isUpdatingFromMetrics = true
            try {
                val liveViewSet = HashSet<View>(orderedLiveViews.size)
                for ((v, handle) in orderedLiveViews) {
                    liveViewSet.add(v)
                    handle.attributes["data-lazy-index"]?.toIntOrNull()?.let { idx ->
                        viewToLazyIndex[v] = idx
                    }
                }

                var hostMutated = false
                for (i in host.childCount - 1 downTo 0) {
                    val existing = host.getChildAt(i)
                    if (existing != null && existing !in liveViewSet) {
                        host.removeViewAt(i)
                        viewToLazyIndex.remove(existing)
                        hostMutated = true
                    }
                }
                for ((targetIndex, pair) in orderedLiveViews.withIndex()) {
                    val (childView, childHandle) = pair
                    val lp = AndroidFlexContainerView.buildLayoutParamsFor(childHandle)
                    val currentIndex = if (childView.parent === host) host.indexOfChild(childView) else -1
                    if (currentIndex != targetIndex) {
                        (childView.parent as? ViewGroup)?.removeView(childView)
                        host.addView(childView, targetIndex.coerceIn(0, host.childCount), lp)
                        hostMutated = true
                    } else if (!AndroidFlexContainerView.layoutParamsEqual(childView.layoutParams, lp)) {
                        childView.layoutParams = lp
                        hostMutated = true
                    }
                }

                val horizontal = orientation == Orientation.HORIZONTAL
                val leadDp: Float
                val trailDp: Float
                synchronized(viewportLock) {
                    leadDp = lastLeadingSpacerPx
                    trailDp = lastTrailingSpacerPx
                }
                val leadPx = AndroidViewHandle.dpToPxFloat(leadDp).roundToInt().coerceAtLeast(0)
                val trailPx = AndroidViewHandle.dpToPxFloat(trailDp).roundToInt().coerceAtLeast(0)
                var spacersMutated = false
                leadingSpacerView?.let { v ->
                    val curLp = v.layoutParams
                    val curExtent = if (horizontal) (curLp?.width ?: -1) else (curLp?.height ?: -1)
                    if (curExtent != leadPx) {
                        v.layoutParams = spacerLayoutParams(horizontal, leadPx)
                        v.requestLayout()
                        spacersMutated = true
                    }
                }
                trailingSpacerView?.let { v ->
                    val curLp = v.layoutParams
                    val curExtent = if (horizontal) (curLp?.width ?: -1) else (curLp?.height ?: -1)
                    if (curExtent != trailPx) {
                        v.layoutParams = spacerLayoutParams(horizontal, trailPx)
                        v.requestLayout()
                        spacersMutated = true
                    }
                }
                if (hostMutated) {
                    host.requestLayout()
                    host.invalidate()
                }
                if (!hostMutated && !spacersMutated && commitGen == metricsCommitGeneration) {
                    isUpdatingFromMetrics = false
                }
            } finally {
                if (isUpdatingFromMetrics) {
                    AndroidViewHandle.postOnMainThread {
                        if (commitGen == metricsCommitGeneration) {
                            isUpdatingFromMetrics = false
                        }
                        itemsHostView?.let { reportMountedItemExtents(it) }
                        syncLiveScrollerDriftAfterMetrics()
                    }
                } else {
                    itemsHostView?.let { reportMountedItemExtents(it) }
                }
            }
        } catch (_: Throwable) {
            isUpdatingFromMetrics = false
        }
    }

    private fun syncLiveScrollerDriftAfterMetrics() {
        val scroller = nativeWidget.androidView ?: return
        val density = try {
            scroller.resources.displayMetrics.density.takeIf { it > 0f }
        } catch (_: Throwable) {
            null
        } ?: 1f
        val horizontal = orientation == Orientation.HORIZONTAL
        val rawScroll = if (horizontal) scroller.scrollX else scroller.scrollY
        val rawExtent = if (horizontal) scroller.width else scroller.height
        val actualScrollDp = (rawScroll / density).coerceAtLeast(0f)
        val actualExtentDp = (rawExtent / density).coerceAtLeast(estimatedItemExtentPx.toFloat())
        if (hasLiveNativeScroll && abs(actualScrollDp - latestNativeScrollDp) > 2f) {
            latestNativeScrollDp = actualScrollDp
            latestNativeViewportDp = actualExtentDp
            if (horizontal) {
                nativeWidget.scrollX = actualScrollDp.roundToInt()
            } else {
                nativeWidget.scrollY = actualScrollDp.roundToInt()
            }
            dispatchViewportSync(actualScrollDp, actualExtentDp)
        }
    }

    override fun updateViewportMetrics(
        scrollOffsetPx: Float,
        viewportExtentPx: Float,
        firstActiveIndex: Int,
        lastActiveIndex: Int,
        leadingSpacerPx: Float,
        trailingSpacerPx: Float,
        totalContentExtentPx: Float
    ) {
        synchronized(viewportLock) {
            explicitViewportWindowProvided = true
            explicitFirstActiveIndex = firstActiveIndex
            explicitLastActiveIndex = lastActiveIndex
            lastLeadingSpacerPx = leadingSpacerPx
            lastTrailingSpacerPx = trailingSpacerPx
            lastExplicitScrollOffsetPx = scrollOffsetPx.coerceAtLeast(0f)
        }
        nativeWidget.attributes["leadingSpacerPx"] = leadingSpacerPx.toString()
        nativeWidget.attributes["trailingSpacerPx"] = trailingSpacerPx.toString()
        nativeWidget.attributes["totalContentExtentPx"] = totalContentExtentPx.toString()
        if (!hasLiveNativeScroll) {
            val horizontal = orientation == Orientation.HORIZONTAL
            if (horizontal) {
                nativeWidget.scrollX = scrollOffsetPx.roundToInt().coerceAtLeast(0)
            } else {
                nativeWidget.scrollY = scrollOffsetPx.roundToInt().coerceAtLeast(0)
            }
        }
        scheduleViewportCommit()
    }

    override fun setItemCount(count: Int, itemFactory: (index: Int) -> NativeImpl<*>) {
        synchronized(viewportLock) {
            totalItemCount = count.coerceAtLeast(0)
            this.itemFactory = itemFactory
            if (!explicitViewportWindowProvided) {
                val externallyManaged = snapshotChildNativeImpls().toHashSet()
                viewportPool.clearAll { _, impl ->
                    if (impl !in externallyManaged) {
                        (impl.nativeWidget as? AndroidViewHandle)?.removeFromParent()
                    }
                }
            }
        }
        recomputeVisibleWindow()
    }

    override fun notifyItemRangeChanged(startIndex: Int, count: Int) {
        synchronized(viewportLock) {
            if (!explicitViewportWindowProvided) {
                val externallyManaged = snapshotChildNativeImpls().toHashSet()
                val endIndex = startIndex + count - 1
                for (idx in startIndex..endIndex) {
                    viewportPool.recycleExplicitIndex(idx) { impl ->
                        if (impl !in externallyManaged) {
                            (impl.nativeWidget as? AndroidViewHandle)?.removeFromParent()
                        }
                    }
                }
            }
        }
        recomputeVisibleWindow()
    }

    override fun scrollToIndex(index: Int) {
        if (totalItemCount <= 0) return
        val clamped = index.coerceIn(0, totalItemCount - 1)
        val targetOffset = if (explicitViewportWindowProvided) {
            lastExplicitScrollOffsetPx.roundToInt().coerceAtLeast(0)
        } else {
            clamped * estimatedItemExtentPx
        }
        latestNativeScrollDp = targetOffset.toFloat()
        hasLiveNativeScroll = false
        if (orientation == Orientation.HORIZONTAL) {
            nativeWidget.scrollX = targetOffset
            AndroidViewHandle.postOnMainThread {
                val gen = ++metricsCommitGeneration
                isUpdatingFromMetrics = true
                try {
                    (nativeWidget.androidView as? HorizontalScrollView)?.scrollTo(AndroidViewHandle.dpToPx(targetOffset), 0)
                } catch (_: Throwable) {
                } finally {
                    AndroidViewHandle.postOnMainThread {
                        if (gen == metricsCommitGeneration) {
                            isUpdatingFromMetrics = false
                        }
                    }
                }
            }
        } else {
            nativeWidget.scrollY = targetOffset
            AndroidViewHandle.postOnMainThread {
                val gen = ++metricsCommitGeneration
                isUpdatingFromMetrics = true
                try {
                    (nativeWidget.androidView as? ScrollView)?.scrollTo(0, AndroidViewHandle.dpToPx(targetOffset))
                } catch (_: Throwable) {
                } finally {
                    AndroidViewHandle.postOnMainThread {
                        if (gen == metricsCommitGeneration) {
                            isUpdatingFromMetrics = false
                        }
                    }
                }
            }
        }
        recomputeVisibleWindow()
    }

    fun recomputeVisibleWindow() {
        val scheduleOnly = synchronized(viewportLock) {
            val factory = itemFactory
            if (explicitViewportWindowProvided) {
                true
            } else if (factory == null || totalItemCount <= 0) {
                val externallyManaged = snapshotChildNativeImpls().toHashSet()
                viewportPool.clearAll { _, impl ->
                    if (impl !in externallyManaged) {
                        (impl.nativeWidget as? AndroidViewHandle)?.removeFromParent()
                    }
                }
                true
            } else {
                val scrollOffset = if (orientation == Orientation.HORIZONTAL) nativeWidget.scrollX else nativeWidget.scrollY
                val viewportExtent = if (orientation == Orientation.HORIZONTAL) {
                    nativeWidget.bounds.width.coerceAtLeast(estimatedItemExtentPx)
                } else {
                    nativeWidget.bounds.height.coerceAtLeast(estimatedItemExtentPx)
                }
                val visibleRange = viewportPool.computeVisibleRange(
                    scrollOffsetPx = scrollOffset.coerceAtLeast(0).toFloat(),
                    viewportSizePx = viewportExtent.toFloat(),
                    itemExtentPx = estimatedItemExtentPx.toFloat(),
                    totalItemCount = totalItemCount,
                    columns = 1
                )
                viewportPool.updateViewportWindow(
                    visibleRange = visibleRange,
                    itemFactory = factory,
                    onMountItem = { idx, impl ->
                        (impl as? AndroidBaseNativeImpl)?.ensureAndroidView()
                        (impl.nativeWidget as? AndroidViewHandle)?.let { handle ->
                            handle.attributes["data-lazy-index"] = idx.toString()
                            nativeWidget.addChild(handle)
                        }
                    },
                    onUnmountItem = { _, impl ->
                        (impl.nativeWidget as? AndroidViewHandle)?.removeFromParent()
                    }
                )
                true
            }
        }
        if (scheduleOnly) {
            scheduleViewportCommit()
        }
    }

    override fun dispose() {
        synchronized(viewportLock) {
            val externallyManaged = snapshotChildNativeImpls().toHashSet()
            viewportPool.clearAll { _, impl ->
                if (impl !in externallyManaged) {
                    (impl.nativeWidget as? AndroidViewHandle)?.removeFromParent()
                }
            }
        }
        onViewportScrollChangedListener = null
        super.dispose()
    }
}
