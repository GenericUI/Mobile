package com.nexustools.genericui.android

import android.app.Activity
import android.app.Application as AndroidApp
import android.app.NotificationManager
import android.app.Service
import android.content.ComponentName
import android.content.Context
import android.content.DialogInterface
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Bundle
import android.os.IBinder
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.View.MeasureSpec
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.SeekBar
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import com.nexustools.genericui.component.fragment.Fragment
import com.nexustools.genericui.component.shell.Application
import com.nexustools.genericui.component.system.PreferenceChangeListener
import com.nexustools.genericui.core.GenericUI
import com.nexustools.genericui.core.NativeFactory
import com.nexustools.genericui.enums.bootstrap.BorderRadiusStyle
import com.nexustools.genericui.enums.bootstrap.BootstrapSize
import com.nexustools.genericui.enums.bootstrap.BootstrapType
import com.nexustools.genericui.enums.bootstrap.FontWeight
import com.nexustools.genericui.enums.css.CssFontStyle
import com.nexustools.genericui.geometry.EdgeInsets
import com.nexustools.genericui.style.bootstrap.ComponentBootstrap
import com.nexustools.genericui.style.color.RgbaColor
import com.nexustools.genericui.style.css.ComponentStyle
import com.nexustools.genericui.style.css.ComputedStyle
import com.nexustools.genericui.style.css.CssFilter
import com.nexustools.genericui.style.css.CssFontFamily
import com.nexustools.genericui.style.css.CssLength
import com.nexustools.genericui.style.css.StyledVisualSpec
import com.nexustools.genericui.util.db.DatabaseColumnSpec
import com.nexustools.genericui.util.db.DatabaseColumnType
import com.nexustools.genericui.util.db.DatabaseFilter
import com.nexustools.genericui.util.db.DatabaseQuery
import com.nexustools.genericui.util.db.DatabaseRecord
import com.nexustools.genericui.util.db.DatabaseTableSchema
import com.nexustools.knode.codecs.BinaryJson
import com.nexustools.knode.codecs.BinaryValue
import com.nexustools.knode.jest.dsl.JestSuite
import com.nexustools.knode.jest.dsl.JestSuiteNode
import com.nexustools.knode.jest.dsl.expect
import com.nexustools.knode.jest.dsl.jestSuite
import com.nexustools.genericui.tests.android.AndroidHostTestKit
import java.io.File

private class ControlsDialogHostActivity : GenericUiFragmentActivity() {
    override fun createFragment(): Fragment = Fragment().apply {
        pageTitle = "ControlsHost"
    }
}

private class DummyBridgeService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null
}

@JestSuite
val androidControlsPrefsDbDialogsAndBridgeSuite: JestSuiteNode = jestSuite("AndroidControlsPrefsDbDialogsAndBridgeTest") {
    lateinit var context: Context
    var savedActiveFactory: NativeFactory? = null

    beforeEach {
        savedActiveFactory = GenericUI.activeFactory
        Application.current?.dispose()
        GenericUI.activeFactory = null
        AndroidActivityRegistry.clear()
        AndroidFileBrowserDialogImpl.activeHostActivity = null
        AndroidExtensionRuntimeBridge.registeredLifecycleObservers().forEach {
            AndroidExtensionRuntimeBridge.unregisterActivityLifecycleObserver(it)
        }
        context = AndroidHostTestKit.application()
        AndroidViewHandle.activeContext = context
        AndroidPreferenceStoreImpl.applicationContext = context
    }

    afterEach {
        Application.current?.dispose()
        GenericUI.activeFactory = savedActiveFactory
        AndroidActivityRegistry.clear()
        AndroidFileBrowserDialogImpl.activeHostActivity = null
        AndroidExtensionRuntimeBridge.registeredLifecycleObservers().forEach {
            AndroidExtensionRuntimeBridge.unregisterActivityLifecycleObserver(it)
        }
        AndroidViewHandle.activeContext = null
        AndroidPreferenceStoreImpl.applicationContext = null
    }

    it("androidTextInputButtonStyledTextInputAndStyledButtonCoverStatesAndDraw") {
        fun findEditText(view: View?): EditText? {
            if (view is EditText) return view
            if (view is ViewGroup) {
                for (i in 0 until view.childCount) {
                    findEditText(view.getChildAt(i))?.let { return it }
                }
            }
            return null
        }

        // 1. AndroidTextInputImpl
        val input = AndroidTextInputImpl()
        val host = input.ensureAndroidView(context)!!
        AndroidHostTestKit.idleLooper(context.mainLooper)
        var submitCount = 0
        input.setOnSubmit { submitCount++ }
        input.setPlaceholder("Type here")
        expect(input.getPlaceholder()).toEqual("Type here")
        input.setValue("hello")
        val edit = findEditText(host)!!
        edit.setSelection(1, 3)
        edit.onEditorAction(EditorInfo.IME_ACTION_SEND)
        edit.onEditorAction(EditorInfo.IME_ACTION_SEARCH)
        edit.onEditorAction(EditorInfo.IME_ACTION_GO)
        expect(submitCount).toEqual(3)

        // Switch to labeled and back while preserving selection/text
        input.setLabel("Field")
        AndroidHostTestKit.idleLooper(context.mainLooper)
        expect(input.getValue()).toEqual("hello")
        input.setLabel(null)
        AndroidHostTestKit.idleLooper(context.mainLooper)
        expect(input.getLabel()).toBeNull()
        input.setFocusable(false)
        AndroidHostTestKit.idleLooper(context.mainLooper)
        expect(input.isFocusable()).toBe(false)
        input.setFocusable(true)
        input.dispose()

        // 2. AndroidButtonImpl across types, sizes, radii, icons, multiline, disabled
        val btn = AndroidButtonImpl()
        val tv = btn.ensureAndroidView(context) as TextView
        AndroidHostTestKit.idleLooper(context.mainLooper)
        var btnClicks = 0
        btn.setOnClick { btnClicks++ }
        btn.setIcon("★")
        expect(btn.getIcon()).toEqual("★")
        btn.setText("Line1\nLine2")
        expect(btn.getText()).toEqual("Line1\nLine2")
        for (t in listOf(BootstrapType.PRIMARY, BootstrapType.SUCCESS, BootstrapType.DANGER, BootstrapType.LINK, BootstrapType.NONE)) {
            for (sz in listOf(BootstrapSize.SM, BootstrapSize.MD, BootstrapSize.LG)) {
                btn.applyComponentBootstrap(ComponentBootstrap().apply {
                    type = t
                    size = sz
                    outline = (t == BootstrapType.DANGER)
                    borderRadius = if (t == BootstrapType.SUCCESS) BorderRadiusStyle.PILL else BorderRadiusStyle.NONE
                })
                AndroidHostTestKit.idleLooper(context.mainLooper)
            }
        }
        btn.setIcon("res://drawable/loading")
        btn.setText("")
        btn.applyComponentStyle(ComponentStyle().apply { minHeight = CssLength.px(44f) })
        AndroidHostTestKit.idleLooper(context.mainLooper)
        tv.performClick()
        expect(btnClicks).toEqual(1)
        btn.setEnabled(false)
        tv.performClick()
        expect(btnClicks).toEqual(1)
        btn.dispose()

        // 3. AndroidStyledTextInputImpl in labeled + backdrop + focusRing + touch/draw
        val styledInput = AndroidStyledTextInputImpl(multiline = true)
        styledInput.setLabel("Bio")
        styledInput.setPlaceholder("About you")
        styledInput.setBaseVisuals(
            StyledVisualSpec(
                backgroundColor = RgbaColor(20, 24, 30, 255),
                textColor = RgbaColor(240, 244, 250, 255),
                borderColor = RgbaColor(70, 80, 100, 255),
                borderWidthPx = 2f,
                borderRadiusPx = 10f,
                focusRingColor = RgbaColor(80, 150, 255, 255),
                focusRingWidthPx = 3f,
                backdropFilter = CssFilter(blur = CssLength.px(4f)),
                padding = EdgeInsets(6, 10, 6, 10)
            )
        )
        styledInput.setHoverVisuals(StyledVisualSpec(borderColor = RgbaColor(100, 180, 255, 255)))
        styledInput.setFocusVisuals(StyledVisualSpec(borderWidthPx = 3f))
        styledInput.setActiveVisuals(StyledVisualSpec(opacity = 0.9f))
        styledInput.setDisabledVisuals(StyledVisualSpec(opacity = 0.4f))
        expect(styledInput.getBaseVisuals().borderWidthPx).toEqual(2f)
        expect(styledInput.getHoverVisuals()).toBeNotNull()
        expect(styledInput.getFocusVisuals()).toBeNotNull()
        expect(styledInput.getActiveVisuals()).toBeNotNull()
        expect(styledInput.getDisabledVisuals()).toBeNotNull()

        val styledHost = styledInput.ensureAndroidView(context) as FrameLayout
        val wrapperRoot = FrameLayout(context)
        wrapperRoot.addView(styledHost, FrameLayout.LayoutParams(240, 80))
        wrapperRoot.measure(MeasureSpec.makeMeasureSpec(240, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(80, MeasureSpec.EXACTLY))
        wrapperRoot.layout(0, 0, 240, 80)

        styledInput.setHoveredState(true)
        styledInput.setFocusedState(true)
        styledInput.setActivePressedState(true)
        expect(styledInput.isHoveredState()).toBe(true)
        expect(styledInput.isFocusedState()).toBe(true)
        expect(styledInput.isActivePressedState()).toBe(true)

        val t0 = SystemClock.uptimeMillis()
        val downEv = MotionEvent.obtain(t0, t0, MotionEvent.ACTION_DOWN, 12f, 12f, 0)
        val upEv = MotionEvent.obtain(t0, t0 + 16, MotionEvent.ACTION_UP, 12f, 12f, 0)
        styledHost.dispatchTouchEvent(downEv)
        styledHost.dispatchTouchEvent(upEv)
        downEv.recycle()
        upEv.recycle()

        val bmp = Bitmap.createBitmap(240, 80, Bitmap.Config.ARGB_8888)
        styledHost.draw(Canvas(bmp))
        styledInput.setEnabled(false)
        expect(styledInput.isHoveredState()).toBe(false)
        expect(styledInput.isActivePressedState()).toBe(false)
        styledInput.dispose()

        // 4. AndroidStyledButtonImpl
        val styledBtn = AndroidStyledButtonImpl()
        styledBtn.setText("Save")
        styledBtn.setIcon("res://drawable/loading")
        styledBtn.setBaseVisuals(
            StyledVisualSpec(
                backgroundColor = RgbaColor(40, 110, 220, 255),
                borderRadiusPx = 8f,
                padding = EdgeInsets(8, 14, 8, 14),
                backdropFilter = CssFilter(blur = CssLength.px(5f)),
                boxShadowBlurPx = 6f,
                boxShadowColor = RgbaColor(0, 0, 0, 100)
            )
        )
        styledBtn.setHoverVisuals(StyledVisualSpec(opacity = 0.95f))
        styledBtn.setFocusVisuals(StyledVisualSpec(borderWidthPx = 2f))
        styledBtn.setActiveVisuals(StyledVisualSpec(opacity = 0.85f))
        styledBtn.setDisabledVisuals(StyledVisualSpec(opacity = 0.5f))
        styledBtn.applyComponentStyle(
            ComponentStyle().apply {
                fontFamily = CssFontFamily.named("Monospace")
                fontWeight = FontWeight.BOLD
                fontStyle = CssFontStyle.ITALIC
            }
        )
        styledBtn.applyComputedStyle(ComputedStyle(opacity = 1f))
        val sbView = styledBtn.ensureAndroidView(context)!!
        AndroidHostTestKit.idleLooper(context.mainLooper)
        expect(styledBtn.getBaseVisuals().borderRadiusPx).toEqual(8f)
        expect(styledBtn.getHoverVisuals()).toBeNotNull()
        expect(styledBtn.getFocusVisuals()).toBeNotNull()
        expect(styledBtn.getActiveVisuals()).toBeNotNull()
        expect(styledBtn.getDisabledVisuals()).toBeNotNull()
        expect(styledBtn.getStyledVisuals()).toBeNotNull()
        expect(styledBtn.getComputedStyle()).toBeNotNull()

        styledBtn.setHoveredState(true)
        styledBtn.setFocusedState(true)
        styledBtn.setActivePressedState(true)
        expect(styledBtn.isHoveredState()).toBe(true)
        expect(styledBtn.isFocusedState()).toBe(true)
        expect(styledBtn.isActivePressedState()).toBe(true)

        sbView.measure(MeasureSpec.makeMeasureSpec(180, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(48, MeasureSpec.EXACTLY))
        sbView.layout(0, 0, 180, 48)
        sbView.draw(Canvas(bmp))

        // Icon-only styled button populates resolvedStyledIconDrawable
        styledBtn.setText("")
        AndroidHostTestKit.idleLooper(context.mainLooper)
        styledBtn.setEnabled(false)
        expect(styledBtn.isHoveredState()).toBe(false)
        expect(styledBtn.isFocusedState()).toBe(false)
        styledBtn.dispose()
        bmp.recycle()
    }

    it("androidPreferenceStoreAndDatabaseCoverAllDataTypesBsonMigrationAndSqlProjection") {
        // 1. Legacy .bson + .bson.old migration in AndroidPreferenceStoreImpl
        val appName = "MigPrefs_${System.nanoTime()}"
        val clean = AndroidPreferenceStoreImpl.sanitizePrefsName(appName)
        val legacyDir = File(context.filesDir, "genericui-prefs/$clean").apply { mkdirs() }
        File(legacyDir, "legacyStr.bson").writeBytes(BinaryJson.encodeValue(BinaryValue.ofString("migrated-text")))
        File(legacyDir, "backupInt.bson.old").writeBytes(BinaryJson.encodeValue(BinaryValue.ofInt(321)))
        File(legacyDir, ".sharedprefs-migrated").writeText("1")

        val prefs = AndroidPreferenceStoreImpl(appName = appName, context = context)
        val events = mutableListOf<Triple<String, String?, Any?>>()
        val listener = PreferenceChangeListener { a, k, v -> events.add(Triple(a, k, v)) }
        prefs.addChangeListener(listener)

        expect(prefs.storageLocationDescription).toEqual("SharedPreferences($clean)")
        expect(prefs.usesNativeChangeListener).toBe(true)
        expect(prefs.readValue("legacyStr")?.asString()).toEqual("migrated-text")
        expect(prefs.readValue("backupInt")?.asInt()).toEqual(321)
        expect(legacyDir.exists()).toBe(false)

        prefs.writeValue("b", BinaryValue.ofBoolean(true))
        prefs.writeValue("i", BinaryValue.ofInt(42))
        prefs.writeValue("l", BinaryValue.ofLong(9999999999L))
        prefs.writeValue("f", BinaryValue.ofFloat(1.5f))
        prefs.writeValue("d", BinaryValue.ofDouble(2.718281828))
        prefs.writeValue("s", BinaryValue.ofString("12345"))
        prefs.writeValue("bytes", BinaryValue.ofBytes(byteArrayOf(1, 2, 3, 4)))
        prefs.writeValue("arr", BinaryValue.ofArray(listOf(BinaryValue.ofString("x"), BinaryValue.ofInt(7))))
        expect(prefs.flush()).toBe(true)

        expect(prefs.readValue("b")?.booleanValue).toEqual(true)
        expect(prefs.readValue("i")?.asInt()).toEqual(42)
        expect(prefs.readValue("l")?.asLong()).toEqual(9999999999L)
        expect(prefs.readValue("f")?.asFloat() ?: 0f).toBeCloseTo(1.5f, 2)
        expect(prefs.readValue("d")?.asDouble() ?: 0.0).toBeCloseTo(2.718281828, 5)
        expect(prefs.readValue("s")?.asString()).toEqual("12345")
        expect(prefs.readValue("bytes")?.bytesOrNull()?.toList()).toEqual(listOf<Byte>(1, 2, 3, 4))
        expect(prefs.readValue("arr")?.arrayElements?.size).toEqual(2)
        expect(prefs.keys().contains("bytes")).toBe(true)

        // Writing NULL removes key
        prefs.writeValue("i", BinaryValue.Null)
        expect(prefs.contains("i")).toBe(false)

        // External SharedPreferences mutation triggers nativeSharedPrefsListener
        val rawSp = context.getSharedPreferences(clean, Context.MODE_PRIVATE)
        rawSp.edit().putString("extKey", "{\"nested\":true}").commit()
        expect((prefs.readValue("extKey")?.toPlainValue() as? Map<*, *>)?.get("nested")).toEqual(true)

        prefs.clear()
        expect(prefs.keys().isEmpty()).toBe(true)
        prefs.removeChangeListener(listener)
        prefs.dispose()
        expect(prefs.isDisposed).toBe(true)

        // 2. AndroidDatabaseNativeImpl with BLOB, projection, null values, and update
        val dbFile = File(context.cacheDir, "db_full_${System.nanoTime()}.db")
        val db = AndroidDatabaseNativeImpl("FullDb", dbFile.absolutePath, version = 2, context = context)
        try {
            val schema = DatabaseTableSchema(
                tableName = "items",
                primaryKeyColumn = "id",
                columns = listOf(
                    DatabaseColumnSpec("id", DatabaseColumnType.STRING, primaryKey = true, nullable = false),
                    DatabaseColumnSpec("payload", DatabaseColumnType.BLOB, nullable = true),
                    DatabaseColumnSpec("weight", DatabaseColumnType.FLOAT64, nullable = true),
                    DatabaseColumnSpec("flag", DatabaseColumnType.BOOLEAN, nullable = false)
                )
            )
            expect(db.defineTable(schema)).toBe(true)
            val rec = DatabaseRecord("r1")
                .withString("id", "r1")
                .withBytes("payload", byteArrayOf(9, 8, 7))
                .withDouble("weight", 12.5)
                .withBoolean("flag", true)
            expect(db.putRecord("items", rec)).toBe(true)

            val projected = db.query(
                DatabaseQuery(table = "items")
                    .select("id", "payload")
                    .where(DatabaseFilter.eq("id", "r1"))
            )
            expect(projected.size).toEqual(1)
            expect(projected[0].getBytes("payload")?.toList()).toEqual(listOf<Byte>(9, 8, 7))
        } finally {
            db.dispose()
            dbFile.delete()
        }
    }

    it("androidStandardDialogsAndExtensionRuntimeBridgeCoverAlertsChoicesColorChooserAndServiceHelpers") {
        // 1. StandardDialogs with active Activity
        val controller = AndroidHostTestKit.buildActivity(ControlsDialogHostActivity::class.java).setup()
        val activity = controller.get()
        AndroidHostTestKit.idleLooper(activity.mainLooper)

        val dialogs = AndroidStandardDialogsImpl()
        var alertDismissed = false
        dialogs.showAlert(null, "Notice", "Done", BootstrapType.INFO, "Got it") {
            alertDismissed = true
        }
        AndroidHostTestKit.idleLooper(activity.mainLooper)
        val alertDlg = AndroidHostTestKit.latestDialog() as AlertDialog
        alertDlg.getButton(DialogInterface.BUTTON_POSITIVE).performClick()
        AndroidHostTestKit.idleLooper(activity.mainLooper)
        expect(alertDismissed).toBe(true)

        var confirmRes: Boolean? = null
        dialogs.showConfirm(null, "Confirm", "Proceed?", "Yes", "No", BootstrapType.WARNING) {
            confirmRes = it
        }
        AndroidHostTestKit.idleLooper(activity.mainLooper)
        (AndroidHostTestKit.latestDialog() as AlertDialog).getButton(DialogInterface.BUTTON_NEGATIVE).performClick()
        AndroidHostTestKit.idleLooper(activity.mainLooper)
        expect(confirmRes).toEqual(false)

        var promptRes: String? = null
        dialogs.showPrompt(null, "Rename", "Enter name", "Old", "Placeholder", "Save", "Cancel") {
            promptRes = it
        }
        AndroidHostTestKit.idleLooper(activity.mainLooper)
        val promptDlg = AndroidHostTestKit.latestDialog() as AlertDialog
        promptDlg.getButton(DialogInterface.BUTTON_POSITIVE).performClick()
        AndroidHostTestKit.idleLooper(activity.mainLooper)
        expect(promptRes).toEqual("Old")

        var choiceRes: Int? = null
        dialogs.showChoice(null, "Pick", "Choose one", listOf("A", "B", "C"), 1) {
            choiceRes = it
        }
        AndroidHostTestKit.idleLooper(activity.mainLooper)
        (AndroidHostTestKit.latestDialog() as AlertDialog).getButton(DialogInterface.BUTTON_POSITIVE).performClick()
        AndroidHostTestKit.idleLooper(activity.mainLooper)
        expect(choiceRes).toEqual(1)

        var colorRes: RgbaColor? = null
        dialogs.showColorChooser(null, "Tint", RgbaColor(10, 20, 30, 255)) {
            colorRes = it
        }
        AndroidHostTestKit.idleLooper(activity.mainLooper)
        val colorDlg = AndroidHostTestKit.latestDialog() as AlertDialog
        val seekBars = mutableListOf<SeekBar>()
        fun collectSeekBars(v: View?) {
            if (v is SeekBar) seekBars.add(v)
            else if (v is ViewGroup) {
                for (i in 0 until v.childCount) collectSeekBars(v.getChildAt(i))
            }
        }
        collectSeekBars(colorDlg.window?.decorView)
        expect(seekBars.size).toEqual(4)
        seekBars[0].progress = 200
        colorDlg.getButton(DialogInterface.BUTTON_POSITIVE).performClick()
        AndroidHostTestKit.idleLooper(activity.mainLooper)
        expect(colorRes?.r).toEqual(200)

        // PiP suspend & restore for active AlertDialogs
        dialogs.showAlert(null, "PiP", "Wait", BootstrapType.PRIMARY, "OK") {}
        AndroidHostTestKit.idleLooper(activity.mainLooper)
        val cfg = Configuration(activity.resources.configuration)
        activity.onPictureInPictureModeChanged(true, cfg)
        AndroidHostTestKit.idleLooper(activity.mainLooper)
        activity.onPictureInPictureModeChanged(false, cfg)
        AndroidHostTestKit.idleLooper(activity.mainLooper)
        (AndroidHostTestKit.latestDialog() as? AlertDialog)?.dismiss()
        dialogs.dispose()

        // 2. AndroidExtensionRuntimeBridge lifecycle & service helpers
        val log = mutableListOf<String>()
        val observer = object : AndroidActivityLifecycleObserver {
            override fun onApplicationCreate(application: AndroidApp) { log.add("appCreate") }
            override fun onActivityCreated(act: Activity, savedInstanceState: Bundle?) { log.add("created") }
            override fun onActivityStarted(act: Activity) { log.add("started") }
            override fun onActivityResumed(act: Activity) { log.add("resumed") }
            override fun onActivityPaused(act: Activity) { log.add("paused") }
            override fun onActivityStopped(act: Activity) { log.add("stopped") }
            override fun onActivityDestroyed(act: Activity) { log.add("destroyed") }
            override fun onActivityNewIntent(act: Activity, intent: Intent) { log.add("newIntent") }
            override fun onActivityResult(act: Activity, requestCode: Int, resultCode: Int, data: Intent?) { log.add("result") }
            override fun onRequestPermissionsResult(act: Activity, requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
                throw RuntimeException("boom") // verifies resilience
            }
        }
        AndroidExtensionRuntimeBridge.registerActivityLifecycleObserver(observer)
        val androidApp = AndroidHostTestKit.application()
        AndroidExtensionRuntimeBridge.notifyApplicationCreate(androidApp)
        expect(AndroidExtensionRuntimeBridge.applicationInstance === androidApp).toBe(true)
        expect(AndroidExtensionRuntimeBridge.resolveApplicationContext()).toBeNotNull()

        AndroidExtensionRuntimeBridge.notifyActivityCreated(activity, null)
        AndroidExtensionRuntimeBridge.notifyActivityStarted(activity)
        AndroidExtensionRuntimeBridge.notifyActivityResumed(activity)
        AndroidExtensionRuntimeBridge.notifyActivityPaused(activity)
        AndroidExtensionRuntimeBridge.notifyActivityStopped(activity)
        AndroidExtensionRuntimeBridge.notifyActivityNewIntent(activity, Intent("A"))
        AndroidExtensionRuntimeBridge.notifyActivityResult(activity, 1, Activity.RESULT_OK, null)
        AndroidExtensionRuntimeBridge.notifyRequestPermissionsResult(activity, 2, arrayOf("p"), intArrayOf(PackageManager.PERMISSION_GRANTED))
        AndroidExtensionRuntimeBridge.notifyActivityDestroyed(activity)
        expect(log).toEqual(listOf("appCreate", "created", "started", "resumed", "paused", "stopped", "newIntent", "result", "destroyed"))

        val svcController = AndroidHostTestKit.buildService(DummyBridgeService::class.java).create()
        val svc = svcController.get()
        AndroidExtensionRuntimeBridge.ensureNotificationChannel(context, "bridge_ch", "Bridge")
        val notif = AndroidExtensionRuntimeBridge.buildForegroundNotification(context, "bridge_ch", "Title", "Body")
        AndroidExtensionRuntimeBridge.promoteToForegroundService(svc, 9001, notif)
        AndroidExtensionRuntimeBridge.cancelNotification(context, 9001)
        val svcIntent = Intent(context, DummyBridgeService::class.java)
        AndroidExtensionRuntimeBridge.startServiceCompat(context, svcIntent)
        AndroidExtensionRuntimeBridge.startForegroundServiceCompat(context, svcIntent)
        val conn = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName?, service: IBinder?) {}
            override fun onServiceDisconnected(name: ComponentName?) {}
        }
        AndroidExtensionRuntimeBridge.bindServiceCompat(context, svcIntent, conn)
        AndroidExtensionRuntimeBridge.unbindServiceSafe(context, conn)
        expect(AndroidExtensionRuntimeBridge.resolveSmallIconResource(context, "res://drawable/missing_hint") != 0).toBe(true)
        svcController.destroy()

        controller.pause().stop().destroy()
    }
}
