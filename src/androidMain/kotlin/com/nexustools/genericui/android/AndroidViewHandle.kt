package com.nexustools.genericui.android

import android.content.Context
import android.view.View
import android.view.ViewGroup
import com.nexustools.genericui.component.layout.LayerAlignment
import com.nexustools.genericui.component.shell.Application
import com.nexustools.genericui.enums.bootstrap.AlignItems
import com.nexustools.genericui.enums.bootstrap.FlexDirection
import com.nexustools.genericui.enums.bootstrap.FlexWrap
import com.nexustools.genericui.enums.bootstrap.JustifyContent
import com.nexustools.genericui.enums.bootstrap.OverflowBehavior
import com.nexustools.genericui.enums.css.CssPosition
import com.nexustools.genericui.enums.ui.ThemeMode
import com.nexustools.genericui.geometry.EdgeInsets
import com.nexustools.genericui.geometry.Rect
import com.nexustools.genericui.style.css.CssLength
import com.nexustools.genericui.style.css.CssResolveContext
import com.nexustools.genericui.style.css.CssTransform
import com.nexustools.genericui.style.theme.SystemThemeDetector
import kotlin.math.roundToInt

/**
 * Wraps an Android [View] / [ViewGroup] instance while remaining safe to construct in headless JVM unit tests
 * when no Android [Context] is attached yet.
 */
class AndroidViewHandle(
    val viewClassName: String = "android.view.View",
    @field:Volatile var androidView: View? = null
) {
    var tagId: String = ""
    var text: String = ""
    var hint: String = ""
    var tooltip: String? = null
    var visible: Boolean = true
    var enabled: Boolean = true
    var alpha: Float = 1.0f
    var bounds: Rect = Rect(0, 0, 412, 915)
    var padding: EdgeInsets = EdgeInsets.ZERO
    var margin: EdgeInsets = EdgeInsets.ZERO
    var scrollX: Int = 0
    var scrollY: Int = 0
    val classes: MutableSet<String> = linkedSetOf()
    val attributes: MutableMap<String, String> = linkedMapOf()

    var flexDirection: FlexDirection = FlexDirection.COLUMN
    var flexWrap: FlexWrap = FlexWrap.NOWRAP
    var alignItems: AlignItems = AlignItems.STRETCH
    var justifyContent: JustifyContent = JustifyContent.START
    var gapPx: Int = 0
    var layoutWeight: Float = 0f
    var fillMaxWidth: Boolean = false
    var fillMaxHeight: Boolean = false
    var maxLines: Int = Int.MAX_VALUE
    var hasExplicitPreferredWidth: Boolean = false
    var hasExplicitPreferredHeight: Boolean = false
    var aspectRatio: Float = 0f
    var stackingMode: com.nexustools.genericui.component.layout.ContainerStackingMode =
        com.nexustools.genericui.component.layout.ContainerStackingMode.FLOW
    var isLayeredContainer: Boolean = false
    var isRatioContainer: Boolean = false
    var isLayerItem: Boolean = false
    var layerFill: Boolean = false
    var layerFloat: Boolean = false
    var layerAlignment: LayerAlignment = LayerAlignment.TOP_START
    var layerOffsetXPx: Int = 0
    var layerOffsetYPx: Int = 0
    var layerLeftPercent: Float? = null
    var layerTopPercent: Float? = null
    var layerRightPx: Int? = null
    var layerBottomPx: Int? = null
    var layerZIndex: Int = 0
    var layerPassThrough: Boolean = false
    var cssPointerEventsNone: Boolean = false
    var explicitCssPointerAuto: Boolean = false
    var widthPercent: Float? = null
    var heightPercent: Float? = null
    var cssPosition: CssPosition = CssPosition.STATIC
    var cssTop: CssLength? = null
    var cssRight: CssLength? = null
    var cssBottom: CssLength? = null
    var cssLeft: CssLength? = null
    var cssTransform: CssTransform = CssTransform.IDENTITY
    var isWindowRootHost: Boolean = false
    var overflowBehavior: OverflowBehavior? = null
    var overflowX: OverflowBehavior = OverflowBehavior.VISIBLE
    var overflowY: OverflowBehavior = OverflowBehavior.VISIBLE
    var onScrollListener: ((Int, Int) -> Unit)? = null
    var onViewMutated: (() -> Unit)? = null

    /**
     * Optional inner [ViewGroup] that receives child views when [androidView] is a wrapper
     * such as `ScrollView` (which can only host a single direct child view).
     */
    var childHostViewGroup: ViewGroup? = null

    @Volatile
    var disposed: Boolean = false

    @Volatile
    internal var deferNativeChildMutationsToOwner: Boolean = false

    @Volatile
    var parentHandle: AndroidViewHandle? = null
        private set

    private val childrenLock = Any()
    private val _children = mutableListOf<AndroidViewHandle>()
    val children: List<AndroidViewHandle>
        get() = synchronized(childrenLock) { _children.toList() }

    internal fun attachChildHandleOnMainThread(child: AndroidViewHandle) {
        if (deferNativeChildMutationsToOwner) return
        attachChildViewOnMainThread(child)
    }

    private fun attachChildViewOnMainThread(child: AndroidViewHandle) {
        val isLiveChild = synchronized(childrenLock) {
            !disposed && !child.disposed && child.parentHandle === this && _children.contains(child)
        }
        if (!isLiveChild) return
        val vg = childHostViewGroup ?: (androidView as? ViewGroup) ?: return
        val cv = child.androidView ?: return
        if (vg === cv) return
        val lp = if (vg is AndroidFlexContainerView) {
            AndroidFlexContainerView.buildLayoutParamsFor(child)
        } else {
            val w = when {
                child.fillMaxWidth || child.attributes["layoutWidth"] == "MATCH_PARENT" ->
                    ViewGroup.LayoutParams.MATCH_PARENT
                child.hasExplicitPreferredWidth && child.bounds.width > 0 ->
                    dpToPx(child.bounds.width)
                else -> ViewGroup.LayoutParams.WRAP_CONTENT
            }
            val h = when {
                child.fillMaxHeight || child.attributes["layoutHeight"] == "MATCH_PARENT" ->
                    ViewGroup.LayoutParams.MATCH_PARENT
                child.hasExplicitPreferredHeight && child.bounds.height > 0 ->
                    dpToPx(child.bounds.height)
                else -> ViewGroup.LayoutParams.WRAP_CONTENT
            }
            ViewGroup.MarginLayoutParams(w, h).apply {
                setMargins(
                    dpToPx(child.margin.left),
                    dpToPx(child.margin.top),
                    dpToPx(child.margin.right),
                    dpToPx(child.margin.bottom)
                )
            }
        }
        val isHostedInActivity = (cv.parent as? View)?.getTag(GenericUiFragmentActivity.TAG_ACTIVITY_CONTENT_HOST) == true
        val needsReattach = cv.parent === vg && vg.isAttachedToWindow && !cv.isAttachedToWindow
        if (needsReattach) {
            vg.removeView(cv)
        }
        if ((cv.parent !== vg || needsReattach) && !isHostedInActivity) {
            (cv.parent as? ViewGroup)?.removeView(cv)
            val logicalIdx = synchronized(childrenLock) {
                if (disposed || child.disposed || child.parentHandle !== this) -1 else _children.indexOf(child)
            }
            if (logicalIdx < 0) return
            val insertIdx = logicalIdx.coerceIn(0, vg.childCount)
            vg.addView(cv, insertIdx, lp)
        } else if (cv.parent === vg) {
            cv.layoutParams = lp
        }
        val grandChildren = synchronized(child.childrenLock) { child._children.toList() }
        for (grandChild in grandChildren) {
            child.attachChildViewOnMainThread(grandChild)
        }
        vg.requestLayout()
        vg.invalidate()
    }

    fun addChild(child: AndroidViewHandle, index: Int = -1) {
        if (disposed || child.disposed) return
        child.removeFromParent()
        synchronized(childrenLock) {
            if (disposed || child.disposed) return
            child.parentHandle = this
            _children.remove(child)
            if (index < 0 || index >= _children.size) {
                _children.add(child)
            } else {
                _children.add(index, child)
            }
        }
        if (!deferNativeChildMutationsToOwner) {
            runOnMainThread {
                try {
                    attachChildViewOnMainThread(child)
                } catch (_: Throwable) {
                }
            }
        }
        onViewMutated?.invoke()
    }

    fun removeChild(child: AndroidViewHandle) {
        val removed = synchronized(childrenLock) {
            if (_children.remove(child)) {
                if (child.parentHandle === this) {
                    child.parentHandle = null
                }
                true
            } else {
                false
            }
        }
        if (removed) {
            if (!deferNativeChildMutationsToOwner) {
                runOnMainThread {
                    try {
                        if (child.parentHandle !== this) {
                            val vg = childHostViewGroup ?: (androidView as? ViewGroup)
                            val cv = child.androidView
                            if (vg != null && cv != null && cv.parent === vg) {
                                vg.removeView(cv)
                            }
                        }
                    } catch (_: Throwable) {
                    }
                }
            }
            onViewMutated?.invoke()
        }
    }

    fun removeFromParent() {
        parentHandle?.removeChild(this)
    }

    fun dispose() {
        disposed = true
        removeFromParent()
    }

    fun clearChildren() {
        synchronized(childrenLock) {
            for (c in _children) {
                if (c.parentHandle === this) {
                    c.parentHandle = null
                }
            }
            _children.clear()
        }
        if (!deferNativeChildMutationsToOwner) {
            runOnMainThread {
                try {
                    val vg = childHostViewGroup ?: (androidView as? ViewGroup)
                    if (vg != null) {
                        vg.removeAllViews()
                        val snapshot = synchronized(childrenLock) { _children.toList() }
                        for (c in snapshot) {
                            attachChildViewOnMainThread(c)
                        }
                    }
                } catch (_: Throwable) {
                }
            }
        }
        onViewMutated?.invoke()
    }

    companion object {
        @Volatile
        var activeContext: Context? = null

        @Volatile
        private var cachedMainHandler: android.os.Handler? = null

        private fun obtainMainHandler(looper: android.os.Looper): android.os.Handler? {
            val existing = cachedMainHandler
            val sameLooper = if (existing != null) {
                try {
                    existing.looper === looper
                } catch (_: Throwable) {
                    false
                }
            } else {
                false
            }
            if (sameLooper) {
                return existing
            }
            return try {
                android.os.Handler(looper).also { cachedMainHandler = it }
            } catch (_: Throwable) {
                null
            }
        }

        fun isOnMainThread(): Boolean {
            val looper = try {
                android.os.Looper.getMainLooper()
            } catch (_: Throwable) {
                null
            }
            val looperThread: Thread? = try {
                looper?.thread
            } catch (_: Throwable) {
                null
            }
            return looper == null || looperThread == null || looperThread === Thread.currentThread()
        }

        fun runOnMainThread(block: () -> Unit) {
            val looper = try {
                android.os.Looper.getMainLooper()
            } catch (_: Throwable) {
                null
            }
            val looperThread: Thread? = try {
                looper?.thread
            } catch (_: Throwable) {
                null
            }
            if (looper == null || looperThread == null || looperThread === Thread.currentThread()) {
                block()
            } else {
                val h = obtainMainHandler(looper)
                if (h != null) {
                    h.post(block)
                } else if (activeContext == null) {
                    block()
                }
            }
        }

        fun postOnMainThread(block: () -> Unit) {
            val looper = try {
                android.os.Looper.getMainLooper()
            } catch (_: Throwable) {
                null
            }
            val h = if (looper != null) obtainMainHandler(looper) else null
            if (h != null) {
                h.post(block)
            } else {
                block()
            }
        }

        fun dispatchOnLogicThread(block: () -> Unit) {
            if (com.nexustools.genericui.core.GenericUI.activeFactory != null &&
                com.nexustools.genericui.threading.GenericUiThreading.isSplitThreadingEnabled &&
                !com.nexustools.genericui.threading.GenericUiThreading.isOnLogicThread()
            ) {
                com.nexustools.genericui.threading.GenericUiThreading.runOnLogic(block)
            } else {
                block()
            }
        }

        fun density(): Float = try {
            activeContext?.resources?.displayMetrics?.density?.takeIf { it > 0f }
        } catch (_: Throwable) {
            null
        } ?: 1f

        fun fontScale(): Float = try {
            val metrics = activeContext?.resources?.displayMetrics
            val d = metrics?.density?.takeIf { it > 0f } ?: 1f
            val sd = metrics?.scaledDensity?.takeIf { it > 0f } ?: d
            (sd / d).coerceAtLeast(0.5f)
        } catch (_: Throwable) {
            1f
        }

        fun resolveContext(referenceBasisPx: Float = 0f, context: Context? = activeContext): CssResolveContext {
            val metrics = try {
                (context ?: activeContext)?.resources?.displayMetrics
            } catch (_: Throwable) {
                null
            }
            val density = metrics?.density?.takeIf { it > 0f } ?: 1f
            val scaledDensity = metrics?.scaledDensity?.takeIf { it > 0f } ?: density
            val vw = metrics?.widthPixels?.takeIf { it > 0 }?.toFloat() ?: 1280f
            val vh = metrics?.heightPixels?.takeIf { it > 0 }?.toFloat() ?: 800f
            return CssResolveContext(
                referenceBasisPx = referenceBasisPx,
                viewportWidthPx = vw,
                viewportHeightPx = vh,
                densityScale = density,
                fontScale = (scaledDensity / density).coerceAtLeast(0.5f)
            )
        }

        internal fun resolveDpContext(context: Context? = activeContext): CssResolveContext {
            val metrics = try {
                (context ?: activeContext)?.resources?.displayMetrics
            } catch (_: Throwable) {
                null
            }
            val density = metrics?.density?.takeIf { it > 0f } ?: 1f
            val scaledDensity = metrics?.scaledDensity?.takeIf { it > 0f } ?: density
            val vw = metrics?.widthPixels?.takeIf { it > 0 }?.let { it.toFloat() / density } ?: 1280f
            val vh = metrics?.heightPixels?.takeIf { it > 0 }?.let { it.toFloat() / density } ?: 800f
            return CssResolveContext(
                referenceBasisPx = 0f,
                viewportWidthPx = vw,
                viewportHeightPx = vh,
                densityScale = 1f,
                fontScale = (scaledDensity / density).coerceAtLeast(0.5f)
            )
        }

        fun dpToPx(dp: Int): Int = (dp * density()).roundToInt()

        fun dpToPx(dp: Float): Int = (dp * density()).roundToInt()

        fun pxToDp(px: Int): Int = (px / density().coerceAtLeast(1f)).roundToInt()

        fun dpToPxFloat(dp: Float): Float = dp * density()

        fun spToPxFloat(sp: Float): Float = try {
            val scaled = activeContext?.resources?.displayMetrics?.scaledDensity?.takeIf { it > 0f } ?: density()
            sp * scaled
        } catch (_: Throwable) {
            sp
        }

        fun isDarkTheme(): Boolean {
            val appResolved = Application.current?.getResolvedTheme()
            if (appResolved == ThemeMode.DARK) return true
            if (appResolved == ThemeMode.LIGHT) return false
            return SystemThemeDetector.detectSystemTheme() == ThemeMode.DARK
        }

        private fun isLiveActivityContext(context: Context?): Boolean {
            var cur = context
            while (cur is android.content.ContextWrapper) {
                if (cur is android.app.Activity) {
                    return !cur.isFinishing && !cur.isDestroyed
                }
                cur = cur.baseContext
            }
            return (cur as? android.app.Activity)?.let { !it.isFinishing && !it.isDestroyed } == true
        }

        fun updateActiveContextIfAppropriate(context: Context?) {
            if (context == null) return
            val current = activeContext
            if (isLiveActivityContext(current) && !isLiveActivityContext(context)) {
                return
            }
            activeContext = context
        }

        fun resolveThemedUiContext(preferred: Context? = null): Context? {
            val candidate = when {
                isLiveActivityContext(preferred) -> preferred!!
                else -> AndroidActivityRegistry.resolveActiveActivity()
                    ?.takeIf { !it.isFinishing && !it.isDestroyed }
                    ?: preferred
                    ?: activeContext
                    ?: return null
            }
            val tv = android.util.TypedValue()
            val hasAppCompat = try {
                val theme = candidate.theme
                theme != null &&
                    theme.resolveAttribute(androidx.appcompat.R.attr.windowActionBar, tv, true) &&
                    theme.resolveAttribute(androidx.appcompat.R.attr.colorPrimary, tv, true)
            } catch (_: Throwable) {
                false
            }
            if (hasAppCompat) {
                return candidate
            }
            val themeRes = if (isDarkTheme()) {
                com.google.android.material.R.style.Theme_MaterialComponents_NoActionBar
            } else {
                com.google.android.material.R.style.Theme_MaterialComponents_Light_NoActionBar
            }
            return try {
                androidx.appcompat.view.ContextThemeWrapper(candidate, themeRes)
            } catch (_: Throwable) {
                android.view.ContextThemeWrapper(candidate, themeRes)
            }
        }
    }
}
