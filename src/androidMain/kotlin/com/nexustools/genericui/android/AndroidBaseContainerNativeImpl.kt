package com.nexustools.genericui.android

import android.content.Context
import android.view.View
import android.view.ViewGroup
import com.nexustools.genericui.core.AbstractContainerNativeImpl
import com.nexustools.genericui.core.NativeImpl
import com.nexustools.genericui.enums.bootstrap.OverflowBehavior

/**
 * Base container [AbstractContainerNativeImpl] for the `:android` backend.
 */
open class AndroidBaseContainerNativeImpl(
    viewClassName: String = "android.widget.LinearLayout",
    componentClassPrefix: String = "container",
    initialView: View? = null,
    initialTagName: String = ""
) : AndroidBaseNativeImpl(viewClassName, componentClassPrefix, initialView, initialTagName), AbstractContainerNativeImpl<AndroidViewHandle> {

    protected val childNativeImpls = mutableListOf<NativeImpl<*>>()

    protected fun snapshotChildNativeImpls(): List<NativeImpl<*>> =
        synchronized(childNativeImpls) { childNativeImpls.toList() }

    override fun createDefaultAndroidView(context: Context): View? =
        AndroidFlexContainerView(context)

    override fun ensureAndroidView(context: Context?): View? {
        val view = super.ensureAndroidView(context)
        if (context != null && !nativeWidget.disposed) {
            val snapshot = snapshotChildNativeImpls()
            for (childImpl in snapshot) {
                (childImpl as? AndroidBaseNativeImpl)?.ensureAndroidView(context)
            }
            AndroidViewHandle.runOnMainThread {
                try {
                    if (nativeWidget.disposed) return@runOnMainThread
                    val activeVg = (nativeWidget.childHostViewGroup ?: (nativeWidget.androidView as? ViewGroup))
                        ?: return@runOnMainThread
                    val liveChildren = snapshotChildNativeImpls()
                    val liveSet = liveChildren.toHashSet()
                    for (snapChild in snapshot) {
                        if (snapChild !in liveSet || (snapChild.nativeWidget as? AndroidViewHandle)?.disposed == true) {
                            val staleView = (snapChild as? AndroidBaseNativeImpl)?.nativeWidget?.androidView
                            if (staleView != null && staleView.parent === activeVg) {
                                activeVg.removeView(staleView)
                            }
                        }
                    }
                    for ((liveIndex, childImpl) in liveChildren.withIndex()) {
                        val childView = (childImpl as? AndroidBaseNativeImpl)?.nativeWidget?.androidView
                        val childHandle = childImpl.nativeWidget as? AndroidViewHandle
                        if (childView != null &&
                            childHandle != null &&
                            childImpl in liveChildren &&
                            childHandle.parentHandle === nativeWidget &&
                            !childHandle.disposed
                        ) {
                            val needsReattach = childView.parent === activeVg &&
                                activeVg.isAttachedToWindow &&
                                !childView.isAttachedToWindow
                            val lp = if (activeVg is AndroidFlexContainerView) {
                                AndroidFlexContainerView.buildLayoutParamsFor(childHandle)
                            } else {
                                ViewGroup.MarginLayoutParams(
                                    ViewGroup.LayoutParams.WRAP_CONTENT,
                                    ViewGroup.LayoutParams.WRAP_CONTENT
                                )
                            }
                            if (childView.parent !== activeVg || needsReattach) {
                                (childView.parent as? ViewGroup)?.removeView(childView)
                                val insertIdx = liveIndex.coerceIn(0, activeVg.childCount)
                                activeVg.addView(childView, insertIdx, lp)
                            } else {
                                childView.layoutParams = lp
                            }
                        }
                    }
                    activeVg.requestLayout()
                    activeVg.invalidate()
                } catch (_: Throwable) {
                }
            }
        }
        syncAndroidView()
        return view
    }

    override fun syncAndroidView() {
        super.syncAndroidView()
        AndroidViewHandle.runOnMainThread {
            try {
                val flexView = (nativeWidget.childHostViewGroup ?: nativeWidget.androidView) as? AndroidFlexContainerView
                if (flexView != null) {
                    flexView.flexDirection = nativeWidget.flexDirection
                    flexView.flexWrap = nativeWidget.flexWrap
                    flexView.alignItems = nativeWidget.alignItems
                    flexView.justifyContent = nativeWidget.justifyContent
                    flexView.gapPx = nativeWidget.gapPx
                    applyFlexOverflowPolicy(flexView)
                    val listener = nativeWidget.onScrollListener
                    flexView.onScrollListener = if (listener != null) {
                        { sxPx, syPx ->
                            val sxDp = AndroidViewHandle.pxToDp(sxPx)
                            val syDp = AndroidViewHandle.pxToDp(syPx)
                            nativeWidget.scrollX = sxDp
                            nativeWidget.scrollY = syDp
                            listener(sxDp, syDp)
                        }
                    } else {
                        { sxPx, syPx ->
                            nativeWidget.scrollX = AndroidViewHandle.pxToDp(sxPx)
                            nativeWidget.scrollY = AndroidViewHandle.pxToDp(syPx)
                        }
                    }
                }
            } catch (_: Throwable) {
            }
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
        val ctx = AndroidViewHandle.activeContext
        if (ctx != null) {
            ensureOwnAndroidView(ctx)
            (childImpl as? AndroidBaseNativeImpl)?.ensureAndroidView(ctx)
        }
        nativeWidget.addChild(childHandle, index)
        (childImpl as? AndroidBaseNativeImpl)?.onStyleEngineModeChanged()
        syncAndroidView()
    }

    override fun removeChildNative(childImpl: NativeImpl<*>) {
        synchronized(childNativeImpls) {
            childNativeImpls.remove(childImpl)
        }
        val childHandle = childImpl.nativeWidget as? AndroidViewHandle ?: return
        nativeWidget.removeChild(childHandle)
        syncAndroidView()
    }

    override fun clearChildrenNative() {
        synchronized(childNativeImpls) {
            childNativeImpls.clear()
        }
        nativeWidget.clearChildren()
        syncAndroidView()
    }

    override fun syncOverflowPolicy(overflowX: OverflowBehavior, overflowY: OverflowBehavior) {
        nativeWidget.overflowX = overflowX
        nativeWidget.overflowY = overflowY
        AndroidViewHandle.runOnMainThread {
            try {
                (nativeWidget.androidView as? AndroidFlexContainerView)?.setOverflowPolicy(overflowX, overflowY)
            } catch (_: Throwable) {
            }
        }
    }

    override fun setScrollPosition(x: Int, y: Int, smooth: Boolean) {
        val allowsX = nativeWidget.overflowX == OverflowBehavior.AUTO ||
            nativeWidget.overflowX == OverflowBehavior.SCROLL ||
            nativeWidget.overflowX == OverflowBehavior.HIDDEN
        val allowsY = nativeWidget.overflowY == OverflowBehavior.AUTO ||
            nativeWidget.overflowY == OverflowBehavior.SCROLL ||
            nativeWidget.overflowY == OverflowBehavior.HIDDEN
        val targetX = if (allowsX) x.coerceAtLeast(0) else 0
        val targetY = if (allowsY) y.coerceAtLeast(0) else 0
        nativeWidget.scrollX = targetX
        nativeWidget.scrollY = targetY
        AndroidViewHandle.runOnMainThread {
            try {
                val flexView = nativeWidget.androidView as? AndroidFlexContainerView
                flexView?.setScrollPosition(
                    AndroidViewHandle.dpToPx(targetX),
                    AndroidViewHandle.dpToPx(targetY),
                    smooth
                )
                if (flexView != null && flexView.width > 0) {
                    nativeWidget.scrollX = AndroidViewHandle.pxToDp(flexView.scrollX)
                    nativeWidget.scrollY = AndroidViewHandle.pxToDp(flexView.scrollY)
                }
            } catch (_: Throwable) {
            }
        }
    }

    override fun getScrollX(): Int {
        val flexView = nativeWidget.androidView as? AndroidFlexContainerView
        return if (flexView != null && flexView.width > 0) {
            AndroidViewHandle.pxToDp(flexView.scrollX)
        } else {
            nativeWidget.scrollX
        }
    }

    override fun getScrollY(): Int {
        val flexView = nativeWidget.androidView as? AndroidFlexContainerView
        return if (flexView != null && flexView.height > 0) {
            AndroidViewHandle.pxToDp(flexView.scrollY)
        } else {
            nativeWidget.scrollY
        }
    }

    override fun getScrollWidth(): Int {
        val flexView = nativeWidget.androidView as? AndroidFlexContainerView
        return if (flexView != null && flexView.contentWidthPx > 0) {
            AndroidViewHandle.pxToDp(flexView.contentWidthPx)
        } else {
            nativeWidget.bounds.width
        }
    }

    override fun getScrollHeight(): Int {
        val flexView = nativeWidget.androidView as? AndroidFlexContainerView
        return if (flexView != null && flexView.contentHeightPx > 0) {
            AndroidViewHandle.pxToDp(flexView.contentHeightPx)
        } else {
            nativeWidget.bounds.height
        }
    }

    override fun setOnScroll(listener: ((scrollX: Int, scrollY: Int) -> Unit)?) {
        nativeWidget.onScrollListener = listener
        AndroidViewHandle.runOnMainThread {
            try {
                val flexView = nativeWidget.androidView as? AndroidFlexContainerView ?: return@runOnMainThread
                flexView.onScrollListener = if (listener != null) {
                    { sxPx, syPx ->
                        val sxDp = AndroidViewHandle.pxToDp(sxPx)
                        val syDp = AndroidViewHandle.pxToDp(syPx)
                        nativeWidget.scrollX = sxDp
                        nativeWidget.scrollY = syDp
                        listener(sxDp, syDp)
                    }
                } else {
                    { sxPx, syPx ->
                        nativeWidget.scrollX = AndroidViewHandle.pxToDp(sxPx)
                        nativeWidget.scrollY = AndroidViewHandle.pxToDp(syPx)
                    }
                }
            } catch (_: Throwable) {
            }
        }
    }

    override fun enableHardwareLayerCache(enabled: Boolean) {
        AndroidViewHandle.runOnMainThread {
            try {
                nativeWidget.androidView?.setLayerType(
                    if (enabled) View.LAYER_TYPE_HARDWARE else View.LAYER_TYPE_NONE,
                    null
                )
            } catch (_: Throwable) {
            }
        }
    }

    override fun onStyleEngineModeChanged() {
        super.onStyleEngineModeChanged()
        for (child in snapshotChildNativeImpls()) {
            (child as? AndroidBaseNativeImpl)?.onStyleEngineModeChanged()
        }
    }
}
