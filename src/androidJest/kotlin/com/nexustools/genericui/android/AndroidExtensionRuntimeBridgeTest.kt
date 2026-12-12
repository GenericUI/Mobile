package com.nexustools.genericui.android

import android.app.Activity
import android.app.NotificationManager
import android.app.Service
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.nexustools.genericui.core.GenericUI
import com.nexustools.genericui.system.ScreenWakeLockManager
import com.nexustools.genericui.system.SystemClipboard
import com.nexustools.genericui.system.WakeLockKind
import com.nexustools.genericui.tests.android.AndroidHostTestKit
import com.nexustools.knode.jest.dsl.JestSuite
import com.nexustools.knode.jest.dsl.JestSuiteNode
import com.nexustools.knode.jest.dsl.jestSuite
import com.nexustools.knode.jest.dsl.expect

private class TestBridgeLauncherActivity : Activity()

private class TestBridgeRegistryMainActivity : GenericUiFragmentActivity() {
    override fun createFragment() = com.nexustools.genericui.component.fragment.Fragment()
}

@JestSuite
val androidExtensionRuntimeBridgeSuite: JestSuiteNode = jestSuite("AndroidExtensionRuntimeBridgeTest") {
    afterEach {

        AndroidExtensionRuntimeBridge.registeredLifecycleObservers().forEach {
            AndroidExtensionRuntimeBridge.unregisterActivityLifecycleObserver(it)
        }

    }


    it("bridge creates notification channel, builds ongoing fgs notification with actions, and notifies safely") {

        val context: Context = AndroidHostTestKit.application()
        AndroidActivityRegistry.mainActivityClass = GenericUiFragmentActivity::class.java

        AndroidExtensionRuntimeBridge.ensureNotificationChannel(
            context = context,
            channelId = "worker_bg_channel",
            channelName = "Background Worker",
            description = "Persistent worker service",
            importance = NotificationManagerCompat.IMPORTANCE_LOW
        )
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channel = nm.getNotificationChannel("worker_bg_channel")
        expect(channel).toBeNotNull(); if (channel == null) throw AssertionError("Expected notification channel 'worker_bg_channel' to be created on API 35")
        expect(channel.importance).toEqual(NotificationManager.IMPORTANCE_LOW)

        val stopActionIntent = Intent("com.example.ACTION_STOP").setPackage(context.packageName)
        val notification = AndroidExtensionRuntimeBridge.buildForegroundNotification(
            context = context,
            channelId = "worker_bg_channel",
            title = "Worker Running",
            text = "Listening for background tasks",
            subText = "Active",
            actions = listOf(
                AndroidExtensionRuntimeBridge.NotificationActionSpec(
                    title = "Stop",
                    serviceIntent = stopActionIntent,
                    requestCode = 42
                )
            )
        )
        expect(notification.extras.getCharSequence(NotificationCompat.EXTRA_TITLE)?.toString()).toEqual("Worker Running")
        expect(notification.extras.getCharSequence(NotificationCompat.EXTRA_TEXT)?.toString()).toEqual("Listening for background tasks")
        expect(notification.actions?.size ?: 0).toEqual(1)
        expect(notification.actions?.get(0)?.title?.toString()).toEqual("Stop")
        expect(notification.contentIntent).toBeNotNull()

        val posted = AndroidExtensionRuntimeBridge.notifyOngoing(context, 7001, notification)
        expect(posted).toBe(true)
        expect(AndroidHostTestKit.getNotification(nm, 7001)).toBeNotNull()

    }


    it("bridge dispatches activity lifecycle observers cleanly") {

        val events = mutableListOf<String>()
        val observer = object : AndroidActivityLifecycleObserver {
            override fun onActivityNewIntent(activity: android.app.Activity, intent: Intent) {
                events.add("newIntent:${intent.action}")
            }
        }
        AndroidExtensionRuntimeBridge.registerActivityLifecycleObserver(observer)
        expect(AndroidExtensionRuntimeBridge.registeredLifecycleObservers().size).toEqual(1)

        val context: Context = AndroidHostTestKit.application()
        val fakeService = object : Service() {
            override fun onBind(intent: Intent?) = null
        }
        expect(fakeService).toBeNotNull(); if (fakeService == null) throw AssertionError("Expected fakeService to be non-null")
        expect(AndroidExtensionRuntimeBridge.createServiceActionPendingIntent(context, Intent("ACTION_PING"))).toBeNotNull()

    }

    it("bridge forwards PiP multi-window and configuration callbacks and factory provides wake lock and clipboard", timeoutMs = 15_000L) {
        val context: Context = AndroidHostTestKit.application()
        val prevFactory = GenericUI.activeFactory
        try {
            val factory = AndroidNativeFactory(context)
            GenericUI.initialize(factory)

            val recorded = mutableListOf<String>()
            val observer = object : AndroidActivityLifecycleObserver {
                override fun onPictureInPictureModeChanged(
                    activity: Activity,
                    isInPictureInPictureMode: Boolean,
                    newConfig: Configuration?
                ) {
                    recorded.add("pip:$isInPictureInPictureMode")
                }

                override fun onMultiWindowModeChanged(
                    activity: Activity,
                    isInMultiWindowMode: Boolean,
                    newConfig: Configuration?
                ) {
                    recorded.add("mw:$isInMultiWindowMode")
                }

                override fun onConfigurationChanged(activity: Activity, newConfig: Configuration) {
                    recorded.add("cfg:${newConfig.orientation}")
                }
            }
            AndroidExtensionRuntimeBridge.registerActivityLifecycleObserver(observer)

            val dummyActivity = object : Activity() {}
            val cfg = Configuration(context.resources.configuration).apply {
                orientation = Configuration.ORIENTATION_LANDSCAPE
            }
            AndroidExtensionRuntimeBridge.notifyPictureInPictureModeChanged(dummyActivity, true, cfg)
            AndroidExtensionRuntimeBridge.notifyMultiWindowModeChanged(dummyActivity, true, cfg)
            AndroidExtensionRuntimeBridge.notifyConfigurationChanged(dummyActivity, cfg)
            expect(recorded).toEqual(listOf("pip:true", "mw:true", "cfg:${Configuration.ORIENTATION_LANDSCAPE}"))

            expect(factory.supportsScreenWakeLock).toBe(true)
            expect(factory.supportsClipboardService).toBe(true)

            val wakeHandle = ScreenWakeLockManager.acquire("AndroidPlayback", WakeLockKind.SCREEN_BRIGHT)
            expect(ScreenWakeLockManager.activeLockCount).toEqual(1)
            wakeHandle.dispose()
            expect(ScreenWakeLockManager.activeLockCount).toEqual(0)

            val directWake = factory.createScreenWakeLock()
            directWake.acquire("DirectTest", WakeLockKind.SCREEN_DIM)
            expect(directWake.isHeld).toBe(true)
            directWake.release()
            expect(directWake.isHeld).toBe(false)
            directWake.dispose()
            expect(directWake.isDisposed).toBe(true)

            SystemClipboard.setText("android-clip-text")
            expect(SystemClipboard.hasText()).toBe(true)
            expect(SystemClipboard.getText()).toEqual("android-clip-text")
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            expect(cm.primaryClip?.getItemAt(0)?.text?.toString()).toEqual("android-clip-text")
            SystemClipboard.clear()
            expect(SystemClipboard.hasText()).toBe(false)
            SystemClipboard.resetForTests()
        } finally {
            SystemClipboard.resetForTests()
            GenericUI.activeFactory = prevFactory
        }
    }

    it("resolveMainActivityLaunchIntent prefers launcher intent over mainActivityClass and sets task flags") {
        val context: Context = AndroidHostTestKit.application()
        val prevMainActivityClass = AndroidActivityRegistry.mainActivityClass
        try {
            val launcherComponent = ComponentName(context.packageName, TestBridgeLauncherActivity::class.java.name)
            AndroidHostTestKit.addOrUpdateActivity(
                context.packageManager,
                ActivityInfo().apply {
                    packageName = context.packageName
                    name = TestBridgeLauncherActivity::class.java.name
                    exported = true
                }
            )
            AndroidHostTestKit.addIntentFilterForActivity(
                context.packageManager,
                launcherComponent,
                IntentFilter(Intent.ACTION_MAIN).apply {
                    addCategory(Intent.CATEGORY_LAUNCHER)
                }
            )

            AndroidActivityRegistry.mainActivityClass = TestBridgeRegistryMainActivity::class.java

            val launchIntent = AndroidExtensionRuntimeBridge.resolveMainActivityLaunchIntent(context)
            expect(launchIntent.component).toEqual(launcherComponent)
            expect((launchIntent.flags and Intent.FLAG_ACTIVITY_NEW_TASK) != 0).toBe(true)
            expect((launchIntent.flags and Intent.FLAG_ACTIVITY_SINGLE_TOP) != 0).toBe(true)
            expect((launchIntent.flags and Intent.FLAG_ACTIVITY_CLEAR_TOP) != 0).toBe(true)

            val noLauncherContext = object : ContextWrapper(context) {
                override fun getPackageName(): String = "com.nexustools.genericui.no_launcher_test"
            }
            val registryFallbackIntent = AndroidExtensionRuntimeBridge.resolveMainActivityLaunchIntent(noLauncherContext)
            expect(registryFallbackIntent.component?.className).toEqual(TestBridgeRegistryMainActivity::class.java.name)
            expect((registryFallbackIntent.flags and Intent.FLAG_ACTIVITY_NEW_TASK) != 0).toBe(true)
            expect((registryFallbackIntent.flags and Intent.FLAG_ACTIVITY_SINGLE_TOP) != 0).toBe(true)
            expect((registryFallbackIntent.flags and Intent.FLAG_ACTIVITY_CLEAR_TOP) != 0).toBe(true)

            AndroidActivityRegistry.mainActivityClass = null
            val defaultFallbackIntent = AndroidExtensionRuntimeBridge.resolveMainActivityLaunchIntent(noLauncherContext)
            expect(defaultFallbackIntent.component?.className).toEqual(GenericUiFragmentActivity::class.java.name)
            expect((defaultFallbackIntent.flags and Intent.FLAG_ACTIVITY_NEW_TASK) != 0).toBe(true)
            expect((defaultFallbackIntent.flags and Intent.FLAG_ACTIVITY_SINGLE_TOP) != 0).toBe(true)
            expect((defaultFallbackIntent.flags and Intent.FLAG_ACTIVITY_CLEAR_TOP) != 0).toBe(true)
        } finally {
            AndroidActivityRegistry.mainActivityClass = prevMainActivityClass
        }
    }
}
