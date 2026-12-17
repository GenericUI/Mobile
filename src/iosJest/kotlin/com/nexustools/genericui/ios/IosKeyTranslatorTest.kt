@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package com.nexustools.genericui.ios

import com.nexustools.genericui.component.layout.Container
import com.nexustools.genericui.component.shell.Application
import com.nexustools.genericui.component.shell.Window
import com.nexustools.genericui.core.GenericUI
import com.nexustools.genericui.core.NativeFactory
import com.nexustools.genericui.event.InputFocusManager
import com.nexustools.genericui.event.KeyEvent
import com.nexustools.genericui.event.KeyShortcut
import com.nexustools.genericui.event.KeyShortcutBinding
import com.nexustools.genericui.threading.GenericUiThreading
import com.nexustools.knode.jest.dsl.JestSuite
import com.nexustools.knode.jest.dsl.JestSuiteNode
import com.nexustools.knode.jest.dsl.expect
import com.nexustools.knode.jest.dsl.jestSuite
import platform.CoreGraphics.CGRectMake
import platform.UIKit.UIKeyInputDelete
import platform.UIKit.UIKeyInputDownArrow
import platform.UIKit.UIKeyInputEnd
import platform.UIKit.UIKeyInputEscape
import platform.UIKit.UIKeyInputF1
import platform.UIKit.UIKeyInputF11
import platform.UIKit.UIKeyInputF12
import platform.UIKit.UIKeyInputHome
import platform.UIKit.UIKeyInputLeftArrow
import platform.UIKit.UIKeyInputPageDown
import platform.UIKit.UIKeyInputPageUp
import platform.UIKit.UIKeyInputRightArrow
import platform.UIKit.UIKeyInputUpArrow
import platform.UIKit.UIKeyModifierAlternate
import platform.UIKit.UIKeyModifierCommand
import platform.UIKit.UIKeyModifierControl
import platform.UIKit.UIKeyModifierShift
import platform.UIKit.UIKeyboardHIDUsageKeyboardA
import platform.UIKit.UIKeyboardHIDUsageKeyboardDeleteForward
import platform.UIKit.UIKeyboardHIDUsageKeyboardDeleteOrBackspace
import platform.UIKit.UIKeyboardHIDUsageKeyboardDownArrow
import platform.UIKit.UIKeyboardHIDUsageKeyboardEnd
import platform.UIKit.UIKeyboardHIDUsageKeyboardEscape
import platform.UIKit.UIKeyboardHIDUsageKeyboardF1
import platform.UIKit.UIKeyboardHIDUsageKeyboardF11
import platform.UIKit.UIKeyboardHIDUsageKeyboardF12
import platform.UIKit.UIKeyboardHIDUsageKeyboardHome
import platform.UIKit.UIKeyboardHIDUsageKeyboardLeftArrow
import platform.UIKit.UIKeyboardHIDUsageKeyboardPageDown
import platform.UIKit.UIKeyboardHIDUsageKeyboardPageUp
import platform.UIKit.UIKeyboardHIDUsageKeyboardReturnOrEnter
import platform.UIKit.UIKeyboardHIDUsageKeyboardRightArrow
import platform.UIKit.UIKeyboardHIDUsageKeyboardSpacebar
import platform.UIKit.UIKeyboardHIDUsageKeyboardTab
import platform.UIKit.UIKeyboardHIDUsageKeyboardUpArrow
import platform.UIKit.UIKeyboardHIDUsageKeypadEnter
import platform.UIKit.UITextField
import platform.UIKit.UITextView

@JestSuite
val iosKeyTranslatorSuite: JestSuiteNode = jestSuite("IosKeyTranslatorTest") {
    var savedActiveFactory: NativeFactory? = null

    beforeEach {
        savedActiveFactory = GenericUI.activeFactory
        InputFocusManager.reset()
        Application.current?.dispose()
        GenericUI.initialize(IosNativeFactory())
    }

    afterEach {
        InputFocusManager.reset()
        Application.current?.dispose()
        GenericUI.activeFactory = savedActiveFactory
    }

    describe("IosKeyTranslator") {
        it("mapsUiKeyInputConstantsAndKeyboardHidUsages") {
            val inputPairs = listOf(
                UIKeyInputLeftArrow to "ArrowLeft",
                UIKeyInputRightArrow to "ArrowRight",
                UIKeyInputUpArrow to "ArrowUp",
                UIKeyInputDownArrow to "ArrowDown",
                UIKeyInputEscape to "Escape",
                UIKeyInputHome to "Home",
                UIKeyInputEnd to "End",
                UIKeyInputPageUp to "PageUp",
                UIKeyInputPageDown to "PageDown",
                UIKeyInputDelete to "Delete",
                UIKeyInputF1 to "F1",
                UIKeyInputF11 to "F11",
                UIKeyInputF12 to "F12"
            )
            for ((input, expected) in inputPairs) {
                val ev = UikitGeometryAndColorUtil.translateUiKey(
                    chars = input,
                    keyCode = 0L,
                    modifierFlags = 0L,
                    isTargetTextInput = false
                )
                expect(ev.key).toBe(expected)
            }

            val hidPairs = listOf(
                UIKeyboardHIDUsageKeyboardLeftArrow to "ArrowLeft",
                UIKeyboardHIDUsageKeyboardRightArrow to "ArrowRight",
                UIKeyboardHIDUsageKeyboardUpArrow to "ArrowUp",
                UIKeyboardHIDUsageKeyboardDownArrow to "ArrowDown",
                UIKeyboardHIDUsageKeyboardEscape to "Escape",
                UIKeyboardHIDUsageKeyboardF1 to "F1",
                UIKeyboardHIDUsageKeyboardF11 to "F11",
                UIKeyboardHIDUsageKeyboardF12 to "F12",
                UIKeyboardHIDUsageKeyboardHome to "Home",
                UIKeyboardHIDUsageKeyboardEnd to "End",
                UIKeyboardHIDUsageKeyboardPageUp to "PageUp",
                UIKeyboardHIDUsageKeyboardPageDown to "PageDown",
                UIKeyboardHIDUsageKeyboardDeleteForward to "Delete",
                UIKeyboardHIDUsageKeyboardDeleteOrBackspace to "Backspace",
                UIKeyboardHIDUsageKeyboardReturnOrEnter to "Enter",
                UIKeyboardHIDUsageKeypadEnter to "Enter",
                UIKeyboardHIDUsageKeyboardTab to "Tab",
                UIKeyboardHIDUsageKeyboardSpacebar to " "
            )
            for ((hid, expected) in hidPairs) {
                val ev = UikitGeometryAndColorUtil.translateUiKey(
                    chars = "",
                    keyCode = hid,
                    modifierFlags = 0L,
                    isTargetTextInput = false
                )
                expect(ev.key).toBe(expected)
            }

            val modEv = UikitGeometryAndColorUtil.translateUiKey(
                chars = "\u0001",
                keyCode = UIKeyboardHIDUsageKeyboardA,
                modifierFlags = UIKeyModifierCommand or UIKeyModifierControl or UIKeyModifierAlternate or UIKeyModifierShift,
                isTargetTextInput = true
            )
            expect(modEv.key).toBe("A")
            expect(modEv.metaKey).toBe(true)
            expect(modEv.ctrlKey).toBe(true)
            expect(modEv.altKey).toBe(true)
            expect(modEv.shiftKey).toBe(true)
            expect(modEv.isTargetTextInput).toBe(true)

            val (mappedF11, mappedMods) = UikitGeometryAndColorUtil.toUikitKeyInputAndModifiers(
                KeyShortcut(key = "F11", ctrlOrCmd = true, shift = true)
            )
            expect(mappedF11).toBe(UIKeyInputF11)
            expect((mappedMods and UIKeyModifierCommand) != 0L).toBe(true)
            expect((mappedMods and UIKeyModifierShift) != 0L).toBe(true)
        }

        it("distinguishesReadOnlyUiTextViewFromEditableTextInputsAndWiresWindowShortcuts") {
            val window = Window("iOS Shortcuts").apply {
                setContent(Container("div"))
            }
            window.show(GenericUI.activeFactory)
            val impl = window.nativeImpl as IosWindowImpl
            try {
                var hits = 0
                window.shortcuts.register(
                    KeyShortcutBinding(
                        id = "play",
                        shortcuts = listOf(KeyShortcut.bare(" ")),
                        allowInTextInput = false,
                        action = {
                            hits++
                            true
                        }
                    )
                )

                // Read-only UITextView (e.g. MarkdownView) must NOT count as editable text input
                val readOnlyTextView = UITextView(frame = CGRectMake(0.0, 0.0, 100.0, 40.0)).apply {
                    setEditable(false)
                }
                val readOnlyCountsAsInput = (readOnlyTextView as? UITextField != null) ||
                    ((readOnlyTextView as? UITextView)?.isEditable() == true)
                expect(readOnlyCountsAsInput).toBe(false)
                expect(impl.dispatchShortcutKeyDown(KeyEvent(" ", isTargetTextInput = readOnlyCountsAsInput))).toBe(true)
                GenericUiThreading.flushAllQueues()
                expect(hits).toBe(1)

                // Editable UITextView MUST count as editable text input and suppress non-input shortcuts
                val editableTextView = UITextView(frame = CGRectMake(0.0, 0.0, 100.0, 40.0)).apply {
                    setEditable(true)
                }
                val editableCountsAsInput = (editableTextView as? UITextField != null) ||
                    ((editableTextView as? UITextView)?.isEditable() == true)
                expect(editableCountsAsInput).toBe(true)
                expect(impl.dispatchShortcutKeyDown(KeyEvent(" ", isTargetTextInput = editableCountsAsInput))).toBe(false)
                GenericUiThreading.flushAllQueues()
                expect(hits).toBe(1)
            } finally {
                window.close()
            }
        }

        it("syncsTokenBasedInputFocusManagerInIosTextInputImpl") {
            val implA = IosTextInputImpl()
            val implB = IosStyledTextInputImpl()
            try {
                implA.setFocusedState(true)
                expect(InputFocusManager.isTypingInTextInput).toBe(true)

                implB.setFocusedState(true)
                expect(InputFocusManager.isTypingInTextInput).toBe(true)

                implA.setFocusedState(false)
                expect(InputFocusManager.isTypingInTextInput).toBe(true)

                implB.setReadOnly(true)
                expect(InputFocusManager.isTypingInTextInput).toBe(false)

                implB.setReadOnly(false)
                expect(InputFocusManager.isTypingInTextInput).toBe(true)

                implB.dispose()
                expect(InputFocusManager.isTypingInTextInput).toBe(false)
            } finally {
                implA.dispose()
                implB.dispose()
            }
        }
    }
}
