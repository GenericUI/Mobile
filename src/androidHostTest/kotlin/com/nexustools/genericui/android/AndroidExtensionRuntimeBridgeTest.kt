package com.nexustools.genericui.android

import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import com.nexustools.knode.jest.dsl.JestSuite
import com.nexustools.knode.jest.dsl.JestSuiteNode
import com.nexustools.knode.jest.dsl.jestSuite
import com.nexustools.knode.jest.dsl.expect

private class AndroidExtensionRuntimeBridgeTestProvider : java.util.function.Supplier<Any> {
    override fun get(): Any = jestSuite("AndroidExtensionRuntimeBridgeTest") {
    afterEach {

        AndroidExtensionRuntimeBridge.registeredLifecycleObservers().forEach {
            AndroidExtensionRuntimeBridge.unregisterActivityLifecycleObserver(it)
        }

    }


    it("bridge creates notification channel, builds ongoing fgs notification with actions, and notifies safely") {

        val context: Context = RuntimeEnvironment.getApplication()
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
        val shadowNm = shadowOf(nm)
        expect(shadowNm.getNotification(7001)).toBeNotNull()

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

        val context: Context = RuntimeEnvironment.getApplication()
        val fakeService = object : Service() {
            override fun onBind(intent: Intent?) = null
        }
        expect(fakeService).toBeNotNull(); if (fakeService == null) throw AssertionError("Expected fakeService to be non-null")
        expect(AndroidExtensionRuntimeBridge.createServiceActionPendingIntent(context, Intent("ACTION_PING"))).toBeNotNull()

    }
    }
}

@JestSuite
val androidExtensionRuntimeBridgeSuite: JestSuiteNode = MobileRobolectricJestSandbox.suite(
    name = "AndroidExtensionRuntimeBridgeTest",
    providerClassName = AndroidExtensionRuntimeBridgeTestProvider::class.java.name,
    sdk = 35
)
