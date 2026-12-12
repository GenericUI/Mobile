package com.nexustools.genericui.android

import android.content.Context
import android.util.Base64
import android.view.View
import android.view.View.MeasureSpec
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.ImageView
import com.nexustools.genericui.component.shell.Application
import com.nexustools.genericui.component.system.PreferenceChangeListener
import com.nexustools.genericui.component.tabs.TabBarStyle
import com.nexustools.genericui.component.tabs.TabIconPlacement
import com.nexustools.genericui.component.tabs.TabPosition
import com.nexustools.genericui.core.GenericUI
import com.nexustools.genericui.enums.ui.ObjectFit
import com.nexustools.genericui.enums.ui.Orientation
import com.nexustools.genericui.geometry.Size
import com.nexustools.genericui.image.ImageBuffer
import com.nexustools.genericui.image.ImageColorSpace
import com.nexustools.genericui.image.ImageDecodeOptions
import com.nexustools.genericui.image.ImageEncodeOptions
import com.nexustools.genericui.image.ImageFormat
import com.nexustools.genericui.image.ImageSource
import com.nexustools.genericui.image.PixelFormat
import com.nexustools.genericui.style.color.ImageTintMode
import com.nexustools.genericui.style.color.RgbaColor
import com.nexustools.genericui.style.css.CssFilter
import com.nexustools.genericui.style.css.CssLength
import com.nexustools.genericui.util.db.DatabaseColumnSpec
import com.nexustools.genericui.util.db.DatabaseColumnType
import com.nexustools.genericui.util.db.DatabaseFilter
import com.nexustools.genericui.util.db.DatabaseQuery
import com.nexustools.genericui.util.db.DatabaseRecord
import com.nexustools.genericui.util.db.DatabaseSortDirection
import com.nexustools.genericui.util.db.DatabaseTableSchema
import com.nexustools.genericui.util.db.DatabaseValue
import com.nexustools.knode.codecs.BinaryValue
import com.nexustools.knode.jest.dsl.JestSuite
import com.nexustools.knode.jest.dsl.JestSuiteNode
import com.nexustools.knode.jest.dsl.expect
import com.nexustools.knode.jest.dsl.jestSuite
import com.nexustools.genericui.tests.android.AndroidHostTestKit
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

@JestSuite
val androidCodecImagePrefsDbTabsAndLazyCoverageSuite: JestSuiteNode = jestSuite("AndroidCodecImagePrefsDbTabsAndLazyCoverageTest") {
    lateinit var context: Context

    beforeEach {
        Application.current?.dispose()
        GenericUI.activeFactory = null
        context = AndroidHostTestKit.application()
        AndroidViewHandle.activeContext = context
        AndroidPreferenceStoreImpl.applicationContext = context
    }

    afterEach {
        Application.current?.dispose()
        GenericUI.activeFactory = null
        AndroidViewHandle.activeContext = null
        AndroidPreferenceStoreImpl.applicationContext = null
    }

    it("androidBitmapImageCodecEncodesDecodesProbesAndHandlesIcoFallback") {
        val codec = AndroidBitmapImageCodecImpl(context)
        expect(codec.codecBackendName).toEqual("android-bitmap-factory")

        val src = ImageBuffer(8, 8, PixelFormat.RGBA_8888, ImageColorSpace.SRGB)
        for (y in 0 until 8) {
            for (x in 0 until 8) {
                src.setPixel(x, y, RgbaColor(x * 30, y * 30, 180, if (x == 0) 0.5f else 1f))
            }
        }

        val pngBytes = codec.encode(src, ImageEncodeOptions(format = ImageFormat.PNG))
        expect(pngBytes).toBeNotNull()
        val jpegBytes = codec.encode(src, ImageEncodeOptions(format = ImageFormat.JPEG, quality = 80))
        expect(jpegBytes).toBeNotNull()
        val webpBytes = codec.encode(src, ImageEncodeOptions(format = ImageFormat.WEBP, quality = 80))
        expect(webpBytes).toBeNotNull()

        val meta = codec.probeMetadata(ImageSource.fromBytes(pngBytes!!, ImageFormat.PNG))
        expect(meta?.width).toEqual(8)
        expect(meta?.height).toEqual(8)
        expect(meta?.hasAlpha).toBe(true)

        val decodedPng = codec.decode(
            ImageSource.fromBytes(pngBytes, ImageFormat.PNG),
            ImageDecodeOptions(targetWidth = 4, targetHeight = 4, preserveAspectRatio = true, premultiplyAlpha = true)
        )
        expect(decodedPng?.width).toEqual(4)
        expect(decodedPng?.height).toEqual(4)

        val decodedJpeg = codec.decode(
            ImageSource.fromBytes(jpegBytes!!, ImageFormat.JPEG),
            ImageDecodeOptions()
        )
        expect(decodedJpeg?.width).toEqual(8)

        // Valid 2x2 32bpp ICO header + BITMAPINFOHEADER + BGRA pixels
        val icoBytes = ByteArrayOutputStream().apply {
            // ICONDIR: reserved=0, type=1 (ICO), count=1
            write(byteArrayOf(0, 0, 1, 0, 1, 0))
            // ICONDIRENTRY: w=2, h=2, colors=0, res=0, planes=1, bpp=32, size=40+16=56, offset=22
            write(byteArrayOf(2, 2, 0, 0, 1, 0, 32, 0, 56, 0, 0, 0, 22, 0, 0, 0))
            // BITMAPINFOHEADER (40 bytes): size=40, w=2, h=4 (2*2), planes=1, bpp=32
            write(byteArrayOf(40, 0, 0, 0, 2, 0, 0, 0, 4, 0, 0, 0, 1, 0, 32, 0))
            write(ByteArray(24))
            // 4 BGRA pixels
            repeat(4) { write(byteArrayOf(10, 20, 30, 255.toByte())) }
        }.toByteArray()
        val decodedIco = codec.decode(ImageSource.fromBytes(icoBytes, ImageFormat.ICO), ImageDecodeOptions())
        expect(decodedIco?.width).toEqual(2)
        expect(decodedIco?.height).toEqual(2)
        expect(codec.probeMetadata(ImageSource.fromBytes(ByteArray(0), ImageFormat.PNG))).toBeNull()
    }

    it("androidImageImplRendersBuffersDataUrisFiltersAndScaleTypes") {
        val codec = AndroidBitmapImageCodecImpl(context)
        val imageImpl = AndroidImageImpl()
        val iv = imageImpl.ensureAndroidView(context) as? ImageView
        AndroidHostTestKit.idleLooper(context.mainLooper)
        expect(iv).toBeNotNull()

        var loadCount = 0
        imageImpl.setOnLoad { loadCount++ }
        imageImpl.setAntialiasing(true)
        expect(imageImpl.isAntialiasing()).toBe(true)
        imageImpl.setPlaceholderUrl("res://drawable/missing_placeholder")
        expect(imageImpl.getPlaceholderUrl()).toEqual("res://drawable/missing_placeholder")

        for (fit in ObjectFit.entries) {
            imageImpl.setObjectFit(fit)
            expect(imageImpl.getObjectFit()).toEqual(fit)
        }
        imageImpl.setTintColor(RgbaColor(20, 140, 250, 255))
        imageImpl.setTintMode(ImageTintMode.MONOCOLOR_AUTO_THEME)
        imageImpl.setCssFilter(
            CssFilter(
                blur = CssLength.px(4),
                grayscale = 0.5f,
                brightness = 1.1f,
                contrast = 1.1f,
                opacity = 0.85f
            )
        )
        imageImpl.applyPreferredSizeInternal(Size(48, 48))
        val dims = imageImpl.getResolvedDecodeTargetDimensions()
        expect(dims.first).toBeGreaterThanOrEqual(64)

        val rgbaBuf = ImageBuffer(4, 4, PixelFormat.RGBA_8888, ImageColorSpace.SRGB)
        rgbaBuf.setPixel(0, 0, RgbaColor(255, 0, 0, 1f))
        imageImpl.setImageBuffer(rgbaBuf)
        AndroidHostTestKit.idleLooper(context.mainLooper)
        expect(loadCount).toBeGreaterThanOrEqual(1)
        expect(iv?.drawable).toBeNotNull()

        // Exercise BGRA, RGB, GRAY_8, GRAY_ALPHA_88 conversions
        imageImpl.setImageBuffer(ImageBuffer(2, 2, PixelFormat.BGRA_8888, ImageColorSpace.SRGB))
        imageImpl.setImageBuffer(ImageBuffer(2, 2, PixelFormat.RGB_888, ImageColorSpace.SRGB))
        imageImpl.setImageBuffer(ImageBuffer(2, 2, PixelFormat.GRAY_8, ImageColorSpace.SRGB))
        imageImpl.setImageBuffer(ImageBuffer(2, 2, PixelFormat.GRAY_ALPHA_88, ImageColorSpace.SRGB))
        AndroidHostTestKit.idleLooper(context.mainLooper)

        // Encode PNG to data URI and load synchronously
        val pngBytes = codec.encode(rgbaBuf, ImageEncodeOptions(format = ImageFormat.PNG))!!
        val dataUri = "data:image/png;base64,${Base64.encodeToString(pngBytes, Base64.NO_WRAP)}"
        imageImpl.setSourceUrl(dataUri)
        AndroidHostTestKit.idleLooper(context.mainLooper)
        expect(imageImpl.getSourceUrl()).toEqual(dataUri)

        imageImpl.setImageBuffer(null)
        imageImpl.setSourceUrl(null)
        AndroidHostTestKit.idleLooper(context.mainLooper)
        imageImpl.dispose()
    }

    it("androidDatabaseNativeImplExecutesSqliteCrudSchemaEvolutionQueriesAndDispose") {
        val dbFile = File(context.cacheDir, "db_cov_${System.nanoTime()}.db")
        val db = AndroidDatabaseNativeImpl(
            databaseName = "CovDb",
            filePath = dbFile.absolutePath,
            version = 1,
            context = context
        )
        try {
            val schemaV1 = DatabaseTableSchema(
                tableName = "users",
                primaryKeyColumn = "id",
                columns = listOf(
                    DatabaseColumnSpec("id", DatabaseColumnType.STRING, primaryKey = true, nullable = false),
                    DatabaseColumnSpec("name", DatabaseColumnType.STRING, nullable = false),
                    DatabaseColumnSpec("score", DatabaseColumnType.INT64, nullable = false),
                    DatabaseColumnSpec("active", DatabaseColumnType.BOOLEAN, nullable = false)
                )
            )
            expect(db.defineTable(schemaV1)).toBe(true)
            expect(db.tables().contains("users")).toBe(true)

            val r1 = DatabaseRecord("u1")
                .withString("id", "u1")
                .withString("name", "Alice")
                .withLong("score", 95L)
                .withBoolean("active", true)
            val r2 = DatabaseRecord("u2")
                .withString("id", "u2")
                .withString("name", "Bob")
                .withLong("score", 40L)
                .withBoolean("active", false)
                .withDouble("rating", 4.5) // triggers dynamic ALTER TABLE column addition
            expect(db.putRecord("users", r1)).toBe(true)
            expect(db.putRecord("users", r2)).toBe(true)

            val allCount = db.count(DatabaseQuery(table = "users"))
            expect(allCount).toEqual(2L)

            val filtered = db.query(
                DatabaseQuery(table = "users")
                    .where(DatabaseFilter.gte("score", 50L) and DatabaseFilter.eq("active", true))
                    .orderBy("score", DatabaseSortDirection.DESCENDING)
                    .limit(5)
            )
            expect(filtered.size).toEqual(1)
            expect(filtered[0].getString("name")).toEqual("Alice")

            val deleted = db.deleteWhere(DatabaseQuery(table = "users").where(DatabaseFilter.eq("id", "u2")))
            expect(deleted).toEqual(1)
            expect(db.count(DatabaseQuery(table = "users"))).toEqual(1L)

            expect(db.dropTable("users")).toBe(true)
            db.dispose()
            expect(db.isDisposed).toBe(true)
            expect(db.defineTable(schemaV1)).toBe(false)
        } finally {
            db.dispose()
            dbFile.delete()
        }

        // Also cover :memory: SQLite mode
        val memDb = AndroidDatabaseNativeImpl(
            databaseName = "MemDb",
            filePath = ":memory:",
            version = 1,
            context = context
        )
        expect(memDb.putRecord("kv", DatabaseRecord("k1").withString("value", "hello"))).toBe(true)
        expect(memDb.count(DatabaseQuery(table = "kv"))).toEqual(1L)
        memDb.dispose()
    }

    it("androidPreferenceStoreMarshalsBackgroundWritesAndDeferredFallbackFlush") {
        AndroidPreferenceStoreImpl.applicationContext = null
        AndroidViewHandle.activeContext = null
        val appName = "BgPrefs_${System.nanoTime()}"
        val bufferedStore = AndroidPreferenceStoreImpl(appName = appName, context = null)
        bufferedStore.writeValue("deferredKey", BinaryValue.ofString("buffered-value"))
        expect(bufferedStore.contains("deferredKey")).toBe(true)

        val events = mutableListOf<Triple<String, String?, Any?>>()
        val listener = PreferenceChangeListener { app, k, v -> events.add(Triple(app, k, v)) }
        bufferedStore.addChangeListener(listener)

        // Rebind context and mutate from a background thread
        AndroidPreferenceStoreImpl.applicationContext = context
        val latch = CountDownLatch(1)
        Thread {
            bufferedStore.writeValue("bgNum", BinaryValue.ofInt(77))
            bufferedStore.writeValue("bgStrBool", BinaryValue.ofString("true"))
            bufferedStore.remove("deferredKey")
            latch.countDown()
        }.start()
        expect(latch.await(5, TimeUnit.SECONDS)).toBe(true)
        AndroidHostTestKit.idleLooper(context.mainLooper)

        expect(bufferedStore.readValue("bgNum")?.asInt()).toEqual(77)
        expect(bufferedStore.readValue("bgStrBool")?.asString()).toEqual("true")
        expect(events.isNotEmpty()).toBe(true)
        bufferedStore.dispose()
    }

    it("androidTabContainerTabImplAndLazyListExerciseTabsEditingAndViewportRecycling") {
        val tabContainer = AndroidTabContainerImpl()
        val containerView = tabContainer.ensureAndroidView(context)
        AndroidHostTestKit.idleLooper(context.mainLooper)
        expect(containerView).toBeNotNull()

        var selectedTabIdx = -1
        var closeReqIdx = -1
        tabContainer.setOnTabSelected { selectedTabIdx = it }
        tabContainer.setOnTabCloseRequested { idx ->
            closeReqIdx = idx
            true
        }

        val tab1 = AndroidTabImpl(initialClosable = true).apply {
            setTabIdNative("t1")
            setTitleNative("Main Tab")
            setDirtyNative(true)
            setPinnedNative(false)
            setEditableNative(true)
            setBadgeNative("3", "danger")
            setIconPlacementNative(TabIconPlacement.TOP)
            setIconSizePxNative(18)
            setTintImageToThemeNative(true)
            setTooltipNative("Main Tab Tooltip")
        }
        val content1 = AndroidContainerImpl()
        val tab2 = AndroidTabImpl(initialClosable = true).apply {
            setTabIdNative("t2")
            setTitleNative("Pinned")
            setPinnedNative(true)
            setCustomHeaderComponentNative(AndroidTextImpl().apply { setText("Hdr") })
        }
        val content2 = AndroidContainerImpl()
        val actionTab = AndroidTabImpl(initialClosable = false).apply {
            setTabIdNative("btn")
            setTitleNative("+ New")
        }

        tabContainer.addTabNative(tab1, content1, -1)
        tabContainer.addTabNative(tab2, content2, 1)
        tabContainer.addButtonTabNative(actionTab, -1)
        tabContainer.setTabPositionNative(TabPosition.BOTTOM)
        tabContainer.setTabBarStyleNative(TabBarStyle.PILLS)
        tabContainer.setFullWidthTabsNative(true)
        tabContainer.setSelectedTabIndex(1, fadeTransition = true)
        AndroidHostTestKit.idleLooper(context.mainLooper)
        expect(tabContainer.getSelectedTabIndex()).toEqual(1)
        expect(selectedTabIdx).toEqual(1)

        // Programmatic rename must update titleVal without triggering user onTitleEdited
        var editedTitle = ""
        tab1.setOnTitleEdited { editedTitle = it }
        tab1.setTitleNative("Renamed Tab")
        tabContainer.setTabTitleNative(0, "Renamed Tab")
        tabContainer.updateTabNative(0, tab1)
        AndroidHostTestKit.idleLooper(context.mainLooper)
        expect(tab1.titleVal).toEqual("Renamed Tab")
        expect(editedTitle).toEqual("")

        // Exercise inline title edit -> IME_ACTION_DONE commit on standalone AndroidTabImpl
        val inlineTab = AndroidTabImpl(initialClosable = false).apply {
            setTabIdNative("inline")
            setTitleNative("Original")
            setEditableNative(true)
        }
        val inlineRow = inlineTab.ensureAndroidView(context) as? ViewGroup
        AndroidHostTestKit.idleLooper(context.mainLooper)
        var inlineEditedTitle = ""
        inlineTab.setOnTitleEdited { inlineEditedTitle = it }
        inlineTab.beginInlineTitleEdit()
        val inlineEdit = (0 until (inlineRow?.childCount ?: 0))
            .map { inlineRow?.getChildAt(it) }
            .filterIsInstance<EditText>()
            .firstOrNull()
        expect(inlineEdit).toBeNotNull()
        inlineEdit?.setText("User Renamed")
        inlineEdit?.onEditorAction(EditorInfo.IME_ACTION_DONE)
        expect(inlineEditedTitle).toEqual("User Renamed")
        expect(inlineTab.titleVal).toEqual("User Renamed")
        inlineTab.dispose()

        tabContainer.removeTabNative(1)
        AndroidHostTestKit.idleLooper(context.mainLooper)
        expect(closeReqIdx).toEqual(-1)

        // Exercise AndroidLazyListImpl vertical + horizontal modes & viewport updates
        val lazy = AndroidLazyListImpl()
        val lazyView = lazy.ensureAndroidView(context)
        AndroidHostTestKit.idleLooper(context.mainLooper)
        expect(lazyView).toBeNotNull()

        var viewportEvents = 0
        lazy.setOnViewportScrollChanged { _, _ -> viewportEvents++ }
        lazy.setEstimatedItemExtent(50f, overscanItems = 2)
        lazy.setItemCount(20) { idx ->
            AndroidTextImpl().apply { setText("Item #$idx") }
        }
        lazy.updateViewportMetrics(
            scrollOffsetPx = 100f,
            viewportExtentPx = 200f,
            firstActiveIndex = 2,
            lastActiveIndex = 6,
            leadingSpacerPx = 100f,
            trailingSpacerPx = 650f,
            totalContentExtentPx = 1000f
        )
        AndroidHostTestKit.idleLooper(context.mainLooper)
        expect(lazy.firstVisibleIndex).toEqual(2)
        expect(lazy.lastVisibleIndex).toEqual(6)
        expect(lazy.mountedItemIndices.size).toEqual(5)

        lazyView?.measure(MeasureSpec.makeMeasureSpec(300, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(200, MeasureSpec.EXACTLY))
        lazyView?.layout(0, 0, 300, 200)
        lazy.scrollToIndex(10)
        lazy.notifyItemRangeChanged(2, 2)
        lazy.setOrientation(Orientation.HORIZONTAL)
        AndroidHostTestKit.idleLooper(context.mainLooper)
        lazy.clearChildrenNative()
        lazy.dispose()
        tabContainer.dispose()
    }

    it("androidLazyListPreservesLiveScrollOverStaleMetricsBatchesScopeAndRendersCachedImagesSynchronously") {
        val lazy = AndroidLazyListImpl()
        val scroller = lazy.ensureAndroidView(context)
        AndroidHostTestKit.idleLooper(context.mainLooper)
        expect(scroller).toBeNotNull()

        var viewportCallbackCount = 0
        lazy.setOnViewportScrollChanged { _, _ -> viewportCallbackCount++ }
        lazy.setEstimatedItemExtent(50f, overscanItems = 2)
        lazy.setOrientation(Orientation.VERTICAL)
        lazy.setItemCount(30) { idx ->
            AndroidTextImpl().apply { setText("Row #$idx") }
        }
        lazy.updateViewportMetrics(
            scrollOffsetPx = 0f,
            viewportExtentPx = 250f,
            firstActiveIndex = 0,
            lastActiveIndex = 6,
            leadingSpacerPx = 0f,
            trailingSpacerPx = 1150f,
            totalContentExtentPx = 1500f
        )
        AndroidHostTestKit.idleLooper(context.mainLooper)

        // Simulate live user scroll to 600dp (with density 1 in default Robolectric resources)
        scroller!!.measure(
            MeasureSpec.makeMeasureSpec(320, MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(250, MeasureSpec.EXACTLY)
        )
        scroller.layout(0, 0, 320, 250)
        scroller.scrollTo(0, 600)
        AndroidHostTestKit.idleLooper(context.mainLooper)
        val liveScrollDpBeforeStale = lazy.nativeWidget.scrollY
        expect(liveScrollDpBeforeStale > 0).toBe(true)

        // Stale Logic-thread updateViewportMetrics with an older scrollOffsetPx (100f) MUST NOT clobber nativeWidget.scrollY
        lazy.beginViewportScrollScope()
        lazy.updateViewportMetrics(
            scrollOffsetPx = 100f,
            viewportExtentPx = 250f,
            firstActiveIndex = 2,
            lastActiveIndex = 8,
            leadingSpacerPx = 100f,
            trailingSpacerPx = 1050f,
            totalContentExtentPx = 1500f
        )
        lazy.endViewportScrollScope()
        AndroidHostTestKit.idleLooper(context.mainLooper)
        expect(lazy.nativeWidget.scrollY).toEqual(liveScrollDpBeforeStale)
        lazy.dispose()

        // Synchronous memory-cache hit in AndroidImageImpl must render immediately with zero placeholder flash
        val url = "https://example.test/thumb-${System.nanoTime()}.png"
        val buf = com.nexustools.genericui.image.ImageBuffer(
            width = 4,
            height = 4,
            pixelFormat = com.nexustools.genericui.image.PixelFormat.RGBA_8888
        )
        val img = AndroidImageImpl()
        val iv = img.ensureAndroidView(context)
        AndroidHostTestKit.idleLooper(context.mainLooper)
        expect(iv).toBeNotNull()
        val dims = img.getResolvedDecodeTargetDimensions()
        val cacheKey = "$url@${dims.first}x${dims.second}:true:true"
        com.nexustools.genericui.image.cache.ImageCacheManager.putInCache(cacheKey, buf)

        var onLoadFired = false
        img.setOnLoad { onLoadFired = true }
        img.setSourceUrl(url)
        AndroidHostTestKit.idleLooper(context.mainLooper)

        expect(img.isLoading()).toBe(false)
        expect(img.nativeWidget.attributes["isLoading"]).toEqual("false")
        expect(onLoadFired).toBe(true)
        img.dispose()
    }

    it("postToLogicReturnsNonBlockingAndBatchAttachPreservesFinalNativeState") {
        val dispatcher = AndroidUiThreadDispatcherNativeImpl()
        val blockerEntered = CountDownLatch(1)
        val releaseBlocker = CountDownLatch(1)
        val postedDone = CountDownLatch(1)
        var postedThreadName: String? = null

        // Occupy the Logic worker thread first via postToLogic
        dispatcher.postToLogic {
            blockerEntered.countDown()
            releaseBlocker.await(5, TimeUnit.SECONDS)
        }
        expect(blockerEntered.await(5, TimeUnit.SECONDS)).toBe(true)

        // Posting while Logic thread is busy MUST return immediately without blocking caller
        val t0 = System.nanoTime()
        dispatcher.postToLogic {
            postedThreadName = Thread.currentThread().name
            postedDone.countDown()
        }
        val elapsedMs = (System.nanoTime() - t0) / 1_000_000L
        expect(elapsedMs < 200L).toBe(true)

        releaseBlocker.countDown()
        expect(postedDone.await(5, TimeUnit.SECONDS)).toBe(true)
        expect(postedThreadName).toEqual(AndroidUiThreadDispatcherNativeImpl.LOGIC_THREAD_NAME)

        // beginBatchAttach / endBatchAttach coalesces setters and applies final state on endBatchAttach
        val container = AndroidContainerImpl()
        val containerView = container.ensureAndroidView(context)
        expect(containerView).toBeNotNull()
        container.beginBatchAttach()
        container.setAttribute("data-lazy-index", "42")
        container.setClass("row-card")
        container.setVisible(false)
        container.setVisible(true)
        container.endBatchAttach()
        AndroidHostTestKit.idleLooper(context.mainLooper)
        expect(container.nativeWidget.attributes["data-lazy-index"]).toEqual("42")
        expect(container.hasClass("row-card")).toBe(true)
        expect(container.isVisible()).toBe(true)
        expect(containerView!!.visibility).toEqual(View.VISIBLE)

        val label = AndroidTextImpl()
        val textView = label.ensureAndroidView(context)
        expect(textView).toBeNotNull()
        label.beginBatchAttach()
        label.setText("Batched Text")
        label.setClass("row-title")
        label.setAttribute("data-role", "title")
        label.setVisible(true)
        label.endBatchAttach()
        AndroidHostTestKit.idleLooper(context.mainLooper)
        expect(label.nativeWidget.attributes["data-role"]).toEqual("title")
        expect(label.hasClass("row-title")).toBe(true)
        expect(textView!!.visibility).toEqual(View.VISIBLE)

        label.dispose()
        container.dispose()
    }
}
