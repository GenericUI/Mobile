package com.nexustools.genericui.android

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatDialog
import androidx.appcompat.widget.AppCompatButton
import androidx.appcompat.widget.AppCompatTextView
import com.nexustools.genericui.core.NativeImpl
import com.nexustools.genericui.enums.dialog.DialogPresentationStyle
import com.nexustools.genericui.geometry.Size
import com.nexustools.genericui.nativeimpl.dialog.DialogWindowNativeImpl
import com.nexustools.genericui.nativeimpl.shell.WindowNativeImpl
import com.nexustools.genericui.style.color.BootstrapColorPalette
import android.os.Build
import java.lang.ref.WeakReference
import java.util.WeakHashMap

/**
 * Android `androidx.appcompat.app.AppCompatDialog` implementation of [DialogWindowNativeImpl].
 */
class AndroidDialogWindowImpl : AndroidBaseContainerNativeImpl("androidx.appcompat.app.AppCompatDialog", "modal"), DialogWindowNativeImpl<AndroidViewHandle> {
    private var titleText: String = ""
    private var presentationStyle: DialogPresentationStyle = DialogPresentationStyle.WINDOW_MODAL
    private var modalFlag: Boolean = true
    private var fullscreenFlag: Boolean = false
    private var closableFlag: Boolean = true
    private var dismissOnBackdropClickFlag: Boolean = true
    private var onClosedListener: (() -> Unit)? = null

    private var activeDialog: AppCompatDialog? = null
    private var dialogHostActivityRef: WeakReference<Activity>? = null
    private var dialogRootLayout: LinearLayout? = null
    private var dialogTitleView: TextView? = null
    private var dialogCloseButton: AppCompatButton? = null
    private var dialogContentScrollView: ScrollView? = null
    private var suppressDismissCallback: Boolean = false
    private var hiddenForPip: Boolean = false

    internal val currentDialog: AppCompatDialog?
        get() = activeDialog

    internal val currentCloseButton: AppCompatButton?
        get() = dialogCloseButton

    init {
        nativeWidget.visible = false
        nativeWidget.attributes["antialiasing"] = "true"
        nativeWidget.attributes["layoutWidth"] = "WRAP_CONTENT"
        nativeWidget.attributes["layoutHeight"] = "WRAP_CONTENT"
        nativeWidget.attributes["closable"] = "true"
        nativeWidget.attributes["dismissOnBackdropClick"] = "true"
    }

    override fun applyPreferredSizeInternal(size: Size?) {
        super<AndroidBaseContainerNativeImpl>.applyPreferredSizeInternal(size)
        if (size == null) {
            nativeWidget.attributes["layoutWidth"] = "WRAP_CONTENT"
            nativeWidget.attributes["layoutHeight"] = "WRAP_CONTENT"
        } else {
            nativeWidget.attributes["layoutWidth"] = "${size.width}px"
            nativeWidget.attributes["layoutHeight"] = "${size.height}px"
        }
    }

    override fun addChildNative(childImpl: NativeImpl<*>, index: Int) {
        super.addChildNative(childImpl, index)
        val view = childImpl.nativeWidget as? AndroidViewHandle ?: return
        if (view.classes.contains("modal-footer") || childImpl.hasClass("modal-footer")) {
            view.attributes["dialogSlot"] = "footer"
            nativeWidget.attributes["hasFooterButtonBar"] = "true"
        } else {
            view.attributes["dialogSlot"] = "body"
        }
    }

    override fun removeChildNative(childImpl: NativeImpl<*>) {
        super.removeChildNative(childImpl)
        val hasFooter = nativeWidget.children.any {
            it.attributes["dialogSlot"] == "footer" || it.classes.contains("modal-footer")
        }
        if (!hasFooter) {
            nativeWidget.attributes.remove("hasFooterButtonBar")
        }
    }

    override fun clearChildrenNative() {
        super.clearChildrenNative()
        nativeWidget.attributes.remove("hasFooterButtonBar")
    }

    override fun setTitle(title: String) {
        titleText = title
        nativeWidget.text = title
        AndroidViewHandle.runOnMainThread {
            dialogTitleView?.text = title
            activeDialog?.setTitle(title)
        }
    }

    override fun getTitle(): String = titleText

    override fun setPresentationStyle(style: DialogPresentationStyle) {
        presentationStyle = style
        nativeWidget.attributes["presentationStyle"] = style.name.lowercase()
    }

    override fun getPresentationStyle(): DialogPresentationStyle = presentationStyle

    override fun setModal(modal: Boolean) {
        modalFlag = modal
    }

    override fun setFullscreen(fullscreen: Boolean) {
        fullscreenFlag = fullscreen
        nativeWidget.attributes["fullscreen"] = fullscreen.toString()
        AndroidViewHandle.runOnMainThread {
            val dialog = activeDialog ?: return@runOnMainThread
            val activity = dialogHostActivityRef?.get() ?: resolveHostActivity() ?: return@runOnMainThread
            applyDialogWindowLayout(dialog, activity)
        }
    }

    override fun setClosable(closable: Boolean) {
        closableFlag = closable
        nativeWidget.attributes["closable"] = closable.toString()
        applyDialogCancelableState()
    }

    override fun setDismissOnBackdropClick(dismissOnBackdropClick: Boolean) {
        dismissOnBackdropClickFlag = dismissOnBackdropClick
        nativeWidget.attributes["dismissOnBackdropClick"] = dismissOnBackdropClick.toString()
        applyDialogCancelableState()
    }

    private fun applyDialogCancelableState() {
        AndroidViewHandle.runOnMainThread {
            dialogCloseButton?.visibility = if (closableFlag) View.VISIBLE else View.GONE
            val dialog = activeDialog ?: return@runOnMainThread
            dialog.setCancelable(closableFlag)
            dialog.setCanceledOnTouchOutside(closableFlag && dismissOnBackdropClickFlag)
        }
    }

    override fun onThemeChanged() {
        super<AndroidBaseContainerNativeImpl>.onThemeChanged()
        AndroidViewHandle.runOnMainThread {
            applyDialogChromeTheme()
        }
    }

    private fun applyDialogChromeTheme() {
        val isDark = AndroidViewHandle.isDarkTheme()
        val themeColors = BootstrapColorPalette.activeThemeConfig.resolveEffectiveColors(isDark)
        val surfaceBgArgb = themeColors.surface?.toArgbInt()
            ?: if (isDark) 0xFF1E222A.toInt() else 0xFFFFFFFF.toInt()
        val borderArgb = if (isDark) 0xFF2E3440.toInt() else 0xFFE0E4EC.toInt()
        val titleArgb = (themeColors.onSurface ?: themeColors.onBackground)?.toArgbInt()
            ?: if (isDark) 0xFFECEFF4.toInt() else 0xFF1C1B1F.toInt()
        val closeFgArgb = if (isDark) 0xFFA5B0C2.toInt() else 0xFF5A6270.toInt()

        dialogRootLayout?.background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = AndroidViewHandle.dpToPxFloat(12f)
            setColor(surfaceBgArgb)
            setStroke(AndroidViewHandle.dpToPx(1).coerceAtLeast(1), borderArgb)
        }
        dialogTitleView?.setTextColor(titleArgb)
        dialogCloseButton?.setTextColor(closeFgArgb)
    }

    private fun applyDialogWindowLayout(dialog: AppCompatDialog, activity: Activity) {
        dialog.window?.let { win ->
            win.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            val dm = activity.resources.displayMetrics
            val dialogWidth = if (fullscreenFlag) {
                ViewGroup.LayoutParams.MATCH_PARENT
            } else {
                (dm.widthPixels * 0.92f).toInt()
            }
            val dialogHeight = if (fullscreenFlag) {
                ViewGroup.LayoutParams.MATCH_PARENT
            } else {
                ViewGroup.LayoutParams.WRAP_CONTENT
            }
            win.setLayout(dialogWidth, dialogHeight)
            win.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        }
    }

    private fun dismissDialogQuietly(dialog: AppCompatDialog) {
        suppressDismissCallback = true
        try {
            dialog.setOnDismissListener(null)
            if (dialog.isShowing) {
                dialog.dismiss()
            }
        } finally {
            suppressDismissCallback = false
        }
    }

    override fun showDialog(ownerWindow: WindowNativeImpl<*>?) {
        setVisible(true)
        AndroidViewHandle.runOnMainThread {
            try {
                val activity = resolveHostActivity() ?: return@runOnMainThread
                if (activity.isFinishing || activity.isDestroyed) return@runOnMainThread

                val contentView = ensureAndroidView(activity) ?: return@runOnMainThread
                val existing = activeDialog
                if (existing != null &&
                    existing.isShowing &&
                    dialogHostActivityRef?.get() === activity &&
                    dialogContentScrollView != null &&
                    contentView.parent === dialogContentScrollView &&
                    dialogContentScrollView?.parent != null
                ) {
                    contentView.visibility = View.VISIBLE
                    dialogTitleView?.text = titleText
                    existing.setTitle(titleText)
                    dialogCloseButton?.visibility = if (closableFlag) View.VISIBLE else View.GONE
                    applyDialogChromeTheme()
                    existing.setCancelable(closableFlag)
                    existing.setCanceledOnTouchOutside(closableFlag && dismissOnBackdropClickFlag)
                    registerShowingDialog(activity, this)
                    if (isActivityInPictureInPicture(activity)) {
                        hiddenForPip = true
                        existing.hide()
                    } else {
                        hiddenForPip = false
                        existing.show()
                        applyDialogWindowLayout(existing, activity)
                        existing.window?.decorView?.requestFocus()
                    }
                    return@runOnMainThread
                }

                if (existing != null) {
                    unregisterShowingDialog(this)
                    hiddenForPip = false
                    activeDialog = null
                    dialogHostActivityRef = null
                    dialogRootLayout = null
                    dialogTitleView = null
                    dialogCloseButton = null
                    dialogContentScrollView = null
                    dismissDialogQuietly(existing)
                }

                (contentView.parent as? ViewGroup)?.removeView(contentView)
                contentView.visibility = View.VISIBLE

                val pad = AndroidViewHandle.dpToPx(16)
                val rootLayout = LinearLayout(activity).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(pad, pad, pad, pad)
                }
                dialogRootLayout = rootLayout

                val headerRow = LinearLayout(activity).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    val bottomPad = AndroidViewHandle.dpToPx(10)
                    setPadding(0, 0, 0, bottomPad)
                }
                val titleTv = AppCompatTextView(activity).apply {
                    text = titleText
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f)
                    setTypeface(null, Typeface.BOLD)
                }
                dialogTitleView = titleTv
                val closeBtn = AppCompatButton(activity).apply {
                    text = "\u2715"
                    isAllCaps = false
                    gravity = Gravity.CENTER
                    minWidth = 0
                    minimumWidth = 0
                    minHeight = 0
                    minimumHeight = 0
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
                    background = ColorDrawable(Color.TRANSPARENT)
                    val closePad = AndroidViewHandle.dpToPx(6)
                    setPadding(closePad, closePad, closePad, closePad)
                    visibility = if (closableFlag) View.VISIBLE else View.GONE
                    setOnClickListener {
                        if (closableFlag) {
                            closeDialog()
                        }
                    }
                }
                dialogCloseButton = closeBtn
                applyDialogChromeTheme()
                headerRow.addView(
                    titleTv,
                    LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                )
                headerRow.addView(
                    closeBtn,
                    LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                    )
                )
                rootLayout.addView(
                    headerRow,
                    LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                    )
                )

                val scrollView = ScrollView(activity).apply {
                    isFillViewport = true
                }
                dialogContentScrollView = scrollView
                scrollView.addView(
                    contentView,
                    ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                    )
                )
                rootLayout.addView(
                    scrollView,
                    LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        1f
                    )
                )

                val dialog = AppCompatDialog(activity)
                dialog.supportRequestWindowFeature(Window.FEATURE_NO_TITLE)
                dialog.setContentView(rootLayout)
                dialog.setCancelable(closableFlag)
                dialog.setCanceledOnTouchOutside(closableFlag && dismissOnBackdropClickFlag)
                dialog.setOnDismissListener {
                    if (suppressDismissCallback || activeDialog !== dialog) return@setOnDismissListener
                    unregisterShowingDialog(this)
                    hiddenForPip = false
                    activeDialog = null
                    dialogHostActivityRef = null
                    dialogRootLayout = null
                    dialogTitleView = null
                    dialogCloseButton = null
                    dialogContentScrollView = null
                    AndroidViewHandle.dispatchOnLogicThread {
                        if (isVisible()) {
                            setVisible(false)
                            onClosedListener?.invoke()
                        }
                    }
                }
                activeDialog = dialog
                dialogHostActivityRef = WeakReference(activity)
                registerShowingDialog(activity, this)
                val inPipNow = isActivityInPictureInPicture(activity)
                dialog.show()
                applyDialogWindowLayout(dialog, activity)
                if (inPipNow) {
                    hiddenForPip = true
                    dialog.hide()
                } else {
                    hiddenForPip = false
                }
            } catch (err: android.view.WindowManager.BadTokenException) {
                android.util.Log.w("GenericUI", "Dialog window token unavailable", err)
            } catch (err: IllegalStateException) {
                android.util.Log.w("GenericUI", "Unable to show dialog window", err)
            }
        }
    }

    override fun closeDialog() {
        AndroidViewHandle.runOnMainThread {
            unregisterShowingDialog(this)
            hiddenForPip = false
            val dialog = activeDialog
            activeDialog = null
            dialogHostActivityRef = null
            dialogRootLayout = null
            dialogTitleView = null
            dialogCloseButton = null
            dialogContentScrollView = null
            if (dialog != null) {
                dismissDialogQuietly(dialog)
            }
        }
        AndroidViewHandle.dispatchOnLogicThread {
            setVisible(false)
            onClosedListener?.invoke()
        }
    }

    override fun dispose() {
        AndroidViewHandle.runOnMainThread {
            unregisterShowingDialog(this)
            hiddenForPip = false
            val dialog = activeDialog
            activeDialog = null
            dialogHostActivityRef = null
            dialogRootLayout = null
            dialogTitleView = null
            dialogCloseButton = null
            dialogContentScrollView = null
            if (dialog != null) {
                dismissDialogQuietly(dialog)
            }
        }
        super.dispose()
    }

    internal fun suspendForPipOnMainThread(activity: Activity) {
        val dialog = activeDialog ?: return
        if (dialogHostActivityRef?.get() !== activity) return
        if (dialog.isShowing && dialog.window?.decorView?.visibility != View.GONE) {
            hiddenForPip = true
            dialog.hide()
        } else if (dialog.isShowing) {
            hiddenForPip = true
        }
    }

    internal fun restoreAfterPipOnMainThread(activity: Activity) {
        if (!hiddenForPip) return
        hiddenForPip = false
        if (nativeWidget.disposed || !nativeWidget.visible || activity.isFinishing || activity.isDestroyed) {
            return
        }
        val dialog = activeDialog ?: return
        if (dialogHostActivityRef?.get() !== activity) return
        dialog.show()
        applyDialogWindowLayout(dialog, activity)
    }

    companion object {
        private val activeDialogsLock = Any()
        private val showingDialogsByActivity =
            WeakHashMap<Activity, MutableList<WeakReference<AndroidDialogWindowImpl>>>()

        private fun isActivityInPictureInPicture(activity: Activity): Boolean =
            if (activity is GenericUiFragmentActivity) {
                activity.isEffectivelyInOsPictureInPicture()
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                try {
                    activity.isInPictureInPictureMode
                } catch (_: Throwable) {
                    false
                }
            } else {
                false
            }

        private fun registerShowingDialog(activity: Activity, impl: AndroidDialogWindowImpl) {
            synchronized(activeDialogsLock) {
                val list = showingDialogsByActivity.getOrPut(activity) { mutableListOf() }
                list.removeAll { it.get() == null || it.get() === impl }
                list.add(WeakReference(impl))
            }
        }

        private fun unregisterShowingDialog(impl: AndroidDialogWindowImpl) {
            synchronized(activeDialogsLock) {
                val iter = showingDialogsByActivity.entries.iterator()
                while (iter.hasNext()) {
                    val entry = iter.next()
                    entry.value.removeAll { it.get() == null || it.get() === impl }
                    if (entry.value.isEmpty()) {
                        iter.remove()
                    }
                }
            }
        }

        fun suspendDialogsForPip(activity: Activity) {
            AndroidViewHandle.runOnMainThread {
                val snapshot = synchronized(activeDialogsLock) {
                    val list = showingDialogsByActivity[activity] ?: return@synchronized emptyList()
                    list.removeAll { it.get() == null }
                    list.mapNotNull { it.get() }
                }
                for (impl in snapshot) {
                    try {
                        impl.suspendForPipOnMainThread(activity)
                    } catch (err: IllegalStateException) {
                        android.util.Log.d("GenericUI", "Dialog PiP suspend skipped", err)
                    }
                }
            }
        }

        fun restoreDialogsAfterPip(activity: Activity) {
            AndroidViewHandle.runOnMainThread {
                if (activity.isFinishing || activity.isDestroyed) return@runOnMainThread
                val snapshot = synchronized(activeDialogsLock) {
                    val list = showingDialogsByActivity[activity] ?: return@synchronized emptyList()
                    list.removeAll { it.get() == null }
                    list.mapNotNull { it.get() }
                }
                for (impl in snapshot) {
                    try {
                        impl.restoreAfterPipOnMainThread(activity)
                    } catch (err: android.view.WindowManager.BadTokenException) {
                        android.util.Log.w("GenericUI", "Dialog PiP restore token unavailable", err)
                    } catch (err: IllegalStateException) {
                        android.util.Log.d("GenericUI", "Dialog PiP restore skipped", err)
                    }
                }
            }
        }
    }

    override fun setOnDialogClosed(listener: (() -> Unit)?) {
        onClosedListener = listener
    }

    private fun resolveHostActivity(): Activity? {
        AndroidActivityRegistry.resolveActiveActivity()?.let { return it }
        AndroidFileBrowserDialogImpl.activeHostActivity?.let { return it }
        var ctx: Context? = AndroidViewHandle.activeContext
        while (ctx is ContextWrapper) {
            if (ctx is Activity) return ctx
            ctx = ctx.baseContext
        }
        return ctx as? Activity
    }
}
