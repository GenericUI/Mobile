package com.nexustools.genericui.android

import com.nexustools.genericui.component.dock.ToolPaletteItem
import com.nexustools.genericui.component.lazy.TreeNode
import com.nexustools.genericui.enums.document.PrintPageOrientation
import com.nexustools.genericui.enums.document.PrintPageSize
import com.nexustools.genericui.enums.system.PermissionStatus
import com.nexustools.genericui.enums.system.PermissionType
import com.nexustools.genericui.enums.ui.Orientation
import com.nexustools.genericui.image.ImageBuffer
import com.nexustools.genericui.image.ImageFrame
import com.nexustools.genericui.jvm.JvmDatabaseBase
import com.nexustools.genericui.jvm.JvmImageCodecBase
import com.nexustools.genericui.jvm.JvmResourceResolverBase
import com.nexustools.genericui.jvm.JvmUiThreadDispatcherBase
import com.nexustools.genericui.nativeimpl.system.PreferenceStoreNativeImpl
import com.nexustools.genericui.style.color.RgbaColor
import com.nexustools.genericui.style.css.CssFilter
import com.nexustools.genericui.window.TitleBar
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
        var caughtFailure1: Throwable? = null
        try {
            tray.setIcon("icon.png")
        } catch (t: Throwable) {
            caughtFailure1 = t
        }
        expect(caughtFailure1 is UnsupportedOperationException).toBe(true)
        var caughtFailure2: Throwable? = null
        try {
            tray.setTooltip("Tip")
        } catch (t: Throwable) {
            caughtFailure2 = t
        }
        expect(caughtFailure2 is UnsupportedOperationException).toBe(true)
        var caughtFailure3: Throwable? = null
        try {
            tray.setBadgeText("3")
        } catch (t: Throwable) {
            caughtFailure3 = t
        }
        expect(caughtFailure3 is UnsupportedOperationException).toBe(true)
        var caughtFailure4: Throwable? = null
        try {
            tray.setContextMenu(null)
        } catch (t: Throwable) {
            caughtFailure4 = t
        }
        expect(caughtFailure4 is UnsupportedOperationException).toBe(true)
        var caughtFailure5: Throwable? = null
        try {
            tray.show()
        } catch (t: Throwable) {
            caughtFailure5 = t
        }
        expect(caughtFailure5 is UnsupportedOperationException).toBe(true)
        var caughtFailure6: Throwable? = null
        try {
            tray.hide()
        } catch (t: Throwable) {
            caughtFailure6 = t
        }
        expect(caughtFailure6 is UnsupportedOperationException).toBe(true)
        tray.dispose()

        val monitor = AndroidNetworkMonitorImpl()
        monitor.setOnConnectivityChanged { }
        monitor.isOnline()
        monitor.dispose()

        val perms = AndroidPermissionManagerImpl()
        expect(perms.checkPermission(PermissionType.SYSTEM_TRAY)).toEqual(PermissionStatus.NOT_APPLICABLE)
        perms.dispose()

        val book = AndroidBookContainerImpl()
        book.setDocumentTitle("Host Test Book")
        expect(book.printBook("Host Test Book", PrintPageSize.A4, PrintPageOrientation.PORTRAIT, 12f)).toBe(true)
        expect(book.nativeWidget.attributes["data-last-printed-title"]).toEqual("Host Test Book")

        var chosenColor: RgbaColor? = null
        val initial = RgbaColor(12, 34, 56, 200)
        AndroidStandardDialogsImpl().showColorChooser(null, "Pick Color", initial) { chosenColor = it }
        expect(chosenColor).toEqual(initial)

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
