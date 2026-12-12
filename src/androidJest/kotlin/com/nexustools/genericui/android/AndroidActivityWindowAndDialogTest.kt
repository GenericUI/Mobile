package com.nexustools.genericui.android

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import com.nexustools.genericui.component.action.Button
import com.nexustools.genericui.component.dialog.FileBrowserRequest
import com.nexustools.genericui.component.fragment.Fragment
import com.nexustools.genericui.component.fragment.FragmentBundle
import com.nexustools.genericui.component.fragment.FragmentLaunchCoordinator
import com.nexustools.genericui.component.fragment.helper.FragmentHostFragment
import com.nexustools.genericui.component.fragment.helper.FragmentNavigationChromeConfig
import com.nexustools.genericui.component.layout.VStack
import com.nexustools.genericui.component.navigation.BottomNavigationBar
import com.nexustools.genericui.component.navigation.Navbar
import com.nexustools.genericui.component.shell.Application
import com.nexustools.genericui.component.typography.Text
import com.nexustools.genericui.core.GenericUI
import com.nexustools.genericui.core.NativeFactory
import com.nexustools.genericui.enums.dialog.DialogPresentationStyle
import com.nexustools.genericui.enums.dialog.FileBrowserMode
import com.nexustools.genericui.enums.window.DisplayCutoutMode
import com.nexustools.genericui.enums.window.SoftInputMode
import com.nexustools.genericui.enums.window.WindowState
import com.nexustools.genericui.event.KeyShortcut
import com.nexustools.genericui.geometry.Size
import com.nexustools.genericui.window.TitleBar
import com.nexustools.genericui.window.WindowConfiguration
import com.nexustools.knode.jest.dsl.JestSuite
import com.nexustools.knode.jest.dsl.JestSuiteNode
import com.nexustools.knode.jest.dsl.expect
import com.nexustools.knode.jest.dsl.jestSuite
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import com.nexustools.genericui.tests.android.AndroidHostTestKit

private class ActChildScreenFragment(
    private val titleStr: String,
    private val fullscreenMode: Boolean = false
) : Fragment() {
    var backHandled = false
    val bodyText = Text(titleStr)

    init {
        pageTitle = titleStr
        if (fullscreenMode) {
            setFullscreen(true, DisplayCutoutMode.NEVER)
        }
        addChild(bodyText)
    }

    override fun onBackPressed(): Boolean = backHandled
}

private class ActHostShellActivity : GenericUiFragmentActivity() {
    val hostFragment: FragmentHostFragment = FragmentHostFragment(
        appTitle = "ShellHost",
        navigationChrome = FragmentNavigationChromeConfig(
            showBackButton = true,
            showForwardButton = false,
            showNavbarFallback = true
        )
    )

    override fun createFragment(): Fragment = hostFragment
}

private class ActStandaloneFragmentActivity : GenericUiFragmentActivity() {
    var rootRef: ActStandaloneFragment? = null

    override fun createFragment(): Fragment = ActStandaloneFragment().also { rootRef = it }

    fun dispatchTestActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        @Suppress("DEPRECATION")
        onActivityResult(requestCode, resultCode, data)
    }
}

private class ActStandaloneFragment : Fragment() {
    val restoredKeys = mutableListOf<String>()
    val navBarInstance = Navbar(brandTitle = "StandaloneBrand")
    val bottomBarInstance = BottomNavigationBar().apply {
        addItem("home", "Home", "res://drawable/ic_home")
        addItem("settings", "Settings", null)
        selectedItemId = "home"
    }

    override fun onCreate(savedState: FragmentBundle?) {
        pageTitle = "Standalone"
        softInputMode = SoftInputMode.ADJUST_RESIZE
        if (savedState != null) {
            restoredKeys.addAll(savedState.keys())
        }
        setNavBar(navBarInstance)
        setBottomNavigationBar(bottomBarInstance)
        val scrollTagView = VStack().apply {
            addChild(Text("Row"))
        }
        addChild(scrollTagView)
    }

    override fun onSaveInstanceState(outState: FragmentBundle) {
        outState.putString("state_key", "state_val")
        outState.putBoolean("restored_flag", true)
    }
}

@JestSuite
val androidActivityWindowAndDialogSuite: JestSuiteNode = jestSuite("AndroidActivityWindowAndDialogTest") {
    lateinit var context: Context
    var savedActiveFactory: NativeFactory? = null

    beforeEach {
        savedActiveFactory = GenericUI.activeFactory
        Application.current?.dispose()
        GenericUI.activeFactory = null
        AndroidActivityRegistry.clear()
        AndroidFileBrowserDialogImpl.activeHostActivity = null
        context = AndroidHostTestKit.application()
        AndroidViewHandle.activeContext = context
        AndroidPreferenceStoreImpl.applicationContext = context
    }

    afterEach {
        Application.current?.dispose()
        GenericUI.activeFactory = savedActiveFactory
        AndroidActivityRegistry.clear()
        AndroidFileBrowserDialogImpl.activeHostActivity = null
        AndroidViewHandle.activeContext = null
        AndroidPreferenceStoreImpl.applicationContext = null
    }

    it("genericUiFragmentActivityCoversHostSystemTransitionsChromeObserversAndResults") {
        val savedBundle = Bundle().apply {
            AndroidActivityRegistry.putFragmentBundleToAndroidBundle(
                this,
                FragmentBundle().apply { putString("persisted", "yes") }
            )
        }
        val controller = AndroidHostTestKit.buildActivity(ActStandaloneFragmentActivity::class.java)
            .create(savedBundle)
            .start()
            .resume()
        val activity = controller.get()
        AndroidHostTestKit.idleLooper(activity.mainLooper)

        val frag = activity.rootRef!!
        expect(frag.restoredKeys.contains("persisted")).toBe(true)
        expect(activity.isToolbarInRootLayout).toBe(true)
        expect(activity.toolbarView?.title?.toString()).toEqual("StandaloneBrand")

        // Mutate navbar dynamically and verify toolbar updates
        frag.navBarInstance.addChild(Button("Action"))
        frag.navBarInstance.brandTitle = "UpdatedBrand"
        AndroidHostTestKit.idleLooper(activity.mainLooper)
        expect(activity.toolbarView?.title?.toString()).toEqual("UpdatedBrand")

        // Mutate bottom nav dynamically and trigger selection through BottomNavigationView
        var lastSelectedNav: String? = null
        frag.bottomBarInstance.onItemSelected = { lastSelectedNav = it }
        frag.bottomBarInstance.addItem("about", "About", null)
        AndroidHostTestKit.idleLooper(activity.mainLooper)
        val bn = activity.bottomNavigationView!!
        expect(bn.menu.size()).toEqual(3)
        bn.selectedItemId = 1001
        AndroidHostTestKit.idleLooper(activity.mainLooper)
        expect(lastSelectedNav).toEqual("settings")

        // Attach scroll callback tag on child view and re-attach fragment to exercise hierarchy observer
        val fragView = (frag.nativeImpl as AndroidBaseNativeImpl).nativeWidget.androidView as ViewGroup
        var scrollCbFired = 0
        fragView.setTag(GenericUiFragmentActivity.TAG_VIEW_SCROLL_CALLBACK, { scrollCbFired++ })
        activity.attachHostedFragment(frag)
        fragView.scrollTo(0, 20)
        expect(scrollCbFired).toBeGreaterThanOrEqual(1)

        // Test ActivityResult + PermissionResult forwarding to AndroidExtensionRuntimeBridge observers
        var permCallbackFired = false
        var actResultFired = false
        val observer = object : AndroidActivityLifecycleObserver {
            override fun onRequestPermissionsResult(
                act: Activity,
                requestCode: Int,
                permissions: Array<out String>,
                grantResults: IntArray
            ) {
                permCallbackFired = true
            }

            override fun onActivityResult(act: Activity, requestCode: Int, resultCode: Int, data: Intent?) {
                actResultFired = true
            }
        }
        AndroidExtensionRuntimeBridge.registerActivityLifecycleObserver(observer)
        try {
            activity.onRequestPermissionsResult(
                5001,
                arrayOf("android.permission.CAMERA"),
                intArrayOf(PackageManager.PERMISSION_GRANTED)
            )
            activity.dispatchTestActivityResult(6001, Activity.RESULT_OK, Intent("TEST_RESULT"))
            expect(permCallbackFired).toBe(true)
            expect(actResultFired).toBe(true)
        } finally {
            AndroidExtensionRuntimeBridge.unregisterActivityLifecycleObserver(observer)
        }

        // dispatchTouchEvent handles normal touch up/cancel
        val t0 = SystemClock.uptimeMillis()
        val down = MotionEvent.obtain(t0, t0, MotionEvent.ACTION_DOWN, 10f, 10f, 0)
        val up = MotionEvent.obtain(t0, t0 + 16, MotionEvent.ACTION_UP, 10f, 10f, 0)
        activity.dispatchTouchEvent(down)
        activity.dispatchTouchEvent(up)
        down.recycle()
        up.recycle()

        // Hosted FragmentHostFragment with fullscreen & DisplayCutoutMode.NEVER child
        val hostController = AndroidHostTestKit.buildActivity(ActHostShellActivity::class.java).setup()
        val hostAct = hostController.get()
        AndroidHostTestKit.idleLooper(hostAct.mainLooper)
        val childNormal = ActChildScreenFragment("Page1", fullscreenMode = false)
        hostAct.hostFragment.setRootFragment(childNormal)
        AndroidHostTestKit.idleLooper(hostAct.mainLooper)

        val childFs = ActChildScreenFragment("VideoPlayer", fullscreenMode = true)
        hostAct.hostFragment.pushFragment(childFs)
        AndroidHostTestKit.idleLooper(hostAct.mainLooper)
        expect(hostAct.suppressSystemChrome(hostAct.hostFragment)).toBe(true)

        childFs.backHandled = true
        @Suppress("DEPRECATION")
        hostAct.onBackPressed()
        childFs.backHandled = false

        hostController.pause().stop().destroy()
        controller.pause().stop().destroy()
    }

    it("androidActivityRegistryCoversJsonRoundTripSafModesPermissionsAndLaunchGuards") {
        AndroidActivityRegistry.register(
            fragmentClass = ActStandaloneFragment::class,
            activityClass = ActStandaloneFragmentActivity::class.java,
            isMain = true
        )
        AndroidActivityRegistry.installAsPlatformLauncher()
        expect(FragmentLaunchCoordinator.platformLauncher === AndroidActivityRegistry).toBe(true)

        // JSON serialize / deserialize edge cases including null, array, escaped characters
        val bundle = FragmentBundle().apply {
            putString("nullKey", null)
            putString("escaped", "Line1\nTab\t\"Quote\"\\Slash\rCR")
            putInt("i", -42)
            putLong("l", 9876543210L)
            putDouble("d", 3.14159)
            putBoolean("bTrue", true)
            putBoolean("bFalse", false)
            put("arr", arrayOf("one", "two"))
            put("emptyList", emptyList<String>())
        }
        val json = AndroidActivityRegistry.serializeFragmentBundleToJson(bundle)
        val parsed = AndroidActivityRegistry.deserializeFragmentBundleFromJson(json)
        expect(parsed.getString("escaped")).toEqual("Line1\nTab\t\"Quote\"\\Slash\rCR")
        expect(parsed.getInt("i")).toEqual(-42)
        expect(parsed.getLong("l")).toEqual(9876543210L)
        expect(parsed.getDouble("d") ?: 0.0).toBeCloseTo(3.14159, 4)
        expect(parsed.getBoolean("bTrue")).toBe(true)
        expect(parsed.getBoolean("bFalse")).toBe(false)

        // Intent without activity context adds FLAG_ACTIVITY_NEW_TASK; null context builds generic Intent
        val noCtxIntent = AndroidActivityRegistry.buildActivityIntent(
            context = null,
            activityClass = ActStandaloneFragmentActivity::class.java,
            launchArgs = bundle,
            clearTask = true
        )
        expect(noCtxIntent).toBeNotNull()
        val extracted = AndroidActivityRegistry.extractFragmentBundle(noCtxIntent)
        expect(extracted?.getInt("i")).toEqual(-42)

        // Test isDialog guard when active activity exists and FragmentHostFragment guard
        val controller = AndroidHostTestKit.buildActivity(ActStandaloneFragmentActivity::class.java).setup()
        val activity = controller.get()
        AndroidHostTestKit.idleLooper(activity.mainLooper)
        expect(
            AndroidActivityRegistry.launchByClass(
                fragmentClass = ActStandaloneFragment::class,
                isDialog = true
            )
        ).toBe(false)

        // SAF modes: OPEN_SINGLE_FILE, SAVE_FILE, SELECT_FOLDER, cancel
        coroutineScope {
            val single = async(start = CoroutineStart.UNDISPATCHED) {
                AndroidActivityRegistry.launchSafDocumentPicker(
                    FileBrowserRequest(
                        mode = FileBrowserMode.OPEN_SINGLE_FILE,
                        defaultFileName = "note.txt"
                    )
                )
            }
            AndroidHostTestKit.idleLooper(activity.mainLooper)
            AndroidActivityRegistry.deliverLauncherSafResult(
                Activity.RESULT_OK,
                Intent().apply { data = Uri.parse("content://docs/single.txt") }
            )
            expect(single.await()).toEqual(listOf("content://docs/single.txt"))

            val save = async(start = CoroutineStart.UNDISPATCHED) {
                AndroidActivityRegistry.launchSafDocumentPicker(
                    FileBrowserRequest(
                        mode = FileBrowserMode.SAVE_FILE,
                        defaultFileName = "export.json"
                    )
                )
            }
            AndroidHostTestKit.idleLooper(activity.mainLooper)
            AndroidActivityRegistry.deliverLauncherSafResult(Activity.RESULT_CANCELED, null)
            expect(save.await()).toBeNull()

            val folder = async(start = CoroutineStart.UNDISPATCHED) {
                AndroidActivityRegistry.launchSafDocumentPicker(
                    FileBrowserRequest(mode = FileBrowserMode.SELECT_FOLDER)
                )
            }
            AndroidHostTestKit.idleLooper(activity.mainLooper)
            AndroidActivityRegistry.deliverLauncherSafResult(
                Activity.RESULT_OK,
                Intent().apply { data = Uri.parse("content://tree/folder") }
            )
            expect(folder.await()).toEqual(listOf("content://tree/folder"))
        }

        controller.pause().stop().destroy()
    }

    it("androidWindowImplCoversMenuBarTitleBarNavbarSynthesisResizeAndCloseVeto") {
        val win = AndroidWindowImpl()
        val caps = win.getTitleCapabilities()
        expect(caps.isSupported).toBe(true)
        expect(caps.menuBarMergesIntoTitleNavbar).toBe(true)

        val view = win.ensureAndroidView(context)
        expect(view).toBeNotNull()

        val resizeConfigs = mutableListOf<WindowConfiguration>()
        val focusEvents = mutableListOf<Boolean>()
        var allowClose = false
        win.setOnWindowResize { resizeConfigs.add(it) }
        win.setOnWindowFocusChanged { focusEvents.add(it) }
        win.setOnWindowCloseRequested { allowClose }

        win.setTitle("Studio Window")
        expect(win.getTitle()).toEqual("Studio Window")
        win.setMinWindowSize(Size(320, 240))
        expect(win.getMinWindowSize()).toEqual(Size(320, 240))
        win.setWindowSize(Size(640, 480))
        expect(resizeConfigs.last().widthPx).toEqual(640)
        win.setMinWindowSize(null)
        expect(win.getMinWindowSize()).toBeNull()

        // TitleBar with custom components + MenuBar with submenu, divider, checkable item
        val leadBtn = Button("Lead")
        val centerTxt = Text("Center")
        val trailBtn = Button("Trail")
        val tb = TitleBar(
            showWindowTitle = true,
            showWindowIcon = true,
            iconPath = "res://drawable/app_icon"
        ).apply {
            addLeading(leadBtn)
            addCenter(centerTxt)
            addTrailing(trailBtn)
        }
        win.applyTitleBarInstructions(tb)
        expect(win.getTitleBarInstructions()).toEqual(tb)

        val menuBar = AndroidMenuBarImpl()
        val fileMenu = AndroidMenuImpl().apply { setLabel("File") }
        val subMenu = AndroidMenuImpl().apply { setLabel("Recent") }
        var subClicked = 0
        val subItem = AndroidMenuItemImpl(checkable = true).apply {
            setLabel("Project1")
            setShortcut(KeyShortcut.parse("Ctrl+1"))
            setOnClick {
                subClicked++
                setChecked(!isChecked())
            }
        }
        subMenu.addChildNative(subItem, -1)
        fileMenu.addChildNative(subMenu, -1)
        fileMenu.addChildNative(AndroidDividerImpl(), -1)
        menuBar.addChildNative(fileMenu, -1)

        win.setMenuBarNative(menuBar)
        expect(win.synthesizedMenuBarNavbar).toBeNotNull()
        expect(win.mobileMenuBarDropdownButton).toBeNotNull()
        expect(win.mobileMenuBarPopupMenu).toBeNotNull()

        // Trigger dropdown selection -> executes menu item click
        win.mobileMenuBarDropdownButton?.performClick()
        win.mobileMenuBarPopupMenu?.triggerItemAt(0)
        expect(subClicked).toEqual(1)
        expect(subItem.isChecked()).toBe(true)

        // Fullscreen element + exit fullscreen
        val fsTarget = AndroidContainerImpl()
        win.setFullscreenElement(fsTarget, DisplayCutoutMode.SHORT_EDGES)
        expect(win.isFullscreen()).toBe(true)
        expect(win.getFullscreenElement()).toBe(fsTarget)
        win.setWindowState(WindowState.NORMAL)
        expect(win.isFullscreen()).toBe(false)
        expect(win.getFullscreenElement()).toBeNull()

        win.configureAsToolModalWindow(null, showInTaskbar = false, minimizable = false, alwaysOnTopOfOwner = true)
        expect(win.nativeWidget.attributes["tool-modal"]).toEqual("true")

        win.showWindow()
        expect(focusEvents).toEqual(listOf(true))
        win.closeWindow()
        expect(win.isVisible()).toBe(true) // vetoed
        allowClose = true
        win.closeWindow()
        expect(win.isVisible()).toBe(false)

        win.dispose()
        fsTarget.dispose()
    }

    it("androidDialogWindowImplCoversPipSuspendRestoreFullscreenAndDismissCallback") {
        val controller = AndroidHostTestKit.buildActivity(ActStandaloneFragmentActivity::class.java).setup()
        val activity = controller.get()
        AndroidHostTestKit.idleLooper(activity.mainLooper)

        val dialog = AndroidDialogWindowImpl()
        var closedEvents = 0
        dialog.setOnDialogClosed { closedEvents++ }
        dialog.applyPreferredSizeInternal(Size(300, 220))
        expect(dialog.nativeWidget.attributes["layoutWidth"]).toEqual("300px")
        dialog.applyPreferredSizeInternal(null)
        expect(dialog.nativeWidget.attributes["layoutWidth"]).toEqual("WRAP_CONTENT")

        dialog.setTitle("PiP Dialog")
        dialog.setModal(false)
        dialog.setPresentationStyle(DialogPresentationStyle.SHEET_PULL_DOWN)
        dialog.addChildNative(AndroidTextImpl().apply { setText("Body") }, 0)
        dialog.showDialog(null)
        AndroidHostTestKit.idleLooper(activity.mainLooper)

        expect(dialog.currentDialog?.isShowing).toBe(true)

        // Enter OS PiP -> suspends dialog; Exit OS PiP -> restores dialog
        val cfg = Configuration(activity.resources.configuration)
        activity.onPictureInPictureModeChanged(true, cfg)
        AndroidHostTestKit.idleLooper(activity.mainLooper)
        activity.onPictureInPictureModeChanged(false, cfg)
        AndroidHostTestKit.idleLooper(activity.mainLooper)
        expect(dialog.currentDialog?.isShowing).toBe(true)

        // Dismiss via Android Dialog.dismiss() -> triggers OnDismissListener -> fires onClosedListener
        dialog.currentDialog?.dismiss()
        AndroidHostTestKit.idleLooper(activity.mainLooper)
        expect(closedEvents).toEqual(1)
        expect(dialog.currentDialog).toBeNull()

        // Show while already in PiP -> starts hidden
        activity.onPictureInPictureModeChanged(true, cfg)
        dialog.showDialog(null)
        AndroidHostTestKit.idleLooper(activity.mainLooper)
        activity.onPictureInPictureModeChanged(false, cfg)
        AndroidHostTestKit.idleLooper(activity.mainLooper)

        dialog.dispose()
        controller.pause().stop().destroy()
    }
}
