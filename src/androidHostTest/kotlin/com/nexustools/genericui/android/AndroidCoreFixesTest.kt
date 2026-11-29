package com.nexustools.genericui.android

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import com.nexustools.genericui.component.action.Button
import com.nexustools.genericui.component.layout.HStack
import com.nexustools.genericui.component.layout.VStack
import com.nexustools.genericui.component.lazy.LazyList
import com.nexustools.genericui.component.shell.Application
import com.nexustools.genericui.component.shell.Window
import com.nexustools.genericui.component.tabs.TabPosition
import com.nexustools.genericui.core.GenericUI
import com.nexustools.genericui.enums.bootstrap.BorderRadiusStyle
import com.nexustools.genericui.enums.bootstrap.BootstrapType
import com.nexustools.genericui.enums.bootstrap.SpacingScale
import com.nexustools.genericui.style.bootstrap.ComponentBootstrap
import com.nexustools.genericui.style.color.RgbaColor
import com.nexustools.genericui.style.theme.ThemeColorSet
import com.nexustools.genericui.style.theme.ThemeConfig
import com.nexustools.genericui.threading.GenericUiThreading
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import com.nexustools.knode.jest.dsl.JestSuite
import com.nexustools.knode.jest.dsl.JestSuiteNode
import com.nexustools.knode.jest.dsl.jestSuite
import com.nexustools.knode.jest.dsl.expect

private class AndroidCoreFixesTestProvider : java.util.function.Supplier<Any> {
    override fun get(): Any = jestSuite("AndroidCoreFixesTest") {
    lateinit var context: Context

    beforeEach {

        Application.current?.dispose()
        GenericUI.activeFactory = null
        context = RuntimeEnvironment.getApplication()
        AndroidViewHandle.activeContext = context
        AndroidPreferenceStoreImpl.applicationContext = context

    }

    afterEach {

        Application.current?.dispose()
        GenericUI.activeFactory = null
        GenericUI.defaultThemeConfig = ThemeConfig.DEFAULT
        AndroidViewHandle.activeContext = null
        AndroidPreferenceStoreImpl.applicationContext = null

    }


    it("lazyListRapidItemCountUpdatesAndRemovalsLeaveZeroZombieViews") {

        val factory = AndroidNativeFactory(context)
        GenericUI.initialize(factory)

        val lazyList = LazyList(estimatedItemExtentPx = 48f, overscanItems = 2)
        val root = VStack().apply {
            addChild(lazyList)
        }
        val window = Window(title = "LazyZombieTest")
        window.setContent(root)
        window.show(factory)
        shadowOf(context.mainLooper).idle()

        val lazyImpl = lazyList.nativeImpl as? AndroidLazyListImpl
        expect(lazyImpl).toBeNotNull(); if (lazyImpl == null) throw AssertionError("Expected lazyImpl to be non-null")
        val itemsHost = lazyImpl.nativeWidget.childHostViewGroup as? AndroidFlexContainerView
        expect(itemsHost).toBeNotNull(); if (itemsHost == null) throw AssertionError("Expected itemsHost to be non-null")

        // Rapidly replace items on the Android Logic thread before Main Looper drains
        GenericUiThreading.runOnLogic {
            lazyList.setItems(20, onLoadItem = { idx -> Button("Batch1-$idx") })
            lazyList.setItems(12, onLoadItem = { idx -> Button("Batch2-$idx") }, onUnloadItem = { _, c -> c.dispose() })
            lazyList.setItems(0, onLoadItem = { idx -> Button("Empty-$idx") })
            lazyList.setItems(4, onLoadItem = { idx -> Button("Final-$idx") }, onUnloadItem = { _, c -> c.dispose() })
        }
        shadowOf(context.mainLooper).idle()

        expect(lazyList.loadedItemCount).toEqual(4)
        expect(lazyImpl.nativeWidget.children.size).toEqual(4)
        expect(itemsHost.childCount).toEqual(4)
        for (i in 0 until itemsHost.childCount) {
            val btn = itemsHost.getChildAt(i) as? android.widget.TextView
            expect(btn).toBeNotNull(); if (btn == null) throw AssertionError("Expected btn to be non-null")
            expect(btn.text?.toString()).toEqual("Final-$i")
        }

        // Clearing back to 0 must sweep all rows cleanly with zero zombie views
        GenericUiThreading.runOnLogic {
            lazyList.setItems(0, onLoadItem = { idx -> Button("None-$idx") })
        }
        shadowOf(context.mainLooper).idle()

        expect(lazyList.loadedItemCount).toEqual(0)
        expect(lazyImpl.nativeWidget.children.size).toEqual(0)
        expect(itemsHost.childCount).toEqual(0)

        window.dispose()

    }


    it("hstackDefaultGapAndCustomGapsApplyToAndroidFlexContainerView") {

        val factory = AndroidNativeFactory(context)
        GenericUI.initialize(factory)

        val defaultHStack = HStack()
        val zeroHStack = HStack(0)
        val customHStack = HStack(20)
        val scaleHStack = HStack(SpacingScale.THREE)

        val container = VStack().apply {
            addChild(defaultHStack)
            addChild(zeroHStack)
            addChild(customHStack)
            addChild(scaleHStack)
        }
        val window = Window(title = "HStackGapTest")
        window.setContent(container)
        window.show(factory)
        shadowOf(context.mainLooper).idle()

        val defaultView = (defaultHStack.nativeImpl as? AndroidBaseNativeImpl)?.nativeWidget?.androidView as? AndroidFlexContainerView
        val zeroView = (zeroHStack.nativeImpl as? AndroidBaseNativeImpl)?.nativeWidget?.androidView as? AndroidFlexContainerView
        val customView = (customHStack.nativeImpl as? AndroidBaseNativeImpl)?.nativeWidget?.androidView as? AndroidFlexContainerView
        val scaleView = (scaleHStack.nativeImpl as? AndroidBaseNativeImpl)?.nativeWidget?.androidView as? AndroidFlexContainerView

        expect(defaultView).toBeNotNull(); if (defaultView == null) throw AssertionError("Expected defaultView to be non-null")
        expect(zeroView).toBeNotNull(); if (zeroView == null) throw AssertionError("Expected zeroView to be non-null")
        expect(customView).toBeNotNull(); if (customView == null) throw AssertionError("Expected customView to be non-null")
        expect(scaleView).toBeNotNull(); if (scaleView == null) throw AssertionError("Expected scaleView to be non-null")

        expect(defaultView.gapPx).toEqual(AndroidViewHandle.dpToPx(8))
        expect(zeroView.gapPx).toEqual(0)
        expect(customView.gapPx).toEqual(AndroidViewHandle.dpToPx(20))
        expect(scaleView.gapPx).toEqual(AndroidViewHandle.dpToPx(16))

        window.dispose()

    }


    it("dispatchToLogicFromBackgroundThreadPostsUiWorkToMainLooper") {

        val dispatcher = AndroidUiThreadDispatcherNativeImpl()
        val mainLooperThread = context.mainLooper.thread
        val uiExecutedThread = AtomicReference<Thread?>(null)
        val logicExecutedOnLogicThread = AtomicReference<Boolean?>(null)
        val logicReportedNotUiThread = AtomicReference<Boolean?>(null)
        val uiReportedUiThread = AtomicReference<Boolean?>(null)
        val bgDoneLatch = CountDownLatch(1)
        val bgFailure = AtomicReference<Throwable?>(null)

        Thread({
            try {
                dispatcher.dispatchToLogic {
                    logicExecutedOnLogicThread.set(dispatcher.isOnLogicThread())
                    logicReportedNotUiThread.set(!dispatcher.isOnUiThread())
                    dispatcher.dispatchToUi {
                        uiExecutedThread.set(Thread.currentThread())
                        uiReportedUiThread.set(dispatcher.isOnUiThread())
                    }
                }
                // Before Main Looper idles, UI callback must NOT have executed on the background thread
                expect(uiExecutedThread.get()).toBeNull()
            } catch (t: Throwable) {
                bgFailure.set(t)
            } finally {
                bgDoneLatch.countDown()
            }
        }, "Test-Bg-Coroutine-Thread").start()

        expect(bgDoneLatch.await(5, TimeUnit.SECONDS)).toBe(true)
        expect(bgFailure.get()).toBeNull()
        expect(logicExecutedOnLogicThread.get()).toEqual(true)
        expect(logicReportedNotUiThread.get()).toEqual(true)
        expect(uiExecutedThread.get()).toBeNull()

        shadowOf(context.mainLooper).idle()
        expect(uiExecutedThread.get()).toEqual(mainLooperThread)
        expect(uiReportedUiThread.get()).toEqual(true)

    }


    it("genuineMaterialTabLayoutAndUntintedNativeProgressBarInRobolectric") {

        val pb = AndroidProgressBarImpl()
        pb.setProgress(0.5f)
        pb.applyComponentBootstrap(ComponentBootstrap().apply { type = BootstrapType.DANGER })
        val nativePb = pb.nativeWidget.androidView as android.widget.ProgressBar
        expect(nativePb.progress).toEqual(500)
        expect(nativePb.progressTintList).toBeNull()
        expect(nativePb.indeterminateTintList).toBeNull()
        expect(nativePb.backgroundTintList).toBeNull()

        val sp = AndroidSpinnerImpl()
        sp.applyComponentBootstrap(ComponentBootstrap().apply { type = BootstrapType.PRIMARY })
        val nativeSp = sp.nativeWidget.androidView as android.widget.ProgressBar
        expect(nativeSp.indeterminateTintList).toBeNull()

        val tc = AndroidTabContainerImpl()
        tc.applyComponentBootstrap(ComponentBootstrap().apply { type = BootstrapType.DANGER })
        val matTabLayout = tc.tabLayout
        expect(matTabLayout).toBeNotNull(); if (matTabLayout == null) throw AssertionError("AndroidTabContainerImpl must use genuine Material TabLayout")
        expect(tc.nativeWidget.androidView?.backgroundTintList).toBeNull()

        val tab0 = AndroidTabImpl().apply { setTitleNative("Overview") }
        val tab1 = AndroidTabImpl().apply { setTitleNative("Settings") }
        val c0 = AndroidContainerImpl()
        val c1 = AndroidContainerImpl()
        var selectedCallbackIdx = -1
        tc.setOnTabSelected { idx -> selectedCallbackIdx = idx }
        tc.addTabNative(tab0, c0, -1)
        tc.addTabNative(tab1, c1, -1)
        expect(matTabLayout.tabCount).toEqual(2)
        expect(matTabLayout.getTabAt(0)?.text?.toString()).toEqual("Overview")
        expect(matTabLayout.getTabAt(1)?.text?.toString()).toEqual("Settings")

        matTabLayout.getTabAt(1)?.select()
        expect(tc.getSelectedTabIndex()).toEqual(1)
        expect(selectedCallbackIdx).toEqual(1)

        tc.setTabPositionNative(TabPosition.BOTTOM)
        val root = tc.nativeWidget.androidView as android.widget.LinearLayout
        expect(root.getChildAt(root.childCount - 1)).toEqual(matTabLayout)

        val dropdown = AndroidDropdownImpl()
        dropdown.setLabel("Filter")
        val dropdownBs = ComponentBootstrap().apply { type = BootstrapType.NONE }
        dropdown.applyComponentBootstrap(dropdownBs)
        shadowOf(context.mainLooper).idle()
        val dropdownView = dropdown.nativeWidget.androidView as? androidx.appcompat.widget.AppCompatButton
        expect(dropdownView).toBeNotNull(); if (dropdownView == null) throw AssertionError("Expected dropdownView to be non-null")
        expect(dropdownView.backgroundTintList).toBeNull()
        dropdownBs.type = BootstrapType.PRIMARY
        dropdown.applyComponentBootstrap(dropdownBs)
        shadowOf(context.mainLooper).idle()
        expect(dropdown.nativeWidget.attributes["useSystemControlAppearance"]).toEqual("true")
        expect(dropdown.nativeWidget.attributes["nativeButtonTinted"]).toBeNull()
        expect(dropdown.nativeWidget.attributes["offscreenSpriteTinted"]).toBeNull()
        expect(dropdown.nativeWidget.attributes["bootstrapTintColor"]).toBeNull()
        expect(dropdownView.backgroundTintList).toBeNull()

    }


    it("nativeAndroidButtonUsesBackgroundTintListAndRippleGradientDrawablesInRobolectric") {

        val customPrimary = RgbaColor(200, 40, 90, 255)
        val app = AndroidApplicationImpl()
        try {
            app.setThemeConfig(
                ThemeConfig(
                    lightColors = ThemeColorSet(primary = customPrimary),
                    darkColors = ThemeColorSet(primary = customPrimary)
                )
            )
            val btn = AndroidButtonImpl()
            btn.setText("Confirm")
            val bs = ComponentBootstrap().apply { type = BootstrapType.NONE }
            btn.applyComponentBootstrap(bs)
            shadowOf(context.mainLooper).idle()

            val btnView = (btn.nativeWidget.androidView as? androidx.appcompat.widget.AppCompatButton).also { expect(it).toBeNotNull() }!!
            val defaultBg = btnView.background
            expect(btnView.backgroundTintList).toBeNull()
            expect(btn.nativeWidget.attributes["useSystemControlAppearance"]).toEqual("true")
            expect(btn.nativeWidget.attributes["nativeButtonTinted"]).toBeNull()

            // Standard filled semantic button uses native backgroundTintList
            bs.type = BootstrapType.PRIMARY
            btn.applyComponentBootstrap(bs)
            shadowOf(context.mainLooper).idle()
            expect(btn.nativeWidget.attributes["useSystemControlAppearance"]).toEqual("false")
            expect(btn.nativeWidget.attributes["nativeButtonTinted"]).toEqual("true")
            val tintList = btnView.backgroundTintList
            expect(tintList).toBeNotNull(); if (tintList == null) throw AssertionError("Expected backgroundTintList to be non-null")
            expect(tintList.defaultColor).toEqual(customPrimary.toArgbInt())

            // Outlined pill button uses RippleDrawable wrapping GradientDrawable with transparent fill & rounded corners
            bs.outline = true
            bs.borderRadius = BorderRadiusStyle.PILL
            btn.applyComponentBootstrap(bs)
            shadowOf(context.mainLooper).idle()
            expect(btnView.backgroundTintList).toBeNull()
            val outlineRipple = (btnView.background as? RippleDrawable).also { expect(it).toBeNotNull() }!!
            val outlineShape = (outlineRipple.getDrawable(0) as? GradientDrawable).also { expect(it).toBeNotNull() }!!
            expect(outlineShape.color?.defaultColor).toEqual(Color.TRANSPARENT)
            expect(outlineShape.cornerRadius > 0f).toBe(true)
            expect(btnView.currentTextColor).toEqual(customPrimary.toArgbInt())

            // Filled pill button uses RippleDrawable wrapping filled rounded GradientDrawable
            bs.outline = false
            btn.applyComponentBootstrap(bs)
            shadowOf(context.mainLooper).idle()
            expect(btnView.backgroundTintList).toBeNull()
            val filledRipple = (btnView.background as? RippleDrawable).also { expect(it).toBeNotNull() }!!
            val filledShape = (filledRipple.getDrawable(0) as? GradientDrawable).also { expect(it).toBeNotNull() }!!
            expect(filledShape.color?.defaultColor).toEqual(customPrimary.toArgbInt())
            expect(filledShape.cornerRadius > 0f).toBe(true)

            // Link button uses transparent GradientDrawable inside RippleDrawable with primary text color
            bs.type = BootstrapType.LINK
            bs.borderRadius = null
            btn.applyComponentBootstrap(bs)
            shadowOf(context.mainLooper).idle()
            expect(btnView.backgroundTintList).toBeNull()
            val linkRipple = (btnView.background as? RippleDrawable).also { expect(it).toBeNotNull() }!!
            val linkShape = (linkRipple.getDrawable(0) as? GradientDrawable).also { expect(it).toBeNotNull() }!!
            expect(linkShape.color?.defaultColor).toEqual(Color.TRANSPARENT)
            expect(btnView.currentTextColor).toEqual(customPrimary.toArgbInt())

            // Reverting to NONE restores system control background and clears backgroundTintList
            bs.type = BootstrapType.NONE
            btn.applyComponentBootstrap(bs)
            shadowOf(context.mainLooper).idle()
            expect(btnView.backgroundTintList).toBeNull()
            expect(btn.nativeWidget.attributes["useSystemControlAppearance"]).toEqual("true")
            expect(btn.nativeWidget.attributes["nativeButtonTinted"]).toBeNull()
            expect(btnView.background !== linkRipple).toBe(true)
            if (defaultBg != null) {
                expect(btnView.background).toBeNotNull()
            }
        } finally {
            app.dispose()
        }

    }
    }
}

@JestSuite
val androidCoreFixesSuite: JestSuiteNode = MobileRobolectricJestSandbox.suite(
    name = "AndroidCoreFixesTest",
    providerClassName = AndroidCoreFixesTestProvider::class.java.name,
    sdk = 35
)
