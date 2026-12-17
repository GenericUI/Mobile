package com.nexustools.genericui.android

import android.content.Context
import android.view.KeyEvent as AndroidKeyEvent
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import com.nexustools.genericui.component.form.TextField
import com.nexustools.genericui.component.form.styled.StyledTextField
import com.nexustools.genericui.component.fragment.Fragment
import com.nexustools.genericui.component.layout.VStack
import com.nexustools.genericui.component.shell.Application
import com.nexustools.genericui.core.GenericUI
import com.nexustools.genericui.event.InputFocusManager
import com.nexustools.genericui.event.KeyShortcut
import com.nexustools.genericui.event.KeyShortcutBinding
import com.nexustools.genericui.tests.android.AndroidHostTestKit
import com.nexustools.genericui.threading.GenericUiThreading
import com.nexustools.knode.jest.dsl.JestSuite
import com.nexustools.knode.jest.dsl.JestSuiteNode
import com.nexustools.knode.jest.dsl.expect
import com.nexustools.knode.jest.dsl.jestSuite

private class AndroidShortcutTestActivity : GenericUiFragmentActivity() {
    val textField = TextField().apply { id = "search-input" }
    val rootContainer = VStack().apply {
        addChild(textField)
    }
    val fragmentInstance = object : Fragment() {
        init {
            addChild(rootContainer)
        }
    }

    override fun createFragment(): Fragment = fragmentInstance
}

private fun findDescendantEditText(view: View?): EditText? {
    if (view == null) return null
    if (view is EditText) return view
    if (view is ViewGroup) {
        for (i in 0 until view.childCount) {
            val found = findDescendantEditText(view.getChildAt(i))
            if (found != null) return found
        }
    }
    return null
}

@JestSuite
val androidKeyTranslatorSuite: JestSuiteNode = jestSuite("AndroidKeyTranslatorTest") {
    lateinit var context: Context

    beforeEach {
        InputFocusManager.reset()
        Application.current?.dispose()
        GenericUI.activeFactory = null
        context = AndroidHostTestKit.application()
        AndroidViewHandle.activeContext = context
        GenericUI.initialize(AndroidNativeFactory(context))
    }

    afterEach {
        InputFocusManager.reset()
        Application.current?.dispose()
        GenericUI.activeFactory = null
        AndroidViewHandle.activeContext = null
    }

    describe("AndroidKeyTranslator") {
        it("mapsNavigationFunctionLetterDigitAndPunctuationKeyCodesWithModifiers") {
            val cases = listOf(
                AndroidKeyEvent.KEYCODE_DPAD_LEFT to "ArrowLeft",
                AndroidKeyEvent.KEYCODE_DPAD_RIGHT to "ArrowRight",
                AndroidKeyEvent.KEYCODE_DPAD_UP to "ArrowUp",
                AndroidKeyEvent.KEYCODE_DPAD_DOWN to "ArrowDown",
                AndroidKeyEvent.KEYCODE_SPACE to " ",
                AndroidKeyEvent.KEYCODE_ENTER to "Enter",
                AndroidKeyEvent.KEYCODE_NUMPAD_ENTER to "Enter",
                AndroidKeyEvent.KEYCODE_ESCAPE to "Escape",
                AndroidKeyEvent.KEYCODE_DEL to "Backspace",
                AndroidKeyEvent.KEYCODE_FORWARD_DEL to "Delete",
                AndroidKeyEvent.KEYCODE_MOVE_HOME to "Home",
                AndroidKeyEvent.KEYCODE_MOVE_END to "End",
                AndroidKeyEvent.KEYCODE_PAGE_UP to "PageUp",
                AndroidKeyEvent.KEYCODE_PAGE_DOWN to "PageDown",
                AndroidKeyEvent.KEYCODE_TAB to "Tab",
                AndroidKeyEvent.KEYCODE_F1 to "F1",
                AndroidKeyEvent.KEYCODE_F11 to "F11",
                AndroidKeyEvent.KEYCODE_F12 to "F12",
                AndroidKeyEvent.KEYCODE_A to "a",
                AndroidKeyEvent.KEYCODE_Z to "z",
                AndroidKeyEvent.KEYCODE_0 to "0",
                AndroidKeyEvent.KEYCODE_9 to "9",
                AndroidKeyEvent.KEYCODE_COMMA to ",",
                AndroidKeyEvent.KEYCODE_PERIOD to ".",
                AndroidKeyEvent.KEYCODE_MINUS to "-",
                AndroidKeyEvent.KEYCODE_EQUALS to "="
            )

            for ((keyCode, expectedKey) in cases) {
                val raw = AndroidKeyEvent(AndroidKeyEvent.ACTION_DOWN, keyCode)
                val translated = AndroidKeyTranslator.toKeyEvent(raw, isTargetTextInput = false)
                expect(translated.key).toBe(expectedKey)
                expect(translated.keyCode).toBe(keyCode)
                expect(translated.isTargetTextInput).toBe(false)
            }

            val modEvent = AndroidKeyEvent(
                0L,
                0L,
                AndroidKeyEvent.ACTION_DOWN,
                AndroidKeyEvent.KEYCODE_F,
                2,
                AndroidKeyEvent.META_CTRL_ON or
                    AndroidKeyEvent.META_ALT_ON or
                    AndroidKeyEvent.META_SHIFT_ON or
                    AndroidKeyEvent.META_META_ON
            )
            val translatedMod = AndroidKeyTranslator.toKeyEvent(modEvent, isTargetTextInput = true)
            expect(translatedMod.key).toBe("F")
            expect(translatedMod.code).toBe("KeyF")
            expect(translatedMod.ctrlKey).toBe(true)
            expect(translatedMod.altKey).toBe(true)
            expect(translatedMod.shiftKey).toBe(true)
            expect(translatedMod.metaKey).toBe(true)
            expect(translatedMod.isRepeat).toBe(true)
            expect(translatedMod.isTargetTextInput).toBe(true)
        }

        it("dispatchesWindowShortcutsInActivityAndRespectsEditTextFocus") {
            val controller = AndroidHostTestKit.buildActivity(AndroidShortcutTestActivity::class.java).setup()
            try {
                val activity = controller.get()
                AndroidHostTestKit.idleLooper(activity.mainLooper)

                var playPauseHits = 0
                var fullscreenHits = 0
                activity.activityWindow.shortcuts.register(
                    KeyShortcutBinding(
                        id = "play-pause",
                        shortcuts = listOf(KeyShortcut.bare(" ")),
                        allowInTextInput = false,
                        action = {
                            playPauseHits++
                            true
                        }
                    )
                )
                activity.activityWindow.shortcuts.register(
                    KeyShortcutBinding(
                        id = "toggle-fs",
                        shortcuts = listOf(KeyShortcut.bare("F11")),
                        allowInTextInput = true,
                        action = {
                            fullscreenHits++
                            true
                        }
                    )
                )

                val spaceDown = AndroidKeyEvent(AndroidKeyEvent.ACTION_DOWN, AndroidKeyEvent.KEYCODE_SPACE)
                expect(activity.dispatchKeyEvent(spaceDown)).toBe(true)
                GenericUiThreading.flushAllQueues()
                expect(playPauseHits).toBe(1)

                val editText = (activity.textField.nativeImpl as AndroidTextInputImpl).let { impl ->
                    findDescendantEditText(impl.ensureAndroidView(activity))
                }
                expect(editText).toBeNotNull()
                editText!!.requestFocus()
                AndroidHostTestKit.idleLooper(activity.mainLooper)
                expect(editText.hasFocus()).toBe(true)

                // When EditText holds focus, non-text-input shortcut must NOT intercept Space
                expect(
                    activity.activityWindowImpl.dispatchShortcutKeyDown(
                        AndroidKeyTranslator.toKeyEvent(spaceDown, isTargetTextInput = true)
                    )
                ).toBe(false)
                activity.dispatchKeyEvent(spaceDown)
                GenericUiThreading.flushAllQueues()
                expect(playPauseHits).toBe(1)

                // allowInTextInput = true (F11) must still fire even when EditText is focused
                val f11Down = AndroidKeyEvent(AndroidKeyEvent.ACTION_DOWN, AndroidKeyEvent.KEYCODE_F11)
                expect(activity.dispatchKeyEvent(f11Down)).toBe(true)
                GenericUiThreading.flushAllQueues()
                expect(fullscreenHits).toBe(1)
            } finally {
                controller.pause().stop().destroy()
            }
        }

        it("syncsTokenBasedInputFocusManagerWithoutLateBlurClobber") {
            val implA = AndroidTextInputImpl()
            val implB = AndroidStyledTextInputImpl()
            try {
                implA.setFocusedState(true)
                expect(InputFocusManager.isTypingInTextInput).toBe(true)

                implB.setFocusedState(true)
                expect(InputFocusManager.isTypingInTextInput).toBe(true)

                // Late blur from Field A must NOT clear Field B's focus token
                implA.setFocusedState(false)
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
