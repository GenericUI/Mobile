package com.nexustools.genericui.android

import android.content.Context
import android.os.Build
import android.view.View
import android.view.ViewGroup
import android.widget.ScrollView
import com.nexustools.genericui.enums.bootstrap.AlignItems
import com.nexustools.genericui.enums.bootstrap.FlexDirection
import com.nexustools.genericui.enums.bootstrap.OverflowBehavior
import com.nexustools.genericui.nativeimpl.layout.ScrollViewNativeImpl

/**
 * Android `android.widget.ScrollView` implementation of [ScrollViewNativeImpl]
 * hosting an inner [AndroidFlexContainerView] so multiple children can be added safely.
 */
class AndroidScrollViewImpl : AndroidBaseContainerNativeImpl("androidx.core.widget.NestedScrollView", "overflow-auto"), ScrollViewNativeImpl<AndroidViewHandle> {

    private var innerContainerView: AndroidFlexContainerView? = null

    init {
        nativeWidget.fillMaxWidth = true
        nativeWidget.overflowY = OverflowBehavior.AUTO
        syncAndroidView()
    }

    override fun createDefaultAndroidView(context: Context): View? {
        val scrollView = ScrollView(context).apply {
            isFillViewport = true
            isVerticalScrollBarEnabled = true
        }
        val inner = AndroidFlexContainerView(context).apply {
            flexDirection = FlexDirection.COLUMN
            alignItems = AlignItems.STRETCH
        }
        innerContainerView = inner
        nativeWidget.childHostViewGroup = inner
        scrollView.addView(
            inner,
            ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        )
        attachScrollListenerIfSupported(scrollView)
        return scrollView
    }

    private fun attachScrollListenerIfSupported(scrollView: ScrollView) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            try {
                scrollView.setOnScrollChangeListener { _, scrollX, scrollY, _, _ ->
                    val sxDp = AndroidViewHandle.pxToDp(scrollX)
                    val syDp = AndroidViewHandle.pxToDp(scrollY)
                    nativeWidget.scrollX = sxDp
                    nativeWidget.scrollY = syDp
                    nativeWidget.onScrollListener?.invoke(sxDp, syDp)
                }
            } catch (_: Throwable) {
            }
        }
    }

    override fun syncOverflowPolicy(overflowX: OverflowBehavior, overflowY: OverflowBehavior) {
        nativeWidget.overflowX = overflowX
        nativeWidget.overflowY = overflowY
        AndroidViewHandle.runOnMainThread {
            try {
                val sv = nativeWidget.androidView as? ScrollView ?: return@runOnMainThread
                val clip = overflowX != OverflowBehavior.VISIBLE || overflowY != OverflowBehavior.VISIBLE
                sv.clipChildren = clip
                sv.clipToPadding = clip
                sv.isVerticalScrollBarEnabled = overflowY == OverflowBehavior.AUTO || overflowY == OverflowBehavior.SCROLL
                sv.isHorizontalScrollBarEnabled = overflowX == OverflowBehavior.AUTO || overflowX == OverflowBehavior.SCROLL
                sv.isScrollbarFadingEnabled = overflowY != OverflowBehavior.SCROLL && overflowX != OverflowBehavior.SCROLL
                if (overflowY == OverflowBehavior.CLIP) {
                    sv.scrollTo(sv.scrollX, 0)
                }
            } catch (_: Throwable) {
            }
        }
    }

    override fun setScrollPosition(x: Int, y: Int, smooth: Boolean) {
        if (nativeWidget.overflowY == OverflowBehavior.CLIP || nativeWidget.overflowY == OverflowBehavior.VISIBLE) {
            nativeWidget.scrollX = 0
            nativeWidget.scrollY = 0
            return
        }
        nativeWidget.scrollX = x.coerceAtLeast(0)
        nativeWidget.scrollY = y.coerceAtLeast(0)
        try {
            val sv = nativeWidget.androidView as? ScrollView
            sv?.post {
                try {
                    val tx = AndroidViewHandle.dpToPx(nativeWidget.scrollX)
                    val ty = AndroidViewHandle.dpToPx(nativeWidget.scrollY)
                    if (smooth) sv.smoothScrollTo(tx, ty) else sv.scrollTo(tx, ty)
                } catch (_: Throwable) {
                }
            }
        } catch (_: Throwable) {
        }
    }

    override fun getScrollX(): Int {
        val sv = nativeWidget.androidView as? ScrollView
        return if (sv != null && sv.width > 0) AndroidViewHandle.pxToDp(sv.scrollX) else nativeWidget.scrollX
    }

    override fun getScrollY(): Int {
        val sv = nativeWidget.androidView as? ScrollView
        return if (sv != null && sv.height > 0) AndroidViewHandle.pxToDp(sv.scrollY) else nativeWidget.scrollY
    }

    override fun getScrollWidth(): Int {
        val inner = innerContainerView
        return if (inner != null && inner.contentWidthPx > 0) AndroidViewHandle.pxToDp(inner.contentWidthPx) else nativeWidget.bounds.width
    }

    override fun getScrollHeight(): Int {
        val inner = innerContainerView
        return if (inner != null && inner.contentHeightPx > 0) AndroidViewHandle.pxToDp(inner.contentHeightPx) else nativeWidget.bounds.height
    }

    override fun setOnScroll(listener: ((scrollX: Int, scrollY: Int) -> Unit)?) {
        nativeWidget.onScrollListener = listener
        AndroidViewHandle.runOnMainThread {
            try {
                (nativeWidget.androidView as? ScrollView)?.let { attachScrollListenerIfSupported(it) }
            } catch (_: Throwable) {
            }
        }
    }

    override fun scrollTo(x: Int, y: Int) {
        setScrollPosition(x, y, smooth = false)
    }

    override fun scrollToBottom() {
        if (nativeWidget.overflowY == OverflowBehavior.CLIP) return
        nativeWidget.scrollY = nativeWidget.bounds.height
        try {
            val sv = nativeWidget.androidView as? ScrollView
            sv?.post {
                try {
                    sv.fullScroll(View.FOCUS_DOWN)
                } catch (_: Throwable) {
                }
            }
        } catch (_: Throwable) {
        }
    }
}
