@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package com.nexustools.genericui.ios

import com.nexustools.genericui.enums.bootstrap.BootstrapType
import com.nexustools.genericui.enums.ui.ThemeMode
import com.nexustools.genericui.ios.UikitGeometryAndColorUtil.toUiColor
import com.nexustools.genericui.style.theme.SystemThemeDetector
import kotlinx.cinterop.CValue
import platform.CoreGraphics.CGRect
import platform.CoreGraphics.CGRectMake
import platform.QuartzCore.kCACornerCurveContinuous
import platform.UIKit.UIBlurEffect
import platform.UIKit.UIBlurEffectStyle
import platform.UIKit.UIColor
import platform.UIKit.UICornerConfiguration
import platform.UIKit.UICornerRadius
import platform.UIKit.UIGlassEffect
import platform.UIKit.UIGlassEffectStyle
import platform.UIKit.UIView
import platform.UIKit.UIViewAutoresizingFlexibleHeight
import platform.UIKit.UIViewAutoresizingFlexibleWidth
import platform.UIKit.UIVisualEffectView

/**
 * Native iOS/iPadOS Liquid Glass `Card` container backed by [UikitFlexContainerView] and a
 * pinned background `UIVisualEffectView` (`UIGlassEffect` on 26+, `UIBlurEffectStyleSystemMaterial`
 * pre-26), supporting semantic [BootstrapType] glass tinting while ignoring unsupported CSS
 * aesthetic overrides outside Alien (`StyleEngineMode.CUSTOM`).
 */
internal class IosCardImpl(
    frame: CValue<CGRect> = CGRectMake(0.0, 0.0, 0.0, 0.0),
    classPrefix: String = "card",
    tagName: String = "genericui:card"
) : IosContainerImpl(
    frame = frame,
    classPrefix = classPrefix,
    tagName = tagName
) {

    override val allowsAestheticStyleSkinning: Boolean
        get() = super.allowsAestheticStyleSkinning

    internal val effectView: UIVisualEffectView = UIVisualEffectView(effect = null).apply {
        setFrame(this@IosCardImpl.uiView.bounds)
        userInteractionEnabled = false
        autoresizingMask = UIViewAutoresizingFlexibleWidth or UIViewAutoresizingFlexibleHeight
        layer.zPosition = -1000.0
        if (UikitEnvironment.supportsLiquidGlassEffect()) {
            cornerConfiguration = UICornerConfiguration.configurationWithRadius(
                UICornerRadius.fixedRadius(CARD_CORNER_RADIUS_PT)
            )
            layer.cornerRadius = 0.0
            clipsToBounds = false
        } else {
            layer.cornerRadius = CARD_CORNER_RADIUS_PT
            layer.cornerCurve = kCACornerCurveContinuous
            clipsToBounds = true
        }
    }

    private var fallbackTintOverlayView: UIView? = null
    private val systemThemeListener: (ThemeMode) -> Unit = {
        UikitEnvironment.runOnUiKitMain {
            if (!isDisposed) refreshCardEffect()
        }
    }

    init {
        val flexHost = uiView as UikitFlexContainerView
        flexHost.insertSubview(effectView, atIndex = 0L)
        flexHost.backdropChromeView = effectView
        flexHost.onLayoutSubviewsCallback = {
            pinCardEffectChrome()
        }
        SystemThemeDetector.addSystemThemeListener(systemThemeListener)
        refreshCardEffect()
    }

    private fun pinCardEffectChrome() {
        val flexHost = uiView as UikitFlexContainerView
        if (!sameObjCObject(effectView.superview, flexHost)) {
            flexHost.insertSubview(effectView, atIndex = 0L)
        } else if (!sameObjCObject(flexHost.subviews.firstOrNull(), effectView)) {
            flexHost.sendSubviewToBack(effectView)
        }
        effectView.setFrame(flexHost.bounds)
        effectView.layer.zPosition = -1000.0
        if (!allowsAestheticStyleSkinning) {
            uiView.clipsToBounds = false
            if (UikitEnvironment.supportsLiquidGlassEffect()) {
                effectView.cornerConfiguration = UICornerConfiguration.configurationWithRadius(
                    UICornerRadius.fixedRadius(CARD_CORNER_RADIUS_PT)
                )
                effectView.layer.cornerRadius = 0.0
                effectView.clipsToBounds = false
            } else {
                effectView.layer.cornerRadius = CARD_CORNER_RADIUS_PT
                effectView.layer.cornerCurve = kCACornerCurveContinuous
                effectView.clipsToBounds = true
                fallbackTintOverlayView?.setFrame(effectView.contentView.bounds)
            }
        }
    }

    private fun resolveSemanticCardColor(): UIColor? {
        val effType = getBackgroundTypeInternal()?.takeIf { it != BootstrapType.NONE }
            ?: getTypeInternal()?.takeIf { it != BootstrapType.NONE }
            ?: return null
        return UikitGeometryAndColorUtil.resolveBootstrapColor(effType)?.toUiColor()
    }

    private fun ensureFallbackTintOverlayView(): UIView {
        return fallbackTintOverlayView ?: UIView(frame = effectView.contentView.bounds).apply {
            userInteractionEnabled = false
            autoresizingMask = UIViewAutoresizingFlexibleWidth or UIViewAutoresizingFlexibleHeight
            effectView.contentView.addSubview(this)
            fallbackTintOverlayView = this
        }
    }

    internal fun refreshCardEffect() {
        val customSkinning = allowsAestheticStyleSkinning
        effectView.hidden = customSkinning
        if (customSkinning) {
            fallbackTintOverlayView?.hidden = true
            return
        }
        uiView.backgroundColor = null
        uiView.layer.borderWidth = 0.0
        uiView.layer.borderColor = null

        val semColor = resolveSemanticCardColor()
        if (UikitEnvironment.supportsLiquidGlassEffect()) {
            val glass = UIGlassEffect.effectWithStyle(UIGlassEffectStyle.UIGlassEffectStyleRegular)
            glass.interactive = false
            glass.tintColor = semColor?.colorWithAlphaComponent(0.28)
            effectView.effect = glass
            fallbackTintOverlayView?.hidden = true
        } else {
            effectView.effect = UIBlurEffect.effectWithStyle(UIBlurEffectStyle.UIBlurEffectStyleSystemMaterial)
            if (semColor != null) {
                val overlay = ensureFallbackTintOverlayView()
                overlay.setFrame(effectView.contentView.bounds)
                overlay.backgroundColor = semColor.colorWithAlphaComponent(0.14)
                overlay.hidden = false
            } else {
                fallbackTintOverlayView?.hidden = true
            }
        }
        pinCardEffectChrome()
    }

    override fun onBootstrapAppearanceChanged() {
        if (allowsAestheticStyleSkinning) {
            super.onBootstrapAppearanceChanged()
        }
        refreshCardEffect()
    }

    override fun onStyleEngineModeChanged() {
        super.onStyleEngineModeChanged()
        refreshCardEffect()
    }

    override fun onGlassSurfaceAppearanceChanged() {
        // IosCardImpl owns its dedicated Liquid Glass effectView chrome.
        refreshCardEffect()
    }

    override fun onContainerLayoutSubviews() {
        // Handled by pinCardEffectChrome via flexHost.onLayoutSubviewsCallback.
    }

    override fun onThemeChanged() {
        super.onThemeChanged()
        if (allowsAestheticStyleSkinning) {
            super.onBootstrapAppearanceChanged()
        }
        refreshCardEffect()
    }

    override fun dispose() {
        SystemThemeDetector.removeSystemThemeListener(systemThemeListener)
        (uiView as? UikitFlexContainerView)?.onLayoutSubviewsCallback = null
        super.dispose()
    }

    private companion object {
        const val CARD_CORNER_RADIUS_PT: Double = 16.0
    }
}
