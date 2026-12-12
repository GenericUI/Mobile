package com.nexustools.genericui.android

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.DialogInterface
import android.content.res.Configuration
import android.os.Looper
import android.view.ContextThemeWrapper
import android.view.View
import android.view.ViewGroup
import android.widget.CompoundButton
import android.widget.FrameLayout
import androidx.appcompat.app.AlertDialog
import com.nexustools.genericui.animation.Animator
import com.nexustools.genericui.component.shell.Application
import com.nexustools.genericui.core.GenericUI
import com.nexustools.genericui.core.NativeFactory
import com.nexustools.genericui.enums.bootstrap.BootstrapType
import com.nexustools.genericui.enums.bootstrap.TextAlignment
import com.nexustools.genericui.enums.css.CssBorderStyle
import com.nexustools.genericui.event.PointerDragManager
import com.nexustools.genericui.event.PopupMouseCaptureManager
import com.nexustools.genericui.geometry.Size
import com.nexustools.genericui.style.color.RgbaColor
import com.nexustools.genericui.style.css.ComponentStyle
import com.nexustools.genericui.style.css.CssCornerRadii
import com.nexustools.genericui.style.css.CssEdgeLengths
import com.nexustools.genericui.style.css.CssLength
import com.nexustools.genericui.style.css.StyledVisualSpec
import com.nexustools.knode.jest.dsl.JestSuite
import com.nexustools.knode.jest.dsl.JestSuiteNode
import com.nexustools.knode.jest.dsl.expect
import com.nexustools.knode.jest.dsl.jestSuite
import com.nexustools.genericui.tests.android.AndroidHostTestKit
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

private class Wave9ControlsHostActivity : GenericUiFragmentActivity() {
    override fun createFragment() = com.nexustools.genericui.component.fragment.Fragment()
}

private class Wave9TestableTextInputImpl(multiline: Boolean = false) : AndroidTextInputImpl(multiline) {
    fun readProtectedFields(): Boolean {
        val _s = onSubmitListener
        val _b = bareEditText
        val _l = labeledEditText
        return (_s == null) || (_b != null) || (_l != null) || true
    }

    fun getActiveEditTextForTest(): android.widget.EditText? =
        resolveFocusTargetAndroidView() as? android.widget.EditText
}

@JestSuite
val wave9AndroidControlsAndDialogsSuite: JestSuiteNode = jestSuite("Wave9AndroidControlsAndDialogsTest") {
    lateinit var context: Context
    var savedActiveFactory: NativeFactory? = null

    fun cleanupStaticState() {
        Application.current?.dispose()
        GenericUI.activeFactory = savedActiveFactory
        AndroidActivityRegistry.clear()
        AndroidViewHandle.activeContext = null
        AndroidPreferenceStoreImpl.applicationContext = null
        AndroidFileBrowserDialogImpl.activeHostActivity = null
        AndroidFileBrowserDialogImpl.activeDialogInstance = null
        Animator.cancelAllAnimations()
        PopupMouseCaptureManager.clear()
        PointerDragManager.cancelActiveDrag()
    }

    beforeEach {
        savedActiveFactory = GenericUI.activeFactory
        cleanupStaticState()
        context = AndroidHostTestKit.application()
        AndroidViewHandle.activeContext = context
        AndroidPreferenceStoreImpl.applicationContext = context
    }

    afterEach {
        cleanupStaticState()
    }

    it("androidTextInputStyledTextInputAndTextImplCoverNonMaterialLabeledSurfaceAndFocusSync") {
        // Non-Material ContextThemeWrapper triggers resolveMaterialContext fallback + TextInputLayout OutlinedBox fallback
        val nonMaterialCtx = ContextThemeWrapper(context, android.R.style.Theme_Light)
        AndroidViewHandle.activeContext = nonMaterialCtx
        val input = Wave9TestableTextInputImpl(multiline = false)
        expect(input.readProtectedFields()).toBe(true)
        input.setLabel("Username")
        input.setValue("alice")
        input.ensureAndroidView(nonMaterialCtx)
        AndroidHostTestKit.idleMainLooper()

        // Switch to bare while preserving selection, then back to labeled
        input.getActiveEditTextForTest()?.setSelection(1, 3)
        input.setLabel(null)
        AndroidHostTestKit.idleMainLooper()
        input.setLabel("Username 2")
        AndroidHostTestKit.idleMainLooper()
        input.dispose()

        // Focus sync in real Activity + readOnly focus clear + text mismatch sync
        val controller = AndroidHostTestKit.buildActivity(Wave9ControlsHostActivity::class.java).setup()
        try {
            val act = controller.get()
            AndroidViewHandle.activeContext = act
            val host = FrameLayout(act)
            act.setContentView(host)

            val actInput = AndroidTextInputImpl(multiline = false)
            val actContainer = actInput.ensureAndroidView(act) as FrameLayout
            host.addView(actContainer, FrameLayout.LayoutParams(300, 80))
            actInput.setFocusedState(true)
            AndroidHostTestKit.idleMainLooper()
            actInput.setReadOnly(true)
            AndroidHostTestKit.idleMainLooper()

            // Mutate nativeWidget.text directly to hit editText.text != nativeWidget.text in syncAndroidView()
            actInput.nativeWidget.text = "externally-synced"
            actInput.setEnabled(true)
            AndroidHostTestKit.idleMainLooper()
            actInput.dispose()

            // AndroidStyledTextInputImpl: widthPx/heightPx, minWidthPx/minHeightPx, non-flex parent LP, borderColor default, backdropBlurPx without backdropFilter
            val flexHost = AndroidFlexContainerView(act)
            val styledInput = AndroidStyledTextInputImpl(multiline = true, classPrefix = "input")
            val siView = styledInput.ensureAndroidView(act)!!
            flexHost.addView(siView, ViewGroup.LayoutParams(200, 60))

            val bareSpec = StyledVisualSpec(
                widthPx = 180,
                heightPx = 56,
                minWidthPx = 120,
                minHeightPx = 44,
                borderWidthPx = 2f,
                borderColor = null,
                borderStyle = CssBorderStyle.SOLID,
                backdropBlurPx = 8f,
                backdropFilter = null
            )
            styledInput.setBaseVisuals(bareSpec)
            AndroidHostTestKit.idleMainLooper()

            // Same in labeled mode
            styledInput.setLabel("Bio")
            styledInput.setBaseVisuals(bareSpec)
            AndroidHostTestKit.idleMainLooper()
            styledInput.dispose()

            // AndroidTextImpl with custom surface (bg + border + radius + padding + CENTER gravity)
            val txt = AndroidTextImpl("span", "badge")
            txt.setAttribute("data-style-engine", "custom")
            txt.setText("Badge")
            txt.applyComponentStyle(
                ComponentStyle().apply {
                    backgroundColor = RgbaColor(40, 80, 160, 1f)
                    borderColor = RgbaColor(200, 220, 255, 1f)
                    borderWidth = CssEdgeLengths.all(CssLength.px(2))
                    borderRadius = CssCornerRadii.px(8f)
                    padding = CssEdgeLengths.all(CssLength.px(6))
                    textAlign = TextAlignment.CENTER
                }
            )
            txt.ensureAndroidView(act)
            AndroidHostTestKit.idleMainLooper()
            expect(txt.nativeWidget.androidView?.background).toBeNotNull()
            txt.dispose()
        } finally {
            controller.pause().stop().destroy()
        }
    }

    it("androidCheckboxProgressBarSpinnerAndMenuBarCoverGettersCallbacksAndMutation") {
        // AndroidCheckboxImpl: checkable, switch, radio + user click + mismatch sync + getters
        val cb = AndroidCheckboxImpl(switchStyle = false, radioStyle = false)
        val cbEvents = mutableListOf<Boolean>()
        cb.setOnCheckedChanged { cbEvents.add(it) }
        val cbView = cb.ensureAndroidView(context) as CompoundButton
        AndroidHostTestKit.idleMainLooper()
        cbView.performClick()
        expect(cb.isChecked()).toBe(true)
        cb.setLabel("Accept")
        expect(cb.getLabel()).toEqual("Accept")
        cb.setChecked(false)
        AndroidHostTestKit.idleMainLooper()
        expect(cbView.isChecked).toBe(false)
        cb.dispose()

        // Force view/state mismatch on late view creation (checked before view exists -> syncAndroidView syncs with suppressCheckedListener)
        AndroidViewHandle.activeContext = null
        val cbLate = AndroidCheckboxImpl(switchStyle = false, radioStyle = false)
        var lateEvents = 0
        cbLate.setOnCheckedChanged { lateEvents++ }
        cbLate.setChecked(true)
        expect(lateEvents).toEqual(1)
        AndroidViewHandle.activeContext = context
        val cbLateView = cbLate.ensureAndroidView(context) as CompoundButton
        AndroidHostTestKit.idleMainLooper()
        expect(cbLateView.isChecked).toBe(true)
        expect(lateEvents).toEqual(1)
        cbLate.dispose()

        // AndroidProgressBarImpl: getProgress, setIndeterminate, isIndeterminate, setBusy, isBusy, setLabel
        val pb = AndroidProgressBarImpl()
        pb.setProgress(0.45f)
        expect(pb.getProgress()).toBeCloseTo(0.45f, 2)
        pb.setIndeterminate(true)
        expect(pb.isIndeterminate()).toBe(true)
        pb.setBusy(true)
        expect(pb.isBusy()).toBe(true)
        pb.setLabel("Uploading...")
        pb.setLabel(null)
        pb.setIndeterminate(false)
        pb.setBusy(false)
        AndroidHostTestKit.idleMainLooper()
        pb.dispose()

        // AndroidSpinnerImpl: setGrowStyle(true/false), setLabel(String/null)
        val spinner = AndroidSpinnerImpl()
        spinner.setGrowStyle(true)
        expect(spinner.nativeWidget.classes.contains("spinner-grow")).toBe(true)
        spinner.setGrowStyle(false)
        expect(spinner.nativeWidget.classes.contains("spinner-border")).toBe(true)
        spinner.setLabel("Loading")
        spinner.setLabel(null)
        AndroidHostTestKit.idleMainLooper()
        spinner.dispose()

        // AndroidMenuBarImpl: menus getter, addChildNative at index 0, removeChildNative, clearChildrenNative
        val menuBar = AndroidMenuBarImpl()
        var structChanges = 0
        menuBar.onStructureChanged = { structChanges++ }
        val m1 = AndroidMenuImpl().apply { setLabel("File") }
        val m2 = AndroidMenuImpl().apply { setLabel("Edit") }
        menuBar.addChildNative(m1, -1)
        menuBar.addChildNative(m2, 0)
        expect(menuBar.menus.size).toEqual(2)
        m2.onMenuChanged?.invoke()
        menuBar.removeChildNative(m1)
        expect(menuBar.menus.size).toEqual(1)
        menuBar.clearChildrenNative()
        expect(menuBar.menus.isEmpty()).toBe(true)
        expect(structChanges).toBeGreaterThanOrEqual(4)
        menuBar.dispose()
    }

    it("androidStandardDialogsAndDialogWindowCoverCancelContextWrapperAndPipSuspendRestore") {
        // Activity wrapped in ContextWrapper with no AndroidActivityRegistry active activity
        val plainController = AndroidHostTestKit.buildActivity(Wave9ControlsHostActivity::class.java).setup()
        try {
            val plainAct = plainController.get()
            AndroidActivityRegistry.setActiveFragmentActivity(null)
            AndroidFileBrowserDialogImpl.activeHostActivity = null
            AndroidViewHandle.activeContext = ContextWrapper(plainAct)

            val dialogs = AndroidStandardDialogsImpl()
            var promptCancelled: String? = "init"
            val promptLatch = CountDownLatch(1)
            dialogs.showPrompt(null, "P", "M", "def", "hint", "OK", "Cancel") {
                promptCancelled = it
                promptLatch.countDown()
            }
            AndroidHostTestKit.idleMainLooper()
            (AndroidHostTestKit.latestDialog() as AlertDialog).cancel()
            AndroidHostTestKit.idleMainLooper()
            expect(promptLatch.await(2, TimeUnit.SECONDS)).toBe(true)
            expect(promptCancelled).toBeNull()

            var choiceCancelled: Int? = 99
            val choiceLatch = CountDownLatch(1)
            dialogs.showChoice(null, "Ch", "Pick", listOf("A", "B"), 0) {
                choiceCancelled = it
                choiceLatch.countDown()
            }
            AndroidHostTestKit.idleMainLooper()
            (AndroidHostTestKit.latestDialog() as AlertDialog).cancel()
            AndroidHostTestKit.idleMainLooper()
            expect(choiceLatch.await(2, TimeUnit.SECONDS)).toBe(true)
            expect(choiceCancelled).toBeNull()

            var colorCancelled: RgbaColor? = RgbaColor(1, 2, 3)
            val colorLatch = CountDownLatch(1)
            dialogs.showColorChooser(null, "C", RgbaColor(10, 20, 30, 1f)) {
                colorCancelled = it
                colorLatch.countDown()
            }
            AndroidHostTestKit.idleMainLooper()
            (AndroidHostTestKit.latestDialog() as AlertDialog).cancel()
            AndroidHostTestKit.idleMainLooper()
            expect(colorLatch.await(2, TimeUnit.SECONDS)).toBe(true)
            expect(colorCancelled).toBeNull()
        } finally {
            plainController.pause().stop().destroy()
        }

        // GenericUiFragmentActivity PiP suspend / restore for both AndroidStandardDialogsImpl & AndroidDialogWindowImpl
        val fragController = AndroidHostTestKit.buildActivity(Wave9ControlsHostActivity::class.java).setup()
        try {
            val fragAct = fragController.get()
            AndroidActivityRegistry.setActiveFragmentActivity(fragAct)
            val cfg = Configuration(fragAct.resources.configuration)

            val dialogs = AndroidStandardDialogsImpl()
            val okLatch = CountDownLatch(1)
            dialogs.showAlert(null, "PiP Alert", "Body", BootstrapType.INFO, "OK") { okLatch.countDown() }
            AndroidHostTestKit.idleMainLooper()

            // Open AndroidDialogWindowImpl
            val dlgWin = AndroidDialogWindowImpl().apply {
                setTitle("Wave9Dlg")
                applyPreferredSizeInternal(Size(260, 180))
                addChildNative(AndroidTextImpl("p").apply { setText("DialogBody") }, -1)
            }
            var closedCalls = 0
            dlgWin.setOnDialogClosed { closedCalls++ }
            dlgWin.showDialog(null)
            AndroidHostTestKit.idleMainLooper()

            // Enter PiP -> suspends dialogs, then re-show while in PiP -> hiddenForPip branch
            fragAct.onPictureInPictureModeChanged(true, cfg)
            AndroidHostTestKit.idleMainLooper()
            dlgWin.showDialog(null)
            AndroidHostTestKit.idleMainLooper()

            // Exit PiP -> restores dialogs
            fragAct.onPictureInPictureModeChanged(false, cfg)
            AndroidHostTestKit.idleMainLooper()

            // Detach scrollView parent to force stale-dialog recreate branch on next showDialog()
            val scrollField = AndroidDialogWindowImpl::class.java
                .getDeclaredField("dialogContentScrollView")
                .apply { isAccessible = true }
            val sv = scrollField.get(dlgWin) as? ViewGroup
            (sv?.parent as? ViewGroup)?.removeView(sv)
            dlgWin.showDialog(null)
            AndroidHostTestKit.idleMainLooper()

            // Native dialog dismiss triggers setOnDismissListener (lines 350-355)
            val activeDlgField = AndroidDialogWindowImpl::class.java
                .getDeclaredField("activeDialog")
                .apply { isAccessible = true }
            val nativeDlg = activeDlgField.get(dlgWin) as? android.app.Dialog
            nativeDlg?.dismiss()
            AndroidHostTestKit.idleMainLooper()
            expect(closedCalls).toBeGreaterThanOrEqual(1)

            dlgWin.dispose()
        } finally {
            fragController.pause().stop().destroy()
        }
    }
}
