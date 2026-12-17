@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package com.nexustools.genericui.ios

import com.nexustools.genericui.enums.ui.GlassSurfaceStyle
import com.nexustools.genericui.nativeimpl.layout.ContainerNativeImpl
import kotlinx.cinterop.CValue
import platform.CoreGraphics.CGRect
import platform.CoreGraphics.CGRectMake

/**
 * Standard non-skinned iOS / iPadOS container backed by a genuine [UikitFlexContainerView].
 * Silently ignores aesthetic styling and typography CSS per backend contract while supporting
 * native Liquid Glass surface chrome via [UikitGlassSurfaceController].
 */
internal open class IosContainerImpl(
    frame: CValue<CGRect> = CGRectMake(0.0, 0.0, 0.0, 0.0),
    classPrefix: String = "container",
    tagName: String = ""
) : IosBaseContainerNativeImpl(
    nativeWidget = UikitViewHandle(UikitFlexContainerView(frame)),
    componentClassPrefix = classPrefix,
    initialTagName = tagName
), ContainerNativeImpl<UikitViewHandle> {

    private var glassSurfaceController: UikitGlassSurfaceController? = null

    internal val glassBackdropEffectView: platform.UIKit.UIVisualEffectView?
        get() = glassSurfaceController?.effectView

    override fun onGlassSurfaceAppearanceChanged() {
        val style = glassSurfaceStyle
        val customEngine = isInCustomStyleEngineSubtree()
        if (style != GlassSurfaceStyle.NONE && !customEngine) {
            val ctrl = glassSurfaceController ?: UikitGlassSurfaceController(uiView).also {
                glassSurfaceController = it
            }
            ctrl.apply(style, glassSurfaceCornerRadiusPx, isCustomStyleEngine = false)
        } else {
            glassSurfaceController?.clear()
        }
    }

    override fun onContainerLayoutSubviews() {
        glassSurfaceController?.refreshLayout()
    }

    override fun dispose() {
        glassSurfaceController?.clear()
        glassSurfaceController = null
        super.dispose()
    }
}
