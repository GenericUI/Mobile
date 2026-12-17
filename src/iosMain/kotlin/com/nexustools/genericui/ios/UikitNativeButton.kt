@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package com.nexustools.genericui.ios

import com.nexustools.genericui.geometry.EdgeInsets
import kotlinx.cinterop.CValue
import kotlinx.cinterop.useContents
import platform.CoreGraphics.CGRect
import platform.CoreGraphics.CGRectMake
import platform.CoreGraphics.CGSize
import platform.CoreGraphics.CGSizeMake
import platform.UIKit.NSLineBreakByTruncatingTail
import platform.UIKit.NSStringDrawingUsesLineFragmentOrigin
import platform.UIKit.UIButton
import platform.UIKit.UIControlStateNormal
import platform.UIKit.UIFont
import platform.UIKit.boundingRectWithSize
import kotlin.math.ceil
import kotlin.math.max

/**
 * Internal `UIButton` subclass providing deterministic `sizeThatFits` measurement (including
 * `updateConfiguration()` sync and `NSAttributedString` pre-layout fallback) and per-size
 * minimum width/height floors so short labels (`"1"`, `"2"`, `"10"`, `"Custom..."`) never collapse.
 */
internal class UikitNativeButton(
    frame: CValue<CGRect> = CGRectMake(0.0, 0.0, 120.0, 44.0)
) : UIButton(frame = frame) {

    var contentPaddingPt: EdgeInsets = EdgeInsets(top = 10, right = 16, bottom = 10, left = 16)
    var preferredWidthPt: Double = 44.0
    var preferredHeightPt: Double = 40.0
    var titleTextForMeasure: String = ""
    var hasIconForMeasure: Boolean = false
    var iconSizePtForMeasure: Double = 0.0
    var iconPaddingPtForMeasure: Double = 0.0
    var titleFontForMeasure: UIFont? = null

    init {
        titleLabel?.numberOfLines = 1L
        titleLabel?.lineBreakMode = NSLineBreakByTruncatingTail
    }

    override fun sizeThatFits(size: CValue<CGSize>): CValue<CGSize> {
        if (configuration != null) {
            updateConfiguration()
        }
        val base = super.sizeThatFits(size)
        val (baseW, baseH) = base.useContents {
            (if (width < UIKIT_UNBOUNDED_THRESHOLD_PT) width else 0.0) to
                (if (height < UIKIT_UNBOUNDED_THRESHOLD_PT) height else 0.0)
        }
        val padW = (contentPaddingPt.left + contentPaddingPt.right).toDouble()
        val padH = (contentPaddingPt.top + contentPaddingPt.bottom).toDouble()
        val iconGap = if (hasIconForMeasure && titleTextForMeasure.isNotEmpty()) iconPaddingPtForMeasure else 0.0
        val imgW = if (hasIconForMeasure) {
            max(iconSizePtForMeasure, (imageForState(UIControlStateNormal) ?: configuration?.image)?.size?.useContents { width } ?: 0.0)
        } else {
            0.0
        }
        val imgH = if (hasIconForMeasure) {
            max(iconSizePtForMeasure, (imageForState(UIControlStateNormal) ?: configuration?.image)?.size?.useContents { height } ?: 0.0)
        } else {
            0.0
        }

        val maxInW = size.useContents { width }
        val availTitleW = if (maxInW >= UIKIT_UNBOUNDED_THRESHOLD_PT) {
            UIKIT_UNBOUNDED_MEASURE_PT
        } else {
            max(1.0, maxInW - padW - imgW - iconGap)
        }

        var tw = 0.0
        var th = 0.0
        if (titleTextForMeasure.isNotEmpty()) {
            val activeLabel = titleLabel?.takeIf { !it.text.isNullOrEmpty() || it.attributedText != null }
            if (activeLabel != null) {
                activeLabel.sizeThatFits(CGSizeMake(availTitleW, UIKIT_UNBOUNDED_MEASURE_PT)).useContents {
                    tw = width
                    th = height
                }
            }
            if (tw <= 0.5 || th <= 0.5) {
                val font = titleFontForMeasure ?: titleLabel?.font ?: UIFont.systemFontOfSize(17.0)
                val attr = UikitGeometryAndColorUtil.buildAttributedText(
                    text = titleTextForMeasure,
                    font = font,
                    color = null
                )
                attr.boundingRectWithSize(
                    CGSizeMake(availTitleW, UIKIT_UNBOUNDED_MEASURE_PT),
                    options = NSStringDrawingUsesLineFragmentOrigin,
                    context = null
                ).useContents {
                    tw = max(tw, ceil(this.size.width))
                    th = max(th, ceil(this.size.height))
                }
            }
        }

        val measuredW = ceil(tw + imgW + iconGap + padW)
        val measuredH = ceil(max(th, imgH) + padH)
        val hasContent = titleTextForMeasure.isNotEmpty() || hasIconForMeasure
        val outW = if (hasContent) max(max(measuredW, preferredWidthPt), baseW) else baseW
        val outH = if (hasContent) max(max(measuredH, preferredHeightPt), baseH) else baseH
        return CGSizeMake(outW, outH)
    }
}
