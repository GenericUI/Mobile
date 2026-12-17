package com.nexustools.genericui.android

import android.content.Context
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.os.Build
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import com.nexustools.genericui.component.layout.LayoutBackendTarget
import com.nexustools.genericui.enums.bootstrap.BootstrapSize
import com.nexustools.genericui.enums.bootstrap.BootstrapType
import com.nexustools.genericui.enums.bootstrap.FontWeight
import com.nexustools.genericui.enums.css.CssFontStyle
import com.nexustools.genericui.geometry.EdgeInsets
import com.nexustools.genericui.geometry.Rect
import com.nexustools.genericui.nativeimpl.action.StyledButtonNativeImpl
import com.nexustools.genericui.style.bootstrap.ComponentBootstrap
import com.nexustools.genericui.style.color.BootstrapColorPalette
import com.nexustools.genericui.style.css.ComponentStyle
import com.nexustools.genericui.style.css.ComputedStyle
import com.nexustools.genericui.style.css.CssFilter
import com.nexustools.genericui.style.css.StyledVisualSpec
import com.nexustools.genericui.style.theme.ThemeConfig

/**
 * Android implementation of [StyledButtonNativeImpl] supporting base, `:hover`, `:focus`,
 * `:active`, and `:disabled` [StyledVisualSpec] states via `GradientDrawable`.
 */
class AndroidStyledButtonImpl(
    classPrefix: String = "styled-btn"
) : AndroidButtonImpl(classPrefix), StyledButtonNativeImpl<AndroidViewHandle> {

    private var baseVisuals: StyledVisualSpec = StyledVisualSpec()
    private var hoverVisuals: StyledVisualSpec? = null
    private var focusVisuals: StyledVisualSpec? = null
    private var activeVisuals: StyledVisualSpec? = null
    private var disabledVisuals: StyledVisualSpec? = null

    private var lastComponentStyle: ComponentStyle? = null
    private var lastComputedStyle: ComputedStyle? = null

    private var hovered: Boolean = false
    private var focused: Boolean = false
    private var activePressed: Boolean = false
    private var isSyncingVisuals: Boolean = false
    private var lastResolvedStyledPadding: EdgeInsets? = null

    internal var resolvedStyledIconDrawable: Drawable? = null
        private set
    internal var resolvedInlineIconSizePx: Int = 0
        private set
    internal var resolvedInlineIconGapPx: Int = 0
        private set
    private var appliedIconViewIdentity: Int = 0
    private var appliedIconKey: String? = null

    init {
        nativeWidget.attributes["antialiasing"] = "true"
    }

    override fun hasExplicitStyledPadding(): Boolean =
        lastResolvedStyledPadding != null || resolveCurrentVisuals().padding != null

    override fun resolveExplicitPaddingPx(): EdgeInsets {
        val raw = lastResolvedStyledPadding ?: resolveCurrentVisuals().padding ?: getPadding()
        if (raw == EdgeInsets.ZERO) return EdgeInsets.ZERO
        return EdgeInsets(
            top = AndroidViewHandle.dpToPx(raw.top),
            right = AndroidViewHandle.dpToPx(raw.right),
            bottom = AndroidViewHandle.dpToPx(raw.bottom),
            left = AndroidViewHandle.dpToPx(raw.left)
        )
    }

    override fun createDefaultAndroidView(context: Context): View =
        AndroidStyledButtonView(context) { this }.apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }

    override fun syncAndroidView() {
        super.syncAndroidView()
        if (!isSyncingVisuals) {
            syncCurrentVisuals()
        }
    }

    fun getComputedStyle(): ComputedStyle? = lastComputedStyle

    fun getStyledVisuals(): StyledVisualSpec = resolveCurrentVisuals()

    protected fun syncVisualsToAndroidView() {
        syncCurrentVisuals()
    }

    private fun syncCurrentVisuals() {
        if (isSyncingVisuals) return
        isSyncingVisuals = true
        try {
            syncCurrentVisualsLocked()
        } finally {
            isSyncingVisuals = false
        }
    }

    private fun syncCurrentVisualsLocked() {
        val current = resolveCurrentVisuals()
        lastResolvedStyledPadding = current.padding
        nativeWidget.attributes["styledButtonVisuals"] = current.toString()
        current.backgroundColor?.let { nativeWidget.attributes["backgroundColor"] = it.toCssRgbaString() }
        current.backgroundGradient?.let { nativeWidget.attributes["backgroundGradient"] = it.toCssString() }
        current.textColor?.let {
            nativeWidget.attributes["textColor"] = it.toCssRgbaString()
            nativeWidget.attributes["iconTint"] = it.toCssRgbaString()
        }
        current.borderColor?.let { nativeWidget.attributes["borderColor"] = it.toCssRgbaString() }
        current.borderWidthPx?.let { nativeWidget.attributes["borderWidthPx"] = it.toString() }
        current.borderRadiusPx?.let { nativeWidget.attributes["borderRadiusPx"] = it.toString() }
        current.opacity?.let { if (nativeWidget.alpha != it) applyOpacityInternal(it) }
        current.padding?.let { if (nativeWidget.padding != it) applyPaddingInternal(it) }

        val rawBlurPx = current.backdropBlurPx ?: current.backdropFilter?.blur?.resolvePx()
        if (rawBlurPx != null && rawBlurPx > 0f) {
            nativeWidget.attributes["backdropBlurPx"] = rawBlurPx.toString()
            nativeWidget.attributes["androidRenderEffect"] = "blur(${rawBlurPx}px)"
        } else {
            nativeWidget.attributes.remove("backdropBlurPx")
            nativeWidget.attributes.remove("androidRenderEffect")
        }
        if (current.backdropFilter != null) {
            nativeWidget.attributes["backdropFilter"] = AndroidStyledVisualUtil.formatCssFilter(current.backdropFilter!!)
        } else {
            nativeWidget.attributes.remove("backdropFilter")
        }

        if (current.boxShadowBlurPx != null && current.boxShadowBlurPx > 0f) {
            nativeWidget.attributes["boxShadowBlurPx"] = current.boxShadowBlurPx.toString()
        } else {
            nativeWidget.attributes.remove("boxShadowBlurPx")
        }
        if (current.boxShadowColor != null) {
            nativeWidget.attributes["boxShadowColor"] = current.boxShadowColor.toCssRgbaString()
        } else {
            nativeWidget.attributes.remove("boxShadowColor")
        }

        if (current.widthPx != null || current.heightPx != null) {
            val w = current.widthPx ?: nativeWidget.bounds.width
            val h = current.heightPx ?: nativeWidget.bounds.height
            if (current.widthPx != null && current.widthPx > 0) {
                nativeWidget.hasExplicitPreferredWidth = true
            }
            if (current.heightPx != null && current.heightPx > 0) {
                nativeWidget.hasExplicitPreferredHeight = true
            }
            nativeWidget.bounds = Rect(nativeWidget.bounds.x, nativeWidget.bounds.y, w, h)
            current.widthPx?.let { nativeWidget.attributes["widthPx"] = it.toString() }
            current.heightPx?.let { nativeWidget.attributes["heightPx"] = it.toString() }
        }

        val isDark = AndroidViewHandle.isDarkTheme()
        val activeTheme = BootstrapColorPalette.activeThemeConfig
        val buttonType = styleSnapshot.type ?: BootstrapType.NONE
        val isLink = buttonType == BootstrapType.LINK
        val effectiveFgColor = current.textColor
            ?: when {
                isLink -> BootstrapColorPalette.resolveColor(BootstrapType.PRIMARY, isDark, activeTheme)
                current.backgroundColor != null && current.backgroundColor.a > 0 ->
                    ThemeConfig.autoContrastForeground(current.backgroundColor, darkBackdrop = isDark)
                else -> AndroidControlTintRenderUtil.resolveContrastingForeground(
                    type = buttonType,
                    darkMode = isDark,
                    outline = styleSnapshot.outline,
                    themeConfig = activeTheme
                )
            }
        val effectiveFgArgb = effectiveFgColor.toArgbInt()
        AndroidViewHandle.runOnMainThread {
            val tv = nativeWidget.androidView as? TextView ?: return@runOnMainThread
            if (Build.VERSION.SDK_INT >= 31) {
                tv.setRenderEffect(null)
            }
            tv.stateListAnimator = null
            tv.elevation = if (current.boxShadowBlurPx != null && current.boxShadowBlurPx > 0f) {
                AndroidViewHandle.dpToPxFloat(current.boxShadowBlurPx)
            } else {
                0f
            }
            tv.isAllCaps = false
            tv.gravity = Gravity.CENTER
            tv.includeFontPadding = false

            val defaultMinHeightDp = when (styleSnapshot.size) {
                BootstrapSize.SM -> 32f
                BootstrapSize.LG -> 46f
                else -> 38f
            }
            val minHPx = when {
                current.minHeightPx != null -> AndroidViewHandle.dpToPx(current.minHeightPx).coerceAtLeast(0)
                current.heightPx != null -> 0
                isLink -> 0
                else -> AndroidViewHandle.dpToPx(defaultMinHeightDp)
            }
            val minWPx = when {
                current.minWidthPx != null -> AndroidViewHandle.dpToPx(current.minWidthPx).coerceAtLeast(0)
                current.widthPx == null && !isLink && nativeWidget.text.isEmpty() && !getIcon().isNullOrBlank() -> minHPx
                else -> 0
            }
            tv.minWidth = minWPx
            tv.minimumWidth = minWPx
            tv.minHeight = minHPx
            tv.minimumHeight = minHPx

            val defaultSp = when (styleSnapshot.size) {
                BootstrapSize.SM -> 12f
                BootstrapSize.LG -> 15f
                else -> 13f
            }
            val spSize = current.fontSizePx?.takeIf { it > 0f }
                ?: customStyleFontSizePx?.takeIf { it > 0f }
                ?: defaultSp
            tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, spSize)

            val weight = current.fontWeightNumeric ?: customStyleFontWeightNumeric
            val isBold = (weight != null && weight >= 600) ||
                styleSnapshot.fontWeight == FontWeight.BOLD ||
                styleSnapshot.fontWeight == FontWeight.SEMIBOLD ||
                styleSnapshot.fontWeight == FontWeight.BOLDER
            val isItalic = (baseComponentStyle?.fontStyle ?: baseComputedStyle?.fontStyle) == CssFontStyle.ITALIC
            val tfStyle = when {
                isBold && isItalic -> Typeface.BOLD_ITALIC
                isBold -> Typeface.BOLD
                isItalic -> Typeface.ITALIC
                else -> Typeface.NORMAL
            }
            val family = current.fontFamily?.takeIf { it.isNotBlank() }
                ?: (baseComponentStyle?.fontFamily ?: baseComputedStyle?.fontFamily)?.resolvedPrimaryName()
            val baseTf = if (!family.isNullOrBlank()) Typeface.create(family, tfStyle) else null
            tv.setTypeface(baseTf, tfStyle)

            val rawText = nativeWidget.text
            val icon = getIcon()
            val resId = iconResId
            val ctx = tv.context ?: AndroidViewHandle.activeContext
            val viewId = System.identityHashCode(tv)
            val iconSizePx = AndroidViewHandle.dpToPx(18)
            val iconTintArgb = if (tintImageToTheme) effectiveFgArgb else null
            val iconKey = if ((resId != null || !icon.isNullOrBlank()) && ctx != null) {
                "${resId?.id ?: icon}|$iconTintArgb|${rawText.isEmpty()}|$iconSizePx|$isDark"
            } else {
                ""
            }
            val iconAlreadyApplied = appliedIconViewIdentity == viewId &&
                appliedIconKey == iconKey &&
                ((resId == null && icon.isNullOrBlank()) || resolvedStyledIconDrawable != null)
            val iconDrawable = if (iconAlreadyApplied) {
                resolvedStyledIconDrawable
            } else {
                val resolved = when {
                    resId != null && ctx != null -> AndroidImageImpl.resolveDrawable(ctx, resId, iconTintArgb)
                    !icon.isNullOrBlank() && ctx != null -> AndroidImageImpl.resolveDrawable(ctx, icon, iconTintArgb)
                    else -> null
                }
                appliedIconViewIdentity = viewId
                appliedIconKey = iconKey
                resolvedStyledIconDrawable = resolved
                resolved
            }
            val displayText = if (
                iconDrawable == null &&
                resId == null &&
                !icon.isNullOrBlank() &&
                !icon.startsWith("res://") &&
                !icon.startsWith("http") &&
                !icon.startsWith("data:", ignoreCase = true)
            ) {
                if (rawText.isNotEmpty()) "$icon $rawText" else icon
            } else {
                rawText
            }
            if (iconDrawable != null && displayText.isNotEmpty()) {
                resolvedInlineIconSizePx = iconSizePx
                resolvedInlineIconGapPx = AndroidViewHandle.dpToPx(6)
            } else {
                resolvedInlineIconSizePx = 0
                resolvedInlineIconGapPx = 0
            }
            tv.setCompoundDrawables(null, null, null, null)
            tv.compoundDrawablePadding = 0

            val effPad = resolveDefaultPaddingPx()
            val targetPadLeft = effPad.left + if (resolvedInlineIconSizePx > 0) {
                resolvedInlineIconSizePx + resolvedInlineIconGapPx
            } else {
                0
            }
            if (tv.paddingLeft != targetPadLeft ||
                tv.paddingTop != effPad.top ||
                tv.paddingRight != effPad.right ||
                tv.paddingBottom != effPad.bottom
            ) {
                tv.setPadding(targetPadLeft, effPad.top, effPad.right, effPad.bottom)
            }

            if (nativeWidget.layerPassThrough) {
                tv.setOnClickListener(null)
                tv.isClickable = false
            } else {
                tv.isClickable = isEnabled()
                tv.setOnClickListener {
                    if (isEnabled()) {
                        dispatchClick()
                    }
                }
            }
            if (!isFocusable()) {
                applyFocusableStateToView(tv, false)
            }

            tv.backgroundTintList = null
            val gradDrawable = AndroidStyledContainerImpl.buildGradientDrawable(current)
            val styledView = tv as? AndroidStyledButtonView
            val hasBackdrop = CssFilter.backdropBlurOrFilter(current.backdropBlurPx, current.backdropFilter) != null
            if (hasBackdrop && styledView != null) {
                tv.background = null
                styledView.setWillNotDraw(false)
                AndroidStyledVisualUtil.applyBackdropControllerSpec(styledView.backdropController, current, gradDrawable)
            } else {
                if (styledView != null) {
                    AndroidStyledVisualUtil.applyBackdropControllerSpec(styledView.backdropController, StyledVisualSpec.EMPTY, null)
                }
                tv.background = gradDrawable
            }
            tv.setTextColor(effectiveFgArgb)

            if (tv.layoutParams == null) {
                tv.layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
            }
            if (tv.text?.toString() != displayText) {
                tv.text = displayText
            }

            val parentVg = tv.parent
            if (parentVg is AndroidFlexContainerView) {
                val lp = (tv.layoutParams as? AndroidFlexContainerView.LayoutParams)
                    ?: AndroidFlexContainerView.buildLayoutParamsFor(nativeWidget)
                AndroidFlexContainerView.applyHandleToLayoutParams(nativeWidget, lp)
                tv.layoutParams = lp
            }
            tv.requestLayout()
            tv.invalidate()
            nativeWidget.onViewMutated?.invoke()
        }
    }

    override fun setBaseVisuals(visuals: StyledVisualSpec) {
        baseVisuals = visuals
        syncCurrentVisuals()
    }

    override fun getBaseVisuals(): StyledVisualSpec = baseVisuals

    override fun setHoverVisuals(visuals: StyledVisualSpec?) {
        hoverVisuals = visuals
        syncCurrentVisuals()
    }

    override fun getHoverVisuals(): StyledVisualSpec? = hoverVisuals

    override fun setFocusVisuals(visuals: StyledVisualSpec?) {
        focusVisuals = visuals
        syncCurrentVisuals()
    }

    override fun getFocusVisuals(): StyledVisualSpec? = focusVisuals

    override fun setActiveVisuals(visuals: StyledVisualSpec?) {
        activeVisuals = visuals
        syncCurrentVisuals()
    }

    override fun getActiveVisuals(): StyledVisualSpec? = activeVisuals

    override fun setDisabledVisuals(visuals: StyledVisualSpec?) {
        disabledVisuals = visuals
        syncCurrentVisuals()
    }

    override fun getDisabledVisuals(): StyledVisualSpec? = disabledVisuals

    override fun setHoveredState(hovered: Boolean) {
        val coerced = if (!isEnabled()) false else hovered
        this.hovered = coerced
        nativeWidget.attributes["hovered"] = coerced.toString()
        syncCurrentVisuals()
    }

    override fun isHoveredState(): Boolean = if (!isEnabled()) false else hovered

    override fun setFocusedState(focused: Boolean) {
        val coerced = if (!isEnabled() || !isFocusable()) false else focused
        val visualsChanged = this.focused != coerced || nativeWidget.attributes["focused"] != coerced.toString()
        this.focused = coerced
        nativeWidget.attributes["focused"] = coerced.toString()
        super<AndroidButtonImpl>.setFocusedState(coerced)
        if (visualsChanged) {
            syncCurrentVisuals()
        }
    }

    override fun isFocusedState(): Boolean = if (!isEnabled() || !isFocusable()) false else focused

    override fun setActivePressedState(active: Boolean) {
        val coerced = if (!isEnabled()) false else active
        this.activePressed = coerced
        nativeWidget.attributes["activePressed"] = coerced.toString()
        syncCurrentVisuals()
    }

    override fun isActivePressedState(): Boolean = if (!isEnabled()) false else activePressed

    override fun setEnabled(enabled: Boolean) {
        super.setEnabled(enabled)
        if (!enabled) {
            this.hovered = false
            this.focused = false
            this.activePressed = false
            nativeWidget.attributes["hovered"] = "false"
            nativeWidget.attributes["focused"] = "false"
            nativeWidget.attributes["activePressed"] = "false"
            super<AndroidButtonImpl>.setFocusedState(false)
        }
        syncCurrentVisuals()
    }

    override fun applyComputedStyle(style: ComputedStyle) {
        lastComputedStyle = style
        super.applyComputedStyle(style)
        syncVisualsToAndroidView()
    }

    override fun applyComponentStyle(style: ComponentStyle) {
        lastComponentStyle = style
        super<AndroidButtonImpl>.applyComponentStyle(style)
        syncVisualsToAndroidView()
    }

    override fun applyComponentBootstrap(bootstrap: ComponentBootstrap) {
        super<AndroidButtonImpl>.applyComponentBootstrap(bootstrap)
        syncVisualsToAndroidView()
    }

    override fun setAttribute(name: String, value: String?) {
        AndroidStyledVisualUtil.recordBackdropAttributeOverride(nativeWidget.attributes, name, value)
        super<AndroidButtonImpl>.setAttribute(name, value)
    }

    override fun resolveCurrentVisuals(): StyledVisualSpec {
        val isDark = AndroidViewHandle.isDarkTheme()
        val computedBase = StyledVisualSpec.fromComponentAndComputed(
            componentStyle = lastComponentStyle,
            computedStyle = getComputedStyle(),
            snapshot = styleSnapshot,
            darkTheme = isDark
        )
        return AndroidStyledVisualUtil.resolveStateVisuals(
            computedBase = computedBase,
            baseVisuals = baseVisuals,
            computedStyle = lastComputedStyle,
            attributes = nativeWidget.attributes,
            isEnabled = isEnabled(),
            hovered = hovered,
            focused = focused,
            activePressed = activePressed,
            hoverVisuals = hoverVisuals,
            focusVisuals = focusVisuals,
            activeVisuals = activeVisuals,
            disabledVisuals = disabledVisuals
        )
    }

    override fun setTintImageToTheme(tintToTheme: Boolean) {
        if (tintImageToTheme == tintToTheme) return
        super<AndroidButtonImpl>.setTintImageToTheme(tintToTheme)
        appliedIconKey = null
        syncCurrentVisuals()
    }

    override fun dispose() {
        appliedIconViewIdentity = 0
        appliedIconKey = null
        resolvedStyledIconDrawable = null
        resolvedInlineIconSizePx = 0
        resolvedInlineIconGapPx = 0
        super.dispose()
    }
}
