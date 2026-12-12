package com.nexustools.genericui.android

import android.view.View
import com.nexustools.genericui.component.fragment.Fragment
import com.nexustools.genericui.component.fragment.helper.FragmentHostFragment
import com.nexustools.genericui.component.fragment.helper.FragmentNavigationChromeConfig
import com.nexustools.genericui.component.navigation.BottomNavigationBar
import com.nexustools.genericui.component.shell.Application
import com.nexustools.genericui.component.typography.Text
import com.nexustools.genericui.core.GenericUI
import com.nexustools.genericui.window.TitleBar
import com.nexustools.genericui.tests.android.AndroidHostTestKit
import com.nexustools.knode.jest.dsl.JestSuite
import com.nexustools.knode.jest.dsl.JestSuiteNode
import com.nexustools.knode.jest.dsl.jestSuite
import com.nexustools.knode.jest.dsl.expect

private class ConnectScreenFragment : Fragment() {
    init {
        pageTitle = "Connect"
        addChild(Text("Connect to Server"))
    }
}
private class EpisodeScreenFragment : Fragment() {
    val navBarBottom = BottomNavigationBar().apply {
        addItem("episodes", "Episodes")
        addItem("music", "Music")
    }

    init {
        pageTitle = "Episodes"
        setTitleBar(TitleBar(showWindowTitle = true))
        setBottomNavigationBar(navBarBottom)
        addChild(Text("Episode Library"))
    }
}
private class HostChromeActivity : GenericUiFragmentActivity() {
    val hostFragment: FragmentHostFragment = FragmentHostFragment(
        appTitle = "Caster",
        navigationChrome = FragmentNavigationChromeConfig(
            showBackButton = false,
            showForwardButton = false,
            showNavbarFallback = false
        )
    )

    override fun createFragment(): Fragment = hostFragment
}

@JestSuite
val androidFragmentChromeSyncSuite: JestSuiteNode = jestSuite("AndroidFragmentChromeSyncTest") {
    beforeEach {

        Application.current?.dispose()
        GenericUI.activeFactory = null
        AndroidViewHandle.activeContext = null
        AndroidPreferenceStoreImpl.applicationContext = null
        AndroidFileBrowserDialogImpl.activeHostActivity = null
        AndroidActivityRegistry.clear()

    }

    afterEach {

        Application.current?.dispose()
        GenericUI.activeFactory = null
        AndroidViewHandle.activeContext = null
        AndroidPreferenceStoreImpl.applicationContext = null
        AndroidFileBrowserDialogImpl.activeHostActivity = null
        AndroidActivityRegistry.clear()

    }


    it("fragmentHostSwitchingAndDynamicBottomNavNeverStealsHostedFragmentView") {

        val controller = AndroidHostTestKit.buildActivity(HostChromeActivity::class.java).setup()
        val activity = controller.get()
        AndroidHostTestKit.idleLooper(activity.mainLooper)

        val contentContainer = activity.contentContainer
        expect(contentContainer).toBeNotNull(); if (contentContainer == null) throw AssertionError("Expected contentContainer to be non-null")
        expect(contentContainer.getTag(GenericUiFragmentActivity.TAG_ACTIVITY_CONTENT_HOST)).toEqual(true)

        val hostFragment = activity.hostFragment
        val connectFragment = ConnectScreenFragment()
        hostFragment.setRootFragment(connectFragment)
        AndroidHostTestKit.idleLooper(activity.mainLooper)

        val hostView = (hostFragment.nativeImpl as? AndroidBaseNativeImpl)?.nativeWidget?.androidView
        expect(hostView).toBeNotNull(); if (hostView == null) throw AssertionError("Expected hostView to be non-null")
        expect(contentContainer.childCount).toEqual(1)
        expect(hostView.parent === contentContainer).toBe(true)
        expect(activity.bottomNavigationView?.visibility).toEqual(View.GONE)
        expect(activity.isToolbarInRootLayout).toBe(false)

        val episodeScreen = EpisodeScreenFragment()
        hostFragment.pushFragment(episodeScreen)
        AndroidHostTestKit.idleLooper(activity.mainLooper)

        expect(contentContainer.childCount).toEqual(1)
        expect(hostView.parent === contentContainer).toBe(true)
        expect(activity.bottomNavigationView?.visibility).toEqual(View.VISIBLE)
        expect(activity.bottomNavigationView?.menu?.size()).toEqual(2)
        expect(activity.isToolbarInRootLayout).toBe(true)
        expect(activity.toolbarView?.parent === activity.rootLayout).toBe(true)

        // Mutate BottomNavigationBar dynamically while hosted: fragmentView must stay in contentContainer
        val updatedBottomNav = BottomNavigationBar().apply {
            addItem("episodes", "Episodes")
            addItem("music", "Music")
            addItem("settings", "Settings")
        }
        episodeScreen.setBottomNavigationBar(updatedBottomNav)
        AndroidHostTestKit.idleLooper(activity.mainLooper)

        expect(contentContainer.childCount).toEqual(1)
        expect(hostView.parent === contentContainer).toBe(true)
        expect(activity.bottomNavigationView?.visibility).toEqual(View.VISIBLE)
        expect(activity.bottomNavigationView?.menu?.size()).toEqual(3)

        // Direct native bottom-nav mutation on activityWindowImpl also keeps fragmentView attached
        activity.activityWindowImpl.setBottomNavigationBarNative(updatedBottomNav.ensureNativeImpl())
        AndroidHostTestKit.idleLooper(activity.mainLooper)

        expect(contentContainer.childCount).toEqual(1)
        expect(hostView.parent === contentContainer).toBe(true)

        // Transitioning back clears child chrome while keeping hostView mounted
        expect(hostFragment.popBackStack()).toBe(true)
        AndroidHostTestKit.idleLooper(activity.mainLooper)

        expect(contentContainer.childCount).toEqual(1)
        expect(hostView.parent === contentContainer).toBe(true)
        expect(activity.bottomNavigationView?.visibility).toEqual(View.GONE)
        expect(activity.isToolbarInRootLayout).toBe(false)

        controller.pause().stop().destroy()

    }

    it("setRootFragmentAndWindowTitleAndCloseFromLogicThreadMarshalToMainThread") {
        val controller = AndroidHostTestKit.buildActivity(HostChromeActivity::class.java).setup()
        val activity = controller.get()
        AndroidHostTestKit.idleLooper(activity.mainLooper)

        val hostFragment = activity.hostFragment
        hostFragment.setRootFragment(ConnectScreenFragment())
        AndroidHostTestKit.idleLooper(activity.mainLooper)

        val thrown = java.util.concurrent.atomic.AtomicReference<Throwable?>(null)
        val worker = Thread {
            try {
                hostFragment.setRootFragment(EpisodeScreenFragment())
            } catch (t: Throwable) {
                thrown.set(t)
            }
        }
        worker.start()
        worker.join(5000)

        AndroidHostTestKit.idleLooper(activity.mainLooper)
        expect(thrown.get()).toBeNull()
        expect(activity.title.toString()).toEqual("Caster - Episodes")

        // Verify direct AndroidWindowImpl.setTitle and closeWindow marshal safely off main thread too.
        activity.activityWindowImpl.onChromeMutated = null
        val directWorker = Thread {
            try {
                activity.activityWindowImpl.setTitle("Handler Live Workspace")
                activity.activityWindowImpl.closeWindow()
            } catch (t: Throwable) {
                thrown.set(t)
            }
        }
        directWorker.start()
        directWorker.join(5000)

        AndroidHostTestKit.idleLooper(activity.mainLooper)
        expect(thrown.get()).toBeNull()
        expect(activity.title.toString()).toEqual("Handler Live Workspace")
        expect(activity.isFinishing).toBe(true)

        controller.pause().stop().destroy()
    }
}
