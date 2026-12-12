package com.nexustools.genericui.android

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.SurfaceTexture
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.util.Base64
import android.view.TextureView
import android.view.View
import android.view.View.MeasureSpec
import android.widget.FrameLayout
import android.widget.ImageView
import com.nexustools.genericui.animation.AnimationHandle
import com.nexustools.genericui.animation.AnimationSpec
import com.nexustools.genericui.animation.Animator
import com.nexustools.genericui.component.shell.Application
import com.nexustools.genericui.core.GenericUI
import com.nexustools.genericui.core.NativeFactory
import com.nexustools.genericui.enums.ui.ObjectFit
import com.nexustools.genericui.geometry.Size
import com.nexustools.genericui.image.ImageBuffer
import com.nexustools.genericui.image.ImageColorSpace
import com.nexustools.genericui.image.ImageDecodeOptions
import com.nexustools.genericui.image.ImageEncodeOptions
import com.nexustools.genericui.image.ImageFormat
import com.nexustools.genericui.image.ImageLoader
import com.nexustools.genericui.image.ImageSource
import com.nexustools.genericui.image.PixelFormat
import com.nexustools.genericui.res.DrawableResource
import com.nexustools.genericui.res.Resources
import com.nexustools.genericui.resources.ResourceID
import com.nexustools.genericui.resources.ResourceType
import com.nexustools.genericui.style.color.ImageTintMode
import com.nexustools.genericui.style.color.RgbaColor
import com.nexustools.genericui.style.css.CssFilter
import com.nexustools.genericui.style.css.CssLength
import com.nexustools.genericui.style.css.CssShadow
import com.nexustools.genericui.style.transition.CssTimingFunction
import com.nexustools.knode.jest.dsl.JestSuite
import com.nexustools.knode.jest.dsl.JestSuiteNode
import com.nexustools.knode.jest.dsl.expect
import com.nexustools.knode.jest.dsl.jestSuite
import com.nexustools.genericui.tests.android.AndroidHostTestKit
import java.io.ByteArrayOutputStream
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

private class MediaHostActivity : GenericUiFragmentActivity() {
    override fun createFragment() = com.nexustools.genericui.component.fragment.Fragment()
}

@JestSuite
val androidMediaBackdropAndAnimationSuite: JestSuiteNode = jestSuite("AndroidMediaBackdropAndAnimationTest") {
    lateinit var context: Context
    var savedActiveFactory: NativeFactory? = null

    beforeEach {
        savedActiveFactory = GenericUI.activeFactory
        Animator.cancelAllAnimations()
        Application.current?.dispose()
        GenericUI.activeFactory = null
        AndroidHostTestKit.resetChoreographer()
        context = AndroidHostTestKit.application()
        AndroidViewHandle.activeContext = context
        AndroidPreferenceStoreImpl.applicationContext = context
    }

    afterEach {
        Animator.cancelAllAnimations()
        Application.current?.dispose()
        GenericUI.activeFactory = savedActiveFactory
        AndroidHostTestKit.resetChoreographer()
        AndroidViewHandle.activeContext = null
        AndroidPreferenceStoreImpl.applicationContext = null
    }

    it("androidImageImplCoversMemoryUriSvgDrawableResourceBakeTintAndAsyncFallback") {
        val codec = AndroidBitmapImageCodecImpl(context)
        val srcBuf = ImageBuffer(4, 4, PixelFormat.RGBA_8888, ImageColorSpace.SRGB)
        srcBuf.setPixel(1, 1, RgbaColor(20, 200, 120, 1f))
        val pngBytes = codec.encode(srcBuf, ImageEncodeOptions(format = ImageFormat.PNG))!!
        val b64Png = Base64.encodeToString(pngBytes, Base64.NO_WRAP)

        // Register SVG & PNG drawables in Resources.activeTable backed by temp asset files
        val tmpDrawDir = java.nio.file.Files.createTempDirectory("android_media_res_").toFile()
        val svgFile = java.io.File(tmpDrawDir, "cov_svg_icon.svg").apply {
            writeText("<svg xmlns='http://www.w3.org/2000/svg' viewBox='0 0 24 24'><path d='M2 2 L22 2 L22 22 Z'/></svg>")
        }
        val pngFile = java.io.File(tmpDrawDir, "cov_png_icon.png").apply {
            writeBytes(pngBytes)
        }
        val prevResFactory = GenericUI.activeFactory
        try {
            GenericUI.activeFactory = AndroidNativeFactory(context)
            val svgId = ResourceID(0x7F017701, ResourceType.DRAWABLE, "cov_svg_icon", svgFile.absolutePath)
            Resources.activeTable.registerDrawable(
                DrawableResource(
                    resId = svgId,
                    format = "svg",
                    viewBoxWidth = 24f,
                    viewBoxHeight = 24f
                )
            )
            val b64Id = ResourceID(0x7F017702, ResourceType.DRAWABLE, "cov_png_icon", pngFile.absolutePath)
            Resources.activeTable.registerDrawable(
                DrawableResource(
                    resId = b64Id,
                    format = "png"
                )
            )

            val svgResolved = AndroidImageImpl.resolveDrawable(context, "res://drawable/cov_svg_icon", Color.RED)
            expect(svgResolved).toBeNotNull()
            val b64Resolved = AndroidImageImpl.resolveDrawable(context, "res://drawable/cov_png_icon", Color.BLUE)
            expect(b64Resolved).toBeNotNull()
        expect(AndroidImageImpl.resolveDrawable(context, "   ", null)).toBeNull()
        expect(AndroidImageImpl.getCachedIdentifier(context.resources, "", "drawable", context.packageName)).toEqual(0)

        // bakeTintedDrawable on BitmapDrawable (scaled) and ColorDrawable (canvas fallback)
        val rawBmp = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.WHITE) }
        val bakedFromBmp = AndroidImageImpl.bakeTintedDrawable(
            context,
            BitmapDrawable(context.resources, rawBmp),
            targetPx = 12,
            tintArgb = Color.argb(128, 10, 20, 30)
        )
        expect(bakedFromBmp.intrinsicWidth).toEqual(12)
        val bakedFromColor = AndroidImageImpl.bakeTintedDrawable(
            context,
            ColorDrawable(Color.BLACK),
            targetPx = 10,
            tintArgb = Color.GREEN
        )
        expect(bakedFromColor.intrinsicWidth).toEqual(10)
        rawBmp.recycle()

        // AndroidImageImpl lifecycle: memory:// URI, SVG drawable, clear, error callback, properties
        val img = AndroidImageImpl()
        val iv = img.ensureAndroidView(context) as ImageView
        AndroidHostTestKit.idleLooper(context.mainLooper)

        var loadCount = 0
        var errorCount = 0
        img.setOnLoad { loadCount++ }
        img.setOnError { errorCount++ }
        img.setFallbackText("Missing Icon")
        img.setAntialiasing(false)
        expect(img.isAntialiasing()).toBe(false)
        img.setTintColor(RgbaColor(200, 50, 80, 255))
        expect(img.getTintColor()).toEqual(RgbaColor(200, 50, 80, 255))
        img.setTintMode(ImageTintMode.NONE)
        expect(img.getTintMode()).toEqual(ImageTintMode.NONE)

        val memUri = "memory://cov_test_${System.nanoTime()}"
        ImageLoader.registerMemoryBuffer(memUri, srcBuf)
        img.setSourceUrl(memUri)
        AndroidHostTestKit.idleLooper(context.mainLooper)
        expect(loadCount).toBeGreaterThanOrEqual(1)
        expect(iv.drawable).toBeNotNull()

        img.setSourceUrl("res://drawable/cov_svg_icon")
        AndroidHostTestKit.idleLooper(context.mainLooper)
        expect(img.isLoading()).toBe(false)

        // Clear CssFilter and placeholder
        img.setCssFilter(CssFilter(blur = CssLength.px(2f), grayscale = 0.5f))
        expect(img.getCssFilter()).toBeNotNull()
        img.setCssFilter(null)
        expect(img.getCssFilter()).toBeNull()
        img.setPlaceholderUrl(null)
        expect(img.getPlaceholderUrl()).toBeNull()

        // Trigger failed async load + applyPreferredSizeInternal resize while loading
        img.applyPreferredSizeInternal(Size(256, 256))
        img.setSourceUrl("file:///nonexistent_cov_path_${System.nanoTime()}.png")
        img.applyPreferredSizeInternal(Size(48, 48))
        AndroidHostTestKit.idleLooperFor(context.mainLooper, 200L)

        img.setObjectFit(ObjectFit.COVER)
        img.setObjectFit(ObjectFit.FILL)
        img.setObjectFit(ObjectFit.SCALE_DOWN)
        img.setSourceUrl(null)
        AndroidHostTestKit.idleLooper(context.mainLooper)
        expect(iv.drawable).toBeNull()
        img.dispose()
        } finally {
            GenericUI.activeFactory = prevResFactory
            tmpDrawDir.deleteRecursively()
        }
    }

    it("androidBitmapImageCodecCoversMultiSampleScalingIcoBitDepthsAndResourceBranches") {
        val codec = AndroidBitmapImageCodecImpl(context)

        // Larger 16x16 bitmap decoded with downscaling & non-aspect-preserving & unpremultiplied flags
        val largeBuf = ImageBuffer(16, 16, PixelFormat.RGBA_8888, ImageColorSpace.SRGB)
        for (y in 0 until 16) {
            for (x in 0 until 16) {
                largeBuf.setPixel(x, y, RgbaColor(x * 16, y * 16, 200, 0.5f))
            }
        }
        val png16 = codec.encode(largeBuf, ImageEncodeOptions(format = ImageFormat.PNG))!!
        val stretched = codec.decode(
            ImageSource.fromBytes(png16, ImageFormat.PNG),
            ImageDecodeOptions(targetWidth = 4, targetHeight = 6, preserveAspectRatio = false, premultiplyAlpha = false)
        )
        expect(stretched?.width).toEqual(4)
        expect(stretched?.height).toEqual(6)

        val widthOnly = codec.decode(
            ImageSource.fromBytes(png16, ImageFormat.PNG),
            ImageDecodeOptions(targetWidth = 8, preserveAspectRatio = true)
        )
        expect(widthOnly?.width).toEqual(8)

        // Encode unsupported format returns null
        expect(codec.encode(largeBuf, ImageEncodeOptions(format = ImageFormat.ICO))).toBeNull()

        // 24bpp ICO with 2x2 pixels + AND mask (1 bit per pixel, padded to 4 bytes per row)
        val ico24 = ByteArrayOutputStream().apply {
            write(byteArrayOf(0, 0, 1, 0, 1, 0)) // ICONDIR
            val imgSize = 40 + 16 + 8 // DIB(40) + XOR(2 rows * 8 bytes padded) + AND(2 rows * 4 bytes)
            write(byteArrayOf(2, 2, 0, 0, 1, 0, 24, 0, imgSize.toByte(), 0, 0, 0, 22, 0, 0, 0))
            // BITMAPINFOHEADER: size=40, w=2, h=4, planes=1, bpp=24
            write(byteArrayOf(40, 0, 0, 0, 2, 0, 0, 0, 4, 0, 0, 0, 1, 0, 24, 0))
            write(ByteArray(24))
            // 2 rows of 2 BGR pixels (6 bytes) + 2 padding bytes = 8 bytes/row
            repeat(2) {
                write(byteArrayOf(10, 20, 30, 40, 50, 60, 0, 0))
            }
            // AND mask: row 0 = 0x00 (opaque), row 1 = 0x80 (first pixel transparent)
            write(byteArrayOf(0x00, 0, 0, 0, 0x80.toByte(), 0, 0, 0))
        }.toByteArray()
        val decoded24 = codec.decode(ImageSource.fromBytes(ico24, ImageFormat.ICO), ImageDecodeOptions())
        expect(decoded24?.width).toEqual(2)
        expect(decoded24?.height).toEqual(2)

        // 8bpp paletted ICO + PNG-in-ICO + targetWidth picking
        val ico8AndPng = ByteArrayOutputStream().apply {
            write(byteArrayOf(0, 0, 1, 0, 2, 0)) // 2 entries
            val dibSize = 40 + 1024 + 4 + 4
            val off1 = 6 + 32
            val off2 = off1 + dibSize
            // Entry 0: 1x1 8bpp
            write(byteArrayOf(1, 1, 0, 0, 1, 0, 8, 0))
            write(byteArrayOf((dibSize and 0xFF).toByte(), ((dibSize shr 8) and 0xFF).toByte(), 0, 0))
            write(byteArrayOf((off1 and 0xFF).toByte(), ((off1 shr 8) and 0xFF).toByte(), 0, 0))
            // Entry 1: 16x16 PNG
            write(byteArrayOf(16, 16, 0, 0, 1, 0, 32, 0))
            write(byteArrayOf((png16.size and 0xFF).toByte(), ((png16.size shr 8) and 0xFF).toByte(), 0, 0))
            write(byteArrayOf((off2 and 0xFF).toByte(), ((off2 shr 8) and 0xFF).toByte(), 0, 0))
            // Entry 0 DIB (top-down negative height = -2)
            write(byteArrayOf(40, 0, 0, 0, 1, 0, 0, 0, 0xFE.toByte(), 0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte(), 1, 0, 8, 0))
            write(ByteArray(24))
            // Palette (256 * 4 bytes)
            repeat(256) { idx -> write(byteArrayOf(idx.toByte(), 100, 50, 0)) }
            write(byteArrayOf(1, 0, 0, 0)) // XOR 1 row (padded to 4)
            write(byteArrayOf(0, 0, 0, 0)) // AND 1 row
            // Entry 1 PNG
            write(png16)
        }.toByteArray()
        val pickedSmall = codec.decode(ImageSource.fromBytes(ico8AndPng, ImageFormat.ICO), ImageDecodeOptions(targetWidth = 1))
        expect(pickedSmall?.width).toEqual(1)
        val pickedLarge = codec.decode(ImageSource.fromBytes(ico8AndPng, ImageFormat.ICO), ImageDecodeOptions(targetWidth = 16))
        expect(pickedLarge?.width).toEqual(16)

        // Non-animated PNG falls back via JvmImageCodecBase.decodeAnimated to a 1-frame AnimatedImage; invalid bytes return null
        val pngAsAnimated = codec.decodeAnimated(ImageSource.fromBytes(png16, ImageFormat.PNG), ImageDecodeOptions())
        expect(pngAsAnimated?.width).toEqual(16)
        expect(pngAsAnimated?.height).toEqual(16)
        expect(pngAsAnimated?.frames?.size).toEqual(1)
        expect(pngAsAnimated?.frames?.firstOrNull()?.durationMs).toEqual(100)
        expect(codec.decodeAnimated(ImageSource.fromBytes(byteArrayOf(1, 2, 3), ImageFormat.UNKNOWN), ImageDecodeOptions())).toBeNull()
        // Resource/asset fallback probes via public decode/probeMetadata safely return null when absent
        expect(codec.decode(ImageSource.fromUrl(""), ImageDecodeOptions())).toBeNull()
        expect(codec.decode(ImageSource.fromUrl("assets://missing_asset.png"), ImageDecodeOptions())).toBeNull()
        expect(codec.probeMetadata(ImageSource.fromUrl("file:///android_asset/missing_asset.png"))).toBeNull()
        expect(codec.decode(ImageSource.fromResource("res://drawable/nonexistent_cov"), ImageDecodeOptions())).toBeNull()
        codec.dispose()
    }

    it("backdropBlurControllerAndTextureSnapshotCacheCoverAttachedTextureAndLifecycle") {
        val controller = AndroidHostTestKit.buildActivity(MediaHostActivity::class.java).setup()
        val activity = controller.get()
        AndroidHostTestKit.idleLooper(activity.mainLooper)

        val rootHost = FrameLayout(activity)
        val texGroup = FrameLayout(activity)
        val tv = TextureView(activity)
        var delegateEvents = 0
        tv.surfaceTextureListener = object : TextureView.SurfaceTextureListener {
            override fun onSurfaceTextureAvailable(s: SurfaceTexture, w: Int, h: Int) { delegateEvents++ }
            override fun onSurfaceTextureSizeChanged(s: SurfaceTexture, w: Int, h: Int) { delegateEvents++ }
            override fun onSurfaceTextureDestroyed(s: SurfaceTexture): Boolean { delegateEvents++; return true }
            override fun onSurfaceTextureUpdated(s: SurfaceTexture) { delegateEvents++ }
        }
        texGroup.addView(tv, FrameLayout.LayoutParams(200, 200))
        texGroup.scrollTo(4, 6)
        rootHost.addView(texGroup, FrameLayout.LayoutParams(240, 240))

        val blurOverlay = AndroidFlexContainerView(activity).apply {
            backdropBlurPx = 10f
            backdropCornerRadiusPx = 14f
            backdropFilter = CssFilter(
                blur = CssLength.px(10f),
                brightness = 1.1f,
                contrast = 1.05f,
                saturate = 1.15f,
                dropShadow = CssShadow(
                    offsetX = CssLength.px(2f),
                    offsetY = CssLength.px(4f),
                    blurRadius = CssLength.px(6f),
                    color = RgbaColor(0, 0, 0, 120)
                )
            )
            backdropOverlayDrawable = ColorDrawable(Color.argb(40, 255, 255, 255))
        }
        rootHost.addView(blurOverlay, FrameLayout.LayoutParams(160, 100))
        activity.setContentView(rootHost)
        AndroidHostTestKit.idleLooper(activity.mainLooper)

        rootHost.measure(MeasureSpec.makeMeasureSpec(240, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(240, MeasureSpec.EXACTLY))
        rootHost.layout(0, 0, 240, 240)

        val bmp = Bitmap.createBitmap(240, 240, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        rootHost.draw(canvas)
        // Draw twice to hit cachedBackdropBitmap / cachedBackdropPixels reuse
        rootHost.draw(canvas)

        expect(blurOverlay.backdropController.isActivelyVisibleForBackdrop()).toBe(true)
        expect(AndroidTextureBackdropSnapshotCache.hasEntryFor(tv)).toBe(true)
        expect(AndroidTextureBackdropSnapshotCache.snapshotCaptureIntervalMs(0)).toEqual(100L)
        expect(AndroidTextureBackdropSnapshotCache.snapshotCaptureIntervalMs(3)).toEqual(800L)

        // Exercise TextureSnapshotCache relay listener, suppression, and invalidation
        val fakeSurface = SurfaceTexture(0)
        tv.surfaceTextureListener?.onSurfaceTextureAvailable(fakeSurface, 200, 200)
        tv.surfaceTextureListener?.onSurfaceTextureSizeChanged(fakeSurface, 200, 200)
        tv.surfaceTextureListener?.onSurfaceTextureUpdated(fakeSurface)
        AndroidTextureBackdropSnapshotCache.onTextureFrameAvailable(tv)
        AndroidTextureBackdropSnapshotCache.setCaptureSuppressed(tv, true)
        expect(AndroidTextureBackdropSnapshotCache.getCachedBitmap(tv)).toBeNull()
        AndroidTextureBackdropSnapshotCache.setCaptureSuppressed(tv, false)
        AndroidTextureBackdropSnapshotCache.getCachedBitmap(tv)
        AndroidTextureBackdropSnapshotCache.invalidate(tv)
        expect(tv.surfaceTextureListener?.onSurfaceTextureDestroyed(fakeSurface)).toBe(true)
        expect(delegateEvents).toBeGreaterThanOrEqual(4)
        fakeSurface.release()

        // Zero-opacity backdrop filter short-circuits cleanly
        blurOverlay.backdropFilter = CssFilter(blur = CssLength.px(8f), opacity = 0f)
        blurOverlay.backdropController.drawBackdropIfActive(canvas)

        blurOverlay.backdropController.release()
        expect(AndroidTextureBackdropSnapshotCache.hasEntryFor(tv)).toBe(false)
        bmp.recycle()
        controller.pause().stop().destroy()
    }

    it("androidAnimationNativeImplCoversRefreshRateStartCancelBackgroundThreadAndDispose") {
        val scheduler = AndroidAnimationNativeImpl { context }
        try {
            expect(scheduler.getRefreshRateHz() > 0.0).toBe(true)

            // Pause Choreographer during cancel tests so ValueAnimator stays in-flight until cancel()
            AndroidHostTestKit.setChoreographerPaused(true)
            var finishedCancelled: Boolean? = null
            val handle = scheduler.startAnimation(
                spec = AnimationSpec(durationMs = 300, delayMs = 20, timingFunction = CssTimingFunction.EASE),
                target = null,
                onUpdate = {},
                onComplete = { finishedCancelled = it }
            )
            expect(handle.isRunning).toBe(true)
            handle.cancel()
            AndroidHostTestKit.idleLooper(context.mainLooper)
            expect(finishedCancelled).toEqual(true)

            // Start & cancel from a background thread to exercise Handler(mainLooper).post branches
            val bgLatch = CountDownLatch(1)
            var bgHandle: AnimationHandle? = null
            var bgCancelledState: Boolean? = null
            Thread {
                bgHandle = scheduler.startAnimation(
                    spec = AnimationSpec(durationMs = 200, timingFunction = CssTimingFunction.LINEAR),
                    target = null,
                    onUpdate = {},
                    onComplete = { bgCancelledState = it }
                )
                bgLatch.countDown()
            }.start()
            expect(bgLatch.await(5, TimeUnit.SECONDS)).toBe(true)
            AndroidHostTestKit.idleLooper(context.mainLooper)
            val cancelThreadLatch = CountDownLatch(1)
            Thread {
                bgHandle?.cancel()
                cancelThreadLatch.countDown()
            }.start()
            expect(cancelThreadLatch.await(5, TimeUnit.SECONDS)).toBe(true)
            AndroidHostTestKit.idleLooper(context.mainLooper)
            expect(bgCancelledState).toEqual(true)

            // Natural completion + VBlank scheduling + dispose while scheduled
            AndroidHostTestKit.setChoreographerPaused(false)
            var naturalUpdates = 0
            var naturalCancelled: Boolean? = null
            val naturalHandle = scheduler.startAnimation(
                spec = AnimationSpec(durationMs = 120, timingFunction = CssTimingFunction.LINEAR),
                target = null,
                onUpdate = { naturalUpdates++ },
                onComplete = { naturalCancelled = it }
            )
            AndroidHostTestKit.idleLooperFor(context.mainLooper, 250L)
            expect(naturalHandle.isRunning).toBe(false)
            expect(naturalUpdates > 0).toBe(true)
            expect(naturalCancelled).toEqual(false)

            scheduler.watchVBlank { _, _, _ -> }
            AndroidHostTestKit.idleLooperFor(context.mainLooper, 20L)
            scheduler.dispose()
            expect(scheduler.isChoreographerFrameScheduled).toBe(false)
        } finally {
            AndroidHostTestKit.resetChoreographer()
            scheduler.dispose()
        }
    }
}
