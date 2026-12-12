package com.nexustools.genericui.android

import android.content.Context
import android.database.Cursor
import android.database.MatrixCursor
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.SystemClock
import android.print.PageRange
import android.view.MotionEvent
import android.view.View
import android.view.View.MeasureSpec
import android.widget.FrameLayout
import android.widget.GridLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import androidx.appcompat.widget.AppCompatButton
import com.nexustools.genericui.component.dock.ToolPaletteItem
import com.nexustools.genericui.component.fragment.Fragment
import com.nexustools.genericui.component.lazy.TreeNode
import com.nexustools.genericui.component.shell.Application
import com.nexustools.genericui.core.GenericUI
import com.nexustools.genericui.core.NativeFactory
import com.nexustools.genericui.enums.document.PrintPageOrientation
import com.nexustools.genericui.enums.document.PrintPageSize
import com.nexustools.genericui.resources.ResourceID
import com.nexustools.genericui.resources.ResourceType
import com.nexustools.genericui.style.color.RgbaColor
import com.nexustools.genericui.style.css.CssStyleSheet
import com.nexustools.genericui.style.css.PrecompiledStyleSheet
import com.nexustools.genericui.util.db.DatabaseColumnSpec
import com.nexustools.genericui.util.db.DatabaseColumnType
import com.nexustools.genericui.util.db.DatabaseTableSchema
import com.nexustools.knode.jest.dsl.JestSuite
import com.nexustools.knode.jest.dsl.JestSuiteNode
import com.nexustools.knode.jest.dsl.expect
import com.nexustools.knode.jest.dsl.jestSuite
import kotlinx.coroutines.runBlocking
import com.nexustools.genericui.tests.android.AndroidHostTestKit
import java.io.File

private class CovBookActivity : GenericUiFragmentActivity() {
    override fun createFragment(): Fragment = Fragment()
}

private object DummyBookSheet : PrecompiledStyleSheet {
    override val name: String = "DummyBookSheet"
    override val styleSheet: CssStyleSheet = CssStyleSheet()
    override val rawCss: String = ""
}

@JestSuite
val androidTreePaletteDbResourceAndPrintCoverageSuite: JestSuiteNode = jestSuite("AndroidTreePaletteDbResourceAndPrintCoverageTest") {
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

    it("androidTreeViewImplCoversFlatteningViewportMetricsScrollGesturesAndDispose") {
        val tree = AndroidTreeViewImpl()
        val scrollView = tree.ensureAndroidView(context) as ScrollView
        AndroidHostTestKit.idleLooper(context.mainLooper)

        val selectedNodes = mutableListOf<String>()
        val doubleClickedNodes = mutableListOf<String>()
        val contextMenuNodes = mutableListOf<String>()
        val scrollEvents = mutableListOf<Pair<Float, Float>>()

        tree.setOnNodeSelected { selectedNodes.add(it.id) }
        tree.setOnNodeDoubleClicked { doubleClickedNodes.add(it.id) }
        tree.setOnNodeContextMenu { node, _, _ -> contextMenuNodes.add(node.id) }
        tree.setOnViewportScrollChanged { off, ext -> scrollEvents.add(off to ext) }
        tree.setEstimatedRowHeight(32f, overscanRows = 1)

        val childA = TreeNode<String>(id = "child-a", label = "Child A")
        val lazyParent = TreeNode<String>(
            id = "root-lazy",
            label = "Root Lazy",
            isExpanded = true,
            lazyChildrenLoader = { listOf(childA, TreeNode("child-b", "Child B")) }
        )
        val collapsed = TreeNode<String>(
            id = "root-collapsed",
            label = "Collapsed",
            isExpanded = false,
            children = mutableListOf(TreeNode("hidden-child", "Hidden"))
        )
        tree.setRootNodes(listOf(lazyParent, collapsed))
        tree.setSelectedNodeId("child-a")
        expect(selectedNodes.contains("child-a")).toBe(true)

        val host = FrameLayout(context)
        host.addView(scrollView, FrameLayout.LayoutParams(300, 140))
        host.measure(MeasureSpec.makeMeasureSpec(300, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(140, MeasureSpec.EXACTLY))
        host.layout(0, 0, 300, 140)
        AndroidHostTestKit.idleLooper(context.mainLooper)

        expect(tree.firstVisibleIndex).toBeGreaterThanOrEqual(0)
        expect(tree.lastVisibleIndex).toBeGreaterThanOrEqual(0)
        expect(tree.mountedRowIndices.isNotEmpty()).toBe(true)

        tree.updateViewportMetrics(
            scrollOffsetPx = 16f,
            viewportHeightPx = 140f,
            firstActiveIndex = 0,
            lastActiveIndex = 3,
            leadingSpacerPx = 8f,
            trailingSpacerPx = 24f,
            totalContentExtentPx = 160f
        )
        AndroidHostTestKit.idleLooper(context.mainLooper)

        scrollView.scrollTo(0, 20)
        @Suppress("UNCHECKED_CAST")
        (scrollView.getTag(GenericUiFragmentActivity.TAG_VIEW_SCROLL_CALLBACK) as? (() -> Unit))?.invoke()
        AndroidHostTestKit.idleLooper(context.mainLooper)
        expect(scrollEvents.isNotEmpty()).toBe(true)

        // Exercise row gesture handlers on mounted child row views
        val rowsHost = tree.nativeWidget.childHostViewGroup as AndroidFlexContainerView
        expect(rowsHost.childCount).toBeGreaterThan(0)
        val firstRowView = rowsHost.getChildAt(0)
        val t0 = SystemClock.uptimeMillis()
        val d1 = MotionEvent.obtain(t0, t0, MotionEvent.ACTION_DOWN, 10f, 10f, 0)
        val u1 = MotionEvent.obtain(t0, t0 + 20L, MotionEvent.ACTION_UP, 10f, 10f, 0)
        firstRowView.dispatchTouchEvent(d1)
        firstRowView.dispatchTouchEvent(u1)
        d1.recycle(); u1.recycle()
        firstRowView.performLongClick()
        expect(contextMenuNodes.isNotEmpty()).toBe(true)

        tree.setRootNodes(emptyList())
        expect(tree.mountedRowIndices.isEmpty()).toBe(true)
        tree.dispose()
    }

    it("androidToolPaletteImplCoversGridSwatchesSwapAndToolSelection") {
        val palette = AndroidToolPaletteImpl()
        val rootView = palette.ensureAndroidView(context) as LinearLayout
        AndroidHostTestKit.idleLooper(context.mainLooper)

        val selectedTools = mutableListOf<String>()
        val swaps = mutableListOf<Pair<RgbaColor, RgbaColor>>()
        palette.setOnToolSelected { selectedTools.add(it) }
        palette.setOnColorsSwapped { fg, bg -> swaps.add(fg to bg) }

        palette.setColumns(3)
        palette.setTools(
            listOf(
                ToolPaletteItem("brush", "Brush", "android.resource://${context.packageName}/${android.R.drawable.ic_menu_edit}", "Brush Tool"),
                ToolPaletteItem("eraser", "Eraser", "", "Eraser Tool"),
                ToolPaletteItem("move", "Move", "missing_icon")
            ),
            activeToolId = "brush"
        )
        palette.setForegroundColor(RgbaColor(255, 10, 20, 255))
        palette.setBackgroundColor(RgbaColor(10, 20, 255, 255))
        AndroidHostTestKit.idleLooper(context.mainLooper)

        val grid = rootView.getChildAt(0) as GridLayout
        expect(grid.columnCount).toEqual(3)
        expect(grid.childCount).toEqual(3)

        // Click second tool button ("eraser")
        val eraserBtn = grid.getChildAt(1) as AppCompatButton
        eraserBtn.performClick()
        expect(selectedTools.lastOrNull()).toEqual("eraser")

        // Click swatchBox and swapButton inside swatchRow
        val swatchRow = rootView.getChildAt(1) as LinearLayout
        val swatchBox = swatchRow.getChildAt(0) as FrameLayout
        val swapBtn = swatchRow.getChildAt(1) as AppCompatButton
        swatchBox.performClick()
        swapBtn.performClick()
        expect(swaps.size).toEqual(2)

        palette.setActiveToolId(null)
        AndroidHostTestKit.idleLooper(context.mainLooper)
        palette.dispose()
    }

    it("androidDatabaseNativeImplCoversCursorDecodingFallbackPathsAndSqliteHelpers") {
        // Test headless/null-context path resolution in AndroidDatabaseNativeImpl
        AndroidPreferenceStoreImpl.applicationContext = null
        AndroidViewHandle.activeContext = null
        val noCtxDb = AndroidDatabaseNativeImpl(
            databaseName = "NoCtxCov",
            filePath = "rel_cov.db",
            version = 1,
            context = null
        )
        val resolveMethod = AndroidDatabaseNativeImpl::class.java.getDeclaredMethod(
            "resolveAndroidDatabaseFile"
        ).apply { isAccessible = true }
        val resolvedFile = resolveMethod.invoke(noCtxDb) as File
        expect(resolvedFile.name.endsWith(".db")).toBe(true)

        val readCursorMethod = AndroidDatabaseNativeImpl::class.java.getDeclaredMethod(
            "readCursorRecords",
            Cursor::class.java,
            String::class.java,
            List::class.java
        ).apply { isAccessible = true }

        val schema = DatabaseTableSchema(
            tableName = "items",
            primaryKeyColumn = "id",
            columns = listOf(
                DatabaseColumnSpec("id", DatabaseColumnType.STRING, primaryKey = true, nullable = false),
                DatabaseColumnSpec("count", DatabaseColumnType.INT64, nullable = true),
                DatabaseColumnSpec("ratio", DatabaseColumnType.FLOAT64, nullable = true),
                DatabaseColumnSpec("flag", DatabaseColumnType.BOOLEAN, nullable = true),
                DatabaseColumnSpec("payload", DatabaseColumnType.BLOB, nullable = true)
            )
        )
        runBlocking {
            noCtxDb.defineTable(schema)
        }

        // MatrixCursor with all SQLite field types + null row
        val cursor = MatrixCursor(arrayOf("id", "count", "ratio", "flag", "payload", "extra_str"))
        cursor.addRow(arrayOf<Any?>("r1", 42L, 3.14, 1L, byteArrayOf(1, 2, 3), "hello"))
        cursor.addRow(arrayOf<Any?>("r2", null, null, null, null, null))

        @Suppress("UNCHECKED_CAST")
        val fullRecords = readCursorMethod.invoke(noCtxDb, cursor, "items", emptyList<String>()) as List<*>
        expect(fullRecords.size).toEqual(2)
        cursor.moveToPosition(-1)
        @Suppress("UNCHECKED_CAST")
        val projected = readCursorMethod.invoke(noCtxDb, cursor, "items", listOf("id", "count")) as List<*>
        expect(projected.size).toEqual(2)
        cursor.close()
        noCtxDb.dispose()

        // Restore context and test context-backed file & in-memory db disposal
        AndroidViewHandle.activeContext = context
        AndroidPreferenceStoreImpl.applicationContext = context
        val ctxDb = AndroidDatabaseNativeImpl(
            databaseName = "CtxCov",
            filePath = "ctx_cov.db",
            version = 2,
            context = context
        )
        val ctxFile = resolveMethod.invoke(ctxDb) as File
        expect(ctxFile.name).toEqual("CtxCov.db")
        ctxDb.dispose()
        ctxFile.delete()
    }

    it("androidResourceResolverImplCoversContextLookupFallbacksAndStreams") {
        val resolveClMethod = AndroidResourceResolverImpl::class.java
            .getDeclaredMethod("resolveClassLoader")
            .apply { isAccessible = true }
        val resolver = AndroidResourceResolverImpl(context)
        expect(resolveClMethod.invoke(resolver)).toBeNotNull()

        // Look up merged AppCompat resources (string, color, dimen, drawable) and standard framework resource
        val abcStr = ResourceID(0x7F020002, ResourceType.STRING, "abc_action_bar_home_description", "app/string/abc_action_bar_home_description")
        val abcClr = ResourceID(0x7F030002, ResourceType.COLOR, "material_blue_grey_800", "app/color/material_blue_grey_800")
        val abcDim = ResourceID(0x7F040002, ResourceType.DIMEN, "abc_action_bar_default_height_material", "app/dimen/abc_action_bar_default_height_material")
        val abcDrw = ResourceID(0x7F010002, ResourceType.DRAWABLE, "abc_ic_ab_back_material", "app/drawable/abc_ic_ab_back_material.xml")
        resolver.resolveString(abcStr)
        resolver.resolveColor(abcClr)
        resolver.resolveDimenPx(abcDim)
        resolver.resolveUrl(abcDrw)
        resolver.resolveBytes(abcDrw)
        runBlocking { resolver.openResourceStream(abcDrw) }

        val okId = ResourceID(android.R.string.ok, ResourceType.STRING, "ok", "android/string/ok")
        // Missing app resources fall back cleanly to super/ResourceTable
        val missingStr = ResourceID(0x7F020001, ResourceType.STRING, "missing_str_cov", "app/string/missing_str_cov")
        val missingClr = ResourceID(0x7F030001, ResourceType.COLOR, "missing_clr_cov", "app/color/missing_clr_cov")
        val missingDim = ResourceID(0x7F040001, ResourceType.DIMEN, "missing_dim_cov", "app/dimen/missing_dim_cov")
        val missingRaw = ResourceID(0x7F070001, ResourceType.RAW, "missing_raw_cov", "app/raw/missing_raw_cov.bin")
        val missingDrw = ResourceID(0x7F010001, ResourceType.DRAWABLE, "missing_drw_cov", "app/drawable/missing_drw_cov.png")

        expect(resolver.resolveString(missingStr)).toBeNull()
        expect(resolver.resolveColor(missingClr)).toBeNull()
        expect(resolver.resolveDimenPx(missingDim)).toBeNull()
        expect(resolver.resolveBytes(missingRaw)).toBeNull()
        expect(resolver.resolveUrl(missingDrw).isNotEmpty()).toBe(true)
        expect(resolver.resolveUrl(okId).isNotEmpty()).toBe(true)

        runBlocking {
            expect(resolver.openResourceStream(missingRaw)).toBeNull()
        }

        // Null-context fallback
        AndroidViewHandle.activeContext = null
        AndroidPreferenceStoreImpl.applicationContext = null
        val nullResolver = AndroidResourceResolverImpl(null)
        expect(resolveClMethod.invoke(nullResolver)).toBeNotNull()
        expect(nullResolver.resolveString(missingStr)).toBeNull()
        expect(nullResolver.resolveColor(missingClr)).toBeNull()
        expect(nullResolver.resolveDimenPx(missingDim)).toBeNull()
        expect(nullResolver.resolveBytes(missingRaw)).toBeNull()
        expect(nullResolver.resolveUrl(missingRaw).isNotEmpty()).toBe(true)
        runBlocking {
            expect(nullResolver.openResourceStream(missingRaw)).toBeNull()
        }
    }

    it("androidBookContainerImplAndBookPrintDocumentAdapterCoverPrintOptionsAndPageRendering") {
        val controller = AndroidHostTestKit.buildActivity(CovBookActivity::class.java).setup()
        val activity = controller.get()
        try {
            AndroidHostTestKit.idleLooper(activity.mainLooper)
            val book = AndroidBookContainerImpl(activity)
            val rootView = book.ensureAndroidView(activity) as AndroidFlexContainerView
            val pageOneView = AndroidTextImpl("div").apply {
                setText("Chapter 1")
            }.ensureAndroidView(activity)!!
            rootView.addView(pageOneView)

            book.setDocumentTitle("CovBookTitle")
            book.addStyleSheet(DummyBookSheet)
            book.addStyleSheet(DummyBookSheet)
            book.removeStyleSheet(DummyBookSheet)
            book.clearStyleSheets()

            for (ps in PrintPageSize.entries) {
                book.setPageSize(ps, PrintPageOrientation.LANDSCAPE, 10f)
                expect(book.printBook("Doc-${ps.name}", ps, PrintPageOrientation.PORTRAIT, 12f)).toBe(true)
            }

            // Exercise BookPrintDocumentAdapter methods directly via reflection
            val adapterCls = Class.forName(
                "com.nexustools.genericui.android.AndroidBookContainerImpl\$BookPrintDocumentAdapter"
            )
            val ctor = adapterCls.getDeclaredConstructor(
                Context::class.java,
                String::class.java,
                PrintPageSize::class.java,
                PrintPageOrientation::class.java,
                Float::class.java,
                View::class.java
            ).apply { isAccessible = true }
            val adapter = ctor.newInstance(
                activity,
                "ReflectBook",
                PrintPageSize.A4,
                PrintPageOrientation.PORTRAIT,
                12f,
                rootView
            )

            val collectMethod = adapterCls.getDeclaredMethod("collectPageViews", View::class.java).apply { isAccessible = true }
            val pages = collectMethod.invoke(adapter, rootView) as List<*>
            expect(pages.size).toEqual(1)
            expect((collectMethod.invoke(adapter, null) as List<*>).isEmpty()).toBe(true)

            val inRangeMethod = adapterCls.getDeclaredMethod(
                "isPageInRanges",
                Int::class.java,
                Array<PageRange>::class.java
            ).apply { isAccessible = true }
            expect(inRangeMethod.invoke(adapter, 0, arrayOf(PageRange(0, 2))) as Boolean).toBe(true)
            expect(inRangeMethod.invoke(adapter, 5, arrayOf(PageRange(0, 2))) as Boolean).toBe(false)

            val pageViewsField = adapterCls.getDeclaredField("pageViews").apply { isAccessible = true }
            val renderMethod = adapterCls.getDeclaredMethod(
                "renderPageCanvas",
                Canvas::class.java,
                Int::class.java,
                Int::class.java
            ).apply { isAccessible = true }

            val bmp = Bitmap.createBitmap(400, 600, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)

            // 1) With non-empty pageViews (renders View branch)
            pageViewsField.set(adapter, pages)
            renderMethod.invoke(adapter, canvas, 0, 1)

            // 2) Out-of-range page index / empty pageViews (renders fallback title/page text branch)
            pageViewsField.set(adapter, emptyList<View>())
            renderMethod.invoke(adapter, canvas, 0, 2)

            val onFinishMethod = adapterCls.getMethod("onFinish")
            onFinishMethod.invoke(adapter)

            bmp.recycle()
            book.dispose()
        } finally {
            controller.pause().stop().destroy()
        }
    }
}
