package com.nexustools.genericui.android

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ObjectAnimator
import android.animation.PropertyValuesHolder
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.drawable.GradientDrawable
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.animation.LinearInterpolator
import android.view.animation.PathInterpolator
import android.widget.TextView
import com.nexustools.genericui.component.layout.ContainerStackingMode
import com.nexustools.genericui.component.layout.LayerAlignment
import com.nexustools.genericui.core.NativeImpl
import com.nexustools.genericui.enums.bootstrap.*
import com.nexustools.genericui.enums.css.CssDisplay
import com.nexustools.genericui.enums.css.CssPointerEvents
import com.nexustools.genericui.enums.css.CssPosition
import com.nexustools.genericui.enums.css.CssUnit
import com.nexustools.genericui.enums.css.CssVisibility
import com.nexustools.genericui.enums.ui.ThemeMode
import com.nexustools.genericui.event.KeyEvent
import com.nexustools.genericui.event.PointerDragManager
import com.nexustools.genericui.event.PointerEvent
import com.nexustools.genericui.event.PopupMouseCaptureManager
import com.nexustools.genericui.event.WheelEvent
import com.nexustools.genericui.geometry.EdgeInsets
import com.nexustools.genericui.geometry.Rect
import com.nexustools.genericui.geometry.Size
import com.nexustools.genericui.mobile.gesture.MobileGestureRecognizer
import com.nexustools.genericui.style.bootstrap.ComponentBootstrap
import com.nexustools.genericui.style.color.BootstrapColorPalette
import com.nexustools.genericui.style.color.RgbaColor
import com.nexustools.genericui.style.css.ComponentStyle
import com.nexustools.genericui.style.css.ComputedStyle
import com.nexustools.genericui.style.css.CssAspectRatio
import com.nexustools.genericui.style.css.CssLength
import com.nexustools.genericui.style.css.CssProperty
import com.nexustools.genericui.style.css.CssResolveContext
import com.nexustools.genericui.style.css.CssTransform
import com.nexustools.genericui.style.css.CssTransformOp
import com.nexustools.genericui.style.css.StyledVisualSpec
import com.nexustools.genericui.style.mapper.BootstrapClassMapper
import com.nexustools.genericui.style.mapper.BootstrapStyleSnapshot
import com.nexustools.genericui.style.policy.AestheticStylePolicy
import com.nexustools.genericui.style.policy.StyleEngineMode
import com.nexustools.genericui.style.transition.CssTransitionSpec
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * Base [NativeImpl] for the `:android` backend.
 *
 * - User custom classes (`setClass`, `getClass`, `getClasses`, `addClass`, `removeClass`, `hasClass`)
 *   are strictly isolated from Bootstrap 5 enum classes (`styleSnapshot`).
 * - When `type == null` and no custom background color is set, native Android/Material system control
 *   appearance is preserved (`useSystemControlAppearance = true`). When a [BootstrapType] is set,
 *   tints the control using [BootstrapColorPalette].
 */
open class AndroidBaseNativeImpl(
    viewClassName: String = "android.view.View",
    override val componentClassPrefix: String = "",
    initialView: View? = null,
    initialTagName: String = ""
) : NativeImpl<AndroidViewHandle> {

    override val nativeWidget: AndroidViewHandle = AndroidViewHandle(viewClassName, initialView).also {
        if (initialTagName.isNotBlank()) {
            it.attributes["data-genericui-tag"] = initialTagName
            it.attributes["tagName"] = initialTagName
        }
    }

    val gestureRecognizer: MobileGestureRecognizer = MobileGestureRecognizer()

    protected var styleSnapshot: BootstrapStyleSnapshot =
        BootstrapStyleSnapshot(componentPrefix = componentClassPrefix)

    internal fun currentStyleSnapshot(): BootstrapStyleSnapshot = styleSnapshot

    protected var customStyleBackgroundColor: RgbaColor? = null
    protected var customStyleTextColor: RgbaColor? = null
    protected var customStyleBorderColor: RgbaColor? = null
    protected var customStyleBorderWidthPx: Float? = null
    protected var customStyleBorderRadiusPx: Float? = null
    protected var customStyleFontSizePx: Float? = null
    protected var customStyleFontWeightNumeric: Int? = null
    protected var explicitGapDp: Int? = null
    protected var baseComponentStyle: ComponentStyle? = null
    protected var baseComputedStyle: ComputedStyle? = null
    protected var rawLayoutComponentStyle: ComponentStyle? = null
    protected var rawLayoutComputedStyle: ComputedStyle? = null
    private var lastAppliedBootstrapWidth: BootstrapWidth? = null
    private var lastAppliedBootstrapHeight: BootstrapHeight? = null

    open val componentTagName: String
        get() = nativeWidget.attributes["data-genericui-tag"]
            ?: nativeWidget.attributes["tagName"]
            ?: ""

    internal fun resolveExplicitStyleEngineMode(
        attributes: Map<String, String> = nativeWidget.attributes
    ): StyleEngineMode = when (attributes["data-style-engine"]?.trim()?.lowercase()) {
        "custom" -> StyleEngineMode.CUSTOM
        "native" -> StyleEngineMode.NATIVE
        else -> StyleEngineMode.INHERIT
    }

    internal fun isInCustomStyleEngineSubtree(): Boolean {
        var cur: AndroidViewHandle? = nativeWidget
        while (cur != null) {
            when (resolveExplicitStyleEngineMode(cur.attributes)) {
                StyleEngineMode.CUSTOM -> return true
                StyleEngineMode.NATIVE -> return false
                StyleEngineMode.INHERIT -> cur = cur.parentHandle
            }
        }
        return false
    }

    protected open fun allowsSystemAestheticStyles(): Boolean {
        if (resolveExplicitStyleEngineMode() == StyleEngineMode.NATIVE) return false
        if (isInCustomStyleEngineSubtree()) return true
        if (this is AndroidStyledContainerImpl ||
            this is AndroidStyledComponentImpl ||
            this is AndroidStyledButtonImpl ||
            this is AndroidStyledTextInputImpl
        ) {
            return true
        }
        if (allowsBootstrapNonControlColor()) return false
        return AestheticStylePolicy.isExplicitlyStyledTagOrPrefix(componentTagName, componentClassPrefix)
    }

    protected open fun allowsSemanticSurfaceChrome(): Boolean = allowsBootstrapNonControlColor()

    protected open fun allowsBackdropBlur(): Boolean =
        this is AndroidStyledContainerImpl ||
            this is AndroidStyledComponentImpl ||
            this is AndroidStyledButtonImpl ||
            this is AndroidStyledTextInputImpl

    protected open fun allowsBootstrapButtonTinting(): Boolean =
        this is AndroidButtonImpl && this !is AndroidStyledButtonImpl

    internal fun allowsBootstrapTintingForControl(): Boolean =
        allowsBootstrapButtonTinting() || allowsBootstrapColorForStyledSpec()

    protected open fun allowsBootstrapNonControlColor(): Boolean =
        AestheticStylePolicy.isBootstrapSpecificNonControlTagOrPrefix(componentTagName, componentClassPrefix)

    protected open fun allowsBootstrapColorForStyledSpec(): Boolean =
        this is AndroidStyledButtonImpl || allowsBootstrapNonControlColor() || isInCustomStyleEngineSubtree()

    internal fun snapshotForStyledVisuals(): BootstrapStyleSnapshot =
        if (allowsBootstrapColorForStyledSpec()) {
            styleSnapshot
        } else {
            styleSnapshot.copy(
                type = null,
                backgroundType = null,
                textColorType = null,
                borderType = null
            )
        }

    internal fun sanitizeIncomingStyledVisuals(spec: StyledVisualSpec): StyledVisualSpec {
        if (allowsBootstrapColorForStyledSpec()) return spec
        val semType = styleSnapshot.type?.takeIf { it.isSemantic }
            ?: styleSnapshot.backgroundType?.takeIf { it.isSemantic }
        val textType = styleSnapshot.textColorType?.takeIf { it.isSemantic }
        val borderType = styleSnapshot.borderType?.takeIf { it.isSemantic }
        if (semType == null && textType == null && borderType == null) return spec

        val isDark = AndroidViewHandle.isDarkTheme()
        val explicitBg = rawLayoutComponentStyle?.backgroundColor ?: baseComputedStyle?.backgroundColor
        val explicitFg = rawLayoutComponentStyle?.color ?: baseComputedStyle?.textColor
        val explicitBorder = rawLayoutComponentStyle?.borderColor ?: baseComputedStyle?.borderColor

        var sanitized = spec
        if (explicitBg == null && semType != null && !styleSnapshot.outline) {
            val bsBg = BootstrapColorPalette.resolveColor(semType, isDark)
            if (sanitized.backgroundColor == bsBg) {
                sanitized = sanitized.copy(backgroundColor = null)
            }
        }
        if (explicitFg == null && (semType != null || textType != null)) {
            val bsFg = textType?.let { BootstrapColorPalette.resolveColor(it, isDark) }
                ?: semType?.let {
                    if (styleSnapshot.outline) BootstrapColorPalette.resolveColor(it, isDark)
                    else BootstrapColorPalette.resolveForegroundOn(it, isDark)
                }
            if (bsFg != null && sanitized.textColor == bsFg) {
                sanitized = sanitized.copy(textColor = null)
            }
        }
        if (explicitBorder == null && (borderType != null || (semType != null && styleSnapshot.outline))) {
            val bsBorder = (borderType ?: semType)?.let { BootstrapColorPalette.resolveColor(it, isDark) }
            if (bsBorder != null && sanitized.borderColor == bsBorder) {
                val clearWidth = rawLayoutComponentStyle?.borderWidth == null &&
                    rawLayoutComponentStyle?.borderTopWidth == null &&
                    rawLayoutComputedStyle?.borderWidth == null &&
                    rawLayoutComputedStyle?.borderTopWidth == null &&
                    styleSnapshot.borderWidth == null &&
                    sanitized.borderWidthPx == 1f
                sanitized = sanitized.copy(
                    borderColor = null,
                    borderWidthPx = if (clearWidth) null else sanitized.borderWidthPx,
                    borderStyle = if (clearWidth) null else sanitized.borderStyle
                )
            }
        }
        return sanitized
    }

    internal fun resolveEffectiveCssPosition(): CssPosition {
        rawLayoutComponentStyle?.position?.let { return it }
        rawLayoutComputedStyle?.position?.let { return it }
        return when (styleSnapshot.position) {
            PositionMode.RELATIVE -> CssPosition.RELATIVE
            PositionMode.ABSOLUTE -> CssPosition.ABSOLUTE
            PositionMode.FIXED -> CssPosition.FIXED
            PositionMode.STICKY -> CssPosition.STICKY
            PositionMode.STATIC, null -> CssPosition.STATIC
        }
    }

    internal fun resolveEffectiveTransform(): CssTransform {
        rawLayoutComponentStyle?.transform?.let { return it }
        rawLayoutComputedStyle?.transform?.let { return it }
        return CssTransform.IDENTITY
    }

    protected open fun allowsSystemTypographyStyles(): Boolean =
        allowsSystemAestheticStyles() ||
            (this is AndroidTextImpl && !isBadgeComponent()) ||
            this is AndroidMarkdownViewImpl

    private var tooltipTextValue: String? = null
    protected var preferredSizeValue: Size? = null
    private var focusableState: Boolean = true
    private var focusedState: Boolean = false
    private var pendingFocusSync: Boolean = false
    private var hasSavedFocusableDefaults: Boolean = false
    private var savedFocusable: Boolean = false
    private var savedFocusableInTouchMode: Boolean = false
    private var savedApi26Focusable: Int = View.FOCUSABLE_AUTO
    private var savedDescendantFocusability: Int = ViewGroup.FOCUS_BEFORE_DESCENDANTS
    private var hasSavedChildHostFocusableDefaults: Boolean = false
    private var savedChildHostFocusable: Boolean = false
    private var savedChildHostFocusableInTouchMode: Boolean = false
    private var savedChildHostApi26Focusable: Int = View.FOCUSABLE_AUTO
    private var savedChildHostDescendantFocusability: Int = ViewGroup.FOCUS_BEFORE_DESCENDANTS
    private var hasAppliedCustomSurfaceDrawable: Boolean = false
    private var savedNativeBackground: android.graphics.drawable.Drawable? = null
    private var savedNativeBackgroundTintList: ColorStateList? = null
    private val transitionLock = Any()
    private val activePropertyCancelHooks = linkedMapOf<String, () -> Unit>()
    @Volatile
    private var activeOpacityTransitionTarget: Float? = null
    @Volatile
    private var batchAttachDepth: Int = 0
    @Volatile
    private var batchSyncDirty: Boolean = false

    override fun beginBatchAttach() {
        batchAttachDepth++
    }

    override fun endBatchAttach() {
        val shouldFlush = if (batchAttachDepth > 0) {
            batchAttachDepth--
            batchAttachDepth == 0 && batchSyncDirty
        } else {
            false
        }
        if (shouldFlush) {
            batchSyncDirty = false
            syncAndroidView()
        }
    }

    protected fun requestSyncAndroidView() {
        if (!baseInitComplete) return
        if (batchAttachDepth > 0) {
            batchSyncDirty = true
        } else {
            syncAndroidView()
        }
    }

    private var baseInitComplete: Boolean = false

    private var lastTouchX: Float = 0f
    private var lastTouchY: Float = 0f
    private var touchStartX: Float = 0f
    private var touchStartY: Float = 0f
    private var touchDownTimestampMs: Long = 0L
    private var longPressFiredForTouch: Boolean = false
    private var touchListenerAttachedView: View? = null
    private var hoverListenerAttachedView: View? = null
    private var lastBubbledMotionIdentity: Int = 0
    private var lastBubbledMotionAction: Int = -1
    private var lastBubbledMotionTime: Long = -1L

    protected var onClickListener: (() -> Unit)? = null
    protected var onDoubleClickListener: (() -> Unit)? = null
    protected var onContextMenuListener: ((PointerEvent) -> Unit)? = null
    protected var onPointerDownListener: ((PointerEvent) -> Unit)? = null
    protected var onPointerMoveListener: ((PointerEvent) -> Unit)? = null
    protected var onPointerUpListener: ((PointerEvent) -> Unit)? = null
    protected var onPointerEnterListener: ((PointerEvent) -> Unit)? = null
    protected var onPointerLeaveListener: ((PointerEvent) -> Unit)? = null
    protected var onWheelListener: ((WheelEvent) -> Unit)? = null
    protected var onKeyDownListener: ((KeyEvent) -> Unit)? = null
    protected var onKeyUpListener: ((KeyEvent) -> Unit)? = null
    private var onLayoutSizeChangedListener: ((Int, Int) -> Unit)? = null
    private var layoutSizeListenerView: View? = null
    private var lastReportedLayoutWidthDp: Int = -1
    private var lastReportedLayoutHeightDp: Int = -1

    protected open fun createDefaultAndroidView(context: Context): View? = View(context)

    protected open fun shouldApplyBaseBackgroundDrawable(): Boolean = true

    init {
        registerHandleImpl(nativeWidget, this)
        if (initialView == null) {
            AndroidViewHandle.activeContext?.let { ctx ->
                val resolvedCtx = AndroidViewHandle.resolveThemedUiContext(ctx) ?: ctx
                if (AndroidViewHandle.isOnMainThread()) {
                    nativeWidget.androidView = try {
                        createDefaultAndroidView(resolvedCtx)
                    } catch (_: Throwable) {
                        null
                    }
                } else {
                    AndroidViewHandle.runOnMainThread {
                        ensureOwnAndroidView(resolvedCtx)
                    }
                }
            }
        }
        nativeWidget.androidView?.let { registerViewImpl(it, this) }
        syncBaseBootstrapAppearance(syncView = false)
        syncBaseLayoutAndViewProperties()
        gestureRecognizer.onLongPress = { x, y ->
            if (!longPressFiredForTouch) {
                longPressFiredForTouch = true
                lastTouchX = x
                lastTouchY = y
                dispatchContextMenu(PointerEvent(x = x, y = y, button = 2))
            }
        }
        baseInitComplete = true
    }

    protected fun ensureOwnAndroidView(context: Context? = AndroidViewHandle.activeContext): View? {
        if (nativeWidget.androidView == null && context != null && !nativeWidget.disposed) {
            val resolvedCtx = AndroidViewHandle.resolveThemedUiContext(context) ?: context
            if (AndroidViewHandle.isOnMainThread()) {
                if (nativeWidget.androidView == null && !nativeWidget.disposed) {
                    nativeWidget.androidView = try {
                        createDefaultAndroidView(resolvedCtx)
                    } catch (_: Throwable) {
                        null
                    }
                    if (nativeWidget.androidView != null) {
                        nativeWidget.androidView?.let { registerViewImpl(it, this) }
                        syncNativeBootstrapAppearance()
                        syncAndroidView()
                        nativeWidget.parentHandle?.attachChildHandleOnMainThread(nativeWidget)
                        if (onLayoutSizeChangedListener != null) {
                            nativeWidget.androidView?.let { ensureLayoutSizeListenerAttached(it) }
                        }
                    }
                }
            } else {
                AndroidViewHandle.runOnMainThread {
                    if (nativeWidget.androidView == null && !nativeWidget.disposed) {
                        nativeWidget.androidView = try {
                            createDefaultAndroidView(resolvedCtx)
                        } catch (_: Throwable) {
                            null
                        }
                        if (nativeWidget.androidView != null) {
                            nativeWidget.androidView?.let { registerViewImpl(it, this) }
                            syncNativeBootstrapAppearance()
                            syncAndroidView()
                            nativeWidget.parentHandle?.attachChildHandleOnMainThread(nativeWidget)
                            if (onLayoutSizeChangedListener != null) {
                                nativeWidget.androidView?.let { ensureLayoutSizeListenerAttached(it) }
                            }
                        }
                    }
                }
            }
        }
        return nativeWidget.androidView
    }

    internal open fun ensureAndroidView(context: Context? = AndroidViewHandle.activeContext): View? =
        ensureOwnAndroidView(context)

    override fun setClass(className: String) {
        val tokens = className.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }.toSet()
        styleSnapshot = styleSnapshot.copy(customClasses = tokens)
        nativeWidget.classes.clear()
        nativeWidget.classes.addAll(tokens)
        requestSyncAndroidView()
    }

    override fun getClass(): String =
        styleSnapshot.customClasses.joinToString(" ")

    override fun getClasses(): Set<String> =
        styleSnapshot.customClasses.toSet()

    override fun addClass(className: String) {
        val tokens = className.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (tokens.isEmpty()) return
        val updated = LinkedHashSet(styleSnapshot.customClasses)
        updated.addAll(tokens)
        styleSnapshot = styleSnapshot.copy(customClasses = updated)
        nativeWidget.classes.clear()
        nativeWidget.classes.addAll(updated)
        requestSyncAndroidView()
    }

    override fun removeClass(className: String) {
        val tokens = className.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (tokens.isEmpty()) return
        val updated = LinkedHashSet(styleSnapshot.customClasses)
        updated.removeAll(tokens.toSet())
        styleSnapshot = styleSnapshot.copy(customClasses = updated)
        nativeWidget.classes.clear()
        nativeWidget.classes.addAll(updated)
        requestSyncAndroidView()
    }

    override fun hasClass(className: String): Boolean {
        val tokens = className.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (tokens.isEmpty()) return false
        return styleSnapshot.customClasses.containsAll(tokens)
    }

    protected open fun syncNativeBootstrapAppearance() {
        syncBaseBootstrapAppearance(syncView = true)
    }

    private fun syncBaseBootstrapAppearance(syncView: Boolean) {
        val normalizedSnapshot = styleSnapshot.copy(type = styleSnapshot.type?.takeIf { it != BootstrapType.NONE })
        val enumClasses = BootstrapClassMapper.toEnumClassSet(normalizedSnapshot).filterNot { it.endsWith("-") }
        nativeWidget.attributes["enumClasses"] = enumClasses.joinToString(" ")

        val isDark = AndroidViewHandle.isDarkTheme()
        val activeTheme = BootstrapColorPalette.activeThemeConfig
        nativeWidget.attributes["systemThemeMode"] = if (isDark) "dark" else "light"
        val effectiveType = styleSnapshot.type ?: styleSnapshot.backgroundType
        val allowAesthetic = allowsSystemAestheticStyles()
        val allowButtonTint = allowsBootstrapButtonTinting()
        val allowTypography = allowsSystemTypographyStyles()
        val allowBootstrapColor = allowButtonTint || allowsBootstrapColorForStyledSpec()
        val suppressBgTintForTransparentOrBorder = allowAesthetic &&
            (customStyleBackgroundColor?.a == 0 || (customStyleBorderWidthPx ?: 0f) > 0f)
        val tintColor = when {
            suppressBgTintForTransparentOrBorder -> null
            allowAesthetic && customStyleBackgroundColor != null -> customStyleBackgroundColor
            allowBootstrapColor -> BootstrapColorPalette.resolveTintOrNull(effectiveType, isDark, activeTheme)
            else -> null
        }
        val fgColor = (if (allowTypography) customStyleTextColor else null)
            ?: (if (allowBootstrapColor) {
                styleSnapshot.textColorType?.takeIf { it != BootstrapType.NONE }?.let {
                    BootstrapColorPalette.resolveColor(it, isDark, activeTheme)
                }
            } else {
                null
            })
            ?: (if (allowBootstrapColor) {
                styleSnapshot.type?.takeIf { it != BootstrapType.NONE && !styleSnapshot.outline }?.let {
                    BootstrapColorPalette.resolveForegroundOn(it, isDark, activeTheme)
                }
            } else {
                null
            })

        if (tintColor == null) {
            nativeWidget.attributes["useSystemControlAppearance"] = "true"
            nativeWidget.attributes.remove("bootstrapTintColor")
            AndroidViewHandle.runOnMainThread {
                nativeWidget.androidView?.backgroundTintList = null
            }
        } else {
            nativeWidget.attributes["useSystemControlAppearance"] = "false"
            nativeWidget.attributes["bootstrapTintColor"] = tintColor.toHex()
            AndroidViewHandle.runOnMainThread {
                nativeWidget.androidView?.let { view ->
                    view.backgroundTintList = ColorStateList.valueOf(tintColor.toArgbInt())
                }
            }
        }

        if (fgColor != null) {
            nativeWidget.attributes["bootstrapForegroundColor"] = fgColor.toHex()
            AndroidViewHandle.runOnMainThread {
                (nativeWidget.androidView as? TextView)?.setTextColor(fgColor.toArgbInt())
            }
        } else {
            nativeWidget.attributes.remove("bootstrapForegroundColor")
        }

        when (val w = styleSnapshot.width) {
            BootstrapWidth.W_100, BootstrapWidth.VW_100, BootstrapWidth.MIN_VW_100 -> {
                nativeWidget.attributes["layoutWidth"] = "MATCH_PARENT"
                nativeWidget.fillMaxWidth = true
                lastAppliedBootstrapWidth = w
            }
            BootstrapWidth.W_25, BootstrapWidth.W_50, BootstrapWidth.W_75 -> {
                nativeWidget.attributes["layoutWidth"] = "${((w.fraction ?: 1f) * 100f).roundToInt()}%"
                lastAppliedBootstrapWidth = w
            }
            BootstrapWidth.W_AUTO, BootstrapWidth.MW_100 -> {
                nativeWidget.attributes["layoutWidth"] = "WRAP_CONTENT"
                lastAppliedBootstrapWidth = w
            }
            null -> {
                if (lastAppliedBootstrapWidth != null) {
                    nativeWidget.attributes.remove("layoutWidth")
                    lastAppliedBootstrapWidth = null
                }
            }
        }

        when (val h = styleSnapshot.height) {
            BootstrapHeight.H_100, BootstrapHeight.VH_100, BootstrapHeight.MIN_VH_100 -> {
                nativeWidget.attributes["layoutHeight"] = "MATCH_PARENT"
                nativeWidget.fillMaxHeight = true
                lastAppliedBootstrapHeight = h
            }
            BootstrapHeight.H_25, BootstrapHeight.H_50, BootstrapHeight.H_75 -> {
                nativeWidget.attributes["layoutHeight"] = "${((h.fraction ?: 1f) * 100f).roundToInt()}%"
                lastAppliedBootstrapHeight = h
            }
            BootstrapHeight.H_AUTO, BootstrapHeight.MH_100 -> {
                nativeWidget.attributes["layoutHeight"] = "WRAP_CONTENT"
                lastAppliedBootstrapHeight = h
            }
            null -> {
                if (lastAppliedBootstrapHeight != null) {
                    nativeWidget.attributes.remove("layoutHeight")
                    lastAppliedBootstrapHeight = null
                }
            }
        }

        styleSnapshot.opacity?.let { op ->
            val alpha = when (op) {
                BootstrapOpacity.OPACITY_0 -> 0f
                BootstrapOpacity.OPACITY_25 -> 0.25f
                BootstrapOpacity.OPACITY_50 -> 0.5f
                BootstrapOpacity.OPACITY_75 -> 0.75f
                BootstrapOpacity.OPACITY_100 -> 1f
            }
            applyOpacityInternal(alpha)
        }

        when (styleSnapshot.visibility) {
            BootstrapVisibility.INVISIBLE -> {
                nativeWidget.attributes["visibility"] = "INVISIBLE"
                AndroidViewHandle.runOnMainThread {
                    nativeWidget.androidView?.visibility = View.INVISIBLE
                }
            }
            BootstrapVisibility.VISIBLE -> {
                nativeWidget.attributes["visibility"] = "VISIBLE"
                if (nativeWidget.visible) {
                    AndroidViewHandle.runOnMainThread {
                        nativeWidget.androidView?.visibility = View.VISIBLE
                    }
                }
            }
            null -> if (baseComponentStyle?.visibility == null && baseComputedStyle?.visibility == null) {
                nativeWidget.attributes.remove("visibility")
            }
        }

        if (styleSnapshot.display == DisplayMode.NONE) {
            setVisible(false)
        }

        val mAll = spacingScaleToPx(styleSnapshot.marginAll)
        val mX = spacingScaleToPx(styleSnapshot.marginX) ?: mAll
        val mY = spacingScaleToPx(styleSnapshot.marginY) ?: mAll
        val mTop = spacingScaleToPx(styleSnapshot.marginTop) ?: mY ?: 0
        val mBottom = spacingScaleToPx(styleSnapshot.marginBottom) ?: mY ?: 0
        val mLeft = spacingScaleToPx(styleSnapshot.marginStart) ?: mX ?: 0
        val mRight = spacingScaleToPx(styleSnapshot.marginEnd) ?: mX ?: 0
        if (mTop != 0 || mBottom != 0 || mLeft != 0 || mRight != 0) {
            applyMarginInternal(EdgeInsets(mTop, mRight, mBottom, mLeft))
        }

        val pAll = spacingScaleToPx(styleSnapshot.paddingAll)
        val pX = spacingScaleToPx(styleSnapshot.paddingX) ?: pAll
        val pY = spacingScaleToPx(styleSnapshot.paddingY) ?: pAll
        val pTop = spacingScaleToPx(styleSnapshot.paddingTop) ?: pY ?: 0
        val pBottom = spacingScaleToPx(styleSnapshot.paddingBottom) ?: pY ?: 0
        val pLeft = spacingScaleToPx(styleSnapshot.paddingStart) ?: pX ?: 0
        val pRight = spacingScaleToPx(styleSnapshot.paddingEnd) ?: pX ?: 0
        if (pTop != 0 || pBottom != 0 || pLeft != 0 || pRight != 0) {
            applyPaddingInternal(EdgeInsets(pTop, pRight, pBottom, pLeft))
        }

        styleSnapshot.shadow?.let { sh ->
            val elev = when (sh) {
                ShadowElevation.NONE -> 0f
                ShadowElevation.SMALL -> 2f
                ShadowElevation.DEFAULT -> 6f
                ShadowElevation.LARGE -> 12f
            }
            nativeWidget.attributes["elevation"] = elev.toString()
            AndroidViewHandle.runOnMainThread {
                nativeWidget.androidView?.elevation = elev
            }
        }

        if (syncView) {
            requestSyncAndroidView()
        }
    }

    protected fun isCardComponent(): Boolean =
        componentClassPrefix == "card" ||
            nativeWidget.classes.contains("card") ||
            nativeWidget.classes.any { it.endsWith("-card") }

    protected fun isToastComponent(): Boolean =
        componentClassPrefix == "toast" || nativeWidget.classes.contains("toast")

    protected fun isAlertComponent(): Boolean =
        componentClassPrefix == "alert" ||
            componentClassPrefix.startsWith("alert ") ||
            nativeWidget.classes.contains("alert")

    protected fun isBadgeComponent(): Boolean =
        componentClassPrefix == "badge" ||
            componentClassPrefix.split(' ').any { it.equals("badge", ignoreCase = true) } ||
            nativeWidget.classes.contains("badge") ||
            componentTagName.equals("badge", ignoreCase = true)

    protected open fun resolveDefaultPaddingPx(): EdgeInsets {
        val raw = nativeWidget.padding
        if (raw != EdgeInsets.ZERO) {
            return EdgeInsets(
                top = AndroidViewHandle.dpToPx(raw.top),
                right = AndroidViewHandle.dpToPx(raw.right),
                bottom = AndroidViewHandle.dpToPx(raw.bottom),
                left = AndroidViewHandle.dpToPx(raw.left)
            )
        }
        if (isCardComponent()) {
            val p = AndroidViewHandle.dpToPx(12)
            return EdgeInsets(p, p, p, p)
        }
        if (isToastComponent()) {
            val pxH = AndroidViewHandle.dpToPx(12)
            val pxV = AndroidViewHandle.dpToPx(8)
            return EdgeInsets(pxV, pxH, pxV, pxH)
        }
        return EdgeInsets.ZERO
    }

    protected fun applyFlexOverflowPolicy(flexView: AndroidFlexContainerView) {
        val hostView = nativeWidget.androidView
        val hostIsNativeScrollContainer =
            hostView is android.widget.ScrollView ||
                hostView is android.widget.HorizontalScrollView ||
                hostView is androidx.core.widget.NestedScrollView
        if (hostIsNativeScrollContainer && flexView !== hostView) {
            flexView.setOverflowPolicy(OverflowBehavior.VISIBLE, OverflowBehavior.VISIBLE)
        } else {
            flexView.setOverflowPolicy(nativeWidget.overflowX, nativeWidget.overflowY)
        }
    }

    private fun syncBaseLayoutAndViewProperties() {
        val resolveCtx = AndroidViewHandle.resolveDpContext()
            val weightAttr = nativeWidget.attributes["data-stack-weight"]
                ?: nativeWidget.attributes["layoutWeight"]
            val explicitWeight = baseComponentStyle?.flexGrow ?: baseComputedStyle?.flexGrow
            nativeWidget.layoutWeight = weightAttr?.toFloatOrNull()
                ?: explicitWeight
                ?: if (nativeWidget.classes.contains("flex-grow-1") || styleSnapshot.flexGrow == BootstrapFlexGrow.GROW_1) 1f else 0f

            val wCss = baseComponentStyle?.width ?: baseComputedStyle?.width
            val hCss = baseComponentStyle?.height ?: baseComputedStyle?.height

            nativeWidget.fillMaxWidth =
                nativeWidget.attributes["layoutWidth"] == "MATCH_PARENT" ||
                    nativeWidget.classes.contains("w-100") ||
                    styleSnapshot.width == BootstrapWidth.W_100 ||
                    styleSnapshot.width == BootstrapWidth.VW_100 ||
                    styleSnapshot.width == BootstrapWidth.MIN_VW_100 ||
                    (wCss?.unit == CssUnit.PERCENT && wCss.value >= 100f)

            nativeWidget.fillMaxHeight =
                nativeWidget.attributes["layoutHeight"] == "MATCH_PARENT" ||
                    nativeWidget.classes.contains("h-100") ||
                    styleSnapshot.height == BootstrapHeight.H_100 ||
                    styleSnapshot.height == BootstrapHeight.VH_100 ||
                    styleSnapshot.height == BootstrapHeight.MIN_VH_100 ||
                    (hCss?.unit == CssUnit.PERCENT && hCss.value >= 100f)

            nativeWidget.widthPercent = when {
                wCss?.unit == CssUnit.PERCENT && wCss.value >= 0f && wCss.value < 100f -> wCss.value
                styleSnapshot.width?.fraction != null && (styleSnapshot.width?.fraction ?: 1f) < 1f ->
                    styleSnapshot.width!!.fraction!! * 100f
                else -> nativeWidget.attributes["layoutWidth"]?.takeIf { it.endsWith("%") }
                    ?.removeSuffix("%")?.toFloatOrNull()?.takeIf { it >= 0f && it < 100f }
            }
            nativeWidget.heightPercent = when {
                hCss?.unit == CssUnit.PERCENT && hCss.value >= 0f && hCss.value < 100f -> hCss.value
                styleSnapshot.height?.fraction != null && (styleSnapshot.height?.fraction ?: 1f) < 1f ->
                    styleSnapshot.height!!.fraction!! * 100f
                else -> nativeWidget.attributes["layoutHeight"]?.takeIf { it.endsWith("%") }
                    ?.removeSuffix("%")?.toFloatOrNull()?.takeIf { it >= 0f && it < 100f }
            }

            if (wCss != null && !wCss.isAuto && !wCss.isNone && wCss.unit != CssUnit.PERCENT) {
                val explicitW = wCss.resolvePx(resolveCtx)?.roundToInt()
                if (explicitW != null && explicitW > 0) {
                    nativeWidget.hasExplicitPreferredWidth = true
                    if (nativeWidget.bounds.width != explicitW) {
                        nativeWidget.bounds = nativeWidget.bounds.copy(width = explicitW)
                    }
                }
            }
            if (hCss != null && !hCss.isAuto && !hCss.isNone && hCss.unit != CssUnit.PERCENT) {
                val explicitH = hCss.resolvePx(resolveCtx)?.roundToInt()
                if (explicitH != null && explicitH > 0) {
                    nativeWidget.hasExplicitPreferredHeight = true
                    if (nativeWidget.bounds.height != explicitH) {
                        nativeWidget.bounds = nativeWidget.bounds.copy(height = explicitH)
                    }
                }
            }

            val attrAspect = CssAspectRatio.parse(nativeWidget.attributes["aspectRatio"])?.numericRatio
            val bsAspect = nativeWidget.attributes["data-bs-aspect-ratio"]?.trim()?.let { raw ->
                when {
                    raw.endsWith("%") -> raw.removeSuffix("%").toFloatOrNull()?.takeIf { it > 0f }?.let { 100f / it }
                    raw.contains("/") -> CssAspectRatio.parse(raw)?.numericRatio
                    raw.contains(":") -> {
                        val parts = raw.split(":")
                        if (parts.size == 2) {
                            val w = parts[0].trim().toFloatOrNull()
                            val h = parts[1].trim().toFloatOrNull()
                            if (w != null && h != null && h > 0f) w / h else null
                        } else null
                    }
                    else -> raw.toFloatOrNull()?.takeIf { it > 0f }
                }
            }
            val classAspect = when {
                nativeWidget.classes.contains("ratio-16x9") -> 16f / 9f
                nativeWidget.classes.contains("ratio-4x3") -> 4f / 3f
                nativeWidget.classes.contains("ratio-1x1") -> 1f
                nativeWidget.classes.contains("ratio-21x9") -> 21f / 9f
                else -> null
            }
            val tagAttr = nativeWidget.attributes["data-genericui-tag"]
            val isRatioCls = componentClassPrefix == "ratio" ||
                nativeWidget.classes.contains("ratio") ||
                tagAttr == "genericui:aspectratiocontainer"
            nativeWidget.isRatioContainer = isRatioCls
            nativeWidget.aspectRatio = baseComponentStyle?.aspectRatio?.numericRatio
                ?: baseComputedStyle?.aspectRatio?.numericRatio
                ?: styleSnapshot.aspectRatio?.numericRatio
                ?: attrAspect
                ?: bsAspect
                ?: classAspect
                ?: if (isRatioCls) 1f else 0f

            val stackingAttr = nativeWidget.attributes["data-stacking-mode"]?.trim()?.lowercase()
            nativeWidget.isLayeredContainer = isRatioCls ||
                nativeWidget.stackingMode == ContainerStackingMode.LAYERED ||
                stackingAttr == "layered" ||
                componentClassPrefix == "gui-layered-container" ||
                nativeWidget.classes.contains("gui-layered-container") ||
                tagAttr == "genericui:layered-container"

            val sizingAttr = nativeWidget.attributes["layerSizingMode"]?.trim()?.uppercase()
            val hasLayerFillClass = nativeWidget.classes.contains("gui-layer-fill")
            val hasLayerFloatClass = nativeWidget.classes.contains("gui-layer-float")
            nativeWidget.isLayerItem = nativeWidget.classes.contains("gui-layer-item") || sizingAttr != null
            nativeWidget.layerFloat = hasLayerFloatClass || sizingAttr == "FLOAT"
            nativeWidget.layerFill = !nativeWidget.layerFloat && (hasLayerFillClass || sizingAttr == "FILL")

            val alignAttr = nativeWidget.attributes["layerAlignment"]?.trim()?.uppercase()
            nativeWidget.layerAlignment = alignAttr?.let { raw ->
                LayerAlignment.entries.firstOrNull { it.name == raw }
            } ?: LayerAlignment.TOP_START
            nativeWidget.layerOffsetXPx = nativeWidget.attributes["layerOffsetXPx"]?.toIntOrNull() ?: 0
            nativeWidget.layerOffsetYPx = nativeWidget.attributes["layerOffsetYPx"]?.toIntOrNull() ?: 0
            nativeWidget.layerLeftPercent = nativeWidget.attributes["layerLeftPercent"]?.takeIf { it.isNotBlank() }?.toFloatOrNull()
            nativeWidget.layerTopPercent = nativeWidget.attributes["layerTopPercent"]?.takeIf { it.isNotBlank() }?.toFloatOrNull()
            nativeWidget.layerRightPx = nativeWidget.attributes["layerRightPx"]?.takeIf { it.isNotBlank() }?.toIntOrNull()
            nativeWidget.layerBottomPx = nativeWidget.attributes["layerBottomPx"]?.takeIf { it.isNotBlank() }?.toIntOrNull()
            nativeWidget.layerZIndex = rawLayoutComponentStyle?.zIndex
                ?: baseComponentStyle?.zIndex
                ?: rawLayoutComputedStyle?.zIndex
                ?: baseComputedStyle?.zIndex
                ?: nativeWidget.attributes["layerZIndex"]?.toIntOrNull()
                ?: nativeWidget.attributes["zIndex"]?.toIntOrNull()
                ?: 0
            val hasLayerPassThroughFlag =
                nativeWidget.attributes["layerPassThrough"]?.equals("true", ignoreCase = true) == true ||
                    nativeWidget.classes.contains("gui-layer-pass-through")
            val compPe = rawLayoutComponentStyle ?: baseComponentStyle
            val sheetPe = rawLayoutComputedStyle ?: baseComputedStyle
            val sheetPeImportant = sheetPe != null &&
                sheetPe.isImportant(CssProperty.POINTER_EVENTS) &&
                (sheetPe.hasProperty(CssProperty.POINTER_EVENTS) || sheetPe.pointerEvents != null || !sheetPe.pointerEventsEnabled)
            val compPeImportant = compPe?.pointerEvents != null && compPe.isImportant(CssProperty.POINTER_EVENTS)
            val resolvedPointerEvents = when {
                sheetPeImportant && !compPeImportant ->
                    if (sheetPe!!.pointerEventsEnabled && sheetPe.pointerEvents != CssPointerEvents.NONE) "auto" else "none"
                compPe?.pointerEvents == CssPointerEvents.NONE -> "none"
                compPe?.pointerEvents == CssPointerEvents.AUTO -> "auto"
                sheetPe != null && (sheetPe.hasProperty(CssProperty.POINTER_EVENTS) || sheetPe.pointerEvents != null || !sheetPe.pointerEventsEnabled) ->
                    if (sheetPe.pointerEventsEnabled && sheetPe.pointerEvents != CssPointerEvents.NONE) "auto" else "none"
                styleSnapshot.pointerEvents == BootstrapPointerEvents.NONE || nativeWidget.classes.contains("pe-none") -> "none"
                styleSnapshot.pointerEvents == BootstrapPointerEvents.AUTO || nativeWidget.classes.contains("pe-auto") -> "auto"
                else -> nativeWidget.attributes["pointer-events"]?.trim()?.lowercase()?.takeIf { it == "none" || it == "auto" }
            }
            val hasExplicitCssPointerNone = resolvedPointerEvents == "none"
            val hasExplicitCssPointerAuto = resolvedPointerEvents == "auto"
            nativeWidget.cssPointerEventsNone = !hasLayerPassThroughFlag && hasExplicitCssPointerNone
            nativeWidget.explicitCssPointerAuto = !hasLayerPassThroughFlag && !hasExplicitCssPointerNone && hasExplicitCssPointerAuto
            nativeWidget.layerPassThrough = hasLayerPassThroughFlag || hasExplicitCssPointerNone
            nativeWidget.cssPosition = resolveEffectiveCssPosition()
            nativeWidget.cssTop = rawLayoutComponentStyle?.top ?: rawLayoutComputedStyle?.top
            nativeWidget.cssRight = rawLayoutComponentStyle?.right ?: rawLayoutComputedStyle?.right
            nativeWidget.cssBottom = rawLayoutComponentStyle?.bottom ?: rawLayoutComputedStyle?.bottom
            nativeWidget.cssLeft = rawLayoutComponentStyle?.left ?: rawLayoutComputedStyle?.left
            nativeWidget.cssTransform = resolveEffectiveTransform()

            val hasStyleOverflow = styleSnapshot.overflow != null ||
                rawLayoutComponentStyle?.overflow != null ||
                rawLayoutComponentStyle?.overflowX != null ||
                rawLayoutComponentStyle?.overflowY != null ||
                rawLayoutComputedStyle?.overflow != null ||
                rawLayoutComputedStyle?.overflowX != null ||
                rawLayoutComputedStyle?.overflowY != null
            if (hasStyleOverflow) {
                val resolvedX = rawLayoutComponentStyle?.overflowX
                    ?: rawLayoutComponentStyle?.overflow
                    ?: rawLayoutComputedStyle?.overflowX
                    ?: rawLayoutComputedStyle?.overflow
                    ?: styleSnapshot.overflow
                    ?: OverflowBehavior.VISIBLE
                val resolvedY = rawLayoutComponentStyle?.overflowY
                    ?: rawLayoutComponentStyle?.overflow
                    ?: rawLayoutComputedStyle?.overflowY
                    ?: rawLayoutComputedStyle?.overflow
                    ?: styleSnapshot.overflow
                    ?: OverflowBehavior.VISIBLE
                val (pairedX, pairedY) = ComputedStyle(overflowX = resolvedX, overflowY = resolvedY)
                    .resolveEffectiveOverflowAxes()
                nativeWidget.overflowX = pairedX
                nativeWidget.overflowY = pairedY
                nativeWidget.overflowBehavior = if (pairedY != OverflowBehavior.VISIBLE) pairedY else pairedX
            }

            val resolvedCssDisplay = baseComponentStyle?.display ?: baseComputedStyle?.display
            val isExplicitVertical = componentTagName == "genericui:vstack" ||
                componentClassPrefix == "vstack" ||
                nativeWidget.classes.contains("flex-column") ||
                nativeWidget.classes.contains("flex-column-reverse")
            val isFlexContainer = componentTagName == "genericui:flexbox" ||
                componentClassPrefix == "d-flex" ||
                componentClassPrefix == "hstack" ||
                nativeWidget.classes.contains("flex-row") ||
                nativeWidget.classes.contains("flex-row-reverse") ||
                nativeWidget.classes.contains("d-flex") ||
                styleSnapshot.display == DisplayMode.FLEX ||
                resolvedCssDisplay == CssDisplay.FLEX ||
                resolvedCssDisplay == CssDisplay.INLINE_FLEX
            val resolvedFlexDir = baseComponentStyle?.flexDirection
                ?: styleSnapshot.flexDirection
                ?: baseComputedStyle?.flexDirection
                ?: when {
                    nativeWidget.classes.contains("flex-column-reverse") -> FlexDirection.COLUMN_REVERSE
                    isExplicitVertical -> FlexDirection.COLUMN
                    nativeWidget.classes.contains("flex-row-reverse") -> FlexDirection.ROW_REVERSE
                    isFlexContainer -> FlexDirection.ROW
                    else -> FlexDirection.COLUMN
                }
            nativeWidget.flexDirection = resolvedFlexDir
            nativeWidget.flexWrap = baseComponentStyle?.flexWrap
                ?: styleSnapshot.flexWrap
                ?: baseComputedStyle?.flexWrap
                ?: if (nativeWidget.classes.contains("flex-wrap")) FlexWrap.WRAP else FlexWrap.NOWRAP
            nativeWidget.alignItems = baseComponentStyle?.alignItems
                ?: styleSnapshot.alignItems
                ?: baseComputedStyle?.alignItems
                ?: AlignItems.STRETCH
            nativeWidget.justifyContent = baseComponentStyle?.justifyContent
                ?: styleSnapshot.justifyContent
                ?: baseComputedStyle?.justifyContent
                ?: JustifyContent.START

            val gapScaleDp = spacingScaleToPx(styleSnapshot.gap)
            val gapDp = explicitGapDp
                ?: baseComponentStyle?.gap?.resolvePx(resolveCtx)?.roundToInt()
                ?: baseComputedStyle?.gap?.resolvePx(resolveCtx)?.roundToInt()
                ?: gapScaleDp
                ?: 0
            nativeWidget.gapPx = AndroidViewHandle.dpToPx(gapDp)

            AndroidViewHandle.runOnMainThread {
                    val view = nativeWidget.androidView ?: return@runOnMainThread
                    registerViewImpl(view, this)

                    val targetVisibility = when {
                        !nativeWidget.visible || styleSnapshot.display == DisplayMode.NONE -> View.GONE
                        styleSnapshot.visibility == BootstrapVisibility.INVISIBLE ||
                            nativeWidget.attributes["visibility"] == "INVISIBLE" -> View.INVISIBLE
                        else -> View.VISIBLE
                    }
                    if (view.visibility != targetVisibility) {
                        view.visibility = targetVisibility
                    }
                    view.isEnabled = nativeWidget.enabled
                    if (activeOpacityTransitionTarget == null) {
                        view.alpha = nativeWidget.alpha
                    }

                    (view.layoutParams as? AndroidFlexContainerView.LayoutParams)?.let { lp ->
                        lp.layerPassThrough = nativeWidget.layerPassThrough
                        lp.cssPointerEventsNone = nativeWidget.cssPointerEventsNone
                        lp.explicitPointerEventsAuto = nativeWidget.explicitCssPointerAuto
                    }
                    val selfFlex = (nativeWidget.childHostViewGroup ?: view) as? AndroidFlexContainerView
                    if (selfFlex != null) {
                        selfFlex.aspectRatio = nativeWidget.aspectRatio
                        selfFlex.isLayered = nativeWidget.isLayeredContainer
                        selfFlex.isRatioContainer = nativeWidget.isRatioContainer
                        selfFlex.pointerEventsNone = nativeWidget.layerPassThrough
                        selfFlex.cssPointerEventsNone = nativeWidget.cssPointerEventsNone
                        selfFlex.explicitPointerEventsAuto = nativeWidget.explicitCssPointerAuto
                        selfFlex.cssPosition = nativeWidget.cssPosition
                        selfFlex.isWindowRootHost = nativeWidget.isWindowRootHost
                        applyFlexOverflowPolicy(selfFlex)
                    }
            }
    }

    private fun applyClickListenerToView(view: View, listener: View.OnClickListener?) {
        if (view is android.widget.AdapterView<*>) return
        view.setOnClickListener(listener)
    }

    protected open fun syncAndroidView() {
        syncBaseLayoutAndViewProperties()
        AndroidViewHandle.runOnMainThread {
                    val view = nativeWidget.androidView ?: return@runOnMainThread

                    val effPad = resolveDefaultPaddingPx()
                    val padTarget = nativeWidget.childHostViewGroup ?: view
                    padTarget.setPadding(effPad.left, effPad.top, effPad.right, effPad.bottom)

                    if (shouldApplyBaseBackgroundDrawable()) {
                        applyBaseSurfaceDrawable(view)
                    }

                    if (nativeWidget.layerPassThrough) {
                        applyClickListenerToView(view, null)
                        view.isClickable = false
                        view.setOnLongClickListener(null)
                        view.isLongClickable = false
                        view.isFocusable = false
                        view.isFocusableInTouchMode = false
                        if (android.os.Build.VERSION.SDK_INT >= 23) {
                            view.isContextClickable = false
                        }
                    } else {
                        if (onClickListener != null) {
                            if (view !is android.widget.AdapterView<*>) {
                                view.isClickable = true
                                view.setOnClickListener { dispatchClick() }
                            }
                        } else if (this !is AndroidButtonImpl &&
                            this !is AndroidCheckboxImpl &&
                            this !is AndroidSelectImpl &&
                            this !is AndroidRangeSliderImpl &&
                            this !is AndroidTextInputImpl &&
                            this !is AndroidDropdownImpl
                        ) {
                            applyClickListenerToView(view, null)
                            view.isClickable = false
                        }
                        applyContextMenuListenerToView(view)
                    }
                    if (!focusableState) {
                        applyFocusableStateToView(view, false)
                    } else if (pendingFocusSync && focusedState && nativeWidget.enabled) {
                        val target = resolveFocusTargetAndroidView()
                        if (target != null && target.isFocusable) {
                            pendingFocusSync = false
                            applyAndroidFocusToTarget(target, true)
                        }
                    }

                    if (onPointerDownListener != null ||
                        onPointerMoveListener != null ||
                        onPointerUpListener != null ||
                        onContextMenuListener != null
                    ) {
                        ensureTouchListenerAttached(view)
                    }
                    if (onPointerEnterListener != null || onPointerLeaveListener != null) {
                        ensureHoverListenerAttached(view)
                    }

                    if (nativeWidget.isLayerItem || nativeWidget.layerZIndex != 0 || view.translationZ != 0f) {
                        if (nativeWidget.layerZIndex != 0 && view.stateListAnimator != null) {
                            view.stateListAnimator = null
                        }
                        view.translationZ = nativeWidget.layerZIndex.toFloat()
                    }
                    if (activePropertyCancelHooks["transform"] == null) {
                        val tf = AndroidFlexContainerView.stripLayeredAlignmentTranslate(
                            tf = nativeWidget.cssTransform,
                            layerFloat = nativeWidget.layerFloat,
                            layerAlignment = nativeWidget.layerAlignment,
                            layerLeftPercent = nativeWidget.layerLeftPercent,
                            layerTopPercent = nativeWidget.layerTopPercent
                        )
                        val refW = view.width.takeIf { it > 0 } ?: AndroidViewHandle.dpToPx(nativeWidget.bounds.width)
                        val refH = view.height.takeIf { it > 0 } ?: AndroidViewHandle.dpToPx(nativeWidget.bounds.height)
                        val ctx = AndroidViewHandle.resolveContext(refW.toFloat(), view.context)
                        val matrix = tf.toAffineMatrix2D(refW.toFloat(), refH.toFloat(), ctx)
                        view.translationX = matrix.tx
                        view.translationY = matrix.ty
                        val (sx, sy) = tf.resolveScale()
                        view.scaleX = sx
                        view.scaleY = sy
                        val rotDeg = tf.operations
                            .filterIsInstance<CssTransformOp.Rotate>()
                            .sumOf { (it.angle.resolveDegrees() ?: 0f).toDouble() }
                            .toFloat()
                        view.rotation = rotDeg
                    }

                    val parentVg = view.parent
                    if (parentVg is AndroidFlexContainerView) {
                        val lp = (view.layoutParams as? AndroidFlexContainerView.LayoutParams)
                            ?: AndroidFlexContainerView.buildLayoutParamsFor(nativeWidget)
                        AndroidFlexContainerView.applyHandleToLayoutParams(nativeWidget, lp)
                        view.layoutParams = lp
                        parentVg.requestLayout()
                    }
                }
    }

    private fun restoreSavedNativeSurfaceBackground(view: View) {
        if (!hasAppliedCustomSurfaceDrawable) return
        view.backgroundTintList = savedNativeBackgroundTintList
        view.background = savedNativeBackground
        hasAppliedCustomSurfaceDrawable = false
        savedNativeBackground = null
        savedNativeBackgroundTintList = null
    }

    protected open fun applyBaseSurfaceDrawable(view: View) {
        val allowAesthetic = allowsSystemAestheticStyles()
        val allowSemanticChrome = allowsSemanticSurfaceChrome()
        if (!allowAesthetic && !allowSemanticChrome) {
            restoreSavedNativeSurfaceBackground(view)
            return
        }
        val isDark = AndroidViewHandle.isDarkTheme()
        val activeTheme = BootstrapColorPalette.activeThemeConfig
        val themeColors = activeTheme.resolveEffectiveColors(isDark)
        val isCard = isCardComponent()
        val isToast = isToastComponent()
        val isAlert = isAlertComponent()
        val allowBsColor = allowsBootstrapNonControlColor() || isInCustomStyleEngineSubtree()

        val bgType = if (allowBsColor) {
            styleSnapshot.backgroundType?.takeIf { it != BootstrapType.NONE }
                ?: styleSnapshot.type?.takeIf { it != BootstrapType.NONE }
        } else {
            null
        }
        val explicitBg = (if (allowAesthetic) customStyleBackgroundColor else null)
            ?: bgType?.let { BootstrapColorPalette.resolveColor(it, isDark, activeTheme) }

        val borderTypeColor = if (allowBsColor) {
            styleSnapshot.borderType?.takeIf { it != BootstrapType.NONE }?.let {
                BootstrapColorPalette.resolveColor(it, isDark, activeTheme)
            }
        } else {
            null
        }
        val explicitBorderColor = (if (allowAesthetic) customStyleBorderColor else null) ?: borderTypeColor

        val radiusDp = when {
            allowAesthetic && customStyleBorderRadiusPx != null -> customStyleBorderRadiusPx!!
            styleSnapshot.borderRadius != null -> styleSnapshot.borderRadius!!.radiusPx.toFloat()
            isCard || isToast -> 10f
            allowSemanticChrome -> 8f
            else -> 0f
        }

        val borderWidthDp = when {
            allowAesthetic && customStyleBorderWidthPx != null -> customStyleBorderWidthPx!!
            styleSnapshot.borderWidth != null -> styleSnapshot.borderWidth!!.widthPx.toFloat()
            isCard || isToast || isAlert -> 1f
            borderTypeColor != null -> 1f
            else -> 0f
        }

        val hasSemanticSurface = isCard || isToast || isAlert || allowSemanticChrome
        if (explicitBg == null && !hasSemanticSurface && borderWidthDp <= 0f && radiusDp <= 0f) {
            restoreSavedNativeSurfaceBackground(view)
            return
        }

        val defaultMaterialSurface = themeColors.surface?.toArgbInt()
            ?: if (isDark) 0xFF1E222A.toInt() else 0xFFFFFFFF.toInt()
        val fillArgb: Int = when {
            explicitBg != null -> explicitBg.toArgbInt()
            isCard || isToast -> defaultMaterialSurface
            else -> 0x00000000
        }

        val strokeArgb: Int = when {
            explicitBorderColor != null -> explicitBorderColor.toArgbInt()
            isCard -> if (isDark) 0xFF2E3440.toInt() else 0xFFE0E4EC.toInt()
            else -> if (isDark) 0xFF3B4252.toInt() else 0xFFCBD5E1.toInt()
        }

        val drawable = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            setColor(fillArgb)
            if (radiusDp > 0f) {
                cornerRadius = AndroidViewHandle.dpToPxFloat(radiusDp)
            }
            if (borderWidthDp > 0f) {
                setStroke(AndroidViewHandle.dpToPx(borderWidthDp).coerceAtLeast(1), strokeArgb)
            }
        }
        if (!hasAppliedCustomSurfaceDrawable) {
            savedNativeBackground = view.background
            savedNativeBackgroundTintList = view.backgroundTintList
            hasAppliedCustomSurfaceDrawable = true
        }
        view.backgroundTintList = null
        view.background = drawable
    }

    protected fun spacingScaleToPx(scale: SpacingScale?): Int? = when (scale) {
        SpacingScale.ZERO -> 0
        SpacingScale.ONE -> 4
        SpacingScale.TWO -> 8
        SpacingScale.THREE -> 16
        SpacingScale.FOUR -> 24
        SpacingScale.FIVE -> 48
        SpacingScale.AUTO, null -> null
    }

    override fun onThemeChanged() {
        syncNativeBootstrapAppearance()
        requestSyncAndroidView()
    }

    override fun applyComponentBootstrap(bootstrap: ComponentBootstrap) {
        styleSnapshot = bootstrap.applyToSnapshot(styleSnapshot)
        syncNativeBootstrapAppearance()
    }

    override fun applyComponentStyle(style: ComponentStyle) {
        rawLayoutComponentStyle = style
        val allowAesthetic = allowsSystemAestheticStyles()
        val allowTypography = allowsSystemTypographyStyles()
        val filtered = style.copyFilteredForSystemComponent(
            allowTypography = allowTypography,
            allowAestheticSkin = allowAesthetic
        )
        baseComponentStyle = filtered
        val resolveCtx = AndroidViewHandle.resolveDpContext()

        if (allowAesthetic) {
            customStyleBackgroundColor = filtered.backgroundColor ?: baseComputedStyle?.backgroundColor
            customStyleBorderColor = filtered.borderColor ?: baseComputedStyle?.borderColor
            customStyleBorderWidthPx =
                (filtered.borderWidth?.top ?: filtered.borderTopWidth)?.resolvePx(resolveCtx)
                    ?: (baseComputedStyle?.borderWidth?.top ?: baseComputedStyle?.borderTopWidth)?.resolvePx(resolveCtx)
            customStyleBorderRadiusPx =
                filtered.borderRadius?.topLeft?.resolvePx(resolveCtx)
                    ?: baseComputedStyle?.borderRadius?.topLeft?.resolvePx(resolveCtx)
            customStyleBackgroundColor?.let {
                nativeWidget.attributes["backgroundColor"] = it.toCssRgbaString()
            } ?: nativeWidget.attributes.remove("backgroundColor")
            customStyleBorderColor?.let {
                nativeWidget.attributes["borderColor"] = it.toCssRgbaString()
            } ?: nativeWidget.attributes.remove("borderColor")
            customStyleBorderWidthPx?.let {
                nativeWidget.attributes["borderWidthPx"] = it.toString()
            } ?: nativeWidget.attributes.remove("borderWidthPx")
            customStyleBorderRadiusPx?.let {
                nativeWidget.attributes["borderRadiusPx"] = it.toString()
            } ?: nativeWidget.attributes.remove("borderRadiusPx")
        } else {
            customStyleBackgroundColor = null
            customStyleBorderColor = null
            customStyleBorderWidthPx = null
            customStyleBorderRadiusPx = null
            nativeWidget.attributes.remove("backgroundColor")
            nativeWidget.attributes.remove("backgroundGradient")
            nativeWidget.attributes.remove("borderColor")
            nativeWidget.attributes.remove("borderWidthPx")
            nativeWidget.attributes.remove("borderRadiusPx")
            nativeWidget.attributes.remove("boxShadowBlurPx")
            nativeWidget.attributes.remove("boxShadowColor")
        }

        if (allowTypography) {
            customStyleTextColor = filtered.color ?: baseComputedStyle?.textColor
            val resolvedFontSizePx = filtered.fontSize?.resolvePx(resolveCtx)
                ?: baseComputedStyle?.fontSize?.resolvePx(resolveCtx)
            customStyleFontSizePx = resolvedFontSizePx
            customStyleFontWeightNumeric = filtered.fontWeightNumeric ?: baseComputedStyle?.fontWeightNumeric
            filtered.fontFamily?.resolvedPrimaryName()?.let { nativeWidget.attributes["fontFamily"] = it }
            resolvedFontSizePx?.let { nativeWidget.attributes["fontSizePx"] = it.toString() }
            filtered.fontWeight?.let { nativeWidget.attributes["fontWeight"] = it.cssClass }
            filtered.fontStyle?.let { nativeWidget.attributes["fontStyle"] = it.cssValue }
            filtered.lineHeight?.let { nativeWidget.attributes["lineHeight"] = formatCssLength(it) }
            filtered.letterSpacing?.let { nativeWidget.attributes["letterSpacing"] = formatCssLength(it) }
            filtered.textAlign?.let { nativeWidget.attributes["textAlign"] = when (it) {
                TextAlignment.START -> "left"
                TextAlignment.CENTER -> "center"
                TextAlignment.END -> "right"
                TextAlignment.JUSTIFY -> "justify"
            } }
            filtered.textDecoration?.let { nativeWidget.attributes["textDecoration"] = it.cssValue }
            filtered.textTransform?.let { nativeWidget.attributes["textTransform"] = it.cssClass }
            filtered.textOverflow?.let { nativeWidget.attributes["textOverflow"] = it.cssClass }
            filtered.whiteSpace?.let { nativeWidget.attributes["whiteSpace"] = it.cssValue }
            filtered.wordBreak?.let { nativeWidget.attributes["wordBreak"] = it.cssValue }
            val effTextColor = filtered.color ?: baseComputedStyle?.textColor
            if (effTextColor != null) {
                nativeWidget.attributes["textColor"] = effTextColor.toCssRgbaString()
            } else {
                nativeWidget.attributes.remove("textColor")
            }
        } else {
            customStyleTextColor = null
            customStyleFontSizePx = null
            customStyleFontWeightNumeric = null
            nativeWidget.attributes.remove("textColor")
            nativeWidget.attributes.remove("fontFamily")
            nativeWidget.attributes.remove("fontSizePx")
            nativeWidget.attributes.remove("fontWeight")
            nativeWidget.attributes.remove("fontStyle")
            nativeWidget.attributes.remove("lineHeight")
            nativeWidget.attributes.remove("letterSpacing")
            nativeWidget.attributes.remove("textAlign")
            nativeWidget.attributes.remove("textDecoration")
            nativeWidget.attributes.remove("textTransform")
            nativeWidget.attributes.remove("textOverflow")
            nativeWidget.attributes.remove("whiteSpace")
            nativeWidget.attributes.remove("wordBreak")
        }

        filtered.opacity?.let { applyOpacityInternal(it) }

        filtered.flexDirection?.let { styleSnapshot = styleSnapshot.copy(flexDirection = it) }
        filtered.flexWrap?.let { styleSnapshot = styleSnapshot.copy(flexWrap = it) }
        filtered.alignItems?.let { styleSnapshot = styleSnapshot.copy(alignItems = it) }
        filtered.justifyContent?.let { styleSnapshot = styleSnapshot.copy(justifyContent = it) }
        explicitGapDp = filtered.gap?.resolvePx(resolveCtx)?.roundToInt()

        val wLen = filtered.width
        val hLen = filtered.height
        if (wLen != null || hLen != null) {
            if (wLen?.unit == CssUnit.PERCENT && wLen.value >= 100f) {
                nativeWidget.fillMaxWidth = true
            } else if (wLen?.isAuto == true) {
                nativeWidget.hasExplicitPreferredWidth = preferredSizeValue?.let { it.width > 0 } == true
            }
            if (hLen?.unit == CssUnit.PERCENT && hLen.value >= 100f) {
                nativeWidget.fillMaxHeight = true
            } else if (hLen?.isAuto == true) {
                nativeWidget.hasExplicitPreferredHeight = preferredSizeValue?.let { it.height > 0 } == true
                if (styleSnapshot.height == null) {
                    nativeWidget.fillMaxHeight = false
                }
            }
            val explicitWPx = wLen?.takeIf { !it.isAuto && !it.isNone && it.unit != CssUnit.PERCENT }?.resolvePx(resolveCtx)?.roundToInt()
            val explicitHPx = hLen?.takeIf { !it.isAuto && !it.isNone && it.unit != CssUnit.PERCENT }?.resolvePx(resolveCtx)?.roundToInt()
            if (explicitWPx != null && explicitWPx > 0) {
                nativeWidget.hasExplicitPreferredWidth = true
            }
            if (explicitHPx != null && explicitHPx > 0) {
                nativeWidget.hasExplicitPreferredHeight = true
            }
            val nextW = explicitWPx ?: preferredSizeValue?.width
            val nextH = explicitHPx ?: preferredSizeValue?.height
            if (nextW != null || nextH != null) {
                nativeWidget.bounds = Rect(
                    nativeWidget.bounds.x,
                    nativeWidget.bounds.y,
                    nextW ?: nativeWidget.bounds.width,
                    nextH ?: nativeWidget.bounds.height
                )
            }
        }

        resolveMergedBoxEdges(
            shorthand = filtered.padding,
            top = filtered.paddingTop,
            right = filtered.paddingRight,
            bottom = filtered.paddingBottom,
            left = filtered.paddingLeft,
            resolveCtx = resolveCtx,
            fallback = nativeWidget.padding
        )?.let { applyPaddingInternal(it) }
        resolveMergedBoxEdges(
            shorthand = filtered.margin,
            top = filtered.marginTop,
            right = filtered.marginRight,
            bottom = filtered.marginBottom,
            left = filtered.marginLeft,
            resolveCtx = resolveCtx,
            fallback = nativeWidget.margin
        )?.let { applyMarginInternal(it) }

        when (filtered.visibility) {
            CssVisibility.HIDDEN, CssVisibility.COLLAPSE -> {
                nativeWidget.attributes["visibility"] = "INVISIBLE"
                AndroidViewHandle.runOnMainThread {
                    nativeWidget.androidView?.visibility = View.INVISIBLE
                }
            }
            CssVisibility.VISIBLE -> {
                nativeWidget.attributes["visibility"] = "VISIBLE"
                if (nativeWidget.visible) {
                    AndroidViewHandle.runOnMainThread {
                        nativeWidget.androidView?.visibility = View.VISIBLE
                    }
                }
            }
            null -> {}
        }

        if (filtered.display == CssDisplay.NONE) {
            setVisible(false)
        }
        filtered.flexGrow?.let { nativeWidget.attributes["layoutWeight"] = it.toString() }
        filtered.flexShrink?.let { nativeWidget.attributes["flexShrink"] = it.toString() }
            ?: nativeWidget.attributes.remove("flexShrink")
        filtered.flexBasis?.let { nativeWidget.attributes["flexBasis"] = formatCssLength(it) }
            ?: nativeWidget.attributes.remove("flexBasis")
        filtered.aspectRatio?.let { nativeWidget.attributes["aspectRatio"] = formatCssAspectRatio(it) }
        syncNativeBootstrapAppearance()
    }

    override fun setVisible(visible: Boolean) {
        nativeWidget.visible = visible
        requestSyncAndroidView()
    }

    override fun isVisible(): Boolean = nativeWidget.visible

    override fun setEnabled(enabled: Boolean) {
        nativeWidget.enabled = enabled
        requestSyncAndroidView()
    }

    override fun isEnabled(): Boolean = nativeWidget.enabled

    protected fun applyFocusableStateToView(view: View, focusable: Boolean) {
        if (!focusable) {
            if (!hasSavedFocusableDefaults) {
                hasSavedFocusableDefaults = true
                savedFocusable = view.isFocusable
                savedFocusableInTouchMode = view.isFocusableInTouchMode
                if (android.os.Build.VERSION.SDK_INT >= 26) {
                    savedApi26Focusable = view.focusable
                }
                if (view is ViewGroup) {
                    savedDescendantFocusability = view.descendantFocusability
                }
            }
            view.isFocusable = false
            view.isFocusableInTouchMode = false
            if (android.os.Build.VERSION.SDK_INT >= 26) {
                view.focusable = View.NOT_FOCUSABLE
            }
            if (view is ViewGroup) {
                view.descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
            }
            view.findFocus()?.clearFocus()
            if (view.hasFocus() || view.findFocus() != null) {
                view.clearFocus()
            }
            val childHost = nativeWidget.childHostViewGroup
            if (childHost != null && childHost !== view) {
                if (!hasSavedChildHostFocusableDefaults) {
                    hasSavedChildHostFocusableDefaults = true
                    savedChildHostFocusable = childHost.isFocusable
                    savedChildHostFocusableInTouchMode = childHost.isFocusableInTouchMode
                    if (android.os.Build.VERSION.SDK_INT >= 26) {
                        savedChildHostApi26Focusable = childHost.focusable
                    }
                    savedChildHostDescendantFocusability = childHost.descendantFocusability
                }
                childHost.isFocusable = false
                childHost.isFocusableInTouchMode = false
                if (android.os.Build.VERSION.SDK_INT >= 26) {
                    childHost.focusable = View.NOT_FOCUSABLE
                }
                childHost.descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
                childHost.findFocus()?.clearFocus()
                if (childHost.hasFocus() || childHost.findFocus() != null) {
                    childHost.clearFocus()
                }
            }
        } else {
            if (hasSavedFocusableDefaults) {
                view.isFocusable = savedFocusable
                view.isFocusableInTouchMode = savedFocusableInTouchMode
                if (android.os.Build.VERSION.SDK_INT >= 26) {
                    view.focusable = savedApi26Focusable
                }
                if (view is ViewGroup) {
                    view.descendantFocusability = savedDescendantFocusability
                }
                hasSavedFocusableDefaults = false
            }
            val childHost = nativeWidget.childHostViewGroup
            if (childHost != null && childHost !== view && hasSavedChildHostFocusableDefaults) {
                childHost.isFocusable = savedChildHostFocusable
                childHost.isFocusableInTouchMode = savedChildHostFocusableInTouchMode
                if (android.os.Build.VERSION.SDK_INT >= 26) {
                    childHost.focusable = savedChildHostApi26Focusable
                }
                childHost.descendantFocusability = savedChildHostDescendantFocusability
                hasSavedChildHostFocusableDefaults = false
            }
        }
    }

    protected open fun resolveFocusTargetAndroidView(): View? = nativeWidget.androidView

    protected fun consumePendingFocusSync(): Boolean {
        val pending = pendingFocusSync
        pendingFocusSync = false
        return pending
    }

    protected fun applyAndroidFocusToTarget(target: View, focused: Boolean) {
        if (focused) {
            if (!target.isFocusable) {
                target.isFocusable = true
            }
            if (!target.hasFocus()) {
                if (!target.requestFocus() && !target.isFocusableInTouchMode) {
                    target.isFocusableInTouchMode = true
                    target.requestFocus()
                }
            }
        } else {
            if (target.hasFocus()) {
                target.clearFocus()
            }
            val host = nativeWidget.androidView
            if (host != null && host !== target && host.hasFocus()) {
                host.clearFocus()
            }
        }
    }

    override fun setFocusable(focusable: Boolean) {
        focusableState = focusable
        if (!focusable) {
            pendingFocusSync = false
            setFocusedState(false)
        }
        AndroidViewHandle.runOnMainThread {
            val view = nativeWidget.androidView ?: return@runOnMainThread
            applyFocusableStateToView(view, focusable)
        }
    }

    override fun isFocusable(): Boolean = focusableState

    override fun setFocusedState(focused: Boolean) {
        val coerced = if (!isEnabled() || !focusableState) false else focused
        focusedState = coerced
        if (!coerced) {
            pendingFocusSync = false
        }
        val currentTarget = resolveFocusTargetAndroidView()
        if (currentTarget == null) {
            if (coerced) {
                pendingFocusSync = true
            }
            return
        }
        AndroidViewHandle.runOnMainThread {
            val target = resolveFocusTargetAndroidView()
            if (target == null) {
                if (coerced) {
                    pendingFocusSync = true
                }
                return@runOnMainThread
            }
            pendingFocusSync = false
            applyAndroidFocusToTarget(target, coerced)
        }
    }

    override fun isFocusedState(): Boolean = if (!isEnabled() || !focusableState) false else focusedState

    internal open fun applyOpacityInternal(opacity: Float) {
        val clamped = opacity.coerceIn(0f, 1f)
        nativeWidget.alpha = clamped
        val pendingTarget = activeOpacityTransitionTarget
        if (pendingTarget != null) {
            if (abs(clamped - pendingTarget) < 1e-4f) {
                return
            }
            cancelNativePropertyTransition("opacity")
        }
        AndroidViewHandle.runOnMainThread {
            nativeWidget.androidView?.alpha = clamped
        }
    }

    override fun setTooltipText(tooltip: String?) {
        tooltipTextValue = tooltip
    }

    override fun getTooltipText(): String? = tooltipTextValue

    internal open fun applyPreferredSizeInternal(size: Size?) {
        preferredSizeValue = size
        if (size != null) {
            nativeWidget.hasExplicitPreferredWidth = size.width > 0
            nativeWidget.hasExplicitPreferredHeight = size.height > 0
            nativeWidget.bounds = Rect(nativeWidget.bounds.x, nativeWidget.bounds.y, size.width, size.height)
        } else {
            nativeWidget.hasExplicitPreferredWidth = false
            nativeWidget.hasExplicitPreferredHeight = false
        }
        requestSyncAndroidView()
    }

    private fun resolveViewDensity(view: View): Float =
        view.resources?.displayMetrics?.density?.takeIf { it > 0f }
            ?: AndroidViewHandle.density().takeIf { it > 0f }
            ?: 1f

    override fun getBounds(): Rect {
        val view = nativeWidget.androidView
        if (view != null && (view.width > 0 || view.height > 0)) {
            val density = resolveViewDensity(view)
            val loc = IntArray(2)
            view.getLocationOnScreen(loc)
            return Rect(
                x = (loc[0] / density).roundToInt(),
                y = (loc[1] / density).roundToInt(),
                width = (view.width / density).roundToInt(),
                height = (view.height / density).roundToInt()
            )
        }
        return nativeWidget.bounds
    }

    internal open fun applyPaddingInternal(padding: EdgeInsets) {
        nativeWidget.padding = padding
        requestSyncAndroidView()
    }

    fun getPadding(): EdgeInsets = nativeWidget.padding

    fun getPaddingScale(): SpacingScale? = styleSnapshot.paddingAll

    internal open fun applyMarginInternal(margin: EdgeInsets) {
        nativeWidget.margin = margin
        requestSyncAndroidView()
    }

    fun getMargin(): EdgeInsets = nativeWidget.margin

    protected fun resolveEffectiveBorderRadiusPx(defaultDp: Float = 6f): Float {
        val dp = when {
            customStyleBorderRadiusPx != null -> customStyleBorderRadiusPx!!
            styleSnapshot.borderRadius != null -> styleSnapshot.borderRadius!!.radiusPx.toFloat()
            else -> defaultDp
        }
        return AndroidViewHandle.dpToPxFloat(dp)
    }

    override fun applyComputedStyle(style: ComputedStyle) {
        rawLayoutComputedStyle = style
        val allowAesthetic = allowsSystemAestheticStyles()
        val allowTypography = allowsSystemTypographyStyles()
        val filtered = style.copyFilteredForSystemComponent(
            allowTypography = allowTypography,
            allowAestheticSkin = allowAesthetic
        )
        baseComputedStyle = filtered
        val resolveCtx = AndroidViewHandle.resolveDpContext()
        customStyleBackgroundColor = if (allowAesthetic) filtered.backgroundColor else null
        customStyleTextColor = if (allowTypography) filtered.textColor else null
        customStyleBorderColor = if (allowAesthetic) filtered.borderColor else null
        customStyleBorderWidthPx = if (allowAesthetic) {
            (filtered.borderWidth?.top ?: filtered.borderTopWidth)?.resolvePx(resolveCtx)
        } else null
        customStyleBorderRadiusPx = if (allowAesthetic) {
            filtered.borderRadius?.topLeft?.resolvePx(resolveCtx)
        } else null
        customStyleFontSizePx = if (allowTypography) filtered.fontSize?.resolvePx(resolveCtx) else null
        customStyleFontWeightNumeric = if (allowTypography) filtered.fontWeightNumeric else null
        if (allowAesthetic) {
            customStyleBackgroundColor?.let {
                nativeWidget.attributes["backgroundColor"] = it.toCssRgbaString()
            } ?: nativeWidget.attributes.remove("backgroundColor")
            customStyleBorderColor?.let {
                nativeWidget.attributes["borderColor"] = it.toCssRgbaString()
            } ?: nativeWidget.attributes.remove("borderColor")
            customStyleBorderWidthPx?.let {
                nativeWidget.attributes["borderWidthPx"] = it.toString()
            } ?: nativeWidget.attributes.remove("borderWidthPx")
            customStyleBorderRadiusPx?.let {
                nativeWidget.attributes["borderRadiusPx"] = it.toString()
            } ?: nativeWidget.attributes.remove("borderRadiusPx")
        } else {
            nativeWidget.attributes.remove("backgroundColor")
            nativeWidget.attributes.remove("backgroundGradient")
            nativeWidget.attributes.remove("borderColor")
            nativeWidget.attributes.remove("borderWidthPx")
            nativeWidget.attributes.remove("borderRadiusPx")
            nativeWidget.attributes.remove("boxShadowBlurPx")
            nativeWidget.attributes.remove("boxShadowColor")
        }
        applyOpacityInternal(filtered.opacity)

        filtered.flexDirection?.let { styleSnapshot = styleSnapshot.copy(flexDirection = it) }
        filtered.flexWrap?.let { styleSnapshot = styleSnapshot.copy(flexWrap = it) }
        filtered.alignItems?.let { styleSnapshot = styleSnapshot.copy(alignItems = it) }
        filtered.justifyContent?.let { styleSnapshot = styleSnapshot.copy(justifyContent = it) }
        explicitGapDp = filtered.gap?.resolvePx(resolveCtx)?.roundToInt()
            ?: baseComponentStyle?.gap?.resolvePx(resolveCtx)?.roundToInt()

        val wLen = filtered.width
        val hLen = filtered.height
        if (wLen != null || hLen != null) {
            if (wLen?.unit == CssUnit.PERCENT && wLen.value >= 100f) {
                nativeWidget.fillMaxWidth = true
            } else if (wLen?.isAuto == true) {
                nativeWidget.hasExplicitPreferredWidth = preferredSizeValue?.let { it.width > 0 } == true
            }
            if (hLen?.unit == CssUnit.PERCENT && hLen.value >= 100f) {
                nativeWidget.fillMaxHeight = true
            } else if (hLen?.isAuto == true) {
                nativeWidget.hasExplicitPreferredHeight = preferredSizeValue?.let { it.height > 0 } == true
                if (styleSnapshot.height == null && baseComponentStyle?.height == null) {
                    nativeWidget.fillMaxHeight = false
                }
            }
            val explicitWPx = wLen?.takeIf { !it.isAuto && !it.isNone && it.unit != CssUnit.PERCENT }?.resolvePx(resolveCtx)?.roundToInt()
            val explicitHPx = hLen?.takeIf { !it.isAuto && !it.isNone && it.unit != CssUnit.PERCENT }?.resolvePx(resolveCtx)?.roundToInt()
            if (explicitWPx != null && explicitWPx > 0) {
                nativeWidget.hasExplicitPreferredWidth = true
            }
            if (explicitHPx != null && explicitHPx > 0) {
                nativeWidget.hasExplicitPreferredHeight = true
            }
            val nextW = explicitWPx ?: preferredSizeValue?.width
            val nextH = explicitHPx ?: preferredSizeValue?.height
            if (nextW != null || nextH != null) {
                nativeWidget.bounds = Rect(
                    nativeWidget.bounds.x,
                    nativeWidget.bounds.y,
                    nextW ?: nativeWidget.bounds.width,
                    nextH ?: nativeWidget.bounds.height
                )
            }
        }

        resolveMergedBoxEdges(
            shorthand = filtered.padding,
            top = filtered.paddingTop,
            right = filtered.paddingRight,
            bottom = filtered.paddingBottom,
            left = filtered.paddingLeft,
            resolveCtx = resolveCtx,
            fallback = nativeWidget.padding
        )?.let { applyPaddingInternal(it) }
        resolveMergedBoxEdges(
            shorthand = filtered.margin,
            top = filtered.marginTop,
            right = filtered.marginRight,
            bottom = filtered.marginBottom,
            left = filtered.marginLeft,
            resolveCtx = resolveCtx,
            fallback = nativeWidget.margin
        )?.let { applyMarginInternal(it) }
        if (filtered.display == CssDisplay.NONE) {
            setVisible(false)
        }
        filtered.flexGrow?.let { nativeWidget.attributes["layoutWeight"] = it.toString() }
        filtered.flexShrink?.let { nativeWidget.attributes["flexShrink"] = it.toString() }
        filtered.flexBasis?.let { nativeWidget.attributes["flexBasis"] = formatCssLength(it) }
        filtered.aspectRatio?.let { nativeWidget.attributes["aspectRatio"] = formatCssAspectRatio(it) }

        syncNativeBootstrapAppearance()
    }

    private fun resolveMergedBoxEdges(
        shorthand: com.nexustools.genericui.style.css.CssEdgeLengths?,
        top: CssLength?,
        right: CssLength?,
        bottom: CssLength?,
        left: CssLength?,
        resolveCtx: com.nexustools.genericui.style.css.CssResolveContext,
        fallback: EdgeInsets
    ): EdgeInsets? {
        if (shorthand == null && top == null && right == null && bottom == null && left == null) {
            return null
        }
        val base = shorthand?.toEdgeInsets() ?: fallback
        return EdgeInsets(
            top = top?.resolvePx(resolveCtx)?.roundToInt() ?: base.top,
            right = right?.resolvePx(resolveCtx)?.roundToInt() ?: base.right,
            bottom = bottom?.resolvePx(resolveCtx)?.roundToInt() ?: base.bottom,
            left = left?.resolvePx(resolveCtx)?.roundToInt() ?: base.left
        )
    }

    private fun formatCssLength(length: CssLength): String =
        when {
            length.isAuto -> "auto"
            length.isNone -> "none"
            else -> "${length.value}${length.unit.symbol}"
        }

    private fun formatCssAspectRatio(ratio: CssAspectRatio): String =
        if (ratio.isAuto) "auto" else "${ratio.widthRatio} / ${ratio.heightRatio}"

    override fun supportsNativeTransitions(): Boolean = true

    override fun configureNativeTransitions(specs: List<CssTransitionSpec>) {
        if (specs.isEmpty()) {
            val hooks = synchronized(transitionLock) {
                activeOpacityTransitionTarget = null
                val copy = activePropertyCancelHooks.values.toList()
                activePropertyCancelHooks.clear()
                copy
            }
            for (hook in hooks) {
                hook.invoke()
            }
        }
    }

    override fun runNativeTransition(
        property: String,
        fromValue: String?,
        toValue: String,
        spec: CssTransitionSpec,
        onComplete: () -> Unit
    ): Boolean {
        if (nativeWidget.disposed) return false
        val view = nativeWidget.androidView ?: return false
        val rawProp = property.trim().lowercase()
        val canonicalKey = when (rawProp) {
            "opacity", "alpha" -> "opacity"
            "transform", "scale" -> "transform"
            else -> return false
        }

        val isScaleOnly = rawProp == "scale"
        val refW = view.width.takeIf { it > 0 } ?: nativeWidget.bounds.width
        val refH = view.height.takeIf { it > 0 } ?: nativeWidget.bounds.height

        var targetAlpha: Float? = null
        var fromAlpha: Float? = null
        var targetTransform: CssTransform? = null
        var fromTransform: CssTransform? = null

        when (canonicalKey) {
            "opacity" -> {
                targetAlpha = toValue.trim().toFloatOrNull()?.coerceIn(0f, 1f) ?: return false
                fromAlpha = fromValue?.trim()?.toFloatOrNull()?.coerceIn(0f, 1f)
            }
            "transform" -> {
                targetTransform = parseAndroidTransformSpec(toValue, isScaleOnly) ?: return false
                fromTransform = fromValue?.let { parseAndroidTransformSpec(it, isScaleOnly) }
            }
        }

        nativeWidget.attributes["lastTransitionProperty"] = property
        nativeWidget.attributes["viewPropertyAnimator:$property"] = "$fromValue->$toValue@${spec.durationMs}ms"

        val finished = AtomicBoolean(false)
        val cancelled = AtomicBoolean(false)
        val dispatchCompletionOnce: () -> Unit = {
            if (finished.compareAndSet(false, true)) {
                AndroidViewHandle.dispatchOnLogicThread(onComplete)
            }
        }

        var animatorRef: Animator? = null
        lateinit var cancelHook: () -> Unit
        cancelHook = {
            if (cancelled.compareAndSet(false, true)) {
                synchronized(transitionLock) {
                    if (activePropertyCancelHooks[canonicalKey] === cancelHook) {
                        activePropertyCancelHooks.remove(canonicalKey)
                        if (canonicalKey == "opacity") {
                            activeOpacityTransitionTarget = null
                        }
                    }
                }
                AndroidViewHandle.runOnMainThread {
                    animatorRef?.cancel()
                    dispatchCompletionOnce()
                }
            }
        }

        val previousCancel: (() -> Unit)?
        val hadActiveForProp: Boolean
        synchronized(transitionLock) {
            previousCancel = activePropertyCancelHooks.remove(canonicalKey)
            hadActiveForProp = previousCancel != null
            activePropertyCancelHooks[canonicalKey] = cancelHook
            if (canonicalKey == "opacity") {
                activeOpacityTransitionTarget = targetAlpha
                targetAlpha?.let { nativeWidget.alpha = it }
            }
        }
        previousCancel?.invoke()

        val durationMs = spec.durationMs.toLong().coerceAtLeast(0L)
        val delayMs = spec.delayMs.toLong().coerceAtLeast(0L)

        AndroidViewHandle.runOnMainThread {
            if (cancelled.get() || nativeWidget.disposed) {
                synchronized(transitionLock) {
                    if (activePropertyCancelHooks[canonicalKey] === cancelHook) {
                        activePropertyCancelHooks.remove(canonicalKey)
                        if (canonicalKey == "opacity") activeOpacityTransitionTarget = null
                    }
                }
                dispatchCompletionOnce()
                return@runOnMainThread
            }

            val applyTarget: () -> Unit = {
                when (canonicalKey) {
                    "opacity" -> targetAlpha?.let { view.alpha = it }
                    "transform" -> targetTransform?.let { rawTf ->
                        val tf = AndroidFlexContainerView.stripLayeredAlignmentTranslate(
                            tf = rawTf,
                            layerFloat = nativeWidget.layerFloat,
                            layerAlignment = nativeWidget.layerAlignment,
                            layerLeftPercent = nativeWidget.layerLeftPercent,
                            layerTopPercent = nativeWidget.layerTopPercent
                        )
                        val w = view.width.takeIf { it > 0 } ?: refW
                        val h = view.height.takeIf { it > 0 } ?: refH
                        val ctx = AndroidViewHandle.resolveContext(w.toFloat(), view.context)
                        val matrix = tf.toAffineMatrix2D(w.toFloat(), h.toFloat(), ctx)
                        val (sx, sy) = tf.resolveScale()
                        val rotDeg = tf.operations
                            .filterIsInstance<CssTransformOp.Rotate>()
                            .sumOf { (it.angle.resolveDegrees() ?: 0f).toDouble() }
                            .toFloat()
                        view.translationX = matrix.tx
                        view.translationY = matrix.ty
                        view.scaleX = sx
                        view.scaleY = sy
                        view.rotation = rotDeg
                    }
                }
            }

            if (durationMs == 0L && delayMs == 0L) {
                applyTarget()
                synchronized(transitionLock) {
                    if (activePropertyCancelHooks[canonicalKey] === cancelHook) {
                        activePropertyCancelHooks.remove(canonicalKey)
                        if (canonicalKey == "opacity") activeOpacityTransitionTarget = null
                    }
                }
                dispatchCompletionOnce()
                return@runOnMainThread
            }

            try {
                val createdAnimator: ObjectAnimator = when (canonicalKey) {
                    "opacity" -> {
                        val startA = if (!hadActiveForProp && fromAlpha != null) fromAlpha else view.alpha
                        view.alpha = startA
                        ObjectAnimator.ofFloat(view, View.ALPHA, startA, targetAlpha!!)
                    }
                    else -> {
                        val w = view.width.takeIf { it > 0 } ?: refW
                        val h = view.height.takeIf { it > 0 } ?: refH
                        val ctx = AndroidViewHandle.resolveContext(w.toFloat(), view.context)
                        val startDx: Float
                        val startDy: Float
                        val startSx: Float
                        val startSy: Float
                        val startRot: Float
                        if (!hadActiveForProp && fromTransform != null) {
                            val fromM = fromTransform.toAffineMatrix2D(w.toFloat(), h.toFloat(), ctx)
                            val (fsx, fsy) = fromTransform.resolveScale()
                            startDx = fromM.tx
                            startDy = fromM.ty
                            startSx = fsx
                            startSy = fsy
                            startRot = fromTransform.operations
                                .filterIsInstance<CssTransformOp.Rotate>()
                                .sumOf { (it.angle.resolveDegrees() ?: 0f).toDouble() }
                                .toFloat()
                        } else {
                            startDx = view.translationX
                            startDy = view.translationY
                            startSx = view.scaleX
                            startSy = view.scaleY
                            startRot = view.rotation
                        }
                        view.translationX = startDx
                        view.translationY = startDy
                        view.scaleX = startSx
                        view.scaleY = startSy
                        view.rotation = startRot
                        val endTf = targetTransform!!
                        val endM = endTf.toAffineMatrix2D(w.toFloat(), h.toFloat(), ctx)
                        val (esx, esy) = endTf.resolveScale()
                        val endRot = endTf.operations
                            .filterIsInstance<CssTransformOp.Rotate>()
                            .sumOf { (it.angle.resolveDegrees() ?: 0f).toDouble() }
                            .toFloat()
                        ObjectAnimator.ofPropertyValuesHolder(
                            view,
                            PropertyValuesHolder.ofFloat(View.TRANSLATION_X, startDx, endM.tx),
                            PropertyValuesHolder.ofFloat(View.TRANSLATION_Y, startDy, endM.ty),
                            PropertyValuesHolder.ofFloat(View.SCALE_X, startSx, esx),
                            PropertyValuesHolder.ofFloat(View.SCALE_Y, startSy, esy),
                            PropertyValuesHolder.ofFloat(View.ROTATION, startRot, endRot)
                        )
                    }
                }
                createdAnimator.duration = durationMs
                createdAnimator.startDelay = delayMs
                createdAnimator.interpolator = if (spec.timingFunction.isLinear) {
                    LinearInterpolator()
                } else {
                    PathInterpolator(
                        spec.timingFunction.x1.coerceIn(0f, 1f),
                        spec.timingFunction.y1,
                        spec.timingFunction.x2.coerceIn(0f, 1f),
                        spec.timingFunction.y2
                    )
                }
                createdAnimator.addListener(object : AnimatorListenerAdapter() {
                    override fun onAnimationEnd(animation: Animator) {
                        synchronized(transitionLock) {
                            if (activePropertyCancelHooks[canonicalKey] === cancelHook) {
                                activePropertyCancelHooks.remove(canonicalKey)
                                if (canonicalKey == "opacity") {
                                    activeOpacityTransitionTarget = null
                                }
                            }
                        }
                        dispatchCompletionOnce()
                    }
                })
                animatorRef = createdAnimator
                createdAnimator.start()
            } catch (err: IllegalStateException) {
                android.util.Log.w("GenericUI", "Property animator start failed, applying target immediately", err)
                applyTarget()
                synchronized(transitionLock) {
                    if (activePropertyCancelHooks[canonicalKey] === cancelHook) {
                        activePropertyCancelHooks.remove(canonicalKey)
                        if (canonicalKey == "opacity") activeOpacityTransitionTarget = null
                    }
                }
                dispatchCompletionOnce()
            }
        }
        return true
    }

    private fun parseAndroidTransformSpec(raw: String, isScaleOnly: Boolean): CssTransform? {
        val trimmed = raw.trim()
        if (isScaleOnly) {
            val s = trimmed.toFloatOrNull() ?: return null
            return CssTransform(listOf(CssTransformOp.Scale(s, s)))
        }
        val cleaned = trimmed.replace("!important", "", ignoreCase = true).trim()
        if (cleaned.isEmpty() || cleaned.equals("none", ignoreCase = true)) {
            return CssTransform.IDENTITY
        }
        val fnRegex = Regex("""([a-zA-Z0-9]+)\(([^)]*)\)""")
        val matches = fnRegex.findAll(cleaned).toList()
        if (matches.isEmpty()) return null
        val supported = setOf(
            "translate", "translate3d", "translatex", "translatey",
            "scale", "scale3d", "scalex", "scaley",
            "rotate", "rotatez"
        )
        if (matches.any { it.groupValues[1].lowercase() !in supported }) return null
        if (cleaned.replace(fnRegex, "").trim().isNotEmpty()) return null
        return CssTransform.parse(cleaned)
    }

    private fun cancelNativePropertyTransition(canonicalKey: String) {
        val hook = synchronized(transitionLock) {
            if (canonicalKey == "opacity") {
                activeOpacityTransitionTarget = null
            }
            activePropertyCancelHooks[canonicalKey]
        }
        hook?.invoke()
    }

    internal open fun onStyleEngineModeChanged() {
        if (!allowsSystemAestheticStyles()) {
            customStyleBackgroundColor = null
            customStyleBorderColor = null
            customStyleBorderWidthPx = null
            customStyleBorderRadiusPx = null
            nativeWidget.attributes.remove("backgroundColor")
            nativeWidget.attributes.remove("backgroundGradient")
            nativeWidget.attributes.remove("borderColor")
            nativeWidget.attributes.remove("borderWidthPx")
            nativeWidget.attributes.remove("borderRadiusPx")
            nativeWidget.attributes.remove("boxShadowBlurPx")
            nativeWidget.attributes.remove("boxShadowColor")
            if (hasAppliedCustomSurfaceDrawable) {
                AndroidViewHandle.runOnMainThread {
                    nativeWidget.androidView?.let { restoreSavedNativeSurfaceBackground(it) }
                }
            }
        }
        if (!allowsSystemTypographyStyles()) {
            customStyleTextColor = null
            customStyleFontSizePx = null
            customStyleFontWeightNumeric = null
            nativeWidget.attributes.remove("textColor")
            nativeWidget.attributes.remove("fontFamily")
            nativeWidget.attributes.remove("fontSizePx")
            nativeWidget.attributes.remove("fontWeight")
            nativeWidget.attributes.remove("fontStyle")
            nativeWidget.attributes.remove("lineHeight")
            nativeWidget.attributes.remove("letterSpacing")
            nativeWidget.attributes.remove("textAlign")
            nativeWidget.attributes.remove("textDecoration")
            nativeWidget.attributes.remove("textTransform")
            nativeWidget.attributes.remove("textOverflow")
            nativeWidget.attributes.remove("whiteSpace")
            nativeWidget.attributes.remove("wordBreak")
        }
        val compStyle = rawLayoutComponentStyle
        val computedStyle = rawLayoutComputedStyle
        if (compStyle != null) {
            applyComponentStyle(compStyle)
        } else if (computedStyle != null) {
            applyComputedStyle(computedStyle)
        } else {
            syncNativeBootstrapAppearance()
        }
        requestSyncAndroidView()
    }

    override fun setAttribute(name: String, value: String?) {
        if (value == null) {
            nativeWidget.attributes.remove(name)
        } else {
            nativeWidget.attributes[name] = value
        }
        if (name == "data-stacking-mode") {
            nativeWidget.stackingMode = if (value?.trim()?.equals("layered", ignoreCase = true) == true) {
                ContainerStackingMode.LAYERED
            } else {
                ContainerStackingMode.FLOW
            }
        }
        if (name.equals("data-style-engine", ignoreCase = true)) {
            onStyleEngineModeChanged()
            return
        }
        requestSyncAndroidView()
    }

    override fun setOnClick(listener: (() -> Unit)?) {
        onClickListener = listener
        AndroidViewHandle.runOnMainThread {
            val view = nativeWidget.androidView ?: return@runOnMainThread
            if (nativeWidget.layerPassThrough) {
                applyClickListenerToView(view, null)
                view.isClickable = false
                view.isLongClickable = false
            } else if (listener != null) {
                if (view !is android.widget.AdapterView<*>) {
                    view.isClickable = true
                    view.setOnClickListener { dispatchClick() }
                }
            } else {
                applyClickListenerToView(view, null)
                if (this !is AndroidButtonImpl &&
                    this !is AndroidCheckboxImpl &&
                    this !is AndroidSelectImpl &&
                    this !is AndroidRangeSliderImpl &&
                    this !is AndroidTextInputImpl &&
                    this !is AndroidDropdownImpl
                ) {
                    view.isClickable = false
                }
            }
            if (!focusableState) {
                applyFocusableStateToView(view, false)
            }
        }
    }

    override fun setOnDoubleClick(listener: (() -> Unit)?) { onDoubleClickListener = listener }

    private fun applyContextMenuListenerToView(view: View) {
        val listener = if (nativeWidget.layerPassThrough) null else onContextMenuListener
        if (listener != null) {
            view.setOnLongClickListener {
                if (!longPressFiredForTouch) {
                    longPressFiredForTouch = true
                    dispatchContextMenu(PointerEvent(x = lastTouchX, y = lastTouchY, button = 2))
                }
                true
            }
            view.isLongClickable = true
            ensureTouchListenerAttached(view)
        } else {
            // AOSP View.setOnLongClickListener(null) unconditionally sets isLongClickable = true,
            // so isLongClickable MUST be cleared AFTER setOnLongClickListener(null).
            view.setOnLongClickListener(null)
            if (nativeWidget.layerPassThrough || this !is AndroidTextInputImpl) {
                view.isLongClickable = false
            }
        }
    }

    override fun setOnContextMenu(listener: ((PointerEvent) -> Unit)?) {
        onContextMenuListener = listener
        nativeWidget.attributes["longPressContextMenuEnabled"] = (listener != null).toString()
        val view = nativeWidget.androidView
        if (view != null) {
            AndroidViewHandle.runOnMainThread {
                applyContextMenuListenerToView(view)
            }
        }
    }

    override fun setOnPointerDown(listener: ((PointerEvent) -> Unit)?) {
        onPointerDownListener = listener
        if (listener != null) {
            nativeWidget.androidView?.let { ensureTouchListenerAttached(it) }
        }
    }

    override fun setOnPointerMove(listener: ((PointerEvent) -> Unit)?) {
        onPointerMoveListener = listener
        if (listener != null) {
            nativeWidget.androidView?.let { ensureTouchListenerAttached(it) }
        }
    }

    override fun setOnPointerUp(listener: ((PointerEvent) -> Unit)?) {
        onPointerUpListener = listener
        if (listener != null) {
            nativeWidget.androidView?.let { ensureTouchListenerAttached(it) }
        }
    }

    override fun setOnPointerEnter(listener: ((PointerEvent) -> Unit)?) {
        onPointerEnterListener = listener
        nativeWidget.androidView?.let { ensureHoverListenerAttached(it) }
    }

    override fun setOnPointerLeave(listener: ((PointerEvent) -> Unit)?) {
        onPointerLeaveListener = listener
        nativeWidget.androidView?.let { ensureHoverListenerAttached(it) }
    }

    fun dispatchPointerEnter(event: PointerEvent = PointerEvent()) {
        if (canReceivePointerEvents()) {
            onPointerEnterListener?.invoke(event)
        }
    }

    fun dispatchPointerLeave(event: PointerEvent = PointerEvent()) {
        if (canReceivePointerEvents()) {
            onPointerLeaveListener?.invoke(event)
        }
    }

    private fun ensureHoverListenerAttached(view: View) {
        if (hoverListenerAttachedView === view) return
        hoverListenerAttachedView = view
        view.setOnHoverListener { _, event ->
            val density = resolveViewDensity(view)
            val pe = PointerEvent(
                x = event.x / density,
                y = event.y / density,
                screenX = event.rawX / density,
                screenY = event.rawY / density
            )
            when (event.actionMasked) {
                MotionEvent.ACTION_HOVER_ENTER -> dispatchPointerEnter(pe)
                MotionEvent.ACTION_HOVER_EXIT -> dispatchPointerLeave(pe)
            }
            false
        }
    }

    override fun setOnWheel(listener: ((WheelEvent) -> Unit)?) { onWheelListener = listener }
    override fun setOnKeyDown(listener: ((KeyEvent) -> Unit)?) { onKeyDownListener = listener }
    override fun setOnKeyUp(listener: ((KeyEvent) -> Unit)?) { onKeyUpListener = listener }

    override fun setOnLayoutSizeChanged(listener: ((widthDp: Int, heightDp: Int) -> Unit)?) {
        onLayoutSizeChangedListener = listener
        if (listener == null) {
            lastReportedLayoutWidthDp = -1
            lastReportedLayoutHeightDp = -1
            return
        }
        AndroidViewHandle.runOnMainThread {
            val view = nativeWidget.androidView ?: return@runOnMainThread
            ensureLayoutSizeListenerAttached(view)
            val density = resolveViewDensity(view)
            val wDp = (view.width / density).roundToInt()
            val hDp = (view.height / density).roundToInt()
            if (wDp > 0 && hDp > 0 && (wDp != lastReportedLayoutWidthDp || hDp != lastReportedLayoutHeightDp)) {
                lastReportedLayoutWidthDp = wDp
                lastReportedLayoutHeightDp = hDp
                onLayoutSizeChangedListener?.invoke(wDp, hDp)
            }
        }
    }

    private fun ensureLayoutSizeListenerAttached(view: View) {
        if (layoutSizeListenerView === view) return
        layoutSizeListenerView = view
        view.addOnLayoutChangeListener { v, left, top, right, bottom, _, _, _, _ ->
            if (isDisposed || onLayoutSizeChangedListener == null) return@addOnLayoutChangeListener
            val pxW = right - left
            val pxH = bottom - top
            if (pxW <= 0 || pxH <= 0) return@addOnLayoutChangeListener
            val density = resolveViewDensity(v)
            val wDp = (pxW / density).roundToInt()
            val hDp = (pxH / density).roundToInt()
            if (wDp > 0 && hDp > 0 && (wDp != lastReportedLayoutWidthDp || hDp != lastReportedLayoutHeightDp)) {
                lastReportedLayoutWidthDp = wDp
                lastReportedLayoutHeightDp = hDp
                v.post {
                    if (isDisposed) return@post
                    val postedListener = onLayoutSizeChangedListener ?: return@post
                    if (com.nexustools.genericui.core.GenericUI.activeFactory != null &&
                        com.nexustools.genericui.threading.GenericUiThreading.isSplitThreadingEnabled &&
                        !com.nexustools.genericui.threading.GenericUiThreading.isOnLogicThread()
                    ) {
                        com.nexustools.genericui.threading.GenericUiThreading.postToLogic {
                            if (!isDisposed) {
                                onLayoutSizeChangedListener?.invoke(wDp, hDp)
                            }
                        }
                    } else {
                        postedListener.invoke(wDp, hDp)
                    }
                }
            }
        }
    }

    fun performLongPress(x: Float = 0f, y: Float = 0f): Boolean {
        if (!canReceivePointerEvents()) return false
        lastTouchX = x
        lastTouchY = y
        longPressFiredForTouch = true
        var handled = false
        bubblePointerEvent(PointerEvent(x = x, y = y, button = 2)) { cur, localEvent ->
            if (cur.canReceivePointerEvents()) {
                val listener = cur.onContextMenuListener
                if (listener != null) {
                    cur.nativeWidget.attributes["lastContextMenuEvent"] = "${localEvent.x},${localEvent.y}"
                    listener(localEvent)
                    handled = true
                }
            }
        }
        return handled
    }

    fun performClick(): Boolean {
        if (!canReceivePointerEvents()) return false
        if (PopupMouseCaptureManager.interceptClick(lastTouchX, lastTouchY, this)) return false
        var handled = false
        bubbleSimple { cur ->
            if (cur.canReceivePointerEvents()) {
                val listener = cur.onClickListener
                if (listener != null) {
                    listener()
                    handled = true
                }
            }
        }
        return handled
    }

    fun dispatchClick() {
        if (!canReceivePointerEvents()) return
        if (PopupMouseCaptureManager.interceptClick(lastTouchX, lastTouchY, this)) return
        bubbleSimple { cur ->
            if (cur.canReceivePointerEvents()) {
                cur.onClickListener?.invoke()
            }
        }
    }

    fun dispatchDoubleClick() {
        if (!canReceivePointerEvents()) return
        bubbleSimple { cur ->
            if (cur.canReceivePointerEvents()) {
                cur.onDoubleClickListener?.invoke()
            }
        }
    }

    fun dispatchPointerDown(event: PointerEvent = PointerEvent()): Boolean {
        if (!canReceivePointerEvents()) return event.isPropagationStopped
        if (PopupMouseCaptureManager.interceptPointerDown(event.x, event.y, this)) {
            return event.isPropagationStopped
        }
        return bubblePointerDown(event)
    }

    fun dispatchPointerMove(event: PointerEvent = PointerEvent()): Boolean {
        if (!canReceivePointerEvents()) return event.isPropagationStopped
        return bubblePointerMove(event)
    }

    fun dispatchPointerUp(event: PointerEvent = PointerEvent()): Boolean {
        if (!canReceivePointerEvents()) return event.isPropagationStopped
        if (PopupMouseCaptureManager.interceptPointerUp(event.x, event.y, this)) {
            return event.isPropagationStopped
        }
        return bubblePointerUp(event)
    }

    fun dispatchContextMenu(event: PointerEvent = PointerEvent()): Boolean {
        if (!canReceivePointerEvents()) return event.isPropagationStopped
        return bubblePointerEvent(event) { cur, localEvent ->
            if (cur.canReceivePointerEvents()) {
                val listener = cur.onContextMenuListener
                if (listener != null) {
                    cur.nativeWidget.attributes["lastContextMenuEvent"] = "${localEvent.x},${localEvent.y}"
                    listener(localEvent)
                }
            }
        }
    }

    fun dispatchWheel(event: WheelEvent): Boolean {
        if (!canReceivePointerEvents()) return event.isPropagationStopped
        return bubbleLocalCoordinateEvent(
            event = event,
            isStopped = { it.isPropagationStopped },
            markStopped = { it.stopPropagation() },
            translate = { ev, dx, dy -> ev.copy(x = ev.x + dx, y = ev.y + dy) }
        ) { cur, localEvent ->
            if (cur.canReceivePointerEvents()) {
                cur.onWheelListener?.invoke(localEvent)
            }
        }
    }

    fun dispatchKeyDown(event: KeyEvent): Boolean {
        if (!canReceiveKeyEvents()) return event.isPropagationStopped
        return bubbleKeyEvent(event) { cur, keyEvent ->
            if (cur.canReceiveKeyEvents()) {
                cur.onKeyDownListener?.invoke(keyEvent)
            }
        }
    }

    fun dispatchKeyUp(event: KeyEvent): Boolean {
        if (!canReceiveKeyEvents()) return event.isPropagationStopped
        return bubbleKeyEvent(event) { cur, keyEvent ->
            if (cur.canReceiveKeyEvents()) {
                cur.onKeyUpListener?.invoke(keyEvent)
            }
        }
    }

    private fun bubblePointerDown(event: PointerEvent): Boolean =
        bubblePointerEvent(event) { cur, localEvent ->
            if (cur.canReceivePointerEvents()) {
                cur.onPointerDownListener?.invoke(localEvent)
            }
        }

    private fun bubblePointerMove(event: PointerEvent): Boolean =
        bubblePointerEvent(event) { cur, localEvent ->
            if (cur.canReceivePointerEvents()) {
                cur.onPointerMoveListener?.invoke(localEvent)
            }
        }

    private fun bubblePointerUp(event: PointerEvent): Boolean =
        bubblePointerEvent(event) { cur, localEvent ->
            if (cur.canReceivePointerEvents()) {
                cur.onPointerUpListener?.invoke(localEvent)
            }
        }

    private fun canReceivePointerEvents(): Boolean =
        nativeWidget.enabled && !nativeWidget.disposed && !nativeWidget.layerPassThrough && !nativeWidget.cssPointerEventsNone

    private fun canReceiveKeyEvents(): Boolean =
        nativeWidget.enabled && !nativeWidget.disposed

    private fun resolveParentImpl(): AndroidBaseNativeImpl? {
        var pHandle = nativeWidget.parentHandle
        while (pHandle != null) {
            lookupImplByHandle(pHandle)?.let { return it }
            pHandle = pHandle.parentHandle
        }
        var pView = nativeWidget.androidView?.parent
        while (pView is View) {
            lookupImplByView(pView)?.let { return it }
            pView = pView.parent
        }
        return null
    }

    private fun localOffsetInParent(): Pair<Float, Float> {
        val v = nativeWidget.androidView
        val density = if (v != null) resolveViewDensity(v) else 1f
        val ox = v?.left?.takeIf { it != 0 }?.let { it / density } ?: nativeWidget.bounds.x.toFloat()
        val oy = v?.top?.takeIf { it != 0 }?.let { it / density } ?: nativeWidget.bounds.y.toFloat()
        return ox to oy
    }

    private inline fun bubblePointerEvent(
        event: PointerEvent,
        invoke: (AndroidBaseNativeImpl, PointerEvent) -> Unit
    ): Boolean = bubbleLocalCoordinateEvent(
        event = event,
        isStopped = { it.isPropagationStopped },
        markStopped = { it.stopPropagation() },
        translate = { ev, dx, dy -> ev.copy(x = ev.x + dx, y = ev.y + dy) },
        invoke = invoke
    )

    private inline fun <E> bubbleLocalCoordinateEvent(
        event: E,
        isStopped: (E) -> Boolean,
        markStopped: (E) -> Unit,
        translate: (E, Float, Float) -> E,
        invoke: (AndroidBaseNativeImpl, E) -> Unit
    ): Boolean {
        if (isStopped(event)) return true
        var dx = 0f
        var dy = 0f
        var cur: AndroidBaseNativeImpl? = this
        while (cur != null) {
            val localEvent = if (cur === this || (dx == 0f && dy == 0f)) {
                event
            } else {
                translate(event, dx, dy)
            }
            invoke(cur, localEvent)
            if (isStopped(localEvent) || isStopped(event)) {
                markStopped(event)
                break
            }
            val (ox, oy) = cur.localOffsetInParent()
            dx += ox
            dy += oy
            cur = cur.resolveParentImpl()
        }
        return isStopped(event)
    }

    private inline fun bubbleKeyEvent(
        event: KeyEvent,
        invoke: (AndroidBaseNativeImpl, KeyEvent) -> Unit
    ): Boolean {
        if (event.isPropagationStopped) return true
        var cur: AndroidBaseNativeImpl? = this
        while (cur != null) {
            invoke(cur, event)
            if (event.isPropagationStopped) break
            cur = cur.resolveParentImpl()
        }
        return event.isPropagationStopped
    }

    private inline fun bubbleSimple(
        invoke: (AndroidBaseNativeImpl) -> Unit
    ) {
        var cur: AndroidBaseNativeImpl? = this
        while (cur != null) {
            invoke(cur)
            cur = cur.resolveParentImpl()
        }
    }

    private fun wasMotionEventAlreadyBubbled(event: MotionEvent): Boolean {
        val id = System.identityHashCode(event)
        return lastBubbledMotionIdentity == id &&
            lastBubbledMotionAction == event.actionMasked &&
            lastBubbledMotionTime == event.eventTime
    }

    private fun markMotionChainBubbled(event: MotionEvent) {
        val id = System.identityHashCode(event)
        val action = event.actionMasked
        val time = event.eventTime
        var cur: AndroidBaseNativeImpl? = this
        while (cur != null) {
            cur.lastBubbledMotionIdentity = id
            cur.lastBubbledMotionAction = action
            cur.lastBubbledMotionTime = time
            cur = cur.resolveParentImpl()
        }
    }

    private fun ensureTouchListenerAttached(view: View) {
        if (touchListenerAttachedView === view) return
        touchListenerAttachedView = view
        var draggingTouchOwnership = false
        view.setOnTouchListener { _, event ->
                if (nativeWidget.layerPassThrough || nativeWidget.cssPointerEventsNone) {
                    return@setOnTouchListener false
                }
                val density = resolveViewDensity(view)
                val x = event.x / density
                val y = event.y / density
                val screenX = event.rawX / density
                val screenY = event.rawY / density
                lastTouchX = x
                lastTouchY = y
                val pointerId = if (event.pointerCount > 0) event.getPointerId(0) else 0
                val eventTime = event.eventTime
                val pointerEvent = PointerEvent(
                    x = x,
                    y = y,
                    screenX = screenX,
                    screenY = screenY,
                    button = 0,
                    pointerId = pointerId
                )
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        if (wasMotionEventAlreadyBubbled(event)) {
                            return@setOnTouchListener false
                        }
                        draggingTouchOwnership = false
                        touchStartX = x
                        touchStartY = y
                        touchDownTimestampMs = eventTime
                        longPressFiredForTouch = false
                        if (PopupMouseCaptureManager.interceptPointerDown(screenX, screenY, this)) {
                            return@setOnTouchListener true
                        }
                        gestureRecognizer.onPointerDown(pointerId, x, y, eventTime)
                        val sessionBefore = PointerDragManager.activeSession
                        markMotionChainBubbled(event)
                        bubblePointerDown(pointerEvent)
                        val sessionAfter = PointerDragManager.activeSession
                        if (sessionAfter != null && sessionAfter.isActive && sessionAfter !== sessionBefore) {
                            draggingTouchOwnership = true
                            view.parent?.requestDisallowInterceptTouchEvent(true)
                            return@setOnTouchListener true
                        }
                    }
                    MotionEvent.ACTION_MOVE -> {
                        if (wasMotionEventAlreadyBubbled(event)) {
                            return@setOnTouchListener false
                        }
                        gestureRecognizer.onPointerMove(pointerId, x, y, eventTime)
                        val dist = hypot(x - touchStartX, y - touchStartY)
                        if (!draggingTouchOwnership &&
                            !longPressFiredForTouch &&
                            dist < gestureRecognizer.touchSlopPx &&
                            (eventTime - touchDownTimestampMs) >= 500L
                        ) {
                            longPressFiredForTouch = true
                            dispatchContextMenu(
                                PointerEvent(
                                    x = x,
                                    y = y,
                                    screenX = screenX,
                                    screenY = screenY,
                                    button = 2,
                                    pointerId = pointerId
                                )
                            )
                        }
                        markMotionChainBubbled(event)
                        bubblePointerMove(pointerEvent)
                        if (draggingTouchOwnership) {
                            if (PointerDragManager.isDragging) {
                                return@setOnTouchListener true
                            } else {
                                draggingTouchOwnership = false
                                view.parent?.requestDisallowInterceptTouchEvent(false)
                            }
                        }
                    }
                    MotionEvent.ACTION_UP -> {
                        if (wasMotionEventAlreadyBubbled(event)) {
                            return@setOnTouchListener false
                        }
                        val wasDragOwner = draggingTouchOwnership
                        draggingTouchOwnership = false
                        if (wasDragOwner) {
                            view.parent?.requestDisallowInterceptTouchEvent(false)
                        }
                        if (PopupMouseCaptureManager.interceptPointerUp(screenX, screenY, this)) {
                            PopupMouseCaptureManager.interceptClick(screenX, screenY, this)
                            return@setOnTouchListener true
                        }
                        val dist = hypot(x - touchStartX, y - touchStartY)
                        if (!wasDragOwner &&
                            !longPressFiredForTouch &&
                            dist < gestureRecognizer.touchSlopPx &&
                            (eventTime - touchDownTimestampMs) >= 500L
                        ) {
                            longPressFiredForTouch = true
                            dispatchContextMenu(
                                PointerEvent(
                                    x = x,
                                    y = y,
                                    screenX = screenX,
                                    screenY = screenY,
                                    button = 2,
                                    pointerId = pointerId
                                )
                            )
                        }
                        gestureRecognizer.onPointerUp(pointerId, x, y, eventTime)
                        markMotionChainBubbled(event)
                        bubblePointerUp(pointerEvent)
                        if (wasDragOwner && PointerDragManager.isDragging) {
                            PointerDragManager.notifyGlobalPointerUp(pointerEvent, coordinatesAreTargetLocal = false)
                        }
                        return@setOnTouchListener wasDragOwner
                    }
                    MotionEvent.ACTION_CANCEL -> {
                        gestureRecognizer.reset()
                        val wasDragOwner = draggingTouchOwnership
                        draggingTouchOwnership = false
                        if (wasDragOwner) {
                            view.parent?.requestDisallowInterceptTouchEvent(false)
                            PointerDragManager.cancelActiveDrag(pointerEvent)
                            return@setOnTouchListener true
                        }
                    }
                }
                false
            }
    }

    override fun dispose() {
        val hooks = synchronized(transitionLock) {
            activeOpacityTransitionTarget = null
            activePropertyCancelHooks.values.toList()
        }
        for (hook in hooks) {
            hook.invoke()
        }
        unregisterImpl(this)
        nativeWidget.dispose()
    }

    private companion object {
        private val registryLock = Any()
        private val handleToImpl = java.util.WeakHashMap<AndroidViewHandle, java.lang.ref.WeakReference<AndroidBaseNativeImpl>>()
        private val viewToImpl = java.util.WeakHashMap<View, java.lang.ref.WeakReference<AndroidBaseNativeImpl>>()

        fun registerHandleImpl(handle: AndroidViewHandle, impl: AndroidBaseNativeImpl) {
            synchronized(registryLock) {
                handleToImpl[handle] = java.lang.ref.WeakReference(impl)
            }
        }

        fun registerViewImpl(view: View, impl: AndroidBaseNativeImpl) {
            synchronized(registryLock) {
                viewToImpl[view] = java.lang.ref.WeakReference(impl)
            }
        }

        fun unregisterImpl(impl: AndroidBaseNativeImpl) {
            synchronized(registryLock) {
                if (handleToImpl[impl.nativeWidget]?.get() === impl) {
                    handleToImpl.remove(impl.nativeWidget)
                }
                impl.nativeWidget.androidView?.let { v ->
                    if (viewToImpl[v]?.get() === impl) {
                        viewToImpl.remove(v)
                    }
                }
            }
        }

        fun lookupImplByHandle(handle: AndroidViewHandle): AndroidBaseNativeImpl? =
            synchronized(registryLock) { handleToImpl[handle]?.get() }

        fun lookupImplByView(view: View): AndroidBaseNativeImpl? =
            synchronized(registryLock) { viewToImpl[view]?.get() }
    }
}
