package com.nexustools.genericui.android

import android.app.Activity
import androidx.appcompat.app.AlertDialog
import android.content.ClipData
import android.content.ComponentName
import android.content.Context
import android.content.ContextWrapper
import android.content.DialogInterface
import android.content.Intent
import android.content.ServiceConnection
import android.content.res.Configuration
import android.net.ConnectivityManager
import android.net.Uri
import android.os.Bundle
import android.os.IBinder
import android.os.Looper
import android.util.Base64
import com.nexustools.genericui.animation.Animator
import com.nexustools.genericui.component.dialog.FileBrowserRequest
import com.nexustools.genericui.component.fragment.Fragment
import com.nexustools.genericui.component.fragment.FragmentBundle
import com.nexustools.genericui.component.fragment.FragmentRegistry
import com.nexustools.genericui.component.fragment.helper.FragmentHostFragment
import com.nexustools.genericui.component.shell.Application
import com.nexustools.genericui.component.system.PreferenceChangeListener
import com.nexustools.genericui.core.GenericUI
import com.nexustools.genericui.core.GenericUiAppDescriptor
import com.nexustools.genericui.core.NativeFactory
import com.nexustools.genericui.enums.bootstrap.BootstrapType
import com.nexustools.genericui.enums.dialog.FileBrowserMode
import com.nexustools.genericui.enums.system.PermissionStatus
import com.nexustools.genericui.enums.ui.ThemeMode
import com.nexustools.genericui.enums.window.DisplayCutoutMode
import com.nexustools.genericui.enums.window.SoftInputMode
import com.nexustools.genericui.enums.window.WindowState
import com.nexustools.genericui.event.PointerDragManager
import com.nexustools.genericui.event.PopupMouseCaptureManager
import com.nexustools.genericui.image.ImageBuffer
import com.nexustools.genericui.image.ImageColorSpace
import com.nexustools.genericui.image.ImageEncodeOptions
import com.nexustools.genericui.image.ImageFormat
import com.nexustools.genericui.image.PixelFormat
import com.nexustools.genericui.permission.PermissionId
import com.nexustools.genericui.resources.ResourceID
import com.nexustools.genericui.resources.ResourceType
import com.nexustools.genericui.style.color.RgbaColor
import com.nexustools.genericui.window.WindowPresentationMode
import com.nexustools.knode.codecs.BinaryValue
import com.nexustools.knode.jest.dsl.JestSuite
import com.nexustools.knode.jest.dsl.JestSuiteNode
import com.nexustools.knode.jest.dsl.expect
import com.nexustools.knode.jest.dsl.jestSuite
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import com.nexustools.genericui.tests.android.AndroidHostTestKit
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

private class Wave5SampleFragment : Fragment() {
    override fun onCreate(savedState: FragmentBundle?) {
        super.onCreate(savedState)
        pageTitle = "Wave5Sample"
    }
}

private class Wave5RouteOnlyFragment : Fragment()

private class Wave5ActivityHost : GenericUiFragmentActivity() {
    override fun createFragment() = Wave5SampleFragment()
}

private class Wave5TestAndroidApplication(
    private val descriptor: GenericUiAppDescriptor?
) : GenericUiAndroidApplication() {
    var registeredActivitiesCount = 0

    fun attachForTest(ctx: Context) {
        attachBaseContext(ctx)
    }

    override fun createAppDescriptor(): GenericUiAppDescriptor? = descriptor

    override fun registerActivities() {
        registeredActivitiesCount++
        AndroidActivityRegistry.register(Wave5SampleFragment::class, GenericUiFragmentActivity::class.java, isMain = true)
    }
}

@JestSuite
val wave5AndroidActivityRegistryDialogsWindowAndServicesSuite: JestSuiteNode = jestSuite("Wave5AndroidActivityRegistryDialogsWindowAndServicesTest") {
    lateinit var context: Context
    var savedActiveFactory: NativeFactory? = null

    fun cleanupStaticState() {
        Application.current?.dispose()
        GenericUI.activeFactory = savedActiveFactory
        AndroidActivityRegistry.clear()
        AndroidExtensionRuntimeBridge.registeredLifecycleObservers().forEach {
            AndroidExtensionRuntimeBridge.unregisterActivityLifecycleObserver(it)
        }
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

    it("genericUiAndroidApplicationAndAndroidLauncherInitializeDescriptorThemesAndRoutes") {
        val descriptor = GenericUiAppDescriptor(
            appId = "com.nexustools.wave5",
            appName = "Wave5App",
            windowTitle = "Wave5 Title",
            themeMode = "dark",
            mainFragmentClass = Wave5SampleFragment::class,
            mainFragmentFactory = { Wave5SampleFragment() },
            fragmentRegistrations = listOf(Wave5RouteOnlyFragment::class to { Wave5RouteOnlyFragment() }),
            fragmentIds = mapOf(Wave5SampleFragment::class to "wave5.sample"),
            fragmentRoutes = mapOf(
                Wave5SampleFragment::class to "/sample",
                Wave5RouteOnlyFragment::class to "/route-only"
            ),
            globalStyleSheetPath = "styles/missing_ignored.css"
        )
        val appObj = Wave5TestAndroidApplication(descriptor)
        appObj.attachForTest(context)
        appObj.onCreate()
        expect(appObj.registeredActivitiesCount).toEqual(1)
        expect(GenericUI.activeFactory).toBeNotNull()
        expect(Application.current?.getThemeMode()).toEqual(ThemeMode.DARK)
        expect(AndroidActivityRegistry.mainFragmentClass).toEqual(Wave5SampleFragment::class)
        expect(FragmentRegistry.resolveFragmentId(Wave5SampleFragment::class)).toEqual("wave5.sample")

        // Light theme & null descriptor branch
        Application.current?.dispose()
        AndroidActivityRegistry.clear()
        val lightDesc = descriptor.copy(themeMode = "light")
        AndroidLauncher.initialize(lightDesc)
        expect(Application.current?.getThemeMode()).toEqual(ThemeMode.LIGHT)

        Application.current?.dispose()
        val nullAppObj = Wave5TestAndroidApplication(null)
        nullAppObj.attachForTest(context)
        nullAppObj.onCreate()
        expect(nullAppObj.registeredActivitiesCount).toEqual(1)
    }

    it("genericUiFragmentActivityAndActivityRegistryCoverHostFragmentsPipChromeAndSafPickers") {
        // Ensure onCreate initializes AndroidNativeFactory when activeFactory == null
        GenericUI.activeFactory = null
        val controller = AndroidHostTestKit.buildActivity(Wave5ActivityHost::class.java).setup()
        try {
            val activity = controller.get()
            expect(GenericUI.activeFactory).toBeNotNull()

            // Attach FragmentHostFragment with child softInputMode, then swap to another fragment
            val hostFrag = FragmentHostFragment("Wave5Host")
            val childFrag = Wave5SampleFragment().apply {
                softInputMode = SoftInputMode.ADJUST_RESIZE
            }
            hostFrag.setFragment(childFrag)
            activity.attachHostedFragment(hostFrag)
            AndroidHostTestKit.idleMainLooper()

            // Trigger PiP presentation mode & insets check
            val cfg = Configuration(activity.resources.configuration)
            activity.onPictureInPictureModeChanged(true, cfg)
            expect(activity.resolveEffectivePresentationMode(Wave5SampleFragment())).toEqual(WindowPresentationMode.COMPACT_FLOATING)
            expect(activity.ignoreSystemBarInsets(null)).toBe(true)
            activity.onPictureInPictureModeChanged(false, cfg)

            // Swap hosted fragment to exercise prev.hostSystem.onActiveFragmentSoftInputModeChanged cleanup
            val nextFrag = Wave5SampleFragment()
            activity.attachHostedFragment(nextFrag)
            AndroidHostTestKit.idleMainLooper()

            // Navbar + BottomNavigationBar with real icon drawable
            val codec = AndroidBitmapImageCodecImpl(activity)
            val iconBuf = ImageBuffer(4, 4, PixelFormat.RGBA_8888, ImageColorSpace.SRGB).apply {
                setPixel(1, 1, RgbaColor(255, 255, 255, 1f))
            }
            val pngBytes = codec.encode(iconBuf, ImageEncodeOptions(format = ImageFormat.PNG))!!
            val dataUri = "data:image/png;base64,${Base64.encodeToString(pngBytes, Base64.NO_WRAP)}"

            val navbar = AndroidNavbarImpl().apply {
                setBrandTitle("Wave5Brand")
                setBrandIcon(dataUri)
            }
            val bottomNav = AndroidBottomNavigationBarImpl().apply {
                setItems(
                    listOf(
                        Triple("home", "Home", dataUri),
                        Triple("settings", "Settings", null)
                    )
                )
                setSelectedItemId("settings")
            }
            activity.activityWindowImpl.setNavBarNative(navbar)
            activity.activityWindowImpl.setBottomNavigationBarNative(bottomNav)
            activity.activityWindowImpl.setFullscreen(true, DisplayCutoutMode.DEFAULT)
            AndroidHostTestKit.idleMainLooper()
            activity.activityWindowImpl.setFullscreen(false, DisplayCutoutMode.DEFAULT)
            AndroidHostTestKit.idleMainLooper()

            // SAF picker results via AndroidActivityRegistry (single URI, clipData multi-URI, canceled)
            runBlocking {
                val singleJob = async(start = CoroutineStart.UNDISPATCHED) {
                    AndroidActivityRegistry.launchSafDocumentPicker(
                        FileBrowserRequest(mode = FileBrowserMode.OPEN_SINGLE_FILE, defaultFileName = "note.txt")
                    )
                }
                AndroidHostTestKit.idleMainLooper()
                AndroidActivityRegistry.deliverLauncherSafResult(
                    Activity.RESULT_OK,
                    Intent().apply { data = Uri.parse("content://wave5.saf/one.txt") }
                )
                expect(withTimeout(2_000L) { singleJob.await() }).toEqual(listOf("content://wave5.saf/one.txt"))

                val multiJob = async(start = CoroutineStart.UNDISPATCHED) {
                    AndroidActivityRegistry.launchSafDocumentPicker(
                        FileBrowserRequest(mode = FileBrowserMode.OPEN_MULTIPLE_FILES)
                    )
                }
                AndroidHostTestKit.idleMainLooper()
                val clip = ClipData.newRawUri("files", Uri.parse("content://wave5.saf/a.txt")).apply {
                    addItem(ClipData.Item(Uri.parse("content://wave5.saf/b.txt")))
                }
                AndroidActivityRegistry.deliverLauncherSafResult(
                    Activity.RESULT_OK,
                    Intent().apply { clipData = clip }
                )
                expect(withTimeout(2_000L) { multiJob.await() }).toEqual(listOf("content://wave5.saf/a.txt", "content://wave5.saf/b.txt"))

                val cancelJob = async(start = CoroutineStart.UNDISPATCHED) {
                    AndroidActivityRegistry.launchSafDocumentPicker(
                        FileBrowserRequest(mode = FileBrowserMode.SELECT_FOLDER)
                    )
                }
                AndroidHostTestKit.idleMainLooper()
                AndroidActivityRegistry.deliverLauncherSafResult(Activity.RESULT_CANCELED, null)
                expect(withTimeout(2_000L) { cancelJob.await() }).toBeNull()
            }

            // AndroidActivityRegistry guards & bundle array/list conversion
            expect(
                AndroidActivityRegistry.launchByClass(
                    Wave5RouteOnlyFragment::class,
                    isDialog = true
                )
            ).toBe(false)
            val hostWindow = activity.activityWindow
            expect(
                AndroidActivityRegistry.launchByClass(
                    Wave5RouteOnlyFragment::class,
                    sourceWindow = hostWindow.also { it.setFragment(hostFrag) }
                )
            ).toBe(false)

            val bundle = Bundle().apply {
                putStringArray("arr", arrayOf("x", "y"))
                putStringArrayList("lst", arrayListOf("m", "n"))
            }
            val parsed = AndroidActivityRegistry.bundleToFragmentBundle(bundle)
            expect(parsed.getStringList("arr")).toEqual(listOf("x", "y"))

            val fBundle = FragmentBundle().apply {
                put("tags", listOf("t1", "t2"))
                put("num", 42)
            }
            val outBundle = Bundle()
            AndroidActivityRegistry.putFragmentBundleToAndroidBundle(outBundle, fBundle)
            expect(outBundle.getStringArray("tags")?.toList()).toEqual(listOf("t1", "t2"))
        } finally {
            controller.pause().stop().destroy()
        }

        // No active fragment activity -> launchSafDocumentPicker returns null
        runBlocking {
            expect(
                AndroidActivityRegistry.launchSafDocumentPicker(
                    FileBrowserRequest(mode = FileBrowserMode.SAVE_FILE)
                )
            ).toBeNull()
        }
    }

    it("androidWindowImplAndDialogsCoverMenuBarDropdownChildAttachAndCancelPaths") {
        val win = AndroidWindowImpl()
        expect(win.supportsEmbeddedMenuBarInTitleBar).toBe(false)
        expect(win.supportsMultiWindow).toBe(false)

        val contentChild = AndroidContainerImpl()
        win.addChildNative(contentChild, -1)
        val winView = win.ensureAndroidView(context)
        AndroidHostTestKit.idleMainLooper()
        expect(winView).toBeNotNull()

        // Set explicit navbar first so baseline items are captured, then MenuBar -> dropdown item click
        val explicitNav = AndroidNavbarImpl().apply {
            addChildNative(AndroidButtonImpl().apply { setText("Baseline") }, -1)
        }
        win.setNavBarNative(explicitNav)
        val menuBar = AndroidMenuBarImpl()
        val fileMenu = AndroidMenuImpl().apply { setLabel("File") }
        val saveItem = AndroidMenuItemImpl(checkable = false, radio = false).apply { setLabel("Save") }
        var saveClicks = 0
        saveItem.setOnClick { saveClicks++ }
        fileMenu.addChildNative(saveItem, -1)
        menuBar.addChildNative(fileMenu, -1)
        win.setMenuBarNative(menuBar)

        val dropdownField = AndroidWindowImpl::class.java.getDeclaredField("mobileMenuBarDropdownButton").apply { isAccessible = true }
        val dropdown = dropdownField.get(win) as? AndroidDropdownImpl
        expect(dropdown).toBeNotNull()
        dropdown?.selectItemAt(0)
        expect(saveClicks).toEqual(1)

        // Trigger menu structure mutation
        val extraItem = AndroidMenuItemImpl(checkable = false, radio = false).apply { setLabel("Close") }
        fileMenu.addChildNative(extraItem, -1)

        // Fullscreen state restoration when stateBeforeFullscreen == FULLSCREEN
        win.setWindowState(WindowState.FULLSCREEN)
        win.setFullscreen(true, DisplayCutoutMode.DEFAULT)
        win.setFullscreen(false, DisplayCutoutMode.DEFAULT)
        expect(win.getWindowState()).toEqual(WindowState.NORMAL)

        // Clear menuBar -> explicitNavbar restores baseline items
        win.setMenuBarNative(null)
        AndroidHostTestKit.idleMainLooper()
        win.dispose()

        // AndroidStandardDialogsImpl cancel/negative/choice-item paths
        val controller = AndroidHostTestKit.buildActivity(Wave5ActivityHost::class.java).setup()
        try {
            val activity = controller.get()
            val dialogs = AndroidStandardDialogsImpl()

            var alertCancel = false
            val alertLatch = CountDownLatch(1)
            dialogs.showAlert(null, "A", "M", BootstrapType.INFO, "OK") {
                alertCancel = true
                alertLatch.countDown()
            }
            AndroidHostTestKit.idleMainLooper()
            (AndroidHostTestKit.latestDialog() as AlertDialog).cancel()
            AndroidHostTestKit.idleMainLooper()
            expect(alertLatch.await(2, TimeUnit.SECONDS)).toBe(true)
            expect(alertCancel).toBe(true)

            var confirmOk: Boolean? = null
            val confirmLatch = CountDownLatch(1)
            dialogs.showConfirm(null, "C", "M", "Yes", "No", BootstrapType.PRIMARY) {
                confirmOk = it
                confirmLatch.countDown()
            }
            AndroidHostTestKit.idleMainLooper()
            (AndroidHostTestKit.latestDialog() as AlertDialog).getButton(DialogInterface.BUTTON_POSITIVE).performClick()
            AndroidHostTestKit.idleMainLooper()
            expect(confirmLatch.await(2, TimeUnit.SECONDS)).toBe(true)
            expect(confirmOk).toEqual(true)

            var confirmCancel: Boolean? = null
            val confirmCancelLatch = CountDownLatch(1)
            dialogs.showConfirm(null, "C2", "M", "Yes", "No", BootstrapType.PRIMARY) {
                confirmCancel = it
                confirmCancelLatch.countDown()
            }
            AndroidHostTestKit.idleMainLooper()
            (AndroidHostTestKit.latestDialog() as AlertDialog).cancel()
            AndroidHostTestKit.idleMainLooper()
            expect(confirmCancelLatch.await(2, TimeUnit.SECONDS)).toBe(true)
            expect(confirmCancel).toEqual(false)

            var promptCancel: String? = "init"
            val promptLatch = CountDownLatch(1)
            dialogs.showPrompt(null, "P", "M", "def", "", "OK", "Cancel") {
                promptCancel = it
                promptLatch.countDown()
            }
            AndroidHostTestKit.idleMainLooper()
            (AndroidHostTestKit.latestDialog() as AlertDialog).getButton(DialogInterface.BUTTON_NEGATIVE).performClick()
            AndroidHostTestKit.idleMainLooper()
            expect(promptLatch.await(2, TimeUnit.SECONDS)).toBe(true)
            expect(promptCancel).toBeNull()

            var choiceSelected: Int? = null
            val choiceLatch = CountDownLatch(1)
            dialogs.showChoice(null, "Ch", "Pick", listOf("One", "Two"), 0) {
                choiceSelected = it
                choiceLatch.countDown()
            }
            AndroidHostTestKit.idleMainLooper()
            val choiceDlg = AndroidHostTestKit.latestDialog() as AlertDialog
            choiceDlg.listView?.performItemClick(choiceDlg.listView, 1, 1L)
            choiceDlg.getButton(DialogInterface.BUTTON_POSITIVE).performClick()
            AndroidHostTestKit.idleMainLooper()
            expect(choiceLatch.await(2, TimeUnit.SECONDS)).toBe(true)
            expect(choiceSelected).toEqual(1)

            var choiceCancelled: Int? = 99
            val choiceCancelLatch = CountDownLatch(1)
            dialogs.showChoice(null, "Ch2", "Pick", listOf("One", "Two"), 0) {
                choiceCancelled = it
                choiceCancelLatch.countDown()
            }
            AndroidHostTestKit.idleMainLooper()
            (AndroidHostTestKit.latestDialog() as AlertDialog).getButton(DialogInterface.BUTTON_NEGATIVE).performClick()
            AndroidHostTestKit.idleMainLooper()
            expect(choiceCancelLatch.await(2, TimeUnit.SECONDS)).toBe(true)
            expect(choiceCancelled).toBeNull()

            var colorCancelled: RgbaColor? = RgbaColor(1, 2, 3)
            val colorLatch = CountDownLatch(1)
            dialogs.showColorChooser(null, "Color", RgbaColor(10, 20, 30)) {
                colorCancelled = it
                colorLatch.countDown()
            }
            AndroidHostTestKit.idleMainLooper()
            (AndroidHostTestKit.latestDialog() as AlertDialog).getButton(DialogInterface.BUTTON_NEGATIVE).performClick()
            AndroidHostTestKit.idleMainLooper()
            expect(colorLatch.await(2, TimeUnit.SECONDS)).toBe(true)
            expect(colorCancelled).toBeNull()

            // AndroidDialogWindowImpl shown during PiP and closed
            val dw = AndroidDialogWindowImpl()
            dw.setTitle("Wave5Dialog")
            dw.setClosable(true)
            dw.setDismissOnBackdropClick(true)
            val cfg = Configuration(activity.resources.configuration)
            activity.onPictureInPictureModeChanged(true, cfg)
            dw.showDialog(null)
            AndroidHostTestKit.idleMainLooper()
            activity.onPictureInPictureModeChanged(false, cfg)
            AndroidHostTestKit.idleMainLooper()
            dw.closeDialog()
            AndroidHostTestKit.idleMainLooper()
            dw.dispose()
            dialogs.dispose()
        } finally {
            controller.pause().stop().destroy()
        }
    }

    it("androidServicesBridgePrefsPermissionsNetworkAndResourcesCoverEdgeBranches") {
        // 1. AndroidPermissionManagerImpl
        val pm = AndroidPermissionManagerImpl(context)
        var storageWriteRes: PermissionStatus? = null
        pm.requestPermission(PermissionId.STORAGE_WRITE) { storageWriteRes = it }
        expect(storageWriteRes).toEqual(PermissionStatus.GRANTED)

        var camRes: PermissionStatus? = null
        pm.requestPermission(PermissionId("camera")) { camRes = it }
        expect(camRes).toBeNotNull()
        pm.dispose()

        // 2. AndroidNetworkMonitorImpl state flip -> listener notified
        val netMon = AndroidNetworkMonitorImpl(context)
        val netChanges = mutableListOf<Boolean>()
        netMon.setOnConnectivityChanged { netChanges.add(it) }
        val onlineField = AndroidNetworkMonitorImpl::class.java.getDeclaredField("onlineState").apply { isAccessible = true }
        val cbField = AndroidNetworkMonitorImpl::class.java.getDeclaredField("networkCallback").apply { isAccessible = true }
        val cb = cbField.get(netMon) as? ConnectivityManager.NetworkCallback
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        val activeNet = cm?.activeNetwork
        val caps = activeNet?.let { cm.getNetworkCapabilities(it) }
        if (cb != null && activeNet != null && caps != null) {
            onlineField.setBoolean(netMon, !netMon.isOnline())
            cb.onAvailable(activeNet)
            onlineField.setBoolean(netMon, !netMon.isOnline())
            cb.onCapabilitiesChanged(activeNet, caps)
            onlineField.setBoolean(netMon, !netMon.isOnline())
            cb.onLost(activeNet)
            AndroidHostTestKit.idleMainLooper()
            expect(netChanges.size).toBeGreaterThanOrEqual(1)
        }
        netMon.dispose()

        // 3. AndroidResourceResolverImpl against android framework resources
        val androidPkgCtx = object : ContextWrapper(context) {
            override fun getPackageName(): String = "android"
        }
        val resolver = AndroidResourceResolverImpl(androidPkgCtx)
        expect(resolver.resolveString(ResourceID(0, ResourceType.STRING, "ok", "ok"))).toBeNotNull()
        expect(resolver.resolveColor(ResourceID(0, ResourceType.COLOR, "black", "black"))).toBeNotNull()
        expect(resolver.resolveDimenPx(ResourceID(0, ResourceType.DIMEN, "app_icon_size", "app_icon_size"))).toBeNotNull()
        expect(resolver.resolveUrl(ResourceID(0, ResourceType.DRAWABLE, "ic_menu_help", "ic_menu_help")).startsWith("android.resource://")).toBe(true)

        // 4. AndroidPreferenceStoreImpl external clear / remove / invalid base64 / BinaryValue.Null / bg clear
        val prefAppName = "wave5_prefs_test_${System.nanoTime()}"
        val cleanPrefName = AndroidPreferenceStoreImpl.sanitizePrefsName(prefAppName)
        val store = AndroidPreferenceStoreImpl(prefAppName, context)
        val observed = mutableListOf<Pair<String?, Any?>>()
        store.addChangeListener(PreferenceChangeListener { _, k, v -> observed.add(k to v) })
        store.writeValue("nkey", BinaryValue.Null)
        store.writeValue("skey", BinaryValue.ofString("v1"))
        val rawPrefs = context.getSharedPreferences(cleanPrefName, Context.MODE_PRIVATE)
        val metaPrefs = context.getSharedPreferences("${cleanPrefName}_genericui_kinds", Context.MODE_PRIVATE)
        metaPrefs.edit().putString("bad_b64", "B").commit()
        rawPrefs.edit().putString("bad_b64", "!!!not_base64!!!").commit()
        val bad = store.readValue("bad_b64")
        expect(bad).toBeNotNull()
        rawPrefs.edit().remove("skey").commit()
        rawPrefs.edit().clear().commit()
        val bgLatch = CountDownLatch(1)
        Thread {
            store.writeValue("bgk", BinaryValue.ofString("bgv"))
            store.clear()
            bgLatch.countDown()
        }.start()
        expect(bgLatch.await(2, TimeUnit.SECONDS)).toBe(true)
        store.dispose()

        // 5. AndroidExtensionRuntimeBridge throwing observer + service compat helpers
        val throwingObserver = object : AndroidActivityLifecycleObserver {
            override fun onApplicationCreate(application: android.app.Application) { error("boom") }
            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) { error("boom") }
            override fun onActivityStarted(activity: Activity) { error("boom") }
            override fun onActivityResumed(activity: Activity) { error("boom") }
            override fun onActivityPaused(activity: Activity) { error("boom") }
            override fun onActivityStopped(activity: Activity) { error("boom") }
            override fun onActivityDestroyed(activity: Activity) { error("boom") }
            override fun onActivityNewIntent(activity: Activity, intent: Intent) { error("boom") }
            override fun onActivityResult(activity: Activity, requestCode: Int, resultCode: Int, data: Intent?) { error("boom") }
            override fun onPictureInPictureModeChanged(activity: Activity, isInPictureInPictureMode: Boolean, newConfig: Configuration?) { error("boom") }
            override fun onMultiWindowModeChanged(activity: Activity, isInMultiWindowMode: Boolean, newConfig: Configuration?) { error("boom") }
            override fun onConfigurationChanged(activity: Activity, newConfig: Configuration) { error("boom") }
        }
        AndroidExtensionRuntimeBridge.registerActivityLifecycleObserver(throwingObserver)
        val act = object : Activity() {}
        val cfg = Configuration(context.resources.configuration)
        AndroidExtensionRuntimeBridge.notifyApplicationCreate(AndroidHostTestKit.application())
        AndroidExtensionRuntimeBridge.notifyActivityCreated(act, null)
        AndroidExtensionRuntimeBridge.notifyActivityStarted(act)
        AndroidExtensionRuntimeBridge.notifyActivityResumed(act)
        AndroidExtensionRuntimeBridge.notifyActivityPaused(act)
        AndroidExtensionRuntimeBridge.notifyActivityStopped(act)
        AndroidExtensionRuntimeBridge.notifyActivityDestroyed(act)
        AndroidExtensionRuntimeBridge.notifyActivityNewIntent(act, Intent("ACTION_W5"))
        AndroidExtensionRuntimeBridge.notifyActivityResult(act, 1, Activity.RESULT_OK, null)
        AndroidExtensionRuntimeBridge.notifyPictureInPictureModeChanged(act, false, cfg)
        AndroidExtensionRuntimeBridge.notifyMultiWindowModeChanged(act, false, cfg)
        AndroidExtensionRuntimeBridge.notifyConfigurationChanged(act, cfg)

        AndroidExtensionRuntimeBridge.cancelNotification(context, 7001)
        val svcIntent = Intent(context, GenericUiAndroidService::class.java)
        AndroidExtensionRuntimeBridge.startServiceCompat(context, svcIntent)
        AndroidExtensionRuntimeBridge.startForegroundServiceCompat(context, svcIntent)
        val conn = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName?, service: IBinder?) {}
            override fun onServiceDisconnected(name: ComponentName?) {}
        }
        AndroidExtensionRuntimeBridge.bindServiceCompat(context, svcIntent, conn, Context.BIND_AUTO_CREATE)
        AndroidExtensionRuntimeBridge.unbindServiceSafe(context, conn)
    }
}
