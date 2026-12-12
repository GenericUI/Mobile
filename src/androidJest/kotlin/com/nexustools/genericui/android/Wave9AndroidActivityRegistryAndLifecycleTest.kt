package com.nexustools.genericui.android

import android.app.Activity
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.os.Bundle
import android.os.IBinder
import android.os.Looper
import android.util.Base64
import com.nexustools.genericui.animation.Animator
import com.nexustools.genericui.component.fragment.Fragment
import com.nexustools.genericui.component.fragment.FragmentBundle
import com.nexustools.genericui.component.fragment.helper.FragmentHostFragment
import com.nexustools.genericui.component.navigation.BottomNavigationBar
import com.nexustools.genericui.component.navigation.Navbar
import com.nexustools.genericui.component.shell.Application
import com.nexustools.genericui.core.GenericUI
import com.nexustools.genericui.core.NativeFactory
import com.nexustools.genericui.enums.system.PermissionStatus
import com.nexustools.genericui.enums.ui.ThemeMode
import com.nexustools.genericui.enums.window.SoftInputMode
import com.nexustools.genericui.event.PointerDragManager
import com.nexustools.genericui.event.PopupMouseCaptureManager
import com.nexustools.genericui.permission.PermissionId
import com.nexustools.genericui.threading.GenericUiThreading
import com.nexustools.genericui.window.WindowPresentationMode
import com.nexustools.knode.jest.dsl.JestSuite
import com.nexustools.knode.jest.dsl.JestSuiteNode
import com.nexustools.knode.jest.dsl.expect
import com.nexustools.knode.jest.dsl.jestSuite
import com.nexustools.genericui.tests.android.AndroidHostTestKit

private class Wave9PlainFragment : Fragment() {
    var backPressHandled = false
    override fun onCreate(savedState: FragmentBundle?) {
        super.onCreate(savedState)
        pageTitle = "Wave9Plain"
    }
    override fun onBackPressed(): Boolean = backPressHandled
}

private class Wave9UnmappedFragment : Fragment()

private class Wave9MainHostActivity : GenericUiFragmentActivity() {
    override fun createFragment() = Wave9PlainFragment()
}

private class Wave9ThrowingServiceContext(base: Context) : ContextWrapper(base) {
    override fun startService(service: Intent?): ComponentName? {
        throw SecurityException("blocked startService")
    }
    override fun startForegroundService(service: Intent?): ComponentName? {
        throw SecurityException("blocked startForegroundService")
    }
    override fun bindService(service: Intent, conn: ServiceConnection, flags: Int): Boolean {
        throw SecurityException("blocked bindService")
    }
    override fun unbindService(conn: ServiceConnection) {
        throw IllegalArgumentException("not registered")
    }
    override fun getSystemService(name: String): Any? {
        if (name == Context.NOTIFICATION_SERVICE) {
            return null
        }
        return super.getSystemService(name)
    }
}

@JestSuite
val wave9AndroidActivityRegistryAndLifecycleSuite: JestSuiteNode = jestSuite("Wave9AndroidActivityRegistryAndLifecycleTest") {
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
        GenericUiThreading.customDispatcherOverride = null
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

    it("androidActivityLifecycleObserverDefaultImplsAndExtensionBridgeCoverAllCallbacks") {
        // Register an empty observer so ALL 13 default methods in AndroidActivityLifecycleObserver execute
        val defaultObserver = object : AndroidActivityLifecycleObserver {}
        AndroidExtensionRuntimeBridge.registerActivityLifecycleObserver(defaultObserver)

        // Resolve applicationContext across fallback tiers
        AndroidViewHandle.activeContext = context
        expect(AndroidExtensionRuntimeBridge.resolveApplicationContext()).toBeNotNull()
        AndroidViewHandle.activeContext = null
        AndroidPreferenceStoreImpl.applicationContext = context
        expect(AndroidExtensionRuntimeBridge.resolveApplicationContext()).toBeNotNull()
        AndroidViewHandle.activeContext = context

        val app = AndroidHostTestKit.application()
        val controller = AndroidHostTestKit.buildActivity(Wave9MainHostActivity::class.java).setup()
        try {
            val act = controller.get()
            val cfg = Configuration(act.resources.configuration)
            val intent = Intent(act, Wave9MainHostActivity::class.java)
            val bundle = Bundle()

            AndroidExtensionRuntimeBridge.notifyApplicationCreate(app)
            AndroidExtensionRuntimeBridge.notifyActivityCreated(act, bundle)
            AndroidExtensionRuntimeBridge.notifyActivityStarted(act)
            AndroidExtensionRuntimeBridge.notifyActivityResumed(act)
            AndroidExtensionRuntimeBridge.notifyActivityPaused(act)
            AndroidExtensionRuntimeBridge.notifyActivityStopped(act)
            AndroidExtensionRuntimeBridge.notifyActivityNewIntent(act, intent)
            AndroidExtensionRuntimeBridge.notifyActivityResult(act, 10, Activity.RESULT_OK, intent)
            AndroidExtensionRuntimeBridge.notifyRequestPermissionsResult(
                act, 11, arrayOf("android.permission.CAMERA"), intArrayOf(PackageManager.PERMISSION_GRANTED)
            )
            AndroidExtensionRuntimeBridge.notifyPictureInPictureModeChanged(act, true, cfg)
            AndroidExtensionRuntimeBridge.notifyMultiWindowModeChanged(act, true, cfg)
            AndroidExtensionRuntimeBridge.notifyConfigurationChanged(act, cfg)
            AndroidExtensionRuntimeBridge.notifyActivityDestroyed(act)

            // Notification & service helpers (success + catch paths)
            AndroidExtensionRuntimeBridge.ensureNotificationChannel(
                context = act,
                channelId = "wave9_chan",
                channelName = "Wave9 Channel",
                description = "Wave9 desc"
            )
            val notif = AndroidExtensionRuntimeBridge.buildForegroundNotification(
                context = act,
                channelId = "wave9_chan",
                title = "Wave9",
                text = "Running",
                smallIconResId = android.R.drawable.ic_dialog_info
            )
            AndroidExtensionRuntimeBridge.notifyOngoing(act, 991, notif)
            AndroidExtensionRuntimeBridge.cancelNotification(act, 991)

            val throwingCtx = Wave9ThrowingServiceContext(act)
            val svcIntent = Intent(act, GenericUiAndroidService::class.java)
            val dummyConn = object : ServiceConnection {
                override fun onServiceConnected(name: ComponentName?, service: IBinder?) {}
                override fun onServiceDisconnected(name: ComponentName?) {}
            }
            expect(AndroidExtensionRuntimeBridge.startServiceCompat(throwingCtx, svcIntent)).toBeNull()
            expect(AndroidExtensionRuntimeBridge.startForegroundServiceCompat(throwingCtx, svcIntent)).toBeNull()
            expect(AndroidExtensionRuntimeBridge.bindServiceCompat(throwingCtx, svcIntent, dummyConn)).toBe(false)
            AndroidExtensionRuntimeBridge.unbindServiceSafe(throwingCtx, dummyConn)

            val service = object : GenericUiAndroidService() {}
            expect(AndroidExtensionRuntimeBridge.promoteToForegroundService(service, 992, notif)).toBe(true)
        } finally {
            controller.pause().stop().destroy()
        }
    }

    it("androidActivityRegistryCoversIntentBundlesSuffixFallbackDialogGateAndGetters") {
        AndroidActivityRegistry.register(Wave9PlainFragment::class, Wave9MainHostActivity::class.java)
        // Also verify direct class fallback when fragmentIdActivityMap lacks entry
        val idMapField = AndroidActivityRegistry::class.java
            .getDeclaredField("fragmentIdActivityMap")
            .apply { isAccessible = true }
        @Suppress("UNCHECKED_CAST")
        val idMap = idMapField.get(AndroidActivityRegistry) as MutableMap<String, Class<*>>
        idMap.clear()
        expect(AndroidActivityRegistry.resolveByFragmentId("Wave9PlainFragment")).toEqual(Wave9MainHostActivity::class.java)

        // isDialog = true with unmapped fragment returns false when no active activity
        expect(AndroidActivityRegistry.launchByClass(Wave9UnmappedFragment::class, isDialog = true)).toBe(false)

        // Put typed + list + array entries into Android Bundle and extract via Intent without JSON
        val sourceBundle = FragmentBundle().apply {
            putString("strKey", "hello")
            putInt("intKey", 42)
            putLong("longKey", 123456L)
            putDouble("dblKey", 3.5)
            putBoolean("boolKey", true)
            put("listKey", listOf("a", "b"))
            put("arrKey", arrayOf("c", "d"))
            put("customKey", StringBuilder("sb"))
        }
        val outBundle = Bundle()
        AndroidActivityRegistry.putFragmentBundleToAndroidBundle(outBundle, sourceBundle)
        val parsedFromBundle = AndroidActivityRegistry.bundleToFragmentBundle(outBundle)
        expect(parsedFromBundle.getString("strKey")).toEqual("hello")
        expect(parsedFromBundle.getInt("intKey")).toEqual(42)

        // Extract from Intent with raw typed extras (no JSON)
        val pfx = AndroidActivityRegistry.EXTRA_KEY_PREFIX
        val rawIntent = Intent().apply {
            putExtra("${pfx}rawStr", "val")
            putExtra("${pfx}rawInt", 7)
            putExtra("${pfx}rawLong", 9L)
            putExtra("${pfx}rawDbl", 1.25)
            putExtra("${pfx}rawBool", false)
            putExtra("${pfx}rawArr", arrayOf("x", "y"))
            putStringArrayListExtra("${pfx}rawList", arrayListOf("m", "n"))
        }
        val fromRaw = AndroidActivityRegistry.extractFragmentBundle(rawIntent)
        expect(fromRaw?.getString("rawStr")).toEqual("val")
        expect(fromRaw?.getInt("rawInt")).toEqual(7)
        expect(fromRaw?.getLong("rawLong")).toEqual(9L)
        expect(fromRaw?.getDouble("rawDbl")).toEqual(1.25)
        expect(fromRaw?.getBoolean("rawBool")).toEqual(false)

        // Null context buildActivityIntent + launchInstance + inspection properties
        val nullCtxIntent = AndroidActivityRegistry.buildActivityIntent(
            context = null,
            activityClass = Wave9MainHostActivity::class.java,
            launchArgs = sourceBundle
        )
        expect(nullCtxIntent).toBeNotNull()

        val instance = Wave9PlainFragment().apply { arguments = sourceBundle }
        expect(AndroidActivityRegistry.launchInstance(instance)).toBe(true)
        expect(AndroidActivityRegistry.lastLaunchedIntent).toBeNotNull()
        expect(AndroidActivityRegistry.lastLaunchedFragmentClass).toEqual(Wave9PlainFragment::class)
        expect(AndroidActivityRegistry.lastLaunchedArgs).toBeNotNull()
        expect(AndroidActivityRegistry.lastLaunchedClearTask).toBe(false)
        expect(AndroidActivityRegistry.lastLaunchedIsDialog).toBe(false)

        // Null intent falls back to pendingLaunchBundle
        val pending = AndroidActivityRegistry.extractFragmentBundle(null)
        expect(pending?.getString("strKey")).toEqual("hello")
        expect(AndroidActivityRegistry.pendingLaunchBundle).toBeNull()
    }

    it("genericUiFragmentActivityCoversColdBootHostFragmentNavbarBottomNavBackAndPermissions") {
        // Initialize with GenericUI.activeFactory == null to hit factory init inside onCreate
        GenericUI.activeFactory = null
        val app = AndroidHostTestKit.application()
        AndroidHostTestKit.denyPermissions(app, "android.permission.POST_NOTIFICATIONS")

        val savedBundle = Bundle().apply {
            putString("restoredKey", "restoredVal")
        }
        val controller = AndroidHostTestKit.buildActivity(Wave9MainHostActivity::class.java).create(savedBundle).start().resume()
        try {
            val act = controller.get()
            expect(GenericUI.activeFactory).toBeNotNull()

            // 1) attachHostedFragment() with default params + with merged launchArgs & savedState
            val fDefault = act.attachHostedFragment()
            expect(fDefault).toBeNotNull()

            val launchArgs = FragmentBundle().apply { putString("a", "1") }
            val savedArgs = FragmentBundle().apply { putString("b", "2") }
            val fMerged = Wave9PlainFragment()
            act.attachHostedFragment(fMerged, launchArgs = launchArgs, savedState = savedArgs)
            expect(fMerged.arguments?.getString("a")).toEqual("1")

            // 2) Navbar with empty items -> fallbackTitle, and BottomNavigationBar with valid base64 icon
            val png1x1 = Base64.decode(
                "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+ip1sAAAAASUVORK5CYII=",
                Base64.DEFAULT
            )
            val b64Url = "data:image/png;base64," + Base64.encodeToString(png1x1, Base64.NO_WRAP)
            val navbar = Navbar(brandTitle = "")
            val bottomNav = BottomNavigationBar()
            bottomNav.addItem("home", "Home", b64Url)
            bottomNav.addItem("settings", "Settings", b64Url)
            bottomNav.selectedItemId = "settings"
            fMerged.pageTitle = "MergedTitle"
            fMerged.setNavBar(navbar)
            fMerged.setBottomNavigationBar(bottomNav)
            act.syncFragmentChrome(fMerged)
            AndroidHostTestKit.idleMainLooper()
            expect(act.toolbarView?.title?.toString()).toEqual("MergedTitle")
            expect(act.bottomNavigationView?.selectedItemId).toEqual(1001)

            // Mutate navbar/bottomNav to exercise onNavbarChanged / onBarChanged callbacks
            navbar.brandTitle = "UpdatedBrand"
            bottomNav.selectedItemId = "home"
            AndroidHostTestKit.idleMainLooper()

            // 3) FragmentHostFragment hosting child + active fragment change
            val hostFrag = FragmentHostFragment("Wave9Host")
            val childA = Wave9PlainFragment().apply { softInputMode = SoftInputMode.ADJUST_RESIZE }
            val childB = Wave9PlainFragment().apply { softInputMode = SoftInputMode.ADJUST_PAN }
            act.attachHostedFragment(hostFrag)
            hostFrag.setFragment(childA)
            hostFrag.setFragment(childB)
            AndroidHostTestKit.idleMainLooper()

            // 4) onConfigurationChanged when split threading is disabled & smallestScreenWidthDp differs
            GenericUI.activeFactory = null
            val newCfg = Configuration(act.resources.configuration).apply {
                smallestScreenWidthDp = 720
                uiMode = (uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or Configuration.UI_MODE_NIGHT_YES
            }
            act.onConfigurationChanged(newCfg)

            // 5) onBackPressed delegating to lifecycleBridge when hostedFragment returns false
            childB.backPressHandled = false
            @Suppress("DEPRECATION")
            act.onBackPressed()

            // 6) Fullscreen & softInputMode
            fMerged.presentationMode = WindowPresentationMode.FULLSCREEN
            act.syncFragmentChrome(fMerged)
            act.applySoftInputMode(SoftInputMode.ADJUST_NOTHING)
        } finally {
            controller.pause().stop().destroy()
        }
        expect(AndroidActivityRegistry.resolveActiveActivity()).toBeNull()
    }

    it("androidPermissionManagerImplCoversGrantedEmptyManifestAndFallbackPaths") {
        val controller = AndroidHostTestKit.buildActivity(Wave9MainHostActivity::class.java).setup()
        try {
            val act = controller.get()
            val pm = AndroidPermissionManagerImpl(null)
            // On SDK 35, STORAGE_WRITE maps to emptyList() -> covers lines 100-104
            var storageStatus: PermissionStatus? = null
            pm.requestPermission(PermissionId.STORAGE_WRITE) { storageStatus = it }
            expect(storageStatus).toEqual(PermissionStatus.GRANTED)

            // Request CAMERA, then grant via legacy/launcher callback
            AndroidHostTestKit.denyPermissions(AndroidHostTestKit.application(), android.Manifest.permission.CAMERA)
            var camStatus: PermissionStatus? = null
            pm.requestPermission(PermissionId("camera")) { camStatus = it }
            // Trigger launcher delivery if launcher was used
            AndroidActivityRegistry.deliverLauncherPermissionResult(mapOf(android.Manifest.permission.CAMERA to true))
            if (camStatus == null) {
                act.onRequestPermissionsResult(
                    1000,
                    arrayOf(android.Manifest.permission.CAMERA),
                    intArrayOf(PackageManager.PERMISSION_GRANTED)
                )
            }
            pm.dispose()
        } finally {
            controller.pause().stop().destroy()
        }
    }
}
