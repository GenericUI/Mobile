@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package com.nexustools.genericui.ios

import com.nexustools.genericui.apple.AppleReentrantLock
import platform.UIKit.UIView

/**
 * Internal per-`UIView` focusable registry for `:mobile` (`iosMain`), tracking explicit
 * non-focusable views and resolving inherited focusability up the `superview` chain.
 */
internal object UikitFocusRegistry {
    private val lock = AppleReentrantLock()
    private val viewFocusableMap = LinkedHashMap<UIView, Boolean>()

    fun setFocusable(view: UIView, focusable: Boolean) {
        lock.withLock {
            if (focusable) {
                viewFocusableMap.remove(view)
            } else {
                viewFocusableMap[view] = false
            }
        }
    }

    fun isOwnFocusable(view: UIView): Boolean = lock.withLock {
        viewFocusableMap[view] != false
    }

    fun isEffectivelyFocusable(view: UIView?): Boolean {
        var cur: UIView? = view
        while (cur != null) {
            if (lock.withLock { viewFocusableMap[cur] == false }) return false
            cur = cur.superview
        }
        return true
    }

    fun remove(view: UIView) {
        lock.withLock {
            viewFocusableMap.remove(view)
        }
    }
}
