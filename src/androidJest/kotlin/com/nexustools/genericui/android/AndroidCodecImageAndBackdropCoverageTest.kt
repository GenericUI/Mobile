package com.nexustools.genericui.android

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.SurfaceTexture
import android.graphics.drawable.ColorDrawable
import android.os.Build
import android.os.SystemClock
import android.util.Base64
import android.view.TextureView
import android.view.View
import android.view.View.MeasureSpec
import android.widget.FrameLayout
import android.widget.ImageView
import com.nexustools.genericui.component.fragment.Fragment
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
import com.nexustools.knode.jest.dsl.JestSuite
import com.nexustools.knode.jest.dsl.JestSuiteNode
import com.nexustools.knode.jest.dsl.expect
import com.nexustools.knode.jest.dsl.jestSuite
import com.nexustools.genericui.tests.android.AndroidHostTestKit
import java.io.ByteArrayOutputStream
import java.io.File

private class CovBackdropActivity : GenericUiFragmentActivity() {
    override fun createFragment(): Fragment = Fragment()
}

@JestSuite
val androidCodecImageAndBackdropCoverageSuite: JestSuiteNode = jestSuite("AndroidCodecImageAndBackdropCoverageTest") {
    lateinit var context: Context
    var savedFactory: NativeFactory? = null

    beforeEach {
        savedFactory = GenericUI.activeFactory
        Application.current?.dispose()
        GenericUI.activeFactory = null
        AndroidActivityRegistry.clear()
        context = AndroidHostTestKit.application()
        AndroidViewHandle.activeContext = context
        AndroidPreferenceStoreImpl.applicationContext = context
    }

    afterEach {
        Application.current?.dispose()
        GenericUI.activeFactory = savedFactory
        AndroidActivityRegistry.clear()
        AndroidViewHandle.activeContext = null
        AndroidPreferenceStoreImpl.applicationContext = null
    }

    it("androidBitmapImageCodecCoversIcoFallbackBitDepthsAnimatedGifAndResourceHelpers") {
        val codec = AndroidBitmapImageCodecImpl(context)

        val src2x2 = ImageBuffer(2, 2, PixelFormat.RGBA_8888, ImageColorSpace.SRGB).apply {
            setPixel(0, 0, RgbaColor(255, 0, 0, 1f))
            setPixel(1, 0, RgbaColor(0, 255, 0, 0.5f))
            setPixel(0, 1, RgbaColor(0, 0, 255, 1f))
            setPixel(1, 1, RgbaColor(255, 255, 255, 1f))
        }
        val png2 = codec.encode(src2x2, ImageEncodeOptions(format = ImageFormat.PNG))!!

        // Exercise private ICO fallback & helper methods directly (since SDK 35 ImageDecoder intercepts ICO)
        val isIcoMethod = AndroidBitmapImageCodecImpl::class.java.getDeclaredMethod(
            "isIcoHeader",
            ByteArray::class.java,
            ImageFormat::class.java
        ).apply { isAccessible = true }
        val decodeIcoMethod = AndroidBitmapImageCodecImpl::class.java.getDeclaredMethod(
            "decodeIcoFallback",
            ByteArray::class.java,
            ImageDecodeOptions::class.java
        ).apply { isAccessible = true }

        expect(isIcoMethod.invoke(codec, byteArrayOf(1, 2, 3), null) as Boolean).toBe(false)
        expect(isIcoMethod.invoke(codec, ByteArray(22).apply { this[2] = 1; this[4] = 1 }, null) as Boolean).toBe(true)

        // 32bpp ICO with zero alpha -> triggers AND mask fallback
        val ico32ZeroAlpha = ByteArrayOutputStream().apply {
            write(byteArrayOf(0, 0, 1, 0, 1, 0))
            val sz = 40 + 16 + 8
            write(byteArrayOf(2, 2, 0, 0, 1, 0, 32, 0, sz.toByte(), 0, 0, 0, 22, 0, 0, 0))
            write(byteArrayOf(40, 0, 0, 0, 2, 0, 0, 0, 4, 0, 0, 0, 1, 0, 32, 0))
            write(ByteArray(24))
            repeat(4) { write(byteArrayOf(10, 20, 30, 0)) }
            write(byteArrayOf(0x00, 0, 0, 0, 0x80.toByte(), 0, 0, 0))
        }.toByteArray()
        val out32 = decodeIcoMethod.invoke(codec, ico32ZeroAlpha, ImageDecodeOptions()) as? ImageBuffer
        expect(out32?.width).toEqual(2)

        // 24bpp ICO + AND mask
        val ico24 = ByteArrayOutputStream().apply {
            write(byteArrayOf(0, 0, 1, 0, 1, 0))
            val sz = 40 + 16 + 8
            write(byteArrayOf(2, 2, 0, 0, 1, 0, 24, 0, sz.toByte(), 0, 0, 0, 22, 0, 0, 0))
            write(byteArrayOf(40, 0, 0, 0, 2, 0, 0, 0, 4, 0, 0, 0, 1, 0, 24, 0))
            write(ByteArray(24))
            repeat(2) { write(byteArrayOf(10, 20, 30, 40, 50, 60, 0, 0)) }
            write(byteArrayOf(0, 0, 0, 0, 0x80.toByte(), 0, 0, 0))
        }.toByteArray()
        val out24 = decodeIcoMethod.invoke(codec, ico24, ImageDecodeOptions()) as? ImageBuffer
        expect(out24?.width).toEqual(2)

        // 8bpp, 4bpp, 1bpp paletted ICO + PNG-in-ICO multi-entry selection
        fun buildPalettedIco(bpp: Int, width: Int, height: Int, xorRowBytes: ByteArray): ByteArray {
            val palCount = 1 shl bpp
            val xorStride = ((width * bpp + 31) / 32) * 4
            val andStride = ((width + 31) / 32) * 4
            val dibSize = 40 + palCount * 4 + xorStride * height + andStride * height
            return ByteArrayOutputStream().apply {
                write(byteArrayOf(0, 0, 1, 0, 1, 0))
                write(byteArrayOf(width.toByte(), height.toByte(), 0, 0, 1, 0, bpp.toByte(), 0))
                write(byteArrayOf((dibSize and 0xFF).toByte(), ((dibSize shr 8) and 0xFF).toByte(), 0, 0, 22, 0, 0, 0))
                write(byteArrayOf(40, 0, 0, 0, width.toByte(), 0, 0, 0, (height * 2).toByte(), 0, 0, 0, 1, 0, bpp.toByte(), 0))
                write(ByteArray(24))
                repeat(palCount) { idx -> write(byteArrayOf(idx.toByte(), 120, 60, 0)) }
                repeat(height) {
                    write(xorRowBytes)
                    if (xorRowBytes.size < xorStride) write(ByteArray(xorStride - xorRowBytes.size))
                }
                repeat(height * andStride) { write(0) }
            }.toByteArray()
        }

        val out8 = decodeIcoMethod.invoke(codec, buildPalettedIco(8, 2, 2, byteArrayOf(0, 1)), ImageDecodeOptions()) as? ImageBuffer
        expect(out8?.width).toEqual(2)
        val out4 = decodeIcoMethod.invoke(codec, buildPalettedIco(4, 2, 2, byteArrayOf(0x10)), ImageDecodeOptions()) as? ImageBuffer
        expect(out4?.width).toEqual(2)
        val out1 = decodeIcoMethod.invoke(codec, buildPalettedIco(1, 2, 2, byteArrayOf(0x80.toByte())), ImageDecodeOptions()) as? ImageBuffer
        expect(out1?.width).toEqual(2)

        // Unsupported bpp (16) -> null, short bytes -> null
        expect(decodeIcoMethod.invoke(codec, buildPalettedIco(16, 2, 2, byteArrayOf(0, 0, 0, 0)), ImageDecodeOptions())).toBeNull()
        expect(decodeIcoMethod.invoke(codec, byteArrayOf(0, 0), ImageDecodeOptions())).toBeNull()

        // PNG-in-ICO with targetWidth picking
        val pngInIco = ByteArrayOutputStream().apply {
            write(byteArrayOf(0, 0, 1, 0, 1, 0))
            write(byteArrayOf(2, 2, 0, 0, 1, 0, 32, 0))
            write(byteArrayOf((png2.size and 0xFF).toByte(), ((png2.size shr 8) and 0xFF).toByte(), 0, 0, 22, 0, 0, 0))
            write(png2)
        }.toByteArray()
        val outPngIco = decodeIcoMethod.invoke(codec, pngInIco, ImageDecodeOptions(targetWidth = 2)) as? ImageBuffer
        expect(outPngIco?.width).toEqual(2)

        // Helper methods: computeInSampleSize, computeTargetDimensions, bitmapToImageBuffer (RGB_565 + premultiply), readAndroidResourceBytes
        val sampleMethod = AndroidBitmapImageCodecImpl::class.java.getDeclaredMethod(
            "computeInSampleSize", Int::class.java, Int::class.java, Int::class.javaObjectType, Int::class.javaObjectType
        ).apply { isAccessible = true }
        expect(sampleMethod.invoke(codec, 64, 64, 16, 16) as Int).toEqual(4)
        expect(sampleMethod.invoke(codec, 0, 0, 16, 16) as Int).toEqual(1)

        val dimsMethod = AndroidBitmapImageCodecImpl::class.java.getDeclaredMethod(
            "computeTargetDimensions", Int::class.java, Int::class.java, ImageDecodeOptions::class.java
        ).apply { isAccessible = true }
        val hOnly = dimsMethod.invoke(codec, 100, 50, ImageDecodeOptions(targetHeight = 25, preserveAspectRatio = true)) as Pair<*, *>
        expect(hOnly.first).toEqual(50)
        expect(hOnly.second).toEqual(25)

        val b2bufMethod = AndroidBitmapImageCodecImpl::class.java.getDeclaredMethod(
            "bitmapToImageBuffer", Bitmap::class.java, Boolean::class.java
        ).apply { isAccessible = true }
        val rgb565 = Bitmap.createBitmap(4, 4, Bitmap.Config.RGB_565)
        val conv565 = b2bufMethod.invoke(codec, rgb565, true) as? ImageBuffer
        expect(conv565?.width).toEqual(4)
        rgb565.recycle()

        val readResMethod = AndroidBitmapImageCodecImpl::class.java.getDeclaredMethod(
            "readAndroidResourceBytes", Context::class.java, String::class.java
        ).apply { isAccessible = true }
        expect(readResMethod.invoke(codec, context, "gui/ext/mod/ui/drawable/missing_cov.png")).toBeNull()
        expect(readResMethod.invoke(codec, context, "gui/raw/missing_cov.bin")).toBeNull()
        expect(readResMethod.invoke(codec, context, "app/font/missing_cov.ttf")).toBeNull()
        expect(readResMethod.invoke(codec, context, "single")).toBeNull()

        // Minimal valid 2-frame animated GIF89a for decodeAnimatedPlatform
        val gifBytes = Base64.decode(
            "R0lGODlhAgACAPAAAP///wAAACH5BAEAAAAALAAAAAACAAIAAAIChFEAOw==",
            Base64.DEFAULT
        )
        val anim = codec.decodeAnimated(ImageSource.fromBytes(gifBytes, ImageFormat.GIF), ImageDecodeOptions())
        expect(anim).toBeNotNull()
        codec.dispose()
    }

    it("androidImageImplCoversPixelFormatsAutoThemeTintPlaceholderAsyncFileAndError") {
        val codec = AndroidBitmapImageCodecImpl(context)
        val pngSrc = ImageBuffer(4, 4, PixelFormat.RGBA_8888, ImageColorSpace.SRGB).apply {
            setPixel(0, 0, RgbaColor(200, 40, 80, 1f))
        }
        val pngBytes = codec.encode(pngSrc, ImageEncodeOptions(format = ImageFormat.PNG))!!
        val b64Png = Base64.encodeToString(pngBytes, Base64.NO_WRAP)

        val tempPng = File.createTempFile("genericui_cov_img_", ".png")
        tempPng.writeBytes(pngBytes)
        try {
            val img = AndroidImageImpl()
            val iv = img.ensureAndroidView(context) as ImageView
            AndroidHostTestKit.idleLooper(context.mainLooper)

            // Non-RGBA_8888 pixel buffer fallback loop (RGB_888)
            val rgbBytes = ByteArray(2 * 2 * 3) { 120.toByte() }
            val rgbBuf = ImageBuffer(2, 2, PixelFormat.RGB_888, ImageColorSpace.SRGB, rgbBytes)
            img.setImageBuffer(rgbBuf)
            img.setTintMode(ImageTintMode.MONOCOLOR_AUTO_THEME)
            img.setCssFilter(CssFilter(blur = CssLength.px(2.5f), opacity = 0.8f, brightness = 1.1f))
            AndroidHostTestKit.idleLooper(context.mainLooper)
            expect(iv.drawable).toBeNotNull()

            // Filter with opacity only (no color matrix, blur = 0)
            img.setCssFilter(CssFilter(opacity = 0.6f))
            AndroidHostTestKit.idleLooper(context.mainLooper)

            // android.resource:// URI resolution
            val resDrawable = AndroidImageImpl.resolveDrawable(
                context,
                "android.resource://${context.packageName}/${android.R.drawable.ic_menu_help}",
                Color.CYAN
            )
            expect(resDrawable).toBeNotNull()

            // Invalid SVG path in ResourceTable triggers safe catch branch
            val badSvgFile = File.createTempFile("genericui_cov_bad_svg_", ".svg")
            badSvgFile.writeText("<svg xmlns='http://www.w3.org/2000/svg' viewBox='0 0 24 24'><path d='NOT_A_VALID_PATH_XYZ'/></svg>")
            val prevSvgFactory = GenericUI.activeFactory
            try {
                GenericUI.activeFactory = AndroidNativeFactory(context)
                val badSvgId = ResourceID(0x7F018801, ResourceType.DRAWABLE, "cov_bad_svg", badSvgFile.absolutePath)
                Resources.activeTable.registerDrawable(
                    DrawableResource(
                        resId = badSvgId,
                        format = "svg",
                        viewBoxWidth = 24f,
                        viewBoxHeight = 24f
                    )
                )
                expect(AndroidImageImpl.resolveDrawable(context, "res://drawable/cov_bad_svg", null)).toBeNotNull()
            } finally {
                GenericUI.activeFactory = prevSvgFactory
                badSvgFile.delete()
            }

            // Async load from temp file with placeholder data URI -> onLoad
            var loads = 0
            var errors = 0
            img.setOnLoad { loads++ }
            img.setOnError { errors++ }
            img.setPlaceholderUrl("data:image/png;base64,$b64Png")
            img.setObjectFit(ObjectFit.CONTAIN)
            img.setSourceUrl(tempPng.toURI().toString())
            val loadDeadline = System.currentTimeMillis() + 3000L
            while (loads == 0 && System.currentTimeMillis() < loadDeadline) {
                AndroidHostTestKit.idleLooper(context.mainLooper)
                if (loads == 0) Thread.sleep(10)
            }
            expect(loads).toBeGreaterThanOrEqual(1)

            // Async error with placeholder
            img.setSourceUrl("file:///definitely_missing_${System.nanoTime()}.png")
            val errDeadline = System.currentTimeMillis() + 3000L
            while (errors == 0 && System.currentTimeMillis() < errDeadline) {
                AndroidHostTestKit.idleLooper(context.mainLooper)
                if (errors == 0) Thread.sleep(10)
            }
            expect(errors).toBeGreaterThanOrEqual(1)

            img.setSourceUrl(null)
            AndroidHostTestKit.idleLooper(context.mainLooper)
            img.dispose()
        } finally {
            tempPng.delete()
            codec.dispose()
        }
    }

    it("textureBackdropSnapshotCacheAndHardwareControllerCoverCaptureBackoffAndEffects") {
        val controller = AndroidHostTestKit.buildActivity(CovBackdropActivity::class.java).setup()
        val activity = controller.get()
        try {
            AndroidHostTestKit.idleLooper(activity.mainLooper)
            val root = FrameLayout(activity)
            val tv = TextureView(activity)
            val fakeSurface = SurfaceTexture(0)
            tv.setSurfaceTexture(fakeSurface)
            root.addView(tv, FrameLayout.LayoutParams(400, 300))

            val overlay = AndroidFlexContainerView(activity).apply {
                backdropBlurPx = 8f
                backdropCornerRadiusPx = 10f
                backdropFilter = CssFilter(
                    blur = CssLength.px(8f),
                    grayscale = 0.5f,
                    opacity = 0.9f
                )
            }
            root.addView(overlay, FrameLayout.LayoutParams(120, 80))
            activity.setContentView(root)
            AndroidHostTestKit.idleLooper(activity.mainLooper)

            root.measure(MeasureSpec.makeMeasureSpec(400, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(300, MeasureSpec.EXACTLY))
            root.layout(0, 0, 400, 300)

            val bmp = Bitmap.createBitmap(400, 300, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)
            root.draw(canvas)
            AndroidHostTestKit.idleLooperFor(activity.mainLooper, 200L)

            // Exercise SnapshotCache internals via reflection to hit capture/backoff/staleness/recycle branches
            val cacheCls = AndroidTextureBackdropSnapshotCache::class.java
            val entriesField = cacheCls.getDeclaredField("entries").apply { isAccessible = true }
            val entriesMap = entriesField.get(AndroidTextureBackdropSnapshotCache) as MutableMap<*, *>
            val entryObj = entriesMap[tv]
            if (entryObj != null) {
                val staleMethod = cacheCls.getDeclaredMethod(
                    "isSnapshotStaleLocked",
                    entryObj.javaClass,
                    Long::class.java
                ).apply { isAccessible = true }
                expect(staleMethod.invoke(AndroidTextureBackdropSnapshotCache, entryObj, SystemClock.elapsedRealtime()) as Boolean).toBe(true)

                val performMethod = cacheCls.getDeclaredMethod(
                    "performScheduledCapture",
                    TextureView::class.java,
                    entryObj.javaClass
                ).apply { isAccessible = true }
                performMethod.invoke(AndroidTextureBackdropSnapshotCache, tv, entryObj)

                val recycleMethod = cacheCls.getDeclaredMethod(
                    "recycleEntryBitmaps",
                    entryObj.javaClass
                ).apply { isAccessible = true }
                recycleMethod.invoke(AndroidTextureBackdropSnapshotCache, entryObj)
            }

            // Exercise RenderEffect builder on SDK >= 31
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val obtainEffectMethod = AndroidHardwareBackdropBlurController::class.java.getDeclaredMethod(
                    "obtainOrBuildRenderEffect",
                    CssFilter::class.java,
                    Float::class.java
                ).apply { isAccessible = true }
                val e1 = obtainEffectMethod.invoke(
                    overlay.backdropController,
                    CssFilter(blur = CssLength.px(6f), grayscale = 0.5f),
                    6f
                )
                expect(e1).toBeNotNull()
                // Second call hits cachedRenderEffect branch
                val e2 = obtainEffectMethod.invoke(
                    overlay.backdropController,
                    CssFilter(blur = CssLength.px(6f), grayscale = 0.5f),
                    6f
                )
                expect(e2).toBe(e1)
                // Color filter without blur
                val e3 = obtainEffectMethod.invoke(
                    overlay.backdropController,
                    CssFilter(contrast = 1.2f),
                    0f
                )
                expect(e3).toBeNotNull()
            }

            overlay.backdropController.release()
            fakeSurface.release()
            bmp.recycle()
        } finally {
            controller.pause().stop().destroy()
        }
    }
}
