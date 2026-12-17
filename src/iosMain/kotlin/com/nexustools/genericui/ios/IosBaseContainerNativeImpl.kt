@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package com.nexustools.genericui.ios

import com.nexustools.genericui.core.AbstractContainerNativeImpl
import com.nexustools.genericui.core.NativeImpl
import com.nexustools.genericui.enums.bootstrap.OverflowBehavior
import com.nexustools.genericui.image.ImageBuffer
import com.nexustools.genericui.image.ImageColorSpace
import com.nexustools.genericui.image.PixelFormat
import com.nexustools.genericui.style.transition.ContainerAnimationFrameState
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.useContents
import kotlinx.cinterop.usePinned
import platform.CoreGraphics.CGBitmapContextCreate
import platform.CoreGraphics.CGColorSpaceCreateDeviceRGB
import platform.CoreGraphics.CGColorSpaceRelease
import platform.CoreGraphics.CGContextRelease
import platform.CoreGraphics.CGImageAlphaInfo
import platform.CoreGraphics.CGRectMake
import platform.CoreGraphics.kCGBitmapByteOrder32Big
import platform.Foundation.NSThread
import platform.UIKit.UIImageView
import platform.UIKit.UIView
import platform.UIKit.UIViewContentMode
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue
import kotlin.math.roundToInt

/**
 * Base UIKit container implementation of [AbstractContainerNativeImpl] supporting real child
 * `UIView` insertion/removal, `CALayer.shouldRasterize`, offscreen `CGBitmapContext` capture via
 * `CALayer.renderInContext`, and animated frame overlay presentation.
 */
open class IosBaseContainerNativeImpl(
    nativeWidget: UikitViewHandle = UikitViewHandle(UikitFlexContainerView()),
    componentClassPrefix: String = "container",
    initialTagName: String = ""
) : IosBaseNativeImpl(nativeWidget, componentClassPrefix, initialTagName), AbstractContainerNativeImpl<UikitViewHandle> {

    protected val childImpls: MutableList<NativeImpl<*>> = mutableListOf()
    private var animationOverlayView: UIImageView? = null
    private var batchDepth: Int = 0
    protected var cachedScrollX: Int = 0
    protected var cachedScrollY: Int = 0
    protected var scrollListener: ((Int, Int) -> Unit)? = null

    init {
        (uiView as? UikitFlexContainerView)?.onScrollListener = { sx, sy ->
            cachedScrollX = sx
            cachedScrollY = sy
            scrollListener?.invoke(sx, sy)
        }
    }

    override fun syncOverflowPolicy(overflowX: OverflowBehavior, overflowY: OverflowBehavior) {
        syncOverflowPolicy(overflowX, overflowY, isImplicitDefault = false)
    }

    override fun syncOverflowPolicy(
        overflowX: OverflowBehavior,
        overflowY: OverflowBehavior,
        isImplicitDefault: Boolean
    ) {
        this.overflowX = overflowX
        this.overflowY = overflowY
        this.overflowBehavior = if (overflowY != OverflowBehavior.VISIBLE) overflowY else overflowX
        val suppressImplicitClip = isImplicitDefault && !allowsAestheticStyleSkinning
        val flex = uiView as? UikitFlexContainerView
        if (flex != null) {
            flex.setOverflowPolicy(overflowX, overflowY, suppressImplicitClip = suppressImplicitClip)
        } else {
            uiView.clipsToBounds = if (suppressImplicitClip) {
                false
            } else {
                overflowX != OverflowBehavior.VISIBLE || overflowY != OverflowBehavior.VISIBLE
            }
        }
    }

    override fun applyOverflowAxesInternal(x: OverflowBehavior, y: OverflowBehavior) {
        syncOverflowPolicy(x, y, isImplicitDefault = false)
    }

    override fun applyOverflowAxesInternal(
        x: OverflowBehavior,
        y: OverflowBehavior,
        isImplicitDefault: Boolean
    ) {
        syncOverflowPolicy(x, y, isImplicitDefault = isImplicitDefault)
    }

    override fun setScrollPosition(x: Int, y: Int, smooth: Boolean) {
        val allowsX = overflowX == OverflowBehavior.AUTO || overflowX == OverflowBehavior.SCROLL || overflowX == OverflowBehavior.HIDDEN
        val allowsY = overflowY == OverflowBehavior.AUTO || overflowY == OverflowBehavior.SCROLL || overflowY == OverflowBehavior.HIDDEN
        val targetX = if (allowsX) x.coerceAtLeast(0) else 0
        val targetY = if (allowsY) y.coerceAtLeast(0) else 0
        val flex = uiView as? UikitFlexContainerView
        if (flex != null) {
            flex.setScrollPosition(targetX.toDouble(), targetY.toDouble(), smooth)
            cachedScrollX = flex.contentOffset.useContents { this.x.roundToInt() }
            cachedScrollY = flex.contentOffset.useContents { this.y.roundToInt() }
        } else {
            cachedScrollX = targetX
            cachedScrollY = targetY
        }
    }

    override fun getScrollX(): Int =
        (uiView as? UikitFlexContainerView)?.contentOffset?.useContents { x.roundToInt() } ?: cachedScrollX

    override fun getScrollY(): Int =
        (uiView as? UikitFlexContainerView)?.contentOffset?.useContents { y.roundToInt() } ?: cachedScrollY

    override fun getScrollWidth(): Int {
        val flex = uiView as? UikitFlexContainerView
        if (flex != null && flex.contentWidthPt > 0.0) {
            return flex.contentWidthPt.roundToInt()
        }
        return uiView.bounds.useContents { size.width.roundToInt() }
    }

    override fun getScrollHeight(): Int {
        val flex = uiView as? UikitFlexContainerView
        if (flex != null && flex.contentHeightPt > 0.0) {
            return flex.contentHeightPt.roundToInt()
        }
        return uiView.bounds.useContents { size.height.roundToInt() }
    }

    override fun setOnScroll(listener: ((scrollX: Int, scrollY: Int) -> Unit)?) {
        scrollListener = listener
        (uiView as? UikitFlexContainerView)?.onScrollListener = { sx, sy ->
            cachedScrollX = sx
            cachedScrollY = sy
            listener?.invoke(sx, sy)
        }
    }

    override fun addChildNative(childImpl: NativeImpl<*>, index: Int) {
        val handle = childImpl.nativeWidget as? UikitViewHandle ?: return
        val container = contentContainerView()
        val flex = container as? UikitFlexContainerView
        if (childImpls.contains(childImpl)) {
            childImpls.remove(childImpl)
            if (flex != null) {
                flex.removeManagedChild(handle.uiView)
            } else {
                handle.uiView.removeFromSuperview()
            }
        }
        val clampedIndex = if (index < 0 || index > childImpls.size) childImpls.size else index
        childImpls.add(clampedIndex, childImpl)
        if (flex != null) {
            flex.insertManagedChild(handle.uiView, clampedIndex)
        } else {
            container.insertSubview(handle.uiView, atIndex = clampedIndex.toLong())
        }
        if (batchDepth == 0) {
            invalidateUikitLayoutHierarchy(container)
        }
    }

    override fun removeChildNative(childImpl: NativeImpl<*>) {
        childImpls.remove(childImpl)
        val handle = childImpl.nativeWidget as? UikitViewHandle ?: return
        val container = contentContainerView()
        val flex = container as? UikitFlexContainerView
        if (flex != null) {
            flex.removeManagedChild(handle.uiView)
        } else {
            handle.uiView.removeFromSuperview()
        }
        (uiView as? UikitFlexContainerView)?.removeChildMetadata(handle.uiView)
        if (batchDepth == 0) {
            invalidateUikitLayoutHierarchy(container)
        }
    }

    override fun clearChildrenNative() {
        val container = contentContainerView()
        val flex = container as? UikitFlexContainerView
        if (flex != null) {
            flex.clearManagedChildren()
            for (child in childImpls.toList()) {
                val handle = child.nativeWidget as? UikitViewHandle ?: continue
                if (handle.uiView.superview != null) {
                    handle.uiView.removeFromSuperview()
                }
                (uiView as? UikitFlexContainerView)?.removeChildMetadata(handle.uiView)
            }
        } else {
            for (child in childImpls.toList()) {
                val handle = child.nativeWidget as? UikitViewHandle
                handle?.uiView?.removeFromSuperview()
                if (handle != null) {
                    (uiView as? UikitFlexContainerView)?.removeChildMetadata(handle.uiView)
                }
            }
        }
        childImpls.clear()
        if (batchDepth == 0) {
            invalidateUikitLayoutHierarchy(container)
        }
    }

    protected open fun contentContainerView(): UIView = uiView

    override fun beginBatchAttach() {
        batchDepth++
    }

    override fun endBatchAttach() {
        if (batchDepth > 0) batchDepth--
        if (batchDepth == 0) {
            invalidateUikitLayoutHierarchy(contentContainerView())
        }
    }

    override fun enableHardwareLayerCache(enabled: Boolean) {
        uiView.layer.shouldRasterize = enabled
        uiView.layer.rasterizationScale = if (enabled) UikitEnvironment.mainScreenScale().toDouble() else 1.0
    }

    override fun captureOffscreenBuffer(width: Int, height: Int): ImageBuffer? {
        val w = width.coerceAtLeast(1)
        val h = height.coerceAtLeast(1)
        val bytes = ByteArray(w * h * 4)
        val colorSpace = CGColorSpaceCreateDeviceRGB() ?: return null
        return try {
            bytes.usePinned { pinned ->
                val bitmapInfo = CGImageAlphaInfo.kCGImageAlphaPremultipliedLast.value or kCGBitmapByteOrder32Big
                val ctx = CGBitmapContextCreate(
                    data = pinned.addressOf(0),
                    width = w.toULong(),
                    height = h.toULong(),
                    bitsPerComponent = 8uL,
                    bytesPerRow = (w * 4).toULong(),
                    space = colorSpace,
                    bitmapInfo = bitmapInfo
                ) ?: return null
                try {
                    uiView.setFrame(CGRectMake(0.0, 0.0, w.toDouble(), h.toDouble()))
                    uiView.setNeedsLayout()
                    uiView.layoutIfNeeded()
                    uiView.layer.renderInContext(ctx)
                } finally {
                    CGContextRelease(ctx)
                }
            }
            ImageBuffer(
                width = w,
                height = h,
                pixelFormat = PixelFormat.RGBA_8888,
                colorSpace = ImageColorSpace.SRGB,
                bytes = bytes
            )
        } finally {
            CGColorSpaceRelease(colorSpace)
        }
    }

    override fun presentAnimatedBuffer(buffer: ImageBuffer, frameState: ContainerAnimationFrameState) {
        val image = UikitGeometryAndColorUtil.imageBufferToUiImage(buffer) ?: return
        val applyOverlay = {
            if (!isDisposed) {
                val overlay = animationOverlayView ?: UIImageView(frame = uiView.bounds).apply {
                    contentMode = UIViewContentMode.UIViewContentModeScaleToFill
                    userInteractionEnabled = false
                    uiView.addSubview(this)
                    animationOverlayView = this
                }
                overlay.setFrame(uiView.bounds)
                overlay.image = image
                overlay.alpha = frameState.opacity.coerceIn(0f, 1f).toDouble()
                overlay.hidden = false
            }
        }
        if (NSThread.isMainThread) {
            applyOverlay()
        } else {
            dispatch_async(dispatch_get_main_queue()) {
                applyOverlay()
            }
        }
    }

    override fun releaseAnimatedBuffer() {
        val clearOverlay = {
            animationOverlayView?.removeFromSuperview()
            animationOverlayView = null
        }
        if (NSThread.isMainThread) {
            clearOverlay()
        } else {
            dispatch_async(dispatch_get_main_queue()) {
                clearOverlay()
            }
        }
    }

    override fun onStyleEngineModeChanged() {
        super.onStyleEngineModeChanged()
        for (child in childImpls.toList()) {
            (child as? IosBaseNativeImpl)?.onStyleEngineModeChanged()
        }
    }
}
