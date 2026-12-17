@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package com.nexustools.genericui.ios

import com.nexustools.genericui.component.shell.Application
import com.nexustools.genericui.enums.bootstrap.BorderRadiusStyle
import com.nexustools.genericui.enums.bootstrap.BootstrapSize
import com.nexustools.genericui.enums.bootstrap.BootstrapType
import com.nexustools.genericui.enums.ui.GlassSurfaceStyle
import com.nexustools.genericui.enums.ui.ThemeMode
import com.nexustools.genericui.geometry.EdgeInsets
import com.nexustools.genericui.image.ImageDecodeOptions
import com.nexustools.genericui.image.ImageLoader
import com.nexustools.genericui.ios.UikitGeometryAndColorUtil.toUiColor
import com.nexustools.genericui.nativeimpl.action.ButtonNativeImpl
import com.nexustools.genericui.resources.ResourceID
import com.nexustools.genericui.resources.ResourceResolver
import com.nexustools.genericui.style.color.BootstrapColorPalette
import com.nexustools.genericui.style.theme.ThemeConfig
import com.nexustools.genericui.style.theme.SystemThemeDetector
import platform.UIKit.NSLineBreakByTruncatingTail
import platform.UIKit.NSDirectionalEdgeInsetsMake
import platform.UIKit.UIButton
import platform.UIKit.UIButtonConfiguration
import platform.UIKit.UIButtonConfigurationCornerStyleCapsule
import platform.UIKit.UIButtonConfigurationCornerStyleDynamic
import platform.UIKit.UIButtonConfigurationSize
import platform.UIKit.UIColor
import platform.UIKit.UIControlEventTouchUpInside
import platform.UIKit.UIControlStateNormal
import platform.UIKit.UIEdgeInsetsMake
import platform.UIKit.UIImage
import platform.UIKit.UIImageRenderingMode
import platform.UIKit.UIUserInterfaceStyle
import platform.UIKit.setContentEdgeInsets
import kotlin.math.roundToInt

/**
 * Native iOS/iPadOS `UIButton` implementation of [ButtonNativeImpl].
 *
 * - On iOS/iPadOS 26+, renders genuine Apple Liquid Glass configurations
 *   (`glassButtonConfiguration` for default/outline and `prominentGlassButtonConfiguration`
 *   for semantic filled buttons) and `plainButtonConfiguration` for `LINK`.
 * - Pre-26 falls back to unmodified `UIButtonTypeSystem` (`configuration = null`) for `NONE`
 *   and `filledButtonConfiguration` / `plainButtonConfiguration` for semantic/outline/link.
 * - Uses [UikitNativeButton] for deterministic `sizeThatFits`, balanced per-size `contentInsets`,
 *   and safe minimum width/height floors without synchronous `layoutIfNeeded()` storms.
 */
internal class IosButtonImpl(
    classPrefix: String = "btn",
    val button: UIButton = UikitNativeButton()
) : IosBaseNativeImpl(
    nativeWidget = UikitViewHandle(button),
    componentClassPrefix = classPrefix
), ButtonNativeImpl<UikitViewHandle> {

    private data class ButtonAppearanceSnapshot(
        val buttonText: String,
        val buttonIcon: String?,
        val buttonIconRes: ResourceID?,
        val hasLoadedIconImage: Boolean,
        val tintImageToTheme: Boolean,
        val type: BootstrapType,
        val outline: Boolean,
        val borderRadius: BorderRadiusStyle?,
        val size: BootstrapSize?,
        val customPad: EdgeInsets,
        val darkMode: Boolean,
        val themeConfig: ThemeConfig,
        val useLiquidGlass: Boolean,
        val allowAesthetic: Boolean,
        val glassStyle: GlassSurfaceStyle,
        val glassCornerRadiusPx: Float?
    )

    private var buttonText: String = ""
    private var buttonIcon: String? = null
    private var buttonIconRes: ResourceID? = null
    private var buttonIconUiImage: UIImage? = null
    private var tintImageToTheme: Boolean = true
    private var iconLoadGeneration: Int = 0
    private var lastAppearanceSnapshot: ButtonAppearanceSnapshot? = null
    private var glassSurfaceController: UikitGlassSurfaceController? = null
    private val defaultTintColor = button.tintColor
    private val defaultTitleColor = button.titleColorForState(UIControlStateNormal)
    private val systemThemeListener: (ThemeMode) -> Unit = {
        UikitEnvironment.runOnUiKitMain {
            if (!isDisposed) {
                lastAppearanceSnapshot = null
                applyButtonAppearance()
            }
        }
    }

    init {
        button.addTarget(
            target = actionTarget,
            action = UikitControlActionTarget.SEL_PRIMARY_ACTION,
            forControlEvents = UIControlEventTouchUpInside
        )
        SystemThemeDetector.addSystemThemeListener(systemThemeListener)
        applyButtonAppearance()
    }

    override fun setText(text: String) {
        if (buttonText == text) return
        buttonText = text
        applyButtonAppearance()
    }

    override fun getText(): String = buttonText

    override fun setIcon(icon: String?) {
        if (buttonIcon == icon && buttonIconRes == null) return
        buttonIconRes = null
        buttonIcon = icon
        val gen = ++iconLoadGeneration
        buttonIconUiImage = UikitGeometryAndColorUtil.decodeButtonIconImage(
            icon = icon,
            sizePt = 16f,
            tintToTheme = tintImageToTheme,
            onAsyncLoaded = { loadedImg ->
                if (!isDisposed && iconLoadGeneration == gen && buttonIconRes == null && buttonIcon == icon) {
                    buttonIconUiImage = loadedImg
                    lastAppearanceSnapshot = null
                    applyButtonAppearance()
                }
            }
        )
        lastAppearanceSnapshot = null
        applyButtonAppearance()
    }

    override fun setIconResource(resId: ResourceID?) {
        buttonIconRes = resId
        buttonIcon = resId?.let { ResourceResolver.getUrl(it).takeIf { u -> u.isNotBlank() } }
        ++iconLoadGeneration
        val scale = UikitEnvironment.mainScreenScale().coerceAtLeast(1f)
        val px = (16f * scale).roundToInt().coerceAtLeast(16)
        val renderingMode = if (tintImageToTheme) {
            UIImageRenderingMode.UIImageRenderingModeAlwaysTemplate
        } else {
            UIImageRenderingMode.UIImageRenderingModeAlwaysOriginal
        }
        buttonIconUiImage = resId?.let { id ->
            ResourceResolver.getBytes(id)?.takeIf { it.isNotEmpty() }?.let { bytes ->
                ImageLoader.loadFromBytes(bytes, ImageDecodeOptions(targetWidth = px, targetHeight = px, antialiasing = true))
                    .let { UikitGeometryAndColorUtil.imageBufferToUiImage(it, scale.toDouble()) }
                    ?.imageWithRenderingMode(renderingMode)
            } ?: UikitGeometryAndColorUtil.decodeButtonIconImage(id.name, sizePt = 16f, tintToTheme = tintImageToTheme)
        }
        lastAppearanceSnapshot = null
        applyButtonAppearance()
    }

    override fun setTintImageToTheme(tintToTheme: Boolean) {
        if (tintImageToTheme == tintToTheme) return
        tintImageToTheme = tintToTheme
        val renderingMode = if (tintToTheme) {
            UIImageRenderingMode.UIImageRenderingModeAlwaysTemplate
        } else {
            UIImageRenderingMode.UIImageRenderingModeAlwaysOriginal
        }
        buttonIconUiImage = buttonIconUiImage?.imageWithRenderingMode(renderingMode)
        lastAppearanceSnapshot = null
        applyButtonAppearance()
    }

    override fun getIcon(): String? = buttonIcon

    override fun isIconOnly(): Boolean = buttonText.isEmpty() && (buttonIconRes != null || !buttonIcon.isNullOrEmpty())

    override fun applyPaddingInternal(padding: EdgeInsets) {
        super.applyPaddingInternal(padding)
        if (!isApplyingBootstrapBatch) applyButtonAppearance()
    }

    override fun applyComputedStyle(style: com.nexustools.genericui.style.css.ComputedStyle) {
        super.applyComputedStyle(style)
        applyButtonAppearance()
    }

    override fun applyComponentStyle(style: com.nexustools.genericui.style.css.ComponentStyle) {
        super<IosBaseNativeImpl>.applyComponentStyle(style)
        applyButtonAppearance()
    }

    override fun applyBorderRadiusInternal(radius: BorderRadiusStyle?) {
        super.applyBorderRadiusInternal(radius)
        if (!isApplyingBootstrapBatch) applyButtonAppearance()
    }

    override fun onStyleEngineModeChanged() {
        lastAppearanceSnapshot = null
        super.onStyleEngineModeChanged()
        applyButtonAppearance()
    }

    override fun onThemeChanged() {
        lastAppearanceSnapshot = null
        super<IosBaseNativeImpl>.onThemeChanged()
        applyButtonAppearance()
    }

    override fun onBootstrapAppearanceChanged() {
        applyButtonAppearance()
    }

    override fun onGlassSurfaceAppearanceChanged() {
        lastAppearanceSnapshot = null
        applyButtonAppearance()
    }

    override fun dispose() {
        SystemThemeDetector.removeSystemThemeListener(systemThemeListener)
        glassSurfaceController?.clear()
        glassSurfaceController = null
        super.dispose()
    }

    private fun isDarkModeActive(): Boolean {
        Application.current?.getResolvedTheme()?.let { return it == ThemeMode.DARK }
        val iosMode = IosApplicationImpl.activeInstance?.getThemeMode()
        if (iosMode == ThemeMode.DARK) return true
        if (iosMode == ThemeMode.LIGHT) return false
        return UikitGeometryAndColorUtil.isDarkActive()
    }

    private fun defaultInsetsAndFloorsForSize(size: BootstrapSize?): Triple<EdgeInsets, Double, Double> =
        when (size) {
            BootstrapSize.EXTRA_SMALL -> Triple(EdgeInsets(top = 4, right = 8, bottom = 4, left = 8), 32.0, 28.0)
            BootstrapSize.SMALL -> Triple(EdgeInsets(top = 6, right = 12, bottom = 6, left = 12), 36.0, 32.0)
            BootstrapSize.LARGE, BootstrapSize.EXTRA_LARGE, BootstrapSize.EXTRA_EXTRA_LARGE ->
                Triple(EdgeInsets(top = 12, right = 20, bottom = 12, left = 20), 52.0, 46.0)
            BootstrapSize.MEDIUM, null -> Triple(EdgeInsets(top = 10, right = 16, bottom = 10, left = 16), 44.0, 40.0)
        }

    private fun applyButtonAppearance() {
        val type = getTypeInternal() ?: BootstrapType.NONE
        val outline = isOutlineInternal()
        val borderRadius = getBorderRadiusInternal()
        val bsSize = getSizeInternal()
        val customPad = getPaddingInternal()
        val darkMode = isDarkModeActive()
        val themeConfig = IosApplicationImpl.activeInstance?.getThemeConfig()
            ?: BootstrapColorPalette.activeThemeConfig
        val allowAesthetic = allowsAestheticStyleSkinning
        val useLiquidGlass = !allowAesthetic && UikitEnvironment.supportsLiquidGlassButtonConfiguration()
        val effectiveGlassStyle = if (allowAesthetic) GlassSurfaceStyle.NONE else glassSurfaceStyle
        val effectiveGlassRadiusPx = if (allowAesthetic) null else glassSurfaceCornerRadiusPx

        val snapshot = ButtonAppearanceSnapshot(
            buttonText = buttonText,
            buttonIcon = buttonIcon,
            buttonIconRes = buttonIconRes,
            hasLoadedIconImage = buttonIconUiImage != null,
            tintImageToTheme = tintImageToTheme,
            type = type,
            outline = outline,
            borderRadius = borderRadius,
            size = bsSize,
            customPad = customPad,
            darkMode = darkMode,
            themeConfig = themeConfig,
            useLiquidGlass = useLiquidGlass,
            allowAesthetic = allowAesthetic,
            glassStyle = effectiveGlassStyle,
            glassCornerRadiusPx = effectiveGlassRadiusPx
        )
        if (snapshot == lastAppearanceSnapshot) return
        lastAppearanceSnapshot = snapshot

        val renderingMode = if (tintImageToTheme) {
            UIImageRenderingMode.UIImageRenderingModeAlwaysTemplate
        } else {
            UIImageRenderingMode.UIImageRenderingModeAlwaysOriginal
        }
        val iconImage = buttonIconUiImage?.imageWithRenderingMode(renderingMode)
            ?: if (buttonIconRes == null && !UikitGeometryAndColorUtil.isIconSourceUri(buttonIcon)) {
                UikitGeometryAndColorUtil.systemIconImage(buttonIcon)?.imageWithRenderingMode(renderingMode)
            } else {
                null
            }
        val (defaultInsets, minWidthPt, minHeightPt) = defaultInsetsAndFloorsForSize(bsSize)
        val effectiveInsets = if (customPad != EdgeInsets.ZERO) customPad else defaultInsets
        val iconGap = if (iconImage != null && buttonText.isNotEmpty()) 6.0 else 0.0

        (button as? UikitNativeButton)?.let { nativeBtn ->
            nativeBtn.contentPaddingPt = effectiveInsets
            nativeBtn.preferredWidthPt = minWidthPt
            nativeBtn.preferredHeightPt = minHeightPt
            nativeBtn.titleTextForMeasure = buttonText
            nativeBtn.hasIconForMeasure = iconImage != null
            nativeBtn.iconSizePtForMeasure = if (iconImage != null) 16.0 else 0.0
            nativeBtn.iconPaddingPtForMeasure = iconGap
        }

        if (!useLiquidGlass &&
            effectiveGlassStyle == GlassSurfaceStyle.NONE &&
            type == BootstrapType.NONE &&
            !outline &&
            (borderRadius == null || borderRadius == BorderRadiusStyle.NONE)
        ) {
            glassSurfaceController?.clear()
            button.overrideUserInterfaceStyle = UIUserInterfaceStyle.UIUserInterfaceStyleUnspecified
            button.configuration = null
            button.tintColor = defaultTintColor
            if (!allowAesthetic) {
                button.backgroundColor = null
            }
            button.setBackgroundImage(null, forState = UIControlStateNormal)
            button.setTitle(buttonText, forState = UIControlStateNormal)
            button.setImage(iconImage, forState = UIControlStateNormal)
            button.setTitleColor(defaultTitleColor ?: defaultTintColor, forState = UIControlStateNormal)
            button.titleLabel?.numberOfLines = 1L
            button.titleLabel?.lineBreakMode = NSLineBreakByTruncatingTail
            button.setContentEdgeInsets(
                UIEdgeInsetsMake(
                    effectiveInsets.top.toDouble(),
                    effectiveInsets.left.toDouble(),
                    effectiveInsets.bottom.toDouble(),
                    effectiveInsets.right.toDouble()
                )
            )
            invalidateUikitLayoutHierarchy(button)
            return
        }

        val config = when {
            type == BootstrapType.LINK -> {
                button.overrideUserInterfaceStyle = UIUserInterfaceStyle.UIUserInterfaceStyleUnspecified
                val linkColor = BootstrapColorPalette.resolveColor(BootstrapType.PRIMARY, darkMode, themeConfig).toUiColor()
                button.tintColor = linkColor
                UIButtonConfiguration.plainButtonConfiguration().apply {
                    baseForegroundColor = linkColor
                }
            }
            outline -> {
                button.overrideUserInterfaceStyle = UIUserInterfaceStyle.UIUserInterfaceStyleUnspecified
                val accentUiColor = if (type == BootstrapType.NONE) {
                    BootstrapColorPalette.resolveForegroundOn(BootstrapType.NONE, darkMode, themeConfig).toUiColor()
                } else {
                    BootstrapColorPalette.resolveColor(type, darkMode, themeConfig).toUiColor()
                }
                button.tintColor = accentUiColor
                if (useLiquidGlass) {
                    UIButtonConfiguration.glassButtonConfiguration().apply {
                        baseForegroundColor = accentUiColor
                    }
                } else {
                    UIButtonConfiguration.plainButtonConfiguration().apply {
                        baseForegroundColor = accentUiColor
                        val bg = background
                        bg.strokeColor = accentUiColor
                        bg.strokeWidth = 1.5
                        bg.backgroundColor = UIColor.clearColor
                        background = bg
                    }
                }
            }
            type == BootstrapType.NONE -> {
                button.overrideUserInterfaceStyle = UIUserInterfaceStyle.UIUserInterfaceStyleUnspecified
                button.tintColor = defaultTintColor
                if (useLiquidGlass) {
                    if (effectiveGlassStyle == GlassSurfaceStyle.CLEAR &&
                        UikitEnvironment.supportsClearGlassButtonConfiguration()
                    ) {
                        UIButtonConfiguration.clearGlassButtonConfiguration()
                    } else {
                        UIButtonConfiguration.glassButtonConfiguration()
                    }
                } else if (effectiveGlassStyle != GlassSurfaceStyle.NONE) {
                    val fgUiColor = BootstrapColorPalette.resolveForegroundOn(BootstrapType.NONE, darkMode, themeConfig).toUiColor()
                    UIButtonConfiguration.plainButtonConfiguration().apply {
                        baseForegroundColor = fgUiColor
                    }
                } else {
                    val fgUiColor = BootstrapColorPalette.resolveForegroundOn(BootstrapType.NONE, darkMode, themeConfig).toUiColor()
                    UIButtonConfiguration.grayButtonConfiguration().apply {
                        baseForegroundColor = fgUiColor
                    }
                }
            }
            else -> {
                val bgUiColor = BootstrapColorPalette.resolveColor(type, darkMode, themeConfig).toUiColor()
                val fgRgba = BootstrapColorPalette.resolveForegroundOn(type, darkMode, themeConfig)
                val fgUiColor = fgRgba.toUiColor()
                button.tintColor = bgUiColor
                if (useLiquidGlass) {
                    val wantsDarkForeground = ThemeConfig.srgbRelativeLuminance(fgRgba) < 0.25
                    button.overrideUserInterfaceStyle = if (wantsDarkForeground) {
                        UIUserInterfaceStyle.UIUserInterfaceStyleLight
                    } else {
                        UIUserInterfaceStyle.UIUserInterfaceStyleUnspecified
                    }
                    UIButtonConfiguration.prominentGlassButtonConfiguration().apply {
                        baseBackgroundColor = bgUiColor
                        baseForegroundColor = fgUiColor
                    }
                } else {
                    button.overrideUserInterfaceStyle = UIUserInterfaceStyle.UIUserInterfaceStyleUnspecified
                    UIButtonConfiguration.filledButtonConfiguration().apply {
                        baseBackgroundColor = bgUiColor
                        baseForegroundColor = fgUiColor
                    }
                }
            }
        }

        val isCapsuleGlass = effectiveGlassStyle != GlassSurfaceStyle.NONE &&
            effectiveGlassRadiusPx != null &&
            effectiveGlassRadiusPx >= 999f
        config.cornerStyle = if (isCapsuleGlass || borderRadius == BorderRadiusStyle.PILL || borderRadius == BorderRadiusStyle.CIRCLE) {
            UIButtonConfigurationCornerStyleCapsule
        } else {
            UIButtonConfigurationCornerStyleDynamic
        }
        if (effectiveGlassStyle != GlassSurfaceStyle.NONE &&
            effectiveGlassRadiusPx != null &&
            effectiveGlassRadiusPx > 0f &&
            effectiveGlassRadiusPx < 999f
        ) {
            val bg = config.background
            bg.cornerRadius = effectiveGlassRadiusPx.toDouble()
            config.background = bg
        } else if (!useLiquidGlass &&
            borderRadius != null &&
            borderRadius != BorderRadiusStyle.PILL &&
            borderRadius != BorderRadiusStyle.CIRCLE
        ) {
            val bg = config.background
            bg.cornerRadius = UikitGeometryAndColorUtil.resolveBorderRadiusPt(borderRadius)
            config.background = bg
        }
        config.buttonSize = when (bsSize) {
            BootstrapSize.EXTRA_SMALL -> UIButtonConfigurationSize.UIButtonConfigurationSizeMini
            BootstrapSize.SMALL -> UIButtonConfigurationSize.UIButtonConfigurationSizeSmall
            BootstrapSize.LARGE, BootstrapSize.EXTRA_LARGE, BootstrapSize.EXTRA_EXTRA_LARGE ->
                UIButtonConfigurationSize.UIButtonConfigurationSizeLarge
            BootstrapSize.MEDIUM, null -> UIButtonConfigurationSize.UIButtonConfigurationSizeMedium
        }
        config.title = if (buttonText.isEmpty() && iconImage != null) null else buttonText
        config.titleLineBreakMode = NSLineBreakByTruncatingTail
        config.image = iconImage
        if (iconImage != null && buttonText.isNotEmpty()) {
            config.imagePadding = iconGap
        }
        config.contentInsets = NSDirectionalEdgeInsetsMake(
            effectiveInsets.top.toDouble(),
            effectiveInsets.left.toDouble(),
            effectiveInsets.bottom.toDouble(),
            effectiveInsets.right.toDouble()
        )

        button.setBackgroundImage(null, forState = UIControlStateNormal)
        if (!allowAesthetic) {
            button.backgroundColor = null
        }
        button.configuration = config
        button.setNeedsUpdateConfiguration()
        if (!useLiquidGlass && effectiveGlassStyle != GlassSurfaceStyle.NONE) {
            val ctrl = glassSurfaceController ?: UikitGlassSurfaceController(button).also {
                glassSurfaceController = it
            }
            ctrl.apply(effectiveGlassStyle, effectiveGlassRadiusPx, isCustomStyleEngine = false)
        } else {
            glassSurfaceController?.clear()
        }
        invalidateUikitLayoutHierarchy(button)
    }
}
