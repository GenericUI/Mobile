@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package com.nexustools.genericui.ios

import com.nexustools.genericui.enums.bootstrap.BootstrapType
import com.nexustools.genericui.ios.UikitGeometryAndColorUtil.toUiColor
import com.nexustools.genericui.nativeimpl.dialog.StandardDialogsNativeImpl
import com.nexustools.genericui.nativeimpl.shell.WindowNativeImpl
import com.nexustools.genericui.style.color.RgbaColor
import com.nexustools.genericui.threading.GenericUiThreading
import platform.Foundation.NSThread
import platform.UIKit.UIAlertAction
import platform.UIKit.UIAlertActionStyleCancel
import platform.UIKit.UIAlertActionStyleDefault
import platform.UIKit.UIAlertActionStyleDestructive
import platform.UIKit.UIAlertController
import platform.UIKit.UIAlertControllerStyleActionSheet
import platform.UIKit.UIAlertControllerStyleAlert
import platform.UIKit.UIColorPickerViewController
import platform.UIKit.UIViewController
import platform.UIKit.popoverPresentationController
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue

/**
 * Native UIKit `UIAlertController` + `UIColorPickerViewController` implementation of
 * [StandardDialogsNativeImpl].
 */
internal class IosStandardDialogsImpl : StandardDialogsNativeImpl {
    override var isDisposed: Boolean = false
    private var activeColorPickerDelegate: UikitColorPickerDelegate? = null

    override fun showAlert(
        owner: WindowNativeImpl<*>?,
        title: String,
        message: String,
        type: BootstrapType,
        okButtonText: String,
        onDismissed: () -> Unit
    ) {
        val alert = UIAlertController.alertControllerWithTitle(
            title = title,
            message = message,
            preferredStyle = UIAlertControllerStyleAlert
        )
        alert.addAction(
            UIAlertAction.actionWithTitle(
                title = okButtonText,
                style = UIAlertActionStyleDefault
            ) { _ -> onDismissed() }
        )
        if (!presentOnOwnerOrRoot(owner, alert)) {
            onDismissed()
        }
    }

    override fun showConfirm(
        owner: WindowNativeImpl<*>?,
        title: String,
        message: String,
        confirmText: String,
        cancelText: String,
        type: BootstrapType,
        onResult: (Boolean) -> Unit
    ) {
        val alert = UIAlertController.alertControllerWithTitle(
            title = title,
            message = message,
            preferredStyle = UIAlertControllerStyleAlert
        )
        val confirmStyle = if (type == BootstrapType.DANGER) {
            UIAlertActionStyleDestructive
        } else {
            UIAlertActionStyleDefault
        }
        alert.addAction(UIAlertAction.actionWithTitle(cancelText, style = UIAlertActionStyleCancel) { _ -> onResult(false) })
        alert.addAction(UIAlertAction.actionWithTitle(confirmText, style = confirmStyle) { _ -> onResult(true) })
        if (!presentOnOwnerOrRoot(owner, alert)) {
            onResult(false)
        }
    }

    override fun showPrompt(
        owner: WindowNativeImpl<*>?,
        title: String,
        message: String,
        defaultValue: String,
        placeholder: String,
        confirmText: String,
        cancelText: String,
        onResult: (String?) -> Unit
    ) {
        val alert = UIAlertController.alertControllerWithTitle(
            title = title,
            message = message,
            preferredStyle = UIAlertControllerStyleAlert
        )
        alert.addTextFieldWithConfigurationHandler { field ->
            field?.text = defaultValue
            field?.placeholder = placeholder
        }
        alert.addAction(UIAlertAction.actionWithTitle(cancelText, style = UIAlertActionStyleCancel) { _ -> onResult(null) })
        alert.addAction(
            UIAlertAction.actionWithTitle(confirmText, style = UIAlertActionStyleDefault) { _ ->
                val textField = alert.textFields?.firstOrNull() as? platform.UIKit.UITextField
                onResult(textField?.text ?: defaultValue)
            }
        )
        if (!presentOnOwnerOrRoot(owner, alert)) {
            onResult(null)
        }
    }

    override fun showChoice(
        owner: WindowNativeImpl<*>?,
        title: String,
        message: String,
        options: List<String>,
        selectedIndex: Int,
        onResult: (Int?) -> Unit
    ) {
        val sheet = UIAlertController.alertControllerWithTitle(
            title = title,
            message = message,
            preferredStyle = UIAlertControllerStyleActionSheet
        )
        options.forEachIndexed { idx, opt ->
            val label = if (idx == selectedIndex) "✓ $opt" else opt
            sheet.addAction(
                UIAlertAction.actionWithTitle(label, style = UIAlertActionStyleDefault) { _ ->
                    onResult(idx)
                }
            )
        }
        sheet.addAction(UIAlertAction.actionWithTitle("Cancel", style = UIAlertActionStyleCancel) { _ -> onResult(null) })

        val presenter = resolvePresenter(owner)
        if (presenter != null) {
            sheet.popoverPresentationController?.let { pop ->
                pop.sourceView = presenter.view
                pop.sourceRect = presenter.view.bounds
            }
        }
        if (!presentOnOwnerOrRoot(owner, sheet)) {
            onResult(null)
        }
    }

    override fun showColorChooser(
        owner: WindowNativeImpl<*>?,
        title: String,
        initialColor: RgbaColor,
        onResult: (RgbaColor?) -> Unit
    ) {
        val picker = UIColorPickerViewController().apply {
            this.title = title
            selectedColor = initialColor.toUiColor()
        }
        lateinit var delegateRef: UikitColorPickerDelegate
        delegateRef = UikitColorPickerDelegate { chosen ->
            activeColorPickerDelegate = null
            retainedDelegates.remove(delegateRef)
            dispatchResult { onResult(chosen) }
        }
        activeColorPickerDelegate = delegateRef
        retainedDelegates.add(delegateRef)
        picker.delegate = delegateRef
        if (!presentOnOwnerOrRoot(owner, picker)) {
            activeColorPickerDelegate = null
            retainedDelegates.remove(delegateRef)
            dispatchResult { onResult(null) }
        }
    }

    private fun dispatchResult(block: () -> Unit) {
        if (GenericUiThreading.isSplitThreadingEnabled && !GenericUiThreading.isOnLogicThread()) {
            GenericUiThreading.runOnLogic { block() }
        } else {
            block()
        }
    }

    private fun runOnMain(block: () -> Unit) {
        if (NSThread.isMainThread) {
            block()
        } else {
            dispatch_async(dispatch_get_main_queue()) { block() }
        }
    }

    private fun resolvePresenter(owner: WindowNativeImpl<*>?): UIViewController? {
        var cur = (owner?.nativeWidget as? UikitViewHandle)?.uiViewController
            ?: return UikitEnvironment.topMostViewController()
        while (true) {
            val next = cur.presentedViewController ?: break
            cur = next
        }
        return cur
    }

    private fun presentOnOwnerOrRoot(owner: WindowNativeImpl<*>?, vc: UIViewController): Boolean {
        val presenter = resolvePresenter(owner)
        if (presenter != null && (presenter.view.window != null || UikitEnvironment.registeredKeyWindow != null)) {
            runOnMain {
                presenter.presentViewController(vc, animated = true, completion = null)
            }
            return true
        }
        if (UikitEnvironment.topMostViewController()?.let { it.view.window != null || UikitEnvironment.registeredKeyWindow != null } == true) {
            runOnMain {
                UikitEnvironment.presentIfWindowAttached(vc, animated = true)
            }
            return true
        }
        return false
    }

    override fun dispose() {
        isDisposed = true
        activeColorPickerDelegate = null
    }

    private companion object {
        val retainedDelegates = mutableSetOf<UikitColorPickerDelegate>()
    }
}
