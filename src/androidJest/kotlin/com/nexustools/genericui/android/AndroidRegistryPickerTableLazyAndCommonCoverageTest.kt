package com.nexustools.genericui.android

import android.app.Activity
import android.app.Application as AndroidApp
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.view.View.MeasureSpec
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.Spinner
import android.widget.TextView
import com.nexustools.genericui.component.action.Button
import com.nexustools.genericui.component.dialog.FileBrowserCallback
import com.nexustools.genericui.component.dialog.FileBrowserRequest
import com.nexustools.genericui.component.dialog.FileTypeFilter
import com.nexustools.genericui.component.dialog.SelectedFile
import com.nexustools.genericui.component.fragment.Fragment
import com.nexustools.genericui.component.fragment.FragmentBundle
import com.nexustools.genericui.component.fragment.helper.FragmentHostFragment
import com.nexustools.genericui.component.layout.VStack
import com.nexustools.genericui.component.shell.Application
import com.nexustools.genericui.component.shell.Window
import com.nexustools.genericui.core.GenericUI
import com.nexustools.genericui.core.NativeFactory
import com.nexustools.genericui.enums.bootstrap.BootstrapType
import com.nexustools.genericui.enums.bootstrap.FontWeight
import com.nexustools.genericui.enums.bootstrap.TextAlignment
import com.nexustools.genericui.enums.bootstrap.TextTransform
import com.nexustools.genericui.enums.css.CssFontStyle
import com.nexustools.genericui.enums.css.CssTextDecoration
import com.nexustools.genericui.enums.dialog.FileBrowserMode
import com.nexustools.genericui.enums.system.PermissionStatus
import com.nexustools.genericui.enums.ui.Orientation
import com.nexustools.genericui.enums.ui.Placement
import com.nexustools.genericui.enums.ui.ThemeMode
import com.nexustools.genericui.geometry.Point
import com.nexustools.genericui.mobile.gesture.MobileGestureRecognizer
import com.nexustools.genericui.mobile.gesture.MobileGestureType
import com.nexustools.genericui.mobile.gesture.MobileHapticFeedbackType
import com.nexustools.genericui.mobile.layout.MobileAdaptiveFragmentCoordinator
import com.nexustools.genericui.mobile.layout.MobileOrientationPosture
import com.nexustools.genericui.mobile.system.MobileDocumentPickerBridge
import com.nexustools.genericui.permission.PermissionId
import com.nexustools.genericui.style.bootstrap.ComponentBootstrap
import com.nexustools.genericui.style.color.RgbaColor
import com.nexustools.genericui.style.css.ComponentStyle
import com.nexustools.genericui.style.css.CssFontFamily
import com.nexustools.genericui.style.css.CssLength
import com.nexustools.knode.jest.dsl.JestSuite
import com.nexustools.knode.jest.dsl.JestSuiteNode
import com.nexustools.knode.jest.dsl.expect
import com.nexustools.knode.jest.dsl.jestSuite
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import com.nexustools.genericui.tests.android.AndroidHostTestKit

private class CovRegFragment : Fragment() {
    override fun onCreate(savedState: FragmentBundle?) {
        pageTitle = "CovReg"
        addChild(VStack())
    }
}

private class CovRegUnregisteredFragment : Fragment()

private class CovRegActivity : GenericUiFragmentActivity() {
    override fun createFragment(): Fragment = CovRegFragment()
}

private class CovPlainActivity : Activity()

@JestSuite
val androidRegistryPickerTableLazyAndCommonCoverageSuite: JestSuiteNode = jestSuite("AndroidRegistryPickerTableLazyAndCommonCoverageTest") {
    lateinit var context: Context
    var savedFactory: NativeFactory? = null

    beforeEach {
        savedFactory = GenericUI.activeFactory
        Application.current?.dispose()
        GenericUI.activeFactory = null
        AndroidActivityRegistry.clear()
        AndroidFileBrowserDialogImpl.activeHostActivity = null
        AndroidFileBrowserDialogImpl.activeDialogInstance = null
        context = AndroidHostTestKit.application()
        AndroidViewHandle.activeContext = context
        AndroidPreferenceStoreImpl.applicationContext = context
    }

    afterEach {
        Application.current?.dispose()
        GenericUI.activeFactory = savedFactory
        AndroidActivityRegistry.clear()
        AndroidFileBrowserDialogImpl.activeHostActivity = null
        AndroidFileBrowserDialogImpl.activeDialogInstance = null
        AndroidViewHandle.activeContext = null
        AndroidPreferenceStoreImpl.applicationContext = null
    }

    it("androidActivityRegistryCoversLegacyPermissionsBundleExtrasLaunchGuardsAndSafModes") {
        // Unregistered / empty / dialog / FragmentHostFragment guard branches
        AndroidViewHandle.activeContext = null
        expect(AndroidActivityRegistry.launch(CovRegFragment::class, null, false, false, false, null)).toBe(false)
        AndroidViewHandle.activeContext = context

        AndroidActivityRegistry.register(CovRegFragment::class, CovRegActivity::class.java, isMain = true)
        expect(AndroidActivityRegistry.resolveByFragmentId("   ")).toBeNull()
        expect(AndroidActivityRegistry.resolveByFragmentId("CovRegFragment")).toEqual(CovRegActivity::class.java)

        // Bundle extraction from typed extras without JSON + pendingLaunchBundle fallback
        val typedBundle = Bundle().apply {
            putString("${AndroidActivityRegistry.EXTRA_KEY_PREFIX}str", "abc")
            putInt("${AndroidActivityRegistry.EXTRA_KEY_PREFIX}num", 7)
            putLong("${AndroidActivityRegistry.EXTRA_KEY_PREFIX}lng", 99L)
            putDouble("${AndroidActivityRegistry.EXTRA_KEY_PREFIX}dbl", 1.5)
            putBoolean("${AndroidActivityRegistry.EXTRA_KEY_PREFIX}ok", true)
            putStringArray("${AndroidActivityRegistry.EXTRA_KEY_PREFIX}arr", arrayOf("x", "y"))
        }
        val typedIntent = Intent().apply { putExtras(typedBundle) }
        val extractedTyped = AndroidActivityRegistry.extractFragmentBundle(typedIntent)
        expect(extractedTyped?.getString("str")).toEqual("abc")
        expect(extractedTyped?.getInt("num")).toEqual(7)
        expect(extractedTyped?.getLong("lng")).toEqual(99L)
        expect(extractedTyped?.getBoolean("ok")).toBe(true)

        val launchOk = AndroidActivityRegistry.launch(
            fragmentClass = CovRegFragment::class,
            launchArgs = FragmentBundle().apply { putString("pending", "yes") },
            openAdditionalWindow = false,
            clearTask = false,
            isDialog = false,
            sourceWindow = null
        )
        expect(launchOk).toBe(true)
        val fallbackExtracted = AndroidActivityRegistry.extractFragmentBundle(null)
        expect(fallbackExtracted?.getString("pending")).toEqual("yes")

        // Dialog guard & FragmentHostFragment guard
        val plainController = AndroidHostTestKit.buildActivity(CovPlainActivity::class.java).create()
        val plainActivity = plainController.get()
        try {
            AndroidFileBrowserDialogImpl.activeHostActivity = plainActivity
            expect(AndroidActivityRegistry.resolveActiveActivity()).toBe(plainActivity)
            expect(AndroidActivityRegistry.launch(CovRegFragment::class, null, false, false, true, null)).toBe(false)

            val hostWin = Window(title = "H")
            val hostFrag = FragmentHostFragment(appTitle = "H")
            hostWin.setContent(hostFrag)
            var unregisteredErr: IllegalArgumentException? = null
            try {
                AndroidActivityRegistry.launch(CovRegUnregisteredFragment::class, null, false, false, false, hostWin)
            } catch (e: IllegalArgumentException) {
                unregisteredErr = e
            }
            expect(unregisteredErr).toBeNotNull()
            hostWin.dispose()

            // Legacy ActivityCompat permission request & dispatchPermissionResults
            var legacyMap: Map<String, Boolean>? = null
            val started = AndroidActivityRegistry.requestRuntimePermissions(
                arrayOf("android.permission.CAMERA")
            ) { res -> legacyMap = res }
            expect(started).toBe(true)
            AndroidActivityRegistry.dispatchPermissionResults(
                requestCode = 5100,
                permissions = arrayOf("android.permission.CAMERA"),
                grantResults = intArrayOf(PackageManager.PERMISSION_GRANTED)
            )
            expect(legacyMap?.get("android.permission.CAMERA")).toBe(true)
        } finally {
            AndroidFileBrowserDialogImpl.activeHostActivity = null
            plainController.destroy()
        }

        // SAF modes (SELECT_FOLDER, SAVE_FILE, cancellation)
        val fragController = AndroidHostTestKit.buildActivity(CovRegActivity::class.java).setup()
        val fragActivity = fragController.get()
        try {
            AndroidHostTestKit.idleLooper(fragActivity.mainLooper)
            coroutineScope {
                val folderJob = async(start = CoroutineStart.UNDISPATCHED) {
                    AndroidActivityRegistry.launchSafDocumentPicker(
                        FileBrowserRequest(mode = FileBrowserMode.SELECT_FOLDER)
                    )
                }
                AndroidHostTestKit.idleLooper(fragActivity.mainLooper)
                AndroidActivityRegistry.deliverLauncherSafResult(Activity.RESULT_CANCELED, null)
                expect(folderJob.await()).toBeNull()

                val saveJob = async(start = CoroutineStart.UNDISPATCHED) {
                    AndroidActivityRegistry.launchSafDocumentPicker(
                        FileBrowserRequest(
                            mode = FileBrowserMode.SAVE_FILE,
                            defaultFileName = "out.txt",
                            filters = listOf(FileTypeFilter("Text", listOf("txt"), listOf("text/plain", "application/json")))
                        )
                    )
                }
                AndroidHostTestKit.idleLooper(fragActivity.mainLooper)
                val singleIntent = Intent().apply { data = Uri.parse("content://com.test/out.txt") }
                AndroidActivityRegistry.deliverLauncherSafResult(Activity.RESULT_OK, singleIntent)
                expect(saveJob.await()?.firstOrNull()).toEqual("content://com.test/out.txt")
            }
        } finally {
            fragController.pause().stop().destroy()
        }
    }

    it("androidPermissionManagerCoversAllPermissionIdsGrantedDeniedAndPromptFlows") {
        val app = AndroidHostTestKit.application() as AndroidApp
        val pm = AndroidPermissionManagerImpl(context)

        expect(pm.checkPermission(PermissionId.SYSTEM_TRAY)).toEqual(PermissionStatus.NOT_APPLICABLE)
        expect(pm.checkPermission(PermissionId("unknown_custom"))).toEqual(PermissionStatus.NOT_APPLICABLE)
        expect(pm.checkPermission(PermissionId.STORAGE_WRITE)).toEqual(PermissionStatus.GRANTED)

        val activityController = AndroidHostTestKit.buildActivity(CovRegActivity::class.java).setup()
        val activity = activityController.get()
        try {
            AndroidHostTestKit.idleLooper(activity.mainLooper)

            // Denied -> prompt required -> request -> launcher result denied -> permanently denied
            AndroidHostTestKit.denyPermissions(app, "android.permission.CAMERA")
            expect(pm.checkPermission(PermissionId("camera"))).toEqual(PermissionStatus.PROMPT_REQUIRED)

            var reqStatus: PermissionStatus? = null
            pm.requestPermission(PermissionId("camera")) { reqStatus = it }
            AndroidActivityRegistry.deliverLauncherPermissionResult(mapOf("android.permission.CAMERA" to false))
            expect(reqStatus).toEqual(PermissionStatus.PERMANENTLY_DENIED)
            expect(pm.checkPermission(PermissionId("camera"))).toEqual(PermissionStatus.PERMANENTLY_DENIED)

            // Granted flow for microphone, location, notifications, read_media_storage
            AndroidHostTestKit.grantPermissions(app, 
                "android.permission.RECORD_AUDIO",
                "android.permission.POST_NOTIFICATIONS",
                "android.permission.ACCESS_FINE_LOCATION",
                "android.permission.ACCESS_COARSE_LOCATION",
                "android.permission.READ_MEDIA_IMAGES",
                "android.permission.READ_MEDIA_VIDEO",
                "android.permission.READ_MEDIA_AUDIO"
            )
            expect(pm.checkPermission(PermissionId("microphone"))).toEqual(PermissionStatus.GRANTED)
            expect(pm.checkPermission(PermissionId("notifications"))).toEqual(PermissionStatus.GRANTED)
            expect(pm.checkPermission(PermissionId("location"))).toEqual(PermissionStatus.GRANTED)
            expect(pm.checkPermission(PermissionId("read_media_storage"))).toEqual(PermissionStatus.GRANTED)
            expect(pm.checkPermission(PermissionId("write_media_storage"))).toEqual(PermissionStatus.GRANTED)
            expect(pm.checkPermission(PermissionId("android.permission.RECORD_AUDIO"))).toEqual(PermissionStatus.GRANTED)

            var trayResult: PermissionStatus? = null
            pm.requestPermission(PermissionId.SYSTEM_TRAY) { trayResult = it }
            expect(trayResult).toEqual(PermissionStatus.NOT_APPLICABLE)

            var grantedReq: PermissionStatus? = null
            pm.requestPermission(PermissionId("microphone")) { grantedReq = it }
            expect(grantedReq).toEqual(PermissionStatus.GRANTED)
        } finally {
            pm.dispose()
            activityController.pause().stop().destroy()
        }
    }

    it("fileBrowserDialogImplAndMobileDocumentPickerBridgeCoverAllModesAndUtiMappings") {
        val bridge = MobileDocumentPickerBridge()
        val exts = listOf(
            "*", "png", "jpg", "jpeg", "gif", "webp", "svg", "bmp", "ico", "tif", "tiff",
            "heic", "heif", "pdf", "json", "xml", "html", "kt", "csv", "rtf", "txt",
            "mp4", "mov", "avi", "webm", "mp3", "m4a", "wav", "flac", "ttf", "otf",
            "zip", "gz", "tar", "unknown_ext"
        )
        val mimes = listOf(
            "*/*", "image/png", "image/jpeg", "image/gif", "image/webp", "image/svg+xml",
            "image/bmp", "image/tiff", "image/heic", "image/heif", "image/x-icon",
            "video/mp4", "video/quicktime", "video/webm",
            "audio/mpeg", "audio/wav", "audio/ogg",
            "text/csv", "text/html", "text/plain", "text/markdown",
            "application/pdf", "application/json", "application/xml", "application/rtf",
            "application/zip", "application/gzip", "application/octet-stream"
        )
        expect(bridge.resolveIosUniformTypeIdentifiers(FileBrowserRequest(mode = FileBrowserMode.SELECT_FOLDER))).toEqual(listOf("public.folder"))
        expect(bridge.resolveIosUniformTypeIdentifiers(FileBrowserRequest(filters = emptyList())).size).toEqual(3)

        val richFilter = FileTypeFilter(
            description = "All",
            extensions = exts,
            mimeTypes = mimes,
            macOsUniformTypeIdentifiers = listOf("public.custom-uti")
        )
        val resolvedUtis = bridge.resolveIosUniformTypeIdentifiers(FileBrowserRequest(filters = listOf(richFilter)))
        expect(resolvedUtis.contains("public.custom-uti")).toBe(true)
        expect(resolvedUtis.contains("public.png")).toBe(true)
        expect(resolvedUtis.contains("com.adobe.pdf")).toBe(true)

        expect(bridge.completeWithFiles(99999, emptyList())).toBe(false)
        expect(bridge.cancelRequest(99999)).toBe(false)

        val dialog = AndroidFileBrowserDialogImpl(bridge)
        val controller = AndroidHostTestKit.buildActivity(CovPlainActivity::class.java).create()
        val host = controller.get()
        try {
            AndroidFileBrowserDialogImpl.activeHostActivity = host
            val pickedFiles = mutableListOf<SelectedFile>()
            var cancelledCount = 0
            val cb = object : FileBrowserCallback {
                override fun onFilesSelected(files: List<SelectedFile>, selectedFilter: FileTypeFilter?) {
                    pickedFiles.addAll(files)
                }
                override fun onCancelled() {
                    cancelledCount++
                }
            }

            // 1) OPEN_SINGLE_FILE -> single data URI
            dialog.showFileBrowser(
                parentWindow = null,
                request = FileBrowserRequest(
                    mode = FileBrowserMode.OPEN_SINGLE_FILE,
                    defaultFileName = "doc.pdf",
                    filters = listOf(FileTypeFilter("Docs", listOf("pdf", "txt"), listOf("application/pdf", "text/plain")))
                ),
                callback = cb
            )
            AndroidHostTestKit.idleLooper(host.mainLooper)
            expect(dialog.lastIntentAction).toEqual(Intent.ACTION_OPEN_DOCUMENT)
            expect(dialog.lastAllowMultiple).toBe(false)
            AndroidFileBrowserDialogImpl.dispatchActivityResult(
                host,
                AndroidFileBrowserDialogImpl.REQUEST_CODE_FILE_BROWSER,
                Activity.RESULT_OK,
                Intent().apply { data = Uri.parse("content://com.test/single.pdf") }
            )
            expect(pickedFiles.size).toEqual(1)

            // 2) OPEN_MULTIPLE_FILES -> clipData multi-selection
            dialog.showFileBrowser(
                null,
                FileBrowserRequest(mode = FileBrowserMode.OPEN_MULTIPLE_FILES),
                cb
            )
            AndroidHostTestKit.idleLooper(host.mainLooper)
            expect(dialog.lastAllowMultiple).toBe(true)
            AndroidFileBrowserDialogImpl.dispatchActivityResult(
                host,
                AndroidFileBrowserDialogImpl.REQUEST_CODE_FILE_BROWSER,
                Activity.RESULT_OK,
                Intent().apply {
                    clipData = ClipData.newRawUri("f", Uri.parse("content://com.test/a")).apply {
                        addItem(ClipData.Item(Uri.parse("content://com.test/b")))
                    }
                }
            )
            expect(pickedFiles.size).toEqual(3)

            // 3) SAVE_FILE -> RESULT_CANCELED
            dialog.showFileBrowser(
                null,
                FileBrowserRequest(mode = FileBrowserMode.SAVE_FILE, defaultFileName = "save.json"),
                cb
            )
            AndroidHostTestKit.idleLooper(host.mainLooper)
            expect(dialog.lastIntentAction).toEqual(Intent.ACTION_CREATE_DOCUMENT)
            AndroidFileBrowserDialogImpl.dispatchActivityResult(
                host,
                AndroidFileBrowserDialogImpl.REQUEST_CODE_FILE_BROWSER,
                Activity.RESULT_CANCELED,
                null
            )
            expect(cancelledCount).toEqual(1)

            // 4) SELECT_FOLDER + fallback deliverPickedUris/cancel without activeRequestId
            dialog.showFileBrowser(null, FileBrowserRequest(mode = FileBrowserMode.SELECT_FOLDER), cb)
            AndroidHostTestKit.idleLooper(host.mainLooper)
            expect(dialog.lastIntentAction).toEqual(Intent.ACTION_OPEN_DOCUMENT_TREE)
            dialog.deliverPickedUris(emptyList())
            expect(cancelledCount).toEqual(2)
            dialog.deliverPickedUris(listOf("content://com.test/tree/1"))
            expect(pickedFiles.size).toEqual(4)
            dialog.cancelFromActivityResult()
            expect(cancelledCount).toEqual(3)

            // Non-matching request code is ignored
            AndroidFileBrowserDialogImpl.dispatchActivityResult(host, 1234, Activity.RESULT_OK, null)
            dialog.dispose()
        } finally {
            AndroidFileBrowserDialogImpl.activeHostActivity = null
            controller.destroy()
        }
    }

    it("androidSelectTableRangeSliderMarkdownPopoverNetworkAndLazyListCoverRemainingBranches") {
        // 1. AndroidSelectImpl
        val select = AndroidSelectImpl()
        val spinner = select.ensureAndroidView(context) as Spinner
        var lastSelected = ""
        select.setOnSelectionChanged { lastSelected = it }
        select.setOptions(listOf("a" to "Alpha", "b" to "Beta", "c" to "Gamma"))
        select.setSelectedValue("b")
        AndroidHostTestKit.idleLooper(context.mainLooper)
        expect(select.getSelectedValue()).toEqual("b")
        expect(lastSelected).toEqual("b")
        spinner.onItemSelectedListener?.onItemSelected(spinner, null, 2, 0L)
        expect(select.getSelectedValue()).toEqual("c")
        spinner.onItemSelectedListener?.onNothingSelected(spinner)
        select.dispose()

        // 2. AndroidTableImpl
        val table = AndroidTableImpl()
        val tableView = table.ensureAndroidView(context) as AndroidFlexContainerView
        table.setHeaders(listOf("Col1", "Col2"))
        table.setColumnWeights(floatArrayOf(1f, 2f))
        expect(table.getColumnWeights().size).toEqual(2)
        table.setStriped(true)
        table.setHoverable(true)
        table.setRows(listOf(listOf("r0c0", "r0c1"), listOf("r1c0", "r1c1")))
        expect(tableView.childCount).toEqual(3)
        table.setStriped(false)
        table.setHoverable(false)
        table.dispose()

        // 3. AndroidRangeSliderImpl
        val slider = AndroidRangeSliderImpl()
        val seek = slider.ensureAndroidView(context) as SeekBar
        var sliderVal = 0.0
        slider.setOnValueChanged { sliderVal = it }
        slider.setRange(10.0, 50.0, 5.0)
        slider.setValue(25.0)
        expect(slider.getValue()).toEqual(25.0)
        expect(sliderVal).toEqual(25.0)
        seek.setPadding(0, 0, 0, 0)
        seek.measure(
            MeasureSpec.makeMeasureSpec(200, MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(40, MeasureSpec.EXACTLY)
        )
        seek.layout(0, 0, 200, 40)
        val downTs = android.os.SystemClock.uptimeMillis()
        val evDown = android.view.MotionEvent.obtain(downTs, downTs, android.view.MotionEvent.ACTION_DOWN, 100f, 20f, 0)
        val evMove = android.view.MotionEvent.obtain(downTs, downTs + 10L, android.view.MotionEvent.ACTION_MOVE, 100f, 20f, 0)
        val evUp = android.view.MotionEvent.obtain(downTs, downTs + 20L, android.view.MotionEvent.ACTION_UP, 100f, 20f, 0)
        seek.dispatchTouchEvent(evDown)
        seek.dispatchTouchEvent(evMove)
        seek.dispatchTouchEvent(evUp)
        evDown.recycle(); evMove.recycle(); evUp.recycle()
        AndroidHostTestKit.idleMainLooper()
        expect(slider.getValue()).toEqual(30.0)
        expect(sliderVal).toEqual(30.0)
        slider.dispose()

        // 4. AndroidMarkdownViewImpl
        val md = AndroidMarkdownViewImpl()
        val mdTv = md.ensureAndroidView(context) as TextView
        md.applyComponentBootstrap(ComponentBootstrap().apply {
            textColorType = BootstrapType.PRIMARY
            fontWeight = FontWeight.BOLD
        })
        md.applyComponentStyle(ComponentStyle().apply {
            textTransform = TextTransform.CAPITALIZE
            fontStyle = CssFontStyle.ITALIC
            fontFamily = CssFontFamily.named("monospace")
            fontSize = CssLength.px(15f)
            textDecoration = CssTextDecoration.UNDERLINE
            textAlign = TextAlignment.CENTER
        })
        md.setMarkdown("hello markdown")
        expect(md.getMarkdown()).toEqual("hello markdown")
        expect(mdTv.text.toString()).toEqual("Hello Markdown")
        md.applyComponentStyle(ComponentStyle().apply {
            textTransform = TextTransform.UPPERCASE
            textDecoration = CssTextDecoration.LINE_THROUGH
            textAlign = TextAlignment.END
        })
        md.dispose()

        // 5. AndroidPopoverImpl
        val anchorImpl = AndroidButtonImpl()
        val anchorView = anchorImpl.ensureAndroidView(context)!!
        val popover = AndroidPopoverImpl()
        popover.setTitle("Pop Title")
        popover.setPlacement(Placement.TOP)
        popover.showAnchored(anchorImpl, 8, 12)
        AndroidHostTestKit.idleLooper(context.mainLooper)
        popover.hide()
        AndroidHostTestKit.idleLooper(context.mainLooper)
        popover.dispose()
        anchorImpl.dispose()

        // 6. AndroidNetworkMonitorImpl
        val netMon = AndroidNetworkMonitorImpl(context)
        var netChanges = 0
        netMon.setOnConnectivityChanged { netChanges++ }
        netMon.isOnline()
        val cbField = AndroidNetworkMonitorImpl::class.java.getDeclaredField("networkCallback").apply { isAccessible = true }
        val cbObj = cbField.get(netMon) as? ConnectivityManager.NetworkCallback
        if (cbObj != null) {
            cbObj.onUnavailable()
        }
        netMon.dispose()
        AndroidViewHandle.activeContext = null
        AndroidPreferenceStoreImpl.applicationContext = null
        val noCtxNet = AndroidNetworkMonitorImpl(null)
        noCtxNet.isOnline()
        noCtxNet.dispose()
        AndroidViewHandle.activeContext = context
        AndroidPreferenceStoreImpl.applicationContext = context

        // 7. AndroidLazyListImpl horizontal + viewport scroll scope + range change + scrollToIndex
        val lazy = AndroidLazyListImpl()
        lazy.setOrientation(Orientation.HORIZONTAL)
        val hScroll = lazy.ensureAndroidView(context) as HorizontalScrollView
        AndroidHostTestKit.idleLooper(context.mainLooper)
        lazy.setEstimatedItemExtent(40f, overscanItems = 1)
        lazy.setOnViewportScrollChanged { _, _ -> }
        lazy.setItemCount(10) { idx -> AndroidTextImpl().apply { setText("H-$idx") } }
        val host = FrameLayout(context)
        host.addView(hScroll, FrameLayout.LayoutParams(200, 80))
        host.measure(MeasureSpec.makeMeasureSpec(200, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(80, MeasureSpec.EXACTLY))
        host.layout(0, 0, 200, 80)
        AndroidHostTestKit.idleLooper(context.mainLooper)

        lazy.beginViewportScrollScope()
        lazy.updateViewportMetrics(40f, 200f, 1, 5, 40f, 160f, 400f)
        lazy.endViewportScrollScope()
        AndroidHostTestKit.idleLooper(context.mainLooper)

        lazy.notifyItemRangeChanged(0, 3)
        lazy.scrollToIndex(4)
        @Suppress("UNCHECKED_CAST")
        (hScroll.getTag(GenericUiFragmentActivity.TAG_VIEW_SCROLL_CALLBACK) as? (() -> Unit))?.invoke()
        AndroidHostTestKit.idleLooper(context.mainLooper)
        lazy.dispose()
    }

    it("commonMainGestureAndLayoutHelpersCoverRemainingPaths") {
        expect(MobileHapticFeedbackType.entries.size).toEqual(7)
        expect(MobileOrientationPosture.fromDimensions(400f, 800f)).toEqual(MobileOrientationPosture.PORTRAIT)
        expect(MobileOrientationPosture.fromDimensions(800f, 400f).isLandscapeLike).toBe(true)
        expect(
            MobileOrientationPosture.fromDimensions(600f, 600f, isHalfOpenedHinge = true, isHorizontalHinge = true)
                .isHalfOpenedFoldable
        ).toBe(true)
        expect(
            MobileOrientationPosture.fromDimensions(600f, 600f, isHalfOpenedHinge = true, isHorizontalHinge = false)
        ).toEqual(MobileOrientationPosture.BOOK_HALF_OPEN)

        val coord = MobileAdaptiveFragmentCoordinator()
        val frag = CovRegFragment()
        coord.dispatchMetricsToFragment(frag, 800, 400, 2f, ThemeMode.LIGHT)

        val rec = MobileGestureRecognizer()
        val detected = mutableListOf<MobileGestureType>()
        var longPressCalls = 0
        rec.onGestureDetected = { t, _, _, _, _, _ -> detected.add(t) }
        rec.onLongPress = { _, _ -> longPressCalls++ }
        rec.performLongPress(12f, 34f)
        rec.onPointerDown(0, 10f, 10f, 100L)
        rec.triggerLongPressIfStationary(0)
        rec.onPointerUp(0, 10f, 10f, 200L)
        expect(detected.contains(MobileGestureType.LONG_PRESS)).toBe(true)
        expect(longPressCalls).toEqual(2)
    }
}
