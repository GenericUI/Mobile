package com.nexustools.genericui.android

import android.content.Context
import android.content.ContextWrapper
import android.os.Looper
import android.os.SystemClock
import android.print.PrintAttributes
import android.print.PrintManager
import android.print.pdf.PrintedPdfDocument
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.View.MeasureSpec
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ScrollView
import android.widget.TextView
import com.nexustools.genericui.animation.Animator
import com.nexustools.genericui.component.lazy.TreeNode
import com.nexustools.genericui.component.shell.Application
import com.nexustools.genericui.core.GenericUI
import com.nexustools.genericui.core.NativeFactory
import com.nexustools.genericui.enums.document.PrintPageOrientation
import com.nexustools.genericui.enums.document.PrintPageSize
import com.nexustools.genericui.enums.ui.Orientation
import com.nexustools.genericui.event.PointerDragManager
import com.nexustools.genericui.event.PopupMouseCaptureManager
import com.nexustools.genericui.geometry.Rect
import com.nexustools.genericui.image.ImageBuffer
import com.nexustools.genericui.image.ImageColorSpace
import com.nexustools.genericui.image.ImageLoader
import com.nexustools.genericui.image.PixelFormat
import com.nexustools.genericui.style.color.RgbaColor
import com.nexustools.knode.jest.dsl.JestSuite
import com.nexustools.knode.jest.dsl.JestSuiteNode
import com.nexustools.knode.jest.dsl.expect
import com.nexustools.knode.jest.dsl.jestSuite
import com.nexustools.genericui.tests.android.AndroidHostTestKit

private class Wave9LazyTabsHostActivity : GenericUiFragmentActivity() {
    override fun createFragment() = com.nexustools.genericui.component.fragment.Fragment()
}

private class Wave9ThrowingPrintServiceContext(base: Context) : ContextWrapper(base) {
    override fun getSystemService(name: String): Any? {
        if (name == Context.PRINT_SERVICE) {
            throw SecurityException("blocked print service")
        }
        return super.getSystemService(name)
    }
}

@JestSuite
val wave9AndroidLazyListTabsTreeAndBookSuite: JestSuiteNode = jestSuite("Wave9AndroidLazyListTabsTreeAndBookTest") {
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

    it("androidLazyListCoversScrollScopesDirtyCommitLpUpdateDriftSyncAndPoolClear") {
        GenericUI.activeFactory = null
        val list = AndroidLazyListImpl()
        list.nativeWidget.bounds = Rect(0, 0, 300, 160)
        val scrollView = list.ensureAndroidView(context) as ScrollView
        scrollView.measure(
            MeasureSpec.makeMeasureSpec(300, MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(160, MeasureSpec.EXACTLY)
        )
        scrollView.layout(0, 0, 300, 160)
        AndroidHostTestKit.idleMainLooper()

        // Non-split-thread beginViewportScrollScope + addChildNative (sets viewportCommitDirty=true) + endViewportScrollScope
        val managedChild = AndroidTextImpl("p", "managed").apply { setText("Managed") }
        list.beginViewportScrollScope()
        list.addChildNative(managedChild, -1)
        list.endViewportScrollScope()
        AndroidHostTestKit.idleMainLooper()

        // Mutate child's LayoutParams property and trigger updateViewportMetrics with same active range -> layoutParamsEqual == false
        managedChild.nativeWidget.fillMaxWidth = !managedChild.nativeWidget.fillMaxWidth
        list.updateViewportMetrics(
            scrollOffsetPx = 0f,
            viewportExtentPx = 160f,
            firstActiveIndex = 0,
            lastActiveIndex = 0,
            leadingSpacerPx = 0f,
            trailingSpacerPx = 100f,
            totalContentExtentPx = 200f
        )
        AndroidHostTestKit.idleMainLooper()

        // Live scroll drift sync: set live scroll to 120 via tag cb, then reset physical scroll to 0 and commit metrics
        scrollView.scrollTo(0, 120)
        val tagCb = scrollView.getTag(GenericUiFragmentActivity.TAG_VIEW_SCROLL_CALLBACK) as? (() -> Unit)
        tagCb?.invoke()
        scrollView.scrollTo(0, 0)
        list.updateViewportMetrics(
            scrollOffsetPx = 10f,
            viewportExtentPx = 160f,
            firstActiveIndex = 0,
            lastActiveIndex = 0,
            leadingSpacerPx = 20f,
            trailingSpacerPx = 100f,
            totalContentExtentPx = 200f
        )
        AndroidHostTestKit.idleMainLooper()
        AndroidHostTestKit.idleMainLooper()

        // Pool mode mount then clear when itemCount drops to 0 (hits viewportPool.clearAll removal branch)
        val poolList = AndroidLazyListImpl()
        poolList.nativeWidget.bounds = Rect(0, 0, 300, 160)
        poolList.ensureAndroidView(context)
        poolList.setEstimatedItemExtent(40f, 1)
        poolList.setItemCount(6) { idx -> AndroidTextImpl("p", "pool").apply { setText("Pool $idx") } }
        AndroidHostTestKit.idleMainLooper()
        poolList.setItemCount(0) { AndroidTextImpl("p", "empty") }
        AndroidHostTestKit.idleMainLooper()

        // Orientation switch when androidView == null (AndroidViewHandle.activeContext == null -> non-null)
        AndroidViewHandle.activeContext = null
        val headlessList = AndroidLazyListImpl()
        expect(headlessList.nativeWidget.androidView).toBeNull()
        AndroidViewHandle.activeContext = context
        headlessList.setOrientation(Orientation.HORIZONTAL)
        AndroidHostTestKit.idleMainLooper()
        expect(headlessList.nativeWidget.androidView is HorizontalScrollView).toBe(true)

        list.dispose()
        poolList.dispose()
        headlessList.dispose()
    }

    it("androidTabContainerCoversReselectAsyncFailNonDoneImeNonEnterKeySingleAndDoubleTap") {
        val codec = AndroidBitmapImageCodecImpl(context)
        ImageLoader.activeNativeCodec = codec
        val buf = ImageBuffer(16, 16, PixelFormat.RGBA_8888, ImageColorSpace.SRGB).apply {
            setPixel(1, 1, RgbaColor(200, 80, 40, 1f))
        }
        val memUri = "memory://wave9_tab_${System.nanoTime()}"
        ImageLoader.registerMemoryBuffer(memUri, buf)

        val container = AndroidTabContainerImpl()
        val rootView = container.ensureAndroidView(context) as android.widget.LinearLayout
        AndroidHostTestKit.idleMainLooper()

        val selectedCalls = mutableListOf<Int>()
        container.setOnTabSelected { selectedCalls.add(it) }

        // Add a button tab at index 0 so selecting it again triggers onTabReselected
        val btnTab = AndroidTabImpl(initialClosable = false).apply {
            setTabIdNative("btn0")
            setTitleNative("Btn0")
        }
        val editableTab = AndroidTabImpl(initialClosable = false).apply {
            setTabIdNative("ed")
            setTitleNative("Ed")
            setEditableNative(true)
            setIconNative("http://127.0.0.1:1/missing_tab_icon.png")
            setIconSizePxNative(16)
        }
        val plainAsyncTab = AndroidTabImpl(initialClosable = false).apply {
            setTabIdNative("pl")
            setTitleNative("Pl")
            setIconNative(memUri)
            setIconSizePxNative(16)
        }
        container.addButtonTabNative(btnTab, 0)
        container.addTabNative(editableTab, AndroidContainerImpl(), 1)
        container.addTabNative(plainAsyncTab, AndroidContainerImpl(), 2)
        AndroidHostTestKit.idleMainLooper()

        val tabLayout = container.tabLayout!!
        // Reselect button tab at index 0 -> triggers onTabReselected (lines 116-122)
        tabLayout.getTabAt(0)?.select()
        expect(selectedCalls.contains(0)).toBe(true)

        // Layout rootView so custom tab view has non-zero bounds for GestureDetector
        rootView.measure(
            MeasureSpec.makeMeasureSpec(400, MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(200, MeasureSpec.EXACTLY)
        )
        rootView.layout(0, 0, 400, 200)

        val editTabView = tabLayout.getTabAt(1)?.customView as? ViewGroup
        expect(editTabView).toBeNotNull()
        if (editTabView != null) {
            val tv = (0 until editTabView.childCount).map { editTabView.getChildAt(it) }.filterIsInstance<TextView>().first()
            val et = (0 until editTabView.childCount).map { editTabView.getChildAt(it) }.filterIsInstance<EditText>().first()

            // Non-DONE editor action (returns false -> line 598) and non-ENTER key event (returns false -> line 606)
            et.onEditorAction(EditorInfo.IME_ACTION_NEXT)
            et.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_A))

            // Single tap + idle > 350ms -> fires onSingleTapConfirmed (lines 615-616)
            val t0 = SystemClock.uptimeMillis()
            val sd = MotionEvent.obtain(t0, t0, MotionEvent.ACTION_DOWN, 5f, 5f, 0)
            val su = MotionEvent.obtain(t0, t0 + 15L, MotionEvent.ACTION_UP, 5f, 5f, 0)
            tv.dispatchTouchEvent(sd)
            tv.dispatchTouchEvent(su)
            sd.recycle(); su.recycle()
            AndroidHostTestKit.idleLooperFor(Looper.getMainLooper(), 400L)

            // Double tap with >= 80ms gap (above DOUBLE_TAP_MIN_TIME=40ms) -> fires onDoubleTap (lines 620-630)
            val t1 = SystemClock.uptimeMillis()
            val d1 = MotionEvent.obtain(t1, t1, MotionEvent.ACTION_DOWN, 5f, 5f, 0)
            val u1 = MotionEvent.obtain(t1, t1 + 10L, MotionEvent.ACTION_UP, 5f, 5f, 0)
            val d2 = MotionEvent.obtain(t1, t1 + 90L, MotionEvent.ACTION_DOWN, 5f, 5f, 0)
            val u2 = MotionEvent.obtain(t1, t1 + 100L, MotionEvent.ACTION_UP, 5f, 5f, 0)
            tv.dispatchTouchEvent(d1)
            tv.dispatchTouchEvent(u1)
            tv.dispatchTouchEvent(d2)
            tv.dispatchTouchEvent(u2)
            d1.recycle(); u1.recycle(); d2.recycle(); u2.recycle()
            expect(et.visibility).toEqual(View.VISIBLE)
        }

        container.dispose()
    }

    it("androidTreeViewAndBookContainerCoverRowGesturesScrollAndPrintErrors") {
        val controller = AndroidHostTestKit.buildActivity(Wave9LazyTabsHostActivity::class.java).setup()
        try {
            val activity = controller.get()
            val parent = FrameLayout(activity)
            activity.setContentView(parent)

            val tree = AndroidTreeViewImpl()
            tree.nativeWidget.bounds = Rect(0, 0, 300, 200)
            val sv = tree.ensureAndroidView(activity) as ScrollView
            parent.addView(sv, FrameLayout.LayoutParams(300, 200))
            sv.measure(
                MeasureSpec.makeMeasureSpec(300, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(200, MeasureSpec.EXACTLY)
            )
            sv.layout(0, 0, 300, 200)

            val singleTapped = mutableListOf<String>()
            val doubleTapped = mutableListOf<String>()
            val longPressed = mutableListOf<String>()
            tree.setOnNodeSelected { singleTapped.add(it.id) }
            tree.setOnNodeDoubleClicked { doubleTapped.add(it.id) }
            tree.setOnNodeContextMenu { n, _, _ -> longPressed.add(n.id) }

            val r1 = TreeNode<String>(id = "n1", label = "Node 1")
            val r2 = TreeNode<String>(id = "n2", label = "Node 2")
            tree.setRootNodes(listOf(r1, r2))
            AndroidHostTestKit.idleMainLooper()

            val wrapper = sv.getChildAt(0) as ViewGroup
            val flexHost = wrapper.getChildAt(1) as ViewGroup
            val rowView = (0 until flexHost.childCount).map { flexHost.getChildAt(it) }.filterIsInstance<TextView>().first()

            // Single tap + idle -> onSingleTapConfirmed (line 307-308)
            val t0 = SystemClock.uptimeMillis()
            val sd = MotionEvent.obtain(t0, t0, MotionEvent.ACTION_DOWN, 5f, 5f, 0)
            val su = MotionEvent.obtain(t0, t0 + 10L, MotionEvent.ACTION_UP, 5f, 5f, 0)
            rowView.dispatchTouchEvent(sd)
            rowView.dispatchTouchEvent(su)
            sd.recycle(); su.recycle()
            AndroidHostTestKit.idleLooperFor(Looper.getMainLooper(), 400L)

            // Double tap with 90ms gap -> onDoubleTap (line 312-313)
            val t1 = SystemClock.uptimeMillis()
            val d1 = MotionEvent.obtain(t1, t1, MotionEvent.ACTION_DOWN, 5f, 5f, 0)
            val u1 = MotionEvent.obtain(t1, t1 + 10L, MotionEvent.ACTION_UP, 5f, 5f, 0)
            val d2 = MotionEvent.obtain(t1, t1 + 90L, MotionEvent.ACTION_DOWN, 5f, 5f, 0)
            val u2 = MotionEvent.obtain(t1, t1 + 100L, MotionEvent.ACTION_UP, 5f, 5f, 0)
            rowView.dispatchTouchEvent(d1)
            rowView.dispatchTouchEvent(u1)
            rowView.dispatchTouchEvent(d2)
            rowView.dispatchTouchEvent(u2)
            d1.recycle(); u1.recycle(); d2.recycle(); u2.recycle()

            // Long press -> ACTION_DOWN + idle 700ms -> onLongPress (line 317)
            val t2 = SystemClock.uptimeMillis()
            val ld = MotionEvent.obtain(t2, t2, MotionEvent.ACTION_DOWN, 5f, 5f, 0)
            rowView.dispatchTouchEvent(ld)
            AndroidHostTestKit.idleLooperFor(Looper.getMainLooper(), 700L)
            val lu = MotionEvent.obtain(t2, t2 + 700L, MotionEvent.ACTION_UP, 5f, 5f, 0)
            rowView.dispatchTouchEvent(lu)
            ld.recycle(); lu.recycle()

            expect(singleTapped.isNotEmpty()).toBe(true)
            expect(doubleTapped.isNotEmpty()).toBe(true)
            expect(longPressed.isNotEmpty()).toBe(true)

            // Scroll listener on ScrollView
            sv.scrollTo(0, 30)

            // Dispose with active pooled rows -> clears pool (lines 339-340)
            tree.dispose()

            // AndroidBookContainerImpl: throwing PrintService context + BookPrintDocumentAdapter onFinish with active PrintedPdfDocument
            AndroidActivityRegistry.setActiveFragmentActivity(null)
            val throwingPrintCtx = Wave9ThrowingPrintServiceContext(activity)
            val book = AndroidBookContainerImpl(throwingPrintCtx)
            expect(book.printBook("ErrPrint", PrintPageSize.A4, PrintPageOrientation.PORTRAIT, 10f)).toBe(true)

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
                "PdfCloseBook",
                PrintPageSize.A4,
                PrintPageOrientation.PORTRAIT,
                10f,
                null
            )
            val attrs = PrintAttributes.Builder()
                .setMediaSize(PrintAttributes.MediaSize.ISO_A4)
                .setResolution(PrintAttributes.Resolution("pdf", "pdf", 300, 300))
                .setMinMargins(PrintAttributes.Margins.NO_MARGINS)
                .build()
            val pdfDoc = PrintedPdfDocument(activity, attrs)
            val pdfField = adapterCls.getDeclaredField("pdfDocument").apply { isAccessible = true }
            pdfField.set(adapter, pdfDoc)
            adapterCls.getMethod("onFinish").invoke(adapter)
            book.dispose()
        } finally {
            controller.pause().stop().destroy()
        }
    }
}
