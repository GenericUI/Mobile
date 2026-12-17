package com.nexustools.genericui.ios

import com.nexustools.genericui.exception.SystemTrayUnsupportedException
import com.nexustools.genericui.nativeimpl.shell.ContextMenuNativeImpl
import com.nexustools.genericui.nativeimpl.system.SystemTrayNativeImpl

/**
 * iOS / iPadOS [SystemTrayNativeImpl] reporting [isSupported] = `false` and throwing
 * [SystemTrayUnsupportedException] on every tray mutator per platform capability rules.
 */
internal class IosSystemTrayImpl : SystemTrayNativeImpl {
    override val isSupported: Boolean = false
    override var isDisposed: Boolean = false
        private set

    override fun setIcon(iconPathOrUrl: String?) {
        throw SystemTrayUnsupportedException("iOS")
    }

    override fun setMacosIcon(iconPathOrUrl: String?) {
        throw SystemTrayUnsupportedException("iOS")
    }

    override fun setTooltip(tooltip: String?) {
        throw SystemTrayUnsupportedException("iOS")
    }

    override fun setBadgeText(badge: String?) {
        throw SystemTrayUnsupportedException("iOS")
    }

    override fun setContextMenu(menuImpl: ContextMenuNativeImpl<*>?) {
        throw SystemTrayUnsupportedException("iOS")
    }

    override fun setOnTrayIconClicked(listener: (() -> Unit)?) {
        throw SystemTrayUnsupportedException("iOS")
    }

    override fun dispose() {
        isDisposed = true
    }
}
