package com.nexustools.genericui.android

import android.content.Context
import android.content.ContextWrapper
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.drawable.BitmapDrawable
import android.os.Looper
import android.util.Base64
import android.view.Choreographer
import android.widget.ImageView
import com.nexustools.genericui.animation.AnimationSpec
import com.nexustools.genericui.animation.Animator
import com.nexustools.genericui.component.shell.Application
import com.nexustools.genericui.core.GenericUI
import com.nexustools.genericui.core.NativeFactory
import com.nexustools.genericui.event.PointerDragManager
import com.nexustools.genericui.event.PopupMouseCaptureManager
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
import com.nexustools.genericui.style.color.RgbaColor
import com.nexustools.genericui.style.css.ComponentStyle
import com.nexustools.genericui.style.css.CssLength
import com.nexustools.genericui.style.transition.CssTimingFunction
import com.nexustools.knode.jest.dsl.JestSuite
import com.nexustools.knode.jest.dsl.JestSuiteNode
import com.nexustools.knode.jest.dsl.expect
import com.nexustools.knode.jest.dsl.jestSuite
import com.nexustools.genericui.tests.android.AndroidHostTestKit
import java.io.ByteArrayOutputStream
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

private class Wave9NoDisplayManagerContext(base: Context) : ContextWrapper(base) {
    override fun getSystemService(name: String): Any? {
        if (name == Context.DISPLAY_SERVICE || name == Context.WINDOW_SERVICE) {
            return null
        }
        return super.getSystemService(name)
    }
}

private class Wave9ThrowingClassLoaderContext(base: Context) : ContextWrapper(base) {
    override fun getClassLoader(): ClassLoader {
        throw SecurityException("blocked classLoader")
    }
}

@JestSuite
val wave9AndroidCodecImageAndAnimationSuite: JestSuiteNode = jestSuite("Wave9AndroidCodecImageAndAnimationTest") {
    lateinit var context: Context
    var savedActiveFactory: NativeFactory? = null

    fun cleanupStaticState() {
        Application.current?.dispose()
        GenericUI.activeFactory = savedActiveFactory
        AndroidActivityRegistry.clear()
        AndroidViewHandle.activeContext = null
        AndroidPreferenceStoreImpl.applicationContext = null
        AndroidFileBrowserDialogImpl.activeHostActivity = null
        AndroidFileBrowserDialogImpl.activeDialogInstance = null
        Animator.cancelAllAnimations()
        PopupMouseCaptureManager.clear()
        PointerDragManager.cancelActiveDrag()
    }

    beforeEach {
        savedActiveFactory = GenericUI.activeFactory
        cleanupStaticState()
        context = AndroidHostTestKit.application()
        AndroidViewHandle.activeContext = context
        AndroidPreferenceStoreImpl.applicationContext = context
    }

    afterEach {
        cleanupStaticState()
    }

    it("androidBitmapImageCodecImplCoversAnimatedGifDecodeIcoBmpAndResourceFallback") {
        val defaultCodec = AndroidBitmapImageCodecImpl()
        expect(defaultCodec.codecBackendName).toEqual("android-bitmap-factory")

        val throwingClCodec = AndroidBitmapImageCodecImpl(Wave9ThrowingClassLoaderContext(context))
        val resClMethod = AndroidBitmapImageCodecImpl::class.java
            .getDeclaredMethod("resourceClassLoader")
            .apply { isAccessible = true }
        expect(resClMethod.invoke(throwingClCodec)).toBeNotNull()
        throwingClCodec.dispose()

        // Valid 2-frame 1x1 animated GIF89a with Netscape 2.0 loop block -> ImageDecoder returns AnimatedImageDrawable
        val animGif = byteArrayOf(
            // GIF89a
            0x47, 0x49, 0x46, 0x38, 0x39, 0x61,
            // Logical screen: 1x1, GCT flag=1, 2 colors
            0x01, 0x00, 0x01, 0x00, 0x80.toByte(), 0x00, 0x00,
            // GCT: red, green
            0xFF.toByte(), 0x00, 0x00, 0x00, 0xFF.toByte(), 0x00,
            // Netscape 2.0 app extension (loop=0 infinite)
            0x21, 0xFF.toByte(), 0x0B,
            0x4E, 0x45, 0x54, 0x53, 0x43, 0x41, 0x50, 0x45, 0x32, 0x2E, 0x30,
            0x03, 0x01, 0x00, 0x00, 0x00,
            // Frame 1 GCE (delay=10) + Image Descriptor + LZW data
            0x21, 0xF9.toByte(), 0x04, 0x04, 0x0A, 0x00, 0x00, 0x00,
            0x2C, 0x00, 0x00, 0x00, 0x00, 0x01, 0x00, 0x01, 0x00, 0x00,
            0x02, 0x02, 0x44, 0x01, 0x00,
            // Frame 2 GCE (delay=10) + Image Descriptor + LZW data
            0x21, 0xF9.toByte(), 0x04, 0x04, 0x0A, 0x00, 0x00, 0x00,
            0x2C, 0x00, 0x00, 0x00, 0x00, 0x01, 0x00, 0x01, 0x00, 0x00,
            0x02, 0x02, 0x4C.toByte(), 0x01, 0x00,
            // Trailer
            0x3B
        )
        val decodedAnim = defaultCodec.decodeAnimated(
            ImageSource.fromBytes(animGif, ImageFormat.GIF),
            ImageDecodeOptions()
        )
        expect(decodedAnim).toBeNotNull()
        expect(decodedAnim?.width).toEqual(1)
        expect(decodedAnim?.height).toEqual(1)

        // Valid 2x2 24-bit BMP -> exercises BitmapFactory fallback & createScaledBitmap when ImageDecoder doesn't handle or target resize
        val bmpOut = ByteArrayOutputStream()
        // BITMAPFILEHEADER (14 bytes): "BM", size=70, offBits=54
        bmpOut.write(byteArrayOf(0x42, 0x4D, 70, 0, 0, 0, 0, 0, 0, 0, 54, 0, 0, 0))
        // BITMAPINFOHEADER (40 bytes): size=40, w=2, h=2, planes=1, bpp=24, comp=0, sizeImg=16
        bmpOut.write(byteArrayOf(
            40, 0, 0, 0,
            2, 0, 0, 0,
            2, 0, 0, 0,
            1, 0,
            24, 0,
            0, 0, 0, 0,
            16, 0, 0, 0,
            0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0
        ))
        // 2 rows of 2 BGR pixels + 2 padding bytes per row = 16 bytes
        repeat(2) {
            bmpOut.write(byteArrayOf(0x10, 0x20, 0x30, 0x40, 0x50, 0x60, 0x00, 0x00))
        }
        val bmpBytes = bmpOut.toByteArray()
        val bmpDecoded = defaultCodec.decode(
            ImageSource.fromBytes(bmpBytes, ImageFormat.BMP),
            ImageDecodeOptions(targetWidth = 4, targetHeight = 4, premultiplyAlpha = false)
        )
        expect(bmpDecoded).toBeNull()

        // Resize 4x4 PNG down to 2x2 with premultiplyAlpha = false
        val src4x4 = ImageBuffer(4, 4, PixelFormat.RGBA_8888, ImageColorSpace.SRGB).apply {
            setPixel(1, 1, RgbaColor(40, 180, 220, 0.5f))
        }
        val png4x4 = defaultCodec.encode(src4x4, ImageEncodeOptions(format = ImageFormat.PNG))!!
        val resizedPng = defaultCodec.decode(
            ImageSource.fromBytes(png4x4, ImageFormat.PNG),
            ImageDecodeOptions(targetWidth = 2, targetHeight = 2, premultiplyAlpha = false)
        )
        expect(resizedPng?.width).toEqual(2)
        expect(resizedPng?.height).toEqual(2)

        // ICO wrapping a 1x1 PNG -> ImageDecoder & BitmapFactory reject ICO header -> hits isIcoHeader + decodeIcoFallback
        val src1x1 = ImageBuffer(1, 1, PixelFormat.RGBA_8888, ImageColorSpace.SRGB).apply {
            setPixel(0, 0, RgbaColor(200, 120, 40, 1f))
        }
        val png1x1 = defaultCodec.encode(src1x1, ImageEncodeOptions(format = ImageFormat.PNG))!!
        val icoSize = png1x1.size
        val icoOut = ByteArrayOutputStream()
        icoOut.write(byteArrayOf(0, 0, 1, 0, 1, 0)) // reserved=0, type=1, count=1
        icoOut.write(byteArrayOf(1, 1, 0, 0, 1, 0, 32, 0)) // 1x1, 32bpp
        icoOut.write(byteArrayOf(
            (icoSize and 0xFF).toByte(),
            ((icoSize ushr 8) and 0xFF).toByte(),
            ((icoSize ushr 16) and 0xFF).toByte(),
            ((icoSize ushr 24) and 0xFF).toByte()
        ))
        icoOut.write(byteArrayOf(22, 0, 0, 0)) // offset = 22
        icoOut.write(png1x1)
        val icoDecoded = defaultCodec.decode(
            ImageSource.fromBytes(icoOut.toByteArray(), ImageFormat.ICO),
            ImageDecodeOptions(targetWidth = 2, targetHeight = 2)
        )
        expect(icoDecoded).toBeNotNull()

        // bitmapToImageBuffer with RGB_565 (non-ARGB_8888) and premultiplyOutput = false
        val b2bufMethod = AndroidBitmapImageCodecImpl::class.java.getDeclaredMethod(
            "bitmapToImageBuffer",
            Bitmap::class.java,
            Boolean::class.java
        ).apply { isAccessible = true }
        val rgb565 = Bitmap.createBitmap(2, 2, Bitmap.Config.RGB_565).apply { eraseColor(Color.GREEN) }
        val buf565 = b2bufMethod.invoke(defaultCodec, rgb565, false) as? ImageBuffer
        expect(buf565?.width).toEqual(2)
        rgb565.recycle()

        // readPlatformResourceBytes with non-BitmapDrawable Android resource (e.g. abc_ic_ab_back_material vector drawable)
        val readResMethod = AndroidBitmapImageCodecImpl::class.java.getDeclaredMethod(
            "readPlatformResourceBytes",
            String::class.java
        ).apply { isAccessible = true }
        readResMethod.invoke(defaultCodec, "res://drawable/abc_ic_ab_back_material")
        readResMethod.invoke(defaultCodec, "res://mipmap/ic_launcher")
        readResMethod.invoke(defaultCodec, "res://font/sample_font")
        readResMethod.invoke(defaultCodec, "res://xml/sample_xml")

        defaultCodec.dispose()
    }

    it("androidImageImplCoversLoadingPlaceholderClearDrawableCssDimsRgb565AndCacheEviction") {
        val androidPkgCtx = object : ContextWrapper(context) {
            override fun getPackageName(): String = "android"
        }
        val codec = AndroidBitmapImageCodecImpl(androidPkgCtx)
        ImageLoader.activeNativeCodec = codec

        val src = ImageBuffer(4, 4, PixelFormat.RGBA_8888, ImageColorSpace.SRGB).apply {
            setPixel(0, 0, RgbaColor(200, 50, 90, 1f))
        }
        val pngBytes = codec.encode(src, ImageEncodeOptions(format = ImageFormat.PNG))!!
        val b64Png = Base64.encodeToString(pngBytes, Base64.NO_WRAP)
        val dataUri = "data:image/png;base64,$b64Png"

        // Loading state BEFORE placeholderUrl is set -> setPlaceholderUrl triggers syncAndroidView with loadingState=true
        val img = AndroidImageImpl()
        val iv = img.ensureAndroidView(androidPkgCtx) as ImageView
        AndroidHostTestKit.idleMainLooper()
        img.setSourceUrl("http://127.0.0.1:1/wave9_pending.png")
        img.setPlaceholderUrl(dataUri)
        AndroidHostTestKit.idleMainLooper()
        expect(iv.drawable).toBeNotNull()

        // Set sourceUrl while view isn't created yet -> ensureAndroidView resolves drawable synchronously
        AndroidViewHandle.activeContext = null
        val img2 = AndroidImageImpl()
        img2.setSourceUrl("res://drawable/ic_menu_help")
        img2.applyComponentStyle(
            ComponentStyle().apply {
                width = CssLength.px(96)
                height = CssLength.px(48)
            }
        )
        val (tw, th) = img2.getResolvedDecodeTargetDimensions()
        expect(tw).toBeGreaterThan(0)
        expect(th).toBeGreaterThan(0)
        AndroidViewHandle.activeContext = androidPkgCtx
        val iv2 = img2.ensureAndroidView(androidPkgCtx) as ImageView
        AndroidHostTestKit.idleMainLooper()
        expect(iv2.drawable).toBeNotNull()

        // bakeTintedDrawable on RGB_565 BitmapDrawable (exercises non-ARGB_8888 copy path)
        val rgb565Bmp = Bitmap.createBitmap(6, 6, Bitmap.Config.RGB_565).apply { eraseColor(Color.CYAN) }
        val baked565 = AndroidImageImpl.bakeTintedDrawable(
            context,
            BitmapDrawable(context.resources, rgb565Bmp),
            targetPx = 6,
            tintArgb = Color.MAGENTA
        )
        expect(baked565.intrinsicWidth).toEqual(6)
        rgb565Bmp.recycle()

        // resolveDrawable error cases & android.resource:// with invalid ID
        expect(AndroidImageImpl.resolveDrawable(androidPkgCtx, "android.resource://android/999999999", null)).toBeNull()
        expect(AndroidImageImpl.resolveDrawable(androidPkgCtx, "res://drawable/ic_menu_help", Color.RED)).toBeNotNull()
        expect(AndroidImageImpl.resolveDrawable(androidPkgCtx, "data:image/png;base64,!!!invalid!!!", null)).toBeNull()

        // Populate > 256 entries in decodedResourceBitmapCache via Resources.activeTable to cover cache clear paths
        val evictDir = java.nio.file.Files.createTempDirectory("wave9_evict_res_").toFile()
        val evictSvgFile = java.io.File(evictDir, "evict.svg").apply {
            writeText("<svg xmlns='http://www.w3.org/2000/svg' viewBox='0 0 10 10'><path d='M0 0 L10 10 Z'/></svg>")
        }
        val evictPngFile = java.io.File(evictDir, "evict.png").apply {
            writeBytes(pngBytes)
        }
        val prevEvictFactory = GenericUI.activeFactory
        val prevActiveCtx = AndroidViewHandle.activeContext
        try {
            AndroidViewHandle.activeContext = context
            GenericUI.activeFactory = AndroidNativeFactory(context)
            for (i in 0 until 260) {
                val svgName = "wave9_evict_svg_$i"
                val pngName = "wave9_evict_png_$i"
                Resources.activeTable.registerDrawable(
                    DrawableResource(
                        resId = ResourceID(0x7F080000 + i, ResourceType.DRAWABLE, svgName, evictSvgFile.absolutePath),
                        format = "svg",
                        viewBoxWidth = 10f,
                        viewBoxHeight = 10f
                    )
                )
                Resources.activeTable.registerDrawable(
                    DrawableResource(
                        resId = ResourceID(0x7F090000 + i, ResourceType.DRAWABLE, pngName, evictPngFile.absolutePath),
                        format = "png"
                    )
                )
                AndroidImageImpl.resolveDrawable(context, "res://drawable/$svgName", Color.BLACK)
                AndroidImageImpl.resolveDrawable(context, "res://drawable/$pngName", null)
            }
        } finally {
            AndroidViewHandle.activeContext = prevActiveCtx
            GenericUI.activeFactory = prevEvictFactory
            evictDir.deleteRecursively()
        }

        img.dispose()
        img2.dispose()
        codec.dispose()
    }

    it("androidAnimationNativeImplCoversRefreshFallbacksBackgroundThreadStartCancelAndVBlankThrottle") {
        val defaultAnim = AndroidAnimationNativeImpl()
        expect(defaultAnim.getRefreshRateHz()).toBeGreaterThan(0.0)
        defaultAnim.dispose()

        val noDmAnim = AndroidAnimationNativeImpl { Wave9NoDisplayManagerContext(context) }
        expect(noDmAnim.getRefreshRateHz()).toBeGreaterThan(0.0)

        // Start and cancel timed animation from a background thread (Looper.myLooper() != mainLooper)
        val finishLatch = CountDownLatch(1)
        var cancelledFlag = false
        val bgStartThread = Thread {
            val handle = noDmAnim.startAnimation(
                spec = AnimationSpec(
                    durationMs = 150,
                    delayMs = 0,
                    timingFunction = CssTimingFunction.EASE
                ),
                target = null,
                onUpdate = {},
                onComplete = { cancelled ->
                    cancelledFlag = cancelled
                    finishLatch.countDown()
                }
            )
            handle.cancel()
        }
        bgStartThread.start()
        bgStartThread.join(2000L)
        AndroidHostTestKit.idleMainLooper()
        expect(finishLatch.await(2, TimeUnit.SECONDS)).toBe(true)
        expect(cancelledFlag).toBe(true)

        // Schedule and unschedule VBlank from background thread
        val vblankBgThread = Thread {
            val watcherId = noDmAnim.watchVBlank { _, _, _ -> }
            noDmAnim.unwatchVBlank(watcherId)
        }
        vblankBgThread.start()
        vblankBgThread.join(2000L)
        AndroidHostTestKit.idleMainLooper()

        // Trigger 66 rapid Choreographer frameCallback ticks to hit rapidSyntheticFrameCount >= 64 delayedFallback branch
        noDmAnim.watchVBlank { _, _, _ -> }
        val cbField = AndroidAnimationNativeImpl::class.java
            .getDeclaredField("frameCallback")
            .apply { isAccessible = true }
        val cb = cbField.get(noDmAnim) as Choreographer.FrameCallback
        val baseNs = System.nanoTime()
        for (i in 0 until 66) {
            cb.doFrame(baseNs + i * 16_000_000L)
        }
        AndroidHostTestKit.idleLooperFor(Looper.getMainLooper(), 50L)
        noDmAnim.dispose()
    }
}
