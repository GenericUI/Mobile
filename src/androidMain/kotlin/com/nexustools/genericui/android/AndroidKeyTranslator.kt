package com.nexustools.genericui.android

import com.nexustools.genericui.event.KeyEvent

/**
 * Translates Android [android.view.KeyEvent] instances into normalized GenericUI [KeyEvent]s.
 */
internal object AndroidKeyTranslator {

    fun toKeyEvent(event: android.view.KeyEvent, isTargetTextInput: Boolean): KeyEvent {
        val (key, code) = resolveKeyAndCode(event)
        return KeyEvent(
            key = key,
            code = code,
            keyCode = event.keyCode,
            shiftKey = event.isShiftPressed,
            ctrlKey = event.isCtrlPressed,
            altKey = event.isAltPressed,
            metaKey = event.isMetaPressed,
            isRepeat = event.repeatCount > 0,
            isTargetTextInput = isTargetTextInput,
            fnKey = event.isFunctionPressed
        )
    }

    internal fun resolveKeyAndCode(event: android.view.KeyEvent): Pair<String, String> {
        val kc = event.keyCode
        return when (kc) {
            android.view.KeyEvent.KEYCODE_DPAD_LEFT -> "ArrowLeft" to "ArrowLeft"
            android.view.KeyEvent.KEYCODE_DPAD_RIGHT -> "ArrowRight" to "ArrowRight"
            android.view.KeyEvent.KEYCODE_DPAD_UP -> "ArrowUp" to "ArrowUp"
            android.view.KeyEvent.KEYCODE_DPAD_DOWN -> "ArrowDown" to "ArrowDown"
            android.view.KeyEvent.KEYCODE_SPACE -> " " to "Space"
            android.view.KeyEvent.KEYCODE_ENTER -> "Enter" to "Enter"
            android.view.KeyEvent.KEYCODE_NUMPAD_ENTER -> "Enter" to "NumpadEnter"
            android.view.KeyEvent.KEYCODE_ESCAPE -> "Escape" to "Escape"
            android.view.KeyEvent.KEYCODE_DEL -> "Backspace" to "Backspace"
            android.view.KeyEvent.KEYCODE_FORWARD_DEL -> "Delete" to "Delete"
            android.view.KeyEvent.KEYCODE_MOVE_HOME -> "Home" to "Home"
            android.view.KeyEvent.KEYCODE_MOVE_END -> "End" to "End"
            android.view.KeyEvent.KEYCODE_PAGE_UP -> "PageUp" to "PageUp"
            android.view.KeyEvent.KEYCODE_PAGE_DOWN -> "PageDown" to "PageDown"
            android.view.KeyEvent.KEYCODE_TAB -> "Tab" to "Tab"
            in android.view.KeyEvent.KEYCODE_F1..android.view.KeyEvent.KEYCODE_F12 -> {
                val fName = "F${kc - android.view.KeyEvent.KEYCODE_F1 + 1}"
                fName to fName
            }
            in android.view.KeyEvent.KEYCODE_A..android.view.KeyEvent.KEYCODE_Z -> {
                val lower = ('a'.code + (kc - android.view.KeyEvent.KEYCODE_A)).toChar()
                val key = if (event.isShiftPressed) lower.uppercaseChar().toString() else lower.toString()
                key to "Key${lower.uppercaseChar()}"
            }
            in android.view.KeyEvent.KEYCODE_0..android.view.KeyEvent.KEYCODE_9 -> {
                val digit = ('0'.code + (kc - android.view.KeyEvent.KEYCODE_0)).toChar()
                val key = resolvePrintableUnicodeChar(event) ?: digit.toString()
                key to "Digit$digit"
            }
            android.view.KeyEvent.KEYCODE_COMMA -> (resolvePrintableUnicodeChar(event) ?: ",") to "Comma"
            android.view.KeyEvent.KEYCODE_PERIOD -> (resolvePrintableUnicodeChar(event) ?: ".") to "Period"
            android.view.KeyEvent.KEYCODE_SLASH -> (resolvePrintableUnicodeChar(event) ?: "/") to "Slash"
            android.view.KeyEvent.KEYCODE_BACKSLASH -> (resolvePrintableUnicodeChar(event) ?: "\\") to "Backslash"
            android.view.KeyEvent.KEYCODE_SEMICOLON -> (resolvePrintableUnicodeChar(event) ?: ";") to "Semicolon"
            android.view.KeyEvent.KEYCODE_APOSTROPHE -> (resolvePrintableUnicodeChar(event) ?: "'") to "Quote"
            android.view.KeyEvent.KEYCODE_LEFT_BRACKET -> (resolvePrintableUnicodeChar(event) ?: "[") to "BracketLeft"
            android.view.KeyEvent.KEYCODE_RIGHT_BRACKET -> (resolvePrintableUnicodeChar(event) ?: "]") to "BracketRight"
            android.view.KeyEvent.KEYCODE_MINUS -> (resolvePrintableUnicodeChar(event) ?: "-") to "Minus"
            android.view.KeyEvent.KEYCODE_EQUALS -> (resolvePrintableUnicodeChar(event) ?: "=") to "Equal"
            android.view.KeyEvent.KEYCODE_GRAVE -> (resolvePrintableUnicodeChar(event) ?: "`") to "Backquote"
            android.view.KeyEvent.KEYCODE_PLUS -> "+" to "NumpadAdd"
            android.view.KeyEvent.KEYCODE_AT -> "@" to "Digit2"
            android.view.KeyEvent.KEYCODE_STAR -> "*" to "Digit8"
            android.view.KeyEvent.KEYCODE_POUND -> "#" to "Digit3"
            else -> {
                val unicode = resolvePrintableUnicodeChar(event)
                if (unicode != null) {
                    unicode to unicode
                } else {
                    val rawName = android.view.KeyEvent.keyCodeToString(kc).removePrefix("KEYCODE_")
                    val normalized = KeyEvent.normalizeKeyName(rawName)
                    normalized to rawName
                }
            }
        }
    }

    private fun resolvePrintableUnicodeChar(event: android.view.KeyEvent): String? {
        val codePoint = event.unicodeChar
        if (codePoint <= 0) return null
        if (Character.isISOControl(codePoint)) return null
        return String(Character.toChars(codePoint))
    }
}
