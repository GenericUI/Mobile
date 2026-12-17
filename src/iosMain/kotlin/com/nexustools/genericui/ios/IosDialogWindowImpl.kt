@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class, kotlinx.cinterop.BetaInteropApi::class)

package com.nexustools.genericui.ios

import com.nexustools.genericui.core.NativeImpl
import com.nexustools.genericui.enums.bootstrap.AlignItems
import com.nexustools.genericui.enums.bootstrap.FlexDirection
import com.nexustools.genericui.enums.dialog.DialogPresentationStyle
import com.nexustools.genericui.geometry.EdgeInsets
import com.nexustools.genericui.ios.UikitGeometryAndColorUtil.toCgColor
import com.nexustools.genericui.ios.UikitGeometryAndColorUtil.toUiColor
import com.nexustools.genericui.nativeimpl.dialog.DialogWindowNativeImpl
import com.nexustools.genericui.nativeimpl.shell.WindowNativeImpl
import com.nexustools.genericui.style.theme.ThemeConfig
import com.nexustools.genericui.threading.GenericUiThreading
import kotlinx.cinterop.CValue
import kotlinx.cinterop.useContents
import platform.CoreGraphics.CGPoint
import platform.CoreGraphics.CGRect
import platform.CoreGraphics.CGRectMake
import platform.CoreGraphics.CGSizeMake
import platform.Foundation.NSNotification
import platform.Foundation.NSNotificationCenter
import platform.Foundation.NSOperationQueue
import platform.Foundation.NSThread
import platform.Foundation.NSValue
import platform.QuartzCore.kCACornerCurveContinuous
import platform.UIKit.CGRectValue
import platform.UIKit.NSLineBreakByWordWrapping
import platform.UIKit.UIBlurEffect
import platform.UIKit.UIBlurEffectStyle
import platform.UIKit.UIButton
import platform.UIKit.UIButtonConfiguration
import platform.UIKit.UIButtonConfigurationCornerStyleCapsule
import platform.UIKit.UIButtonTypeSystem
import platform.UIKit.UIColor
import platform.UIKit.UICornerConfiguration
import platform.UIKit.UICornerRadius
import platform.UIKit.UIControlEventTouchUpInside
import platform.UIKit.UIControlStateNormal
import platform.UIKit.UIFont
import platform.UIKit.UIGestureRecognizer
import platform.UIKit.UIGestureRecognizerDelegateProtocol
import platform.UIKit.UIGlassEffect
import platform.UIKit.UIGlassEffectStyle
import platform.UIKit.UIImage
import platform.UIKit.UIImageRenderingMode
import platform.UIKit.UIKeyboardFrameEndUserInfoKey
import platform.UIKit.UIKeyboardWillChangeFrameNotification
import platform.UIKit.UIKeyboardWillHideNotification
import platform.UIKit.UILabel
import platform.UIKit.UIModalPresentationFullScreen
import platform.UIKit.UIModalPresentationOverFullScreen
import platform.UIKit.UIModalPresentationPageSheet
import platform.UIKit.UIModalTransitionStyleCrossDissolve
import platform.UIKit.UIScrollView
import platform.UIKit.UIScrollViewContentInsetAdjustmentBehavior
import platform.UIKit.UISheetPresentationControllerDetent
import platform.UIKit.UITapGestureRecognizer
import platform.UIKit.UITouch
import platform.UIKit.UIView
import platform.UIKit.UIViewAutoresizingFlexibleHeight
import platform.UIKit.UIViewAutoresizingFlexibleWidth
import platform.UIKit.UIViewController
import platform.UIKit.UIVisualEffectView
import platform.UIKit.labelColor
import platform.UIKit.modalInPresentation
import platform.UIKit.presentationController
import platform.UIKit.secondaryLabelColor
import platform.UIKit.separatorColor
import platform.UIKit.sheetPresentationController
import platform.UIKit.systemBackgroundColor
import platform.darwin.NSObject
import platform.darwin.NSObjectProtocol
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue
import kotlin.math.max
import kotlin.math.min

private class UikitDialogBackdropView(
    frame: CValue<CGRect> = UikitEnvironment.mainScreenBounds()
) : UIView(frame = frame) {
    var onLayoutSubviewsCallback: (() -> Unit)? = null

    override fun layoutSubviews() {
        super.layoutSubviews()
        onLayoutSubviewsCallback?.invoke()
    }
}

private class UikitBackdropTapDelegate(
    private val cardView: UIView
) : NSObject(), UIGestureRecognizerDelegateProtocol {
    override fun gestureRecognizer(gestureRecognizer: UIGestureRecognizer, shouldReceiveTouch: UITouch): Boolean {
        val pt = shouldReceiveTouch.locationInView(cardView)
        return !cardView.pointInside(pt, withEvent = null)
    }
}

/**
 * Native UIKit centered modal card / page sheet / fullscreen `UIViewController` implementation of
 * [DialogWindowNativeImpl], with a themed header + close button, auto-scrolling body `UIScrollView`,
 * pinned `.modal-footer` button bar, safe-area + keyboard avoidance, and stacked presentation support.
 */
internal class IosDialogWindowImpl : IosBaseContainerNativeImpl(
    nativeWidget = run {
        val bodyHost = UikitFlexContainerView(CGRectMake(0.0, 0.0, 340.0, 120.0)).apply {
            isFlexDisplay = true
            flexDirection = FlexDirection.COLUMN
            alignItems = AlignItems.STRETCH
        }
        val vc = UikitViewController(customRootView = UikitDialogBackdropView())
        UikitViewHandle(bodyHost, vc)
    },
    componentClassPrefix = "dialog"
), DialogWindowNativeImpl<UikitViewHandle> {

    val viewController: UIViewController get() = nativeWidget.uiViewController!!
    private val backdropView: UikitDialogBackdropView get() = viewController.view as UikitDialogBackdropView
    private val cardView: UIView = UIView(frame = CGRectMake(0.0, 0.0, 340.0, 240.0)).apply {
        backgroundColor = UIColor.clearColor
        layer.cornerRadius = DIALOG_CARD_CORNER_RADIUS_PT
        layer.cornerCurve = kCACornerCurveContinuous
        layer.borderWidth = 0.0
        clipsToBounds = false
    }
    private val cardGlassView: UIVisualEffectView = UIVisualEffectView(effect = null).apply {
        setFrame(CGRectMake(0.0, 0.0, 340.0, 240.0))
        autoresizingMask = UIViewAutoresizingFlexibleWidth or UIViewAutoresizingFlexibleHeight
        if (UikitEnvironment.supportsLiquidGlassEffect()) {
            cornerConfiguration = UICornerConfiguration.configurationWithRadius(
                UICornerRadius.fixedRadius(DIALOG_CARD_CORNER_RADIUS_PT)
            )
            layer.cornerRadius = 0.0
            clipsToBounds = false
        } else {
            layer.cornerRadius = DIALOG_CARD_CORNER_RADIUS_PT
            layer.cornerCurve = kCACornerCurveContinuous
            clipsToBounds = true
        }
    }
    private val headerView: UIView = UIView(frame = CGRectMake(0.0, 0.0, 340.0, 48.0)).apply {
        backgroundColor = UIColor.clearColor
    }
    private val headerTitleLabel: UILabel = UILabel(frame = CGRectMake(16.0, 12.0, 260.0, 24.0)).apply {
        font = UIFont.boldSystemFontOfSize(17.0)
        numberOfLines = 2L
        lineBreakMode = NSLineBreakByWordWrapping
    }
    private val closeTarget = UikitControlActionTarget()
    private val headerCloseButton: UIButton = UIButton.buttonWithType(UIButtonTypeSystem).apply {
        setFrame(CGRectMake(0.0, 0.0, 32.0, 32.0))
    }
    private val headerSeparator: UIView = UIView(frame = CGRectMake(0.0, 47.0, 340.0, 0.5))
    private val bodyScrollView: UIScrollView = UIScrollView(frame = CGRectMake(0.0, 48.0, 340.0, 140.0)).apply {
        backgroundColor = UIColor.clearColor
        contentInsetAdjustmentBehavior = UIScrollViewContentInsetAdjustmentBehavior.UIScrollViewContentInsetAdjustmentNever
        showsVerticalScrollIndicator = true
        alwaysBounceVertical = false
    }
    private val bodyFlexHost: UikitFlexContainerView get() = uiView as UikitFlexContainerView
    private val footerSeparator: UIView = UIView(frame = CGRectMake(0.0, 0.0, 340.0, 0.5)).apply {
        hidden = true
    }
    private val footerFlexHost: UikitFlexContainerView = UikitFlexContainerView(CGRectMake(0.0, 0.0, 340.0, 0.0)).apply {
        backgroundColor = UIColor.clearColor
        isFlexDisplay = true
        flexDirection = FlexDirection.COLUMN
        alignItems = AlignItems.STRETCH
        paddingInsets = EdgeInsets(top = 10, right = 16, bottom = 12, left = 16)
        hidden = true
    }
    private val footerChildImpls = mutableListOf<NativeImpl<*>>()

    internal val cardContainerView: UIView get() = cardView
    internal val cardEffectView: UIVisualEffectView get() = cardGlassView
    internal val headerBarView: UIView get() = headerView
    internal val titleHeaderLabel: UILabel get() = headerTitleLabel
    internal val closeHeaderButton: UIButton get() = headerCloseButton
    internal val bodyScrollContainer: UIScrollView get() = bodyScrollView
    internal val footerBarHost: UikitFlexContainerView get() = footerFlexHost

    private var dialogTitle: String = ""
    private var presentationStyleValue: DialogPresentationStyle = DialogPresentationStyle.WINDOW_MODAL
    private var isModalValue: Boolean = true
    private var isFullscreenValue: Boolean = false
    private var closableValue: Boolean = true
    private var dismissOnBackdropClickValue: Boolean = true
    private var explicitCardSizePt: Pair<Double, Double>? = null
    private var keyboardOverlapPt: Double = 0.0
    private var isLayingOutDialog: Boolean = false
    private var backdropTapTarget: UikitControlActionTarget? = null
    private var backdropTapDelegate: UikitBackdropTapDelegate? = null
    private var keyboardChangeObserver: NSObjectProtocol? = null
    private var keyboardHideObserver: NSObjectProtocol? = null
    private var dismissDelegate: UikitPopoverDelegate? = null
    private var onClosedListener: (() -> Unit)? = null
    private var closeDispatched: Boolean = false
    private var lastAppliedThemeDark: Boolean? = null
    private var lastAppliedSheetOrFullscreen: Boolean? = null
    private var lastAppliedThemeConfig: ThemeConfig? = null

    init {
        val vc = viewController as UikitViewController
        val root = vc.view as UikitDialogBackdropView
        root.addSubview(cardView)
        cardView.addSubview(cardGlassView)
        headerView.addSubview(headerTitleLabel)
        headerView.addSubview(headerCloseButton)
        headerView.addSubview(headerSeparator)
        val glassContent = cardGlassView.contentView
        glassContent.addSubview(headerView)
        bodyScrollView.addSubview(bodyFlexHost)
        glassContent.addSubview(bodyScrollView)
        glassContent.addSubview(footerFlexHost)
        glassContent.addSubview(footerSeparator)

        headerCloseButton.addTarget(
            target = closeTarget,
            action = UikitControlActionTarget.SEL_PRIMARY_ACTION,
            forControlEvents = UIControlEventTouchUpInside
        )
        closeTarget.onPrimaryAction = {
            if (closableValue) closeDialog()
        }

        val tapTarget = UikitControlActionTarget().apply {
            onClick = {
                if (closableValue && dismissOnBackdropClickValue && !isSheetOrFullscreen()) {
                    closeDialog()
                }
            }
        }
        backdropTapTarget = tapTarget
        val tapDelegate = UikitBackdropTapDelegate(cardView)
        backdropTapDelegate = tapDelegate
        val tapRec = UITapGestureRecognizer(target = tapTarget, action = UikitControlActionTarget.SEL_SINGLE_TAP).apply {
            delegate = tapDelegate
            cancelsTouchesInView = false
        }
        root.addGestureRecognizer(tapRec)

        root.onLayoutSubviewsCallback = { layoutDialogChrome() }
        vc.onTraitCollectionChanged = { refreshDialogThemeChrome(force = true) }
        refreshDialogThemeChrome(force = true)
    }

    override fun contentContainerView(): UIView = bodyFlexHost

    override fun addChildNative(childImpl: NativeImpl<*>, index: Int) {
        val isFooter = (childImpl as? IosBaseNativeImpl)?.hasClass("modal-footer") == true
        if (isFooter) {
            val handle = childImpl.nativeWidget as? UikitViewHandle ?: return
            footerChildImpls.remove(childImpl)
            footerFlexHost.removeManagedChild(handle.uiView)
            footerChildImpls.add(childImpl)
            footerFlexHost.addManagedChild(handle.uiView)
            footerFlexHost.hidden = false
            viewController.viewIfLoaded?.setNeedsLayout()
            return
        }
        super.addChildNative(childImpl, index)
        viewController.viewIfLoaded?.setNeedsLayout()
    }

    override fun removeChildNative(childImpl: NativeImpl<*>) {
        if (footerChildImpls.remove(childImpl)) {
            (childImpl.nativeWidget as? UikitViewHandle)?.uiView?.let {
                footerFlexHost.removeManagedChild(it)
            }
            footerFlexHost.hidden = footerChildImpls.isEmpty()
            viewController.viewIfLoaded?.setNeedsLayout()
            return
        }
        super.removeChildNative(childImpl)
        viewController.viewIfLoaded?.setNeedsLayout()
    }

    override fun clearChildrenNative() {
        footerFlexHost.clearManagedChildren()
        for (fChild in footerChildImpls.toList()) {
            (fChild.nativeWidget as? UikitViewHandle)?.uiView?.let {
                footerFlexHost.removeManagedChild(it)
            }
        }
        footerChildImpls.clear()
        footerFlexHost.hidden = true
        super.clearChildrenNative()
        viewController.viewIfLoaded?.setNeedsLayout()
    }

    override fun setTitle(title: String) {
        dialogTitle = title
        viewController.title = title
        headerTitleLabel.text = title
        viewController.viewIfLoaded?.setNeedsLayout()
    }

    override fun getTitle(): String = dialogTitle

    override fun setPresentationStyle(style: DialogPresentationStyle) {
        presentationStyleValue = style
        applyPresentationConfiguration()
        viewController.viewIfLoaded?.setNeedsLayout()
    }

    override fun getPresentationStyle(): DialogPresentationStyle = presentationStyleValue

    override fun setModal(modal: Boolean) {
        isModalValue = modal
        applyPresentationConfiguration()
    }

    override fun setFullscreen(fullscreen: Boolean) {
        isFullscreenValue = fullscreen
        applyPresentationConfiguration()
        viewController.viewIfLoaded?.setNeedsLayout()
    }

    override fun setClosable(closable: Boolean) {
        closableValue = closable
        headerCloseButton.hidden = !closable
        applyPresentationConfiguration()
        viewController.viewIfLoaded?.setNeedsLayout()
    }

    override fun setDismissOnBackdropClick(dismissOnBackdropClick: Boolean) {
        dismissOnBackdropClickValue = dismissOnBackdropClick
        applyPresentationConfiguration()
    }

    override fun setBounds(x: Int, y: Int, width: Int, height: Int) {
        explicitCardSizePt = width.coerceAtLeast(180).toDouble() to height.coerceAtLeast(120).toDouble()
        viewController.setPreferredContentSize(CGSizeMake(width.toDouble(), height.toDouble()))
        viewController.viewIfLoaded?.setNeedsLayout()
    }

    override fun showDialog(ownerWindow: WindowNativeImpl<*>?) {
        closeDispatched = false
        runOnMain {
            if (isDisposed) return@runOnMain
            applyPresentationConfiguration()
            refreshDialogThemeChrome(force = true)
            installKeyboardObserversIfNeeded()

            // Force an initial headless layout pass so frame assertions work before/without window attachment.
            val vcView = viewController.view
            val boundsSize = vcView.bounds.useContents { size.width to size.height }
            if (boundsSize.first <= 0.0 || boundsSize.second <= 0.0) {
                vcView.setFrame(UikitEnvironment.mainScreenBounds())
            }
            layoutDialogChrome()

            if (viewController.presentingViewController != null) {
                return@runOnMain
            }

            val del = UikitPopoverDelegate(forcePopoverOnCompact = false) {
                uninstallKeyboardObservers()
                dispatchClosedOnce()
            }
            dismissDelegate = del
            viewController.presentationController?.delegate = del

            val ownerRoot = (ownerWindow?.nativeWidget as? UikitViewHandle)?.uiViewController
            var topOwner = ownerRoot
            while (topOwner?.presentedViewController != null) {
                topOwner = topOwner.presentedViewController
            }
            if (topOwner != null && !sameObjCObject(topOwner, viewController) &&
                (topOwner.view.window != null || UikitEnvironment.registeredKeyWindow != null)
            ) {
                topOwner.presentViewController(viewController, animated = true, completion = null)
            } else {
                val topMost = UikitEnvironment.topMostViewController()
                if (topMost != null && !sameObjCObject(topMost, viewController) &&
                    (topMost.view.window != null || UikitEnvironment.registeredKeyWindow != null)
                ) {
                    topMost.presentViewController(viewController, animated = true, completion = null)
                }
            }
        }
    }

    override fun closeDialog() {
        runOnMain {
            uninstallKeyboardObservers()
            if (viewController.presentingViewController != null) {
                viewController.dismissViewControllerAnimated(true) {
                    dispatchClosedOnce()
                }
            } else {
                dispatchClosedOnce()
            }
        }
    }

    override fun setOnDialogClosed(listener: (() -> Unit)?) {
        onClosedListener = listener
    }

    override fun onThemeChanged() {
        super<IosBaseContainerNativeImpl>.onThemeChanged()
        if (!isDisposed) {
            refreshDialogThemeChrome(force = true)
        }
    }

    override fun dispose() {
        uninstallKeyboardObservers()
        super.dispose()
    }

    private fun dispatchClosedOnce() {
        if (closeDispatched) return
        closeDispatched = true
        val listener = onClosedListener ?: return
        if (GenericUiThreading.isSplitThreadingEnabled && !GenericUiThreading.isOnLogicThread()) {
            GenericUiThreading.runOnLogic { listener() }
        } else {
            listener()
        }
    }

    private fun runOnMain(block: () -> Unit) {
        if (NSThread.isMainThread) {
            block()
        } else {
            dispatch_async(dispatch_get_main_queue()) { block() }
        }
    }

    private fun isSheetOrFullscreen(): Boolean =
        isFullscreenValue ||
            presentationStyleValue == DialogPresentationStyle.BOTTOM_SHEET ||
            presentationStyleValue == DialogPresentationStyle.SHEET_PULL_DOWN

    private fun applyCardGlassCornerRadius(radiusPt: Double) {
        if (UikitEnvironment.supportsLiquidGlassEffect()) {
            cardGlassView.cornerConfiguration = UICornerConfiguration.configurationWithRadius(
                UICornerRadius.fixedRadius(radiusPt)
            )
            cardGlassView.layer.cornerRadius = 0.0
            cardGlassView.clipsToBounds = false
        } else {
            cardGlassView.layer.cornerRadius = radiusPt
            cardGlassView.layer.cornerCurve = kCACornerCurveContinuous
            cardGlassView.clipsToBounds = true
        }
    }

    private fun applyPresentationConfiguration() {
        viewController.modalInPresentation = !closableValue || !dismissOnBackdropClickValue
        if (isFullscreenValue) {
            viewController.modalPresentationStyle = UIModalPresentationFullScreen
            cardView.layer.cornerRadius = 0.0
            cardView.layer.shadowOpacity = 0f
            applyCardGlassCornerRadius(0.0)
            refreshDialogThemeChrome(force = true)
            return
        }
        val isSheet = presentationStyleValue == DialogPresentationStyle.BOTTOM_SHEET ||
            presentationStyleValue == DialogPresentationStyle.SHEET_PULL_DOWN
        if (isSheet) {
            viewController.modalPresentationStyle = UIModalPresentationPageSheet
            cardView.layer.cornerRadius = 0.0
            cardView.layer.shadowOpacity = 0f
            applyCardGlassCornerRadius(0.0)
            val sheet = viewController.sheetPresentationController
            if (sheet != null) {
                sheet.detents = when (presentationStyleValue) {
                    DialogPresentationStyle.BOTTOM_SHEET -> listOf(
                        UISheetPresentationControllerDetent.mediumDetent(),
                        UISheetPresentationControllerDetent.largeDetent()
                    )
                    else -> listOf(UISheetPresentationControllerDetent.largeDetent())
                }
                sheet.prefersGrabberVisible = true
            }
        } else {
            viewController.modalPresentationStyle = UIModalPresentationOverFullScreen
            viewController.modalTransitionStyle = UIModalTransitionStyleCrossDissolve
            cardView.layer.cornerRadius = DIALOG_CARD_CORNER_RADIUS_PT
            cardView.layer.cornerCurve = kCACornerCurveContinuous
            cardView.layer.shadowColor = UIColor.blackColor.CGColor
            cardView.layer.shadowOpacity = 0.18f
            cardView.layer.shadowRadius = 24.0
            cardView.layer.shadowOffset = CGSizeMake(0.0, 10.0)
            applyCardGlassCornerRadius(DIALOG_CARD_CORNER_RADIUS_PT)
        }
        refreshDialogThemeChrome(force = true)
    }

    private fun refreshDialogThemeChrome(force: Boolean = false) {
        val isDark = UikitGeometryAndColorUtil.isDarkActive()
        val themeConfig = IosApplicationImpl.activeInstance?.getThemeConfig()?.takeIf { it != ThemeConfig.DEFAULT }
        val fullOrSheet = isSheetOrFullscreen()
        if (!force &&
            lastAppliedThemeDark == isDark &&
            lastAppliedSheetOrFullscreen == fullOrSheet &&
            lastAppliedThemeConfig == themeConfig
        ) {
            return
        }
        lastAppliedThemeDark = isDark
        lastAppliedSheetOrFullscreen = fullOrSheet
        lastAppliedThemeConfig = themeConfig

        val colors = themeConfig?.resolveEffectiveColors(isDark)
        val surfaceColor = colors?.surface?.toUiColor() ?: UIColor.systemBackgroundColor
        val titleColor = (colors?.onSurface ?: colors?.onBackground)?.toUiColor() ?: UIColor.labelColor
        val separatorTint = if (colors != null) {
            titleColor.colorWithAlphaComponent(0.14)
        } else {
            UIColor.separatorColor
        }
        val closeColor = if (colors != null) {
            titleColor.colorWithAlphaComponent(0.75)
        } else {
            UIColor.secondaryLabelColor
        }

        backdropView.backgroundColor = if (fullOrSheet) {
            surfaceColor
        } else {
            UIColor.blackColor.colorWithAlphaComponent(0.32)
        }

        cardView.backgroundColor = UIColor.clearColor
        cardView.layer.borderWidth = 0.0
        applyCardGlassCornerRadius(if (fullOrSheet) 0.0 else DIALOG_CARD_CORNER_RADIUS_PT)

        if (UikitEnvironment.supportsLiquidGlassEffect()) {
            val glass = UIGlassEffect.effectWithStyle(UIGlassEffectStyle.UIGlassEffectStyleRegular)
            glass.interactive = false
            glass.tintColor = colors?.surface?.toUiColor()?.colorWithAlphaComponent(0.18)
            cardGlassView.effect = glass
        } else {
            cardGlassView.effect = UIBlurEffect.effectWithStyle(
                UIBlurEffectStyle.UIBlurEffectStyleSystemChromeMaterial
            )
        }

        headerView.backgroundColor = UIColor.clearColor
        bodyScrollView.backgroundColor = UIColor.clearColor
        bodyFlexHost.backgroundColor = UIColor.clearColor
        footerFlexHost.backgroundColor = UIColor.clearColor
        headerTitleLabel.textColor = titleColor
        headerSeparator.backgroundColor = separatorTint
        footerSeparator.backgroundColor = separatorTint

        val xmarkIcon = UIImage.systemImageNamed("xmark")
            ?.imageWithRenderingMode(UIImageRenderingMode.UIImageRenderingModeAlwaysTemplate)
        headerCloseButton.tintColor = closeColor
        if (UikitEnvironment.supportsLiquidGlassButtonConfiguration()) {
            headerCloseButton.configuration = UIButtonConfiguration.glassButtonConfiguration().apply {
                image = xmarkIcon
                cornerStyle = UIButtonConfigurationCornerStyleCapsule
                baseForegroundColor = closeColor
            }
            headerCloseButton.setTitle(null, forState = UIControlStateNormal)
        } else if (xmarkIcon != null) {
            headerCloseButton.configuration = UIButtonConfiguration.plainButtonConfiguration().apply {
                image = xmarkIcon
                baseForegroundColor = closeColor
            }
            headerCloseButton.setTitle(null, forState = UIControlStateNormal)
        } else {
            headerCloseButton.configuration = null
            headerCloseButton.setTitle("\u2715", forState = UIControlStateNormal)
            headerCloseButton.setTitleColor(closeColor, forState = UIControlStateNormal)
        }
    }

    private fun layoutDialogChrome() {
        if (isLayingOutDialog) return
        isLayingOutDialog = true
        try {
            refreshDialogThemeChrome()
            val root = viewController.viewIfLoaded ?: return
            val rootBounds = root.bounds
            val (vw, vh) = rootBounds.useContents { size.width to size.height }
            if (vw <= 0.0 || vh <= 0.0) return
            val safe = root.safeAreaInsets.useContents {
                Triple(top, left, right) to bottom
            }
            val safeTop = safe.first.first
            val safeLeft = safe.first.second
            val safeRight = safe.first.third
            val safeBottom = max(safe.second, keyboardOverlapPt)

            val availW = max(200.0, vw - safeLeft - safeRight)
            val availH = max(140.0, vh - safeTop - safeBottom)
            val fullOrSheet = isSheetOrFullscreen()
            val maxCardW = if (fullOrSheet) availW else max(220.0, availW - 24.0)
            val maxCardH = if (fullOrSheet) availH else max(140.0, availH - 24.0)

            val targetW = when {
                fullOrSheet -> availW
                explicitCardSizePt != null -> explicitCardSizePt!!.first.coerceIn(200.0, maxCardW)
                else -> min(maxCardW, 440.0)
            }

            val showHeader = dialogTitle.isNotBlank() || closableValue
            headerView.hidden = !showHeader
            val headerH = if (showHeader) {
                val closeSize = 32.0
                val titleMaxW = max(60.0, targetW - 32.0 - (if (closableValue) closeSize + 8.0 else 0.0))
                val titleFit = headerTitleLabel.sizeThatFits(CGSizeMake(titleMaxW, UIKIT_UNBOUNDED_MEASURE_PT))
                val titleH = titleFit.useContents { height }
                val barH = max(46.0, titleH + 24.0)
                headerTitleLabel.setFrame(CGRectMake(16.0, (barH - titleH) / 2.0, titleMaxW, titleH))
                headerCloseButton.hidden = !closableValue
                headerCloseButton.setFrame(CGRectMake(targetW - 12.0 - closeSize, (barH - closeSize) / 2.0, closeSize, closeSize))
                headerSeparator.setFrame(CGRectMake(0.0, barH - 1.0, targetW, 1.0))
                barH
            } else {
                0.0
            }

            val hasVisibleFooter = footerFlexHost.managedChildren().any { !it.hidden }
            footerFlexHost.hidden = !hasVisibleFooter
            footerSeparator.hidden = !hasVisibleFooter
            val footerH = if (hasVisibleFooter) {
                val fFit = footerFlexHost.sizeThatFits(CGSizeMake(targetW, UIKIT_UNBOUNDED_MEASURE_PT))
                fFit.useContents { height }
            } else {
                0.0
            }

            val bodyFit = bodyFlexHost.sizeThatFits(CGSizeMake(targetW, UIKIT_UNBOUNDED_MEASURE_PT))
            val naturalBodyH = bodyFit.useContents { height }

            val targetH = when {
                fullOrSheet -> availH
                explicitCardSizePt != null -> min(maxCardH, explicitCardSizePt!!.second)
                else -> min(maxCardH, max(headerH + footerH + 44.0, headerH + naturalBodyH + footerH))
            }

            val cardX = if (fullOrSheet) safeLeft else safeLeft + (availW - targetW) / 2.0
            val cardY = if (fullOrSheet) safeTop else safeTop + (availH - targetH) / 2.0
            cardView.setFrame(CGRectMake(cardX, cardY, targetW, targetH))
            cardGlassView.setFrame(cardView.bounds)
            headerView.setFrame(CGRectMake(0.0, 0.0, targetW, headerH))

            val bodyViewportH = max(0.0, targetH - headerH - footerH)
            bodyScrollView.setFrame(CGRectMake(0.0, headerH, targetW, bodyViewportH))
            val initialContentH = max(bodyViewportH, naturalBodyH)
            bodyFlexHost.setFrame(CGRectMake(0.0, 0.0, targetW, initialContentH))
            bodyFlexHost.setNeedsLayout()
            bodyFlexHost.layoutIfNeeded()
            val finalContentH = max(initialContentH, bodyFlexHost.contentHeightPt)
            if (finalContentH > initialContentH + 0.5) {
                bodyFlexHost.setFrame(CGRectMake(0.0, 0.0, targetW, finalContentH))
            }
            bodyScrollView.setContentSize(CGSizeMake(targetW, finalContentH))

            if (hasVisibleFooter) {
                footerSeparator.setFrame(CGRectMake(0.0, headerH + bodyViewportH, targetW, 0.5))
                footerFlexHost.setFrame(CGRectMake(0.0, headerH + bodyViewportH, targetW, footerH))
                footerFlexHost.setNeedsLayout()
                footerFlexHost.layoutIfNeeded()
            }
        } finally {
            isLayingOutDialog = false
        }
    }

    private fun installKeyboardObserversIfNeeded() {
        val center = NSNotificationCenter.defaultCenter
        if (keyboardChangeObserver == null) {
            keyboardChangeObserver = center.addObserverForName(
                name = UIKeyboardWillChangeFrameNotification,
                `object` = null,
                queue = NSOperationQueue.mainQueue
            ) { notif -> handleKeyboardNotification(notif, hiding = false) }
        }
        if (keyboardHideObserver == null) {
            keyboardHideObserver = center.addObserverForName(
                name = UIKeyboardWillHideNotification,
                `object` = null,
                queue = NSOperationQueue.mainQueue
            ) { notif -> handleKeyboardNotification(notif, hiding = true) }
        }
    }

    private fun handleKeyboardNotification(notif: NSNotification?, hiding: Boolean) {
        if (hiding) {
            if (keyboardOverlapPt != 0.0) {
                keyboardOverlapPt = 0.0
                layoutDialogChrome()
            }
            return
        }
        val frameVal = notif?.userInfo?.get(UIKeyboardFrameEndUserInfoKey) as? NSValue ?: return
        val root = viewController.viewIfLoaded ?: return
        val overlap = if (root.window != null) {
            val endRect = frameVal.CGRectValue()
            val localRect = root.convertRect(endRect, fromView = null)
            val rootH = root.bounds.useContents { size.height }
            val topY = localRect.useContents { origin.y }
            max(0.0, rootH - topY)
        } else {
            0.0
        }
        if (overlap != keyboardOverlapPt) {
            keyboardOverlapPt = overlap
            layoutDialogChrome()
        }
    }

    private fun uninstallKeyboardObservers() {
        val center = NSNotificationCenter.defaultCenter
        keyboardChangeObserver?.let { center.removeObserver(it) }
        keyboardChangeObserver = null
        keyboardHideObserver?.let { center.removeObserver(it) }
        keyboardHideObserver = null
    }

    private companion object {
        const val DIALOG_CARD_CORNER_RADIUS_PT: Double = 24.0
    }
}
