@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package com.nexustools.genericui.ipados

import com.nexustools.genericui.component.action.Button
import com.nexustools.genericui.component.layout.Column
import com.nexustools.genericui.component.shell.Menu
import com.nexustools.genericui.component.shell.MenuBar
import com.nexustools.genericui.component.shell.MenuItem
import com.nexustools.genericui.component.typography.Text
import com.nexustools.genericui.core.GenericUiAppDescriptor
import com.nexustools.genericui.enums.system.BackendTarget
import com.nexustools.genericui.event.KeyShortcut
import com.nexustools.genericui.geometry.Size
import com.nexustools.genericui.ios.GenericUiRootViewController
import com.nexustools.genericui.ios.IosMenuImpl
import com.nexustools.genericui.ios.IosMenuItemImpl
import com.nexustools.genericui.mobile.layout.MobileAdaptiveFragmentCoordinator
import com.nexustools.genericui.mobile.layout.MobileDeviceFormFactor
import com.nexustools.genericui.mobile.layout.MobileLayoutFactory
import com.nexustools.genericui.window.TitleBar
import kotlinx.cinterop.useContents
import platform.CoreGraphics.CGRectMake
import platform.UIKit.UIMenu
import platform.UIKit.UIPopoverPresentationController
import platform.UIKit.UIView
import platform.UIKit.gestureRecognizers
import platform.UIKit.interactions
import platform.UIKit.keyCommands
import com.nexustools.knode.jest.dsl.JestSuite
import com.nexustools.knode.jest.dsl.JestSuiteNode
import com.nexustools.knode.jest.dsl.jestSuite

@JestSuite
val ipadosBackendSuite: JestSuiteNode = jestSuite("IpadosBackendTest") {

    it("factoryIdentifiesIpadosAndWiresMultiWindowAndMenuCapabilities") {

        val factory = IpadosNativeFactory()
        expect(factory.backendTarget).toEqual(BackendTarget.IPadOS)
        expect(factory.backendName).toEqual("ipados")
        expect(factory.backendTarget.isApple).toBe(true)
        expect(factory.backendTarget.isIosFamily).toBe(true)
        expect(factory.supportsMultipleWindows).toBe(true)
        expect(factory.supportsToolModalWindows).toBe(true)
        expect(factory.supportsSystemMenuBar).toBe(true)
        expect(factory.supportsSystemTray).toBe(false)
        expect(factory.layoutFactory === MobileLayoutFactory).toBe(true)

    }


    it("windowExposesExactTitleCapabilitiesAndBindsNavigationItemGroupsWithoutNavbarMenuBar") {

        val window = IpadosWindowImpl()
        val caps = window.getTitleCapabilities()
        expect(caps.isSupported).toBe(true)
        expect(caps.isEmulated).toBe(false)
        expect(caps.isTitleBarRequired).toBe(false)
        expect(caps.supportsCustomTitleBar).toBe(true)
        expect(caps.supportsCustomComponents).toBe(true)
        expect(caps.supportsLeadingComponents).toBe(true)
        expect(caps.supportsCenterComponents).toBe(true)
        expect(caps.supportsTrailingComponents).toBe(true)
        expect(caps.supportsNavbarMenuBar).toBe(false)
        expect(caps.menuBarRendersAsNavbar).toBe(false)
        expect(caps.menuBarMergesIntoTitleNavbar).toBe(false)
        expect(window.supportsMultiWindow).toBe(true)
        expect(window.supportsNavbarMenuBar).toBe(false)

        window.setMinWindowSize(Size(480, 360))
        window.setMaxWindowSize(Size(1200, 900))
        window.setWindowSize(Size(320, 200))
        expect(window.getWindowSize()).toEqual(Size(480, 360))
        window.setWindowSize(Size(1600, 1200))
        expect(window.getWindowSize()).toEqual(Size(1200, 900))

        val titleBar = TitleBar().apply {
            addLeading(Button(text = "Sidebar"))
            addCenter(Text("Inspector"))
            addTrailing(Button(text = "Share"))
        }
        window.setTitle("iPad Studio")
        window.applyTitleBarInstructions(titleBar)
        window.dispose()

    }


    it("menuBarFeedsIpadosMenuBarBridgeAsUiMenuHierarchy") {

        val menuBar = IpadosMenuBarImpl()
        val fileMenu = IosMenuImpl().apply { setLabel("File") }
        val newWindowItem = IosMenuItemImpl().apply {
            setLabel("New Window")
            setShortcut(KeyShortcut(key = "n", ctrlOrCmd = true))
        }
        fileMenu.addChildNative(newWindowItem, -1)
        menuBar.addChildNative(fileMenu, -1)

        val built = IpadosMenuBarBridge.lastBuiltMenus
        expect(built.size).toEqual(1)
        val firstUiMenu = built.first()
        expect(firstUiMenu.title).toEqual("File")
        expect(firstUiMenu.children.size).toEqual(1)

        val window = IpadosWindowImpl()
        window.setMenuBarNative(menuBar)
        expect(IpadosMenuBarBridge.activeMenuBar === menuBar).toBe(true)
        window.dispose()

    }


    it("pointerKeyboardInstallerRegistersKeyCommandsAndInteractionsAndSlideOverResponsiveSizing") {

        val controller = GenericUiRootViewController()
        IpadosPointerAndKeyboardInstaller.install(controller)
        expect(controller.hostView.gestureRecognizers.isNullOrEmpty()).toBe(false)
        val testView = UIView(frame = CGRectMake(0.0, 0.0, 120.0, 44.0))
        val interaction = IpadosPointerAndKeyboardInstaller.installCursorInteraction(testView)
        if (interaction != null) {
            expect(interaction.view == testView || testView.interactions.isNotEmpty()).toBe(true)
        } else {
            expect(testView.gestureRecognizers.isNullOrEmpty()).toBe(false)
        }

        IpadosPointerAndKeyboardInstaller.registerShortcut(
            controller = controller,
            shortcut = KeyShortcut(key = "k", ctrlOrCmd = true),
            title = "Quick Open"
        ) {}
        expect(controller.keyCommands.isNullOrEmpty()).toBe(false)

        val coordinator = MobileAdaptiveFragmentCoordinator()
        val slideOver = coordinator.evaluateConfiguration(widthPx = 640, heightPx = 1520, densityScale = 2f)
        expect(slideOver.widthPx).toEqual(640)
        expect(slideOver.smallestScreenWidthDp).toEqual(320)
        expect(coordinator.formFactor).toEqual(MobileDeviceFormFactor.PHONE)

        val fullIpad = coordinator.evaluateConfiguration(widthPx = 2048, heightPx = 2732, densityScale = 2f)
        expect(fullIpad.widthPx).toEqual(2048)
        expect(fullIpad.smallestScreenWidthDp).toEqual(1024)
        expect(coordinator.formFactor.isLargeScreen).toBe(true)

    }


    it("ipadosLauncherCreateRootViewControllerReturnsGenericUiRootViewController") {

        val descriptor = GenericUiAppDescriptor(
            appId = "com.nexustools.genericui.ipadosworkspace",
            appName = "IpadosWorkspace",
            windowTitle = "iPadOS Workspace"
        )
        val vc = IpadosLauncher.createRootViewController(descriptor)
        expect(vc is GenericUiRootViewController).toBe(true)
        IpadosLauncher.activeApplication?.dispose()

    }
}
