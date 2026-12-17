@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class, kotlinx.cinterop.BetaInteropApi::class)

package com.nexustools.genericui.ios

import com.nexustools.genericui.event.KeyEvent
import com.nexustools.genericui.event.KeyShortcut
import com.nexustools.genericui.geometry.EdgeInsets
import com.nexustools.genericui.mobile.layout.MobileSafeAreaTracker
import com.nexustools.genericui.style.theme.SystemThemeDetector
import kotlinx.cinterop.CValue
import kotlinx.cinterop.ObjCAction
import kotlinx.cinterop.useContents
import platform.CoreGraphics.CGSize
import platform.Foundation.NSNotification
import platform.Foundation.NSNotificationCenter
import platform.Foundation.NSOperationQueue
import platform.Foundation.NSSelectorFromString
import platform.Foundation.NSValue
import platform.UIKit.CGRectValue
import platform.UIKit.UIFocusUpdateContext
import platform.UIKit.UIKeyboardFrameEndUserInfoKey
import platform.UIKit.UIKeyboardWillChangeFrameNotification
import platform.UIKit.UIKeyboardWillHideNotification
import platform.UIKit.UIKeyCommand
import platform.UIKit.UIMenuBuilderProtocol
import platform.UIKit.UIPress
import platform.UIKit.UIPressesEvent
import platform.UIKit.UITextField
import platform.UIKit.UITextView
import platform.UIKit.UITraitCollection
import platform.UIKit.UIUserInterfaceStyle
import platform.UIKit.UIView
import platform.UIKit.UIViewController
import platform.UIKit.UIViewControllerTransitionCoordinatorProtocol
import platform.UIKit.addKeyCommand
import platform.UIKit.nextFocusedView
import platform.UIKit.removeKeyCommand

/**
 * Primary `UIViewController` hosting an iOS or iPadOS GenericUI window, wiring:
 * - `viewDidLayoutSubviews` and `viewWillTransitionToSize` to [safeAreaTracker] and [onViewportResized]
 * - `traitCollectionDidChange` to [SystemThemeDetector.notifySystemThemeChanged]
 * - `pressesBegan` / `pressesEnded` hardware keyboard forwarding (`KeyEvent`)
 * - `UIKeyCommand` registration + `buildMenuWithBuilder` for iPadOS / iOS menus
 */
class GenericUiRootViewController(
    val hostView: UIView = UIView(frame = UikitEnvironment.mainScreenBounds()),
    val safeAreaTracker: MobileSafeAreaTracker = MobileSafeAreaTracker()
) : UIViewController(nibName = null, bundle = null) {

    var onLayoutSubviews: (() -> Unit)? = null
    var onViewportResized: ((widthPt: Int, heightPt: Int) -> Unit)? = null
    var onKeyDown: ((KeyEvent) -> Unit)? = null
    var onKeyUp: ((KeyEvent) -> Unit)? = null
    var onShortcutKeyDown: ((KeyEvent) -> Boolean)? = null
    var onBuildMenus: ((UIMenuBuilderProtocol) -> Unit)? = null
    var onTraitCollectionChanged: (() -> Unit)? = null

    private val shortcutCallbacks = LinkedHashMap<String, () -> Unit>()
    private val registeredCommands = mutableListOf<UIKeyCommand>()
    private var keyboardChangeObserver: platform.darwin.NSObjectProtocol? = null
    private var keyboardHideObserver: platform.darwin.NSObjectProtocol? = null

    val keyCommands: List<UIKeyCommand>
        get() = registeredCommands.toList()

    override fun loadView() {
        view = hostView
    }

    override fun viewDidAppear(animated: Boolean) {
        super.viewDidAppear(animated)
        installKeyboardObservers()
    }

    override fun viewWillDisappear(animated: Boolean) {
        uninstallKeyboardObservers()
        super.viewWillDisappear(animated)
    }

    private fun installKeyboardObservers() {
        val center = NSNotificationCenter.defaultCenter
        if (keyboardChangeObserver == null) {
            keyboardChangeObserver = center.addObserverForName(
                name = UIKeyboardWillChangeFrameNotification,
                `object` = null,
                queue = NSOperationQueue.mainQueue
            ) { notif -> updateKeyboardInsets(notif, hiding = false) }
        }
        if (keyboardHideObserver == null) {
            keyboardHideObserver = center.addObserverForName(
                name = UIKeyboardWillHideNotification,
                `object` = null,
                queue = NSOperationQueue.mainQueue
            ) { notif -> updateKeyboardInsets(notif, hiding = true) }
        }
    }

    private fun uninstallKeyboardObservers() {
        val center = NSNotificationCenter.defaultCenter
        keyboardChangeObserver?.let { center.removeObserver(it) }
        keyboardChangeObserver = null
        keyboardHideObserver?.let { center.removeObserver(it) }
        keyboardHideObserver = null
    }

    private fun updateKeyboardInsets(notif: NSNotification?, hiding: Boolean) {
        val nextIme = if (hiding) {
            0
        } else {
            val frameVal = notif?.userInfo?.get(UIKeyboardFrameEndUserInfoKey) as? NSValue
            val win = view.window
            if (frameVal != null && win != null) {
                val endRect = frameVal.CGRectValue()
                val localRect = view.convertRect(endRect, fromView = null)
                val rootH = view.bounds.useContents { size.height }
                val safeBottom = view.safeAreaInsets.useContents { bottom }
                val topY = localRect.useContents { origin.y }
                kotlin.math.max(0.0, rootH - topY - safeBottom).toInt()
            } else {
                0
            }
        }
        if (safeAreaTracker.imeKeyboardInsets.bottom != nextIme) {
            safeAreaTracker.updateImeKeyboardInsets(EdgeInsets(top = 0, right = 0, bottom = nextIme, left = 0))
            onLayoutSubviews?.invoke()
        }
    }

    fun registerKeyShortcut(shortcut: KeyShortcut, title: String, action: () -> Unit): UIKeyCommand {
        val (input, modifiers) = UikitGeometryAndColorUtil.toUikitKeyInputAndModifiers(shortcut)
        val propertyKey = "${modifiers}:$input:$title"
        shortcutCallbacks[propertyKey] = action
        val cmd = UIKeyCommand.commandWithTitle(
            title = title,
            image = null,
            action = NSSelectorFromString("handleRegisteredKeyCommand:"),
            input = input,
            modifierFlags = modifiers,
            propertyList = propertyKey
        )
        registeredCommands += cmd
        addKeyCommand(cmd)
        return cmd
    }

    fun clearRegisteredKeyShortcuts() {
        for (cmd in registeredCommands) {
            removeKeyCommand(cmd)
        }
        registeredCommands.clear()
        shortcutCallbacks.clear()
    }

    @ObjCAction
    fun handleRegisteredKeyCommand(sender: UIKeyCommand?) {
        val key = sender?.propertyList as? String ?: return
        shortcutCallbacks[key]?.invoke()
    }

    override fun viewDidLayoutSubviews() {
        super.viewDidLayoutSubviews()
        syncSafeAreaInsetsFromView()
        view.bounds.useContents {
            onViewportResized?.invoke(size.width.toInt(), size.height.toInt())
        }
        onLayoutSubviews?.invoke()
    }

    private fun syncSafeAreaInsetsFromView() {
        if (view.window == null) return
        val insets = view.safeAreaInsets.useContents {
            com.nexustools.genericui.geometry.EdgeInsets(
                top = top.toInt(),
                right = right.toInt(),
                bottom = bottom.toInt(),
                left = left.toInt()
            )
        }
        safeAreaTracker.updateSystemBarInsets(insets)
    }

    override fun viewWillTransitionToSize(
        size: CValue<CGSize>,
        withTransitionCoordinator: UIViewControllerTransitionCoordinatorProtocol
    ) {
        super.viewWillTransitionToSize(size, withTransitionCoordinator)
        size.useContents {
            onViewportResized?.invoke(width.toInt(), height.toInt())
        }
    }

    override fun traitCollectionDidChange(previousTraitCollection: UITraitCollection?) {
        super.traitCollectionDidChange(previousTraitCollection)
        val currentStyle = traitCollection.userInterfaceStyle
        if (previousTraitCollection == null || previousTraitCollection.userInterfaceStyle != currentStyle) {
            val mode = if (currentStyle == UIUserInterfaceStyle.UIUserInterfaceStyleDark) {
                com.nexustools.genericui.enums.ui.ThemeMode.DARK
            } else {
                com.nexustools.genericui.enums.ui.ThemeMode.LIGHT
            }
            SystemThemeDetector.notifySystemThemeChanged(mode)
        }
        onTraitCollectionChanged?.invoke()
    }

    override fun buildMenuWithBuilder(builder: UIMenuBuilderProtocol) {
        super.buildMenuWithBuilder(builder)
        onBuildMenus?.invoke(builder)
    }

    override fun pressesBegan(presses: Set<*>, withEvent: UIPressesEvent?) {
        val unconsumed = dispatchKeyPresses(presses, isDown = true)
        if (unconsumed.isNotEmpty()) {
            super.pressesBegan(unconsumed, withEvent)
        }
    }

    override fun pressesEnded(presses: Set<*>, withEvent: UIPressesEvent?) {
        dispatchKeyPresses(presses, isDown = false)
        super.pressesEnded(presses, withEvent)
    }

    override fun shouldUpdateFocusInContext(context: UIFocusUpdateContext): Boolean {
        val nextView = context.nextFocusedView
        if (nextView != null && !UikitFocusRegistry.isEffectivelyFocusable(nextView)) {
            return false
        }
        return super.shouldUpdateFocusInContext(context)
    }

    private fun dispatchKeyPresses(presses: Set<*>, isDown: Boolean): Set<Any?> {
        val shortcutHandler = if (isDown) onShortcutKeyDown else null
        val handler = if (isDown) onKeyDown else onKeyUp
        if (shortcutHandler == null && handler == null) {
            return presses.toSet()
        }
        val firstResponder = findFirstResponder(view)
        val isTextInput = (firstResponder as? UITextField != null) ||
            ((firstResponder as? UITextView)?.isEditable() == true)
        val unconsumed = LinkedHashSet<Any?>()
        for (item in presses) {
            val press = item as? UIPress
            val uiKey = press?.key
            if (uiKey == null) {
                unconsumed.add(item)
                continue
            }
            val keyEvent = UikitGeometryAndColorUtil.uiKeyToKeyEvent(uiKey, isTextInput)
            if (isDown && shortcutHandler?.invoke(keyEvent) == true) {
                continue
            }
            handler?.invoke(keyEvent)
            if (!isDown || (!keyEvent.isPropagationStopped && !keyEvent.isDefaultPrevented)) {
                unconsumed.add(item)
            }
        }
        return unconsumed
    }

    private fun findFirstResponder(root: UIView): UIView? {
        if (root.isFirstResponder) return root
        for (child in root.subviews) {
            val sub = child as? UIView ?: continue
            findFirstResponder(sub)?.let { return it }
        }
        return null
    }
}
