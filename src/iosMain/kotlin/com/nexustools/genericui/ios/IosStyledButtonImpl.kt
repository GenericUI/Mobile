@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package com.nexustools.genericui.ios

import com.nexustools.genericui.component.layout.LayoutBackendTarget
import com.nexustools.genericui.enums.bootstrap.FontWeight
import com.nexustools.genericui.enums.bootstrap.TextTransform
import com.nexustools.genericui.enums.css.CssWhiteSpace
import com.nexustools.genericui.enums.ui.GlassSurfaceStyle
import com.nexustools.genericui.enums.ui.ThemeMode
import com.nexustools.genericui.geometry.EdgeInsets
import com.nexustools.genericui.image.ImageDecodeOptions
import com.nexustools.genericui.image.ImageLoader
import com.nexustools.genericui.ios.UikitGeometryAndColorUtil.toUiColor
import com.nexustools.genericui.nativeimpl.action.StyledButtonNativeImpl
import com.nexustools.genericui.resources.ResourceID
import com.nexustools.genericui.resources.ResourceResolver
import com.nexustools.genericui.style.bootstrap.ComponentBootstrap
import com.nexustools.genericui.style.css.ComponentStyle
import com.nexustools.genericui.style.css.ComputedStyle
import com.nexustools.genericui.style.css.StyledVisualSpec
import com.nexustools.genericui.style.gradient.Gradient.Gradient
import com.nexustools.genericui.style.theme.SystemThemeDetector
import com.nexustools.genericui.system.style.StyledWidgetVisualController
import kotlinx.cinterop.CValue
import kotlinx.cinterop.useContents
import platform.CoreGraphics.CGRect
import platform.CoreGraphics.CGRectMake
import platform.CoreGraphics.CGSize
import platform.CoreGraphics.CGSizeMake
import platform.UIKit.NSLineBreakByTruncatingTail
import platform.UIKit.NSLineBreakByWordWrapping
import platform.UIKit.UIButton
import platform.UIKit.UIControlEventTouchUpInside
import platform.UIKit.UIControlStateNormal
import platform.UIKit.UIEdgeInsetsMake
import platform.UIKit.UIImageRenderingMode
import platform.UIKit.UIViewContentMode
import platform.UIKit.setContentEdgeInsets
import platform.UIKit.setImageEdgeInsets
import platform.UIKit.setTitleEdgeInsets
import kotlin.math.max
import kotlin.math.roundToInt

private class UikitStyledButtonView(
    frame: CValue<CGRect> = CGRectMake(0.0, 0.0, 0.0, 0.0)
) : UIButton(frame = frame) {
    var onLayoutSubviewsCallback: (() -> Unit)? = null
    var paddingEdgePt: EdgeInsets = EdgeInsets.ZERO
    var singleLineNoWrap: Boolean = false

    override fun layoutSubviews() {
        super.layoutSubviews()
        onLayoutSubviewsCallback?.invoke()
    }

    override fun didMoveToWindow() {
        super.didMoveToWindow()
        onLayoutSubviewsCallback?.invoke()
    }

    override fun sizeThatFits(size: CValue<CGSize>): CValue<CGSize> {
        val base = super.sizeThatFits(size)
        val padW = (paddingEdgePt.left + paddingEdgePt.right).toDouble()
        val padH = (paddingEdgePt.top + paddingEdgePt.bottom).toDouble()
        val maxInW = size.useContents { width }
        val availW = if (singleLineNoWrap || maxInW >= UIKIT_UNBOUNDED_THRESHOLD_PT) {
            UIKIT_UNBOUNDED_MEASURE_PT
        } else {
            max(1.0, maxInW - padW)
        }
        val titleFit = titleLabel?.sizeThatFits(CGSizeMake(availW, UIKIT_UNBOUNDED_MEASURE_PT))
        val tw = titleFit?.useContents { width } ?: 0.0
        val th = titleFit?.useContents { height } ?: 0.0
        val curImg = imageForState(UIControlStateNormal)
        val imgSize = curImg?.size?.useContents { width to height } ?: (0.0 to 0.0)
        val iconGap = if (curImg != null && (currentTitle?.isNotEmpty() == true)) 6.0 else 0.0
        val totalContentW = tw + imgSize.first + iconGap + padW
        val totalContentH = max(th, imgSize.second) + padH
        return base.useContents {
            CGSizeMake(
                max(totalContentW, if (curImg != null || tw > 0.0) totalContentW else width),
                max(totalContentH, max(height, 24.0))
            )
        }
    }
}

/**
 * Full-fidelity CSS aesthetic UIKit button (`StyledButton`) wrapping a custom `UIButton` with
 * `:system`'s [StyledWidgetVisualController], `:apple`'s [com.nexustools.genericui.apple.style.AppleStyledSurfaceHelper]
 * (via [IosStyledVisualUtil]), normalized linear/radial gradients, state visuals (`base`, `hover`,
 * `focus`, `active`, `disabled`), shadows, borders, and [UikitBackdropBlurController].
 */
internal class IosStyledButtonImpl(
    classPrefix: String = "styled-btn",
    val layoutTarget: LayoutBackendTarget = LayoutBackendTarget.IOS,
    val button: UIButton = UikitStyledButtonView()
) : IosBaseNativeImpl(
    nativeWidget = UikitViewHandle(button),
    componentClassPrefix = classPrefix
), StyledButtonNativeImpl<UikitViewHandle> {

    override val allowsAestheticStyleSkinning: Boolean = true
    override val allowsTypographyStyleOverrides: Boolean = true

    private var buttonText: String = ""
    private var buttonIcon: String? = null
    private var buttonIconRes: ResourceID? = null
    private var tintImageToTheme: Boolean = true
    private var iconLoadGeneration: Int = 0
    private val visualController = StyledWidgetVisualController(
        allowsBootstrapTypeTint = true
    ).apply {
        componentClassPrefix = classPrefix
    }
    private val chromeState = IosStyledVisualUtil.ChromeLayersState()
    internal val backdropController = UikitBackdropBlurController(button)
    private val glassSurfaceController = UikitGlassSurfaceController(button)
    internal val glassBackdropEffectView: platform.UIKit.UIVisualEffectView?
        get() = glassSurfaceController.effectView
    private val systemThemeListener: (ThemeMode) -> Unit = {
        UikitEnvironment.runOnUiKitMain {
            if (!isDisposed) {
                visualController.invalidate()
                applyResolvedVisuals()
            }
        }
    }

    init {
        (button as? UikitStyledButtonView)?.onLayoutSubviewsCallback = {
            refreshChromeAfterLayout()
        }
        button.imageView?.contentMode = UIViewContentMode.UIViewContentModeScaleAspectFit
        button.addTarget(
            target = actionTarget,
            action = UikitControlActionTarget.SEL_PRIMARY_ACTION,
            forControlEvents = UIControlEventTouchUpInside
        )
        actionTarget.onHoveredChanged = { hovered ->
            setHoveredState(hovered)
        }
        SystemThemeDetector.addSystemThemeListener(systemThemeListener)
    }

    private fun renderedTitleText(): String {
        val transform = effectiveMergedStyle().textTransform ?: getTextTransformInternal()
        return when (transform) {
            TextTransform.UPPERCASE -> buttonText.uppercase()
            TextTransform.LOWERCASE -> buttonText.lowercase()
            TextTransform.CAPITALIZE -> buttonText.split(' ').joinToString(" ") { w ->
                w.replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }
            }
            else -> buttonText
        }
    }

    override fun setText(text: String) {
        buttonText = text
        button.setTitle(renderedTitleText(), forState = UIControlStateNormal)
        invalidateUikitLayoutHierarchy(button)
    }

    override fun getText(): String = buttonText

    override fun setIcon(icon: String?) {
        buttonIconRes = null
        buttonIcon = icon
        val gen = ++iconLoadGeneration
        val img = UikitGeometryAndColorUtil.decodeButtonIconImage(
            icon = icon,
            sizePt = 18f,
            tintToTheme = tintImageToTheme,
            onAsyncLoaded = { loadedImg ->
                if (!isDisposed && iconLoadGeneration == gen && buttonIconRes == null && buttonIcon == icon) {
                    button.setImage(loadedImg, forState = UIControlStateNormal)
                    syncIconTitleSpacing()
                    invalidateUikitLayoutHierarchy(button)
                }
            }
        )
        button.setImage(img, forState = UIControlStateNormal)
        syncIconTitleSpacing()
        invalidateUikitLayoutHierarchy(button)
    }

    override fun setIconResource(resId: ResourceID?) {
        buttonIconRes = resId
        buttonIcon = resId?.let { ResourceResolver.getUrl(it).takeIf { u -> u.isNotBlank() } }
        ++iconLoadGeneration
        val scale = UikitEnvironment.mainScreenScale().coerceAtLeast(1f)
        val px = (18f * scale).roundToInt().coerceAtLeast(16)
        val renderingMode = if (tintImageToTheme) {
            UIImageRenderingMode.UIImageRenderingModeAlwaysTemplate
        } else {
            UIImageRenderingMode.UIImageRenderingModeAlwaysOriginal
        }
        val img = resId?.let { id ->
            ResourceResolver.getBytes(id)?.takeIf { it.isNotEmpty() }?.let { bytes ->
                ImageLoader.loadFromBytes(bytes, ImageDecodeOptions(targetWidth = px, targetHeight = px, antialiasing = true))
                    .let { UikitGeometryAndColorUtil.imageBufferToUiImage(it, scale.toDouble()) }
                    ?.imageWithRenderingMode(renderingMode)
            } ?: UikitGeometryAndColorUtil.decodeButtonIconImage(id.name, sizePt = 18f, tintToTheme = tintImageToTheme)
        }
        button.setImage(img, forState = UIControlStateNormal)
        syncIconTitleSpacing()
        invalidateUikitLayoutHierarchy(button)
    }

    override fun setTintImageToTheme(tintToTheme: Boolean) {
        if (tintImageToTheme == tintToTheme) return
        tintImageToTheme = tintToTheme
        val currentImg = button.imageForState(UIControlStateNormal) ?: return
        val renderingMode = if (tintToTheme) {
            UIImageRenderingMode.UIImageRenderingModeAlwaysTemplate
        } else {
            UIImageRenderingMode.UIImageRenderingModeAlwaysOriginal
        }
        button.setImage(currentImg.imageWithRenderingMode(renderingMode), forState = UIControlStateNormal)
        syncIconTitleSpacing()
        invalidateUikitLayoutHierarchy(button)
    }

    private fun syncIconTitleSpacing() {
        val hasIconAndText = button.imageForState(UIControlStateNormal) != null && buttonText.isNotEmpty()
        button.setTitleEdgeInsets(if (hasIconAndText) UIEdgeInsetsMake(0.0, 3.0, 0.0, -3.0) else UIEdgeInsetsMake(0.0, 0.0, 0.0, 0.0))
        button.setImageEdgeInsets(if (hasIconAndText) UIEdgeInsetsMake(0.0, -3.0, 0.0, 3.0) else UIEdgeInsetsMake(0.0, 0.0, 0.0, 0.0))
    }

    override fun getIcon(): String? = buttonIcon

    override fun isIconOnly(): Boolean = buttonText.isEmpty() && (buttonIconRes != null || !buttonIcon.isNullOrEmpty())

    override fun setBaseVisuals(visuals: StyledVisualSpec) {
        syncControllerMetadata()
        visualController.baseVisuals = visuals
        applyResolvedVisuals()
    }

    override fun getBaseVisuals(): StyledVisualSpec = visualController.baseVisuals

    override fun setHoverVisuals(visuals: StyledVisualSpec?) {
        syncControllerMetadata()
        visualController.hoverVisuals = visuals
        applyResolvedVisuals()
    }

    override fun getHoverVisuals(): StyledVisualSpec? = visualController.hoverVisuals

    override fun setFocusVisuals(visuals: StyledVisualSpec?) {
        syncControllerMetadata()
        visualController.focusVisuals = visuals
        applyResolvedVisuals()
    }

    override fun getFocusVisuals(): StyledVisualSpec? = visualController.focusVisuals

    override fun setActiveVisuals(visuals: StyledVisualSpec?) {
        syncControllerMetadata()
        visualController.activeVisuals = visuals
        applyResolvedVisuals()
    }

    override fun getActiveVisuals(): StyledVisualSpec? = visualController.activeVisuals

    override fun setDisabledVisuals(visuals: StyledVisualSpec?) {
        syncControllerMetadata()
        visualController.disabledVisuals = visuals
        applyResolvedVisuals()
    }

    override fun getDisabledVisuals(): StyledVisualSpec? = visualController.disabledVisuals

    override fun setEnabled(enabled: Boolean) {
        super.setEnabled(enabled)
        visualController.enabled = isEnabled()
        if (!enabled) {
            super<IosBaseNativeImpl>.setHoveredState(false)
            super<IosBaseNativeImpl>.setFocusedState(false)
            super<IosBaseNativeImpl>.setActivePressedState(false)
        }
        applyResolvedVisuals()
    }

    override fun setHoveredState(hovered: Boolean) {
        super<IosBaseNativeImpl>.setHoveredState(hovered && isEnabled())
        visualController.hovered = isHoveredState()
        applyResolvedVisuals()
    }

    override fun setFocusedState(focused: Boolean) {
        super<IosBaseNativeImpl>.setFocusedState(focused && isEnabled())
        visualController.focused = isFocusedState()
        applyResolvedVisuals()
    }

    override fun setActivePressedState(active: Boolean) {
        super<IosBaseNativeImpl>.setActivePressedState(active && isEnabled())
        visualController.activePressed = isActivePressedState()
        applyResolvedVisuals()
    }

    override fun applyComponentBootstrap(bootstrap: ComponentBootstrap) {
        super<IosBaseNativeImpl>.applyComponentBootstrap(bootstrap)
    }

    override fun applyFontWeightInternal(weight: FontWeight?) {
        super.applyFontWeightInternal(weight)
        if (!isApplyingBootstrapBatch) {
            applyTypographyFromStyle(effectiveMergedStyle())
        }
    }

    override fun onBootstrapAppearanceChanged() {
        syncControllerMetadata()
        applyResolvedVisuals()
        applyTypographyFromStyle(effectiveMergedStyle())
    }

    override fun applyComputedStyle(style: ComputedStyle) {
        super<IosBaseNativeImpl>.applyComputedStyle(style)
        visualController.lastComputedStyle = style
        applyResolvedVisuals()
    }

    override fun applyComponentStyle(style: ComponentStyle) {
        super<IosBaseNativeImpl>.applyComponentStyle(style)
        visualController.lastComponentStyle = style
        visualController.invalidate()
        applyResolvedVisuals()
    }

    override fun applyBackgroundGradientInternal(gradient: Gradient?) {
        super<IosBaseNativeImpl>.applyBackgroundGradientInternal(gradient)
        chromeState.gradientLayer = IosStyledVisualUtil.applyGradientLayer(
            button,
            chromeState.gradientLayer,
            gradient ?: resolveCurrentVisuals().backgroundGradient
        )
    }

    override fun resolveCurrentVisuals(): StyledVisualSpec {
        syncControllerMetadata()
        return visualController.resolveCurrentVisuals(
            isDarkTheme = UikitGeometryAndColorUtil.isDarkActive(),
            backendTarget = layoutTarget,
            animatedOpacity = activeAnimatedOpacityOrNull()
        )
    }

    override fun applyTypographyFromStyle(style: ComputedStyle) {
        val font = UikitGeometryAndColorUtil.resolveFont(
            sizePt = style.fontSize?.resolvePx(UikitEnvironment.resolveContext())?.toDouble() ?: 15.0,
            weight = getFontWeightInternal(),
            weightNumeric = style.fontWeightNumeric,
            fontFamily = style.fontFamily?.resolvedPrimaryName(),
            italic = UikitGeometryAndColorUtil.fontWeightToCssItalic(style.fontStyle)
        )
        button.titleLabel?.font = font
        val isNowrap = style.whiteSpace == CssWhiteSpace.NOWRAP || effectiveMergedStyle().whiteSpace == CssWhiteSpace.NOWRAP
        (button as? UikitStyledButtonView)?.singleLineNoWrap = isNowrap
        button.titleLabel?.numberOfLines = if (isNowrap) 1L else 0L
        button.titleLabel?.lineBreakMode = if (isNowrap) NSLineBreakByTruncatingTail else NSLineBreakByWordWrapping
        val rendered = renderedTitleText()
        if (button.titleForState(UIControlStateNormal) != rendered) {
            button.setTitle(rendered, forState = UIControlStateNormal)
        }
        style.textColor?.let {
            val c = it.toUiColor()
            button.setTitleColor(c, forState = UIControlStateNormal)
            button.tintColor = c
        }
    }

    private fun syncControllerMetadata() {
        visualController.isCustomStyleEngine = isInCustomStyleEngineSubtree()
        visualController.bootstrapSnapshot = rawBootstrapStyleSnapshot()
        visualController.enabled = isEnabled()
        visualController.hovered = isHoveredState()
        visualController.focused = isFocusedState()
        visualController.activePressed = isActivePressedState()
        visualController.lastComponentStyle = rawLayoutComponentStyle
        visualController.lastComputedStyle = rawLayoutComputedStyle
    }

    override fun onStyleEngineModeChanged() {
        super.onStyleEngineModeChanged()
        applyResolvedVisuals()
    }

    override fun onGlassSurfaceAppearanceChanged() {
        applyResolvedVisuals()
    }

    private fun refreshGlassSurfaceChrome() {
        val useNativeGlass = glassSurfaceStyle != GlassSurfaceStyle.NONE && !isInCustomStyleEngineSubtree()
        if (useNativeGlass) {
            glassSurfaceController.apply(
                style = glassSurfaceStyle,
                cornerRadiusPx = glassSurfaceCornerRadiusPx,
                isCustomStyleEngine = false
            )
        } else {
            glassSurfaceController.clear()
        }
    }

    override fun onThemeChanged() {
        super<IosBaseNativeImpl>.onThemeChanged()
        visualController.invalidate()
        applyResolvedVisuals()
    }

    override fun applyPaddingInternal(padding: EdgeInsets) {
        super.applyPaddingInternal(padding)
        (button as? UikitStyledButtonView)?.paddingEdgePt = padding
        button.setContentEdgeInsets(
            UIEdgeInsetsMake(padding.top.toDouble(), padding.left.toDouble(), padding.bottom.toDouble(), padding.right.toDouble())
        )
        invalidateUikitLayoutHierarchy(button)
    }

    private fun applyResolvedVisuals() {
        val v = resolveCurrentVisuals()
        val effStyle = effectiveMergedStyle()
        val effGradient = v.backgroundGradient ?: getBackgroundGradientInternal()
        IosStyledVisualUtil.applyLayerChrome(
            view = button,
            spec = v,
            isFocused = isFocusedState(),
            componentStyle = visualController.lastComponentStyle,
            chromeState = chromeState,
            clearNullBackground = true
        )
        IosStyledVisualUtil.applySideBorders(button, effStyle, chromeState.sideBorderLayers)
        v.textColor?.let {
            val fg = it.toUiColor()
            button.setTitleColor(fg, forState = UIControlStateNormal)
            button.tintColor = fg
        }
        val rendered = renderedTitleText()
        if (button.titleForState(UIControlStateNormal) != rendered) {
            button.setTitle(rendered, forState = UIControlStateNormal)
        }
        val isNowrap = effStyle.whiteSpace == CssWhiteSpace.NOWRAP
        (button as? UikitStyledButtonView)?.singleLineNoWrap = isNowrap
        button.titleLabel?.numberOfLines = if (isNowrap) 1L else 0L
        button.titleLabel?.lineBreakMode = if (isNowrap) NSLineBreakByTruncatingTail else NSLineBreakByWordWrapping
        if (activeAnimatedOpacityOrNull() == null) {
            v.opacity?.let { applyOpacityInternal(it) }
        }
        val effPad = v.padding ?: getPaddingInternal()
        (button as? UikitStyledButtonView)?.paddingEdgePt = effPad
        button.setContentEdgeInsets(
            UIEdgeInsetsMake(effPad.top.toDouble(), effPad.left.toDouble(), effPad.bottom.toDouble(), effPad.right.toDouble())
        )
        syncIconTitleSpacing()
        invalidateUikitLayoutHierarchy(button)
        chromeState.gradientLayer = IosStyledVisualUtil.applyGradientLayer(
            button,
            chromeState.gradientLayer,
            effGradient
        )
        val (bw, bh) = button.bounds.useContents { size.width to size.height }
        chromeState.recordLayoutChrome(
            widthPt = bw,
            heightPt = bh,
            spec = v,
            isFocused = isFocusedState(),
            gradient = effGradient,
            componentStyle = visualController.lastComponentStyle,
            effectiveStyle = effStyle
        )
        backdropController.apply(
            visuals = v,
            cornerRadiusPt = button.layer.cornerRadius,
            clipsToBounds = button.clipsToBounds,
            effectiveFilter = visualController.resolveEffectiveBackdropFilter(v)
        )
        refreshGlassSurfaceChrome()
    }

    private fun refreshChromeAfterLayout() {
        val v = resolveCurrentVisuals()
        val effStyle = effectiveMergedStyle()
        val effGradient = v.backgroundGradient ?: getBackgroundGradientInternal()
        val (bw, bh) = button.bounds.useContents { size.width to size.height }
        val focusedNow = isFocusedState()
        val unchanged = chromeState.isLayoutChromeUnchanged(
            widthPt = bw,
            heightPt = bh,
            spec = v,
            isFocused = focusedNow,
            gradient = effGradient,
            componentStyle = visualController.lastComponentStyle,
            effectiveStyle = effStyle
        )
        if (!unchanged) {
            IosStyledVisualUtil.applyLayerChrome(
                view = button,
                spec = v,
                isFocused = focusedNow,
                componentStyle = visualController.lastComponentStyle,
                chromeState = chromeState
            )
            IosStyledVisualUtil.applySideBorders(button, effStyle, chromeState.sideBorderLayers)
            chromeState.gradientLayer = IosStyledVisualUtil.applyGradientLayer(
                button,
                chromeState.gradientLayer,
                effGradient
            )
            chromeState.recordLayoutChrome(
                widthPt = bw,
                heightPt = bh,
                spec = v,
                isFocused = focusedNow,
                gradient = effGradient,
                componentStyle = visualController.lastComponentStyle,
                effectiveStyle = effStyle
            )
        }
        if (backdropController.isActive) {
            backdropController.refreshOnLayoutIfNeeded(
                visuals = v,
                cornerRadiusPt = button.layer.cornerRadius,
                clipsToBounds = button.clipsToBounds,
                effectiveFilter = visualController.resolveEffectiveBackdropFilter(v)
            )
        }
        glassSurfaceController.refreshLayout()
    }

    override fun setAttribute(name: String, value: String?) {
        super<IosBaseNativeImpl>.setAttribute(name, value)
        applyIosStyledFilterAttribute(
            name = name,
            value = value,
            getBase = { getBaseVisuals() },
            setBase = { setBaseVisuals(it) }
        )
    }

    override fun dispose() {
        SystemThemeDetector.removeSystemThemeListener(systemThemeListener)
        (button as? UikitStyledButtonView)?.onLayoutSubviewsCallback = null
        backdropController.clear()
        glassSurfaceController.clear()
        super.dispose()
    }
}
