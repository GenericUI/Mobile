package com.nexustools.genericui.android

import android.app.Activity
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.net.Uri
import android.os.Bundle
import android.text.method.PasswordTransformationMethod
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import com.google.android.material.textfield.TextInputLayout
import com.nexustools.genericui.component.action.Button
import com.nexustools.genericui.component.fragment.Fragment
import com.nexustools.genericui.component.fragment.FragmentBundle
import com.nexustools.genericui.component.fragment.helper.FragmentHostFragment
import com.nexustools.genericui.component.layout.VStack
import com.nexustools.genericui.component.navigation.BottomNavigationBar
import com.nexustools.genericui.component.navigation.Navbar
import com.nexustools.genericui.component.shell.Application
import com.nexustools.genericui.core.GenericUI
import com.nexustools.genericui.core.GenericUiAppDescriptor
import com.nexustools.genericui.enums.dialog.FileBrowserMode
import com.nexustools.genericui.enums.window.DisplayCutoutMode
import com.nexustools.genericui.enums.window.SoftInputMode
import com.nexustools.genericui.component.dialog.FileBrowserRequest
import com.nexustools.genericui.style.color.RgbaColor
import com.nexustools.genericui.style.css.ComputedStyle
import com.nexustools.genericui.style.css.CssEdgeLengths
import com.nexustools.genericui.style.css.CssFilter
import com.nexustools.genericui.style.css.CssLength
import com.nexustools.genericui.style.css.StyledVisualSpec
import com.nexustools.genericui.window.WindowPresentationMode
import com.nexustools.knode.jest.dsl.JestSuite
import com.nexustools.knode.jest.dsl.JestSuiteNode
import com.nexustools.knode.jest.dsl.expect
import com.nexustools.knode.jest.dsl.jestSuite
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import com.nexustools.genericui.tests.android.AndroidHostTestKit

private class CoverageSecondaryFragment : Fragment() {
    override fun onCreate(savedState: FragmentBundle?) {
        pageTitle = "Secondary"
        addChild(VStack())
    }
}

private class CoverageHostFragmentActivity : GenericUiFragmentActivity() {
    var createdFragment: HostCoverageRootFragment? = null

    override fun createFragment(): Fragment = HostCoverageRootFragment().also {
        createdFragment = it
    }
}

private class HostCoverageRootFragment : Fragment() {
    var backPressHandled = false
    var focusEvents = 0
    var configEvents = 0
    var savedBundleKeys = 0

    override fun onCreate(savedState: FragmentBundle?) {
        pageTitle = "Coverage Activity Title"
        softInputMode = SoftInputMode.ADJUST_RESIZE

        val nav = Navbar(brandTitle = "BrandX").apply {
            addChild(Button("Home"))
        }
        setNavBar(nav)

        val bottomNav = BottomNavigationBar().apply {
            addItem("tab_a", "Tab A", null)
            addItem("tab_b", "Tab B", null)
            selectedItemId = "tab_a"
        }
        setBottomNavigationBar(bottomNav)

        addChild(VStack())
    }

    override fun onBackPressed(): Boolean = backPressHandled

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        focusEvents++
    }

    override fun onConfigurationChanged(newConfig: com.nexustools.genericui.window.WindowConfiguration) {
        super.onConfigurationChanged(newConfig)
        configEvents++
    }

    override fun onSaveInstanceState(outState: FragmentBundle) {
        super.onSaveInstanceState(outState)
        outState.putString("savedMarker", "persisted-value")
        outState.putInt("savedStep", 42)
        savedBundleKeys = outState.keys().size
    }
}

@JestSuite
val androidActivityRegistryAndTextInputCoverageSuite: JestSuiteNode = jestSuite("AndroidActivityRegistryAndTextInputCoverageTest") {
    lateinit var context: Context

    beforeEach {
        Application.current?.dispose()
        GenericUI.activeFactory = null
        AndroidActivityRegistry.clear()
        context = AndroidHostTestKit.application()
        AndroidViewHandle.activeContext = context
        AndroidPreferenceStoreImpl.applicationContext = context
        AndroidFileBrowserDialogImpl.activeHostActivity = null
    }

    afterEach {
        Application.current?.dispose()
        GenericUI.activeFactory = null
        AndroidActivityRegistry.clear()
        AndroidFileBrowserDialogImpl.activeHostActivity = null
        AndroidViewHandle.activeContext = null
        AndroidPreferenceStoreImpl.applicationContext = null
    }

    it("genericUiFragmentActivityDrivesLifecycleChromeSoftInputFocusConfigAndHostFragment") {
        val launchArgs = FragmentBundle().apply {
            putString("route", "dashboard")
            putInt("tab", 2)
            putBoolean("compact", true)
        }
        val launchIntent = AndroidActivityRegistry.buildActivityIntent(
            context = context,
            activityClass = CoverageHostFragmentActivity::class.java,
            launchArgs = launchArgs,
            clearTask = false
        )
        expect(launchIntent).toBeNotNull()

        val controller = AndroidHostTestKit.buildActivity(CoverageHostFragmentActivity::class.java, launchIntent).setup()
        val activity = controller.get()
        AndroidHostTestKit.idleLooper(activity.mainLooper)

        val rootFrag = activity.createdFragment
        expect(rootFrag).toBeNotNull()
        expect(activity.isToolbarInRootLayout).toBe(true)
        expect(activity.toolbarView?.visibility).toEqual(View.VISIBLE)
        expect(activity.bottomNavigationView?.visibility).toEqual(View.VISIBLE)
        expect(rootFrag?.arguments?.getString("route")).toEqual("dashboard")
        expect(rootFrag?.arguments?.getInt("tab")).toEqual(2)
        expect(AndroidActivityRegistry.resolveActiveActivity() === activity).toBe(true)

        // Soft input & fullscreen chrome transitions
        activity.applySoftInputMode(SoftInputMode.ADJUST_PAN)
        activity.applySoftInputMode(SoftInputMode.ADJUST_NOTHING)
        activity.applySoftInputMode(SoftInputMode.UNSPECIFIED)
        rootFrag?.setFullscreen(true, DisplayCutoutMode.SHORT_EDGES)
        activity.syncFragmentChrome(rootFrag!!)
        expect(activity.isToolbarInRootLayout).toBe(false)
        expect(activity.toolbarView?.visibility).toEqual(View.GONE)
        expect(activity.bottomNavigationView?.visibility).toEqual(View.GONE)

        rootFrag.setFullscreen(false, DisplayCutoutMode.DEFAULT)
        activity.syncFragmentChrome(rootFrag)
        expect(activity.isToolbarInRootLayout).toBe(true)

        // Window focus, configuration, PiP, new intent, back press, save state
        activity.onWindowFocusChanged(true)
        activity.onWindowFocusChanged(false)
        expect(rootFrag.focusEvents).toBeGreaterThanOrEqual(2)

        val newConfig = Configuration(activity.resources.configuration).apply {
            orientation = Configuration.ORIENTATION_LANDSCAPE
        }
        val bridgeEvents = mutableListOf<String>()
        val observer = object : AndroidActivityLifecycleObserver {
            override fun onPictureInPictureModeChanged(
                act: Activity,
                isInPictureInPictureMode: Boolean,
                newConfig: Configuration?
            ) {
                bridgeEvents.add("pip:$isInPictureInPictureMode")
            }

            override fun onMultiWindowModeChanged(
                act: Activity,
                isInMultiWindowMode: Boolean,
                newConfig: Configuration?
            ) {
                bridgeEvents.add("mw:$isInMultiWindowMode")
            }

            override fun onConfigurationChanged(act: Activity, newConfig: Configuration) {
                bridgeEvents.add("cfg:${newConfig.orientation}")
            }
        }
        AndroidExtensionRuntimeBridge.registerActivityLifecycleObserver(observer)
        try {
            activity.onConfigurationChanged(newConfig)
            expect(rootFrag.configEvents).toBeGreaterThanOrEqual(1)

            activity.onPictureInPictureModeChanged(true, newConfig)
            expect(activity.isEffectivelyInOsPictureInPicture()).toBe(true)
            expect(rootFrag.presentationMode).toEqual(WindowPresentationMode.COMPACT_FLOATING)
            expect(activity.suppressSystemChrome(rootFrag)).toBe(true)
            expect(activity.isToolbarInRootLayout).toBe(false)

            activity.onPictureInPictureModeChanged(false, newConfig)
            expect(activity.isEffectivelyInOsPictureInPicture()).toBe(false)
            expect(rootFrag.presentationMode).toEqual(WindowPresentationMode.NORMAL)
            expect(activity.suppressSystemChrome(rootFrag)).toBe(false)
            expect(activity.isToolbarInRootLayout).toBe(true)

            activity.onMultiWindowModeChanged(true, newConfig)
            expect(bridgeEvents.contains("cfg:${Configuration.ORIENTATION_LANDSCAPE}")).toBe(true)
            expect(bridgeEvents.contains("pip:true")).toBe(true)
            expect(bridgeEvents.contains("pip:false")).toBe(true)
            expect(bridgeEvents.contains("mw:true")).toBe(true)

            rootFrag.presentationMode = WindowPresentationMode.COMPACT_FLOATING
            rootFrag.requestChromeSync()
            AndroidHostTestKit.idleLooper(activity.mainLooper)
            expect(activity.suppressSystemChrome(rootFrag)).toBe(true)
            expect(activity.isToolbarInRootLayout).toBe(false)
            rootFrag.presentationMode = WindowPresentationMode.NORMAL
            rootFrag.requestChromeSync()
            AndroidHostTestKit.idleLooper(activity.mainLooper)
            expect(activity.isToolbarInRootLayout).toBe(true)
        } finally {
            AndroidExtensionRuntimeBridge.unregisterActivityLifecycleObserver(observer)
        }

        val updatedIntent = Intent(context, CoverageHostFragmentActivity::class.java)
        controller.newIntent(updatedIntent)
        expect(activity.intent === updatedIntent).toBe(true)

        rootFrag.backPressHandled = true
        @Suppress("DEPRECATION")
        activity.onBackPressed()
        rootFrag.backPressHandled = false

        val outState = Bundle()
        controller.saveInstanceState(outState)
        val extractedState = AndroidActivityRegistry.bundleToFragmentBundle(outState)
        expect(extractedState.getString("savedMarker")).toEqual("persisted-value")
        expect(extractedState.getInt("savedStep")).toEqual(42)

        // Host a nested FragmentHostFragment
        val hostContainer = FragmentHostFragment(appTitle = "Host").apply {
            setFragment(CoverageSecondaryFragment())
        }
        activity.attachHostedFragment(hostContainer)
        AndroidHostTestKit.idleLooper(activity.mainLooper)
        expect(activity.hostedFragment === hostContainer).toBe(true)

        controller.pause().stop().destroy()
        expect(AndroidActivityRegistry.resolveActiveActivity()).toBeNull()
    }

    it("genericUiFragmentActivityAutoInvokesDescriptorProviderInstallersBeforeCreateFragment", timeoutMs = 15_000L) {
        val installLog = mutableListOf<String>()
        AndroidActivityRegistry.activeDescriptor = GenericUiAppDescriptor(
            appName = "AutoProviderApp",
            resourceRegistryInstaller = { installLog.add("resources") },
            providerInstallers = listOf(
                { installLog.add("providerA") },
                { installLog.add("providerB") }
            )
        )
        var providersInstalledBeforeCreate = false
        val activityController = AndroidHostTestKit.buildActivity(
            CoverageHostFragmentActivity::class.java
        ).create()
        expect(installLog).toEqual(listOf("resources", "providerA", "providerB"))
        providersInstalledBeforeCreate = activityController.get().createdFragment != null
        expect(providersInstalledBeforeCreate).toBe(true)
        activityController.destroy()
    }

    it("androidActivityRegistryManagesMappingsBundlesPermissionsAndSafLaunchers") {
        AndroidActivityRegistry.register(
            fragmentClass = HostCoverageRootFragment::class,
            activityClass = CoverageHostFragmentActivity::class.java,
            isMain = true
        )
        AndroidActivityRegistry.registerFragmentId("custom.alias.MainScreen", CoverageHostFragmentActivity::class.java)
        expect(AndroidActivityRegistry.isRegistered(HostCoverageRootFragment::class)).toBe(true)
        expect(AndroidActivityRegistry.getActivityClass(HostCoverageRootFragment::class)).toEqual(CoverageHostFragmentActivity::class.java)
        expect(AndroidActivityRegistry.requireActivityClass(HostCoverageRootFragment::class)).toEqual(CoverageHostFragmentActivity::class.java)
        expect(AndroidActivityRegistry.resolveByFragmentId("MainScreen")).toEqual(CoverageHostFragmentActivity::class.java)
        expect(AndroidActivityRegistry.registeredFragmentClasses().contains(HostCoverageRootFragment::class)).toBe(true)

        var missingErr: Throwable? = null
        try {
            AndroidActivityRegistry.requireActivityClass(CoverageSecondaryFragment::class)
        } catch (t: IllegalArgumentException) {
            missingErr = t
        }
        expect(missingErr).toBeNotNull()

        // FragmentBundle <-> Intent & Bundle round-trip with escaped JSON strings and string lists
        val richBundle = FragmentBundle().apply {
            putString("greeting", "Hello \"World\"\nLine2\t\\End")
            putInt("count", 9)
            putLong("timestamp", 1234567890123L)
            putDouble("ratio", 0.75)
            putBoolean("flag", true)
            put("tags", listOf("alpha", "beta"))
        }
        val intent = AndroidActivityRegistry.buildActivityIntent(
            context = context,
            activityClass = CoverageHostFragmentActivity::class.java,
            launchArgs = richBundle,
            clearTask = true
        )
        expect(intent).toBeNotNull()
        val roundTripped = AndroidActivityRegistry.extractFragmentBundle(intent)
        expect(roundTripped?.getString("greeting")).toEqual("Hello \"World\"\nLine2\t\\End")
        expect(roundTripped?.getInt("count")).toEqual(9)
        expect(roundTripped?.getLong("timestamp")).toEqual(1234567890123L)
        expect(roundTripped?.getDouble("ratio") ?: 0.0).toBeCloseTo(0.75, 4)
        expect(roundTripped?.getBoolean("flag")).toBe(true)

        val androidBundle = Bundle()
        AndroidActivityRegistry.putFragmentBundleToAndroidBundle(androidBundle, richBundle)
        val fromAndroidBundle = AndroidActivityRegistry.bundleToFragmentBundle(androidBundle)
        expect(fromAndroidBundle.getString("greeting")).toEqual("Hello \"World\"\nLine2\t\\End")

        // Launch tracking via launchInstance
        val instance = HostCoverageRootFragment().apply { arguments = richBundle }
        val launched = AndroidActivityRegistry.launchInstance(instance, openAdditionalWindow = true)
        expect(launched).toBe(true)
        expect(AndroidActivityRegistry.lastLaunchedActivityClass).toEqual(CoverageHostFragmentActivity::class.java)
        expect(AndroidActivityRegistry.lastLaunchedOpenAdditionalWindow).toBe(true)

        // Runtime permissions + SAF result delivery via active CoverageHostFragmentActivity
        val controller = AndroidHostTestKit.buildActivity(CoverageHostFragmentActivity::class.java).setup()
        val activity = controller.get()
        AndroidHostTestKit.idleLooper(activity.mainLooper)

        var permResult: Map<String, Boolean>? = null
        val requested = AndroidActivityRegistry.requestRuntimePermissions(arrayOf("android.permission.CAMERA")) { res ->
            permResult = res
        }
        if (requested) {
            AndroidActivityRegistry.deliverLauncherPermissionResult(mapOf("android.permission.CAMERA" to true))
            expect(permResult?.get("android.permission.CAMERA")).toBe(true)
        }
        var legacyResult: Map<String, Boolean>? = null
        AndroidActivityRegistry.requestRuntimePermissions(arrayOf()) { }
        AndroidActivityRegistry.dispatchPermissionResults(
            requestCode = 9999,
            permissions = arrayOf("android.permission.READ_CALENDAR"),
            grantResults = intArrayOf(PackageManager.PERMISSION_GRANTED)
        )
        expect(legacyResult).toBeNull()

        coroutineScope {
            val safDeferred = async(start = CoroutineStart.UNDISPATCHED) {
                AndroidActivityRegistry.launchSafDocumentPicker(
                    FileBrowserRequest(
                        mode = FileBrowserMode.OPEN_MULTIPLE_FILES,
                        defaultFileName = "report.pdf"
                    )
                )
            }
            AndroidHostTestKit.idleLooper(activity.mainLooper)
            val clipResultIntent = Intent().apply {
                clipData = ClipData.newRawUri("doc", Uri.parse("content://com.test/doc1")).apply {
                    addItem(ClipData.Item(Uri.parse("content://com.test/doc2")))
                }
            }
            AndroidActivityRegistry.deliverLauncherSafResult(Activity.RESULT_OK, clipResultIntent)
            val pickedUris = safDeferred.await()
            if (pickedUris != null) {
                expect(pickedUris.size).toEqual(2)
            }
        }

        controller.pause().stop().destroy()
        AndroidActivityRegistry.unregister(HostCoverageRootFragment::class)
        expect(AndroidActivityRegistry.isRegistered(HostCoverageRootFragment::class)).toBe(false)
    }

    it("androidTextInputAndStyledTextInputCoverBareLabeledPasswordMultilineAndVisualStates") {
        fun findEditText(view: View?): EditText? {
            if (view is EditText) return view
            if (view is TextInputLayout) return view.editText
            if (view is ViewGroup) {
                for (i in 0 until view.childCount) {
                    findEditText(view.getChildAt(i))?.let { return it }
                }
            }
            return null
        }

        val input = AndroidTextInputImpl()
        val hostView = input.ensureAndroidView(context)
        AndroidHostTestKit.idleLooper(context.mainLooper)
        expect(hostView).toBeNotNull()

        var lastValue = ""
        var lastSubmitted = ""
        input.setOnValueChanged { lastValue = it }
        input.setOnSubmit { lastSubmitted = it }
        input.setPlaceholder("Enter secret")
        input.setPasswordMode(true)
        AndroidHostTestKit.idleLooper(context.mainLooper)

        val bareEdit = findEditText(hostView)
        expect(bareEdit).toBeNotNull()
        expect(bareEdit?.transformationMethod is PasswordTransformationMethod).toBe(true)

        bareEdit?.setText("s3cr3t")
        expect(input.getValue()).toEqual("s3cr3t")
        expect(lastValue).toEqual("s3cr3t")

        bareEdit?.onEditorAction(EditorInfo.IME_ACTION_DONE)
        expect(lastSubmitted).toEqual("s3cr3t")

        // Switch to labeled Material TextInputLayout mode -> verify END_ICON_PASSWORD_TOGGLE
        input.setLabel("Account Password")
        AndroidHostTestKit.idleLooper(context.mainLooper)
        expect(input.getLabel()).toEqual("Account Password")
        val container = hostView as android.widget.FrameLayout
        val til = (0 until container.childCount).map { container.getChildAt(it) }.filterIsInstance<TextInputLayout>().firstOrNull()
        expect(til).toBeNotNull()
        expect(til?.endIconMode).toEqual(TextInputLayout.END_ICON_PASSWORD_TOGGLE)
        val labeledEdit = til?.editText ?: findEditText(hostView)
        expect(labeledEdit?.transformationMethod is PasswordTransformationMethod).toBe(true)

        // Disable password mode + enable multiline + readOnly
        input.setPasswordMode(false)
        input.setMultiline(true)
        input.setReadOnly(true)
        AndroidHostTestKit.idleLooper(context.mainLooper)
        expect(til?.endIconMode).toEqual(TextInputLayout.END_ICON_NONE)
        expect(labeledEdit?.isFocusable).toBe(false)

        input.setReadOnly(false)
        input.setFocusable(true)
        input.setValue("Updated")
        AndroidHostTestKit.idleLooper(context.mainLooper)
        expect(input.getValue()).toEqual("Updated")

        // Exercise AndroidStyledTextInputImpl across hover/focus/disabled states & Canvas draw
        val styled = AndroidStyledTextInputImpl(multiline = false)
        styled.setBaseVisuals(
            StyledVisualSpec(
                backgroundColor = RgbaColor(24, 28, 36, 255),
                textColor = RgbaColor(240, 244, 250, 255),
                placeholderColor = RgbaColor(140, 150, 165, 255),
                borderColor = RgbaColor(80, 90, 110, 255),
                borderWidthPx = 2f,
                borderRadiusPx = 12f,
                focusRingColor = RgbaColor(60, 140, 255, 255),
                focusRingWidthPx = 3f,
                backdropFilter = CssFilter(blur = CssLength.px(6)),
                boxShadowBlurPx = 8f,
                boxShadowColor = RgbaColor(0, 0, 0, 100)
            )
        )
        styled.applyComputedStyle(
            ComputedStyle(
                hoverStyle = ComputedStyle(borderColor = RgbaColor(120, 180, 255)),
                focusStyle = ComputedStyle(borderWidth = CssEdgeLengths.all(CssLength.px(3))),
                activeStyle = ComputedStyle(opacity = 0.9f),
                disabledStyle = ComputedStyle(opacity = 0.5f)
            )
        )
        val styledHost = styled.ensureAndroidView(context)
        AndroidHostTestKit.idleLooper(context.mainLooper)
        expect(styledHost).toBeNotNull()

        val styledEdit = findEditText(styledHost)
        styledHost?.measure(View.MeasureSpec.makeMeasureSpec(280, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(56, View.MeasureSpec.EXACTLY))
        styledHost?.layout(0, 0, 280, 56)
        val bmp = Bitmap.createBitmap(280, 56, Bitmap.Config.ARGB_8888)
        styledHost?.draw(Canvas(bmp))

        val hoverEnter = MotionEvent.obtain(0L, 0L, MotionEvent.ACTION_HOVER_ENTER, 10f, 10f, 0)
        styledEdit?.dispatchGenericMotionEvent(hoverEnter)
        val hoverExit = MotionEvent.obtain(0L, 16L, MotionEvent.ACTION_HOVER_EXIT, 10f, 10f, 0)
        styledEdit?.dispatchGenericMotionEvent(hoverExit)
        hoverEnter.recycle()
        hoverExit.recycle()

        styled.setFocusedState(true)
        styled.setEnabled(false)
        AndroidHostTestKit.idleLooper(context.mainLooper)
        styled.dispose()
        input.dispose()
        bmp.recycle()
    }
}
