package com.nexustools.genericui.android

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Rect
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.InsetDrawable
import android.graphics.drawable.LayerDrawable
import android.graphics.drawable.RippleDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.TextView
import com.nexustools.genericui.enums.bootstrap.BorderRadiusStyle
import com.nexustools.genericui.enums.bootstrap.BootstrapSize
import com.nexustools.genericui.enums.bootstrap.BootstrapType
import com.nexustools.genericui.enums.css.CssUnit
import com.nexustools.genericui.geometry.EdgeInsets
import com.nexustools.genericui.nativeimpl.action.ButtonNativeImpl
import com.nexustools.genericui.resources.ResourceID
import com.nexustools.genericui.resources.ResourceResolver
import com.nexustools.genericui.style.color.BootstrapColorPalette
import com.nexustools.genericui.style.color.RgbaColor
import com.nexustools.genericui.style.css.ComponentStyle
import com.nexustools.genericui.style.css.ComputedStyle
import com.nexustools.genericui.style.theme.ThemeConfig

/**
 * Android `androidx.appcompat.widget.AppCompatButton` implementation of [ButtonNativeImpl].
 *
 * - When [BootstrapType] is [BootstrapType.NONE] (or `null`), `!isOutline()`, and no custom
 *   corner radius is set (and not an [AndroidStyledButtonImpl]), preserves the 100% unmodified
 *   native Android Material/AppCompat `Button` background (`backgroundTintList = null`).
 * - When [BootstrapType] is a standard filled semantic type without custom corner radius, applies
 *   native Android `ColorStateList.valueOf(tintArgb)` via `backgroundTintList` and contrasting text/icon
 *   foreground colors from [BootstrapColorPalette].
 * - For `outline`, `LINK`, or pill/custom corner radius variants, configures a native Android
 *   [GradientDrawable] wrapped in a native [RippleDrawable] with [GradientDrawable.setColor],
 *   [GradientDrawable.setStroke], and [GradientDrawable.setCornerRadius].
 */
open class AndroidButtonImpl(
    classPrefix: String = "btn"
) : AndroidBaseNativeImpl("com.google.android.material.button.MaterialButton", classPrefix), ButtonNativeImpl<AndroidViewHandle> {
    private var iconName: String? = null
    protected var iconResId: ResourceID? = null
        private set
    protected var tintImageToTheme: Boolean = true
        private set
    private var defaultNativeBackground: Drawable? = null
    private var capturedDefaultBackground: Boolean = false
    private var lastAppliedCustomBackground: Drawable? = null
    private var appliedIconViewIdentity: Int = 0
    private var appliedIconKey: String? = null
    private var appliedIconDrawable: Drawable? = null

    override fun createDefaultAndroidView(context: Context): View =
        AndroidControlTintRenderUtil.createNativeOrTintedButton(context, implProvider = { this })

    override fun shouldApplyBaseBackgroundDrawable(): Boolean = false

    private fun hasExplicitCssPadding(style: ComponentStyle?): Boolean =
        style != null && (
            style.padding != null ||
                style.paddingTop != null ||
                style.paddingRight != null ||
                style.paddingBottom != null ||
                style.paddingLeft != null
            )

    private fun hasExplicitCssPadding(style: ComputedStyle?): Boolean =
        style != null && (
            style.padding != null ||
                style.paddingTop != null ||
                style.paddingRight != null ||
                style.paddingBottom != null ||
                style.paddingLeft != null
            )

    protected open fun hasExplicitStyledPadding(): Boolean = false

    protected open fun resolveExplicitPaddingPx(): EdgeInsets = super.resolveDefaultPaddingPx()

    override fun resolveDefaultPaddingPx(): EdgeInsets {
        val hasExplicitBsPad = styleSnapshot.paddingAll != null ||
            styleSnapshot.paddingX != null ||
            styleSnapshot.paddingY != null ||
            styleSnapshot.paddingTop != null ||
            styleSnapshot.paddingBottom != null ||
            styleSnapshot.paddingStart != null ||
            styleSnapshot.paddingEnd != null
        val hasExplicitCssPad = hasExplicitCssPadding(baseComponentStyle) ||
            hasExplicitCssPadding(baseComputedStyle) ||
            hasExplicitStyledPadding()
        if (getPadding() != EdgeInsets.ZERO || hasExplicitBsPad || hasExplicitCssPad) {
            return resolveExplicitPaddingPx()
        }
        if (styleSnapshot.type == BootstrapType.LINK) {
            val padPx = AndroidViewHandle.dpToPx(4)
            return EdgeInsets(padPx, padPx, padPx, padPx)
        }
        if (nativeWidget.text.isEmpty() && !iconName.isNullOrBlank()) {
            val padDp = when (styleSnapshot.size) {
                BootstrapSize.SM -> 4f
                BootstrapSize.LG -> 8f
                else -> 6f
            }
            val padPx = AndroidViewHandle.dpToPx(padDp)
            return EdgeInsets(padPx, padPx, padPx, padPx)
        }
        val (hDp, vDp) = when (styleSnapshot.size) {
            BootstrapSize.SM -> 12f to 6f
            BootstrapSize.LG -> 20f to 10f
            else -> 16f to 8f
        }
        val hPx = AndroidViewHandle.dpToPx(hDp)
        val vPx = AndroidViewHandle.dpToPx(vDp)
        return EdgeInsets(vPx, hPx, vPx, hPx)
    }

    private fun applyResolvedButtonPadding(tv: TextView): Boolean {
        val pad = resolveDefaultPaddingPx()
        if (tv.paddingLeft != pad.left ||
            tv.paddingTop != pad.top ||
            tv.paddingRight != pad.right ||
            tv.paddingBottom != pad.bottom
        ) {
            tv.setPadding(pad.left, pad.top, pad.right, pad.bottom)
            return true
        }
        return false
    }

    override fun syncNativeBootstrapAppearance() {
        super.syncNativeBootstrapAppearance()
        AndroidControlTintRenderUtil.syncButtonBootstrapAttributes(
            nativeWidget = nativeWidget,
            type = styleSnapshot.type,
            outline = styleSnapshot.outline,
            hasCustomStyledBackground = this is AndroidStyledButtonImpl && customStyleBackgroundColor != null
        )
    }

    private fun unwrapInsetDrawable(drawable: Drawable?, resources: android.content.res.Resources): Drawable? {
        if (drawable == null) return null
        if (drawable is InsetDrawable) {
            return unwrapInsetDrawable(drawable.drawable, resources)
        }
        if (drawable is LayerDrawable && drawable.numberOfLayers > 0) {
            var replacedAny = false
            for (i in 0 until drawable.numberOfLayers) {
                val child = drawable.getDrawable(i)
                if (child is InsetDrawable) {
                    replacedAny = true
                    break
                }
            }
            if (replacedAny) {
                val cloned = (drawable.constantState?.newDrawable(resources)?.mutate() ?: drawable.mutate()) as? LayerDrawable
                if (cloned != null) {
                    for (i in 0 until cloned.numberOfLayers) {
                        val layer = cloned.getDrawable(i)
                        val unwrapped = unwrapInsetDrawable(layer, resources)
                        if (unwrapped != null && unwrapped !== layer) {
                            cloned.setDrawable(i, unwrapped)
                        }
                    }
                    return cloned
                }
            }
        }
        return drawable
    }

    private fun ensureZeroInsetDefaultBackground(tv: TextView): Drawable? {
        val raw = defaultNativeBackground ?: return null
        val insetCheck = Rect()
        val hasInset = (raw is InsetDrawable) ||
            (raw is LayerDrawable && (0 until raw.numberOfLayers).any { raw.getDrawable(it) is InsetDrawable }) ||
            (raw.getPadding(insetCheck) && (insetCheck.left > 0 || insetCheck.top > 0 || insetCheck.right > 0 || insetCheck.bottom > 0))
        if (!hasInset) return raw
        val unwrapped = unwrapInsetDrawable(raw, tv.resources)
        if (unwrapped != null && unwrapped !== raw) {
            val check = Rect()
            val stillHasPadding = unwrapped.getPadding(check) &&
                (check.left > 0 || check.top > 0 || check.right > 0 || check.bottom > 0)
            if (!stillHasPadding) {
                return unwrapped
            }
        }
        val neutralTint = RgbaColor(128, 128, 128, 40)
        val fallbackShape = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            setColor(neutralTint.toArgbInt())
            cornerRadius = AndroidViewHandle.dpToPxFloat(4f)
        }
        val mask = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            setColor(Color.WHITE)
            cornerRadius = AndroidViewHandle.dpToPxFloat(4f)
        }
        return RippleDrawable(ColorStateList.valueOf(Color.argb(48, 128, 128, 128)), fallbackShape, mask)
    }

    private fun captureDefaultBackgroundIfNeeded(tv: TextView) {
        if (capturedDefaultBackground) return
        val curBg = tv.background
        if (curBg !== lastAppliedCustomBackground) {
            defaultNativeBackground = curBg?.constantState?.newDrawable(tv.resources) ?: curBg
            capturedDefaultBackground = true
            val zeroInset = ensureZeroInsetDefaultBackground(tv)
            if (zeroInset != null) {
                defaultNativeBackground = zeroInset
                tv.background = zeroInset.constantState?.newDrawable(tv.resources) ?: zeroInset
            }
        }
    }

    private fun restoreDefaultNativeBackground(tv: TextView) {
        tv.backgroundTintList = null
        val defaultBg = ensureZeroInsetDefaultBackground(tv)
        if (lastAppliedCustomBackground != null || tv.background !== defaultBg) {
            tv.background = defaultBg?.constantState?.newDrawable(tv.resources) ?: defaultBg
        }
        lastAppliedCustomBackground = null
    }

    private fun createZeroInsetTintedRippleBackground(tv: TextView, fgColor: RgbaColor): RippleDrawable {
        val cornerRadiusPx = AndroidViewHandle.dpToPxFloat(4f)
        val shapeDrawable = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            setColor(Color.WHITE)
            cornerRadius = cornerRadiusPx
        }
        val maskDrawable = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            setColor(Color.WHITE)
            cornerRadius = cornerRadiusPx
        }
        return RippleDrawable(
            ColorStateList.valueOf(Color.argb(64, fgColor.r, fgColor.g, fgColor.b)),
            shapeDrawable,
            maskDrawable
        )
    }

    private fun applyCustomShapeBackground(
        tv: TextView,
        type: BootstrapType,
        outline: Boolean,
        borderRadius: BorderRadiusStyle?,
        isDark: Boolean,
        activeTheme: ThemeConfig,
        fgColor: RgbaColor
    ) {
        val cornerRadiusPx = when (borderRadius) {
            BorderRadiusStyle.NONE -> 0f
            BorderRadiusStyle.PILL, BorderRadiusStyle.CIRCLE -> AndroidViewHandle.dpToPxFloat(999f)
            null -> AndroidViewHandle.dpToPxFloat(4f)
            else -> AndroidViewHandle.dpToPxFloat(borderRadius.radiusPx.toFloat())
        }
        val fillArgb: Int
        val strokeWidthPx: Int
        val strokeArgb: Int
        val rippleArgb: Int
        when {
            type == BootstrapType.LINK -> {
                val accent = BootstrapColorPalette.resolveColor(BootstrapType.PRIMARY, isDark, activeTheme)
                fillArgb = Color.TRANSPARENT
                strokeWidthPx = 0
                strokeArgb = Color.TRANSPARENT
                rippleArgb = Color.argb(44, accent.r, accent.g, accent.b)
            }
            outline -> {
                val accent = if (type != BootstrapType.NONE) {
                    BootstrapColorPalette.resolveColor(type, isDark, activeTheme)
                } else {
                    fgColor
                }
                fillArgb = Color.TRANSPARENT
                strokeWidthPx = AndroidViewHandle.dpToPx(1.5f).coerceAtLeast(1)
                strokeArgb = accent.toArgbInt()
                rippleArgb = Color.argb(48, accent.r, accent.g, accent.b)
            }
            type != BootstrapType.NONE -> {
                val fill = BootstrapColorPalette.resolveColor(type, isDark, activeTheme)
                fillArgb = fill.toArgbInt()
                strokeWidthPx = 0
                strokeArgb = Color.TRANSPARENT
                rippleArgb = Color.argb(64, fgColor.r, fgColor.g, fgColor.b)
            }
            else -> {
                val colors = activeTheme.resolveEffectiveColors(isDark)
                val neutralFill = colors.surface ?: if (isDark) RgbaColor(56, 58, 66) else RgbaColor(232, 234, 240)
                val neutralStroke = if (isDark) RgbaColor(88, 92, 102) else RgbaColor(198, 202, 210)
                fillArgb = neutralFill.toArgbInt()
                strokeWidthPx = AndroidViewHandle.dpToPx(1f).coerceAtLeast(1)
                strokeArgb = neutralStroke.toArgbInt()
                rippleArgb = Color.argb(48, fgColor.r, fgColor.g, fgColor.b)
            }
        }
        val shapeDrawable = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            setColor(fillArgb)
            if (cornerRadiusPx > 0f) {
                cornerRadius = cornerRadiusPx
            }
            if (strokeWidthPx > 0) {
                setStroke(strokeWidthPx, strokeArgb)
            }
        }
        val maskDrawable = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            setColor(Color.WHITE)
            if (cornerRadiusPx > 0f) {
                cornerRadius = cornerRadiusPx
            }
        }
        val rippleDrawable = RippleDrawable(
            ColorStateList.valueOf(rippleArgb),
            shapeDrawable,
            maskDrawable
        )
        tv.backgroundTintList = null
        tv.background = rippleDrawable
        lastAppliedCustomBackground = rippleDrawable
    }

    override fun setText(text: String) {
        nativeWidget.text = text
        syncAndroidView()
    }

    override fun getText(): String = nativeWidget.text

    override fun setIcon(icon: String?) {
        iconResId = null
        iconName = icon
        nativeWidget.attributes.remove("iconResourceId")
        if (icon != null) {
            nativeWidget.attributes["icon"] = icon
        } else {
            nativeWidget.attributes.remove("icon")
        }
        syncAndroidView()
    }

    override fun setIconResource(resId: ResourceID?) {
        iconResId = resId
        val resolved = resId?.let { ResourceResolver.getUrl(it).takeIf { u -> u.isNotBlank() } }
        iconName = resolved
        if (resId != null) {
            nativeWidget.attributes["iconResourceId"] = resId.flatName
            if (resolved != null) {
                nativeWidget.attributes["icon"] = resolved
            } else {
                nativeWidget.attributes.remove("icon")
            }
        } else {
            nativeWidget.attributes.remove("iconResourceId")
            nativeWidget.attributes.remove("icon")
        }
        syncAndroidView()
    }

    override fun setTintImageToTheme(tintToTheme: Boolean) {
        if (tintImageToTheme == tintToTheme) return
        tintImageToTheme = tintToTheme
        appliedIconKey = null
        syncAndroidView()
    }

    override fun getIcon(): String? = iconName

    override fun syncAndroidView() {
        super.syncAndroidView()
        if (this is AndroidStyledButtonImpl) return
        AndroidViewHandle.runOnMainThread {
            val tv = nativeWidget.androidView as? TextView ?: return@runOnMainThread
            captureDefaultBackgroundIfNeeded(tv)
            tv.isAllCaps = false
            tv.gravity = Gravity.CENTER
            tv.includeFontPadding = false
            if (!nativeWidget.layerPassThrough) {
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

            val isDark = AndroidViewHandle.isDarkTheme()
            val activeTheme = BootstrapColorPalette.activeThemeConfig
            val type = styleSnapshot.type ?: BootstrapType.NONE
            val outline = styleSnapshot.outline
            val size = styleSnapshot.size

            val (minHeightDp, defaultSp) = when (size) {
                BootstrapSize.SM -> 32f to 12f
                BootstrapSize.LG -> 46f to 15f
                else -> 38f to 13f
            }

            val explicitMinHeightLen = baseComponentStyle?.minHeight
                ?: baseComputedStyle?.minHeight
                ?: rawLayoutComponentStyle?.minHeight
                ?: rawLayoutComputedStyle?.minHeight
            val explicitMinHDp = explicitMinHeightLen
                ?.takeIf { !it.isAuto && !it.isNone && it.unit != CssUnit.PERCENT }
                ?.resolvePx(AndroidViewHandle.resolveDpContext(tv.context))
            val minHPx = when {
                explicitMinHDp != null -> AndroidViewHandle.dpToPx(explicitMinHDp).coerceAtLeast(0)
                type == BootstrapType.LINK -> 0
                else -> AndroidViewHandle.dpToPx(minHeightDp)
            }
            tv.minHeight = minHPx
            tv.minimumHeight = minHPx
            val minWPx = if (type == BootstrapType.LINK || nativeWidget.text.isNotEmpty()) 0 else minHPx
            tv.minWidth = minWPx
            tv.minimumWidth = minWPx

            tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, defaultSp)
            tv.setTypeface(null, Typeface.BOLD)

            val fgColor = AndroidControlTintRenderUtil.resolveContrastingForeground(
                type = type,
                darkMode = isDark,
                outline = outline,
                themeConfig = activeTheme
            )
            val fgArgb = fgColor.toArgbInt()
            val icon = iconName
            val resId = iconResId
            val ctx = tv.context ?: AndroidViewHandle.activeContext
            val viewId = System.identityHashCode(tv)
            val iconSizePx = AndroidViewHandle.dpToPx(16)
            val iconTintArgb = if (tintImageToTheme) fgArgb else null
            val iconKey = if ((resId != null || !icon.isNullOrBlank()) && ctx != null) {
                "${resId?.id ?: icon}|$iconTintArgb|${nativeWidget.text.isNotEmpty()}|$iconSizePx|$isDark"
            } else {
                ""
            }
            val iconAlreadyApplied = appliedIconViewIdentity == viewId &&
                appliedIconKey == iconKey &&
                ((resId == null && icon.isNullOrBlank()) || appliedIconDrawable != null)
            val drawable = if (iconAlreadyApplied) {
                appliedIconDrawable
            } else if (resId != null && ctx != null) {
                AndroidImageImpl.resolveDrawable(ctx, resId, iconTintArgb)
            } else if (!icon.isNullOrBlank() && ctx != null) {
                AndroidImageImpl.resolveDrawable(ctx, icon, iconTintArgb)
            } else {
                null
            }
            val displayText = if (
                drawable == null &&
                resId == null &&
                !icon.isNullOrBlank() &&
                !icon.startsWith("res://") &&
                !icon.startsWith("http") &&
                !icon.startsWith("data:", ignoreCase = true)
            ) {
                if (nativeWidget.text.isNotEmpty()) "$icon ${nativeWidget.text}" else icon
            } else {
                nativeWidget.text
            }
            tv.setHorizontallyScrolling(false)
            tv.scrollX = 0
            tv.scrollY = 0
            val targetMaxLines = if (displayText.contains('\n')) Int.MAX_VALUE else 1
            if (tv.maxLines != targetMaxLines) {
                tv.maxLines = targetMaxLines
            }

            val borderRadius = styleSnapshot.borderRadius
            val hasCustomCornerRadius = borderRadius != null && borderRadius != BorderRadiusStyle.NONE
            when {
                type == BootstrapType.NONE && !outline && !hasCustomCornerRadius -> {
                    restoreDefaultNativeBackground(tv)
                }
                type != BootstrapType.NONE && type != BootstrapType.LINK && !outline && !hasCustomCornerRadius -> {
                    val solidRipple = createZeroInsetTintedRippleBackground(tv, fgColor)
                    tv.background = solidRipple
                    lastAppliedCustomBackground = solidRipple
                    val tintArgb = BootstrapColorPalette.resolveColor(type, isDark, activeTheme).toArgbInt()
                    tv.backgroundTintList = ColorStateList.valueOf(tintArgb)
                }
                else -> {
                    applyCustomShapeBackground(
                        tv = tv,
                        type = type,
                        outline = outline,
                        borderRadius = borderRadius,
                        isDark = isDark,
                        activeTheme = activeTheme,
                        fgColor = fgColor
                    )
                }
            }
            tv.setTextColor(fgArgb)

            val padChanged = applyResolvedButtonPadding(tv)
            val textChanged = tv.text?.toString() != displayText
            if (textChanged) {
                tv.text = displayText
            }
            if (!iconAlreadyApplied) {
                appliedIconViewIdentity = viewId
                appliedIconKey = iconKey
                appliedIconDrawable = drawable
                if (drawable != null) {
                    drawable.setBounds(0, 0, iconSizePx, iconSizePx)
                    tv.setCompoundDrawables(drawable, null, null, null)
                    tv.compoundDrawablePadding = if (nativeWidget.text.isNotEmpty()) AndroidViewHandle.dpToPx(6) else 0
                } else {
                    tv.setCompoundDrawablesWithIntrinsicBounds(0, 0, 0, 0)
                }
            }
            if (padChanged || textChanged) {
                tv.requestLayout()
            }
            tv.invalidate()
            nativeWidget.onViewMutated?.invoke()
        }
    }

    override fun dispose() {
        appliedIconViewIdentity = 0
        appliedIconKey = null
        appliedIconDrawable = null
        super.dispose()
    }
}
