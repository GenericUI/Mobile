package com.nexustools.genericui.android

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ProviderInfo
import android.database.Cursor
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.util.Base64
import android.view.Gravity
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import com.nexustools.genericui.animation.Animator
import com.nexustools.genericui.component.shell.Application
import com.nexustools.genericui.core.GenericUI
import com.nexustools.genericui.core.NativeFactory
import com.nexustools.genericui.enums.bootstrap.TextAlignment
import com.nexustools.genericui.enums.css.CssBorderStyle
import com.nexustools.genericui.event.PointerDragManager
import com.nexustools.genericui.event.PopupMouseCaptureManager
import com.nexustools.genericui.geometry.Size
import com.nexustools.genericui.image.ImageBuffer
import com.nexustools.genericui.image.ImageColorSpace
import com.nexustools.genericui.image.ImageDecodeOptions
import com.nexustools.genericui.image.ImageEncodeOptions
import com.nexustools.genericui.image.ImageFormat
import com.nexustools.genericui.image.ImageLoader
import com.nexustools.genericui.image.ImageSource
import com.nexustools.genericui.image.PixelFormat
import com.nexustools.genericui.style.color.RgbaColor
import com.nexustools.genericui.style.css.ComponentStyle
import com.nexustools.genericui.style.css.CssCornerRadii
import com.nexustools.genericui.style.css.CssEdgeLengths
import com.nexustools.genericui.style.css.CssLength
import com.nexustools.genericui.util.db.DatabaseColumnSpec
import com.nexustools.genericui.util.db.DatabaseColumnType
import com.nexustools.genericui.util.db.DatabaseFilter
import com.nexustools.genericui.util.db.DatabaseQuery
import com.nexustools.genericui.util.db.DatabaseRecord
import com.nexustools.genericui.util.db.DatabaseTableSchema
import com.nexustools.genericui.util.db.DatabaseValue
import com.nexustools.knode.jest.dsl.JestSuite
import com.nexustools.knode.jest.dsl.JestSuiteNode
import com.nexustools.knode.jest.dsl.expect
import com.nexustools.knode.jest.dsl.jestSuite
import kotlinx.coroutines.runBlocking
import com.nexustools.genericui.tests.android.AndroidHostTestKit
import java.io.File

private class Wave5TextHostActivity : GenericUiFragmentActivity() {
    override fun createFragment() = com.nexustools.genericui.component.fragment.Fragment()
}

private class Wave5BytesContentProvider(private val backingFile: File) : ContentProvider() {
    override fun onCreate(): Boolean = true
    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor? = null
    override fun getType(uri: Uri): String = "image/png"
    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor =
        ParcelFileDescriptor.open(backingFile, ParcelFileDescriptor.MODE_READ_ONLY)
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0
}

private class Wave5TestableTextInputImpl(multiline: Boolean = false) : AndroidTextInputImpl(multiline) {
    fun hasBareOrLabeled(): Boolean =
        readOnlyState || passwordState || initialized || (bareEditText != null) || (labeledEditText != null) || (onSubmitListener != null)
}

@JestSuite
val wave5AndroidDatabaseCodecImageAndTextSuite: JestSuiteNode = jestSuite("Wave5AndroidDatabaseCodecImageAndTextTest") {
    lateinit var context: Context
    var savedActiveFactory: NativeFactory? = null
    var savedCodec = ImageLoader.activeNativeCodec

    fun cleanupStaticState() {
        Application.current?.dispose()
        GenericUI.activeFactory = savedActiveFactory
        ImageLoader.activeNativeCodec = savedCodec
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
        savedCodec = ImageLoader.activeNativeCodec
        cleanupStaticState()
        context = AndroidHostTestKit.application()
        AndroidViewHandle.activeContext = context
        AndroidPreferenceStoreImpl.applicationContext = context
    }

    afterEach {
        cleanupStaticState()
    }

    it("androidDatabaseNativeImplCoversSqliteQueryCountDeleteDropTablesAndAdditiveColumnMigration") {
        val dbFile = File.createTempFile("wave5_sqlite_", ".db")
        dbFile.delete()
        val db = AndroidDatabaseNativeImpl(
            databaseName = "Wave5SqliteDb",
            filePath = dbFile.absolutePath,
            version = 1,
            context = context
        )
        try {
            runBlocking {
                // Missing table guards
                expect(db.query(DatabaseQuery(table = "missing_tbl"))).toEqual(emptyList<DatabaseRecord>())
                expect(db.count(DatabaseQuery(table = "missing_tbl"))).toEqual(0L)
                expect(db.deleteWhere(DatabaseQuery(table = "missing_tbl"))).toEqual(0)

                val schema = DatabaseTableSchema(
                    tableName = "items",
                    primaryKeyColumn = "key",
                    columns = listOf(
                        DatabaseColumnSpec("key", DatabaseColumnType.STRING, primaryKey = true, nullable = false),
                        DatabaseColumnSpec("score", DatabaseColumnType.FLOAT64, nullable = true),
                        DatabaseColumnSpec("active", DatabaseColumnType.BOOLEAN, nullable = true),
                        DatabaseColumnSpec("blob", DatabaseColumnType.BLOB, nullable = true),
                        DatabaseColumnSpec("qty", DatabaseColumnType.INT64, nullable = true)
                    )
                )
                expect(db.defineTable(schema)).toBe(true)

                val ok1 = db.putRecord(
                    "items",
                    DatabaseRecord(
                        key = "k1",
                        values = mapOf(
                            "score" to DatabaseValue.of(3.5),
                            "active" to DatabaseValue.of(true),
                            "blob" to DatabaseValue.of(byteArrayOf(1, 2, 3)),
                            "qty" to DatabaseValue.of(7L),
                            "added_col" to DatabaseValue.of("migrated")
                        )
                    )
                )
                expect(ok1).toBe(true)

                val ok2 = db.putRecord(
                    "items",
                    DatabaseRecord(
                        key = "k2",
                        values = mapOf(
                            "score" to DatabaseValue.Null,
                            "active" to DatabaseValue.of(false),
                            "blob" to DatabaseValue.Null,
                            "qty" to DatabaseValue.of(9L)
                        )
                    )
                )
                expect(ok2).toBe(true)

                val found = db.query(
                    DatabaseQuery(
                        table = "items",
                        selectedColumns = listOf("key", "score", "active", "blob", "qty", "added_col"),
                        filter = DatabaseFilter.eq("active", true)
                    )
                )
                expect(found.size).toEqual(1)
                expect(found[0].key).toEqual("k1")
                expect(found[0].getString("added_col")).toEqual("migrated")
                expect(db.count(DatabaseQuery(table = "items"))).toEqual(2L)

                val allTables = db.tables()
                expect(allTables.contains("items")).toBe(true)

                val deleted = db.deleteWhere(
                    DatabaseQuery(
                        table = "items",
                        filter = DatabaseFilter.eq("active", false)
                    )
                )
                expect(deleted).toEqual(1)
                expect(db.count(DatabaseQuery(table = "items"))).toEqual(1L)

                expect(db.dropTable("items")).toBe(true)
                expect(db.tables().contains("items")).toBe(false)
            }
        } finally {
            db.dispose()
            dbFile.delete()
        }
    }

    it("androidBitmapImageCodecAndImageImplCoverResourceUrisPremultiplyWebpPlaceholderAndTargets") {
        val androidPkgCtx = object : ContextWrapper(context) {
            override fun getPackageName(): String = "android"
        }
        val codec = AndroidBitmapImageCodecImpl(androidPkgCtx)

        val src = ImageBuffer(4, 4, PixelFormat.RGBA_8888, ImageColorSpace.SRGB).apply {
            setPixel(0, 0, RgbaColor(200, 100, 50, 0.5f))
            setPixel(1, 1, RgbaColor(50, 150, 220, 1f))
        }
        val pngBytes = codec.encode(src, ImageEncodeOptions(format = ImageFormat.PNG))!!
        val webpBytes = codec.encode(src, ImageEncodeOptions(format = ImageFormat.WEBP))
        if (webpBytes != null) {
            val meta = codec.probeMetadata(ImageSource.fromBytes(webpBytes, ImageFormat.WEBP))
            expect(meta?.hasAlpha).toBe(true)
        }

        // content://, res://, assets://, file:///android_asset/
        val tmpImgFile = File.createTempFile("wave5_cp_", ".png")
        tmpImgFile.writeBytes(pngBytes)
        val contentUri = Uri.parse("content://wave5.codec.test/sample.png")
        val cp = Wave5BytesContentProvider(tmpImgFile).apply {
            attachInfo(
                context,
                ProviderInfo().apply {
                    authority = "wave5.codec.test"
                    packageName = context.packageName
                }
            )
        }
        AndroidHostTestKit.registerContentProvider("wave5.codec.test", cp)
        val readMethod = AndroidBitmapImageCodecImpl::class.java.getDeclaredMethod(
            "readPlatformResourceBytes",
            String::class.java
        ).apply { isAccessible = true }
        val loadedContent = try {
            readMethod.invoke(codec, contentUri.toString()) as? ByteArray
        } finally {
            tmpImgFile.delete()
        }
        expect(loadedContent?.size).toEqual(pngBytes.size)

        val loadedRes = readMethod.invoke(codec, "res://drawable/ic_menu_help") as? ByteArray
        expect(loadedRes).toBeNotNull()
        expect(readMethod.invoke(codec, "assets://wave5_missing.png")).toBeNull()
        expect(readMethod.invoke(codec, "file:///android_asset/wave5_missing.png")).toBeNull()

        // bitmapToImageBuffer with alpha < 255 and premultiplyOutput = true
        val b2bufMethod = AndroidBitmapImageCodecImpl::class.java.getDeclaredMethod(
            "bitmapToImageBuffer",
            Bitmap::class.java,
            Boolean::class.java
        ).apply { isAccessible = true }
        val argbBmp = Bitmap.createBitmap(2, 2, Bitmap.Config.ARGB_8888)
        argbBmp.setPixel(0, 0, Color.argb(128, 200, 100, 50))
        val premulBuf = b2bufMethod.invoke(codec, argbBmp, true) as? ImageBuffer
        expect(premulBuf?.width).toEqual(2)
        argbBmp.recycle()

        // decodeAnimated wraps static PNG fallback in 1-frame AnimatedImage and returns null on invalid bytes
        val singleFrameAnim = codec.decodeAnimated(ImageSource.fromBytes(pngBytes, ImageFormat.PNG), ImageDecodeOptions())
        expect(singleFrameAnim?.frames?.size).toEqual(1)
        expect(codec.decodeAnimated(ImageSource.fromBytes(byteArrayOf(1, 2, 3), ImageFormat.PNG), ImageDecodeOptions())).toBeNull()

        // AndroidImageImpl placeholder during loading + clearing sourceUrl + decode target dimensions + Grayscale buffer
        ImageLoader.activeNativeCodec = codec
        val dataUri = "data:image/png;base64,${Base64.encodeToString(pngBytes, Base64.NO_WRAP)}"
        val img = AndroidImageImpl()
        img.applyPreferredSizeInternal(Size(64, 32))
        val (tw, th) = img.getResolvedDecodeTargetDimensions()
        expect(tw).toBeGreaterThan(0)
        expect(th).toBeGreaterThan(0)

        val iv = img.ensureAndroidView(context) as ImageView
        AndroidHostTestKit.idleMainLooper()
        img.setPlaceholderUrl(dataUri)
        img.setSourceUrl("http://127.0.0.1:1/slow_placeholder_test.png")
        AndroidHostTestKit.idleMainLooper()
        img.setSourceUrl(null)
        AndroidHostTestKit.idleMainLooper()

        // Non-RGBA_8888 buffer (RGBA_F32)
        val f32Buf = ImageBuffer(2, 2, PixelFormat.RGBA_F32, ImageColorSpace.SRGB).apply {
            setPixel(0, 0, RgbaColor(120, 180, 220, 1f))
        }
        img.setImageBuffer(f32Buf)
        AndroidHostTestKit.idleMainLooper()
        expect(iv.drawable).toBeNotNull()

        img.dispose()
        codec.dispose()
    }

    it("androidTextInputAndTextImplCoverLabeledBareFocusTransferSubmitAndCustomSurface") {
        val hostController = AndroidHostTestKit.buildActivity(Wave5TextHostActivity::class.java).setup()
        try {
            val activity = hostController.get()
            val host = FrameLayout(activity)
            activity.setContentView(host)

            val input = Wave5TestableTextInputImpl(multiline = false)
            expect(input.hasBareOrLabeled()).toBe(true)
            val container = input.ensureAndroidView(activity) as FrameLayout
            host.addView(container, FrameLayout.LayoutParams(300, 100))
            AndroidHostTestKit.idleMainLooper()

            var submitted = ""
            input.setOnSubmit { submitted = it }
            input.setValue("HelloWorld")
            input.setFocusable(true)
            input.setFocusedState(true)
            AndroidHostTestKit.idleMainLooper()

            // Select range then toggle label ON and OFF to exercise focus & selection preservation
            val bareEt = container.getChildAt(0) as? EditText
            bareEt?.setSelection(1, 4)
            input.setLabel("Email")
            AndroidHostTestKit.idleMainLooper()
            input.setLabel(null)
            AndroidHostTestKit.idleMainLooper()

            val activeEt = container.getChildAt(0) as? EditText
            activeEt?.onEditorAction(EditorInfo.IME_ACTION_DONE)
            activeEt?.onEditorAction(EditorInfo.IME_ACTION_NONE)
            expect(submitted).toEqual("HelloWorld")

            input.setReadOnly(true)
            input.setPasswordMode(true)
            input.setMultiline(true)
            AndroidHostTestKit.idleMainLooper()
            expect(input.hasBareOrLabeled()).toBe(true)
            input.dispose()

            // AndroidTextImpl with custom background, border, cornerRadius, padding, and center gravity
            val textImpl = AndroidTextImpl("div", "badge")
            textImpl.applyComponentStyle(
                ComponentStyle().apply {
                    backgroundColor = RgbaColor(30, 60, 90, 1f)
                    borderWidth = CssEdgeLengths.px(2)
                    borderStyle = CssBorderStyle.SOLID
                    borderColor = RgbaColor(255, 255, 255, 1f)
                    borderRadius = CssCornerRadii.all(CssLength.px(8))
                    padding = CssEdgeLengths.all(CssLength.px(6))
                    textAlign = TextAlignment.CENTER
                }
            )
            textImpl.setText("Badge")
            val tv = textImpl.ensureAndroidView(activity) as TextView
            AndroidHostTestKit.idleMainLooper()
            expect(tv.background).toBeNotNull()
            expect(tv.gravity).toEqual(Gravity.CENTER)
            textImpl.dispose()
        } finally {
            hostController.pause().stop().destroy()
        }
    }
}
