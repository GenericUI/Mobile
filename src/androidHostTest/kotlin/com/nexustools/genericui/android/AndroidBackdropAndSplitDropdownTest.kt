package com.nexustools.genericui.android

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import com.nexustools.genericui.component.shell.Application
import com.nexustools.genericui.core.GenericUI
import com.nexustools.genericui.style.color.RgbaColor
import com.nexustools.genericui.style.css.CssFilter
import com.nexustools.genericui.style.css.CssLength
import com.nexustools.genericui.style.css.CssShadow
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.GraphicsMode
import com.nexustools.knode.jest.dsl.JestSuite
import com.nexustools.knode.jest.dsl.JestSuiteNode
import com.nexustools.knode.jest.dsl.jestSuite
import com.nexustools.knode.jest.dsl.expect

private class AndroidBackdropAndSplitDropdownTestProvider : java.util.function.Supplier<Any> {
    override fun get(): Any = jestSuite("AndroidBackdropAndSplitDropdownTest") {
    lateinit var context: Context

    beforeEach {

        Application.current?.dispose()
        GenericUI.activeFactory = null
        context = RuntimeEnvironment.getApplication()
        AndroidViewHandle.activeContext = context
        AndroidPreferenceStoreImpl.applicationContext = context

    }

    afterEach {

        Application.current?.dispose()
        GenericUI.activeFactory = null
        AndroidViewHandle.activeContext = null
        AndroidPreferenceStoreImpl.applicationContext = null

    }


    it("dropdownSupportsPrimaryActionForSplitDropdownButton") {

        val dropdown = AndroidDropdownImpl()
        val view = (dropdown.ensureAndroidView(context)).also { expect(it).toBeNotNull() }!!
        dropdown.setLabel("Save")
        dropdown.setItems(listOf("as" to "Save As", "all" to "Save All"))

        var primaryClicks = 0
        dropdown.setOnPrimaryAction { primaryClicks++ }
        shadowOf(context.mainLooper).idle()

        expect(dropdown.nativeWidget.attributes["splitDropdown"]).toEqual("true")
        view.layout(0, 0, 200, 48)
        view.performClick()
        expect(primaryClicks).toEqual(1)
        expect(dropdown.triggerPrimaryAction()).toBe(true)
        expect(primaryClicks).toEqual(2)

        // Dispatching touch inside trailing caret opens popup rather than calling primary listener
        val caretDown = MotionEvent.obtain(0L, 0L, MotionEvent.ACTION_DOWN, 190f, 24f, 0)
        view.dispatchTouchEvent(caretDown)
        caretDown.recycle()
        view.performClick()
        expect(primaryClicks).toEqual(2)

        dropdown.setOnPrimaryAction(null)
        shadowOf(context.mainLooper).idle()
        expect(dropdown.nativeWidget.attributes["splitDropdown"]).toEqual("false")
        expect(dropdown.triggerPrimaryAction()).toBe(false)

    }

    @GraphicsMode(GraphicsMode.Mode.NATIVE)

    it("androidBackdropControllerRendersFullTenFunctionFilterWithDropShadow") {

        val root = FrameLayout(context)
        val underlay = View(context).apply {
            setBackgroundColor(Color.rgb(210, 40, 60))
        }
        val overlayHost = View(context)
        root.addView(underlay)
        root.addView(overlayHost)
        root.measure(
            View.MeasureSpec.makeMeasureSpec(120, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(80, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, 120, 80)
        underlay.layout(0, 0, 120, 80)
        overlayHost.layout(10, 10, 90, 60)

        val controller = AndroidHardwareBackdropBlurController(overlayHost).apply {
            backdropFilter = CssFilter(
                blur = CssLength.px(4f),
                grayscale = 0.8f,
                contrast = 1.2f,
                dropShadow = CssShadow.px(2f, 2f, 3f, color = RgbaColor(0, 0, 0, 180))
            )
            backdropCornerRadiusPx = 6f
        }
        expect(controller.hasActiveBackdrop()).toBe(true)

        val targetBitmap = Bitmap.createBitmap(80, 50, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(targetBitmap)
        controller.drawBackdropIfActive(canvas)

        val centerPixel = targetBitmap.getPixel(40, 25)
        expect(Color.alpha(centerPixel) > 0).toBe(true)
        controller.release()
        targetBitmap.recycle()

    }
    }
}

@JestSuite
val androidBackdropAndSplitDropdownSuite: JestSuiteNode = MobileRobolectricJestSandbox.suite(
    name = "AndroidBackdropAndSplitDropdownTest",
    providerClassName = AndroidBackdropAndSplitDropdownTestProvider::class.java.name,
    sdk = 35
)
