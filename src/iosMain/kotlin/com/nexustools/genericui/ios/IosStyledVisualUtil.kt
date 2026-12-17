@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package com.nexustools.genericui.ios

import com.nexustools.genericui.apple.style.AppleStyledSurfaceHelper
import com.nexustools.genericui.ios.UikitGeometryAndColorUtil.toCgColor
import com.nexustools.genericui.ios.UikitGeometryAndColorUtil.toUiColor
import com.nexustools.genericui.style.color.RgbaColor
import com.nexustools.genericui.style.css.ComponentStyle
import com.nexustools.genericui.style.css.ComputedStyle
import com.nexustools.genericui.style.css.CssShadowList
import com.nexustools.genericui.style.css.CssCornerRadii
import com.nexustools.genericui.style.css.CssLength
import com.nexustools.genericui.style.css.StyledVisualSpec
import com.nexustools.genericui.style.gradient.Gradient.Gradient
import kotlinx.cinterop.useContents
import platform.CoreGraphics.CGRectMake
import platform.QuartzCore.CAGradientLayer
import platform.QuartzCore.CALayer
import platform.QuartzCore.CAShapeLayer
import platform.QuartzCore.CATransaction
import platform.UIKit.UIView
import kotlin.math.abs

/**
 * Shared UIKit visual styling adapter delegating surface chrome, per-corner radii, border
 * styles (`SOLID`/`DASHED`/`DOTTED`/`DOUBLE`), normalized linear/radial gradients, box shadows,
 * and focus rings to `:apple`'s [AppleStyledSurfaceHelper].
 */
internal object IosStyledVisualUtil {

    internal class ChromeLayersState {
        var gradientLayer: CAGradientLayer? = null
        var borderLayer: CAShapeLayer? = null
        var focusRingLayer: CAShapeLayer? = null
        var sideBorderLayers: MutableList<CALayer> = mutableListOf()

        private var lastLayoutWidthPt: Double = -1.0
        private var lastLayoutHeightPt: Double = -1.0
        private var lastAppliedSpec: StyledVisualSpec? = null
        private var lastAppliedFocused: Boolean = false
        private var lastAppliedGradient: Gradient? = null
        private var lastAppliedBorderTopWidth: CssLength? = null
        private var lastAppliedBorderBottomWidth: CssLength? = null
        private var lastAppliedBorderLeftWidth: CssLength? = null
        private var lastAppliedBorderRightWidth: CssLength? = null
        private var lastAppliedBorderColor: RgbaColor? = null
        private var lastAppliedBorderTopColor: RgbaColor? = null
        private var lastAppliedBorderBottomColor: RgbaColor? = null
        private var lastAppliedBorderLeftColor: RgbaColor? = null
        private var lastAppliedBorderRightColor: RgbaColor? = null
        private var lastAppliedRadii: CssCornerRadii? = null
        private var lastAppliedShadow: CssShadowList? = null

        fun isLayoutChromeUnchanged(
            widthPt: Double,
            heightPt: Double,
            spec: StyledVisualSpec,
            isFocused: Boolean,
            gradient: Gradient?,
            componentStyle: ComponentStyle?,
            effectiveStyle: ComputedStyle?
        ): Boolean =
            abs(widthPt - lastLayoutWidthPt) <= 0.25 &&
                abs(heightPt - lastLayoutHeightPt) <= 0.25 &&
                spec == lastAppliedSpec &&
                isFocused == lastAppliedFocused &&
                gradient == lastAppliedGradient &&
                componentStyle?.borderRadius == lastAppliedRadii &&
                componentStyle?.boxShadow == lastAppliedShadow &&
                effectiveStyle?.borderTopWidth == lastAppliedBorderTopWidth &&
                effectiveStyle?.borderBottomWidth == lastAppliedBorderBottomWidth &&
                effectiveStyle?.borderLeftWidth == lastAppliedBorderLeftWidth &&
                effectiveStyle?.borderRightWidth == lastAppliedBorderRightWidth &&
                effectiveStyle?.borderColor == lastAppliedBorderColor &&
                effectiveStyle?.borderTopColor == lastAppliedBorderTopColor &&
                effectiveStyle?.borderBottomColor == lastAppliedBorderBottomColor &&
                effectiveStyle?.borderLeftColor == lastAppliedBorderLeftColor &&
                effectiveStyle?.borderRightColor == lastAppliedBorderRightColor

        fun recordLayoutChrome(
            widthPt: Double,
            heightPt: Double,
            spec: StyledVisualSpec,
            isFocused: Boolean,
            gradient: Gradient?,
            componentStyle: ComponentStyle?,
            effectiveStyle: ComputedStyle?
        ) {
            lastLayoutWidthPt = widthPt
            lastLayoutHeightPt = heightPt
            lastAppliedSpec = spec
            lastAppliedFocused = isFocused
            lastAppliedGradient = gradient
            lastAppliedRadii = componentStyle?.borderRadius
            lastAppliedShadow = componentStyle?.boxShadow
            lastAppliedBorderTopWidth = effectiveStyle?.borderTopWidth
            lastAppliedBorderBottomWidth = effectiveStyle?.borderBottomWidth
            lastAppliedBorderLeftWidth = effectiveStyle?.borderLeftWidth
            lastAppliedBorderRightWidth = effectiveStyle?.borderRightWidth
            lastAppliedBorderColor = effectiveStyle?.borderColor
            lastAppliedBorderTopColor = effectiveStyle?.borderTopColor
            lastAppliedBorderBottomColor = effectiveStyle?.borderBottomColor
            lastAppliedBorderLeftColor = effectiveStyle?.borderLeftColor
            lastAppliedBorderRightColor = effectiveStyle?.borderRightColor
        }
    }

    fun applyLayerChrome(
        view: UIView,
        spec: StyledVisualSpec,
        isFocused: Boolean = false,
        componentStyle: ComponentStyle? = null,
        chromeState: ChromeLayersState? = null,
        clearNullBackground: Boolean = false
    ) {
        if (spec.backgroundColor != null) {
            view.backgroundColor = spec.backgroundColor!!.toUiColor()
        } else if (clearNullBackground && spec.backgroundGradient == null) {
            view.backgroundColor = null
        }

        val boundsW = view.bounds.useContents { size.width }
        val boundsH = view.bounds.useContents { size.height }
        val cornerRadii = componentStyle?.borderRadius
        val fallbackRadius = spec.borderRadiusPx ?: 0f
        val clipsHint = if (cornerRadii != null || spec.borderRadiusPx != null) {
            val resolvedRadii = AppleStyledSurfaceHelper.resolveCornerRadiiPx(
                radii = cornerRadii,
                fallbackUniformPx = fallbackRadius,
                width = boundsW,
                height = boundsH
            )
            resolvedRadii.any { it > 0.0 }
        } else {
            null
        }
        if (clipsHint != null) {
            view.clipsToBounds = clipsHint
        }
        if (boundsW > 0.0 && boundsH > 0.0) {
            AppleStyledSurfaceHelper.applyLayerCornerRadii(
                layer = view.layer,
                radii = cornerRadii,
                fallbackUniformPx = fallbackRadius,
                boundsWidth = boundsW,
                boundsHeight = boundsH,
                clipsToBounds = clipsHint,
                topLeftIsMinY = true
            )
        } else if (cornerRadii != null || spec.borderRadiusPx != null) {
            val resolveCtx = UikitEnvironment.resolveContext(referenceBasisPx = boundsW.toFloat())
            val tl = (cornerRadii?.topLeft?.resolvePx(resolveCtx) ?: fallbackRadius).coerceAtLeast(0f).toDouble()
            val tr = (cornerRadii?.topRight?.resolvePx(resolveCtx) ?: fallbackRadius).coerceAtLeast(0f).toDouble()
            val br = (cornerRadii?.bottomRight?.resolvePx(resolveCtx) ?: fallbackRadius).coerceAtLeast(0f).toDouble()
            val bl = (cornerRadii?.bottomLeft?.resolvePx(resolveCtx) ?: fallbackRadius).coerceAtLeast(0f).toDouble()
            val preRadius = maxOf(tl, maxOf(tr, maxOf(br, bl)))
            view.layer.cornerRadius = preRadius
            if (preRadius > 0.0) {
                view.clipsToBounds = true
                view.layer.masksToBounds = true
            }
        } else {
            AppleStyledSurfaceHelper.applyLayerCornerRadii(
                layer = view.layer,
                radii = null,
                fallbackUniformPx = 0f,
                boundsWidth = 0.0,
                boundsHeight = 0.0,
                clipsToBounds = clipsHint,
                topLeftIsMinY = true
            )
        }

        val focusRingColor = spec.focusRingColor.takeIf { isFocused }
        val borderColor = focusRingColor ?: spec.borderColor
        val targetBorderWidth = when {
            focusRingColor != null -> (spec.focusRingWidthPx ?: 2f).coerceAtLeast(1f)
            spec.borderWidthPx != null -> spec.borderWidthPx
            else -> 0f
        }
        val nextBorder = AppleStyledSurfaceHelper.applyBorderLayer(
            hostLayer = view.layer,
            existingBorderLayer = chromeState?.borderLayer,
            boundsWidth = boundsW,
            boundsHeight = boundsH,
            borderColor = borderColor,
            borderWidthPx = targetBorderWidth,
            borderStyle = spec.borderStyle,
            radii = cornerRadii,
            fallbackUniformPx = fallbackRadius,
            topLeftIsMinY = true
        )
        chromeState?.borderLayer = nextBorder

        if (chromeState != null) {
            chromeState.focusRingLayer = AppleStyledSurfaceHelper.applyFocusRingLayer(
                hostLayer = view.layer,
                existingRingLayer = chromeState.focusRingLayer,
                isFocused = isFocused && spec.focusRingColor != null && spec.borderColor != null,
                ringColor = spec.focusRingColor,
                ringWidthPx = spec.focusRingWidthPx,
                boundsWidth = boundsW,
                boundsHeight = boundsH,
                radii = cornerRadii,
                fallbackUniformPx = fallbackRadius,
                topLeftIsMinY = true
            )
        }

        val firstShadow = componentStyle?.boxShadow?.shadows?.firstOrNull()
        AppleStyledSurfaceHelper.applyLayerShadow(
            layer = view.layer,
            shadow = firstShadow,
            fallbackColor = spec.boxShadowColor,
            fallbackBlurPx = spec.boxShadowBlurPx,
            topLeftIsMinY = true
        )
    }

    fun applySideBorders(
        view: UIView,
        style: ComputedStyle,
        existingLayers: MutableList<CALayer>
    ) {
        val bw = view.bounds.useContents { size.width }
        val bh = view.bounds.useContents { size.height }
        val hasAnySideSpec = style.borderTopWidth != null ||
            style.borderBottomWidth != null ||
            style.borderLeftWidth != null ||
            style.borderRightWidth != null
        if (bw <= 0.0 || bh <= 0.0 || !hasAnySideSpec) {
            if (existingLayers.isNotEmpty()) {
                CATransaction.begin()
                CATransaction.setDisableActions(true)
                try {
                    for (layer in existingLayers) {
                        layer.removeFromSuperlayer()
                    }
                    existingLayers.clear()
                } finally {
                    CATransaction.commit()
                }
            }
            return
        }
        val ctx = UikitEnvironment.resolveContext(referenceBasisPx = bw.toFloat())
        val fallbackColor = style.borderColor
        var usedCount = 0
        var txStarted = false
        fun ensureTransaction() {
            if (!txStarted) {
                CATransaction.begin()
                CATransaction.setDisableActions(true)
                txStarted = true
            }
        }
        fun upsertSide(x: Double, y: Double, w: Double, h: Double, color: RgbaColor?) {
            if (w <= 0.0 || h <= 0.0 || color == null) return
            ensureTransaction()
            val sideLayer = if (usedCount < existingLayers.size) {
                existingLayers[usedCount]
            } else {
                CALayer().also { existingLayers += it }
            }
            usedCount++
            sideLayer.frame = CGRectMake(x, y, w, h)
            sideLayer.backgroundColor = color.toCgColor()
            if (!sameObjCObject(sideLayer.superlayer, view.layer)) {
                view.layer.addSublayer(sideLayer)
            }
        }
        try {
            style.borderTopWidth?.resolvePx(ctx)?.toDouble()?.takeIf { it > 0.0 }?.let { w ->
                upsertSide(0.0, 0.0, bw, w, style.borderTopColor ?: fallbackColor)
            }
            style.borderBottomWidth?.resolvePx(ctx)?.toDouble()?.takeIf { it > 0.0 }?.let { w ->
                upsertSide(0.0, (bh - w).coerceAtLeast(0.0), bw, w, style.borderBottomColor ?: fallbackColor)
            }
            style.borderLeftWidth?.resolvePx(ctx)?.toDouble()?.takeIf { it > 0.0 }?.let { w ->
                upsertSide(0.0, 0.0, w, bh, style.borderLeftColor ?: fallbackColor)
            }
            style.borderRightWidth?.resolvePx(ctx)?.toDouble()?.takeIf { it > 0.0 }?.let { w ->
                upsertSide((bw - w).coerceAtLeast(0.0), 0.0, w, bh, style.borderRightColor ?: fallbackColor)
            }
            while (existingLayers.size > usedCount) {
                ensureTransaction()
                existingLayers.removeAt(existingLayers.lastIndex).removeFromSuperlayer()
            }
        } finally {
            if (txStarted) {
                CATransaction.commit()
            }
        }
    }

    fun applyGradientLayer(
        view: UIView,
        existingLayer: CAGradientLayer?,
        gradient: Gradient?
    ): CAGradientLayer? {
        val boundsW = view.bounds.useContents { size.width }
        val boundsH = view.bounds.useContents { size.height }
        return AppleStyledSurfaceHelper.applyGradientLayer(
            hostLayer = view.layer,
            existingLayer = existingLayer,
            gradient = gradient,
            boundsWidth = boundsW,
            boundsHeight = boundsH,
            cornerRadius = view.layer.cornerRadius,
            maskedCorners = view.layer.maskedCorners,
            topLeftIsMinY = true
        )
    }
}
