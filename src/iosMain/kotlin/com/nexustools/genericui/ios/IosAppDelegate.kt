@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class, kotlinx.cinterop.BetaInteropApi::class)

package com.nexustools.genericui.ios

import kotlinx.cinterop.ExportObjCClass
import platform.Foundation.NSData
import platform.Foundation.NSError
import platform.UIKit.UIApplication
import platform.UIKit.UIApplicationDelegateProtocol
import platform.UIKit.UIBackgroundFetchResult
import platform.UIKit.UIResponder
import platform.UIKit.UIWindow

/**
 * Standard iOS `UIApplicationDelegate` driving root `UIWindow` creation and forwarding
 * lifecycle transitions to [IosApplicationImpl.activeInstance] and remote notification
 * callbacks to [IosRemoteNotificationHooks].
 */
@ExportObjCClass
class IosAppDelegate : UIResponder(), UIApplicationDelegateProtocol {
    private var appWindow: UIWindow? = null

    override fun window(): UIWindow? = appWindow

    override fun setWindow(window: UIWindow?) {
        appWindow = window
    }

    override fun application(
        application: UIApplication,
        didFinishLaunchingWithOptions: Map<Any?, *>?
    ): Boolean {
        val window = appWindow ?: UIWindow(frame = UikitEnvironment.mainScreenBounds()).also { appWindow = it }
        UikitEnvironment.registeredKeyWindow = window
        val rootVc = UikitEnvironment.registeredRootViewController ?: GenericUiRootViewController().also {
            UikitEnvironment.registeredRootViewController = it
        }
        window.rootViewController = rootVc
        window.makeKeyAndVisible()
        IosApplicationImpl.pendingStartCallback?.invoke()
        IosApplicationImpl.pendingStartCallback = null
        return true
    }

    override fun applicationDidBecomeActive(application: UIApplication) {
        IosApplicationImpl.activeInstance?.lifecycleBridge?.dispatchStart()
        IosApplicationImpl.activeInstance?.lifecycleBridge?.dispatchResume()
    }

    override fun applicationWillResignActive(application: UIApplication) {
        IosApplicationImpl.activeInstance?.lifecycleBridge?.dispatchPause()
    }

    override fun applicationDidEnterBackground(application: UIApplication) {
        IosApplicationImpl.activeInstance?.lifecycleBridge?.dispatchStop()
    }

    override fun applicationWillTerminate(application: UIApplication) {
        IosApplicationImpl.activeInstance?.lifecycleBridge?.dispatchDestroy()
    }

    override fun applicationDidReceiveMemoryWarning(application: UIApplication) {
        IosApplicationImpl.activeInstance?.lifecycleBridge?.dispatchLowMemoryWarning(1)
    }

    override fun application(
        application: UIApplication,
        didRegisterForRemoteNotificationsWithDeviceToken: NSData
    ) {
        didRegisterForRemoteNotifications(didRegisterForRemoteNotificationsWithDeviceToken)
    }

    override fun application(
        application: UIApplication,
        didFailToRegisterForRemoteNotificationsWithError: NSError
    ) {
        didFailToRegisterForRemoteNotifications(didFailToRegisterForRemoteNotificationsWithError)
    }

    override fun application(
        application: UIApplication,
        didReceiveRemoteNotification: Map<Any?, *>,
        fetchCompletionHandler: (UIBackgroundFetchResult) -> Unit
    ) {
        didReceiveRemoteNotification(didReceiveRemoteNotification) { hasNewData ->
            fetchCompletionHandler(
                if (hasNewData) {
                    UIBackgroundFetchResult.UIBackgroundFetchResultNewData
                } else {
                    UIBackgroundFetchResult.UIBackgroundFetchResultNoData
                }
            )
        }
    }

    companion object {
        fun didRegisterForRemoteNotifications(deviceToken: NSData) {
            IosRemoteNotificationHooks.notifyRegisteredForRemoteNotifications(
                UikitEnvironment.nsDataToBytes(deviceToken)
            )
        }

        fun didFailToRegisterForRemoteNotifications(error: NSError) {
            val msg = error.localizedDescription.ifBlank {
                "Remote notification registration failed (${error.code})"
            }
            IosRemoteNotificationHooks.notifyFailedToRegisterForRemoteNotifications(msg)
        }

        fun didReceiveRemoteNotification(
            userInfo: Map<Any?, *>,
            completionHandler: (Boolean) -> Unit
        ) {
            val normalized = LinkedHashMap<String, Any?>(userInfo.size)
            for ((k, v) in userInfo) {
                val key = k?.toString() ?: continue
                normalized[key] = v
            }
            IosRemoteNotificationHooks.notifyReceivedRemoteNotification(normalized, completionHandler)
        }
    }
}
