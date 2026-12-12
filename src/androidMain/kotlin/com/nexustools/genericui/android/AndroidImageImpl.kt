package com.nexustools.genericui.android

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.RenderEffect
import android.graphics.Shader
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import android.util.Base64
import android.view.View
import android.widget.ImageView
import androidx.appcompat.content.res.AppCompatResources
import androidx.appcompat.widget.AppCompatImageView
import androidx.core.graphics.PathParser
import androidx.core.graphics.drawable.DrawableCompat
import androidx.core.widget.ImageViewCompat
import com.nexustools.genericui.enums.css.CssUnit
import com.nexustools.genericui.enums.ui.ObjectFit
import com.nexustools.genericui.geometry.Size
import com.nexustools.genericui.image.ImageBuffer
import com.nexustools.genericui.image.ImageDecodeOptions
import com.nexustools.genericui.image.ImageLoader
import com.nexustools.genericui.image.ImageSource
import com.nexustools.genericui.image.PixelFormat
import com.nexustools.genericui.jvm.style.JvmBackdropCapturePlanner
import com.nexustools.genericui.nativeimpl.content.ImageNativeImpl
import com.nexustools.genericui.res.Resources
import com.nexustools.genericui.resources.ResourceID
import com.nexustools.genericui.resources.ResourceResolver
import com.nexustools.genericui.resources.ResourceType
import com.nexustools.genericui.style.color.ImageTintMode
import com.nexustools.genericui.style.color.RgbaColor
import com.nexustools.genericui.style.css.CssFilter
import com.nexustools.genericui.style.css.CssLength
import kotlinx.coroutines.Job
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.roundToInt

/**
 * Android `androidx.appcompat.widget.AppCompatImageView` implementation of [ImageNativeImpl].
 *
 * Uses Kotlin coroutines via [ImageLoader.launchLoad] for non-blocking image loading, displays
 * `placeholderUrl` drawables while async loads are in flight, applies [CssFilter] effects via
 * `RenderEffect` (blur on API 31+) and `ColorMatrixColorFilter`, resolves compiled Android drawables,
 * and enables antialiased bitmap filtering by default.
 */
class AndroidImageImpl : AndroidBaseNativeImpl("androidx.appcompat.widget.AppCompatImageView", "img-fluid"), ImageNativeImpl<AndroidViewHandle> {
    private var sourceUrl: String? = null
    private var sourceResId: ResourceID? = null
    private var placeholderUrl: String? = "res://drawable/loading"
    private var placeholderResId: ResourceID? = Resources.LOADING_IMAGE
    private var objectFit: ObjectFit = ObjectFit.CONTAIN
    private var antialiasing: Boolean = true
    private var loadingState: Boolean = false
    private var tintColor: RgbaColor? = null
    private var tintMode: ImageTintMode = ImageTintMode.NONE
    private var cssFilter: CssFilter? = null
    private var onLoadCallback: (() -> Unit)? = null
    private var onErrorCallback: (() -> Unit)? = null
    private var activeLoadGeneration: Int = 0
    private var activeLoadJob: Job? = null
    private var activeRequestedDecodeDims: Pair<Int, Int>? = null
    private var retainedBuffer: ImageBuffer? = null
    private var cachedBufferRef: ImageBuffer? = null
    private var cachedBufferBytesRef: ByteArray? = null
    private var cachedBufferWidth: Int = -1
    private var cachedBufferHeight: Int = -1
    private var cachedBufferBitmap: Bitmap? = null
    private var appliedViewIdentity: Int = 0
    private var appliedBitmapRef: Bitmap? = null
    private var appliedDrawableKey: String? = null

    init {
        nativeWidget.attributes["antialiasing"] = "true"
        nativeWidget.attributes["filterBitmap"] = "true"
        syncAndroidView()
    }

    override fun createDefaultAndroidView(context: Context): View? =
        AppCompatImageView(context).apply {
            adjustViewBounds = true
            scaleType = ImageView.ScaleType.FIT_CENTER
        }

    private fun obtainBitmapForBuffer(buf: ImageBuffer): Bitmap? {
        val existing = cachedBufferBitmap
        if (cachedBufferRef === buf &&
            cachedBufferBytesRef === buf.bytes &&
            cachedBufferWidth == buf.width &&
            cachedBufferHeight == buf.height &&
            existing != null &&
            !existing.isRecycled
        ) {
            return existing
        }
        val shared = synchronized(sharedBufferBitmapCache) {
            sharedBufferBitmapCache[buf]?.takeIf { !it.isRecycled }
        }
        val bmp = shared ?: toAndroidBitmap(buf)?.also { created ->
            synchronized(sharedBufferBitmapCache) {
                sharedBufferBitmapCache[buf] = created
            }
        }
        if (bmp != null) {
            cachedBufferRef = buf
            cachedBufferBytesRef = buf.bytes
            cachedBufferWidth = buf.width
            cachedBufferHeight = buf.height
            cachedBufferBitmap = bmp
        }
        return bmp
    }

    private fun toAndroidBitmap(buffer: ImageBuffer): Bitmap? = try {
        val w = buffer.width.coerceAtLeast(1)
        val h = buffer.height.coerceAtLeast(1)
        val totalPixels = w * h
        val pixels = IntArray(totalPixels)
        val raw = buffer.bytes
        val format = buffer.pixelFormat
        val expectedBytes = totalPixels * format.bytesPerPixel
        if (raw.size >= expectedBytes) {
            when (format) {
                PixelFormat.RGBA_8888 -> {
                    var idx = 0
                    for (i in 0 until totalPixels) {
                        val r = raw[idx].toInt() and 0xFF
                        val g = raw[idx + 1].toInt() and 0xFF
                        val b = raw[idx + 2].toInt() and 0xFF
                        val a = raw[idx + 3].toInt() and 0xFF
                        pixels[i] = (a shl 24) or (r shl 16) or (g shl 8) or b
                        idx += 4
                    }
                }
                PixelFormat.BGRA_8888 -> {
                    var idx = 0
                    for (i in 0 until totalPixels) {
                        val b = raw[idx].toInt() and 0xFF
                        val g = raw[idx + 1].toInt() and 0xFF
                        val r = raw[idx + 2].toInt() and 0xFF
                        val a = raw[idx + 3].toInt() and 0xFF
                        pixels[i] = (a shl 24) or (r shl 16) or (g shl 8) or b
                        idx += 4
                    }
                }
                PixelFormat.RGB_888 -> {
                    var idx = 0
                    for (i in 0 until totalPixels) {
                        val r = raw[idx].toInt() and 0xFF
                        val g = raw[idx + 1].toInt() and 0xFF
                        val b = raw[idx + 2].toInt() and 0xFF
                        pixels[i] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
                        idx += 3
                    }
                }
                PixelFormat.GRAY_8 -> {
                    for (i in 0 until totalPixels) {
                        val lum = raw[i].toInt() and 0xFF
                        pixels[i] = (0xFF shl 24) or (lum shl 16) or (lum shl 8) or lum
                    }
                }
                PixelFormat.GRAY_ALPHA_88 -> {
                    var idx = 0
                    for (i in 0 until totalPixels) {
                        val lum = raw[idx].toInt() and 0xFF
                        val a = raw[idx + 1].toInt() and 0xFF
                        pixels[i] = (a shl 24) or (lum shl 16) or (lum shl 8) or lum
                        idx += 2
                    }
                }
                else -> {
                    for (y in 0 until h) {
                        val rowOff = y * w
                        for (x in 0 until w) {
                            val px = buffer.getPixel(x, y)
                            pixels[rowOff + x] = ((px.a and 0xFF) shl 24) or
                                ((px.r and 0xFF) shl 16) or
                                ((px.g and 0xFF) shl 8) or
                                (px.b and 0xFF)
                        }
                    }
                }
            }
        } else {
            for (y in 0 until h) {
                val rowOff = y * w
                for (x in 0 until w) {
                    val px = buffer.getPixel(x, y)
                    pixels[rowOff + x] = ((px.a and 0xFF) shl 24) or
                        ((px.r and 0xFF) shl 16) or
                        ((px.g and 0xFF) shl 8) or
                        (px.b and 0xFF)
                }
            }
        }
        Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888)
    } catch (_: Throwable) {
        null
    }

    private fun resolveEffectiveTintArgb(): Int? {
        tintColor?.let { return it.toArgbInt() }
        if (tintMode == ImageTintMode.MONOCOLOR_AUTO_THEME) {
            return if (AndroidViewHandle.isDarkTheme()) 0xFFECEFF4.toInt() else 0xFF1C1B1F.toInt()
        }
        return null
    }

    private fun applyFilterEffects(iv: ImageView) {
        val filter = cssFilter
        if (filter == null || filter.isNone) {
            iv.colorFilter = null
            iv.imageAlpha = 255
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                iv.setRenderEffect(null)
            }
            return
        }

        val alpha = ((filter.opacity ?: 1f).coerceIn(0f, 1f) * 255f).roundToInt().coerceIn(0, 255)
        iv.imageAlpha = alpha

        val cm = buildColorMatrixForCssFilter(filter)
        iv.colorFilter = cm?.let { ColorMatrixColorFilter(it) }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val blurPx = filter.blur?.resolvePx()?.coerceAtLeast(0f) ?: 0f
            if (blurPx > 0.1f) {
                val radiusPx = AndroidViewHandle.dpToPxFloat(blurPx).coerceAtLeast(0.5f)
                iv.setRenderEffect(RenderEffect.createBlurEffect(radiusPx, radiusPx, Shader.TileMode.CLAMP))
            } else {
                iv.setRenderEffect(null)
            }
        }
    }

    private fun buildColorMatrixForCssFilter(filter: CssFilter): ColorMatrix? {
        val matrix = JvmBackdropCapturePlanner.buildAndroidColorMatrix20(filter.copy(opacity = null))
            ?: return null
        return ColorMatrix(matrix)
    }

    override fun syncAndroidView() {
        super.syncAndroidView()
        AndroidViewHandle.runOnMainThread {
            try {
                val iv = nativeWidget.androidView as? ImageView ?: return@runOnMainThread
                val viewId = System.identityHashCode(iv)
                if (viewId != appliedViewIdentity) {
                    appliedViewIdentity = viewId
                    appliedBitmapRef = null
                    appliedDrawableKey = null
                }
                iv.scaleType = when (objectFit) {
                    ObjectFit.CONTAIN -> ImageView.ScaleType.FIT_CENTER
                    ObjectFit.COVER -> ImageView.ScaleType.CENTER_CROP
                    ObjectFit.FILL -> ImageView.ScaleType.FIT_XY
                    ObjectFit.NONE, ObjectFit.SCALE_DOWN -> ImageView.ScaleType.CENTER_INSIDE
                }
                val hasExplicitDims = nativeWidget.hasExplicitPreferredWidth && nativeWidget.hasExplicitPreferredHeight
                iv.adjustViewBounds = (objectFit == ObjectFit.CONTAIN || objectFit == ObjectFit.SCALE_DOWN) && !hasExplicitDims
                val isDark = AndroidViewHandle.isDarkTheme()
                val effectiveTint = resolveEffectiveTintArgb()
                ImageViewCompat.setImageTintList(
                    iv,
                    effectiveTint?.let { ColorStateList.valueOf(it) }
                )
                val buf = retainedBuffer
                if (buf != null) {
                    val bmp = obtainBitmapForBuffer(buf)
                    if (bmp != null && appliedBitmapRef !== bmp) {
                        iv.setImageBitmap(bmp)
                        appliedBitmapRef = bmp
                        appliedDrawableKey = null
                    }
                } else if (loadingState && !placeholderUrl.isNullOrBlank()) {
                    val key = "ph|$placeholderUrl|$effectiveTint|$isDark"
                    if (appliedDrawableKey != key) {
                        val placeholder = resolveDrawable(iv.context, placeholderUrl!!, effectiveTint)
                        if (placeholder != null) {
                            iv.setImageDrawable(placeholder)
                            appliedDrawableKey = key
                            appliedBitmapRef = null
                        }
                    }
                } else if (!sourceUrl.isNullOrBlank()) {
                    val key = "src|$sourceUrl|$effectiveTint|$isDark"
                    if (appliedDrawableKey != key) {
                        val d = resolveDrawable(iv.context, sourceUrl!!, effectiveTint)
                        if (d != null) {
                            iv.setImageDrawable(d)
                            appliedDrawableKey = key
                            appliedBitmapRef = null
                        }
                    }
                } else if (appliedBitmapRef != null || appliedDrawableKey != null) {
                    iv.setImageDrawable(null)
                    appliedBitmapRef = null
                    appliedDrawableKey = null
                }
                applyFilterEffects(iv)
            } catch (_: Throwable) {
            }
        }
    }

    fun getResolvedDecodeTargetDimensions(): Pair<Int, Int> =
        resolveDecodeTargetDimensions((nativeWidget.androidView?.context) ?: AndroidViewHandle.activeContext)

    private fun resolveDecodeTargetDimensions(ctx: Context?): Pair<Int, Int> {
        val resolveCtx = AndroidViewHandle.resolveDpContext(context = ctx)
        val explicitDpW = (if (nativeWidget.hasExplicitPreferredWidth) nativeWidget.bounds.width.takeIf { it > 0 } else null)
            ?: preferredSizeValue?.width?.takeIf { it > 0 }
            ?: (baseComponentStyle?.width ?: baseComputedStyle?.width)
                ?.takeIf { !it.isAuto && !it.isNone && it.unit != CssUnit.PERCENT }
                ?.resolvePx(resolveCtx)
                ?.roundToInt()
                ?.takeIf { it > 0 }
        val explicitDpH = (if (nativeWidget.hasExplicitPreferredHeight) nativeWidget.bounds.height.takeIf { it > 0 } else null)
            ?: preferredSizeValue?.height?.takeIf { it > 0 }
            ?: (baseComponentStyle?.height ?: baseComputedStyle?.height)
                ?.takeIf { !it.isAuto && !it.isNone && it.unit != CssUnit.PERCENT }
                ?.resolvePx(resolveCtx)
                ?.roundToInt()
                ?.takeIf { it > 0 }
        val explicitW = explicitDpW?.let { AndroidViewHandle.dpToPx(it).coerceAtLeast(it) }
        val explicitH = explicitDpH?.let { AndroidViewHandle.dpToPx(it).coerceAtLeast(it) }
        if (explicitW != null || explicitH != null) {
            val tw = ((explicitW ?: explicitH ?: 512) * 2).coerceIn(64, 2048)
            val th = ((explicitH ?: explicitW ?: 512) * 2).coerceIn(64, 2048)
            return tw to th
        }
        val metrics = ctx?.resources?.displayMetrics
        val maxScreen = if (metrics != null) maxOf(metrics.widthPixels, metrics.heightPixels) else 1280
        val cap = maxScreen.coerceIn(512, 1600)
        return cap to cap
    }

    override fun applyPreferredSizeInternal(size: Size?) {
        super.applyPreferredSizeInternal(size)
        val prevDims = activeRequestedDecodeDims
        val url = sourceUrl
        if (loadingState && prevDims != null && !url.isNullOrBlank() && size != null && (size.width > 0 || size.height > 0)) {
            val newDims = resolveDecodeTargetDimensions((nativeWidget.androidView?.context) ?: AndroidViewHandle.activeContext)
            if (newDims.first <= prevDims.first / 2 || newDims.second <= prevDims.second / 2) {
                setSourceUrl(url)
            }
        }
    }

    override fun setSourceUrl(url: String?) {
        val trimmed = url?.trim()
        if (!trimmed.isNullOrEmpty() && trimmed.startsWith("memory://", ignoreCase = true)) {
            ImageLoader.resolveMemoryBuffer(trimmed)?.let {
                sourceResId = null
                setImageBuffer(it)
                return
            }
        }
        sourceResId = null
        nativeWidget.attributes.remove("sourceResourceId")
        startSourceLoad(
            displayUri = url,
            syncDrawableResolver = { ctx, effectiveTint ->
                if (!url.isNullOrBlank()) resolveDrawable(ctx, url, effectiveTint) else null
            },
            imageSource = url?.takeIf { it.isNotBlank() }?.let { ImageSource.fromUrl(it) }
        )
    }

    override fun setSourceResource(resId: ResourceID?) {
        sourceResId = resId
        if (resId == null) {
            nativeWidget.attributes.remove("sourceResourceId")
            setSourceUrl(null)
            return
        }
        nativeWidget.attributes["sourceResourceId"] = resId.flatName
        val displayUri = ResourceResolver.getUrl(resId).takeIf { it.isNotBlank() }
        startSourceLoad(
            displayUri = displayUri,
            syncDrawableResolver = { ctx, effectiveTint -> resolveDrawable(ctx, resId, effectiveTint) },
            imageSource = ImageSource.fromResource(resId)
        )
    }

    private fun startSourceLoad(
        displayUri: String?,
        syncDrawableResolver: (Context, Int?) -> Drawable?,
        imageSource: ImageSource?
    ) {
        val gen = ++activeLoadGeneration
        activeLoadJob?.cancel()
        activeLoadJob = null
        activeRequestedDecodeDims = null
        appliedBitmapRef = null
        appliedDrawableKey = null
        sourceUrl = displayUri
        if (imageSource != null) {
            if (!displayUri.isNullOrBlank()) {
                nativeWidget.attributes["imageUri"] = displayUri
            } else {
                nativeWidget.attributes.remove("imageUri")
            }
            val ctx = (nativeWidget.androidView?.context) ?: AndroidViewHandle.activeContext
            val effectiveTint = resolveEffectiveTintArgb()
            val resolvedDrawable = if (ctx != null) {
                try {
                    syncDrawableResolver(ctx, effectiveTint)
                } catch (_: Throwable) {
                    null
                }
            } else {
                null
            }
            if (resolvedDrawable != null) {
                retainedBuffer = null
                cachedBufferRef = null
                cachedBufferBytesRef = null
                cachedBufferWidth = -1
                cachedBufferHeight = -1
                cachedBufferBitmap = null
                loadingState = false
                nativeWidget.attributes["isLoading"] = "false"
                nativeWidget.attributes["imageWidth"] = resolvedDrawable.intrinsicWidth.coerceAtLeast(1).toString()
                nativeWidget.attributes["imageHeight"] = resolvedDrawable.intrinsicHeight.coerceAtLeast(1).toString()
                AndroidViewHandle.runOnMainThread {
                    try {
                        val iv = nativeWidget.androidView as? ImageView ?: return@runOnMainThread
                        appliedViewIdentity = System.identityHashCode(iv)
                        ImageViewCompat.setImageTintList(
                            iv,
                            effectiveTint?.let { ColorStateList.valueOf(it) }
                        )
                        iv.setImageDrawable(resolvedDrawable)
                        appliedBitmapRef = null
                        appliedDrawableKey = "src|${displayUri ?: sourceResId?.id}|$effectiveTint|${AndroidViewHandle.isDarkTheme()}"
                        applyFilterEffects(iv)
                    } catch (_: Throwable) {
                    }
                }
                onLoadCallback?.invoke()
                return
            }
            val targetDims = resolveDecodeTargetDimensions(ctx)
            val (targetW, targetH) = targetDims
            val decodeOpts = ImageDecodeOptions(
                targetWidth = targetW,
                targetHeight = targetH,
                preserveAspectRatio = true,
                antialiasing = antialiasing
            )
            val memCached = ImageLoader.getCachedInMemory(imageSource, decodeOpts)
            if (memCached != null) {
                activeRequestedDecodeDims = null
                retainedBuffer = memCached
                loadingState = false
                nativeWidget.attributes["isLoading"] = "false"
                nativeWidget.attributes["imageWidth"] = memCached.width.toString()
                nativeWidget.attributes["imageHeight"] = memCached.height.toString()
                val bmp = obtainBitmapForBuffer(memCached)
                AndroidViewHandle.runOnMainThread {
                    if (gen != activeLoadGeneration) return@runOnMainThread
                    (nativeWidget.androidView as? ImageView)?.let { imageView ->
                        appliedViewIdentity = System.identityHashCode(imageView)
                        ImageViewCompat.setImageTintList(
                            imageView,
                            effectiveTint?.let { ColorStateList.valueOf(it) }
                        )
                        if (bmp != null) {
                            try {
                                imageView.setImageBitmap(bmp)
                                appliedBitmapRef = bmp
                                appliedDrawableKey = null
                                applyFilterEffects(imageView)
                            } catch (_: Throwable) {
                            }
                        }
                    }
                    onLoadCallback?.invoke()
                }
                return
            }

            retainedBuffer = null
            cachedBufferRef = null
            cachedBufferBytesRef = null
            cachedBufferWidth = -1
            cachedBufferHeight = -1
            cachedBufferBitmap = null
            loadingState = true
            nativeWidget.attributes["isLoading"] = "true"
            val phRes = placeholderResId
            val placeholder = placeholderUrl?.takeIf { it.isNotBlank() }
            if ((phRes != null || placeholder != null) && ctx != null) {
                AndroidViewHandle.runOnMainThread {
                    try {
                        val iv = nativeWidget.androidView as? ImageView ?: return@runOnMainThread
                        appliedViewIdentity = System.identityHashCode(iv)
                        val phDrawable = when {
                            phRes != null -> resolveDrawable(ctx, phRes, effectiveTint)
                            placeholder != null -> resolveDrawable(ctx, placeholder, effectiveTint)
                            else -> null
                        }
                        phDrawable?.let {
                            iv.setImageDrawable(it)
                            appliedBitmapRef = null
                            appliedDrawableKey = "ph|${phRes?.id ?: placeholder}|$effectiveTint"
                            applyFilterEffects(iv)
                        }
                    } catch (_: Throwable) {
                    }
                }
            }
            activeRequestedDecodeDims = targetDims
            activeLoadJob = ImageLoader.launchLoad(
                source = imageSource,
                options = decodeOpts,
                onLoaded = { buf ->
                    if (gen != activeLoadGeneration) return@launchLoad
                    activeRequestedDecodeDims = null
                    retainedBuffer = buf
                    loadingState = false
                    nativeWidget.attributes["isLoading"] = "false"
                    nativeWidget.attributes["imageWidth"] = buf.width.toString()
                    nativeWidget.attributes["imageHeight"] = buf.height.toString()
                    val bmp = obtainBitmapForBuffer(buf)
                    AndroidViewHandle.runOnMainThread {
                        if (gen != activeLoadGeneration) return@runOnMainThread
                        (nativeWidget.androidView as? ImageView)?.let { imageView ->
                            appliedViewIdentity = System.identityHashCode(imageView)
                            if (bmp != null) {
                                try {
                                    imageView.setImageBitmap(bmp)
                                    appliedBitmapRef = bmp
                                    appliedDrawableKey = null
                                    applyFilterEffects(imageView)
                                } catch (_: Throwable) {
                                }
                            }
                        }
                        onLoadCallback?.invoke()
                    }
                },
                onError = {
                    if (gen != activeLoadGeneration) return@launchLoad
                    activeRequestedDecodeDims = null
                    loadingState = false
                    nativeWidget.attributes["isLoading"] = "false"
                    AndroidViewHandle.runOnMainThread {
                        if (gen != activeLoadGeneration) return@runOnMainThread
                        onErrorCallback?.invoke()
                    }
                }
            )
        } else {
            loadingState = false
            retainedBuffer = null
            cachedBufferRef = null
            cachedBufferBytesRef = null
            cachedBufferWidth = -1
            cachedBufferHeight = -1
            cachedBufferBitmap = null
            appliedBitmapRef = null
            appliedDrawableKey = null
            nativeWidget.attributes.remove("imageUri")
            nativeWidget.attributes.remove("imageWidth")
            nativeWidget.attributes.remove("imageHeight")
            nativeWidget.attributes["isLoading"] = "false"
            AndroidViewHandle.runOnMainThread {
                (nativeWidget.androidView as? ImageView)?.let { iv ->
                    appliedViewIdentity = System.identityHashCode(iv)
                    try {
                        iv.setImageDrawable(null)
                        appliedBitmapRef = null
                        appliedDrawableKey = null
                        applyFilterEffects(iv)
                    } catch (_: Throwable) {
                    }
                }
            }
        }
    }

    override fun getSourceUrl(): String? = sourceUrl

    override fun setImageBuffer(buffer: ImageBuffer?) {
        activeLoadGeneration++
        activeLoadJob?.cancel()
        activeLoadJob = null
        activeRequestedDecodeDims = null
        appliedDrawableKey = null
        if (buffer == null) {
            loadingState = false
            sourceUrl = null
            retainedBuffer = null
            cachedBufferRef = null
            cachedBufferBytesRef = null
            cachedBufferWidth = -1
            cachedBufferHeight = -1
            cachedBufferBitmap = null
            appliedBitmapRef = null
            nativeWidget.attributes.remove("imageUri")
            nativeWidget.attributes.remove("imageWidth")
            nativeWidget.attributes.remove("imageHeight")
            nativeWidget.attributes["isLoading"] = "false"
            AndroidViewHandle.runOnMainThread {
                (nativeWidget.androidView as? ImageView)?.let { iv ->
                    appliedViewIdentity = System.identityHashCode(iv)
                    try {
                        iv.setImageDrawable(null)
                        appliedBitmapRef = null
                        appliedDrawableKey = null
                    } catch (_: Throwable) {
                    }
                }
            }
            return
        }
        val memoryUri = "memory://imagebuffer/${buffer.width}x${buffer.height}@${buffer.hashCode()}"
        ImageLoader.registerMemoryBuffer(memoryUri, buffer)
        sourceUrl = memoryUri
        loadingState = false
        retainedBuffer = buffer
        appliedBitmapRef = null
        nativeWidget.attributes["imageUri"] = memoryUri
        nativeWidget.attributes["imageWidth"] = buffer.width.toString()
        nativeWidget.attributes["imageHeight"] = buffer.height.toString()
        nativeWidget.attributes["isLoading"] = "false"
        syncAndroidView()
        onLoadCallback?.invoke()
    }

    override fun setPlaceholderUrl(url: String?) {
        placeholderResId = null
        placeholderUrl = url
        nativeWidget.attributes.remove("placeholderResourceId")
        if (url != null) {
            nativeWidget.attributes["placeholderUri"] = url
        } else {
            nativeWidget.attributes.remove("placeholderUri")
        }
        if (loadingState && retainedBuffer == null) {
            syncAndroidView()
        }
    }

    override fun setPlaceholderResource(resId: ResourceID?) {
        placeholderResId = resId
        placeholderUrl = resId?.let { ResourceResolver.getUrl(it).takeIf { u -> u.isNotBlank() } }
        if (resId != null) {
            nativeWidget.attributes["placeholderResourceId"] = resId.flatName
            if (placeholderUrl != null) {
                nativeWidget.attributes["placeholderUri"] = placeholderUrl!!
            } else {
                nativeWidget.attributes.remove("placeholderUri")
            }
        } else {
            nativeWidget.attributes.remove("placeholderResourceId")
            nativeWidget.attributes.remove("placeholderUri")
        }
        if (loadingState && retainedBuffer == null) {
            syncAndroidView()
        }
    }

    override fun getPlaceholderUrl(): String? = placeholderUrl

    override fun setAntialiasing(enabled: Boolean) {
        antialiasing = enabled
        nativeWidget.attributes["antialiasing"] = enabled.toString()
        nativeWidget.attributes["filterBitmap"] = enabled.toString()
    }

    override fun isAntialiasing(): Boolean = antialiasing

    override fun isLoading(): Boolean = loadingState

    override fun setFallbackText(fallback: String?) {
        nativeWidget.tagId = fallback ?: ""
    }

    override fun setObjectFit(fit: ObjectFit) {
        objectFit = fit
        nativeWidget.attributes["scaleType"] = fit.name.lowercase()
        syncAndroidView()
    }

    override fun getObjectFit(): ObjectFit = objectFit

    override fun setTintColor(color: RgbaColor?) {
        tintColor = color
        if (color != null) {
            nativeWidget.attributes["tintColor"] = color.toHex()
        } else {
            nativeWidget.attributes.remove("tintColor")
        }
        syncAndroidView()
    }

    override fun getTintColor(): RgbaColor? = tintColor

    override fun setTintMode(mode: ImageTintMode) {
        tintMode = mode
        nativeWidget.attributes["tintMode"] = mode.name
        syncAndroidView()
    }

    override fun getTintMode(): ImageTintMode = tintMode

    override fun setCssFilter(filter: CssFilter?) {
        cssFilter = filter
        if (filter != null && !filter.isNone) {
            nativeWidget.attributes["cssFilter"] = AndroidStyledVisualUtil.formatCssFilter(filter)
        } else {
            nativeWidget.attributes.remove("cssFilter")
        }
        syncAndroidView()
    }

    override fun getCssFilter(): CssFilter? = cssFilter

    override fun setOnLoad(listener: (() -> Unit)?) {
        onLoadCallback = listener
    }

    override fun setOnError(listener: (() -> Unit)?) {
        onErrorCallback = listener
    }

    override fun dispose() {
        activeLoadJob?.cancel()
        activeLoadJob = null
        activeRequestedDecodeDims = null
        retainedBuffer = null
        cachedBufferRef = null
        cachedBufferBytesRef = null
        cachedBufferWidth = -1
        cachedBufferHeight = -1
        cachedBufferBitmap = null
        appliedBitmapRef = null
        appliedDrawableKey = null
        super.dispose()
    }

    companion object {
        private val decodedResourceBitmapCache = ConcurrentHashMap<String, Bitmap>()
        private val sharedBufferBitmapCache = java.util.WeakHashMap<ImageBuffer, Bitmap>()
        private val resourceIdentifierCache =
            java.util.WeakHashMap<android.content.res.Resources, ConcurrentHashMap<String, Int>>()

        internal fun getCachedIdentifier(
            resources: android.content.res.Resources,
            entryName: String,
            defType: String,
            packageName: String
        ): Int {
            if (entryName.isEmpty() || packageName.isEmpty()) return 0
            val perResources = synchronized(resourceIdentifierCache) {
                resourceIdentifierCache.getOrPut(resources) { ConcurrentHashMap() }
            }
            val key = "$packageName|$defType|$entryName"
            return perResources.computeIfAbsent(key) {
                try {
                    resources.getIdentifier(entryName, defType, packageName)
                } catch (_: Throwable) {
                    0
                }
            }
        }

        internal fun bakeTintedDrawable(
            context: Context,
            source: Drawable,
            targetPx: Int,
            tintArgb: Int
        ): Drawable {
            val size = targetPx.coerceAtLeast(1)
            val softBmp = extractSoftwareArgb8888Bitmap(source, size)
            val pixels = IntArray(size * size)
            softBmp.getPixels(pixels, 0, size, 0, 0, size, size)
            val tintRgb = tintArgb and 0x00FFFFFF
            val tintAlpha = (tintArgb ushr 24) and 0xFF
            for (i in pixels.indices) {
                val a = (pixels[i] ushr 24) and 0xFF
                if (a > 0) {
                    val outA = if (tintAlpha == 255) a else ((a * tintAlpha) / 255).coerceIn(0, 255)
                    pixels[i] = (outA shl 24) or tintRgb
                } else {
                    pixels[i] = 0
                }
            }
            val tintedBmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
            tintedBmp.setPixels(pixels, 0, size, 0, 0, size, size)
            return BitmapDrawable(context.resources, tintedBmp).mutate().apply {
                setBounds(0, 0, size, size)
            }
        }

        private fun extractSoftwareArgb8888Bitmap(source: Drawable, size: Int): Bitmap {
            if (source is BitmapDrawable) {
                val raw = source.bitmap
                if (raw != null && !raw.isRecycled) {
                    val softwareRaw = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
                        raw.config == Bitmap.Config.HARDWARE
                    ) {
                        raw.copy(Bitmap.Config.ARGB_8888, false)
                    } else {
                        raw
                    }
                    if (softwareRaw != null) {
                        val scaled = if (softwareRaw.width != size || softwareRaw.height != size) {
                            Bitmap.createScaledBitmap(softwareRaw, size, size, true)
                        } else {
                            softwareRaw
                        }
                        if (scaled.config == Bitmap.Config.ARGB_8888) {
                            return scaled
                        }
                        scaled.copy(Bitmap.Config.ARGB_8888, false)?.let { return it }
                    }
                }
            }
            val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)
            val prevBounds = android.graphics.Rect(source.bounds)
            source.setBounds(0, 0, size, size)
            source.draw(canvas)
            source.bounds = prevBounds
            return bmp
        }

        internal fun resolveDrawable(context: Context, resId: ResourceID, tintArgb: Int? = null): Drawable? = try {
            val registered = Resources.activeTable.findResourceId(resId.id) ?: resId
            val candidateIdentifiers = linkedSetOf<String>()
            registered.flatName.takeIf { it.isNotBlank() }?.let { candidateIdentifiers.add(it) }
            val cleanName = registered.name.replace('-', '_').lowercase()
            if (cleanName.isNotEmpty()) {
                candidateIdentifiers.add("app_drawable_$cleanName")
                candidateIdentifiers.add("gui_drawable_$cleanName")
                candidateIdentifiers.add(cleanName)
            }
            resolveDrawableByIdentifiers(
                context = context,
                candidateIdentifiers = candidateIdentifiers,
                matchedTableResId = registered,
                cacheKeyName = cleanName.ifEmpty { registered.flatName },
                tintArgb = tintArgb
            )
        } catch (_: Throwable) {
            null
        }

        internal fun resolveDrawable(context: Context, source: String, tintArgb: Int? = null): Drawable? = try {
            val trimmed = source.trim()
            if (trimmed.isEmpty()) return null

            if (trimmed.startsWith("android.resource://", ignoreCase = true)) {
                val idPart = trimmed.substringAfterLast('/').toIntOrNull()
                if (idPart != null && idPart != 0) {
                    val d = try {
                        AppCompatResources.getDrawable(context, idPart)?.mutate()
                    } catch (_: Throwable) {
                        null
                    }
                    if (d != null) {
                        if (tintArgb != null) DrawableCompat.setTint(d, tintArgb)
                        return d
                    }
                }
            }

            if (trimmed.startsWith("data:image/", ignoreCase = true) && trimmed.contains(";base64,")) {
                val b64 = trimmed.substringAfter(";base64,")
                val bytes = Base64.decode(b64, Base64.DEFAULT)
                val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                if (bmp != null) {
                    val d = BitmapDrawable(context.resources, bmp)
                    if (tintArgb != null) DrawableCompat.setTint(d, tintArgb)
                    return d
                }
            }

            val normalizedPath = trimmed
                .removePrefix("res://")
                .removePrefix("@")
                .replace('\\', '/')
                .trimStart('/')
            val cleanName = normalizedPath
                .removePrefix("drawable/")
                .removePrefix("mipmap/")
                .substringAfterLast('/')
                .substringBeforeLast('.')
                .replace('-', '_')
                .lowercase()

            val matchedTableResId = Resources.activeTable.findResourceId(trimmed)
                ?: Resources.activeTable.findResourceId(ResourceType.DRAWABLE, cleanName)
                ?: Resources.activeTable.getDrawableByName(trimmed)?.resId
                ?: Resources.activeTable.getDrawableByName(cleanName)?.resId

            val candidateIdentifiers = linkedSetOf<String>()
            matchedTableResId?.flatName?.takeIf { it.isNotBlank() }?.let { candidateIdentifiers.add(it) }
            val flattenedPathStem = normalizedPath
                .substringBeforeLast('.')
                .replace('/', '_')
                .replace('-', '_')
                .lowercase()
            if (flattenedPathStem.isNotEmpty() &&
                (flattenedPathStem.startsWith("app_") || flattenedPathStem.startsWith("gui_"))
            ) {
                candidateIdentifiers.add(flattenedPathStem)
            }
            if (cleanName.isNotEmpty()) {
                candidateIdentifiers.add("app_drawable_$cleanName")
                candidateIdentifiers.add("gui_drawable_$cleanName")
                candidateIdentifiers.add("app_$cleanName")
                candidateIdentifiers.add("gui_$cleanName")
                candidateIdentifiers.add(cleanName)
            }

            resolveDrawableByIdentifiers(
                context = context,
                candidateIdentifiers = candidateIdentifiers,
                matchedTableResId = matchedTableResId,
                cacheKeyName = cleanName.ifEmpty { trimmed },
                tintArgb = tintArgb
            )
        } catch (_: Throwable) {
            null
        }

        private val SVG_PATH_ATTR_REGEX = Regex("""<path\b[^>]*\bd\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE)
        private val SVG_VIEWBOX_REGEX = Regex("""viewBox\s*=\s*["']\s*[\d.\-]+\s+[\d.\-]+\s+([\d.]+)\s+([\d.]+)\s*["']""", RegexOption.IGNORE_CASE)

        private fun resolveDrawableByIdentifiers(
            context: Context,
            candidateIdentifiers: Iterable<String>,
            matchedTableResId: ResourceID?,
            cacheKeyName: String,
            tintArgb: Int?
        ): Drawable? {
            val pkg = context.packageName.orEmpty()
            for (entryName in candidateIdentifiers) {
                var resId = getCachedIdentifier(context.resources, entryName, "drawable", pkg)
                if (resId == 0) {
                    resId = getCachedIdentifier(context.resources, entryName, "mipmap", pkg)
                }
                if (resId != 0) {
                    val d = try {
                        AppCompatResources.getDrawable(context, resId)?.mutate()
                    } catch (_: Throwable) {
                        null
                    }
                    if (d != null) {
                        if (tintArgb != null) DrawableCompat.setTint(d, tintArgb)
                        return d
                    }
                }
            }

            val targetResId = matchedTableResId ?: return null
            val bytes = ResourceResolver.getBytes(targetResId)?.takeIf { it.isNotEmpty() } ?: return null
            val decodedBmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
            if (decodedBmp != null) {
                val d = BitmapDrawable(context.resources, decodedBmp).mutate()
                if (tintArgb != null) DrawableCompat.setTint(d, tintArgb)
                return d
            }

            val sizePx = AndroidViewHandle.dpToPx(24).coerceAtLeast(24)
            val decodedBuffer = try {
                ImageLoader.loadFromBytes(bytes, ImageDecodeOptions(targetWidth = sizePx, targetHeight = sizePx, antialiasing = true))
            } catch (_: Throwable) {
                null
            }
            if (decodedBuffer != null && decodedBuffer.width > 0 && decodedBuffer.height > 0) {
                val rgba = decodedBuffer.toRgba8888()
                val pixels = IntArray(rgba.width * rgba.height)
                for (i in pixels.indices) {
                    val o = i * 4
                    val r = rgba.bytes[o].toInt() and 0xFF
                    val g = rgba.bytes[o + 1].toInt() and 0xFF
                    val b = rgba.bytes[o + 2].toInt() and 0xFF
                    val a = rgba.bytes[o + 3].toInt() and 0xFF
                    pixels[i] = (a shl 24) or (r shl 16) or (g shl 8) or b
                }
                val bmp = Bitmap.createBitmap(rgba.width, rgba.height, Bitmap.Config.ARGB_8888)
                bmp.setPixels(pixels, 0, rgba.width, 0, 0, rgba.width, rgba.height)
                val d = BitmapDrawable(context.resources, bmp).mutate()
                if (tintArgb != null) DrawableCompat.setTint(d, tintArgb)
                return d
            }

            val text = bytes.decodeToString()
            val pathMatches = SVG_PATH_ATTR_REGEX.findAll(text).map { it.groupValues[1] }.toList()
            if (pathMatches.isNotEmpty()) {
                val effectiveSvgColor = tintArgb ?: if (AndroidViewHandle.isDarkTheme()) 0xFFECEFF4.toInt() else 0xFF1C1B1F.toInt()
                val cacheKey = "svg:$cacheKeyName:$sizePx:$effectiveSvgColor"
                var bmp = decodedResourceBitmapCache[cacheKey]?.takeIf { !it.isRecycled }
                if (bmp == null) {
                    bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
                    val canvas = Canvas(bmp)
                    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        style = Paint.Style.FILL
                        color = effectiveSvgColor
                    }
                    val drawableMeta = Resources.getDrawable(targetResId)
                    val vbMatch = SVG_VIEWBOX_REGEX.find(text)
                    val vbW = vbMatch?.groupValues?.get(1)?.toFloatOrNull()?.takeIf { it > 0f }
                        ?: drawableMeta?.viewBoxWidth?.takeIf { it > 0f }
                        ?: 24f
                    val vbH = vbMatch?.groupValues?.get(2)?.toFloatOrNull()?.takeIf { it > 0f }
                        ?: drawableMeta?.viewBoxHeight?.takeIf { it > 0f }
                        ?: 24f
                    val matrix = Matrix().apply {
                        setRectToRect(
                            RectF(0f, 0f, vbW, vbH),
                            RectF(0f, 0f, sizePx.toFloat(), sizePx.toFloat()),
                            Matrix.ScaleToFit.CENTER
                        )
                    }
                    for (pathData in pathMatches) {
                        val path = try {
                            PathParser.createPathFromPathData(pathData)
                        } catch (_: Throwable) {
                            null
                        }
                        if (path != null) {
                            path.transform(matrix)
                            canvas.drawPath(path, paint)
                        }
                    }
                    if (decodedResourceBitmapCache.size > 256) {
                        decodedResourceBitmapCache.clear()
                    }
                    decodedResourceBitmapCache[cacheKey] = bmp
                }
                return BitmapDrawable(context.resources, bmp).mutate()
            }
            return null
        }
    }
}
