package com.nexustools.genericui.android

import android.content.Context
import android.widget.TextView
import com.nexustools.genericui.component.action.Button
import com.nexustools.genericui.component.action.styled.StyledButton
import com.nexustools.genericui.component.layout.Column
import com.nexustools.genericui.component.shell.Application
import com.nexustools.genericui.component.shell.Window
import com.nexustools.genericui.core.GenericUI
import com.nexustools.genericui.enums.window.WindowState
import com.nexustools.genericui.geometry.Size
import com.nexustools.genericui.res.DataUrlCodec
import com.nexustools.genericui.style.theme.ThemeConfig
import com.nexustools.genericui.tests.android.AndroidHostTestKit
import com.nexustools.knode.jest.dsl.JestSuite
import com.nexustools.knode.jest.dsl.JestSuiteNode
import com.nexustools.knode.jest.dsl.expect
import com.nexustools.knode.jest.dsl.jestSuite
import kotlin.math.roundToInt

@JestSuite
val androidButtonSvgDataUrlAndWindowConfigSuite: JestSuiteNode = jestSuite("AndroidButtonSvgDataUrlAndWindowConfigTest") {
    lateinit var context: Context

    beforeEach {
        Application.current?.dispose()
        GenericUI.activeFactory = null
        GenericUI.defaultThemeConfig = ThemeConfig.DEFAULT
        context = AndroidHostTestKit.application()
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

    it("androidWindowImplGetCurrentWindowConfigurationMatchesSizeDensityAndState") {
        val winImpl = AndroidWindowImpl()
        winImpl.ensureAndroidView(context)
        val density = (winImpl.nativeWidget.androidView?.context?.resources?.displayMetrics?.density?.takeIf { it > 0f }
            ?: AndroidViewHandle.density()).takeIf { it > 0f } ?: 1f

        winImpl.setWindowSize(Size(1080, 2400))
        val cfg = winImpl.getCurrentWindowConfiguration()
        val expectedWidthDp = (1080 / density).roundToInt().coerceAtLeast(1)
        val expectedHeightDp = (2400 / density).roundToInt().coerceAtLeast(1)
        expect(cfg.widthPx).toEqual(1080)
        expect(cfg.heightPx).toEqual(2400)
        expect(cfg.densityScale).toEqual(density)
        expect(cfg.widthDp).toEqual(expectedWidthDp)
        expect(cfg.heightDp).toEqual(expectedHeightDp)
        expect(cfg.smallestScreenWidthDp).toEqual(minOf(expectedWidthDp, expectedHeightDp))
        expect(cfg.windowState).toEqual(WindowState.NORMAL)
        expect(cfg.isFullscreen).toBe(false)

        winImpl.setFullscreen(true)
        val fsCfg = winImpl.getCurrentWindowConfiguration()
        expect(fsCfg.windowState).toEqual(WindowState.FULLSCREEN)
        expect(fsCfg.isFullscreen).toBe(true)

        winImpl.dispose()
    }

    it("androidButtonAndStyledButtonDecodeSvgDataUrlsAndSuppressRawDataTextFallback") {
        val factory = AndroidNativeFactory(context)
        GenericUI.initialize(factory)

        val svgMarkup = "<svg xmlns=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 24 24\"><rect x=\"4\" y=\"4\" width=\"16\" height=\"16\" fill=\"#000\"/></svg>"
        val utf8SvgDataUrl = "data:image/svg+xml;utf8,$svgMarkup"
        val base64SvgDataUrl = DataUrlCodec.encodeUtf8Text(svgMarkup, "image/svg+xml")

        expect(AndroidImageImpl.resolveDrawable(context, utf8SvgDataUrl, null)).toBeNotNull()
        expect(AndroidImageImpl.resolveDrawable(context, base64SvgDataUrl, null)).toBeNotNull()

        val nativeBtn = Button(text = "", icon = utf8SvgDataUrl)
        val styledBtn = StyledButton(text = "", icon = base64SvgDataUrl)
        val win = Window("SvgDataButtonTest").apply {
            setContent(
                Column().apply {
                    addChild(nativeBtn)
                    addChild(styledBtn)
                }
            )
        }
        try {
            win.show(factory)
            AndroidHostTestKit.idleLooper(context.mainLooper)

            val nativeImpl = nativeBtn.nativeImpl as AndroidButtonImpl
            val nativeTv = nativeImpl.nativeWidget.androidView as TextView
            expect(nativeTv.text?.toString() ?: "").toEqual("")
            expect(nativeTv.compoundDrawables[0]).toBeNotNull()

            val styledImpl = styledBtn.nativeImpl as AndroidStyledButtonImpl
            val styledTv = styledImpl.nativeWidget.androidView as TextView
            expect(styledTv.text?.toString() ?: "").toEqual("")
            expect(styledImpl.resolvedStyledIconDrawable).toBeNotNull()

            // Non-decodable data: URI also must never leak raw data: text into button label
            nativeBtn.icon = "data:image/png;base64,not-valid"
            styledBtn.icon = "data:image/png;base64,not-valid"
            AndroidHostTestKit.idleLooper(context.mainLooper)
            expect(nativeTv.text?.toString() ?: "").toEqual("")
            expect(styledTv.text?.toString() ?: "").toEqual("")
        } finally {
            win.dispose()
        }
    }
}
