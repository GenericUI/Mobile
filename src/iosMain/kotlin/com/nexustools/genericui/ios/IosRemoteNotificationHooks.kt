package com.nexustools.genericui.ios

/**
 * SPI-neutral iOS remote notification hook surface bridged from [IosAppDelegate] and the
 * generated SwiftUI `UIApplicationDelegateAdaptor`.
 */
object IosRemoteNotificationHooks {

    var onDidRegisterForRemoteNotifications: ((ByteArray) -> Unit)? = null
    var onDidFailToRegisterForRemoteNotifications: ((String) -> Unit)? = null
    var onDidReceiveRemoteNotification: ((Map<String, Any?>, (Boolean) -> Unit) -> Unit)? = null

    fun notifyRegisteredForRemoteNotifications(deviceTokenBytes: ByteArray) {
        onDidRegisterForRemoteNotifications?.invoke(deviceTokenBytes)
    }

    fun notifyFailedToRegisterForRemoteNotifications(errorMessage: String) {
        onDidFailToRegisterForRemoteNotifications?.invoke(errorMessage)
    }

    fun notifyReceivedRemoteNotification(
        userInfo: Map<String, Any?>,
        completionHandler: (Boolean) -> Unit
    ) {
        val handler = onDidReceiveRemoteNotification
        if (handler != null) {
            handler.invoke(userInfo, completionHandler)
        } else {
            completionHandler(false)
        }
    }
}
