@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package com.nexustools.genericui.ios

import com.nexustools.genericui.enums.bootstrap.BootstrapType
import com.nexustools.genericui.enums.bootstrap.FontWeight
import com.nexustools.genericui.enums.bootstrap.TextAlignment
import com.nexustools.genericui.enums.bootstrap.TextOverflow
import com.nexustools.genericui.enums.bootstrap.TextTransform
import com.nexustools.genericui.enums.css.CssTextDecoration
import com.nexustools.genericui.enums.css.CssWhiteSpace
import com.nexustools.genericui.enums.ui.ThemeMode
import com.nexustools.genericui.geometry.EdgeInsets
import com.nexustools.genericui.ios.UikitGeometryAndColorUtil.toUiColor
import com.nexustools.genericui.nativeimpl.typography.TextNativeImpl
import com.nexustools.genericui.style.color.BootstrapColorPalette
import com.nexustools.genericui.style.color.RgbaColor
import com.nexustools.genericui.style.css.ComputedStyle
import com.nexustools.genericui.style.policy.AestheticStylePolicy
import com.nexustools.genericui.style.theme.SystemThemeDetector
import kotlinx.cinterop.CValue
import kotlinx.cinterop.useContents
import platform.CoreGraphics.CGRect
import platform.CoreGraphics.CGRectMake
import platform.CoreGraphics.CGSize
import platform.CoreGraphics.CGSizeMake
import platform.UIKit.NSLineBreakByClipping
import platform.UIKit.NSLineBreakByTruncatingTail
import platform.UIKit.NSLineBreakByWordWrapping
import platform.UIKit.NSTextAlignmentCenter
import platform.UIKit.UIColor
import platform.UIKit.UIEdgeInsetsInsetRect
import platform.UIKit.UIEdgeInsetsMake
import platform.UIKit.UILabel
import platform.UIKit.labelColor
import kotlin.math.max

private class UikitPaddedLabel(
    frame: CValue<CGRect> = CGRectMake(0.0, 0.0, 0.0, 0.0)
) : UILabel(frame = frame) {
    var paddingInsets: EdgeInsets = EdgeInsets.ZERO
    var isPillBadge: Boolean = false

    override fun drawTextInRect(rect: CValue<CGRect>) {
        val insets = UIEdgeInsetsMake(
            paddingInsets.top.toDouble(),
            paddingInsets.left.toDouble(),
            paddingInsets.bottom.toDouble(),
            paddingInsets.right.toDouble()
        )
        super.drawTextInRect(UIEdgeInsetsInsetRect(rect, insets))
    }

    override fun sizeThatFits(size: CValue<CGSize>): CValue<CGSize> {
        val padW = (paddingInsets.left + paddingInsets.right).toDouble()
        val padH = (paddingInsets.top + paddingInsets.bottom).toDouble()
        if (text.isNullOrEmpty() && attributedText == null && padW == 0.0 && padH == 0.0) {
            return CGSizeMake(0.0, 0.0)
        }
        val shrunk = size.useContents {
            val w = if (width >= UIKIT_UNBOUNDED_THRESHOLD_PT) width else max(1.0, width - padW)
            val h = if (height >= UIKIT_UNBOUNDED_THRESHOLD_PT) height else max(1.0, height - padH)
            CGSizeMake(w, h)
        }
        val fit = super.sizeThatFits(shrunk)
        return fit.useContents {
            CGSizeMake(width + padW, height + padH)
        }
    }

    override fun layoutSubviews() {
        super.layoutSubviews()
        if (isPillBadge) {
            val h = bounds.useContents { size.height }
            if (h > 0.0) {
                layer.cornerRadius = h / 2.0
                clipsToBounds = true
            }
        }
    }
}

/**
 * Native UIKit `UILabel` implementation of [TextNativeImpl], honoring typography and foreground
 * color styling from [ComponentStyle] (`allowsTypographyStyleOverrides = true`, `allowsAestheticStyleSkinning`
 * strictly gated to Alien custom style engine subtrees; badges render semantic `BootstrapType` pill chrome).
 */
internal class IosTextImpl(
    val label: UILabel = UikitPaddedLabel(),
    classPrefix: String = "text",
    tagName: String = ""
) : IosBaseNativeImpl(
    nativeWidget = UikitViewHandle(label),
    componentClassPrefix = classPrefix,
    initialTagName = tagName
), TextNativeImpl<UikitViewHandle> {

    private data class RenderedTextSnapshot(
        val rawText: String,
        val maxLinesValue: Int?,
        val effWhiteSpace: CssWhiteSpace?,
        val style: ComputedStyle,
        val textOverflow: TextOverflow?,
        val textTransform: TextTransform?,
        val fontWeight: FontWeight?,
        val bootstrapType: BootstrapType?,
        val bgType: BootstrapType?,
        val textType: BootstrapType?,
        val badgeBgColorAttr: RgbaColor?,
        val badgeFgColorAttr: RgbaColor?,
        val isBadge: Boolean,
        val isPillBadge: Boolean,
        val hasExplicitPadding: Boolean,
        val hasFixedBoxSize: Boolean,
        val isDark: Boolean,
        val allowBsColor: Boolean,
        val allowAesthetic: Boolean,
        val effBackgroundColor: RgbaColor?,
        val resolveDensityScale: Float
    )

    override val allowsTypographyStyleOverrides: Boolean = true

    private var rawText: String = ""
    private var maxLinesValue: Int? = null
    private var activeStyle: ComputedStyle? = null
    private var hasExplicitPadding: Boolean = false
    private var badgeBgColorAttr: RgbaColor? = null
    private var badgeFgColorAttr: RgbaColor? = null
    private var isBadgeRoleAttr: Boolean = false
    private var lastRenderedSnapshot: RenderedTextSnapshot? = null
    private val systemThemeListener: (ThemeMode) -> Unit = {
        UikitEnvironment.runOnUiKitMain {
            if (!isDisposed) {
                lastRenderedSnapshot = null
                refreshRenderedText()
            }
        }
    }

    init {
        label.numberOfLines = 0L
        label.lineBreakMode = NSLineBreakByWordWrapping
        if (isBadgeComponent()) {
            (label as? UikitPaddedLabel)?.let { padded ->
                padded.paddingInsets = if (hasExplicitFixedBoxSize()) EdgeInsets.ZERO else DEFAULT_BADGE_PADDING
                padded.isPillBadge = componentClassPrefix.contains("rounded-pill")
                if (!padded.isPillBadge) {
                    label.layer.cornerRadius = 6.0
                    label.clipsToBounds = true
                }
            }
            label.textAlignment = NSTextAlignmentCenter
        }
        label.textColor = defaultTextColor()
        SystemThemeDetector.addSystemThemeListener(systemThemeListener)
    }

    private fun isBadgeComponent(): Boolean =
        componentClassPrefix.contains("badge") || isBadgeRoleAttr

    private fun hasExplicitFixedBoxSize(): Boolean {
        val eff = effectiveMergedStyle()
        return (eff.width != null && !eff.width!!.isKeyword) &&
            (eff.height != null && !eff.height!!.isKeyword)
    }

    override fun applyPaddingInternal(padding: EdgeInsets) {
        hasExplicitPadding = true
        super.applyPaddingInternal(padding)
        (label as? UikitPaddedLabel)?.paddingInsets = padding
        invalidateUikitLayoutHierarchy(label)
    }

    override fun setAttribute(name: String, value: String?) {
        super<IosBaseNativeImpl>.setAttribute(name, value)
        when (name) {
            "componentRole" -> {
                isBadgeRoleAttr = value == "badge"
                if (isBadgeRoleAttr) {
                    (label as? UikitPaddedLabel)?.let { padded ->
                        if (!hasExplicitPadding) {
                            padded.paddingInsets = if (hasExplicitFixedBoxSize()) EdgeInsets.ZERO else DEFAULT_BADGE_PADDING
                        }
                        padded.isPillBadge = hasClass("rounded-pill") || componentClassPrefix.contains("rounded-pill")
                        if (!padded.isPillBadge && label.layer.cornerRadius <= 0.0) {
                            label.layer.cornerRadius = 6.0
                            label.clipsToBounds = true
                        }
                    }
                    label.textAlignment = NSTextAlignmentCenter
                    refreshRenderedText()
                }
            }
            "data-badge-bg" -> {
                badgeBgColorAttr = value?.let { RgbaColor.fromCss(it) }
                refreshRenderedText()
            }
            "data-badge-fg" -> {
                badgeFgColorAttr = value?.let { RgbaColor.fromCss(it) }
                refreshRenderedText()
            }
        }
    }

    override fun setClass(className: String) {
        super.setClass(className)
        (label as? UikitPaddedLabel)?.isPillBadge = hasClass("rounded-pill") || componentClassPrefix.contains("rounded-pill")
    }

    override fun addClass(className: String) {
        super.addClass(className)
        (label as? UikitPaddedLabel)?.isPillBadge = hasClass("rounded-pill") || componentClassPrefix.contains("rounded-pill")
    }

    override fun setText(text: String) {
        rawText = text
        refreshRenderedText()
    }

    override fun getText(): String = rawText

    override fun setMaxLines(maxLines: Int?) {
        maxLinesValue = maxLines
        refreshRenderedText()
    }

    override fun getMaxLines(): Int? = maxLinesValue

    override fun applyTextAlignmentInternal(alignment: TextAlignment?) {
        super.applyTextAlignmentInternal(alignment)
        if (alignment != null) {
            label.textAlignment = UikitGeometryAndColorUtil.resolveTextAlignment(alignment)
        } else if (isBadgeComponent()) {
            label.textAlignment = NSTextAlignmentCenter
        }
    }

    override fun applyFontWeightInternal(weight: FontWeight?) {
        super.applyFontWeightInternal(weight)
        if (!isApplyingBootstrapBatch) refreshRenderedText()
    }

    override fun applyTextTransformInternal(transform: TextTransform?) {
        super.applyTextTransformInternal(transform)
        if (!isApplyingBootstrapBatch) refreshRenderedText()
    }

    override fun applyTextOverflowInternal(overflow: TextOverflow?) {
        super.applyTextOverflowInternal(overflow)
        if (!isApplyingBootstrapBatch) refreshRenderedText()
    }

    override fun onBootstrapAppearanceChanged() {
        if (!isBadgeComponent()) {
            super.onBootstrapAppearanceChanged()
        } else if (allowsAestheticStyleSkinning) {
            super.onBootstrapAppearanceChanged()
        }
        refreshRenderedText()
    }

    override fun onStyleEngineModeChanged() {
        lastRenderedSnapshot = null
        super.onStyleEngineModeChanged()
        refreshRenderedText()
    }

    override fun onThemeChanged() {
        lastRenderedSnapshot = null
        super<IosBaseNativeImpl>.onThemeChanged()
        refreshRenderedText()
    }

    override fun applyTypographyFromStyle(style: ComputedStyle) {
        activeStyle = style
        style.textAlign?.let {
            label.textAlignment = UikitGeometryAndColorUtil.resolveTextAlignment(it)
        }
        refreshRenderedText()
    }

    private fun resolveHeadingDefaults(): Pair<Double, FontWeight>? = when (componentTagName.lowercase()) {
        "h1" -> 28.0 to FontWeight.BOLD
        "h2" -> 24.0 to FontWeight.BOLD
        "h3" -> 20.0 to FontWeight.BOLD
        "h4" -> 18.0 to FontWeight.BOLD
        "h5" -> 16.0 to FontWeight.BOLD
        "h6" -> 14.0 to FontWeight.BOLD
        else -> null
    }

    private fun refreshRenderedText() {
        val effStyle = effectiveMergedStyle()
        val style = activeStyle ?: effStyle
        val isBadge = isBadgeComponent()
        val isPill = (label as? UikitPaddedLabel)?.isPillBadge == true
        val fixedBox = if (isBadge) hasExplicitFixedBoxSize() else false
        val isDark = UikitGeometryAndColorUtil.isDarkActive()
        val allowBsColor = allowsBootstrapColorForStyledSpec()
        val allowAesthetic = allowsAestheticStyleSkinning
        val resolveCtx = UikitEnvironment.resolveContext()
        val snapshot = RenderedTextSnapshot(
            rawText = rawText,
            maxLinesValue = maxLinesValue,
            effWhiteSpace = effStyle.whiteSpace,
            style = style,
            textOverflow = getTextOverflowInternal(),
            textTransform = getTextTransformInternal(),
            fontWeight = getFontWeightInternal(),
            bootstrapType = getTypeInternal(),
            bgType = getBackgroundTypeInternal(),
            textType = getTextColorTypeInternal(),
            badgeBgColorAttr = badgeBgColorAttr,
            badgeFgColorAttr = badgeFgColorAttr,
            isBadge = isBadge,
            isPillBadge = isPill,
            hasExplicitPadding = hasExplicitPadding,
            hasFixedBoxSize = fixedBox,
            isDark = isDark,
            allowBsColor = allowBsColor,
            allowAesthetic = allowAesthetic,
            effBackgroundColor = if (allowAesthetic) effStyle.backgroundColor else null,
            resolveDensityScale = resolveCtx.densityScale
        )
        if (snapshot == lastRenderedSnapshot) return
        lastRenderedSnapshot = snapshot

        val isNowrap = effStyle.whiteSpace == CssWhiteSpace.NOWRAP ||
            snapshot.textOverflow == TextOverflow.NOWRAP ||
            snapshot.textOverflow == TextOverflow.ELLIPSIS ||
            maxLinesValue == 1

        label.numberOfLines = when {
            maxLinesValue != null -> maxLinesValue!!.toLong()
            isNowrap -> 1L
            else -> 0L
        }
        label.lineBreakMode = when {
            snapshot.textOverflow == TextOverflow.NOWRAP -> NSLineBreakByClipping
            snapshot.textOverflow == TextOverflow.ELLIPSIS || isNowrap || maxLinesValue != null -> NSLineBreakByTruncatingTail
            else -> NSLineBreakByWordWrapping
        }

        val transform = style.textTransform ?: snapshot.textTransform
        val display = when (transform) {
            TextTransform.UPPERCASE -> rawText.uppercase()
            TextTransform.LOWERCASE -> rawText.lowercase()
            TextTransform.CAPITALIZE -> rawText.split(' ').joinToString(" ") { w ->
                w.replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }
            }
            else -> rawText
        }
        val headingDefaults = resolveHeadingDefaults()
        val sizePt = style.fontSize?.resolvePx(resolveCtx)?.toDouble()
            ?: headingDefaults?.first
            ?: if (isBadge) 11.0 else 15.0
        val weight = snapshot.fontWeight ?: style.fontWeight ?: headingDefaults?.second ?: if (isBadge) FontWeight.BOLD else null
        val font = UikitGeometryAndColorUtil.resolveFont(
            sizePt = sizePt,
            weight = weight,
            weightNumeric = style.fontWeightNumeric,
            fontFamily = style.fontFamily?.resolvedPrimaryName(),
            italic = UikitGeometryAndColorUtil.fontWeightToCssItalic(style.fontStyle)
        )
        val badgeSemanticType = snapshot.bgType?.takeIf { it != BootstrapType.NONE }
            ?: snapshot.bootstrapType?.takeIf { it != BootstrapType.NONE }
        val styledBadgeFg = if (allowBsColor) {
            badgeSemanticType?.let {
                BootstrapColorPalette.resolveForegroundOn(it, isDark).toUiColor()
            }
        } else {
            null
        }
        if (isBadge && allowBsColor) {
            val semanticBg = UikitGeometryAndColorUtil.resolveBootstrapColor(badgeSemanticType)
                ?: badgeBgColorAttr
            val effBg = if (allowAesthetic) {
                effStyle.backgroundColor ?: semanticBg
            } else {
                semanticBg
            }
            label.backgroundColor = effBg?.toUiColor()
        }
        val resolvedStyleTextColor = if (isBadge && !allowAesthetic) null else style.textColor?.toUiColor()
        val color = (if (allowBsColor) UikitGeometryAndColorUtil.resolveBootstrapColor(snapshot.textType)?.toUiColor() else null)
            ?: resolvedStyleTextColor
            ?: styledBadgeFg
            ?: (if (isBadge) badgeFgColorAttr?.toUiColor() else null)
            ?: defaultTextColor()

        label.font = font
        label.textColor = color
        if (isBadge && !hasExplicitPadding && fixedBox) {
            (label as? UikitPaddedLabel)?.paddingInsets = EdgeInsets.ZERO
        }
        val decoration = style.textDecoration
        if (decoration != null && decoration != CssTextDecoration.NONE) {
            label.attributedText = UikitGeometryAndColorUtil.buildAttributedText(
                text = display,
                font = font,
                color = color,
                decoration = decoration
            )
        } else {
            label.text = display
        }
        invalidateUikitLayoutHierarchy(label)
    }

    override fun dispose() {
        SystemThemeDetector.removeSystemThemeListener(systemThemeListener)
        super.dispose()
    }

    private fun defaultTextColor(): UIColor = UIColor.labelColor

    private companion object {
        val DEFAULT_BADGE_PADDING = EdgeInsets(top = 3, right = 8, bottom = 3, left = 8)
    }
}
