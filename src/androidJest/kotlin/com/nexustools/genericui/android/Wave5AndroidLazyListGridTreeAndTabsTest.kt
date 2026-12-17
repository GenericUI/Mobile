package com.nexustools.genericui.android

import android.content.Context
import android.os.Looper
import android.os.SystemClock
import android.util.Base64
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.View.MeasureSpec
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.nexustools.genericui.animation.Animator
import com.nexustools.genericui.component.lazy.TreeNode
import com.nexustools.genericui.component.shell.Application
import com.nexustools.genericui.component.tabs.TabPosition
import com.nexustools.genericui.core.GenericUI
import com.nexustools.genericui.core.NativeFactory
import com.nexustools.genericui.enums.ui.Orientation
import com.nexustools.genericui.event.PointerDragManager
import com.nexustools.genericui.event.PopupMouseCaptureManager
import com.nexustools.genericui.geometry.Rect
import com.nexustools.genericui.image.ImageBuffer
import com.nexustools.genericui.image.ImageColorSpace
import com.nexustools.genericui.image.ImageEncodeOptions
import com.nexustools.genericui.image.ImageFormat
import com.nexustools.genericui.image.ImageLoader
import com.nexustools.genericui.image.PixelFormat
import com.nexustools.genericui.style.color.RgbaColor
import com.nexustools.knode.jest.dsl.JestSuite
import com.nexustools.knode.jest.dsl.JestSuiteNode
import com.nexustools.knode.jest.dsl.expect
import com.nexustools.knode.jest.dsl.jestSuite
import com.nexustools.genericui.tests.android.AndroidHostTestKit
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

private class Wave5LazyHostActivity : GenericUiFragmentActivity() {
    override fun createFragment() = com.nexustools.genericui.component.fragment.Fragment()
}

@JestSuite
val wave5AndroidLazyListGridTreeAndTabsSuite: JestSuiteNode = jestSuite("Wave5AndroidLazyListGridTreeAndTabsTest") {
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

    it("androidLazyListCoversScrollScopesViewportPoolRangeUpdatesOrientationRebuildAndSplitSync") {
        val hostController = AndroidHostTestKit.buildActivity(Wave5LazyHostActivity::class.java).setup()
        try {
            val activity = hostController.get()
            val parent = FrameLayout(activity)
            activity.setContentView(parent)

            // Exercise setOrientation before androidView exists
            val preList = AndroidLazyListImpl()
            preList.setOrientation(Orientation.HORIZONTAL)
            AndroidHostTestKit.idleMainLooper()
            expect(preList.nativeWidget.androidView).toBeNotNull()
            preList.dispose()

            // Viewport pool mode (explicitViewportWindowProvided == false)
            val poolList = AndroidLazyListImpl()
            poolList.nativeWidget.bounds = Rect(0, 0, 300, 160)
            val vScroll = poolList.ensureAndroidView(activity) as ScrollView
            parent.addView(vScroll, FrameLayout.LayoutParams(300, 160))
            vScroll.measure(
                MeasureSpec.makeMeasureSpec(300, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(160, MeasureSpec.EXACTLY)
            )
            vScroll.layout(0, 0, 300, 160)
            AndroidHostTestKit.idleMainLooper()

            poolList.setEstimatedItemExtent(40f, 1)
            poolList.setItemCount(20) { idx ->
                AndroidTextImpl("p", "row").apply { setText("Item $idx") }
            }
            AndroidHostTestKit.idleMainLooper()
            poolList.notifyItemRangeChanged(0, 3)
            AndroidHostTestKit.idleMainLooper()
            poolList.scrollToIndex(8)
            AndroidHostTestKit.idleMainLooper()
            val vTagCb = vScroll.getTag(GenericUiFragmentActivity.TAG_VIEW_SCROLL_CALLBACK) as? (() -> Unit)
            vTagCb?.invoke()

            // Rebuild to HORIZONTAL while attached to parent FrameLayout
            poolList.setOrientation(Orientation.HORIZONTAL)
            AndroidHostTestKit.idleMainLooper()
            expect(poolList.nativeWidget.androidView is HorizontalScrollView).toBe(true)

            // Scroll scope batching + explicit metrics + split-thread viewport sync
            GenericUI.initialize(AndroidNativeFactory(activity))
            val latch = CountDownLatch(1)
            poolList.setOnViewportScrollChanged { _, _ -> latch.countDown() }
            poolList.beginViewportScrollScope()
            poolList.updateViewportMetrics(
                scrollOffsetPx = 50f,
                viewportExtentPx = 160f,
                firstActiveIndex = 1,
                lastActiveIndex = 4,
                leadingSpacerPx = 40f,
                trailingSpacerPx = 400f,
                totalContentExtentPx = 800f
            )
            poolList.endViewportScrollScope()
            AndroidHostTestKit.idleMainLooper()

            val hScroll = poolList.nativeWidget.androidView as HorizontalScrollView
            hScroll.measure(
                MeasureSpec.makeMeasureSpec(300, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(160, MeasureSpec.EXACTLY)
            )
            hScroll.layout(0, 0, 300, 160)
            hScroll.scrollTo(120, 0)
            val tagCb = hScroll.getTag(GenericUiFragmentActivity.TAG_VIEW_SCROLL_CALLBACK) as? (() -> Unit)
            tagCb?.invoke()
            AndroidHostTestKit.idleMainLooper()
            expect(latch.await(2, TimeUnit.SECONDS)).toBe(true)

            poolList.setItemCount(0) { AndroidTextImpl("p", "empty") }
            poolList.dispose()
        } finally {
            hostController.pause().stop().destroy()
        }
    }

    it("androidLazyGridAndTreeViewCoverViewportMetricsGesturesSplitSyncAndDispose") {
        val hostController = AndroidHostTestKit.buildActivity(Wave5LazyHostActivity::class.java).setup()
        try {
            val activity = hostController.get()
            val parent = FrameLayout(activity)
            activity.setContentView(parent)

            // LazyGrid
            val grid = AndroidLazyGridImpl()
            grid.nativeWidget.bounds = Rect(0, 0, 320, 200)
            val gridScroll = grid.ensureAndroidView(activity) as ScrollView
            parent.addView(gridScroll, FrameLayout.LayoutParams(320, 200))
            gridScroll.layout(0, 0, 320, 200)
            grid.setColumns(2)
            grid.setMinColumnWidthPx(120)
            expect(grid.getMinColumnWidthPx()).toEqual(120)
            grid.setEstimatedRowExtent(50f, 1)
            val gridScrollEvents = java.util.Collections.synchronizedList(mutableListOf<Pair<Float, Float>>())
            val gridScrollLatch = CountDownLatch(1)
            grid.setOnViewportScrollChanged { off, ext ->
                gridScrollEvents.add(off to ext)
                gridScrollLatch.countDown()
            }
            grid.setItemCount(10) { idx ->
                AndroidTextImpl("div", "cell").apply { setText("Cell $idx") }
            }
            AndroidHostTestKit.idleMainLooper()
            grid.scrollToIndex(5)
            AndroidHostTestKit.idleMainLooper()
            expect(gridScrollLatch.await(2, TimeUnit.SECONDS)).toBe(true)
            expect(gridScrollEvents.isNotEmpty()).toBe(true)
            grid.updateViewportMetrics(20f, 200f, 0, 3, 10f, 100f, 400f)
            AndroidHostTestKit.idleMainLooper()
            grid.setItemCount(0) { AndroidTextImpl("div", "cell") }
            grid.dispose()

            // TreeView
            val tree = AndroidTreeViewImpl()
            tree.nativeWidget.bounds = Rect(0, 0, 300, 200)
            val treeScroll = tree.ensureAndroidView(activity) as ScrollView
            parent.addView(treeScroll, FrameLayout.LayoutParams(300, 200))
            treeScroll.layout(0, 0, 300, 200)

            val selectedIds = mutableListOf<String>()
            val doubleClickedIds = mutableListOf<String>()
            val ctxMenuIds = mutableListOf<String>()
            tree.setOnNodeSelected { selectedIds.add(it.id) }
            tree.setOnNodeDoubleClicked { doubleClickedIds.add(it.id) }
            tree.setOnNodeContextMenu { node, _, _ -> ctxMenuIds.add(node.id) }
            tree.setEstimatedRowHeight(32f, 1)

            val child1 = TreeNode<String>(id = "c1", label = "Child 1")
            val root1 = TreeNode<String>(
                id = "r1",
                label = "Root 1",
                isExpanded = true,
                children = mutableListOf(child1)
            )
            tree.setSelectedNodeId("r1")
            tree.setRootNodes(listOf(root1))
            AndroidHostTestKit.idleMainLooper()

            // Find mounted row views and exercise click / double-click / context menu + gestures
            val wrapper = treeScroll.getChildAt(0) as ViewGroup
            val flexHost = wrapper.getChildAt(1) as ViewGroup
            var tapped = false
            for (i in 0 until flexHost.childCount) {
                val v = flexHost.getChildAt(i)
                if (v is TextView) {
                    val t0 = SystemClock.uptimeMillis()
                    val d1 = MotionEvent.obtain(t0, t0, MotionEvent.ACTION_DOWN, 10f, 10f, 0)
                    val u1 = MotionEvent.obtain(t0, t0 + 10L, MotionEvent.ACTION_UP, 10f, 10f, 0)
                    val d2 = MotionEvent.obtain(t0, t0 + 40L, MotionEvent.ACTION_DOWN, 10f, 10f, 0)
                    val u2 = MotionEvent.obtain(t0, t0 + 50L, MotionEvent.ACTION_UP, 10f, 10f, 0)
                    v.dispatchTouchEvent(d1)
                    v.dispatchTouchEvent(u1)
                    v.dispatchTouchEvent(d2)
                    v.dispatchTouchEvent(u2)
                    d1.recycle(); u1.recycle(); d2.recycle(); u2.recycle()
                    tapped = true
                    break
                }
            }
            expect(tapped).toBe(true)

            // Exercise split-thread dispatchViewportSync on scroll
            GenericUI.initialize(AndroidNativeFactory(activity))
            val treeLatch = CountDownLatch(1)
            tree.setOnViewportScrollChanged { _, _ -> treeLatch.countDown() }
            treeScroll.scrollTo(0, 40)
            val treeTagCb = treeScroll.getTag(GenericUiFragmentActivity.TAG_VIEW_SCROLL_CALLBACK) as? (() -> Unit)
            treeTagCb?.invoke()
            AndroidHostTestKit.idleMainLooper()
            expect(treeLatch.await(2, TimeUnit.SECONDS)).toBe(true)

            tree.setRootNodes(emptyList())
            tree.dispose()
        } finally {
            hostController.pause().stop().destroy()
        }
    }

    it("androidTabContainerAndTabImplCoverInsertAtIndexCustomHeaderAsyncIconsAndInlineEditing") {
        val codec = AndroidBitmapImageCodecImpl(context)
        ImageLoader.activeNativeCodec = codec
        val bigBuf = ImageBuffer(24, 24, PixelFormat.RGBA_8888, ImageColorSpace.SRGB).apply {
            setPixel(2, 2, RgbaColor(200, 100, 50, 1f))
        }
        val memUri = "memory://wave5_tab_${System.nanoTime()}"
        ImageLoader.registerMemoryBuffer(memUri, bigBuf)
        val pngBytes = codec.encode(bigBuf, ImageEncodeOptions(format = ImageFormat.PNG))!!
        val dataUri = "data:image/png;base64,${Base64.encodeToString(pngBytes, Base64.NO_WRAP)}"

        val container = AndroidTabContainerImpl()
        val rootView = container.ensureAndroidView(context) as LinearLayout
        AndroidHostTestKit.idleMainLooper()

        val selected = mutableListOf<Int>()
        container.setOnTabSelected { selected.add(it) }

        val customHeader = AndroidTextImpl("span", "custom-tab-hdr").apply {
            setText("CustomHeader")
            ensureAndroidView(context)
        }
        val customTab = AndroidTabImpl(initialClosable = false).apply {
            setTabIdNative("custom")
            setTitleNative("Custom")
            setCustomHeaderComponentNative(customHeader)
        }
        val editableTab = AndroidTabImpl(initialClosable = true).apply {
            setTabIdNative("edit")
            setTitleNative("Editable")
            setEditableNative(true)
            setIconNative(memUri)
            setIconSizePxNative(16)
        }
        val plainIconTab = AndroidTabImpl(initialClosable = false).apply {
            setTabIdNative("plain")
            setTitleNative("Plain")
            setIconNative(dataUri)
            setIconSizePxNative(16)
            setBadgeNative("3", "warning")
        }
        val btnTab = AndroidTabImpl(initialClosable = false).apply {
            setTabIdNative("btn")
            setTitleNative("+")
        }

        container.addTabNative(editableTab, AndroidContainerImpl(), -1)
        container.addTabNative(customTab, AndroidContainerImpl(), 0)
        container.addTabNative(plainIconTab, AndroidContainerImpl(), 1)
        container.addButtonTabNative(btnTab, 1)
        container.setTabPositionNative(TabPosition.BOTTOM)
        AndroidHostTestKit.idleMainLooper()

        val tabLayout = container.tabLayout!!
        expect(tabLayout.tabCount).toEqual(4)

        // Reselect button tab
        tabLayout.getTabAt(1)?.select()
        tabLayout.getTabAt(1)?.select()
        container.setSelectedTabIndex(1, false)
        expect(selected.isNotEmpty()).toBe(true)

        // Exercise editable tab custom view inside TabLayout: double tap, IME_ACTION_DONE, focus loss
        val editTabView = tabLayout.getTabAt(3)?.customView as? ViewGroup
        expect(editTabView).toBeNotNull()
        if (editTabView != null) {
            val tv = (0 until editTabView.childCount).map { editTabView.getChildAt(it) }.filterIsInstance<TextView>().firstOrNull()
            val et = (0 until editTabView.childCount).map { editTabView.getChildAt(it) }.filterIsInstance<EditText>().firstOrNull()
            var edited = ""
            editableTab.setOnTitleEdited { edited = it }

            // Long click -> IME_ACTION_DONE
            tv?.performLongClick()
            et?.setText("RenamedViaIme")
            et?.onEditorAction(EditorInfo.IME_ACTION_DONE)
            expect(edited).toEqual("RenamedViaIme")

            // Double tap touch sequence on titleTv -> focus lost commits
            val t0 = SystemClock.uptimeMillis()
            val d1 = MotionEvent.obtain(t0, t0, MotionEvent.ACTION_DOWN, 5f, 5f, 0)
            val u1 = MotionEvent.obtain(t0, t0 + 10L, MotionEvent.ACTION_UP, 5f, 5f, 0)
            val d2 = MotionEvent.obtain(t0, t0 + 30L, MotionEvent.ACTION_DOWN, 5f, 5f, 0)
            val u2 = MotionEvent.obtain(t0, t0 + 40L, MotionEvent.ACTION_UP, 5f, 5f, 0)
            tv?.dispatchTouchEvent(d1)
            tv?.dispatchTouchEvent(u1)
            tv?.dispatchTouchEvent(d2)
            tv?.dispatchTouchEvent(u2)
            d1.recycle(); u1.recycle(); d2.recycle(); u2.recycle()

            et?.setText("RenamedViaBlur")
            et?.onFocusChangeListener?.onFocusChange(et, false)
            AndroidHostTestKit.idleMainLooper()
        }

        // Exercise standalone AndroidTabImpl inline edit listeners
        val standaloneTab = AndroidTabImpl(initialClosable = true).apply {
            setTitleNative("Standalone")
            setEditableNative(true)
            setIconNative("not-an-image-url")
        }
        val stView = standaloneTab.ensureAndroidView(context) as ViewGroup
        AndroidHostTestKit.idleMainLooper()
        standaloneTab.launchAsyncIconLoad(context, "not-an-image-url", 16, null, false) {}
        val stChildren = (0 until stView.childCount).map { stView.getChildAt(it) }
        val stTv = stChildren.filterIsInstance<TextView>().firstOrNull {
            it !is EditText && it !is android.widget.Button && it.text?.toString() == "Standalone"
        }
        val stEt = stChildren.filterIsInstance<EditText>().firstOrNull()
        var standaloneEdited = ""
        standaloneTab.setOnTitleEdited { standaloneEdited = it }
        stTv?.performLongClick()
        stEt?.setText("StandaloneRenamed")
        stEt?.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_ENTER))
        if (stEt?.visibility == View.VISIBLE) {
            stEt.onFocusChangeListener?.onFocusChange(stEt, false)
        }
        expect(standaloneEdited).toEqual("StandaloneRenamed")

        // Exercise non-editable long click returning false
        standaloneTab.setEditableNative(false)
        expect(stTv?.performLongClick() ?: false).toBe(false)

        container.dispose()
        standaloneTab.dispose()
    }
}
