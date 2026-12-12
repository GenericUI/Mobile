package com.nexustools.genericui.android

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.TextureView
import android.view.View
import android.view.View.MeasureSpec
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.TextView
import com.nexustools.genericui.component.fragment.Fragment
import com.nexustools.genericui.component.shell.Application
import com.nexustools.genericui.component.typography.Text
import com.nexustools.genericui.core.GenericUI
import com.nexustools.genericui.enums.bootstrap.AlignItems
import com.nexustools.genericui.enums.bootstrap.AlignSelf
import com.nexustools.genericui.enums.bootstrap.FlexDirection
import com.nexustools.genericui.enums.bootstrap.FlexWrap
import com.nexustools.genericui.enums.bootstrap.JustifyContent
import com.nexustools.genericui.enums.bootstrap.OverflowBehavior
import com.nexustools.genericui.enums.css.CssPosition
import com.nexustools.genericui.enums.dialog.DialogPresentationStyle
import com.nexustools.genericui.geometry.EdgeInsets
import com.nexustools.genericui.geometry.Rect
import com.nexustools.genericui.geometry.Size
import com.nexustools.genericui.component.layout.LayerAlignment
import com.nexustools.genericui.style.color.RgbaColor
import com.nexustools.genericui.style.css.CssFilter
import com.nexustools.genericui.style.css.CssLength
import com.nexustools.genericui.style.css.CssShadow
import com.nexustools.genericui.style.css.CssTransform
import com.nexustools.genericui.style.css.CssTransformOp
import com.nexustools.knode.jest.dsl.JestSuite
import com.nexustools.knode.jest.dsl.JestSuiteNode
import com.nexustools.knode.jest.dsl.expect
import com.nexustools.knode.jest.dsl.jestSuite
import com.nexustools.genericui.tests.android.AndroidHostTestKit

private class FlexDialogCoverageActivity : GenericUiFragmentActivity() {
    override fun createFragment(): Fragment = Fragment().apply {
        pageTitle = "Dialog Host"
        addChild(Text("Dialog Host Body"))
    }
}

@JestSuite
val androidFlexDialogAndBackdropCoverageSuite: JestSuiteNode = jestSuite("AndroidFlexDialogAndBackdropCoverageTest") {
    lateinit var context: Context

    beforeEach {
        Application.current?.dispose()
        GenericUI.activeFactory = null
        context = AndroidHostTestKit.application()
        AndroidViewHandle.activeContext = context
        AndroidPreferenceStoreImpl.applicationContext = context
        AndroidActivityRegistry.setActiveFragmentActivity(null)
        AndroidFileBrowserDialogImpl.activeHostActivity = null
    }

    afterEach {
        Application.current?.dispose()
        GenericUI.activeFactory = null
        AndroidActivityRegistry.setActiveFragmentActivity(null)
        AndroidFileBrowserDialogImpl.activeHostActivity = null
        AndroidViewHandle.activeContext = null
        AndroidPreferenceStoreImpl.applicationContext = null
    }

    it("flexContainerViewMeasuresAndLaysOutColumnRowWrappedLayeredAndPositionedChildren") {
        val flex = AndroidFlexContainerView(context).apply {
            setPadding(8, 6, 8, 6)
            gapPx = 10
            flexDirection = FlexDirection.COLUMN
            alignItems = AlignItems.STRETCH
            justifyContent = JustifyContent.BETWEEN
        }

        val fixedChild = View(context).apply {
            layoutParams = AndroidFlexContainerView.LayoutParams(120, 40).apply {
                alignSelf = AlignSelf.CENTER
                setMargins(2, 4, 2, 4)
            }
        }
        val weightedChild = View(context).apply {
            layoutParams = AndroidFlexContainerView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                weight = 2f
                fillWidth = true
            }
        }
        val absChild = View(context).apply {
            layoutParams = AndroidFlexContainerView.LayoutParams(60, 30).apply {
                cssPosition = CssPosition.ABSOLUTE
                cssLeft = CssLength.px(12)
                cssTop = CssLength.px(18)
                layerZIndex = 3
                cssTransform = CssTransform(
                    listOf(
                        CssTransformOp.Translate(CssLength.px(4), CssLength.px(6)),
                        CssTransformOp.Scale(1.1f, 0.9f),
                        CssTransformOp.Rotate(CssLength.deg(15f))
                    )
                )
            }
        }
        val fixedPosChild = View(context).apply {
            layoutParams = AndroidFlexContainerView.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                cssPosition = CssPosition.FIXED
                cssRight = CssLength.px(10)
                cssBottom = CssLength.px(12)
                widthPercent = 25f
                heightPercent = 10f
            }
        }

        flex.addView(fixedChild)
        flex.addView(weightedChild)
        flex.addView(absChild)
        flex.addView(fixedPosChild)

        val wSpec = MeasureSpec.makeMeasureSpec(360, MeasureSpec.EXACTLY)
        val hSpec = MeasureSpec.makeMeasureSpec(400, MeasureSpec.EXACTLY)
        flex.measure(wSpec, hSpec)
        flex.layout(0, 0, flex.measuredWidth, flex.measuredHeight)

        expect(flex.measuredWidth).toEqual(360)
        expect(flex.measuredHeight).toEqual(400)
        expect(weightedChild.height).toBeGreaterThan(0)
        expect(absChild.left).toEqual(12)
        expect(absChild.top).toEqual(18)
        expect(absChild.translationX).toBeCloseTo(4f, 1)
        expect(absChild.rotation).toBeCloseTo(15f, 1)
        expect(fixedPosChild.width).toEqual(90)

        // Exercise all JustifyContent modes in column and single-row modes
        for (jc in JustifyContent.entries) {
            flex.justifyContent = jc
            flex.measure(wSpec, hSpec)
            flex.layout(0, 0, 360, 400)
        }

        // Single-row with overflow TextView shrinking + weighted item
        flex.flexDirection = FlexDirection.ROW
        flex.flexWrap = FlexWrap.NOWRAP
        flex.alignItems = AlignItems.CENTER
        val shrinkText = TextView(context).apply {
            text = "A very long label that overflows a narrow container row cleanly"
            layoutParams = AndroidFlexContainerView.LayoutParams(280, 40)
        }
        flex.addView(shrinkText)
        flex.measure(MeasureSpec.makeMeasureSpec(300, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(200, MeasureSpec.EXACTLY))
        flex.layout(0, 0, 300, 200)
        expect(shrinkText.measuredWidth).toBeGreaterThan(0)

        // Wrapped row
        flex.flexWrap = FlexWrap.WRAP
        flex.justifyContent = JustifyContent.CENTER
        flex.alignItems = AlignItems.END
        flex.measure(MeasureSpec.makeMeasureSpec(200, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(400, MeasureSpec.AT_MOST))
        flex.layout(0, 0, 200, flex.measuredHeight)
        expect(flex.measuredHeight).toBeGreaterThan(0)

        // Layered & aspectRatio container with alignment / percentage positioning + z-index order
        val layered = AndroidFlexContainerView(context).apply {
            isLayered = true
            isRatioContainer = true
            aspectRatio = 16f / 9f
            setPadding(4, 4, 4, 4)
        }
        val bgLayer = View(context).apply {
            layoutParams = AndroidFlexContainerView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            ).apply {
                isLayerItem = true
                layerFill = true
                layerZIndex = 1
            }
        }
        val badgeLayer = View(context).apply {
            layoutParams = AndroidFlexContainerView.LayoutParams(48, 24).apply {
                isLayerItem = true
                layerFloat = true
                layerAlignment = LayerAlignment.CENTER
                layerLeftPercent = 50f
                layerTopPercent = 50f
                layerZIndex = 5
            }
        }
        val cornerLayer = View(context).apply {
            layoutParams = AndroidFlexContainerView.LayoutParams(32, 16).apply {
                isLayerItem = true
                layerFloat = true
                layerRightPx = 8
                layerBottomPx = 8
                layerZIndex = 2
            }
        }
        layered.addView(badgeLayer)
        layered.addView(bgLayer)
        layered.addView(cornerLayer)
        layered.measure(MeasureSpec.makeMeasureSpec(320, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(300, MeasureSpec.AT_MOST))
        layered.layout(0, 0, layered.measuredWidth, layered.measuredHeight)
        expect(layered.measuredWidth).toEqual(320)
        // (320 - 8px horizontal padding) / (16/9) + 8px vertical padding = 176 + 8 = 184
        expect(layered.measuredHeight).toEqual(184)
        expect(bgLayer.width).toBeGreaterThan(300)
        val getDrawingOrderMethod = AndroidFlexContainerView::class.java.getDeclaredMethod(
            "getChildDrawingOrder",
            Int::class.javaPrimitiveType,
            Int::class.javaPrimitiveType
        ).apply { isAccessible = true }
        expect(getDrawingOrderMethod.invoke(layered, 3, 0) as Int).toEqual(1)
        expect(getDrawingOrderMethod.invoke(layered, 3, 2) as Int).toEqual(0)

        // Companion handle -> LayoutParams mapping
        val handle = AndroidViewHandle("android.view.View").apply {
            layoutWeight = 1.5f
            fillMaxWidth = true
            hasExplicitPreferredHeight = true
            bounds = Rect(0, 0, 100, 44)
            margin = EdgeInsets(2, 4, 6, 8)
            cssPosition = CssPosition.ABSOLUTE
            cssLeft = CssLength.px(10)
        }
        val builtLp = AndroidFlexContainerView.buildLayoutParamsFor(handle)
        expect(builtLp.weight).toBeCloseTo(1.5f, 2)
        expect(builtLp.fillWidth).toBe(true)
        expect(builtLp.cssPosition).toEqual(CssPosition.ABSOLUTE)
        val checkLpMethod = AndroidFlexContainerView::class.java.getDeclaredMethod(
            "checkLayoutParams",
            ViewGroup.LayoutParams::class.java
        ).apply { isAccessible = true }
        val genLpMethod = AndroidFlexContainerView::class.java.getDeclaredMethod(
            "generateLayoutParams",
            ViewGroup.LayoutParams::class.java
        ).apply { isAccessible = true }
        expect(checkLpMethod.invoke(layered, builtLp) as Boolean).toBe(true)
        expect(genLpMethod.invoke(layered, ViewGroup.LayoutParams(20, 20))).toBeNotNull()
    }

    it("flexContainerViewHandlesOverflowScrollingTouchFlingMouseWheelAndBackdropDraw") {
        val rootHost = FrameLayout(context)
        val backdropColorView = View(context).apply {
            background = ColorDrawable(Color.rgb(40, 120, 200))
        }
        val textureSibling = TextureView(context)
        rootHost.addView(backdropColorView, FrameLayout.LayoutParams(300, 300))
        rootHost.addView(textureSibling, FrameLayout.LayoutParams(300, 300))

        var lastScrollX = -1
        var lastScrollY = -1
        val scrollFlex = AndroidFlexContainerView(context).apply {
            flexDirection = FlexDirection.COLUMN
            setOverflowPolicy(OverflowBehavior.AUTO, OverflowBehavior.SCROLL)
            backdropBlurPx = 8f
            backdropCornerRadiusPx = 12f
            backdropFilter = CssFilter(
                blur = CssLength.px(8),
                brightness = 1.05f,
                contrast = 1.1f,
                saturate = 1.2f,
                dropShadow = CssShadow(
                    offsetX = CssLength.px(0),
                    offsetY = CssLength.px(4),
                    blurRadius = CssLength.px(6),
                    color = RgbaColor(0, 0, 0, 128)
                )
            )
            backdropOverlayDrawable = ColorDrawable(Color.argb(64, 255, 255, 255))
            onScrollListener = { x, y ->
                lastScrollX = x
                lastScrollY = y
            }
        }

        val tallChild = View(context).apply {
            layoutParams = AndroidFlexContainerView.LayoutParams(400, 500).apply {
                layerPassThrough = true
            }
        }
        scrollFlex.addView(tallChild)
        rootHost.addView(scrollFlex, FrameLayout.LayoutParams(200, 200))

        rootHost.measure(MeasureSpec.makeMeasureSpec(300, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(300, MeasureSpec.EXACTLY))
        rootHost.layout(0, 0, 300, 300)

        expect(scrollFlex.canUserScrollX()).toBe(true)
        expect(scrollFlex.canUserScrollY()).toBe(true)
        expect(scrollFlex.canScrollHorizontally(1)).toBe(true)
        expect(scrollFlex.canScrollVertically(1)).toBe(true)
        expect(scrollFlex.computeVerticalScrollRange()).toBeGreaterThanOrEqual(500)
        expect(scrollFlex.computeHorizontalScrollRange()).toBeGreaterThanOrEqual(400)

        scrollFlex.setScrollPosition(40, 80, smooth = false)
        expect(lastScrollX).toEqual(40)
        expect(lastScrollY).toEqual(80)
        expect(scrollFlex.canScrollVertically(-1)).toBe(true)

        scrollFlex.setScrollPosition(60, 120, smooth = true)
        scrollFlex.computeScroll()

        // Dispatch touch drag + fling + cancel
        val now = SystemClock.uptimeMillis()
        val downEv = MotionEvent.obtain(now, now, MotionEvent.ACTION_DOWN, 100f, 150f, 0)
        scrollFlex.dispatchTouchEvent(downEv)
        scrollFlex.onInterceptTouchEvent(downEv)
        scrollFlex.onTouchEvent(downEv)
        val moveEv = MotionEvent.obtain(now, now + 16, MotionEvent.ACTION_MOVE, 60f, 50f, 0)
        scrollFlex.onInterceptTouchEvent(moveEv)
        scrollFlex.onTouchEvent(moveEv)
        val upEv = MotionEvent.obtain(now, now + 32, MotionEvent.ACTION_UP, 50f, 20f, 0)
        scrollFlex.onTouchEvent(upEv)
        scrollFlex.computeScroll()
        val cancelEv = MotionEvent.obtain(now, now + 48, MotionEvent.ACTION_CANCEL, 50f, 20f, 0)
        scrollFlex.onTouchEvent(cancelEv)
        downEv.recycle()
        moveEv.recycle()
        upEv.recycle()
        cancelEv.recycle()

        // Mouse wheel generic scroll event
        val scrollEv = MotionEvent.obtain(
            now,
            now + 64,
            MotionEvent.ACTION_SCROLL,
            100f,
            100f,
            0
        ).apply {
            source = InputDevice.SOURCE_MOUSE
        }
        scrollFlex.onGenericMotionEvent(scrollEv)
        scrollEv.recycle()

        // Render backdrop blur + overlay + scrollbars + edge effects onto software Canvas end-to-end
        val canvasBmp = Bitmap.createBitmap(300, 300, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(canvasBmp)
        rootHost.draw(canvas)
        scrollFlex.backdropController.onObservedTextureFrameUpdated()
        expect(scrollFlex.backdropController.hasActiveBackdrop()).toBe(true)

        // Disable overflow and release backdrop caches
        scrollFlex.setOverflowPolicy(OverflowBehavior.VISIBLE, OverflowBehavior.VISIBLE)
        expect(scrollFlex.canUserScrollX()).toBe(false)
        expect(scrollFlex.canUserScrollY()).toBe(false)
        scrollFlex.backdropController.release()
        canvasBmp.recycle()
    }

    it("dialogWindowImplShowsReusesWindowUpdatesClosableAndDismissesCleanly") {
        val controller = AndroidHostTestKit.buildActivity(FlexDialogCoverageActivity::class.java).setup()
        val activity = controller.get()
        AndroidHostTestKit.idleLooper(activity.mainLooper)

        val dialogImpl = AndroidDialogWindowImpl()
        var closedCount = 0
        dialogImpl.setOnDialogClosed { closedCount++ }

        val bodyText = AndroidTextImpl().apply { setText("Dialog Body Copy") }
        val footerBtn = AndroidButtonImpl().apply {
            setText("Confirm")
            addClass("modal-footer")
        }
        dialogImpl.addChildNative(bodyText, 0)
        dialogImpl.addChildNative(footerBtn, 1)
        expect(dialogImpl.nativeWidget.attributes["hasFooterButtonBar"]).toEqual("true")

        dialogImpl.removeChildNative(footerBtn)
        expect(dialogImpl.nativeWidget.attributes["hasFooterButtonBar"]).toBeNull()
        dialogImpl.addChildNative(footerBtn, 1)

        dialogImpl.setTitle("First Dialog Title")
        dialogImpl.setPresentationStyle(DialogPresentationStyle.SHEET_PULL_DOWN)
        expect(dialogImpl.getPresentationStyle()).toEqual(DialogPresentationStyle.SHEET_PULL_DOWN)
        dialogImpl.setModal(true)
        dialogImpl.setFullscreen(false)
        dialogImpl.applyPreferredSizeInternal(Size(420, 260))

        dialogImpl.showDialog(null)
        AndroidHostTestKit.idleLooper(activity.mainLooper)
        val firstDialog = dialogImpl.currentDialog
        expect(firstDialog).toBeNotNull()
        expect(firstDialog?.isShowing).toBe(true)
        expect(dialogImpl.currentCloseButton?.visibility).toEqual(View.VISIBLE)

        // Re-entrant showDialog while open must reuse the existing AppCompatDialog instance
        dialogImpl.setTitle("Updated Dialog Title")
        dialogImpl.setFullscreen(true)
        dialogImpl.showDialog(null)
        AndroidHostTestKit.idleLooper(activity.mainLooper)
        expect(dialogImpl.currentDialog === firstDialog).toBe(true)
        expect(dialogImpl.getTitle()).toEqual("Updated Dialog Title")

        // Closable=false hides close button and disables touch-outside cancel
        dialogImpl.setClosable(false)
        dialogImpl.setDismissOnBackdropClick(false)
        AndroidHostTestKit.idleLooper(activity.mainLooper)
        expect(dialogImpl.currentCloseButton?.visibility).toEqual(View.GONE)

        // Re-enabling closable restores button and clicking it closes dialog + fires listener
        dialogImpl.setClosable(true)
        dialogImpl.setDismissOnBackdropClick(true)
        AndroidHostTestKit.idleLooper(activity.mainLooper)
        expect(dialogImpl.currentCloseButton?.visibility).toEqual(View.VISIBLE)
        dialogImpl.currentCloseButton?.performClick()
        AndroidHostTestKit.idleLooper(activity.mainLooper)
        expect(dialogImpl.currentDialog).toBeNull()
        expect(closedCount).toEqual(1)

        // Re-open and close via closeDialog(), then clearChildrenNative & dispose
        dialogImpl.showDialog(null)
        AndroidHostTestKit.idleLooper(activity.mainLooper)
        expect(dialogImpl.currentDialog).toBeNotNull()
        dialogImpl.closeDialog()
        AndroidHostTestKit.idleLooper(activity.mainLooper)
        expect(dialogImpl.currentDialog).toBeNull()
        expect(closedCount).toEqual(2)

        dialogImpl.clearChildrenNative()
        dialogImpl.dispose()
        controller.pause().stop().destroy()
    }
}
