package com.nexustools.genericui.android

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.drawable.GradientDrawable
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.text.method.PasswordTransformationMethod
import android.util.TypedValue
import android.view.ContextThemeWrapper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import androidx.appcompat.widget.AppCompatEditText
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import com.nexustools.genericui.enums.bootstrap.BootstrapType
import com.nexustools.genericui.event.InputFocusManager
import com.nexustools.genericui.nativeimpl.form.TextInputNativeImpl
import com.nexustools.genericui.style.color.BootstrapColorPalette

/**
 * Android [AppCompatEditText] / Material [TextInputLayout] + [TextInputEditText] implementation
 * of [TextInputNativeImpl].
 *
 * Uses a thin outer [FrameLayout] host whose view identity never changes, holding a bare
 * [AppCompatEditText] when [getLabel] is `null`/blank and a Material outlined [TextInputLayout]
 * + [TextInputEditText] when a floating [label] is set.
 */
internal open class AndroidTextInputImpl(
    val multiline: Boolean = false,
    classPrefix: String = "form-control"
) : AndroidBaseNativeImpl("com.google.android.material.textfield.TextInputEditText", classPrefix), TextInputNativeImpl<AndroidViewHandle> {
    protected var labelText: String? = null
    protected var readOnlyState: Boolean = false
    protected var passwordState: Boolean = false
    protected var multilineState: Boolean = multiline
    protected var onValueChangedListener: ((String) -> Unit)? = null
    protected var onSubmitListener: ((String) -> Unit)? = null
    protected var suppressTextWatcher: Boolean = false
    private var suppressFocusListener: Boolean = false

    protected var bareEditText: AppCompatEditText? = null
    protected var textInputLayout: TextInputLayout? = null
    protected var labeledEditText: TextInputEditText? = null
    protected var activeEditText: EditText? = null
    protected var isShowingLabeledMode: Boolean = false
    protected var initialized: Boolean = false
    private var configuredEditText: EditText? = null
    private var configuredPasswordState: Boolean? = null
    private var configuredMultilineState: Boolean? = null

    init {
        initialized = true
        syncAndroidView()
    }

    private fun resolveMaterialContext(context: Context, isDark: Boolean): Context {
        val tv = TypedValue()
        val theme = context.theme
        val hasAppCompat = try {
            theme.resolveAttribute(androidx.appcompat.R.attr.colorPrimary, tv, true)
        } catch (_: Throwable) {
            false
        }
        val hasMaterial = try {
            theme.resolveAttribute(com.google.android.material.R.attr.colorPrimaryVariant, tv, true)
        } catch (_: Throwable) {
            false
        }
        if (hasAppCompat && hasMaterial) {
            return context
        }
        val styleRes = if (isDark) {
            com.google.android.material.R.style.Theme_MaterialComponents_NoActionBar
        } else {
            com.google.android.material.R.style.Theme_MaterialComponents_Light_NoActionBar
        }
        return ContextThemeWrapper(context, styleRes)
    }

    private fun wireEditTextListeners(editText: EditText) {
        editText.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                if (suppressTextWatcher || activeEditText !== editText) return
                val updated = s?.toString().orEmpty()
                if (nativeWidget.text != updated) {
                    nativeWidget.text = updated
                    onValueChangedListener?.invoke(updated)
                }
            }
        })
        editText.setOnEditorActionListener { v, actionId, _ ->
            if (activeEditText !== editText) return@setOnEditorActionListener false
            if (actionId == EditorInfo.IME_ACTION_DONE ||
                actionId == EditorInfo.IME_ACTION_SEND ||
                actionId == EditorInfo.IME_ACTION_GO ||
                actionId == EditorInfo.IME_ACTION_SEARCH
            ) {
                onSubmitListener?.invoke(v.text?.toString().orEmpty())
                true
            } else {
                false
            }
        }
        editText.setOnFocusChangeListener { _, hasFocus ->
            if (suppressFocusListener || activeEditText !== editText) return@setOnFocusChangeListener
            if (!hasFocus || (isEnabled() && isFocusable() && !readOnlyState)) {
                if (isFocusedState() != hasFocus) {
                    setFocusedState(hasFocus)
                }
                InputFocusManager.setEditableInputFocused(hasFocus && isEnabled() && !readOnlyState, this)
            }
        }
        onEditTextCreated(editText)
    }

    protected open fun createHostContainerView(context: Context): FrameLayout = FrameLayout(context)

    protected open fun onEditTextCreated(editText: EditText) = Unit

    override fun resolveFocusTargetAndroidView(): View? = activeEditText

    private fun obtainBareEditText(context: Context): AppCompatEditText =
        bareEditText ?: AppCompatEditText(context).also { edit ->
            wireEditTextListeners(edit)
            bareEditText = edit
        }

    private fun ensureActiveEditText(container: FrameLayout, wantLabeled: Boolean, isDark: Boolean): EditText {
        val existing = activeEditText
        if (existing != null && isShowingLabeledMode == wantLabeled && existing.parent != null) {
            return existing
        }

        val prevFocus = existing?.hasFocus() == true || isFocusedState()
        val prevSelStart = existing?.selectionStart ?: -1
        val prevSelEnd = existing?.selectionEnd ?: -1

        suppressFocusListener = true
        val nextEditText: EditText = try {
            container.removeAllViews()

            if (wantLabeled) {
                val nextLabeled = try {
                    val matCtx = resolveMaterialContext(container.context, isDark)
                    val til = textInputLayout ?: run {
                        val tv = TypedValue()
                        val hasOutlinedAttr = try {
                            matCtx.theme.resolveAttribute(
                                com.google.android.material.R.attr.textInputOutlinedStyle,
                                tv,
                                true
                            )
                        } catch (_: Throwable) {
                            false
                        }
                        if (hasOutlinedAttr) {
                            TextInputLayout(
                                matCtx,
                                null,
                                com.google.android.material.R.attr.textInputOutlinedStyle
                            )
                        } else {
                            val outlinedCtx = ContextThemeWrapper(
                                matCtx,
                                com.google.android.material.R.style.Widget_MaterialComponents_TextInputLayout_OutlinedBox
                            )
                            TextInputLayout(outlinedCtx)
                        }
                    }.also { layout ->
                        layout.boxBackgroundMode = TextInputLayout.BOX_BACKGROUND_OUTLINE
                        layout.isHintEnabled = true
                        textInputLayout = layout
                    }
                    val edit = labeledEditText ?: TextInputEditText(til.context).also { input ->
                        wireEditTextListeners(input)
                        labeledEditText = input
                    }
                    val newlyAttached = edit.parent !== til
                    if (newlyAttached) {
                        (edit.parent as? ViewGroup)?.removeView(edit)
                        til.addView(
                            edit,
                            LinearLayout.LayoutParams(
                                LinearLayout.LayoutParams.MATCH_PARENT,
                                LinearLayout.LayoutParams.WRAP_CONTENT
                            )
                        )
                    }
                    til.boxBackgroundMode = TextInputLayout.BOX_BACKGROUND_OUTLINE
                    if (newlyAttached) {
                        applyLabeledEditTextDefaultPaddingAndGravity(edit)
                    }
                    (til.parent as? ViewGroup)?.removeView(til)
                    container.addView(
                        til,
                        FrameLayout.LayoutParams(
                            FrameLayout.LayoutParams.MATCH_PARENT,
                            FrameLayout.LayoutParams.WRAP_CONTENT
                        )
                    )
                    isShowingLabeledMode = true
                    edit
                } catch (_: Throwable) {
                    null
                }
                nextLabeled ?: run {
                    val bare = obtainBareEditText(container.context)
                    (bare.parent as? ViewGroup)?.removeView(bare)
                    container.addView(
                        bare,
                        FrameLayout.LayoutParams(
                            FrameLayout.LayoutParams.MATCH_PARENT,
                            FrameLayout.LayoutParams.WRAP_CONTENT
                        )
                    )
                    isShowingLabeledMode = false
                    bare
                }
            } else {
                val bare = obtainBareEditText(container.context)
                (bare.parent as? ViewGroup)?.removeView(bare)
                container.addView(
                    bare,
                    FrameLayout.LayoutParams(
                        FrameLayout.LayoutParams.MATCH_PARENT,
                        FrameLayout.LayoutParams.WRAP_CONTENT
                    )
                )
                isShowingLabeledMode = false
                bare
            }
        } finally {
            suppressFocusListener = false
        }

        activeEditText = nextEditText
        if (nextEditText.text?.toString() != nativeWidget.text) {
            suppressTextWatcher = true
            try {
                nextEditText.setText(nativeWidget.text)
            } finally {
                suppressTextWatcher = false
            }
        }
        val textLen = nextEditText.text?.length ?: 0
        if (prevSelStart in 0..textLen && prevSelEnd in 0..textLen) {
            nextEditText.setSelection(prevSelStart, prevSelEnd)
        }
        if (prevFocus && isEnabled() && isFocusable() && !readOnlyState) {
            applyAndroidFocusToTarget(nextEditText, true)
        }
        return nextEditText
    }

    override fun createDefaultAndroidView(context: Context): View = createHostContainerView(context)

    override fun shouldApplyBaseBackgroundDrawable(): Boolean = false

    override fun setValue(value: String) {
        nativeWidget.text = value
        AndroidViewHandle.runOnMainThread {
            val editText = activeEditText
            if (editText != null && editText.text?.toString() != value) {
                suppressTextWatcher = true
                try {
                    editText.setText(value)
                    editText.setSelection(value.length.coerceAtMost(editText.text?.length ?: 0))
                } finally {
                    suppressTextWatcher = false
                }
            }
        }
        onValueChangedListener?.invoke(value)
    }

    override fun getValue(): String = nativeWidget.text

    override fun setPlaceholder(placeholder: String) {
        nativeWidget.hint = placeholder
        syncAndroidView()
    }

    override fun getPlaceholder(): String = nativeWidget.hint

    override fun setLabel(label: String?) {
        val normalized = label?.takeIf { it.isNotBlank() }
        if (labelText == normalized) return
        labelText = normalized
        if (normalized != null) {
            nativeWidget.attributes["label"] = normalized
        } else {
            nativeWidget.attributes.remove("label")
        }
        syncAndroidView()
    }

    override fun getLabel(): String? = labelText

    override fun setReadOnly(readOnly: Boolean) {
        readOnlyState = readOnly
        if (readOnly) {
            InputFocusManager.setEditableInputFocused(false, this)
        } else if (isFocusedState()) {
            InputFocusManager.setEditableInputFocused(true, this)
        }
        syncAndroidView()
    }

    override fun setPasswordMode(password: Boolean) {
        passwordState = password
        nativeWidget.attributes["inputType"] = if (password) "password" else "text"
        syncAndroidView()
    }

    override fun setMultiline(multiline: Boolean) {
        multilineState = multiline
        nativeWidget.attributes["multiline"] = multiline.toString()
        syncAndroidView()
    }

    override fun setOnValueChanged(listener: ((String) -> Unit)?) {
        onValueChangedListener = listener
    }

    override fun setOnSubmit(listener: ((String) -> Unit)?) {
        onSubmitListener = listener
    }

    override fun setEnabled(enabled: Boolean) {
        super<AndroidBaseNativeImpl>.setEnabled(enabled)
        if (!enabled) {
            InputFocusManager.setEditableInputFocused(false, this)
        }
    }

    override fun setFocusedState(focused: Boolean) {
        super<AndroidBaseNativeImpl>.setFocusedState(focused)
        InputFocusManager.setEditableInputFocused(isFocusedState() && !readOnlyState, this)
    }

    override fun setFocusable(focusable: Boolean) {
        super<AndroidBaseNativeImpl>.setFocusable(focusable)
        syncAndroidView()
    }

    override fun dispose() {
        bareEditText?.onFocusChangeListener = null
        labeledEditText?.onFocusChangeListener = null
        InputFocusManager.setEditableInputFocused(false, this)
        super.dispose()
    }

    protected open fun hasExplicitEditTextPadding(): Boolean {
        val p = getPadding()
        if (p.left != 0 || p.top != 0 || p.right != 0 || p.bottom != 0) return true
        if (getPaddingScale() != null) return true
        return baseComponentStyle?.let {
            it.padding != null ||
                it.paddingTop != null ||
                it.paddingRight != null ||
                it.paddingBottom != null ||
                it.paddingLeft != null
        } == true || baseComputedStyle?.let {
            it.padding != null ||
                it.paddingTop != null ||
                it.paddingRight != null ||
                it.paddingBottom != null ||
                it.paddingLeft != null
        } == true
    }

    protected open fun applyLabeledEditTextDefaultPaddingAndGravity(edit: EditText) {
        if (!hasExplicitEditTextPadding()) {
            val hPad = AndroidViewHandle.dpToPx(14)
            val vPad = AndroidViewHandle.dpToPx(12)
            edit.setPadding(hPad, vPad, hPad, vPad)
        }
        if (!multilineState) {
            edit.gravity = Gravity.CENTER_VERTICAL or Gravity.START
        }
    }

    protected open fun applyEditTextTypeface(editText: EditText) = Unit

    protected open fun resolveEndIconTintColorStateList(isDark: Boolean, focusAccentArgb: Int): ColorStateList {
        val defaultIconArgb = customStyleTextColor?.toArgbInt()
            ?: if (isDark) 0xFF9AA4B8.toInt() else 0xFF5F6676.toInt()
        return ColorStateList(
            arrayOf(intArrayOf(android.R.attr.state_focused), intArrayOf()),
            intArrayOf(focusAccentArgb, defaultIconArgb)
        )
    }

    protected open fun applyEditTextVisualStyling(
        container: FrameLayout,
        editText: EditText,
        isDark: Boolean
    ) {
        val activeTheme = BootstrapColorPalette.activeThemeConfig
        val focusAccentArgb = BootstrapColorPalette.resolveColor(BootstrapType.PRIMARY, isDark, activeTheme).toArgbInt()
        val bareBgArgb = customStyleBackgroundColor?.toArgbInt()
            ?: if (isDark) 0xFF161920.toInt() else 0xFFFFFFFF.toInt()
        val outlinedBoxBgArgb = customStyleBackgroundColor?.toArgbInt()
            ?: android.graphics.Color.TRANSPARENT
        val borderArgb = customStyleBorderColor?.toArgbInt()
            ?: if (isDark) 0xFF767A85.toInt() else 0xFF79747E.toInt()
        val textArgb = customStyleTextColor?.toArgbInt()
            ?: if (isDark) 0xFFECEFF4.toInt() else 0xFF1C1B1F.toInt()
        val hintArgb = if (isDark) 0xFF7B8498.toInt() else 0xFF777E8E.toInt()
        val labelArgb = if (isDark) 0xFF9AA4B8.toInt() else 0xFF5F6676.toInt()

        val til = textInputLayout
        if (isShowingLabeledMode && til != null) {
            til.boxBackgroundMode = TextInputLayout.BOX_BACKGROUND_OUTLINE
            til.isHintEnabled = true
            til.hint = labelText
            til.placeholderText = nativeWidget.hint.takeIf { it.isNotEmpty() }
            til.setPlaceholderTextColor(ColorStateList.valueOf(hintArgb))
            val rPx = resolveEffectiveBorderRadiusPx(6f)
            til.setBoxCornerRadii(rPx, rPx, rPx, rPx)
            til.boxBackgroundColor = outlinedBoxBgArgb
            val strokeStates = ColorStateList(
                arrayOf(intArrayOf(android.R.attr.state_focused), intArrayOf()),
                intArrayOf(focusAccentArgb, borderArgb)
            )
            til.setBoxStrokeColorStateList(strokeStates)
            val labelStates = ColorStateList(
                arrayOf(intArrayOf(android.R.attr.state_focused), intArrayOf()),
                intArrayOf(focusAccentArgb, labelArgb)
            )
            til.defaultHintTextColor = labelStates
            til.hintTextColor = labelStates
            til.isEnabled = isEnabled()
            if (editText.hint != null) {
                editText.hint = null
            }
            applyLabeledEditTextDefaultPaddingAndGravity(editText)
        } else {
            if (editText.hint?.toString() != nativeWidget.hint) {
                editText.hint = nativeWidget.hint
            }
            val bg = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = resolveEffectiveBorderRadiusPx(6f)
                setColor(bareBgArgb)
                val strokePx = AndroidViewHandle.dpToPx((customStyleBorderWidthPx ?: 1f).coerceAtLeast(1f)).coerceAtLeast(1)
                setStroke(strokePx, borderArgb)
            }
            editText.background = bg
            editText.setHintTextColor(hintArgb)
            val p = getPadding()
            if (p.left == 0 && p.top == 0 && p.right == 0 && p.bottom == 0 && getPaddingScale() == null) {
                val hPad = AndroidViewHandle.dpToPx(10)
                val vPad = AndroidViewHandle.dpToPx(8)
                editText.setPadding(hPad, vPad, hPad, vPad)
            }
        }

        editText.setTextColor(textArgb)
        val spSize = customStyleFontSizePx?.takeIf { it > 0f } ?: 14f
        editText.setTextSize(TypedValue.COMPLEX_UNIT_SP, spSize)
    }

    protected open fun onAfterSyncAndroidView(
        container: FrameLayout,
        editText: EditText
    ) = Unit

    override fun syncAndroidView() {
        super.syncAndroidView()
        if (!initialized) return
        AndroidViewHandle.runOnMainThread {
            val container = nativeWidget.androidView as? FrameLayout ?: return@runOnMainThread
                val isDark = AndroidViewHandle.isDarkTheme()
                val wantLabeled = !labelText.isNullOrBlank()
                val editText = ensureActiveEditText(container, wantLabeled, isDark)

                if (editText.text?.toString() != nativeWidget.text) {
                    suppressTextWatcher = true
                    try {
                        editText.setText(nativeWidget.text)
                    } finally {
                        suppressTextWatcher = false
                    }
                }

                applyEditTextVisualStyling(container, editText, isDark)

                val needsInputModeReconfig = configuredEditText !== editText ||
                    configuredPasswordState != passwordState ||
                    configuredMultilineState != multilineState
                if (needsInputModeReconfig) {
                    val preservedTypeface = editText.typeface
                    when {
                        passwordState -> {
                            editText.setSingleLine(true)
                            editText.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
                            editText.transformationMethod = PasswordTransformationMethod.getInstance()
                            editText.gravity = Gravity.CENTER_VERTICAL or Gravity.START
                            editText.imeOptions = EditorInfo.IME_ACTION_DONE
                            if (preservedTypeface != null) {
                                editText.typeface = preservedTypeface
                            }
                        }
                        multilineState -> {
                            editText.setSingleLine(false)
                            editText.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
                            editText.transformationMethod = null
                            editText.minLines = 3
                            editText.gravity = Gravity.TOP or Gravity.START
                        }
                        else -> {
                            editText.setSingleLine(true)
                            editText.inputType = InputType.TYPE_CLASS_TEXT
                            editText.transformationMethod = null
                            editText.gravity = Gravity.CENTER_VERTICAL or Gravity.START
                            editText.imeOptions = EditorInfo.IME_ACTION_DONE
                        }
                    }
                    configuredEditText = editText
                    configuredPasswordState = passwordState
                    configuredMultilineState = multilineState
                    applyEditTextTypeface(editText)
                }

                val til = textInputLayout
                if (isShowingLabeledMode && til != null) {
                    val targetEndIconMode = if (passwordState) {
                        TextInputLayout.END_ICON_PASSWORD_TOGGLE
                    } else {
                        TextInputLayout.END_ICON_NONE
                    }
                    if (til.endIconMode != targetEndIconMode) {
                        til.endIconMode = targetEndIconMode
                    }
                    if (targetEndIconMode == TextInputLayout.END_ICON_PASSWORD_TOGGLE) {
                        val focusAccentArgb = BootstrapColorPalette
                            .resolveColor(BootstrapType.PRIMARY, isDark, BootstrapColorPalette.activeThemeConfig)
                            .toArgbInt()
                        til.setEndIconTintList(resolveEndIconTintColorStateList(isDark, focusAccentArgb))
                    }
                }

                val editable = isEnabled() && !readOnlyState
                val focusableEdit = editable && isFocusable()
                editText.isEnabled = isEnabled()
                editText.isFocusable = focusableEdit
                editText.isFocusableInTouchMode = focusableEdit
                editText.isCursorVisible = focusableEdit

                val pendingFocus = consumePendingFocusSync()
                if (focusableEdit && (pendingFocus || isFocusedState())) {
                    if (!editText.hasFocus()) {
                        applyAndroidFocusToTarget(editText, true)
                    }
                } else if (!focusableEdit && editText.hasFocus()) {
                    editText.clearFocus()
                }
                onAfterSyncAndroidView(container, editText)
        }
    }
}
