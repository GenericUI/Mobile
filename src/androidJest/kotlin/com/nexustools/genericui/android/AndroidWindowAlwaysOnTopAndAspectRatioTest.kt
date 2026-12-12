package com.nexustools.genericui.android

import com.nexustools.genericui.component.fragment.Fragment
import com.nexustools.genericui.component.layout.Container
import com.nexustools.genericui.component.shell.Application
import com.nexustools.genericui.component.shell.Window
import com.nexustools.genericui.core.GenericUI
import com.nexustools.genericui.core.GenericUiAppDescriptor
import com.nexustools.genericui.core.GenericUiLaunchSequence
import com.nexustools.genericui.core.NativeFactory
import com.nexustools.genericui.enums.window.WindowState
import com.nexustools.genericui.geometry.Size
import com.nexustools.genericui.window.WindowAspectRatioHelper
import com.nexustools.knode.jest.dsl.JestSuite
import com.nexustools.knode.jest.dsl.JestSuiteNode
import com.nexustools.knode.jest.dsl.jestSuite

@JestSuite
val androidWindowAlwaysOnTopAndAspectRatioSuite: JestSuiteNode = jestSuite("AndroidWindowAlwaysOnTopAndAspectRatioTest") {
    var savedActiveFactory: NativeFactory? = null

    beforeEach {

        savedActiveFactory = GenericUI.activeFactory
        Application.current?.dispose()

    }

    afterEach {

        Application.current?.dispose()
        GenericUI.activeFactory = savedActiveFactory

    }


    it("nativeImplTracksAlwaysOnTopAndClamps16By9WhileUnconstrainedInMaximizeAndFullscreen") {

        val impl = AndroidWindowImpl()

        expect(impl.isAlwaysOnTop()).toBe(false)
        expect(impl.nativeWidget.attributes["always-on-top"]).toEqual("false")
        impl.setAlwaysOnTop(true)
        expect(impl.isAlwaysOnTop()).toBe(true)
        expect(impl.nativeWidget.attributes["always-on-top"]).toEqual("true")
        impl.setAlwaysOnTop(false)
        expect(impl.isAlwaysOnTop()).toBe(false)
        expect(impl.nativeWidget.attributes["always-on-top"]).toEqual("false")

        impl.setWindowSize(Size(1280, 800))
        impl.setAspectRatio(16.0 / 9.0)
        expect(kotlin.math.abs((impl.getAspectRatio() ?: 0.0) - (16.0 / 9.0)) <= (1e-6)).toBe(true)
        expect(impl.nativeWidget.attributes["aspect-ratio"]).toEqual((16.0 / 9.0).toString())
        expect(impl.getWindowSize()).toEqual(Size(1280, 720))

        impl.setMinWindowSize(Size(640, 360))
        impl.setWindowSize(Size(960, 900))
        expect(impl.getWindowSize()).toEqual(Size(960, 540))

        impl.setWindowSize(Size(320, 100))
        expect(impl.getWindowSize()).toEqual(Size(640, 360))

        impl.setWindowState(WindowState.MAXIMIZED)
        expect(impl.nativeWidget.attributes["aspect-ratio"]).toBeNull()
        impl.setWindowSize(Size(1920, 1200))
        expect(impl.getWindowSize()).toEqual(Size(1920, 1200))

        impl.setWindowState(WindowState.NORMAL)
        expect(impl.nativeWidget.attributes["aspect-ratio"]).toEqual((16.0 / 9.0).toString())
        expect(WindowAspectRatioHelper.matchesAspectRatio(impl.getWindowSize(), 16.0 / 9.0)).toBe(true)

        impl.setFullscreen(true)
        expect(impl.isFullscreen()).toBe(true)
        expect(impl.nativeWidget.attributes["aspect-ratio"]).toBeNull()
        impl.setWindowSize(Size(2560, 1600))
        expect(impl.getWindowSize()).toEqual(Size(2560, 1600))

        impl.setFullscreen(false)
        expect(impl.isFullscreen()).toBe(false)
        expect(impl.getWindowState()).toEqual(WindowState.NORMAL)
        expect(impl.nativeWidget.attributes["aspect-ratio"]).toEqual((16.0 / 9.0).toString())
        expect(WindowAspectRatioHelper.matchesAspectRatio(impl.getWindowSize(), 16.0 / 9.0)).toBe(true)

        impl.setAspectRatio(null)
        expect(impl.getAspectRatio()).toBeNull()
        expect(impl.nativeWidget.attributes["aspect-ratio"]).toBeNull()
        impl.dispose()

    }


    it("windowAndLaunchSequencePropagateAlwaysOnTopAnd16By9ToAndroidBackend") {

        val factory = AndroidNativeFactory()
        GenericUI.initialize(factory)

        val window = Window(title = "Android Ratio", initialSize = Size(1280, 800))
        window.addChild(Container())
        window.show(factory)

        val impl = window.nativeImpl as AndroidWindowImpl
        window.setAlwaysOnTop(true)
        expect(window.isAlwaysOnTop).toBe(true)
        expect(impl.isAlwaysOnTop()).toBe(true)
        expect(impl.nativeWidget.attributes["always-on-top"]).toEqual("true")

        window.setAspectRatio(16, 9)
        expect(window.getWindowSize()).toEqual(Size(1280, 720))
        window.setMinWindowSize(Size(640, 360))
        window.setWindowSize(Size(960, 900))
        expect(window.getWindowSize()).toEqual(Size(960, 540))

        window.setWindowState(WindowState.MAXIMIZED)
        expect(impl.nativeWidget.attributes["aspect-ratio"]).toBeNull()
        window.setWindowSize(Size(1920, 1200))
        expect(window.getWindowSize()).toEqual(Size(1920, 1200))

        window.restore()
        expect(window.getWindowState()).toEqual(WindowState.NORMAL)
        expect(window.getWindowSize()).toEqual(Size(960, 540))
        expect(impl.nativeWidget.attributes["aspect-ratio"]).toEqual((16.0 / 9.0).toString())

        window.setFullscreen(true)
        expect(window.isFullscreen()).toBe(true)
        expect(impl.nativeWidget.attributes["aspect-ratio"]).toBeNull()
        window.setWindowSize(Size(2560, 1600))
        expect(window.getWindowSize()).toEqual(Size(2560, 1600))

        window.setFullscreen(false)
        expect(window.isFullscreen()).toBe(false)
        expect(window.getWindowState()).toEqual(WindowState.NORMAL)
        expect(window.getWindowSize()).toEqual(Size(960, 540))
        expect(impl.nativeWidget.attributes["aspect-ratio"]).toEqual((16.0 / 9.0).toString())

        window.dispose()

        class DummyAndroidFragment : Fragment()
        val descriptor = GenericUiAppDescriptor(
            appId = "com.example.androidcaster",
            appName = "Android Caster",
            windowTitle = "Android Caster",
            windowWidth = 1280,
            windowHeight = 800,
            windowAlwaysOnTop = true,
            windowAspectRatio = 16.0 / 9.0,
            mainFragmentClass = DummyAndroidFragment::class,
            mainFragmentFactory = { _ -> DummyAndroidFragment() }
        )
        val app = GenericUiLaunchSequence.launch(
            factory = factory,
            descriptor = descriptor,
            isSystemTarget = true
        )
        val mainImpl = (app.mainWindow as Window).nativeImpl as AndroidWindowImpl
        expect(mainImpl.isAlwaysOnTop()).toBe(true)
        expect(mainImpl.nativeWidget.attributes["always-on-top"]).toEqual("true")
        expect(mainImpl.getAspectRatio()).toBeNull()
        app.mainWindow.setAspectRatio(16.0 / 9.0)
        expect(kotlin.math.abs((mainImpl.getAspectRatio() ?: 0.0) - (16.0 / 9.0)) <= (1e-6)).toBe(true)
        app.dispose()

    }
}
