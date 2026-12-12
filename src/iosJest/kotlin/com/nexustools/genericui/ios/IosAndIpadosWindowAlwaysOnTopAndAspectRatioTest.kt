@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package com.nexustools.genericui.ios

import com.nexustools.genericui.component.layout.Container
import com.nexustools.genericui.component.shell.Application
import com.nexustools.genericui.component.shell.Window
import com.nexustools.genericui.core.GenericUI
import com.nexustools.genericui.core.NativeFactory
import com.nexustools.genericui.enums.window.WindowState
import com.nexustools.genericui.geometry.Size
import com.nexustools.genericui.ipados.IpadosNativeFactory
import com.nexustools.genericui.ipados.IpadosWindowImpl
import com.nexustools.genericui.window.WindowAspectRatioHelper
import platform.UIKit.UIWindowLevelAlert
import platform.UIKit.UIWindowLevelNormal
import com.nexustools.knode.jest.dsl.JestSuite
import com.nexustools.knode.jest.dsl.JestSuiteNode
import com.nexustools.knode.jest.dsl.jestSuite

@JestSuite
val iosAndIpadosWindowAlwaysOnTopAndAspectRatioSuite: JestSuiteNode = jestSuite("IosAndIpadosWindowAlwaysOnTopAndAspectRatioTest") {
    var savedActiveFactory: NativeFactory? = null

    beforeEach {

        savedActiveFactory = GenericUI.activeFactory
        Application.current?.dispose()
        UikitEnvironment.registeredKeyWindow = null
        UikitEnvironment.registeredRootViewController = null

    }

    afterEach {

        Application.current?.dispose()
        UikitEnvironment.registeredKeyWindow = null
        UikitEnvironment.registeredRootViewController = null
        GenericUI.activeFactory = savedActiveFactory

    }


    it("iosWindowAppliesWindowLevelAnd16By9ClampExceptInMaximizeAndFullscreen") {

        val impl = IosWindowImpl()
        expect(impl.isAlwaysOnTop()).toBe(false)

        impl.setAlwaysOnTop(true)
        expect(impl.isAlwaysOnTop()).toBe(true)
        impl.showWindow()
        val uiWindow = impl.uiWindow
        expect(uiWindow).toBeNotNull(); if (uiWindow == null) throw AssertionError("Expected uiWindow to be non-null")
        expect(uiWindow.windowLevel).toEqual(UIWindowLevelAlert)

        impl.setAlwaysOnTop(false)
        expect(impl.isAlwaysOnTop()).toBe(false)
        expect(uiWindow.windowLevel).toEqual(UIWindowLevelNormal)

        impl.setWindowSize(Size(1280, 800))
        impl.setAspectRatio(16.0 / 9.0)
        expect(kotlin.math.abs((impl.getAspectRatio() ?: 0.0) - (16.0 / 9.0)) <= (1e-6)).toBe(true)
        expect(impl.getWindowSize()).toEqual(Size(1280, 720))

        impl.setMinWindowSize(Size(640, 360))
        impl.setWindowSize(Size(960, 900))
        expect(impl.getWindowSize()).toEqual(Size(960, 540))

        impl.setWindowState(WindowState.MAXIMIZED)
        impl.setWindowSize(Size(1920, 1200))
        expect(impl.getWindowSize()).toEqual(Size(1920, 1200))

        impl.setWindowState(WindowState.NORMAL)
        expect(WindowAspectRatioHelper.matchesAspectRatio(impl.getWindowSize(), 16.0 / 9.0)).toBe(true)

        impl.setFullscreen(true)
        expect(impl.isFullscreen()).toBe(true)
        impl.setWindowSize(Size(2560, 1600))
        expect(impl.getWindowSize()).toEqual(Size(2560, 1600))

        impl.setFullscreen(false)
        expect(impl.isFullscreen()).toBe(false)
        expect(impl.getWindowState()).toEqual(WindowState.NORMAL)
        expect(WindowAspectRatioHelper.matchesAspectRatio(impl.getWindowSize(), 16.0 / 9.0)).toBe(true)

        impl.setAspectRatio(null)
        expect(impl.getAspectRatio()).toBeNull()
        impl.closeWindow()
        impl.dispose()

    }


    it("ipadosWindowSupportsStageManagerFreeform16By9ClampingAndUnconstrainedFullscreen") {

        val impl = IpadosWindowImpl()
        impl.setMinWindowSize(Size(480, 270))
        impl.setMaxWindowSize(Size(1600, 1000))
        impl.setAlwaysOnTop(true)
        impl.showWindow()
        val uiWindow = impl.uiWindow
        expect(uiWindow).toBeNotNull(); if (uiWindow == null) throw AssertionError("Expected uiWindow to be non-null")
        expect(uiWindow.windowLevel).toEqual(UIWindowLevelAlert)

        impl.setAlwaysOnTop(false)
        expect(uiWindow.windowLevel).toEqual(UIWindowLevelNormal)

        impl.setWindowSize(Size(1280, 800))
        impl.setAspectRatio(16.0 / 9.0)
        expect(impl.getWindowSize()).toEqual(Size(1280, 720))

        // Stage Manager width drag clamps height to 16:9 within maxWindowSize
        impl.notifySceneGeometryChanged(1600, 720)
        expect(impl.getWindowSize()).toEqual(Size(1600, 900))

        // Stage Manager height drag clamps width to 16:9
        impl.notifySceneGeometryChanged(1600, 540)
        expect(impl.getWindowSize()).toEqual(Size(960, 540))

        // Oversized request is clamped to maxWindowSize and 16:9
        impl.setWindowSize(Size(2000, 2000))
        expect(impl.getWindowSize()).toEqual(Size(1600, 900))

        // Maximize & Fullscreen are unconstrained
        impl.setWindowState(WindowState.MAXIMIZED)
        impl.setWindowSize(Size(1920, 1200))
        expect(impl.getWindowSize()).toEqual(Size(1920, 1200))

        impl.setWindowState(WindowState.NORMAL)
        expect(WindowAspectRatioHelper.matchesAspectRatio(impl.getWindowSize(), 16.0 / 9.0)).toBe(true)
        expect(impl.getWindowSize().width <= 1600 && impl.getWindowSize().height <= 1000).toBe(true)

        impl.setFullscreen(true)
        expect(impl.isFullscreen()).toBe(true)
        impl.notifySceneGeometryChanged(2048, 2732)
        expect(impl.getWindowSize()).toEqual(Size(2048, 2732))

        impl.setFullscreen(false)
        expect(impl.isFullscreen()).toBe(false)
        expect(impl.getWindowState()).toEqual(WindowState.NORMAL)
        expect(WindowAspectRatioHelper.matchesAspectRatio(impl.getWindowSize(), 16.0 / 9.0)).toBe(true)

        impl.closeWindow()
        impl.dispose()

    }


    it("commonWindowIntegratesAlwaysOnTopAnd16By9AcrossIosAndIpadosFactories") {

        for (factory in listOf(IosNativeFactory(), IpadosNativeFactory())) {
            GenericUI.initialize(factory)
            val window = Window(title = "Apple Ratio ${factory.backendName}", initialSize = Size(1280, 800))
            window.addChild(Container())
            window.show(factory)

            val impl = window.nativeImpl as IosWindowImpl
            window.setAlwaysOnTop(true)
            expect(window.isAlwaysOnTop).toBe(true)
            expect(impl.isAlwaysOnTop()).toBe(true)
            expect(impl.uiWindow?.windowLevel).toEqual(UIWindowLevelAlert)

            window.setAspectRatio(16, 9)
            expect(window.getWindowSize()).toEqual(Size(1280, 720))
            window.setMinWindowSize(Size(640, 360))
            window.setWindowSize(Size(960, 900))
            expect(window.getWindowSize()).toEqual(Size(960, 540))

            window.setWindowState(WindowState.MAXIMIZED)
            window.setWindowSize(Size(1920, 1200))
            expect(window.getWindowSize()).toEqual(Size(1920, 1200))

            window.restore()
            expect(window.getWindowState()).toEqual(WindowState.NORMAL)
            expect(window.getWindowSize()).toEqual(Size(960, 540))

            window.setFullscreen(true)
            expect(window.isFullscreen()).toBe(true)
            window.setWindowSize(Size(2560, 1600))
            expect(window.getWindowSize()).toEqual(Size(2560, 1600))

            window.setFullscreen(false)
            expect(window.isFullscreen()).toBe(false)
            expect(window.getWindowState()).toEqual(WindowState.NORMAL)
            expect(window.getWindowSize()).toEqual(Size(960, 540))

            window.close()
            window.dispose()
            UikitEnvironment.registeredKeyWindow = null
            UikitEnvironment.registeredRootViewController = null
        }

    }
}
