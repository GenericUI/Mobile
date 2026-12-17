@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package com.nexustools.genericui.ios

import com.nexustools.genericui.enums.bootstrap.AlignItems
import com.nexustools.genericui.enums.bootstrap.FlexDirection
import com.nexustools.genericui.enums.ui.ThemeMode
import com.nexustools.genericui.event.InputFocusManager
import com.nexustools.genericui.nativeimpl.form.TextInputNativeImpl
import com.nexustools.genericui.style.theme.SystemThemeDetector
import kotlinx.cinterop.useContents
import platform.CoreGraphics.CGRectMake
import platform.Foundation.setValue
import platform.UIKit.UIColor
import platform.UIKit.UIControlEventEditingChanged
import platform.UIKit.UIFont
import platform.UIKit.UIFontWeightMedium
import platform.UIKit.UIImage
import platform.UIKit.UIImageView
import platform.UIKit.UILabel
import platform.UIKit.UIReturnKeyType
import platform.UIKit.UITextBorderStyle
import platform.UIKit.UITextField
import platform.UIKit.UITextFieldViewMode
import platform.UIKit.UITextView
import platform.UIKit.UIView
import platform.UIKit.UIViewContentMode
import platform.UIKit.secondaryLabelColor
import platform.UIKit.separatorColor

/**
 * Native UIKit `UITextField` / `UITextView` implementation of [TextInputNativeImpl] with optional
 * floating/header `UILabel` caption (`TextField.label` parity from commit `398102f`).
 */
internal open class IosTextInputImpl(
    initialMultiline: Boolean = false,
    classPrefix: String = "text-input"
) : IosBaseNativeImpl(
    nativeWidget = UikitViewHandle(
        UikitFlexContainerView(CGRectMake(0.0, 0.0, 240.0, if (initialMultiline) 104.0 else 44.0)).apply {
            flexDirection = FlexDirection.COLUMN
            alignItems = AlignItems.STRETCH
            itemGapPt = 4.0
        }
    ),
    componentClassPrefix = classPrefix
), TextInputNativeImpl<UikitViewHandle> {

    protected val delegateBridge = UikitTextInputDelegate()
    protected val hostContainer: UikitFlexContainerView get() = uiView as UikitFlexContainerView

    val textField: UITextField = UITextField(frame = CGRectMake(0.0, 0.0, 240.0, 40.0)).apply {
        borderStyle = UITextBorderStyle.UITextBorderStyleRoundedRect
        font = UIFont.systemFontOfSize(15.0)
    }
    val textView: UITextView = UITextView(frame = CGRectMake(0.0, 0.0, 240.0, 96.0)).apply {
        font = UIFont.systemFontOfSize(15.0)
        layer.cornerRadius = 8.0
        layer.borderWidth = 1.0
        layer.borderColor = UIColor.separatorColor.CGColor
    }
    var captionLabel: UILabel? = null
        protected set

    protected var currentValue: String = ""
    protected var placeholderValue: String = ""
    protected var labelValue: String? = null
    protected var readOnlyMode: Boolean = false
    protected var passwordMode: Boolean = false
    protected var multilineMode: Boolean = initialMultiline
    private var onValueChangedListener: ((String) -> Unit)? = null
    private var onSubmitListener: ((String) -> Unit)? = null
    private val inputThemeListener: (ThemeMode) -> Unit = {
        UikitEnvironment.runOnUiKitMain {
            if (!isDisposed && this !is IosStyledTextInputImpl) {
                textView.layer.borderColor = UIColor.separatorColor.CGColor
            }
        }
    }

    init {
        textField.delegate = delegateBridge
        textView.delegate = delegateBridge
        textField.addTarget(
            target = actionTarget,
            action = UikitControlActionTarget.SEL_EDITING_CHANGED,
            forControlEvents = UIControlEventEditingChanged
        )
        actionTarget.onEditingChanged = {
            if (!multilineMode) {
                val updated = textField.text ?: ""
                if (updated != currentValue) {
                    currentValue = updated
                    onValueChangedListener?.invoke(updated)
                }
            }
        }
        delegateBridge.onTextChanged = { text ->
            if (multilineMode && text != currentValue) {
                currentValue = text
                onValueChangedListener?.invoke(text)
            }
        }
        delegateBridge.onSubmit = { text ->
            currentValue = text
            onSubmitListener?.invoke(text)
        }
        delegateBridge.onFocusChanged = { hasFocus ->
            if (!hasFocus || (isEnabled() && isFocusable() && !readOnlyMode)) {
                if (isFocusedState() != hasFocus) {
                    setFocusedState(hasFocus)
                }
                InputFocusManager.setEditableInputFocused(hasFocus && isEnabled() && !readOnlyMode, this)
            }
        }
        SystemThemeDetector.addSystemThemeListener(inputThemeListener)
        rebuildInputSubviews()
    }

    override fun setValue(value: String) {
        if (currentValue == value && activeInputText() == value) return
        currentValue = value
        textField.text = value
        textView.text = value
        onValueChangedListener?.invoke(value)
    }

    override fun getValue(): String = activeInputText()

    private fun activeInputText(): String =
        if (multilineMode) textView.text else (textField.text ?: currentValue)

    override fun setPlaceholder(placeholder: String) {
        placeholderValue = placeholder
        textField.placeholder = placeholder
    }

    override fun getPlaceholder(): String = placeholderValue

    override fun setLabel(label: String?) {
        val normalized = label?.takeIf { it.isNotBlank() }
        labelValue = normalized
        if (normalized == null) {
            captionLabel?.removeFromSuperview()
            captionLabel = null
        } else {
            val lbl = captionLabel ?: UILabel(frame = CGRectMake(0.0, 0.0, 240.0, 18.0)).apply {
                setValue("textinput-caption-label", forKey = "accessibilityIdentifier")
                font = UIFont.systemFontOfSize(12.0, weight = UIFontWeightMedium)
                textColor = UIColor.secondaryLabelColor
                captionLabel = this
            }
            lbl.text = normalized
        }
        rebuildInputSubviews()
    }

    override fun getLabel(): String? = labelValue

    override fun setReadOnly(readOnly: Boolean) {
        readOnlyMode = readOnly
        delegateBridge.isReadOnly = readOnly
        textView.setEditable(isEnabled() && !readOnly)
        if (readOnly) {
            InputFocusManager.setEditableInputFocused(false, this)
        } else if (isFocusedState()) {
            InputFocusManager.setEditableInputFocused(true, this)
        }
    }

    override fun setPasswordMode(password: Boolean) {
        passwordMode = password
        textField.secureTextEntry = password
    }

    override fun setMultiline(multiline: Boolean) {
        if (multilineMode == multiline) return
        multilineMode = multiline
        if (multiline) {
            textView.text = currentValue
        } else {
            textField.text = currentValue
        }
        rebuildInputSubviews()
    }

    override fun setOnValueChanged(listener: ((String) -> Unit)?) {
        onValueChangedListener = listener
    }

    override fun setOnSubmit(listener: ((String) -> Unit)?) {
        onSubmitListener = listener
    }

    override fun setEnabled(enabled: Boolean) {
        super.setEnabled(enabled)
        textField.enabled = enabled
        textView.setEditable(enabled && !readOnlyMode)
        if (!enabled) {
            InputFocusManager.setEditableInputFocused(false, this)
        }
    }

    override fun setFocusedState(focused: Boolean) {
        super<IosBaseNativeImpl>.setFocusedState(focused)
        InputFocusManager.setEditableInputFocused(isFocusedState() && !readOnlyMode, this)
    }

    override fun resolveFocusTargetUiView(): platform.UIKit.UIView =
        if (multilineMode) textView else textField

    override fun setFocusable(focusable: Boolean) {
        UikitFocusRegistry.setFocusable(textField, focusable)
        UikitFocusRegistry.setFocusable(textView, focusable)
        super<IosBaseNativeImpl>.setFocusable(focusable)
    }

    override fun setAttribute(name: String, value: String?) {
        super<IosBaseNativeImpl>.setAttribute(name, value)
        if (name == "data-control-variant") {
            val isSearch = value?.trim()?.equals("search", ignoreCase = true) == true
            if (isSearch) {
                val iconImg = UIImage.systemImageNamed("magnifyingglass")
                val iconView = UIImageView(image = iconImg).apply {
                    tintColor = UIColor.secondaryLabelColor
                    contentMode = UIViewContentMode.UIViewContentModeScaleAspectFit
                    setFrame(CGRectMake(8.0, 0.0, 18.0, 18.0))
                }
                val leftWrap = UIView(frame = CGRectMake(0.0, 0.0, 30.0, 18.0)).apply {
                    addSubview(iconView)
                }
                textField.leftView = leftWrap
                textField.leftViewMode = UITextFieldViewMode.UITextFieldViewModeAlways
                textField.clearButtonMode = UITextFieldViewMode.UITextFieldViewModeWhileEditing
                textField.returnKeyType = UIReturnKeyType.UIReturnKeySearch
            } else {
                textField.leftView = null
                textField.leftViewMode = UITextFieldViewMode.UITextFieldViewModeNever
                textField.clearButtonMode = UITextFieldViewMode.UITextFieldViewModeNever
                textField.returnKeyType = UIReturnKeyType.UIReturnKeyDefault
            }
        }
    }

    override fun dispose() {
        InputFocusManager.setEditableInputFocused(false, this)
        SystemThemeDetector.removeSystemThemeListener(inputThemeListener)
        UikitFocusRegistry.remove(textField)
        UikitFocusRegistry.remove(textView)
        super.dispose()
    }

    protected open fun rebuildInputSubviews() {
        hostContainer.clearManagedChildren()
        captionLabel?.let { lbl ->
            hostContainer.addManagedChild(lbl)
            UikitViewLayoutRegistry.update(lbl) { it.copy(preferredHeightPt = 18.0) }
        }
        val inputView = if (multilineMode) textView else textField
        hostContainer.addManagedChild(inputView)
        val inputH = if (multilineMode) 96.0 else 40.0
        UikitViewLayoutRegistry.update(inputView) { it.copy(preferredHeightPt = inputH) }
        val totalH = inputH + (if (captionLabel != null) 22.0 else 0.0)
        hostContainer.frame.useContents {
            val w = size.width.takeIf { it > 0.0 } ?: 120.0
            hostContainer.setFrame(CGRectMake(origin.x, origin.y, w, totalH))
        }
        invalidateUikitLayoutHierarchy(hostContainer)
    }
}
