@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package com.nexustools.genericui.ios

import com.nexustools.genericui.nativeimpl.layout.DividerNativeImpl
import kotlinx.cinterop.CValue
import kotlinx.cinterop.useContents
import platform.CoreGraphics.CGRect
import platform.CoreGraphics.CGRectMake
import platform.CoreGraphics.CGSize
import platform.CoreGraphics.CGSizeMake
import platform.UIKit.UIColor
import platform.UIKit.UIView
import platform.UIKit.separatorColor

private class UikitDividerView(
    frame: CValue<CGRect> = CGRectMake(0.0, 0.0, 1.0, 1.0)
) : UIView(frame = frame) {
    override fun sizeThatFits(size: CValue<CGSize>): CValue<CGSize> {
        val (aw, ah) = size.useContents { width to height }
        val isVerticalContainerHint = aw < 4.0 && aw > 0.0 && ah < UIKIT_UNBOUNDED_THRESHOLD_PT
        return if (isVerticalContainerHint) {
            CGSizeMake(1.0, ah)
        } else {
            val outW = if (aw > 0.0 && aw < UIKIT_UNBOUNDED_THRESHOLD_PT) aw else 1.0
            CGSizeMake(outW, 1.0)
        }
    }
}

/**
 * Native UIKit horizontal/vertical hairline divider backed by a `UIView` using `UIColor.separatorColor`.
 */
internal class IosDividerImpl : IosBaseNativeImpl(
    nativeWidget = UikitViewHandle(
        UikitDividerView().apply {
            backgroundColor = UIColor.separatorColor
        }
    ),
    componentClassPrefix = "divider"
), DividerNativeImpl<UikitViewHandle>
