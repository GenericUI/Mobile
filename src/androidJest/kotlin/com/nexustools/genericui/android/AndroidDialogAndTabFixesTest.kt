package com.nexustools.genericui.android

import android.app.Dialog
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.drawable.BitmapDrawable
import android.util.Base64
import android.view.View
import androidx.core.graphics.drawable.DrawableCompat
import com.google.android.material.tabs.TabLayout
import com.nexustools.genericui.component.dialog.DialogWindow
import com.nexustools.genericui.component.fragment.Fragment
import com.nexustools.genericui.component.shell.Application
import com.nexustools.genericui.component.tabs.TabIconPlacement
import com.nexustools.genericui.component.typography.Text
import com.nexustools.genericui.core.GenericUI
import com.nexustools.genericui.enums.ui.ThemeMode
import com.nexustools.genericui.style.theme.ThemeConfig
import com.nexustools.knode.jest.dsl.JestSuite
import com.nexustools.knode.jest.dsl.JestSuiteNode
import com.nexustools.knode.jest.dsl.expect
import com.nexustools.knode.jest.dsl.jestSuite
import com.nexustools.genericui.tests.android.AndroidHostTestKit
import java.io.ByteArrayOutputStream

private class DialogAndTabHostActivity : GenericUiFragmentActivity() {
    override fun createFragment(): Fragment = Fragment().apply {
        pageTitle = "Dialog Host"
        addChild(Text("Host Root"))
    }
}

@JestSuite
val androidDialogAndTabFixesSuite: JestSuiteNode = jestSuite("AndroidDialogAndTabFixesTest") {
    beforeEach {
        Application.current?.dispose()
        GenericUI.activeFactory = null
        GenericUI.defaultThemeConfig = ThemeConfig.DEFAULT
        AndroidViewHandle.activeContext = null
        AndroidPreferenceStoreImpl.applicationContext = null
        AndroidFileBrowserDialogImpl.activeHostActivity = null
        AndroidActivityRegistry.clear()
    }

    afterEach {
        Application.current?.dispose()
        GenericUI.activeFactory = null
        GenericUI.defaultThemeConfig = ThemeConfig.DEFAULT
        AndroidViewHandle.activeContext = null
        AndroidPreferenceStoreImpl.applicationContext = null
        AndroidFileBrowserDialogImpl.activeHostActivity = null
        AndroidActivityRegistry.clear()
    }

    it("reShowingOrFocusingOpenDialogReusesDialogAndPreservesVisibleContent") {
        val controller = AndroidHostTestKit.buildActivity(DialogAndTabHostActivity::class.java).setup()
        val activity = controller.get()
        AndroidHostTestKit.idleLooper(activity.mainLooper)

        var closeCount = 0
        val dialog = DialogWindow(title = "Inspect").apply {
            onCloseHandler = { closeCount++ }
            addChild(Text("Dialog body"))
        }
        dialog.open(activity.activityWindow)
        AndroidHostTestKit.idleLooper(activity.mainLooper)

        val dialogImpl = dialog.nativeImpl as? AndroidDialogWindowImpl
        expect(dialogImpl).toBeNotNull(); if (dialogImpl == null) throw AssertionError("Expected AndroidDialogWindowImpl")
        val initialDialog = dialogImpl.currentDialog
        expect(initialDialog).toBeNotNull(); if (initialDialog == null) throw AssertionError("Expected active AppCompatDialog")
        expect(initialDialog.isShowing).toBe(true)
        expect(dialog.isWindowShown).toBe(true)
        expect(dialog.isVisible).toBe(true)
        expect(dialogImpl.isVisible()).toBe(true)
        expect(dialogImpl.nativeWidget.androidView?.visibility).toEqual(View.VISIBLE)

        // Re-focusing owner window, bringing dialog to front, and calling showDialog() again
        // must reuse the live dialog and never schedule a stale dismiss that collapses body views.
        activity.onWindowFocusChanged(true)
        dialog.bringToFront()
        dialogImpl.showDialog(null)
        AndroidHostTestKit.idleLooper(activity.mainLooper)

        expect(closeCount).toEqual(0)
        expect(dialogImpl.currentDialog === initialDialog).toBe(true)
        expect(initialDialog.isShowing).toBe(true)
        expect(dialog.isWindowShown).toBe(true)
        expect(dialog.isVisible).toBe(true)
        expect(dialogImpl.isVisible()).toBe(true)
        expect(dialogImpl.nativeWidget.androidView?.visibility).toEqual(View.VISIBLE)

        dialog.close()
        AndroidHostTestKit.idleLooper(activity.mainLooper)
        expect(closeCount).toEqual(1)
        controller.pause().stop().destroy()
    }

    it("standaloneDialogOpenResolvesNativeImplWithoutOwnerWindowOnFirstPass") {
        val context = AndroidHostTestKit.application()
        val factory = AndroidNativeFactory(context)
        GenericUI.initialize(factory)

        val dialog = DialogWindow(title = "Standalone")
        dialog.open()

        expect(dialog.isWindowShown).toBe(true)
        expect(dialog.isVisible).toBe(true)
        expect(dialog.nativeImpl).toBeNotNull()
        dialog.close()
    }

    it("dialogClosableAndDismissOnBackdropClickControlCloseButtonAndCancelableFlags") {
        val controller = AndroidHostTestKit.buildActivity(DialogAndTabHostActivity::class.java).setup()
        val activity = controller.get()
        AndroidHostTestKit.idleLooper(activity.mainLooper)

        val dialog = DialogWindow(title = "Locked").apply {
            isClosable = false
            dismissOnBackdropClick = false
            addChild(Text("Cannot dismiss"))
        }
        dialog.open(activity.activityWindow)
        AndroidHostTestKit.idleLooper(activity.mainLooper)

        val dialogImpl = dialog.nativeImpl as AndroidDialogWindowImpl
        val active = dialogImpl.currentDialog as Dialog
        val closeBtn = dialogImpl.currentCloseButton
        expect(closeBtn).toBeNotNull(); if (closeBtn == null) throw AssertionError("Expected closeBtn")
        expect(closeBtn.visibility).toEqual(View.GONE)
        expect(AndroidHostTestKit.isDialogCancelable(active)).toBe(false)
        expect(AndroidHostTestKit.isDialogCancelableOnTouchOutside(active)).toBe(false)

        dialog.isClosable = true
        AndroidHostTestKit.idleLooper(activity.mainLooper)
        expect(closeBtn.visibility).toEqual(View.VISIBLE)
        expect(AndroidHostTestKit.isDialogCancelable(active)).toBe(true)
        expect(AndroidHostTestKit.isDialogCancelableOnTouchOutside(active)).toBe(false)

        dialog.dismissOnBackdropClick = true
        AndroidHostTestKit.idleLooper(activity.mainLooper)
        expect(AndroidHostTestKit.isDialogCancelable(active)).toBe(true)
        expect(AndroidHostTestKit.isDialogCancelableOnTouchOutside(active)).toBe(true)

        dialog.close()
        AndroidHostTestKit.idleLooper(activity.mainLooper)
        controller.pause().stop().destroy()
    }

    it("topTabMonochromePngIconsRetainBakedDarkThemeTintAfterTintListClearAndSelectionChange") {
        val controller = AndroidHostTestKit.buildActivity(DialogAndTabHostActivity::class.java).setup()
        val activity = controller.get()
        AndroidHostTestKit.idleLooper(activity.mainLooper)

        Application(title = "TabTintDarkTest").setThemeMode(ThemeMode.DARK)
        expect(AndroidViewHandle.isDarkTheme()).toBe(true)

        // Build a 16x16 monochrome black PNG (transparent 2px border + opaque black center).
        val rawBmp = Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888)
        for (y in 0 until 16) {
            for (x in 0 until 16) {
                val inCenter = x in 2..13 && y in 2..13
                rawBmp.setPixel(x, y, if (inCenter) Color.BLACK else Color.TRANSPARENT)
            }
        }
        val pngOut = ByteArrayOutputStream()
        rawBmp.compress(Bitmap.CompressFormat.PNG, 100, pngOut)
        val dataUri = "data:image/png;base64," + Base64.encodeToString(pngOut.toByteArray(), Base64.NO_WRAP)

        val tc = AndroidTabContainerImpl()
        tc.ensureAndroidView(activity)
        val matTabLayout = tc.tabLayout
        expect(matTabLayout).toBeNotNull(); if (matTabLayout == null) throw AssertionError("Expected TabLayout")

        val tab0 = AndroidTabImpl().apply {
            setTitleNative("Library")
            setIconPlacementNative(TabIconPlacement.TOP)
            setTintImageToThemeNative(true)
            setIconSizePxNative(16)
            setIconNative(dataUri)
        }
        val tab1 = AndroidTabImpl().apply {
            setTitleNative("Downloads")
            setIconPlacementNative(TabIconPlacement.TOP)
            setTintImageToThemeNative(true)
            setIconSizePxNative(16)
            setIconNative(dataUri)
        }
        tc.addTabNative(tab0, AndroidContainerImpl(), -1)
        tc.addTabNative(tab1, AndroidContainerImpl(), -1)
        AndroidHostTestKit.idleLooper(activity.mainLooper)

        val icon0 = matTabLayout.getTabAt(0)?.icon
        val icon1 = matTabLayout.getTabAt(1)?.icon
        expect(icon0).toBeNotNull(); if (icon0 == null) throw AssertionError("Expected tab 0 icon")
        expect(icon1).toBeNotNull(); if (icon1 == null) throw AssertionError("Expected tab 1 icon")

        // Simulate TabLayout.TabView.updateTextAndIcon() clearing DrawableCompat tint list.
        DrawableCompat.setTintList(icon0, null)
        DrawableCompat.setTintList(icon1, null)

        val bmp0 = (icon0 as BitmapDrawable).bitmap
        val bmp1 = (icon1 as BitmapDrawable).bitmap
        val cx0 = bmp0.width / 2
        val cy0 = bmp0.height / 2
        expect(bmp0.getPixel(cx0, cy0)).toEqual(0xFFD0BCFF.toInt())
        expect(Color.alpha(bmp0.getPixel(0, 0))).toEqual(0)
        expect(bmp1.getPixel(bmp1.width / 2, bmp1.height / 2)).toEqual(0xFFE3E2E6.toInt())
        expect(Color.alpha(bmp1.getPixel(0, 0))).toEqual(0)

        // Switching selection swaps accent tint to newly selected tab.
        tc.setSelectedTabIndex(1, false)
        AndroidHostTestKit.idleLooper(activity.mainLooper)

        val icon0After = matTabLayout.getTabAt(0)?.icon as BitmapDrawable
        val icon1After = matTabLayout.getTabAt(1)?.icon as BitmapDrawable
        expect(icon0After.bitmap.getPixel(icon0After.bitmap.width / 2, icon0After.bitmap.height / 2))
            .toEqual(0xFFE3E2E6.toInt())
        expect(icon1After.bitmap.getPixel(icon1After.bitmap.width / 2, icon1After.bitmap.height / 2))
            .toEqual(0xFFD0BCFF.toInt())

        // Verify mode/gravity toggles cleanly between FIXED+FILL and SCROLLABLE+START.
        tab0.setIconPlacementNative(TabIconPlacement.START)
        tab1.setIconPlacementNative(TabIconPlacement.START)
        tc.setFullWidthTabsNative(false)
        AndroidHostTestKit.idleLooper(activity.mainLooper)
        expect(matTabLayout.tabMode).toEqual(TabLayout.MODE_SCROLLABLE)
        expect(matTabLayout.tabGravity).toEqual(TabLayout.GRAVITY_START)

        tc.setFullWidthTabsNative(true)
        AndroidHostTestKit.idleLooper(activity.mainLooper)
        expect(matTabLayout.tabMode).toEqual(TabLayout.MODE_FIXED)
        expect(matTabLayout.tabGravity).toEqual(TabLayout.GRAVITY_FILL)

        tc.setFullWidthTabsNative(false)
        AndroidHostTestKit.idleLooper(activity.mainLooper)
        expect(matTabLayout.tabMode).toEqual(TabLayout.MODE_SCROLLABLE)
        expect(matTabLayout.tabGravity).toEqual(TabLayout.GRAVITY_START)

        controller.pause().stop().destroy()
    }

    it("fourEqualWidthTopTabsUseCompactPaddingAndReadableLabelTypography") {
        val controller = AndroidHostTestKit.buildActivity(DialogAndTabHostActivity::class.java).setup()
        val activity = controller.get()
        AndroidHostTestKit.idleLooper(activity.mainLooper)

        val tc = AndroidTabContainerImpl()
        tc.ensureAndroidView(activity)
        tc.setFullWidthTabsNative(true)
        val matTabLayout = tc.tabLayout
        expect(matTabLayout).toBeNotNull(); if (matTabLayout == null) throw AssertionError("Expected TabLayout")

        listOf("Setup", "Handler", "Manager", "Account").forEach { title ->
            val tab = AndroidTabImpl().apply {
                setTitleNative(title)
                setIconPlacementNative(TabIconPlacement.TOP)
            }
            tc.addTabNative(tab, AndroidContainerImpl(), -1)
        }
        AndroidHostTestKit.idleLooper(activity.mainLooper)

        expect(matTabLayout.tabMode).toEqual(TabLayout.MODE_FIXED)
        expect(matTabLayout.tabGravity).toEqual(TabLayout.GRAVITY_FILL)
        val maxHPad = AndroidViewHandle.dpToPx(4)
        val expectedTextPx = android.util.TypedValue.applyDimension(
            android.util.TypedValue.COMPLEX_UNIT_SP,
            12f,
            activity.resources.displayMetrics
        )

        fun findFirstTextView(v: View): android.widget.TextView? {
            if (v is android.widget.TextView) return v
            if (v is android.view.ViewGroup) {
                for (i in 0 until v.childCount) {
                    findFirstTextView(v.getChildAt(i))?.let { return it }
                }
            }
            return null
        }

        for (idx in 0 until 4) {
            val tabView = matTabLayout.getTabAt(idx)?.view
            expect(tabView).toBeNotNull(); if (tabView == null) throw AssertionError("Expected tab view $idx")
            expect(tabView.paddingLeft <= maxHPad).toBe(true)
            expect(tabView.paddingRight <= maxHPad).toBe(true)
            val labelTv = findFirstTextView(tabView)
            expect(labelTv).toBeNotNull(); if (labelTv == null) throw AssertionError("Expected TextView $idx")
            expect(labelTv.isAllCaps).toBe(false)
            expect(labelTv.maxLines).toEqual(1)
            expect(kotlin.math.abs(labelTv.textSize - expectedTextPx) < 0.5f).toBe(true)
        }

        controller.pause().stop().destroy()
    }

    it("fiveEqualWidthTopIconTabsUseStackedFixedFillModeAndCompactFiveTabTypography") {
        val controller = AndroidHostTestKit.buildActivity(DialogAndTabHostActivity::class.java).setup()
        val activity = controller.get()
        AndroidHostTestKit.idleLooper(activity.mainLooper)

        val rawBmp = Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888)
        for (y in 2..13) {
            for (x in 2..13) {
                rawBmp.setPixel(x, y, Color.BLACK)
            }
        }
        val pngOut = ByteArrayOutputStream()
        rawBmp.compress(Bitmap.CompressFormat.PNG, 100, pngOut)
        val dataUri = "data:image/png;base64," + Base64.encodeToString(pngOut.toByteArray(), Base64.NO_WRAP)

        val tc = AndroidTabContainerImpl()
        tc.ensureAndroidView(activity)
        tc.setFullWidthTabsNative(true)
        val matTabLayout = tc.tabLayout
        expect(matTabLayout).toBeNotNull(); if (matTabLayout == null) throw AssertionError("Expected TabLayout")

        val createdTabs = listOf("Visualizer", "Queue", "Artists", "Playlists", "Exit").map { title ->
            AndroidTabImpl().apply {
                setTitleNative(title)
                setIconPlacementNative(TabIconPlacement.TOP)
                setIconSizePxNative(18)
                setIconNative(dataUri)
            }
        }
        createdTabs.forEach { tab ->
            tc.addTabNative(tab, AndroidContainerImpl(), -1)
        }
        AndroidHostTestKit.idleLooper(activity.mainLooper)

        expect(matTabLayout.isInlineLabel).toBe(false)
        expect(matTabLayout.tabMode).toEqual(TabLayout.MODE_FIXED)
        expect(matTabLayout.tabGravity).toEqual(TabLayout.GRAVITY_FILL)

        val maxHPad = AndroidViewHandle.dpToPx(2)
        val expectedTextPx = android.util.TypedValue.applyDimension(
            android.util.TypedValue.COMPLEX_UNIT_SP,
            11f,
            activity.resources.displayMetrics
        )

        fun findFirstTextView(v: View): android.widget.TextView? {
            if (v is android.widget.TextView) return v
            if (v is android.view.ViewGroup) {
                for (i in 0 until v.childCount) {
                    findFirstTextView(v.getChildAt(i))?.let { return it }
                }
            }
            return null
        }

        for (idx in 0 until 5) {
            val tabView = matTabLayout.getTabAt(idx)?.view
            expect(tabView).toBeNotNull(); if (tabView == null) throw AssertionError("Expected tab view $idx")
            expect(tabView.paddingLeft <= maxHPad).toBe(true)
            expect(tabView.paddingRight <= maxHPad).toBe(true)
            val labelTv = findFirstTextView(tabView)
            expect(labelTv).toBeNotNull(); if (labelTv == null) throw AssertionError("Expected TextView $idx")
            expect(labelTv.isAllCaps).toBe(false)
            expect(labelTv.maxLines).toEqual(1)
            expect(kotlin.math.abs(labelTv.textSize - expectedTextPx) < 0.5f).toBe(true)
        }

        // Switching back to START + non-full-width restores inline scrollable tabs.
        createdTabs.forEach { it.setIconPlacementNative(TabIconPlacement.START) }
        tc.setFullWidthTabsNative(false)
        AndroidHostTestKit.idleLooper(activity.mainLooper)
        expect(matTabLayout.isInlineLabel).toBe(true)
        expect(matTabLayout.tabMode).toEqual(TabLayout.MODE_SCROLLABLE)
        expect(matTabLayout.tabGravity).toEqual(TabLayout.GRAVITY_START)

        controller.pause().stop().destroy()
    }
}
