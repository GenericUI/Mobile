package com.nexustools.genericui.android

import com.nexustools.genericui.exception.SystemTrayUnsupportedException
import com.nexustools.genericui.nativeimpl.shell.ContextMenuNativeImpl
import com.nexustools.genericui.nativeimpl.system.SystemTrayNativeImpl

/**
 * Android [SystemTrayNativeImpl] reporting `isSupported = false` and failing fast with
 * [SystemTrayUnsupportedException] on system tray mutation calls.
 */
internal class AndroidSystemTrayImpl : SystemTrayNativeImpl {
    override val isSupported: Boolean = false
    override var isDisposed: Boolean = false
        private set

    override fun setIcon(iconPathOrUrl: String?) {
        throw SystemTrayUnsupportedException("Android")
    }

    override fun setMacosIcon(iconPathOrUrl: String?) {
        throw SystemTrayUnsupportedException("Android")
    }

    override fun setTooltip(tooltip: String?) {
        throw SystemTrayUnsupportedException("Android")
    }

    override fun setBadgeText(badge: String?) {
        throw SystemTrayUnsupportedException("Android")
    }

    override fun setContextMenu(menuImpl: ContextMenuNativeImpl<*>?) {
        throw SystemTrayUnsupportedException("Android")
    }

    override fun setOnTrayIconClicked(listener: (() -> Unit)?) {
        throw SystemTrayUnsupportedException("Android")
    }

    fun show() {
        throw SystemTrayUnsupportedException("Android")
    }

    fun hide() {
        throw SystemTrayUnsupportedException("Android")
    }

    override fun dispose() {
        isDisposed = true
    }
}
