package com.nexustools.genericui.android

import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.util.Base64
import android.view.ViewGroup
import android.widget.ImageView as AndroidWidgetImageView
import android.widget.Spinner
import android.widget.TextView
import com.nexustools.genericui.component.content.ImageView
import com.nexustools.genericui.component.dialog.DialogWindow
import com.nexustools.genericui.component.form.Select
import com.nexustools.genericui.component.form.SelectOption
import com.nexustools.genericui.component.fragment.Fragment
import com.nexustools.genericui.component.layout.VStack
import com.nexustools.genericui.component.layout.styled.StyledContainer
import com.nexustools.genericui.component.shell.Application
import com.nexustools.genericui.component.tabs.Tab
import com.nexustools.genericui.component.tabs.TabContainer
import com.nexustools.genericui.component.typography.Text
import com.nexustools.genericui.core.GenericUI
import com.nexustools.genericui.core.GenericUiAppDescriptor
import com.nexustools.genericui.enums.ui.ThemeMode
import com.nexustools.genericui.style.color.BootstrapColorPalette
import com.nexustools.genericui.style.color.RgbaColor
import com.nexustools.genericui.style.css.CompiledStyleRule
import com.nexustools.genericui.style.css.CssStyleSheet
import com.nexustools.genericui.style.css.PrecompiledStyleSheet
import com.nexustools.genericui.style.theme.SystemThemeDetector
import com.nexustools.genericui.style.theme.ThemeColorSet
import com.nexustools.genericui.style.theme.ThemeConfig
import com.nexustools.knode.jest.dsl.JestSuite
import com.nexustools.knode.jest.dsl.JestSuiteNode
import com.nexustools.knode.jest.dsl.expect
import com.nexustools.knode.jest.dsl.jestSuite
import com.nexustools.genericui.tests.android.AndroidHostTestKit
import java.io.ByteArrayOutputStream

private object ThemeSwitchFixtures {
    val LIGHT_PRIMARY = RgbaColor(29, 78, 216, 255)
    val LIGHT_SURFACE = RgbaColor(255, 255, 255, 255)
    val LIGHT_BACKGROUND = RgbaColor(244, 246, 250, 255)
    val LIGHT_ON_SURFACE = RgbaColor(20, 23, 31, 255)

    val DARK_PRIMARY = RgbaColor(154, 184, 247, 255)
    val DARK_SURFACE = RgbaColor(30, 31, 37, 255)
    val DARK_BACKGROUND = RgbaColor(18, 19, 24, 255)
    val DARK_ON_SURFACE = RgbaColor(236, 239, 244, 255)

    val TEST_SWITCH_THEME_CONFIG = ThemeConfig(
        lightColors = ThemeColorSet(
            primary = LIGHT_PRIMARY,
            background = LIGHT_BACKGROUND,
            surface = LIGHT_SURFACE,
            onBackground = LIGHT_ON_SURFACE,
            onSurface = LIGHT_ON_SURFACE
        ),
        darkColors = ThemeColorSet(
            primary = DARK_PRIMARY,
            background = DARK_BACKGROUND,
            surface = DARK_SURFACE,
            onBackground = DARK_ON_SURFACE,
            onSurface = DARK_ON_SURFACE
        )
    )

    fun buildPngDataUri(): String {
        val bmp = Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888)
        for (y in 2..13) {
            for (x in 2..13) {
                bmp.setPixel(x, y, Color.BLACK)
            }
        }
        val out = ByteArrayOutputStream()
        bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
        return "data:image/png;base64," + Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
    }
}

private class ThemeSwitchHostActivity : GenericUiFragmentActivity() {
    val tabContainer = TabContainer()
    val select = Select(
        options = listOf(
            SelectOption("dept1", "Department A"),
            SelectOption("dept2", "Department B")
        ),
        selectedValue = "dept1"
    )
    val styledBox = StyledContainer().apply {
        addClass("theme-box")
    }
    val iconImage = ImageView(sourceUrl = ThemeSwitchFixtures.buildPngDataUri()).apply {
        setMonocolorThemeRecolor(true)
    }

    override fun createFragment(): Fragment = Fragment().apply {
        pageTitle = "Theme Host"
        tabContainer.addTab(
            Tab(tabId = "setup", title = "Setup"),
            content = VStack().apply {
                addChild(select)
                addChild(styledBox)
                addChild(iconImage)
            }
        )
        tabContainer.addTab(
            Tab(tabId = "account", title = "Account"),
            content = Text("Account Tab")
        )
        addChild(tabContainer)
    }
}

@JestSuite
val androidLightDarkThemeSwitchingSuite: JestSuiteNode = jestSuite("AndroidLightDarkThemeSwitchingTest") {
    beforeEach {
        Application.current?.dispose()
        GenericUI.activeFactory = null
        GenericUI.defaultThemeConfig = ThemeSwitchFixtures.TEST_SWITCH_THEME_CONFIG
        SystemThemeDetector.notifySystemThemeChanged(ThemeMode.LIGHT)
        AndroidViewHandle.activeContext = null
        AndroidPreferenceStoreImpl.applicationContext = null
        AndroidFileBrowserDialogImpl.activeHostActivity = null
        AndroidActivityRegistry.clear()
    }

    afterEach {
        Application.current?.dispose()
        GenericUI.activeFactory = null
        GenericUI.defaultThemeConfig = ThemeConfig.DEFAULT
        SystemThemeDetector.notifySystemThemeChanged(ThemeMode.LIGHT)
        AndroidViewHandle.activeContext = null
        AndroidPreferenceStoreImpl.applicationContext = null
        AndroidFileBrowserDialogImpl.activeHostActivity = null
        AndroidActivityRegistry.clear()
    }

    it("runtimeConfigurationNightModeFlipUpdatesActivityTabsSelectDialogStyledBoxAndImage") {
        val rawCss = """
            .theme-box { background-color: #FFFFFF; border-color: #D6DCE8; border-width: 1px; color: #14171F; }
            [data-bs-theme="dark"] .theme-box { background-color: #1E1F25; border-color: #383B44; border-width: 1px; color: #ECEFF4; }
            .dlg-card { background-color: #F4F6FA; color: #14171F; }
            [data-bs-theme="dark"] .dlg-card { background-color: #1E1F25; color: #ECEFF4; }
        """.trimIndent()
        val sheet = object : PrecompiledStyleSheet {
            override val name: String = "TestSwitchCss"
            override val sourcePath: String = "test-switch.css"
            override val cssResourcePath: String = "test-switch.css"
            override val rawCss: String = rawCss
            override val compiledRules: List<CompiledStyleRule> = emptyList()
            override val styleSheet: CssStyleSheet = CssStyleSheet.parse(rawCss)
        }
        AndroidLauncher.initialize(
            GenericUiAppDescriptor(
                appId = "com.nexustools.genericui.test.themeswitch",
                appName = "ThemeSwitchTest",
                themeMode = "auto",
                themeConfig = ThemeSwitchFixtures.TEST_SWITCH_THEME_CONFIG,
                precompiledStyleSheetInstaller = { app -> app.addStyleSheet(sheet) }
            )
        )

        val controller = AndroidHostTestKit.buildActivity(ThemeSwitchHostActivity::class.java).setup()
        val activity = controller.get()
        AndroidHostTestKit.idleLooper(activity.mainLooper)

        fun dispatchNightMode(nightBits: Int) {
            val cfg = activity.resources.configuration
            cfg.uiMode = (cfg.uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or nightBits
            activity.onConfigurationChanged(Configuration(cfg))
            AndroidHostTestKit.idleLooper(activity.mainLooper)
        }

        val app = Application.current
        expect(app).toBeNotNull()
        if (app == null) throw AssertionError("Expected active Application")

        app.setThemeConfig(ThemeSwitchFixtures.TEST_SWITCH_THEME_CONFIG)
        app.addStyleSheet(sheet)
        app.setThemeMode(ThemeMode.AUTO)
        dispatchNightMode(Configuration.UI_MODE_NIGHT_NO)

        expect(app.getResolvedTheme()).toEqual(ThemeMode.LIGHT)
        expect(AndroidViewHandle.isDarkTheme()).toBe(false)
        expect((activity.rootLayout?.background as? ColorDrawable)?.color).toEqual(ThemeSwitchFixtures.LIGHT_BACKGROUND.toArgbInt())
        expect((activity.toolbarView?.background as? ColorDrawable)?.color).toEqual(ThemeSwitchFixtures.LIGHT_SURFACE.toArgbInt())

        // TabContainer reflects Light theme
        val tabImpl = activity.tabContainer.nativeImpl as AndroidTabContainerImpl
        val tabLayout = tabImpl.tabLayout!!
        expect((tabLayout.background as? ColorDrawable)?.color).toEqual(ThemeSwitchFixtures.LIGHT_SURFACE.toArgbInt())
        expect(
            tabLayout.tabTextColors?.getColorForState(intArrayOf(android.R.attr.state_selected), 0)
        ).toEqual(ThemeSwitchFixtures.LIGHT_PRIMARY.toArgbInt())

        // Select reflects Light theme
        val selectImpl = activity.select.nativeImpl as AndroidSelectImpl
        val spinner = selectImpl.nativeWidget.androidView as Spinner
        val lightSelectedView = spinner.adapter.getView(0, null, spinner) as TextView
        val lightDropdownView = spinner.adapter.getDropDownView(0, null, spinner) as TextView
        expect(lightSelectedView.currentTextColor).toEqual(ThemeSwitchFixtures.LIGHT_ON_SURFACE.toArgbInt())
        expect((lightDropdownView.background as? ColorDrawable)?.color).toEqual(ThemeSwitchFixtures.LIGHT_SURFACE.toArgbInt())
        expect((spinner.popupBackground as? ColorDrawable)?.color).toEqual(ThemeSwitchFixtures.LIGHT_SURFACE.toArgbInt())

        // StyledContainer reflects Light stylesheet rule
        val styledImpl = activity.styledBox.nativeImpl as AndroidStyledContainerImpl
        expect(activity.styledBox.computedStyle?.backgroundColor).toEqual(RgbaColor(255, 255, 255, 255))
        expect(styledImpl.getStyledVisuals().backgroundColor).toEqual(RgbaColor(255, 255, 255, 255))

        // Monocolor ImageView reflects Light tint
        val imgImpl = activity.iconImage.nativeImpl as AndroidImageImpl
        val androidIv = imgImpl.nativeWidget.androidView as AndroidWidgetImageView
        expect(androidIv.imageTintList?.defaultColor).toEqual(0xFF1C1B1F.toInt())

        // Open DialogWindow and confirm initial Light styling
        val dialogCard = StyledContainer().apply { addClass("dlg-card") }
        val dialog = DialogWindow(title = "Theme Dialog").apply {
            addChild(dialogCard)
        }
        dialog.open(activity.activityWindow)
        AndroidHostTestKit.idleLooper(activity.mainLooper)
        val dialogImpl = dialog.nativeImpl as AndroidDialogWindowImpl
        val dialogRoot = dialogImpl.currentCloseButton?.parent?.parent as? ViewGroup
        expect(dialogRoot).toBeNotNull()
        expect(dialogCard.computedStyle?.backgroundColor).toEqual(ThemeSwitchFixtures.LIGHT_BACKGROUND)
        expect(dialogImpl.currentDialog?.isShowing).toBe(true)

        // Flip OS uiMode -> DARK
        dispatchNightMode(Configuration.UI_MODE_NIGHT_YES)

        expect(app.getResolvedTheme()).toEqual(ThemeMode.DARK)
        expect(AndroidViewHandle.isDarkTheme()).toBe(true)
        expect((activity.rootLayout?.background as? ColorDrawable)?.color).toEqual(ThemeSwitchFixtures.DARK_BACKGROUND.toArgbInt())
        expect((activity.toolbarView?.background as? ColorDrawable)?.color).toEqual(ThemeSwitchFixtures.DARK_SURFACE.toArgbInt())
        expect((tabLayout.background as? ColorDrawable)?.color).toEqual(ThemeSwitchFixtures.DARK_SURFACE.toArgbInt())
        expect(
            tabLayout.tabTextColors?.getColorForState(intArrayOf(android.R.attr.state_selected), 0)
        ).toEqual(ThemeSwitchFixtures.DARK_PRIMARY.toArgbInt())

        val darkSelectedView = spinner.adapter.getView(0, null, spinner) as TextView
        val darkDropdownView = spinner.adapter.getDropDownView(0, null, spinner) as TextView
        expect(darkSelectedView.currentTextColor).toEqual(ThemeSwitchFixtures.DARK_ON_SURFACE.toArgbInt())
        expect((darkDropdownView.background as? ColorDrawable)?.color).toEqual(ThemeSwitchFixtures.DARK_SURFACE.toArgbInt())
        expect((spinner.popupBackground as? ColorDrawable)?.color).toEqual(ThemeSwitchFixtures.DARK_SURFACE.toArgbInt())

        expect(activity.styledBox.computedStyle?.backgroundColor).toEqual(ThemeSwitchFixtures.DARK_SURFACE)
        expect(styledImpl.getStyledVisuals().backgroundColor).toEqual(ThemeSwitchFixtures.DARK_SURFACE)
        expect(dialogCard.computedStyle?.backgroundColor).toEqual(ThemeSwitchFixtures.DARK_SURFACE)
        expect((dialogCard.nativeImpl as AndroidStyledContainerImpl).getStyledVisuals().backgroundColor).toEqual(ThemeSwitchFixtures.DARK_SURFACE)
        expect(androidIv.imageTintList?.defaultColor).toEqual(0xFFECEFF4.toInt())

        // Flip OS uiMode back -> LIGHT (ensures no dark residue lingers)
        dispatchNightMode(Configuration.UI_MODE_NIGHT_NO)

        expect(app.getResolvedTheme()).toEqual(ThemeMode.LIGHT)
        expect(AndroidViewHandle.isDarkTheme()).toBe(false)
        expect((activity.rootLayout?.background as? ColorDrawable)?.color).toEqual(ThemeSwitchFixtures.LIGHT_BACKGROUND.toArgbInt())
        expect((tabLayout.background as? ColorDrawable)?.color).toEqual(ThemeSwitchFixtures.LIGHT_SURFACE.toArgbInt())
        expect(
            tabLayout.tabTextColors?.getColorForState(intArrayOf(android.R.attr.state_selected), 0)
        ).toEqual(ThemeSwitchFixtures.LIGHT_PRIMARY.toArgbInt())

        val revertedSelectedView = spinner.adapter.getView(0, null, spinner) as TextView
        expect(revertedSelectedView.currentTextColor).toEqual(ThemeSwitchFixtures.LIGHT_ON_SURFACE.toArgbInt())
        expect((spinner.popupBackground as? ColorDrawable)?.color).toEqual(ThemeSwitchFixtures.LIGHT_SURFACE.toArgbInt())

        expect(activity.styledBox.computedStyle?.backgroundColor).toEqual(RgbaColor(255, 255, 255, 255))
        expect(styledImpl.getStyledVisuals().backgroundColor).toEqual(RgbaColor(255, 255, 255, 255))
        expect(dialogCard.computedStyle?.backgroundColor).toEqual(ThemeSwitchFixtures.LIGHT_BACKGROUND)
        expect((dialogCard.nativeImpl as AndroidStyledContainerImpl).getStyledVisuals().backgroundColor).toEqual(ThemeSwitchFixtures.LIGHT_BACKGROUND)
        expect(androidIv.imageTintList?.defaultColor).toEqual(0xFF1C1B1F.toInt())

        dialog.close()
        AndroidHostTestKit.idleLooper(activity.mainLooper)
        controller.pause().stop().destroy()
    }
}
