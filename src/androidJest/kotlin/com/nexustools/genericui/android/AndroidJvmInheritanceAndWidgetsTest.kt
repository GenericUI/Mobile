package com.nexustools.genericui.android

import com.nexustools.genericui.component.dock.ToolPaletteItem
import com.nexustools.genericui.component.lazy.TreeNode
import com.nexustools.genericui.enums.document.PrintPageOrientation
import com.nexustools.genericui.enums.document.PrintPageSize
import com.nexustools.genericui.enums.system.PermissionStatus
import com.nexustools.genericui.enums.ui.Orientation
import com.nexustools.genericui.exception.SystemTrayUnsupportedException
import com.nexustools.genericui.image.ImageBuffer
import com.nexustools.genericui.image.ImageFrame
import com.nexustools.genericui.jvm.JvmDatabaseBase
import com.nexustools.genericui.jvm.JvmImageCodecBase
import com.nexustools.genericui.jvm.JvmResourceResolverBase
import com.nexustools.genericui.jvm.JvmUiThreadDispatcherBase
import com.nexustools.genericui.nativeimpl.system.PreferenceStoreNativeImpl
import com.nexustools.genericui.permission.PermissionId
import com.nexustools.genericui.style.color.RgbaColor
import com.nexustools.genericui.style.css.CssFilter
import com.nexustools.genericui.window.TitleBar
import com.nexustools.genericui.tests.android.AndroidHostTestKit
import com.nexustools.knode.jest.dsl.JestSuite
import com.nexustools.knode.jest.dsl.JestSuiteNode
import com.nexustools.knode.jest.dsl.jestSuite

@JestSuite
val androidJvmInheritanceAndWidgetsSuite: JestSuiteNode = jestSuite("AndroidJvmInheritanceAndWidgetsTest") {

    it("androidSystemServicesExtendSharedJvmBases") {

        val codec = AndroidBitmapImageCodecImpl()
        val dispatcher = AndroidUiThreadDispatcherNativeImpl()
        val prefs = AndroidPreferenceStoreImpl(appName = "TestApp")
        val db = AndroidDatabaseNativeImpl(filePath = ":memory:")
        val res = AndroidResourceResolverImpl()

        expect(codec is JvmImageCodecBase).toBe(true)
        expect(dispatcher is JvmUiThreadDispatcherBase).toBe(true)
        expect(prefs is AndroidPreferenceStoreImpl).toBe(true)
        expect(prefs is PreferenceStoreNativeImpl).toBe(true)
        expect(db is JvmDatabaseBase).toBe(true)
        expect(res is JvmResourceResolverBase).toBe(true)

        codec.dispose()
        prefs.dispose()
        db.dispose()

    }


    it("systemTrayThrowsUnsupportedAndOsServicesDegradeCleanlyInHostTests") {

        val tray = AndroidSystemTrayImpl()
        expect(tray.isSupported).toBe(false)
        expect(tray.isDisposed).toBe(false)
        val trayCalls = listOf<() -> Unit>(
            { tray.setIcon("icon.png") },
            { tray.setMacosIcon("icon.png") },
            { tray.setTooltip("Tip") },
            { tray.setBadgeText("3") },
            { tray.setContextMenu(null) },
            { tray.setOnTrayIconClicked {} },
            { tray.show() },
            { tray.hide() }
        )
        for (call in trayCalls) {
            var caught: Throwable? = null
            try {
                call()
            } catch (t: Throwable) {
                caught = t
            }
            expect(caught is SystemTrayUnsupportedException).toBe(true)
            expect((caught as? SystemTrayUnsupportedException)?.backendName).toEqual("Android")
        }
        tray.dispose()
        expect(tray.isDisposed).toBe(true)

        val monitor = AndroidNetworkMonitorImpl()
        monitor.setOnConnectivityChanged { }
        monitor.isOnline()
        monitor.dispose()

        val perms = AndroidPermissionManagerImpl()
        expect(perms.checkPermission(PermissionId.SYSTEM_TRAY)).toEqual(PermissionStatus.NOT_APPLICABLE)
        expect(perms.checkPermission(PermissionId("custom.extension.permission"))).toEqual(PermissionStatus.NOT_APPLICABLE)
        perms.dispose()

        val androidFactory = AndroidNativeFactory()
        expect(androidFactory.supportsScreenWakeLock).toBe(true)
        expect(androidFactory.supportsClipboardService).toBe(true)

        val book = AndroidBookContainerImpl()
        book.setDocumentTitle("Host Test Book")
        expect(book.printBook("Host Test Book", PrintPageSize.A4, PrintPageOrientation.PORTRAIT, 12f)).toBe(true)
        expect(book.nativeWidget.attributes["data-last-printed-title"]).toEqual("Host Test Book")

        var chosenColor: RgbaColor? = RgbaColor(12, 34, 56, 200)
        val initial = RgbaColor(12, 34, 56, 200)
        AndroidStandardDialogsImpl().showColorChooser(null, "Pick Color", initial) { chosenColor = it }
        expect(chosenColor).toBeNull()

    }


    it("tabLazyListImageTreeViewAndToolPaletteStateWiringWorks") {

        val tab = AndroidTabImpl(initialClosable = true)
        var closeCount = 0
        var editedTitle = ""
        tab.setTitleNative("Doc")
        tab.setDirtyNative(true)
        tab.setPinnedNative(false)
        tab.setEditableNative(true)
        tab.setBadgeNative("4", "danger")
        tab.setOnCloseClicked { closeCount++ }
        tab.setOnTitleEdited { editedTitle = it }
        tab.dispatchCloseClicked()
        tab.dispatchTitleEdited("Renamed")
        expect(closeCount).toEqual(1)
        expect(editedTitle).toEqual("Renamed")
        expect(tab.badgeTextVal).toEqual("4")

        val img = AndroidImageImpl()
        val filter = CssFilter(grayscale = 0.5f, contrast = 1.2f)
        img.setCssFilter(filter)
        expect(img.getCssFilter()).toEqual(filter)
        img.setPlaceholderUrl("res://drawable/loading_custom")
        expect(img.getPlaceholderUrl()).toEqual("res://drawable/loading_custom")

        val lazy = AndroidLazyListImpl()
        var scrolled = false
        lazy.setOrientation(Orientation.VERTICAL)
        lazy.setEstimatedItemExtent(40f, overscanItems = 2)
        lazy.setOnViewportScrollChanged { _, _ -> scrolled = true }
        lazy.setItemCount(10) { idx -> AndroidTextImpl().apply { setText("Row $idx") } }
        lazy.scrollToIndex(3)
        expect(lazy.nativeWidget.scrollY).toEqual(120)
        val sv = lazy.ensureAndroidView(AndroidHostTestKit.application()) as android.widget.ScrollView
        sv.measure(
            android.view.View.MeasureSpec.makeMeasureSpec(300, android.view.View.MeasureSpec.EXACTLY),
            android.view.View.MeasureSpec.makeMeasureSpec(160, android.view.View.MeasureSpec.EXACTLY)
        )
        sv.layout(0, 0, 300, 160)
        AndroidHostTestKit.idleMainLooper()
        sv.scrollTo(0, 60)
        AndroidHostTestKit.idleMainLooper()
        expect(scrolled).toBe(true)

        val tree = AndroidTreeViewImpl()
        var doubleClickedNode: TreeNode<*>? = null
        var contextNode: TreeNode<*>? = null
        val root = TreeNode(id = "root", label = "Root", data = "root", isExpanded = true)
        tree.setOnNodeDoubleClicked { doubleClickedNode = it }
        tree.setOnNodeContextMenu { node, _, _ -> contextNode = node }
        tree.setRootNodes(listOf(root))
        expect(tree.mountedRowIndices.contains(0)).toBe(true)

        val palette = AndroidToolPaletteImpl()
        var selectedTool = ""
        var swappedPair: Pair<RgbaColor, RgbaColor>? = null
        palette.setOnToolSelected { selectedTool = it }
        palette.setOnColorsSwapped { fg, bg -> swappedPair = fg to bg }
        palette.setTools(
            listOf(ToolPaletteItem(id = "brush", name = "Brush", iconSvgOrPath = "brush")),
            activeToolId = null
        )
        palette.setActiveToolId("brush")
        expect(selectedTool).toEqual("brush")
        expect(palette.nativeWidget.attributes["activeToolId"]).toEqual("brush")
        expect(doubleClickedNode).toEqual(null)
        expect(contextNode).toEqual(null)
        expect(swappedPair).toEqual(null)

        val panel = AndroidDockPanelImpl()
        panel.setTitle("Layers")
        val titleBar = TitleBar(showWindowTitle = false, heightPx = 36, iconPath = "res://drawable/layers")
        panel.applyTitleBarInstructions(titleBar)
        expect(panel.getTitleBarInstructions()).toEqual(titleBar)
        expect(panel.getTitle()).toEqual("Layers")

        val tabContainer = AndroidTabContainerImpl()
        val tabContent = AndroidContainerImpl()
        tabContainer.addTabNative(tab, tabContent, -1)
        expect(tabContainer.getSelectedTabIndex()).toEqual(0)
        tabContainer.removeTabNative(0)

        val frame = ImageFrame(frameIndex = 0, buffer = ImageBuffer(2, 2), durationMs = 100)
        expect(frame.frameIndex).toEqual(0)

    }
}
