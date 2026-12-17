@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package com.nexustools.genericui.ios

import com.nexustools.genericui.enums.ui.GlassSurfaceStyle
import kotlinx.cinterop.useContents
import platform.QuartzCore.kCACornerCurveContinuous
import platform.UIKit.UIBlurEffect
import platform.UIKit.UIBlurEffectStyle
import platform.UIKit.UIButton
import platform.UIKit.UIColor
import platform.UIKit.UICornerConfiguration
import platform.UIKit.UICornerRadius
import platform.UIKit.UIGlassEffect
import platform.UIKit.UIGlassEffectStyle
import platform.UIKit.UIView
import platform.UIKit.UIViewAutoresizingFlexibleHeight
import platform.UIKit.UIViewAutoresizingFlexibleWidth
import platform.UIKit.UIVisualEffectView
import kotlin.math.min

/**
 * Shared native Liquid Glass (`UIVisualEffectView` + `UIGlassEffect` on iOS/iPadOS 26+,
 * `UIBlurEffectStyleSystemThinMaterial` pre-26) backdrop controller for containers and buttons.
 */
internal class UikitGlassSurfaceController(
    private val hostView: UIView
) {
    internal var effectView: UIVisualEffectView? = null
        private set

    private var activeStyle: GlassSurfaceStyle = GlassSurfaceStyle.NONE
    private var activeCornerRadiusPx: Float? = null
    private var activeCustomEngine: Boolean = false

    val isActive: Boolean
        get() = effectView != null

    fun apply(
        style: GlassSurfaceStyle,
        cornerRadiusPx: Float?,
        isCustomStyleEngine: Boolean
    ) {
        activeStyle = style
        activeCornerRadiusPx = cornerRadiusPx
        activeCustomEngine = isCustomStyleEngine

        if (style == GlassSurfaceStyle.NONE || isCustomStyleEngine) {
            clear()
            return
        }

        val view = effectView ?: UIVisualEffectView(effect = null).apply {
            userInteractionEnabled = false
            autoresizingMask = UIViewAutoresizingFlexibleWidth or UIViewAutoresizingFlexibleHeight
            layer.zPosition = -1000.0
            effectView = this
        }

        if (!sameObjCObject(view.superview, hostView)) {
            hostView.insertSubview(view, atIndex = 0L)
        } else if (!sameObjCObject(hostView.subviews.firstOrNull(), view)) {
            hostView.sendSubviewToBack(view)
        }
        if (hostView is UikitFlexContainerView) {
            hostView.backdropChromeView = view
        }

        if (UikitEnvironment.supportsLiquidGlassEffect()) {
            val glassStyle = when (style) {
                GlassSurfaceStyle.CLEAR -> UIGlassEffectStyle.UIGlassEffectStyleClear
                GlassSurfaceStyle.REGULAR,
                GlassSurfaceStyle.SUBTLE,
                GlassSurfaceStyle.NONE -> UIGlassEffectStyle.UIGlassEffectStyleRegular
            }
            val glass = UIGlassEffect.effectWithStyle(glassStyle)
            glass.interactive = hostView is UIButton
            glass.tintColor = if (style == GlassSurfaceStyle.SUBTLE) {
                UIColor.clearColor
            } else {
                null
            }
            view.effect = glass
            hostView.clipsToBounds = false
            hostView.layer.masksToBounds = false
        } else {
            view.effect = UIBlurEffect.effectWithStyle(
                UIBlurEffectStyle.UIBlurEffectStyleSystemThinMaterial
            )
        }

        refreshLayout()
    }

    fun refreshLayout() {
        val view = effectView ?: return
        if (activeStyle == GlassSurfaceStyle.NONE || activeCustomEngine) {
            clear()
            return
        }
        if (!sameObjCObject(view.superview, hostView)) {
            hostView.insertSubview(view, atIndex = 0L)
        } else if (!sameObjCObject(hostView.subviews.firstOrNull(), view)) {
            hostView.sendSubviewToBack(view)
        }
        view.setFrame(hostView.bounds)
        view.layer.zPosition = -1000.0

        val (bw, bh) = hostView.bounds.useContents { size.width to size.height }
        val cr = activeCornerRadiusPx
        val isCapsule = cr != null && cr >= CAPSULE_RADIUS_THRESHOLD_PX
        val fixedRadiusPt = when {
            isCapsule -> if (bw > 0.0 && bh > 0.0) min(bw, bh) / 2.0 else FALLBACK_CAPSULE_HALF_PT
            cr != null && cr > 0f -> cr.toDouble()
            else -> hostView.layer.cornerRadius.coerceAtLeast(0.0)
        }

        if (UikitEnvironment.supportsLiquidGlassEffect()) {
            hostView.clipsToBounds = false
            hostView.layer.masksToBounds = false
            view.cornerConfiguration = if (isCapsule) {
                UICornerConfiguration.capsuleConfiguration()
            } else {
                UICornerConfiguration.configurationWithRadius(
                    UICornerRadius.fixedRadius(fixedRadiusPt.coerceAtLeast(0.0))
                )
            }
            view.layer.cornerRadius = 0.0
            view.clipsToBounds = false
        } else {
            view.layer.cornerRadius = fixedRadiusPt
            view.layer.cornerCurve = kCACornerCurveContinuous
            view.clipsToBounds = fixedRadiusPt > 0.0
        }
    }

    fun clear() {
        val view = effectView ?: return
        if (hostView is UikitFlexContainerView && sameObjCObject(hostView.backdropChromeView, view)) {
            hostView.backdropChromeView = null
        }
        view.removeFromSuperview()
        effectView = null
    }

    private companion object {
        const val CAPSULE_RADIUS_THRESHOLD_PX: Float = 999f
        const val FALLBACK_CAPSULE_HALF_PT: Double = 22.0
    }
}
