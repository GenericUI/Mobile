@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class, kotlinx.cinterop.BetaInteropApi::class)

package com.nexustools.genericui.ios

import com.nexustools.genericui.apple.AppleReentrantLock
import com.nexustools.genericui.core.NativeImpl
import com.nexustools.genericui.enums.bootstrap.AlignItems
import com.nexustools.genericui.enums.bootstrap.AlignSelf
import com.nexustools.genericui.enums.bootstrap.BorderRadiusStyle
import com.nexustools.genericui.enums.bootstrap.BootstrapFlexGrow
import com.nexustools.genericui.enums.bootstrap.BootstrapFlexShrink
import com.nexustools.genericui.enums.bootstrap.BootstrapHeight
import com.nexustools.genericui.enums.bootstrap.BootstrapPointerEvents
import com.nexustools.genericui.enums.bootstrap.BootstrapSize
import com.nexustools.genericui.enums.bootstrap.BootstrapType
import com.nexustools.genericui.enums.bootstrap.BootstrapWidth
import com.nexustools.genericui.enums.bootstrap.DisplayMode
import com.nexustools.genericui.enums.bootstrap.FlexDirection
import com.nexustools.genericui.enums.bootstrap.FlexWrap
import com.nexustools.genericui.enums.bootstrap.FontWeight
import com.nexustools.genericui.enums.bootstrap.JustifyContent
import com.nexustools.genericui.enums.bootstrap.OverflowBehavior
import com.nexustools.genericui.enums.bootstrap.PositionMode
import com.nexustools.genericui.enums.bootstrap.ShadowElevation
import com.nexustools.genericui.enums.bootstrap.SpacingScale
import com.nexustools.genericui.enums.bootstrap.TextAlignment
import com.nexustools.genericui.enums.bootstrap.TextOverflow
import com.nexustools.genericui.enums.bootstrap.TextTransform
import com.nexustools.genericui.enums.css.CssDisplay
import com.nexustools.genericui.enums.css.CssPointerEvents
import com.nexustools.genericui.enums.css.CssPosition
import com.nexustools.genericui.enums.css.CssVisibility
import com.nexustools.genericui.enums.css.CssWhiteSpace
import com.nexustools.genericui.enums.ui.GlassSurfaceStyle
import com.nexustools.genericui.enums.ui.ThemeMode
import com.nexustools.genericui.event.KeyEvent
import com.nexustools.genericui.event.PointerEvent
import com.nexustools.genericui.event.PopupMouseCaptureManager
import com.nexustools.genericui.event.WheelEvent
import com.nexustools.genericui.util.WeakReference
import com.nexustools.genericui.geometry.EdgeInsets
import com.nexustools.genericui.geometry.Rect
import com.nexustools.genericui.geometry.Size
import com.nexustools.genericui.ios.UikitGeometryAndColorUtil.toCgColor
import com.nexustools.genericui.ios.UikitGeometryAndColorUtil.toUiColor
import com.nexustools.genericui.style.bootstrap.ComponentBootstrap
import com.nexustools.genericui.style.color.BootstrapColorPalette
import com.nexustools.genericui.style.css.ComponentStyle
import com.nexustools.genericui.style.css.ComputedStyle
import com.nexustools.genericui.style.color.RgbaColor
import com.nexustools.genericui.style.css.CssCursorValue
import com.nexustools.genericui.style.css.CssLength
import com.nexustools.genericui.style.css.CssProperty
import com.nexustools.genericui.style.css.CssResolveContext
import com.nexustools.genericui.style.css.CssTransform
import com.nexustools.genericui.style.css.CssTransformOp
import com.nexustools.genericui.style.css.StyledVisualSpec
import com.nexustools.genericui.style.gradient.Gradient.Gradient
import com.nexustools.genericui.style.mapper.BootstrapStyleSnapshot
import com.nexustools.genericui.style.policy.AestheticStylePolicy
import com.nexustools.genericui.style.policy.StyleEngineMode
import com.nexustools.genericui.style.theme.SystemThemeDetector
import com.nexustools.genericui.style.transition.CssTimingFunction
import com.nexustools.genericui.style.transition.CssTransitionSpec
import com.nexustools.genericui.threading.GenericUiThreading
import kotlinx.cinterop.CValue
import kotlinx.cinterop.useContents
import platform.CoreGraphics.CGAffineTransform
import platform.CoreGraphics.CGAffineTransformMakeScale
import platform.CoreGraphics.CGAffineTransformMakeTranslation
import platform.CoreGraphics.CGAffineTransformRotate
import platform.CoreGraphics.CGAffineTransformScale
import platform.CoreGraphics.CGPointMake
import platform.CoreGraphics.CGRectMake
import platform.CoreGraphics.CGSizeMake
import platform.Foundation.NSThread
import platform.Foundation.setValue
import platform.UIKit.UIColor
import platform.UIKit.UIControl
import platform.UIKit.UICubicTimingParameters
import platform.UIKit.UIHoverGestureRecognizer
import platform.UIKit.UILongPressGestureRecognizer
import platform.UIKit.UIPointerInteraction
import platform.UIKit.UITapGestureRecognizer
import platform.UIKit.UIView
import platform.UIKit.UIViewAnimationCurve
import platform.UIKit.UIViewPropertyAnimator
import platform.UIKit.accessibilityLabel
import platform.UIKit.addInteraction
import platform.UIKit.endEditing
import platform.UIKit.removeInteraction
import platform.objc.sel_registerName
import platform.darwin.dispatch_after
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue
import platform.darwin.dispatch_time
import platform.darwin.NSEC_PER_MSEC
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Base real UIKit [NativeImpl] wrapping a genuine `platform.UIKit.UIView` inside [UikitViewHandle].
 *
 * Standard subclasses leave [allowsAestheticStyleSkinning] = `false` and [allowsTypographyStyleOverrides] = `false`
 * so `ComponentStyle` aesthetic skinning and non-text typography overrides are ignored on native iOS controls,
 * while styled containers/buttons and typography components opt in explicitly.
 */
open class IosBaseNativeImpl(
    override val nativeWidget: UikitViewHandle,
    override val componentClassPrefix: String,
    initialTagName: String = ""
) : NativeImpl<UikitViewHandle> {

    val componentTagName: String = initialTagName

    protected val actionTarget: UikitControlActionTarget = UikitControlActionTarget(nativeWidget.uiView)
    private var pointerDelegate: UikitPointerInteractionDelegate? = null
    private var pointerInteraction: UIPointerInteraction? = null
    private var tapRecognizer: UITapGestureRecognizer? = null
    private var doubleTapRecognizer: UITapGestureRecognizer? = null
    private var longPressRecognizer: UILongPressGestureRecognizer? = null
    private var hoverRecognizer: UIHoverGestureRecognizer? = null

    init {
        registerViewImpl(nativeWidget.uiView, this)
        if (isViewportFillHostTagOrPrefix()) {
            UikitViewLayoutRegistry.update(nativeWidget.uiView) { prev ->
                prev.copy(fillMaxWidth = true, fillMaxHeight = true)
            }
        }
    }

    private fun isViewportFillHostTagOrPrefix(): Boolean =
        componentClassPrefix == "fragment-container" ||
            componentTagName == "genericui:fragment-container" ||
            componentTagName == "genericui:fragment" ||
            componentTagName == "genericui:app"

    protected open val allowsTypographyStyleOverrides: Boolean get() = false
    protected open val allowsAestheticStyleSkinning: Boolean
        get() = if (resolveExplicitStyleEngineMode() == StyleEngineMode.NATIVE) {
            false
        } else {
            isInCustomStyleEngineSubtree()
        }

    open val participatesInGlassUnderscroll: Boolean get() = false
    open fun syncGlassContentInsetsIfNeeded() {
        val meta = UikitViewLayoutRegistry.get(uiView)
        onAutoGlassContentInsetsChanged(
            topPt = meta.autoGlassContentInsetTopPt.coerceAtLeast(0.0),
            bottomPt = meta.autoGlassContentInsetBottomPt.coerceAtLeast(0.0),
            leftPt = meta.autoGlassContentInsetLeftPt.coerceAtLeast(0.0),
            rightPt = meta.autoGlassContentInsetRightPt.coerceAtLeast(0.0)
        )
    }
    open fun onAutoGlassContentInsetsChanged(
        topPt: Double,
        bottomPt: Double,
        leftPt: Double,
        rightPt: Double
    ) {}
    internal open fun onContainerLayoutSubviews() {}

    internal var glassSurfaceStyle: GlassSurfaceStyle = GlassSurfaceStyle.NONE
        private set
    internal var glassSurfaceCornerRadiusPx: Float? = null
        private set
    internal var isFloatingGlassChrome: Boolean = false
        private set

    override fun setGlassSurfaceAppearance(
        style: GlassSurfaceStyle,
        cornerRadiusPx: Float?,
        isFloatingChrome: Boolean
    ) {
        val changed = glassSurfaceStyle != style ||
            glassSurfaceCornerRadiusPx != cornerRadiusPx ||
            isFloatingGlassChrome != isFloatingChrome
        glassSurfaceStyle = style
        glassSurfaceCornerRadiusPx = cornerRadiusPx
        isFloatingGlassChrome = isFloatingChrome
        if (changed) {
            onGlassSurfaceAppearanceChanged()
            invalidateUikitLayoutHierarchy(uiView)
        }
    }

    protected open fun onGlassSurfaceAppearanceChanged() {}

    internal fun resolveExplicitStyleEngineMode(
        rawValue: String? = attributesMap["data-style-engine"]
    ): StyleEngineMode = when (rawValue?.trim()?.lowercase()) {
        "custom" -> StyleEngineMode.CUSTOM
        "native" -> StyleEngineMode.NATIVE
        else -> StyleEngineMode.INHERIT
    }

    internal fun isInCustomStyleEngineSubtree(): Boolean {
        when (resolveExplicitStyleEngineMode()) {
            StyleEngineMode.CUSTOM -> return true
            StyleEngineMode.NATIVE -> return false
            StyleEngineMode.INHERIT -> Unit
        }
        var cur: UIView? = nativeWidget.uiView.superview
        while (cur != null) {
            when (UikitViewLayoutRegistry.get(cur).styleEngineMode) {
                StyleEngineMode.CUSTOM -> return true
                StyleEngineMode.NATIVE -> return false
                StyleEngineMode.INHERIT -> cur = cur.superview
            }
        }
        return false
    }

    protected open fun allowsBootstrapNonControlColor(): Boolean =
        AestheticStylePolicy.isBootstrapSpecificNonControlTagOrPrefix(componentTagName, componentClassPrefix)

    protected open fun allowsBootstrapColorForStyledSpec(): Boolean =
        this is IosStyledButtonImpl || allowsBootstrapNonControlColor() || isInCustomStyleEngineSubtree()

    internal fun activeAnimatedOpacityOrNull(): Float? = activeOpacityTransitionTarget

    internal fun rawBootstrapStyleSnapshot(): BootstrapStyleSnapshot = BootstrapStyleSnapshot(
        componentPrefix = componentClassPrefix,
        type = bootstrapType,
        outline = outlineMode,
        backgroundType = bgType,
        textColorType = textType,
        borderType = borderType
    )

    internal fun snapshotForStyledVisuals(): BootstrapStyleSnapshot =
        if (allowsBootstrapColorForStyledSpec()) {
            BootstrapStyleSnapshot(
                componentPrefix = componentClassPrefix,
                type = bootstrapType,
                outline = outlineMode,
                backgroundType = bgType,
                textColorType = textType,
                borderType = borderType
            )
        } else {
            BootstrapStyleSnapshot(componentPrefix = componentClassPrefix)
        }

    internal fun sanitizeIncomingStyledVisuals(spec: StyledVisualSpec): StyledVisualSpec {
        if (allowsBootstrapColorForStyledSpec()) return spec
        val semType = bootstrapType?.takeIf { it.isSemantic }
            ?: bgType?.takeIf { it.isSemantic }
        val txType = textType?.takeIf { it.isSemantic }
        val brType = borderType?.takeIf { it.isSemantic }
        if (semType == null && txType == null && brType == null) return spec

        val isDark = UikitGeometryAndColorUtil.isDarkActive()
        val explicitBg = rawLayoutComponentStyle?.backgroundColor ?: rawLayoutComputedStyle?.backgroundColor
        val explicitFg = rawLayoutComponentStyle?.color ?: rawLayoutComputedStyle?.textColor
        val explicitBorder = rawLayoutComponentStyle?.borderColor ?: rawLayoutComputedStyle?.borderColor

        var sanitized = spec
        if (explicitBg == null && semType != null && !outlineMode) {
            val bsBg = BootstrapColorPalette.resolveColor(semType, isDark)
            if (sanitized.backgroundColor == bsBg) {
                sanitized = sanitized.copy(backgroundColor = null)
            }
        }
        if (explicitFg == null && (semType != null || txType != null)) {
            val bsFg = txType?.let { BootstrapColorPalette.resolveColor(it, isDark) }
                ?: semType?.let {
                    if (outlineMode) BootstrapColorPalette.resolveColor(it, isDark)
                    else BootstrapColorPalette.resolveForegroundOn(it, isDark)
                }
            if (bsFg != null && sanitized.textColor == bsFg) {
                sanitized = sanitized.copy(textColor = null)
            }
        }
        if (explicitBorder == null && (brType != null || (semType != null && outlineMode))) {
            val bsBorder = (brType ?: semType)?.let { BootstrapColorPalette.resolveColor(it, isDark) }
            if (bsBorder != null && sanitized.borderColor == bsBorder) {
                val clearWidth = rawLayoutComponentStyle?.borderWidth == null &&
                    rawLayoutComponentStyle?.borderTopWidth == null &&
                    rawLayoutComputedStyle?.borderWidth == null &&
                    rawLayoutComputedStyle?.borderTopWidth == null &&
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

    override var isDisposed: Boolean = false

    private val classTokens = mutableListOf<String>()
    private var bootstrapType: BootstrapType? = null
    private var outlineMode: Boolean = false
    private var bootstrapSize: BootstrapSize? = null
    private var bgType: BootstrapType? = null
    private var textType: BootstrapType? = null
    private var borderType: BootstrapType? = null
    private var textAlignment: TextAlignment? = null
    private var fontWeight: FontWeight? = null
    private var textTransform: TextTransform? = null
    private var textOverflow: TextOverflow? = null
    private var borderRadius: BorderRadiusStyle? = null
    private var shadowElevation: ShadowElevation? = null
    private var bootstrapWidth: BootstrapWidth? = null
    private var bootstrapHeight: BootstrapHeight? = null
    private var bootstrapFlexGrow: BootstrapFlexGrow? = null
    private var bootstrapFlexShrink: BootstrapFlexShrink? = null
    private var bootstrapFlexFill: Boolean = false
    private var bootstrapGap: SpacingScale? = null
    private var bootstrapRowGap: SpacingScale? = null
    private var bootstrapColumnGap: SpacingScale? = null
    private var bootstrapPadding: EdgeInsets? = null
    private var bootstrapMargin: EdgeInsets? = null
    private var stylePadding: EdgeInsets? = null
    private var styleMargin: EdgeInsets? = null
    private var displayMode: DisplayMode? = null
    private var flexDirection: FlexDirection? = null
    private var flexWrap: FlexWrap? = null
    private var justifyContent: JustifyContent? = null
    private var alignItems: AlignItems? = null
    private var alignSelf: AlignSelf? = null
    protected var overflowBehavior: OverflowBehavior? = null
    protected var overflowX: OverflowBehavior = OverflowBehavior.VISIBLE
    protected var overflowY: OverflowBehavior = OverflowBehavior.VISIBLE
    protected var hasBootstrapOverflow: Boolean = false
    private var positionMode: PositionMode? = null
    private var marginAll: SpacingScale? = null
    private var paddingAll: SpacingScale? = null
    private var componentVisibleFlag: Boolean = true
    private var tooltipText: String? = null
    private var preferredSize: Size? = null
    private var padding: EdgeInsets = EdgeInsets(0, 0, 0, 0)
    private var margin: EdgeInsets = EdgeInsets(0, 0, 0, 0)
    private var backgroundGradient: Gradient? = null
    private var hovered: Boolean = false
    private var focused: Boolean = false
    private var activePressed: Boolean = false
    private var enabledState: Boolean = true
    private var focusableState: Boolean = true
    private var pointerEventsNoneState: Boolean = false
    private var explicitPointerEventsAutoState: Boolean = false
    private var bootstrapPointerEvents: BootstrapPointerEvents? = null
    private val attributesMap = linkedMapOf<String, String>()
    protected var rawLayoutComponentStyle: ComponentStyle? = null
    protected var rawLayoutComputedStyle: ComputedStyle? = null
    private var rawInlineComputedStyle: ComputedStyle? = null
    protected var isApplyingBootstrapBatch: Boolean = false
    private var hasAppliedCustomAestheticStyling: Boolean = false
    private var savedNativeBackgroundColor: UIColor? = null
    private var savedNativeClipsToBounds: Boolean = false
    private var customCursor: CssCursorValue? = null
    private var configuredTransitions: List<CssTransitionSpec> = emptyList()
    private val activeAnimators = linkedMapOf<String, UIViewPropertyAnimator>()
    private val activeAnimatorCompletions = linkedMapOf<String, () -> Unit>()
    private var activeOpacityTransitionTarget: Float? = null
    private var activeOpacityTransitionFrom: Float? = null
    private var activeBackgroundColorTransitionTarget: RgbaColor? = null

    var onClickListener: (() -> Unit)? = null
        protected set
    var onDoubleClickListener: (() -> Unit)? = null
        protected set
    var onContextMenuListener: ((PointerEvent) -> Unit)? = null
        protected set
    var onPointerEnterListener: ((PointerEvent) -> Unit)? = null
        protected set
    var onPointerLeaveListener: ((PointerEvent) -> Unit)? = null
        protected set
    var onKeyDownListener: ((KeyEvent) -> Unit)? = null
        protected set
    var onKeyUpListener: ((KeyEvent) -> Unit)? = null
        protected set
    var onPointerDownListener: ((PointerEvent) -> Unit)? = null
        protected set
    var onPointerMoveListener: ((PointerEvent) -> Unit)? = null
        protected set
    var onPointerUpListener: ((PointerEvent) -> Unit)? = null
        protected set
    var onWheelListener: ((WheelEvent) -> Unit)? = null
        protected set
    var onBeforeFrameListener: ((Long, Double?) -> Unit)? = null
        protected set

    protected val uiView: UIView get() = nativeWidget.uiView

    override fun setClass(className: String) {
        classTokens.clear()
        for (token in className.trim().split(WHITESPACE_REGEX)) {
            if (token.isNotEmpty() && !classTokens.contains(token)) {
                classTokens += token
            }
        }
        syncUserInteractionEnabled()
        syncLayoutMetadataToUikit()
    }

    override fun getClass(): String = classTokens.joinToString(" ")

    override fun getClasses(): Set<String> = classTokens.toSet()

    override fun addClass(className: String) {
        for (token in className.trim().split(WHITESPACE_REGEX)) {
            if (token.isNotEmpty() && !classTokens.contains(token)) {
                classTokens += token
            }
        }
        syncUserInteractionEnabled()
        syncLayoutMetadataToUikit()
    }

    override fun removeClass(className: String) {
        for (token in className.trim().split(WHITESPACE_REGEX)) {
            classTokens.remove(token)
        }
        syncUserInteractionEnabled()
        syncLayoutMetadataToUikit()
    }

    override fun hasClass(className: String): Boolean = classTokens.contains(className.trim())

    protected open fun applyTypeInternal(type: BootstrapType?) {
        bootstrapType = type
        if (!isApplyingBootstrapBatch) onBootstrapAppearanceChanged()
    }

    internal fun getTypeInternal(): BootstrapType? = bootstrapType

    protected open fun applyOutlineInternal(outline: Boolean) {
        outlineMode = outline
        if (!isApplyingBootstrapBatch) onBootstrapAppearanceChanged()
    }

    internal fun isOutlineInternal(): Boolean = outlineMode

    protected open fun applySizeInternal(size: BootstrapSize?) {
        bootstrapSize = size
        if (!isApplyingBootstrapBatch) onBootstrapAppearanceChanged()
    }

    internal fun getSizeInternal(): BootstrapSize? = bootstrapSize

    protected open fun applyBackgroundTypeInternal(type: BootstrapType?) {
        bgType = type
        if (!isApplyingBootstrapBatch) onBootstrapAppearanceChanged()
    }

    internal fun getBackgroundTypeInternal(): BootstrapType? = bgType

    protected open fun applyTextColorTypeInternal(type: BootstrapType?) {
        textType = type
        if (!isApplyingBootstrapBatch) onBootstrapAppearanceChanged()
    }

    internal fun getTextColorTypeInternal(): BootstrapType? = textType

    protected open fun applyBorderTypeInternal(type: BootstrapType?) {
        borderType = type
        if (!isApplyingBootstrapBatch) onBootstrapAppearanceChanged()
    }

    internal fun getBorderTypeInternal(): BootstrapType? = borderType

    protected fun captureNativeAestheticBaselineIfNeeded() {
        if (!hasAppliedCustomAestheticStyling) {
            savedNativeBackgroundColor = uiView.backgroundColor
            savedNativeClipsToBounds = uiView.clipsToBounds
            hasAppliedCustomAestheticStyling = true
        }
    }

    protected open fun resetCustomStylingForNativeEngine() {
        if (hasAppliedCustomAestheticStyling) {
            uiView.backgroundColor = savedNativeBackgroundColor
            uiView.clipsToBounds = savedNativeClipsToBounds
            hasAppliedCustomAestheticStyling = false
            savedNativeBackgroundColor = null
        }
        uiView.layer.borderColor = null
        uiView.layer.borderWidth = 0.0
        uiView.layer.cornerRadius = 0.0
        uiView.layer.shadowColor = null
        uiView.layer.shadowOpacity = 0f
        uiView.layer.shadowRadius = 0.0
        uiView.layer.shadowOffset = CGSizeMake(0.0, 0.0)
        backgroundGradient = null
    }

    internal open fun onStyleEngineModeChanged() {
        syncLayoutMetadataToUikit()
        if (!allowsAestheticStyleSkinning) {
            resetCustomStylingForNativeEngine()
        }
        val compStyle = rawLayoutComponentStyle
        val computedStyle = rawLayoutComputedStyle
        if (compStyle != null) {
            applyComponentStyle(compStyle)
        } else if (computedStyle != null) {
            applyComputedStyle(computedStyle)
        }
        onBootstrapAppearanceChanged()
        onGlassSurfaceAppearanceChanged()
    }

    protected open fun onBootstrapAppearanceChanged() {
        val allowBsColor = allowsBootstrapNonControlColor() || isInCustomStyleEngineSubtree()
        if (!allowBsColor) {
            if (!allowsAestheticStyleSkinning && hasAppliedCustomAestheticStyling) {
                resetCustomStylingForNativeEngine()
            }
            return
        }
        val bg = UikitGeometryAndColorUtil.resolveBootstrapColor(bgType ?: getTypeInternal())
        if (bg != null) {
            captureNativeAestheticBaselineIfNeeded()
            uiView.backgroundColor = bg.toUiColor()
        }
        val border = UikitGeometryAndColorUtil.resolveBootstrapColor(borderType)
        if (border != null) {
            captureNativeAestheticBaselineIfNeeded()
            uiView.layer.borderColor = border.toCgColor()
            if (uiView.layer.borderWidth <= 0.0) {
                uiView.layer.borderWidth = 1.0
            }
        }
    }

    protected open fun applyTextAlignmentInternal(alignment: TextAlignment?) {
        textAlignment = alignment
    }

    internal fun getTextAlignmentInternal(): TextAlignment? = textAlignment

    protected open fun applyFontWeightInternal(weight: FontWeight?) {
        fontWeight = weight
    }

    internal fun getFontWeightInternal(): FontWeight? = fontWeight

    protected open fun applyTextTransformInternal(transform: TextTransform?) {
        textTransform = transform
    }

    internal fun getTextTransformInternal(): TextTransform? = textTransform

    protected open fun applyTextOverflowInternal(overflow: TextOverflow?) {
        textOverflow = overflow
    }

    internal fun getTextOverflowInternal(): TextOverflow? = textOverflow

    protected open fun applyBorderRadiusInternal(radius: BorderRadiusStyle?) {
        borderRadius = radius
        if (allowsAestheticStyleSkinning && radius != null) {
            captureNativeAestheticBaselineIfNeeded()
            uiView.layer.cornerRadius = UikitGeometryAndColorUtil.resolveBorderRadiusPt(radius)
            if (radius != BorderRadiusStyle.NONE) {
                uiView.clipsToBounds = true
            }
        }
    }

    internal fun getBorderRadiusInternal(): BorderRadiusStyle? = borderRadius

    protected open fun applyShadowInternal(shadow: ShadowElevation?) {
        shadowElevation = shadow
        if (allowsAestheticStyleSkinning) {
            captureNativeAestheticBaselineIfNeeded()
            val (opacity, radius, offsetY) = UikitGeometryAndColorUtil.resolveShadow(shadow)
            uiView.layer.shadowOpacity = opacity
            uiView.layer.shadowRadius = radius
            uiView.layer.shadowOffset = CGSizeMake(0.0, offsetY)
        }
    }

    internal fun getShadowInternal(): ShadowElevation? = shadowElevation

    protected open fun applyDisplayInternal(display: DisplayMode?) {
        displayMode = display
        syncEffectiveHiddenState()
        syncEffectiveFlexAndSpacing()
        invalidateUikitLayoutHierarchy(uiView)
    }

    internal fun getDisplayInternal(): DisplayMode? = displayMode

    protected open fun applyFlexDirectionInternal(direction: FlexDirection?) {
        flexDirection = direction
        syncEffectiveFlexAndSpacing()
    }

    internal fun getFlexDirectionInternal(): FlexDirection? = flexDirection

    protected open fun applyFlexWrapInternal(wrap: FlexWrap?) {
        flexWrap = wrap
        syncEffectiveFlexAndSpacing()
    }

    internal fun getFlexWrapInternal(): FlexWrap? = flexWrap

    protected open fun applyJustifyContentInternal(justify: JustifyContent?) {
        justifyContent = justify
        syncEffectiveFlexAndSpacing()
    }

    internal fun getJustifyContentInternal(): JustifyContent? = justifyContent

    protected open fun applyAlignItemsInternal(align: AlignItems?) {
        alignItems = align
        syncEffectiveFlexAndSpacing()
    }

    internal fun getAlignItemsInternal(): AlignItems? = alignItems

    protected open fun applyAlignSelfInternal(align: AlignSelf?) {
        alignSelf = align
        syncLayoutMetadataToUikit()
    }

    internal fun getAlignSelfInternal(): AlignSelf? = alignSelf

    protected open fun applyOverflowAxesInternal(x: OverflowBehavior, y: OverflowBehavior) {
        overflowX = x
        overflowY = y
        overflowBehavior = if (x == y) x else null
        val flexView = uiView as? UikitFlexContainerView
        if (flexView != null) {
            flexView.setOverflowPolicy(x, y)
        } else {
            uiView.clipsToBounds = x != OverflowBehavior.VISIBLE || y != OverflowBehavior.VISIBLE || uiView.layer.cornerRadius > 0.0
        }
    }

    protected open fun applyOverflowAxesInternal(
        x: OverflowBehavior,
        y: OverflowBehavior,
        isImplicitDefault: Boolean
    ) {
        applyOverflowAxesInternal(x, y)
    }

    protected open fun applyOverflowInternal(overflow: OverflowBehavior?) {
        overflowBehavior = overflow
        val effective = overflow ?: OverflowBehavior.VISIBLE
        applyOverflowAxesInternal(effective, effective)
    }

    internal fun getOverflowInternal(): OverflowBehavior? = overflowBehavior

    protected open fun applyPositionInternal(position: PositionMode?) {
        positionMode = position
        syncLayoutMetadataToUikit()
    }

    internal fun getPositionInternal(): PositionMode? = positionMode

    protected open fun applyMarginAllInternal(scale: SpacingScale?) {
        marginAll = scale
        val pt = UikitGeometryAndColorUtil.resolveSpacingPt(scale).toInt()
        applyMarginInternal(EdgeInsets(pt, pt, pt, pt))
    }

    internal fun getMarginAllInternal(): SpacingScale? = marginAll

    protected open fun applyPaddingAllInternal(scale: SpacingScale?) {
        paddingAll = scale
        val pt = UikitGeometryAndColorUtil.resolveSpacingPt(scale).toInt()
        applyPaddingInternal(EdgeInsets(pt, pt, pt, pt))
    }

    internal fun getPaddingAllInternal(): SpacingScale? = paddingAll

    override fun setVisible(visible: Boolean) {
        componentVisibleFlag = visible
        syncEffectiveHiddenState()
        invalidateUikitLayoutHierarchy(uiView)
    }

    override fun isVisible(): Boolean = !uiView.hidden

    protected fun syncEffectiveHiddenState() {
        val effStyle = effectiveMergedStyle()
        val displayNone = effStyle.display == CssDisplay.NONE || displayMode == DisplayMode.NONE
        val cssHidden = effStyle.visibility == CssVisibility.HIDDEN || effStyle.visibility == CssVisibility.COLLAPSE
        uiView.hidden = !componentVisibleFlag || displayNone || cssHidden
    }

    private fun hasLayerPassThroughFlag(): Boolean =
        attributesMap["layerPassThrough"]?.equals("true", ignoreCase = true) == true ||
            classTokens.contains("gui-layer-pass-through")

    private fun resolveEffectivePointerEvents(): String? {
        val comp = rawLayoutComponentStyle
        val sheet = rawLayoutComputedStyle
        val sheetPeImportant = sheet != null &&
            sheet.isImportant(CssProperty.POINTER_EVENTS) &&
            (sheet.hasProperty(CssProperty.POINTER_EVENTS) || sheet.pointerEvents != null || !sheet.pointerEventsEnabled)
        val compPeImportant = comp?.pointerEvents != null && comp.isImportant(CssProperty.POINTER_EVENTS)
        return when {
            sheetPeImportant && !compPeImportant ->
                if (sheet!!.pointerEventsEnabled && sheet.pointerEvents != CssPointerEvents.NONE) "auto" else "none"
            comp?.pointerEvents == CssPointerEvents.NONE -> "none"
            comp?.pointerEvents == CssPointerEvents.AUTO -> "auto"
            sheet != null && (sheet.hasProperty(CssProperty.POINTER_EVENTS) || sheet.pointerEvents != null || !sheet.pointerEventsEnabled) ->
                if (sheet.pointerEventsEnabled && sheet.pointerEvents != CssPointerEvents.NONE) "auto" else "none"
            bootstrapPointerEvents == BootstrapPointerEvents.NONE || classTokens.contains("pe-none") -> "none"
            bootstrapPointerEvents == BootstrapPointerEvents.AUTO || classTokens.contains("pe-auto") -> "auto"
            else -> attributesMap["pointer-events"]?.trim()?.lowercase()?.takeIf { it == "none" || it == "auto" }
        }
    }

    protected fun syncUserInteractionEnabled() {
        val passThrough = hasLayerPassThroughFlag()
        val resolved = resolveEffectivePointerEvents()
        pointerEventsNoneState = passThrough || resolved == "none"
        explicitPointerEventsAutoState = !passThrough && resolved == "auto"
        uiView.userInteractionEnabled = enabledState && !pointerEventsNoneState
    }

    override fun setEnabled(enabled: Boolean) {
        enabledState = enabled
        (uiView as? UIControl)?.enabled = enabled
        uiView.alpha = if (enabled) 1.0 else 0.55
        syncUserInteractionEnabled()
    }

    override fun isEnabled(): Boolean = enabledState

    protected open fun resolveFocusTargetUiView(): UIView = uiView

    private fun resignFirstResponderRecursively(view: UIView) {
        if (view.isFirstResponder) {
            view.resignFirstResponder()
        }
        for (sub in view.subviews) {
            val subView = sub as? UIView ?: continue
            resignFirstResponderRecursively(subView)
        }
    }

    override fun setFocusable(focusable: Boolean) {
        focusableState = focusable
        val target = resolveFocusTargetUiView()
        UikitFocusRegistry.setFocusable(uiView, focusable)
        if (!sameObjCObject(target, uiView)) {
            UikitFocusRegistry.setFocusable(target, focusable)
        }
        if (!focusable) {
            setFocusedState(false)
            runOnMainThread {
                if (isDisposed) return@runOnMainThread
                uiView.endEditing(true)
                if (target.isFirstResponder) {
                    target.resignFirstResponder()
                }
                resignFirstResponderRecursively(uiView)
                uiView.setNeedsFocusUpdate()
            }
        } else {
            runOnMainThread {
                if (isDisposed) return@runOnMainThread
                uiView.setNeedsFocusUpdate()
            }
        }
    }

    override fun isFocusable(): Boolean = focusableState

    internal fun applyOpacityInternal(opacity: Float) {
        val clamped = opacity.coerceIn(0f, 1f)
        val pendingTarget = activeOpacityTransitionTarget
        if (pendingTarget != null) {
            if (abs(clamped - pendingTarget) < 1e-4f) {
                return
            }
            cancelNativeAnimator("opacity")
        }
        uiView.alpha = clamped.toDouble()
    }

    internal fun getOpacityInternal(): Float {
        if (activeOpacityTransitionTarget != null) {
            val presentation = uiView.layer.presentationLayer()
            if (presentation != null) {
                return presentation.opacity
            }
            activeOpacityTransitionFrom?.let { return it }
        }
        return uiView.alpha.toFloat()
    }

    override fun setTooltipText(tooltip: String?) {
        tooltipText = tooltip
    }

    override fun getTooltipText(): String? = tooltipText

    override fun setAttribute(name: String, value: String?) {
        if (value == null) {
            attributesMap.remove(name)
        } else {
            attributesMap[name] = value
        }
        when (name.lowercase()) {
            "id", "accessibilityidentifier" -> {
                if (uiView.respondsToSelector(sel_registerName("setAccessibilityIdentifier:"))) {
                    uiView.setValue(value, forKey = "accessibilityIdentifier")
                }
            }
            "accessibilitylabel", "aria-label" -> uiView.accessibilityLabel = value
            "pointer-events", "layerpassthrough" -> {
                syncUserInteractionEnabled()
                syncLayoutMetadataToUikit()
            }
            "z-index", "zindex", "layerzindex" -> syncLayoutMetadataToUikit()
            "islayeredhost", "data-stacking-mode" -> syncLayoutMetadataToUikit()
            "data-style-engine" -> onStyleEngineModeChanged()
        }
    }

    protected open fun applyMarginInternal(margin: EdgeInsets) {
        this.margin = margin
        syncLayoutMetadataToUikit()
    }

    protected open fun applyPreferredSizeInternal(size: Size?) {
        preferredSize = size
        if (size != null) {
            val savedTransform = uiView.transform
            uiView.transform = CGAffineTransformMakeTranslation(0.0, 0.0)
            uiView.frame.useContents {
                uiView.setFrame(CGRectMake(origin.x, origin.y, size.width.toDouble(), size.height.toDouble()))
            }
            uiView.transform = savedTransform
            (uiView.superview as? UikitFlexContainerView)?.setChildPreferredSize(
                uiView,
                size.width.toDouble(),
                size.height.toDouble()
            )
        }
        syncLayoutMetadataToUikit()
    }

    override fun getBounds(): Rect = uiView.frame.useContents {
        Rect(
            x = origin.x.toInt(),
            y = origin.y.toInt(),
            width = size.width.toInt(),
            height = size.height.toInt()
        )
    }

    protected open fun applyPaddingInternal(padding: EdgeInsets) {
        this.padding = padding
        (uiView as? UikitFlexContainerView)?.let {
            it.paddingInsets = padding
            invalidateUikitLayoutHierarchy(it)
        }
    }

    protected fun getPaddingInternal(): EdgeInsets = padding

    internal fun effectiveMergedStyle(): ComputedStyle {
        val base = rawLayoutComputedStyle
        val inline = rawInlineComputedStyle ?: rawLayoutComponentStyle?.toComputedStyle()
        return when {
            base != null && inline != null -> base.mergeWith(inline)
            inline != null -> inline
            base != null -> base
            else -> ComputedStyle.EMPTY
        }
    }

    internal open fun resolveTargetFlexContainerView(): UikitFlexContainerView? =
        uiView as? UikitFlexContainerView

    internal fun resolveEffectiveCssPosition(): CssPosition {
        val eff = effectiveMergedStyle()
        eff.position?.let { return it }
        return when (positionMode) {
            PositionMode.RELATIVE -> CssPosition.RELATIVE
            PositionMode.ABSOLUTE -> CssPosition.ABSOLUTE
            PositionMode.FIXED -> CssPosition.FIXED
            PositionMode.STICKY -> CssPosition.STICKY
            PositionMode.STATIC, null -> CssPosition.STATIC
        }
    }

    internal fun resolveEffectiveTransform(): CssTransform =
        effectiveMergedStyle().transform ?: CssTransform.IDENTITY

    private fun resolveBootstrapWidthFraction(w: BootstrapWidth?): Float? = when (w) {
        BootstrapWidth.W_25, BootstrapWidth.W_50, BootstrapWidth.W_75 -> w.fraction
        else -> null
    }

    private fun resolveBootstrapHeightFraction(h: BootstrapHeight?): Float? = when (h) {
        BootstrapHeight.H_25, BootstrapHeight.H_50, BootstrapHeight.H_75 -> h.fraction
        else -> null
    }

    private fun resolveBootstrapWidthFill(w: BootstrapWidth?): Boolean = when (w) {
        BootstrapWidth.W_100, BootstrapWidth.VW_100, BootstrapWidth.MIN_VW_100 -> true
        else -> false
    }

    private fun resolveBootstrapHeightFill(h: BootstrapHeight?): Boolean = when (h) {
        BootstrapHeight.H_100, BootstrapHeight.VH_100, BootstrapHeight.MIN_VH_100 -> true
        else -> false
    }

    protected open fun syncEffectiveFlexAndSpacing() {
        val effPadding = stylePadding ?: bootstrapPadding ?: EdgeInsets.ZERO
        if (this.padding != effPadding) {
            applyPaddingInternal(effPadding)
        }
        this.margin = styleMargin ?: bootstrapMargin ?: EdgeInsets.ZERO

        val eff = effectiveMergedStyle()
        val resolveCtx = UikitEnvironment.resolveContext()
        val flexView = resolveTargetFlexContainerView()
        if (flexView != null) {
            val isExplicitVertical = componentTagName == "genericui:vstack" ||
                componentClassPrefix == "vstack" ||
                hasClass("flex-column") ||
                hasClass("flex-column-reverse")
            val isFlexBoxOrRowContainer = componentTagName == "genericui:flexbox" ||
                componentClassPrefix == "d-flex" ||
                componentClassPrefix == "hstack" ||
                hasClass("flex-row") ||
                hasClass("flex-row-reverse") ||
                hasClass("d-flex") ||
                eff.display == CssDisplay.FLEX ||
                eff.display == CssDisplay.INLINE_FLEX ||
                displayMode == DisplayMode.FLEX ||
                displayMode == DisplayMode.INLINE_FLEX
            flexView.isFlexDisplay = isFlexBoxOrRowContainer ||
                isExplicitVertical ||
                eff.flexDirection != null ||
                flexDirection != null ||
                eff.justifyContent != null ||
                justifyContent != null ||
                eff.flexWrap != null ||
                flexWrap != null
            flexView.flexDirection = eff.flexDirection
                ?: flexDirection
                ?: when {
                    hasClass("flex-column-reverse") -> FlexDirection.COLUMN_REVERSE
                    isExplicitVertical -> FlexDirection.COLUMN
                    hasClass("flex-row-reverse") -> FlexDirection.ROW_REVERSE
                    isFlexBoxOrRowContainer -> FlexDirection.ROW
                    else -> FlexDirection.COLUMN
                }
            (eff.justifyContent ?: justifyContent)?.let { flexView.justifyContent = it }
            (eff.alignItems ?: alignItems)?.let { flexView.alignItems = it }
            (eff.flexWrap?.let { it != FlexWrap.NOWRAP } ?: flexWrap?.let { it != FlexWrap.NOWRAP })?.let {
                flexView.wrapLines = it
            }

            val baseGap = eff.gap?.resolvePx(resolveCtx)?.toDouble()
                ?: bootstrapGap?.let { UikitGeometryAndColorUtil.resolveSpacingPt(it) }
            val rGap = eff.rowGap?.resolvePx(resolveCtx)?.toDouble()
                ?: bootstrapRowGap?.let { UikitGeometryAndColorUtil.resolveSpacingPt(it) }
            val cGap = eff.columnGap?.resolvePx(resolveCtx)?.toDouble()
                ?: bootstrapColumnGap?.let { UikitGeometryAndColorUtil.resolveSpacingPt(it) }
            baseGap?.let { flexView.itemGapPt = it }
            flexView.rowGapPt = rGap
            flexView.columnGapPt = cGap
            invalidateUikitLayoutHierarchy(flexView)
        }
    }

    internal fun syncLayoutMetadataToUikit() {
        val eff = effectiveMergedStyle()
        val pos = resolveEffectiveCssPosition()
        val top = eff.top
        val right = eff.right
        val bottom = eff.bottom
        val left = eff.left
        val wLen = eff.width
        val hLen = eff.height
        val minW = eff.minWidth
        val maxW = eff.maxWidth ?: if (bootstrapWidth == BootstrapWidth.MW_100) CssLength.PERCENT_100 else null
        val minH = eff.minHeight
        val maxH = eff.maxHeight ?: if (bootstrapHeight == BootstrapHeight.MH_100) CssLength.PERCENT_100 else null
        val effFlexGrow = eff.flexGrow
            ?: bootstrapFlexGrow?.factor?.toFloat()
            ?: if (bootstrapFlexFill) 1f else 0f
        val effFlexShrink = eff.flexShrink
            ?: bootstrapFlexShrink?.factor?.toFloat()
            ?: 1f
        val effFlexBasis = eff.flexBasis
        val effAlignSelf = eff.alignSelf ?: alignSelf
        val effWFrac = resolveBootstrapWidthFraction(bootstrapWidth)
        val effHFrac = resolveBootstrapHeightFraction(bootstrapHeight)
        val viewportFillDefault = isViewportFillHostTagOrPrefix()
        val effFillW = resolveBootstrapWidthFill(bootstrapWidth) ||
            (viewportFillDefault && wLen == null && effWFrac == null)
        val effFillH = resolveBootstrapHeightFill(bootstrapHeight) ||
            (viewportFillDefault && hLen == null && effHFrac == null)
        val effWhiteSpaceNowrap = eff.whiteSpace == CssWhiteSpace.NOWRAP
        val z = eff.zIndex
            ?: attributesMap["z-index"]?.toIntOrNull()
            ?: attributesMap["zIndex"]?.toIntOrNull()
            ?: attributesMap["layerZIndex"]?.toIntOrNull()
            ?: 0
        val tf = resolveEffectiveTransform()
        (uiView as? UikitFlexContainerView)?.isLayeredHost =
            attributesMap["isLayeredHost"]?.equals("true", ignoreCase = true) == true ||
                attributesMap["data-stacking-mode"]?.equals("layered", ignoreCase = true) == true ||
                hasClass("gui-layered-container") ||
                componentTagName.contains("layered", ignoreCase = true) ||
                componentClassPrefix.contains("layered", ignoreCase = true)
        UikitViewLayoutRegistry.update(uiView) { prev ->
            UikitNodeLayoutMetadata(
                position = pos,
                top = top,
                right = right,
                bottom = bottom,
                left = left,
                width = wLen,
                height = hLen,
                minWidth = minW,
                maxWidth = maxW,
                minHeight = minH,
                maxHeight = maxH,
                flexGrow = effFlexGrow,
                flexShrink = effFlexShrink,
                flexBasis = effFlexBasis,
                alignSelf = effAlignSelf,
                fillMaxWidth = effFillW,
                fillMaxHeight = effFillH,
                widthFraction = effWFrac,
                heightFraction = effHFrac,
                preferredHeightPt = prev.preferredHeightPt,
                whiteSpaceNowrap = effWhiteSpaceNowrap,
                margin = margin,
                zIndex = z,
                transform = tf,
                pointerEventsNone = pointerEventsNoneState,
                explicitPointerEventsAuto = explicitPointerEventsAutoState,
                styleEngineMode = resolveExplicitStyleEngineMode(),
                inheritedGlassOverlayTopPt = prev.inheritedGlassOverlayTopPt,
                inheritedGlassOverlayBottomPt = prev.inheritedGlassOverlayBottomPt,
                inheritedGlassOverlayLeftPt = prev.inheritedGlassOverlayLeftPt,
                inheritedGlassOverlayRightPt = prev.inheritedGlassOverlayRightPt,
                autoGlassContentInsetTopPt = prev.autoGlassContentInsetTopPt,
                autoGlassContentInsetBottomPt = prev.autoGlassContentInsetBottomPt,
                autoGlassContentInsetLeftPt = prev.autoGlassContentInsetLeftPt,
                autoGlassContentInsetRightPt = prev.autoGlassContentInsetRightPt
            )
        }
        uiView.layer.zPosition = z.toDouble()
        if (activeAnimators["transform"] == null) {
            val dims = uiView.bounds.useContents { size.width to size.height }
            uiView.transform = UikitViewLayoutRegistry.buildCgAffineTransform(tf, dims.first, dims.second)
        }
        invalidateUikitLayoutHierarchy(uiView)
    }

    override fun applyComputedStyle(style: ComputedStyle) {
        rawLayoutComputedStyle = style
        applyResolvedComputedStyleInternal()
    }

    override fun applyComponentStyle(style: ComponentStyle) {
        rawLayoutComponentStyle = style
        rawInlineComputedStyle = style.toComputedStyle().resolveForState(
            hovered = hovered,
            focused = focused,
            active = activePressed,
            enabled = isEnabled()
        )
        applyResolvedComputedStyleInternal()
    }

    private fun applyResolvedComputedStyleInternal() {
        val merged = effectiveMergedStyle()
        val filtered = merged.copyFilteredForSystemComponent(
            allowTypography = allowsTypographyStyleOverrides,
            allowAestheticSkin = allowsAestheticStyleSkinning
        )
        syncEffectiveHiddenState()
        val resolveCtx = UikitEnvironment.resolveContext()
        if (merged.margin != null ||
            merged.marginTop != null ||
            merged.marginRight != null ||
            merged.marginBottom != null ||
            merged.marginLeft != null
        ) {
            val base = merged.margin?.toEdgeInsets(
                referenceWidthPx = resolveCtx.referenceBasisPx ?: 0f,
                referenceHeightPx = resolveCtx.referenceBasisPx ?: 0f,
                rootFontSizePx = resolveCtx.rootFontSizePx
            ) ?: EdgeInsets(0, 0, 0, 0)
            styleMargin = EdgeInsets(
                top = merged.marginTop?.resolvePx(resolveCtx)?.roundToInt() ?: base.top,
                right = merged.marginRight?.resolvePx(resolveCtx)?.roundToInt() ?: base.right,
                bottom = merged.marginBottom?.resolvePx(resolveCtx)?.roundToInt() ?: base.bottom,
                left = merged.marginLeft?.resolvePx(resolveCtx)?.roundToInt() ?: base.left
            )
        } else {
            styleMargin = null
        }
        if (merged.padding != null ||
            merged.paddingTop != null ||
            merged.paddingRight != null ||
            merged.paddingBottom != null ||
            merged.paddingLeft != null
        ) {
            val base = merged.padding?.toEdgeInsets(
                referenceWidthPx = resolveCtx.referenceBasisPx ?: 0f,
                referenceHeightPx = resolveCtx.referenceBasisPx ?: 0f,
                rootFontSizePx = resolveCtx.rootFontSizePx
            ) ?: EdgeInsets(0, 0, 0, 0)
            stylePadding = EdgeInsets(
                top = merged.paddingTop?.resolvePx(resolveCtx)?.roundToInt() ?: base.top,
                right = merged.paddingRight?.resolvePx(resolveCtx)?.roundToInt() ?: base.right,
                bottom = merged.paddingBottom?.resolvePx(resolveCtx)?.roundToInt() ?: base.bottom,
                left = merged.paddingLeft?.resolvePx(resolveCtx)?.roundToInt() ?: base.left
            )
        } else {
            stylePadding = null
        }
        if (merged.overflowX != null || merged.overflowY != null || merged.overflow != null) {
            val (effX, effY) = merged.resolveEffectiveOverflowAxes(overflowBehavior ?: OverflowBehavior.VISIBLE)
            val inlineOverflow = rawInlineComputedStyle?.let {
                it.overflow != null || it.overflowX != null || it.overflowY != null
            } ?: (rawLayoutComponentStyle?.let {
                it.overflow != null || it.overflowX != null || it.overflowY != null
            } ?: false)
            val explicitClassOverflow = classTokens.contains("overflow-hidden") ||
                classTokens.contains("overflow-auto") ||
                classTokens.contains("overflow-scroll") ||
                classTokens.contains("overflow-visible")
            val isImplicitSheetHidden = !inlineOverflow &&
                !hasBootstrapOverflow &&
                !explicitClassOverflow &&
                effX == OverflowBehavior.HIDDEN &&
                effY == OverflowBehavior.HIDDEN &&
                this is IosBaseContainerNativeImpl &&
                this !is IosScrollViewImpl
            applyOverflowAxesInternal(effX, effY, isImplicitDefault = isImplicitSheetHidden)
        }
        syncEffectiveFlexAndSpacing()
        syncUserInteractionEnabled()
        syncLayoutMetadataToUikit()
        if (allowsAestheticStyleSkinning) {
            applyOpacityInternal(filtered.opacity)
            val pendingBg = activeBackgroundColorTransitionTarget
            if (filtered.backgroundColor != null) {
                val bg = filtered.backgroundColor!!
                if (pendingBg == null || bg != pendingBg) {
                    if (pendingBg != null) {
                        cancelNativeAnimator("background-color")
                    }
                    captureNativeAestheticBaselineIfNeeded()
                    uiView.backgroundColor = bg.toUiColor()
                }
            }
            if (filtered.borderColor != null) {
                captureNativeAestheticBaselineIfNeeded()
                uiView.layer.borderColor = filtered.borderColor!!.toCgColor()
            } else if (filtered.borderWidth == null && filtered.borderTopWidth == null) {
                uiView.layer.borderColor = null
            }
            val uniformBorderW = (filtered.borderWidth?.top ?: filtered.borderTopWidth)?.resolvePx(resolveCtx)
            if (uniformBorderW != null) {
                captureNativeAestheticBaselineIfNeeded()
                uiView.layer.borderWidth = uniformBorderW.toDouble()
            } else if (filtered.borderColor == null) {
                uiView.layer.borderWidth = 0.0
            }
            filtered.borderRadius?.topLeft?.resolvePx(resolveCtx)?.let { radiusPt ->
                captureNativeAestheticBaselineIfNeeded()
                uiView.layer.cornerRadius = radiusPt.toDouble()
                if (radiusPt > 0f) {
                    uiView.clipsToBounds = true
                }
            }
            filtered.backgroundImage?.gradient?.let {
                captureNativeAestheticBaselineIfNeeded()
                applyBackgroundGradientInternal(it)
            }
            filtered.cursor?.let { applyCustomCursorInternal(it) }
            filtered.boxShadow?.shadows?.firstOrNull()?.let { shadow ->
                captureNativeAestheticBaselineIfNeeded()
                uiView.layer.shadowColor = shadow.color.toCgColor()
                uiView.layer.shadowOpacity = 0.25f
                uiView.layer.shadowRadius = (shadow.blurRadius.resolvePx(resolveCtx) ?: 0f).toDouble()
                uiView.layer.shadowOffset = CGSizeMake(
                    (shadow.offsetX.resolvePx(resolveCtx) ?: 0f).toDouble(),
                    (shadow.offsetY.resolvePx(resolveCtx) ?: 0f).toDouble()
                )
            }
        } else if (hasAppliedCustomAestheticStyling) {
            resetCustomStylingForNativeEngine()
        }
        applyTypographyFromStyle(filtered)
    }

    protected open fun applyTypographyFromStyle(style: ComputedStyle) {}

    override fun applyComponentBootstrap(bootstrap: ComponentBootstrap) {
        bootstrapPointerEvents = bootstrap.getPointerEvents()
        bootstrapWidth = bootstrap.getWidth()
        bootstrapHeight = bootstrap.getHeight()
        bootstrapFlexGrow = bootstrap.getFlexGrow()
        bootstrapFlexShrink = bootstrap.getFlexShrink()
        bootstrapFlexFill = bootstrap.isFlexFill()
        bootstrapGap = bootstrap.getGap()
        bootstrapRowGap = bootstrap.getRowGap()
        bootstrapColumnGap = bootstrap.getColumnGap()

        marginAll = bootstrap.getMargin()
        val hasMargin = bootstrap.getMargin() != null ||
            bootstrap.getMarginX() != null ||
            bootstrap.getMarginY() != null ||
            bootstrap.getMarginTop() != null ||
            bootstrap.getMarginBottom() != null ||
            bootstrap.getMarginStart() != null ||
            bootstrap.getMarginEnd() != null
        bootstrapMargin = if (hasMargin) {
            val mAll = UikitGeometryAndColorUtil.resolveSpacingPt(bootstrap.getMargin()).toInt()
            val mX = bootstrap.getMarginX()?.let { UikitGeometryAndColorUtil.resolveSpacingPt(it).toInt() } ?: mAll
            val mY = bootstrap.getMarginY()?.let { UikitGeometryAndColorUtil.resolveSpacingPt(it).toInt() } ?: mAll
            EdgeInsets(
                top = bootstrap.getMarginTop()?.let { UikitGeometryAndColorUtil.resolveSpacingPt(it).toInt() } ?: mY,
                right = bootstrap.getMarginEnd()?.let { UikitGeometryAndColorUtil.resolveSpacingPt(it).toInt() } ?: mX,
                bottom = bootstrap.getMarginBottom()?.let { UikitGeometryAndColorUtil.resolveSpacingPt(it).toInt() } ?: mY,
                left = bootstrap.getMarginStart()?.let { UikitGeometryAndColorUtil.resolveSpacingPt(it).toInt() } ?: mX
            )
        } else {
            null
        }

        paddingAll = bootstrap.getPadding()
        val hasPadding = bootstrap.getPadding() != null ||
            bootstrap.getPaddingX() != null ||
            bootstrap.getPaddingY() != null ||
            bootstrap.getPaddingTop() != null ||
            bootstrap.getPaddingBottom() != null ||
            bootstrap.getPaddingStart() != null ||
            bootstrap.getPaddingEnd() != null
        bootstrapPadding = if (hasPadding) {
            val pAll = UikitGeometryAndColorUtil.resolveSpacingPt(bootstrap.getPadding()).toInt()
            val pX = bootstrap.getPaddingX()?.let { UikitGeometryAndColorUtil.resolveSpacingPt(it).toInt() } ?: pAll
            val pY = bootstrap.getPaddingY()?.let { UikitGeometryAndColorUtil.resolveSpacingPt(it).toInt() } ?: pAll
            EdgeInsets(
                top = bootstrap.getPaddingTop()?.let { UikitGeometryAndColorUtil.resolveSpacingPt(it).toInt() } ?: pY,
                right = bootstrap.getPaddingEnd()?.let { UikitGeometryAndColorUtil.resolveSpacingPt(it).toInt() } ?: pX,
                bottom = bootstrap.getPaddingBottom()?.let { UikitGeometryAndColorUtil.resolveSpacingPt(it).toInt() } ?: pY,
                left = bootstrap.getPaddingStart()?.let { UikitGeometryAndColorUtil.resolveSpacingPt(it).toInt() } ?: pX
            )
        } else {
            null
        }

        isApplyingBootstrapBatch = true
        try {
            applyTypeInternal(bootstrap.getType())
            applyOutlineInternal(bootstrap.isOutline())
            applySizeInternal(bootstrap.getSize())
            applyBackgroundTypeInternal(bootstrap.getBackgroundType())
            applyTextColorTypeInternal(bootstrap.getTextColorType())
            applyBorderTypeInternal(bootstrap.getBorderType())
            applyTextAlignmentInternal(bootstrap.getTextAlignment())
            applyFontWeightInternal(bootstrap.getFontWeight())
            applyTextTransformInternal(bootstrap.getTextTransform())
            applyTextOverflowInternal(bootstrap.getTextOverflow())
            applyBorderRadiusInternal(bootstrap.getBorderRadius())
            applyShadowInternal(bootstrap.getShadow())
            displayMode = bootstrap.getDisplay()
            flexDirection = bootstrap.getFlexDirection()
            flexWrap = bootstrap.getFlexWrap()
            justifyContent = bootstrap.getJustifyContent()
            alignItems = bootstrap.getAlignItems()
            alignSelf = bootstrap.getAlignSelf()
            hasBootstrapOverflow = bootstrap.getOverflow() != null
            if (hasBootstrapOverflow) {
                applyOverflowInternal(bootstrap.getOverflow())
            } else {
                overflowBehavior = null
            }
            positionMode = bootstrap.getPosition()

            syncEffectiveHiddenState()
            syncEffectiveFlexAndSpacing()
            syncUserInteractionEnabled()
            syncLayoutMetadataToUikit()
        } finally {
            isApplyingBootstrapBatch = false
        }
        onBootstrapAppearanceChanged()
        onGlassSurfaceAppearanceChanged()
    }

    internal fun applyCustomCursorInternal(cursor: CssCursorValue?) {
        customCursor = cursor
        if (pointerDelegate == null) {
            val del = UikitPointerInteractionDelegate(uiView, cursor)
            val interaction = UIPointerInteraction(delegate = del).takeIf { (it as Any?) != null }
            if (interaction != null) {
                uiView.addInteraction(interaction)
                pointerInteraction = interaction
            }
            pointerDelegate = del
        } else {
            pointerDelegate?.cursorValue = cursor
            pointerInteraction?.invalidate()
        }
    }

    protected open fun applyBackgroundGradientInternal(gradient: Gradient?) {
        backgroundGradient = gradient
    }

    protected fun getBackgroundGradientInternal(): Gradient? = backgroundGradient

    override fun setHoveredState(hovered: Boolean) {
        this.hovered = hovered
    }

    override fun isHoveredState(): Boolean = hovered

    private var isSyncingFirstResponder: Boolean = false

    override fun setFocusedState(focused: Boolean) {
        val coerced = if (!enabledState || !focusableState) false else focused
        this.focused = coerced
        if (isSyncingFirstResponder) return
        val target = resolveFocusTargetUiView()
        isSyncingFirstResponder = true
        try {
            if (coerced) {
                if (!target.isFirstResponder) {
                    target.becomeFirstResponder()
                }
            } else if (target.isFirstResponder) {
                target.resignFirstResponder()
            }
        } finally {
            isSyncingFirstResponder = false
        }
    }

    override fun isFocusedState(): Boolean = if (!enabledState || !focusableState) false else focused

    override fun setActivePressedState(active: Boolean) {
        this.activePressed = active
    }

    override fun isActivePressedState(): Boolean = activePressed

    override fun supportsNativeTransitions(): Boolean = true

    override fun configureNativeTransitions(specs: List<CssTransitionSpec>) {
        configuredTransitions = specs
    }

    override fun runNativeTransition(
        property: String,
        fromValue: String?,
        toValue: String,
        spec: CssTransitionSpec,
        onComplete: () -> Unit
    ): Boolean {
        if (isDisposed || (nativeWidget.uiView as Any?) == null) {
            return false
        }
        val rawProp = property.trim().lowercase()
        val canonicalKey = when (rawProp) {
            "opacity", "alpha" -> "opacity"
            "transform", "scale" -> "transform"
            "left", "top", "width", "height" -> rawProp
            "background-color" -> "background-color"
            else -> return false
        }

        val viewWidthPt = uiView.bounds.useContents { size.width }.roundToInt()
        val viewHeightPt = uiView.bounds.useContents { size.height }.roundToInt()

        var targetAlpha: Double? = null
        var fromAlpha: Double? = null
        var targetTransform: CValue<CGAffineTransform>? = null
        var fromTransform: CValue<CGAffineTransform>? = null
        var targetFrameScalar: Double? = null
        var fromFrameScalar: Double? = null
        var targetBgColor: RgbaColor? = null
        var fromBgColor: RgbaColor? = null

        when (canonicalKey) {
            "opacity" -> {
                targetAlpha = toValue.trim().toDoubleOrNull()?.coerceIn(0.0, 1.0) ?: return false
                fromAlpha = fromValue?.trim()?.toDoubleOrNull()?.coerceIn(0.0, 1.0)
            }
            "transform" -> {
                val isScaleOnly = rawProp == "scale"
                targetTransform = buildCgAffineTransform(toValue, isScaleOnly, viewWidthPt, viewHeightPt) ?: return false
                fromTransform = fromValue?.let { buildCgAffineTransform(it, isScaleOnly, viewWidthPt, viewHeightPt) }
            }
            "left", "top", "width", "height" -> {
                targetFrameScalar = parseCssPx(toValue) ?: return false
                fromFrameScalar = fromValue?.let { parseCssPx(it) }
            }
            "background-color" -> {
                if (!allowsAestheticStyleSkinning || backgroundGradient != null) return false
                targetBgColor = RgbaColor.fromCss(toValue) ?: return false
                fromBgColor = fromValue?.let { RgbaColor.fromCss(it) }
            }
        }

        var completionFired = false
        val fireCompletionOnce: () -> Unit = {
            if (!completionFired) {
                completionFired = true
                dispatchCompletionOnLogicThread(onComplete)
            }
        }

        if (canonicalKey == "opacity" && targetAlpha != null) {
            activeOpacityTransitionFrom = (fromAlpha ?: uiView.alpha).toFloat().coerceIn(0f, 1f)
            activeOpacityTransitionTarget = targetAlpha.toFloat()
        } else if (canonicalKey == "background-color" && targetBgColor != null) {
            activeBackgroundColorTransitionTarget = targetBgColor
        }

        val durationMs = spec.durationMs.toDouble().coerceAtLeast(0.0)
        val delayMs = spec.delayMs.toDouble().coerceAtLeast(0.0)

        runOnMainThread {
            if (isDisposed) {
                if (canonicalKey == "opacity") {
                    activeOpacityTransitionTarget = null
                    activeOpacityTransitionFrom = null
                }
                if (canonicalKey == "background-color") activeBackgroundColorTransitionTarget = null
                fireCompletionOnce()
                return@runOnMainThread
            }

            val hadActiveForProp = activeAnimators.containsKey(canonicalKey)
            if (hadActiveForProp) {
                val prevTargetOpacity = activeOpacityTransitionTarget
                val prevFromOpacity = activeOpacityTransitionFrom
                val prevTargetBg = activeBackgroundColorTransitionTarget
                cancelNativeAnimator(canonicalKey)
                if (canonicalKey == "opacity") {
                    activeOpacityTransitionTarget = prevTargetOpacity
                    activeOpacityTransitionFrom = prevFromOpacity
                }
                if (canonicalKey == "background-color") activeBackgroundColorTransitionTarget = prevTargetBg
            }

            val applyTargetValues: () -> Unit = {
                when (canonicalKey) {
                    "opacity" -> targetAlpha?.let { uiView.alpha = it }
                    "transform" -> targetTransform?.let { uiView.setTransform(it) }
                    "left" -> targetFrameScalar?.let { xPt ->
                        uiView.frame.useContents {
                            uiView.setFrame(CGRectMake(xPt, origin.y, size.width, size.height))
                        }
                    }
                    "top" -> targetFrameScalar?.let { yPt ->
                        uiView.frame.useContents {
                            uiView.setFrame(CGRectMake(origin.x, yPt, size.width, size.height))
                        }
                    }
                    "width" -> targetFrameScalar?.let { wPt ->
                        uiView.frame.useContents {
                            uiView.setFrame(CGRectMake(origin.x, origin.y, wPt.coerceAtLeast(0.0), size.height))
                        }
                    }
                    "height" -> targetFrameScalar?.let { hPt ->
                        uiView.frame.useContents {
                            uiView.setFrame(CGRectMake(origin.x, origin.y, size.width, hPt.coerceAtLeast(0.0)))
                        }
                    }
                    "background-color" -> targetBgColor?.let { uiView.backgroundColor = it.toUiColor() }
                }
            }

            if (durationMs <= 0.0 && delayMs <= 0.0) {
                applyTargetValues()
                if (canonicalKey == "opacity") {
                    activeOpacityTransitionTarget = null
                    activeOpacityTransitionFrom = null
                }
                if (canonicalKey == "background-color") activeBackgroundColorTransitionTarget = null
                fireCompletionOnce()
                return@runOnMainThread
            }

            if (!hadActiveForProp) {
                when (canonicalKey) {
                    "opacity" -> fromAlpha?.let { uiView.alpha = it }
                    "transform" -> fromTransform?.let { uiView.setTransform(it) }
                    "left" -> fromFrameScalar?.let { xPt ->
                        uiView.frame.useContents {
                            uiView.setFrame(CGRectMake(xPt, origin.y, size.width, size.height))
                        }
                    }
                    "top" -> fromFrameScalar?.let { yPt ->
                        uiView.frame.useContents {
                            uiView.setFrame(CGRectMake(origin.x, yPt, size.width, size.height))
                        }
                    }
                    "width" -> fromFrameScalar?.let { wPt ->
                        uiView.frame.useContents {
                            uiView.setFrame(CGRectMake(origin.x, origin.y, wPt.coerceAtLeast(0.0), size.height))
                        }
                    }
                    "height" -> fromFrameScalar?.let { hPt ->
                        uiView.frame.useContents {
                            uiView.setFrame(CGRectMake(origin.x, origin.y, size.width, hPt.coerceAtLeast(0.0)))
                        }
                    }
                    "background-color" -> fromBgColor?.let { uiView.backgroundColor = it.toUiColor() }
                }
            }

            try {
                val timingParams = createCubicTimingParameters(spec.timingFunction)
                val animator = UIViewPropertyAnimator(
                    duration = (durationMs / 1000.0).coerceAtLeast(0.001),
                    timingParameters = timingParams
                )
                activeAnimators[canonicalKey] = animator
                activeAnimatorCompletions[canonicalKey] = fireCompletionOnce
                animator.addAnimations {
                    applyTargetValues()
                }
                animator.addCompletion { _ ->
                    if (sameObjCObject(activeAnimators[canonicalKey], animator)) {
                        activeAnimators.remove(canonicalKey)
                        activeAnimatorCompletions.remove(canonicalKey)
                        if (canonicalKey == "opacity") {
                            activeOpacityTransitionTarget = null
                            activeOpacityTransitionFrom = null
                        } else if (canonicalKey == "background-color") {
                            activeBackgroundColorTransitionTarget = null
                        }
                    }
                    fireCompletionOnce()
                }
                val delaySec = delayMs / 1000.0
                if (delaySec > 0.0) {
                    animator.startAnimationAfterDelay(delaySec)
                } else {
                    animator.startAnimation()
                }
            } catch (_: Throwable) {
                if (canonicalKey == "opacity") {
                    activeOpacityTransitionTarget = null
                    activeOpacityTransitionFrom = null
                }
                if (canonicalKey == "background-color") activeBackgroundColorTransitionTarget = null
                activeAnimators.remove(canonicalKey)
                activeAnimatorCompletions.remove(canonicalKey)
                applyTargetValues()
                fireCompletionOnce()
            }
        }
        return true
    }

    private fun createCubicTimingParameters(tf: CssTimingFunction): UICubicTimingParameters {
        if (tf.isLinear) {
            return UICubicTimingParameters(animationCurve = UIViewAnimationCurve.UIViewAnimationCurveLinear)
        }
        return UICubicTimingParameters(
            controlPoint1 = CGPointMake(tf.x1.toDouble().coerceIn(0.0, 1.0), tf.y1.toDouble()),
            controlPoint2 = CGPointMake(tf.x2.toDouble().coerceIn(0.0, 1.0), tf.y2.toDouble())
        )
    }

    private fun buildCgAffineTransform(
        raw: String,
        isScaleOnly: Boolean,
        widthPt: Int,
        heightPt: Int
    ): CValue<CGAffineTransform>? {
        val trimmed = raw.trim()
        if (isScaleOnly) {
            val s = trimmed.toDoubleOrNull() ?: return null
            return CGAffineTransformMakeScale(s, s)
        }
        val cleaned = trimmed.replace("!important", "", ignoreCase = true).trim()
        if (cleaned.isEmpty() || cleaned.equals("none", ignoreCase = true)) {
            return CGAffineTransformMakeTranslation(0.0, 0.0)
        }
        if (!isSupportedCssTransformExpression(cleaned)) return null
        val tf = CssTransform.parse(cleaned) ?: return null
        val ctx = UikitEnvironment.resolveContext(referenceBasisPx = widthPt.toFloat())
        val (dx, dy) = tf.resolveTranslationPx(widthPt, heightPt, ctx)
        val (sx, sy) = tf.resolveScale()
        val rotateDeg = tf.operations.filterIsInstance<CssTransformOp.Rotate>().sumOf { (it.angle.resolveDegrees() ?: 0f).toDouble() }
        var result = CGAffineTransformMakeTranslation(dx.toDouble(), dy.toDouble())
        if (rotateDeg != 0.0) {
            result = CGAffineTransformRotate(result, rotateDeg * PI / 180.0)
        }
        if (sx != 1f || sy != 1f) {
            result = CGAffineTransformScale(result, sx.toDouble(), sy.toDouble())
        }
        return result
    }

    private fun isSupportedCssTransformExpression(cleaned: String): Boolean {
        val matches = TRANSFORM_FN_REGEX.findAll(cleaned).toList()
        if (matches.isEmpty()) return false
        for (m in matches) {
            if (m.groupValues[1].lowercase() !in SUPPORTED_TRANSFORM_FUNCTIONS) return false
        }
        return cleaned.replace(TRANSFORM_FN_REGEX, "").trim().isEmpty()
    }

    private fun parseCssPx(raw: String): Double? {
        val cleaned = raw.replace("!important", "", ignoreCase = true).trim().lowercase()
        if (cleaned.isEmpty() || cleaned.endsWith("%") || cleaned == "auto" || cleaned == "none") return null
        val numPart = when {
            cleaned.endsWith("px") -> cleaned.removeSuffix("px").trim()
            cleaned.endsWith("pt") -> cleaned.removeSuffix("pt").trim()
            else -> cleaned
        }
        return numPart.toDoubleOrNull()?.takeIf { it.isFinite() }
    }

    private fun cancelNativeAnimator(canonicalKey: String) {
        val prevAnimator = activeAnimators.remove(canonicalKey)
        val prevCompletion = activeAnimatorCompletions.remove(canonicalKey)
        if (canonicalKey == "opacity") {
            activeOpacityTransitionTarget = null
            activeOpacityTransitionFrom = null
        } else if (canonicalKey == "background-color") {
            activeBackgroundColorTransitionTarget = null
        }
        try {
            prevAnimator?.stopAnimation(true)
        } catch (err: Throwable) {
            println("[GenericUI:iOS] Failed stopping animator for '$canonicalKey': ${err.message ?: err}")
        }
        prevCompletion?.invoke()
    }

    private fun runOnMainThread(block: () -> Unit) {
        if (NSThread.isMainThread) {
            block()
        } else {
            dispatch_async(dispatch_get_main_queue()) {
                block()
            }
        }
    }

    private fun dispatchCompletionOnLogicThread(onComplete: () -> Unit) {
        if (GenericUiThreading.isSplitThreadingEnabled && !GenericUiThreading.isOnLogicThread()) {
            GenericUiThreading.runOnLogic(onComplete)
        } else {
            onComplete()
        }
    }

    override fun scheduleDelayed(delayMs: Int, action: () -> Unit): Boolean {
        val ns = delayMs.coerceAtLeast(0).toLong() * NSEC_PER_MSEC.toLong()
        dispatch_after(dispatch_time(0uL, ns), dispatch_get_main_queue()) {
            if (!isDisposed) action()
        }
        return true
    }

    override fun setOnBeforeTargetFramePresent(listener: ((frameSwapCount: Long, timestampMs: Double?) -> Unit)?) {
        onBeforeFrameListener = listener
    }

    override fun setOnClick(listener: (() -> Unit)?) {
        onClickListener = listener
        actionTarget.onClick = if (listener != null) ({ dispatchClick() }) else null
        if (uiView !is UIControl) {
            if (listener != null && tapRecognizer == null) {
                val tap = UITapGestureRecognizer(target = actionTarget, action = UikitControlActionTarget.SEL_SINGLE_TAP)
                tap.numberOfTapsRequired = 1uL
                uiView.addGestureRecognizer(tap)
                tapRecognizer = tap
            } else if (listener == null && tapRecognizer != null) {
                uiView.removeGestureRecognizer(tapRecognizer!!)
                tapRecognizer = null
            }
            syncUserInteractionEnabled()
        } else {
            if (shouldBubblePrimaryActionFallback()) {
                actionTarget.onPrimaryAction = if (listener != null) ({ dispatchClick() }) else null
            }
            syncUserInteractionEnabled()
        }
    }

    override fun setOnDoubleClick(listener: (() -> Unit)?) {
        onDoubleClickListener = listener
        actionTarget.onDoubleClick = if (listener != null) ({ dispatchDoubleClick() }) else null
        if (listener != null && doubleTapRecognizer == null) {
            val tap = UITapGestureRecognizer(target = actionTarget, action = UikitControlActionTarget.SEL_DOUBLE_TAP)
            tap.numberOfTapsRequired = 2uL
            uiView.addGestureRecognizer(tap)
            doubleTapRecognizer = tap
        }
    }

    override fun setOnContextMenu(listener: ((PointerEvent) -> Unit)?) {
        onContextMenuListener = listener
        actionTarget.onContextMenu = if (listener != null) ({ ev -> dispatchContextMenu(ev) }) else null
        if (listener != null && longPressRecognizer == null) {
            val press = UILongPressGestureRecognizer(target = actionTarget, action = UikitControlActionTarget.SEL_LONG_PRESS)
            uiView.addGestureRecognizer(press)
            longPressRecognizer = press
        }
    }

    override fun setOnPointerDown(listener: ((PointerEvent) -> Unit)?) {
        onPointerDownListener = listener
    }

    override fun setOnPointerMove(listener: ((PointerEvent) -> Unit)?) {
        onPointerMoveListener = listener
        actionTarget.onPointerMove = if (listener != null) ({ ev -> dispatchPointerMove(ev) }) else null
        ensureHoverRecognizerIfNeeded()
    }

    override fun setOnPointerUp(listener: ((PointerEvent) -> Unit)?) {
        onPointerUpListener = listener
    }

    override fun setOnPointerEnter(listener: ((PointerEvent) -> Unit)?) {
        onPointerEnterListener = listener
        actionTarget.onPointerEnter = if (listener != null) ({ ev -> dispatchPointerEnter(ev) }) else null
        ensureHoverRecognizerIfNeeded()
    }

    override fun setOnPointerLeave(listener: ((PointerEvent) -> Unit)?) {
        onPointerLeaveListener = listener
        actionTarget.onPointerLeave = if (listener != null) ({ ev -> dispatchPointerLeave(ev) }) else null
        ensureHoverRecognizerIfNeeded()
    }

    override fun setOnWheel(listener: ((WheelEvent) -> Unit)?) {
        onWheelListener = listener
    }

    override fun setOnKeyDown(listener: ((KeyEvent) -> Unit)?) {
        onKeyDownListener = listener
    }

    override fun setOnKeyUp(listener: ((KeyEvent) -> Unit)?) {
        onKeyUpListener = listener
    }

    fun dispatchPointerDown(event: PointerEvent = PointerEvent()): Boolean {
        if (!canReceivePointerEvents()) return event.isPropagationStopped
        if (PopupMouseCaptureManager.interceptPointerDown(event.x, event.y, this)) {
            return event.isPropagationStopped
        }
        return bubblePointerEvent(event) { cur, localEvent ->
            if (cur.canReceivePointerEvents()) {
                cur.onPointerDownListener?.invoke(localEvent)
            }
        }
    }

    fun dispatchPointerMove(event: PointerEvent = PointerEvent()): Boolean {
        if (!canReceivePointerEvents()) return event.isPropagationStopped
        return bubblePointerEvent(event) { cur, localEvent ->
            if (cur.canReceivePointerEvents()) {
                cur.onPointerMoveListener?.invoke(localEvent)
            }
        }
    }

    fun dispatchPointerUp(event: PointerEvent = PointerEvent()): Boolean {
        if (!canReceivePointerEvents()) return event.isPropagationStopped
        if (PopupMouseCaptureManager.interceptPointerUp(event.x, event.y, this)) {
            return event.isPropagationStopped
        }
        return bubblePointerEvent(event) { cur, localEvent ->
            if (cur.canReceivePointerEvents()) {
                cur.onPointerUpListener?.invoke(localEvent)
            }
        }
    }

    fun dispatchClick() {
        if (!canReceivePointerEvents()) return
        if (PopupMouseCaptureManager.interceptClick(Float.NaN, Float.NaN, this)) return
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

    fun dispatchContextMenu(event: PointerEvent = PointerEvent()): Boolean {
        if (!canReceivePointerEvents()) return event.isPropagationStopped
        return bubblePointerEvent(event) { cur, localEvent ->
            if (cur.canReceivePointerEvents()) {
                cur.onContextMenuListener?.invoke(localEvent)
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

    internal fun shouldBubblePrimaryActionFallback(): Boolean =
        this !is IosCheckboxImpl && this !is IosTabImpl && this !is IosDropdownImpl

    internal fun controlActionTarget(): UikitControlActionTarget = actionTarget

    private fun canReceivePointerEvents(): Boolean =
        enabledState && !isDisposed && !pointerEventsNoneState

    private fun canReceiveKeyEvents(): Boolean =
        enabledState && !isDisposed

    private fun resolveParentWithOffset(): Pair<IosBaseNativeImpl, Pair<Float, Float>>? {
        var dx = 0f
        var dy = 0f
        var curView: UIView? = uiView
        while (curView != null) {
            curView.frame.useContents {
                dx += origin.x.toFloat()
                dy += origin.y.toFloat()
            }
            val superView = curView.superview ?: return null
            val parentImpl = resolveImplForView(superView)
            if (parentImpl != null) {
                return parentImpl to (dx to dy)
            }
            curView = superView
        }
        return null
    }

    private inline fun bubblePointerEvent(
        event: PointerEvent,
        crossinline invoke: (IosBaseNativeImpl, PointerEvent) -> Unit
    ): Boolean = bubbleLocalCoordinateEvent(
        event = event,
        isStopped = { it.isPropagationStopped },
        markStopped = { it.stopPropagation() },
        translate = { ev, dx, dy -> ev.copy(x = ev.x + dx, y = ev.y + dy) },
        invoke = invoke
    )

    private data class IosBubbleNode(
        val impl: IosBaseNativeImpl,
        val dx: Float,
        val dy: Float
    )

    private fun snapshotBubbleChain(): List<IosBubbleNode> {
        val list = ArrayList<IosBubbleNode>(4)
        var dx = 0f
        var dy = 0f
        var cur: IosBaseNativeImpl? = this
        while (cur != null) {
            list.add(IosBubbleNode(cur, dx, dy))
            val next = cur.resolveParentWithOffset() ?: break
            dx += next.second.first
            dy += next.second.second
            cur = next.first
        }
        return list
    }

    private inline fun runOnLogicThread(crossinline block: () -> Unit) {
        if (GenericUiThreading.isOnLogicThread()) {
            block()
        } else {
            GenericUiThreading.runOnLogic { block() }
        }
    }

    private inline fun <E> bubbleLocalCoordinateEvent(
        event: E,
        crossinline isStopped: (E) -> Boolean,
        crossinline markStopped: (E) -> Unit,
        crossinline translate: (E, Float, Float) -> E,
        crossinline invoke: (IosBaseNativeImpl, E) -> Unit
    ): Boolean {
        if (isStopped(event)) return true
        val nodes = snapshotBubbleChain()
        if (nodes.isEmpty()) return isStopped(event)
        runOnLogicThread {
            for (i in 0 until nodes.size) {
                val node = nodes[i]
                val localEvent = if (i == 0 || (node.dx == 0f && node.dy == 0f)) {
                    event
                } else {
                    translate(event, node.dx, node.dy)
                }
                invoke(node.impl, localEvent)
                if (isStopped(localEvent) || isStopped(event)) {
                    markStopped(event)
                    break
                }
            }
        }
        return isStopped(event)
    }

    private inline fun bubbleKeyEvent(
        event: KeyEvent,
        crossinline invoke: (IosBaseNativeImpl, KeyEvent) -> Unit
    ): Boolean {
        if (event.isPropagationStopped) return true
        val nodes = snapshotBubbleChain()
        if (nodes.isEmpty()) return event.isPropagationStopped
        runOnLogicThread {
            for (node in nodes) {
                invoke(node.impl, event)
                if (event.isPropagationStopped) break
            }
        }
        return event.isPropagationStopped
    }

    private inline fun bubbleSimple(
        crossinline invoke: (IosBaseNativeImpl) -> Unit
    ) {
        val nodes = snapshotBubbleChain()
        if (nodes.isEmpty()) return
        runOnLogicThread {
            for (node in nodes) {
                invoke(node.impl)
            }
        }
    }

    private fun ensureHoverRecognizerIfNeeded() {
        if (hoverRecognizer == null) {
            val hover = UIHoverGestureRecognizer(target = actionTarget, action = UikitControlActionTarget.SEL_HOVER)
            uiView.addGestureRecognizer(hover)
            hoverRecognizer = hover
        }
    }

    override fun dispose() {
        if (isDisposed) return
        isDisposed = true
        for (key in activeAnimators.keys.toList()) {
            cancelNativeAnimator(key)
        }
        tapRecognizer?.let { uiView.removeGestureRecognizer(it) }
        tapRecognizer = null
        doubleTapRecognizer?.let { uiView.removeGestureRecognizer(it) }
        doubleTapRecognizer = null
        longPressRecognizer?.let { uiView.removeGestureRecognizer(it) }
        longPressRecognizer = null
        hoverRecognizer?.let { uiView.removeGestureRecognizer(it) }
        hoverRecognizer = null
        pointerInteraction?.let { uiView.removeInteraction(it) }
        pointerInteraction = null
        pointerDelegate = null
        unregisterViewImpl(uiView, this)
        UikitViewLayoutRegistry.remove(uiView)
        UikitFocusRegistry.remove(uiView)
        uiView.removeFromSuperview()
    }

    internal companion object {
        private val viewImplRegistryLock = AppleReentrantLock()
        private val viewImplRegistry = LinkedHashMap<UIView, WeakReference<IosBaseNativeImpl>>()

        private fun registerViewImpl(view: UIView, impl: IosBaseNativeImpl) {
            viewImplRegistryLock.withLock {
                viewImplRegistry[view] = WeakReference(impl)
            }
        }

        private fun unregisterViewImpl(view: UIView, impl: IosBaseNativeImpl) {
            viewImplRegistryLock.withLock {
                val existing = viewImplRegistry[view]?.get()
                if (existing == null || existing === impl) {
                    viewImplRegistry.remove(view)
                }
            }
        }

        internal fun resolveImplForView(view: UIView): IosBaseNativeImpl? = viewImplRegistryLock.withLock {
            val ref = viewImplRegistry[view] ?: return@withLock null
            val resolved = ref.get()
            if (resolved == null) {
                viewImplRegistry.remove(view)
            }
            resolved
        }

        private val WHITESPACE_REGEX = Regex("\\s+")
        private val TRANSFORM_FN_REGEX = Regex("""([a-zA-Z0-9]+)\(([^)]*)\)""")

        val SUPPORTED_TRANSFORM_FUNCTIONS = setOf(
            "translate", "translate3d", "translatex", "translatey",
            "scale", "scale3d", "scalex", "scaley",
            "rotate", "rotatez"
        )
    }
}
