package com.nexustools.genericui.android

import android.app.Activity
import android.content.Context
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import android.view.View.MeasureSpec
import android.view.ViewGroup
import android.widget.FrameLayout
import com.nexustools.genericui.component.action.Button
import com.nexustools.genericui.component.action.styled.StyledButton
import com.nexustools.genericui.component.layout.AspectRatioContainer
import com.nexustools.genericui.component.layout.Container
import com.nexustools.genericui.component.layout.ContainerStackingMode
import com.nexustools.genericui.component.layout.FlexBox
import com.nexustools.genericui.component.layout.HStack
import com.nexustools.genericui.component.layout.LayerAlignment
import com.nexustools.genericui.component.layout.LayeredContainer
import com.nexustools.genericui.component.layout.VStack
import com.nexustools.genericui.component.layout.styled.StyledContainer
import com.nexustools.genericui.component.lazy.LazyColumn
import com.nexustools.genericui.component.shell.Application
import com.nexustools.genericui.component.shell.Window
import com.nexustools.genericui.core.GenericUI
import com.nexustools.genericui.enums.bootstrap.BootstrapAspectRatio
import com.nexustools.genericui.enums.bootstrap.BootstrapPointerEvents
import com.nexustools.genericui.enums.bootstrap.BootstrapSize
import com.nexustools.genericui.enums.bootstrap.BootstrapType
import com.nexustools.genericui.enums.bootstrap.BootstrapWidth
import com.nexustools.genericui.enums.bootstrap.FlexDirection
import com.nexustools.genericui.enums.bootstrap.FlexWrap
import com.nexustools.genericui.enums.bootstrap.SpacingScale
import com.nexustools.genericui.geometry.Size
import com.nexustools.genericui.style.bootstrap.ComponentBootstrap
import com.nexustools.genericui.style.css.ComponentStyle
import com.nexustools.genericui.style.css.ComputedStyle
import com.nexustools.genericui.style.css.CssEdgeLengths
import com.nexustools.genericui.style.css.CssLength
import com.nexustools.genericui.style.css.CssTransform
import com.nexustools.genericui.style.css.CssTransformOp
import com.nexustools.genericui.enums.css.CssPointerEvents
import com.nexustools.genericui.enums.css.CssPosition
import com.nexustools.genericui.tests.android.AndroidHostTestKit
import com.nexustools.knode.jest.dsl.JestSuite
import com.nexustools.knode.jest.dsl.JestSuiteNode
import com.nexustools.knode.jest.dsl.jestSuite
import com.nexustools.knode.jest.dsl.expect

@JestSuite
val androidFlexAspectAndLayeredLayoutSuite: JestSuiteNode = jestSuite("AndroidFlexAspectAndLayeredLayoutTest") {
    lateinit var context: Context

    beforeEach {

        Application.current?.dispose()
        GenericUI.activeFactory = null
        context = AndroidHostTestKit.application()
        AndroidViewHandle.activeContext = context
        AndroidPreferenceStoreImpl.applicationContext = context

    }

    afterEach {

        Application.current?.dispose()
        GenericUI.activeFactory = null
        AndroidViewHandle.activeContext = null
        AndroidPreferenceStoreImpl.applicationContext = null

    }


    it("aspectRatio16By9Measures810HeightFor1440WidthAndStacksChildrenInBounds") {

        val factory = AndroidNativeFactory(context)
        GenericUI.initialize(factory)

        val aspectBox = AspectRatioContainer(BootstrapAspectRatio.RATIO_16X9)
        val firstLayer = Button("Video")
        val secondLayer = Button("HUD")
        aspectBox.addChild(firstLayer)
        aspectBox.addChild(secondLayer)

        val window = Window(title = "AspectTest")
        window.setContent(aspectBox)
        window.show(factory)
        AndroidHostTestKit.idleLooper(context.mainLooper)

        val aspectView = (aspectBox.nativeImpl as? AndroidBaseNativeImpl)?.ensureAndroidView(context)
        val firstView = (firstLayer.nativeImpl as? AndroidBaseNativeImpl)?.ensureAndroidView(context)
        val secondView = (secondLayer.nativeImpl as? AndroidBaseNativeImpl)?.ensureAndroidView(context)
        expect(aspectView).toBeNotNull(); if (aspectView == null) throw AssertionError("Expected aspectView to be non-null")
        expect(firstView).toBeNotNull(); if (firstView == null) throw AssertionError("Expected firstView to be non-null")
        expect(secondView).toBeNotNull(); if (secondView == null) throw AssertionError("Expected secondView to be non-null")

        aspectView.measure(
            MeasureSpec.makeMeasureSpec(1440, MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(2560, MeasureSpec.AT_MOST)
        )
        expect(aspectView.measuredWidth).toEqual(1440)
        expect(aspectView.measuredHeight).toEqual(810)

        aspectView.layout(0, 0, 1440, 810)
        expect(firstView.left).toEqual(0)
        expect(firstView.top).toEqual(0)
        expect(firstView.right).toEqual(1440)
        expect(firstView.bottom).toEqual(810)
        expect(secondView.left).toEqual(0)
        expect(secondView.top).toEqual(0)
        expect(secondView.right).toEqual(1440)
        expect(secondView.bottom).toEqual(810)

        // Also check UNSPECIFIED height spec
        aspectView.measure(
            MeasureSpec.makeMeasureSpec(1440, MeasureSpec.AT_MOST),
            MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED)
        )
        expect(aspectView.measuredWidth).toEqual(1440)
        expect(aspectView.measuredHeight).toEqual(810)

        window.dispose()

    }


    it("layeredContainerStacksFillAndFloatChildrenWithTranslationZAndPassThroughTouches") {

        val activityController = AndroidHostTestKit.buildActivity(Activity::class.java).setup()
        val activity = activityController.get()
        AndroidViewHandle.activeContext = activity
        val factory = AndroidNativeFactory(activity)
        GenericUI.initialize(factory)

        var baseClicks = 0
        var hudButtonClicks = 0

        val layered = LayeredContainer()
        val baseBtn = Button("BaseAction").apply {
            setOnClick { baseClicks++ }
        }
        val floatBadge = Button("FloatBadge").apply {
            style.width = CssLength.px(120)
            style.height = CssLength.px(48)
        }
        val centerBadge = Button("CenterBadge").apply {
            style.width = CssLength.px(100)
            style.height = CssLength.px(40)
        }
        val hudOverlay = LayeredContainer().apply {
            val hudBtn = Button("HudAction").apply {
                style.width = CssLength.px(120)
                style.height = CssLength.px(48)
                setOnClick { hudButtonClicks++ }
            }
            addFloatingLayer(
                component = hudBtn,
                alignment = LayerAlignment.TOP_START,
                offsetXPx = 12,
                offsetYPx = 12,
                zIndex = 2
            )
        }

        layered.addFillLayer(baseBtn, zIndex = 1)
        layered.addFloatingLayer(
            component = floatBadge,
            alignment = LayerAlignment.BOTTOM_END,
            offsetXPx = -16,
            offsetYPx = -20,
            zIndex = 10
        )
        layered.addFloatingLayer(
            component = centerBadge,
            alignment = LayerAlignment.CENTER,
            zIndex = 20
        )
        layered.addFillLayer(hudOverlay, zIndex = 15, passThroughPointerEvents = true)

        val window = Window(title = "LayeredTest")
        window.setContent(layered)
        window.show(factory)
        AndroidHostTestKit.idleLooper(activity.mainLooper)

        val layeredView = (layered.nativeImpl as? AndroidBaseNativeImpl)?.ensureAndroidView(activity)
        val baseView = (baseBtn.nativeImpl as? AndroidBaseNativeImpl)?.ensureAndroidView(activity)
        val floatView = (floatBadge.nativeImpl as? AndroidBaseNativeImpl)?.ensureAndroidView(activity)
        val centerView = (centerBadge.nativeImpl as? AndroidBaseNativeImpl)?.ensureAndroidView(activity)
        val hudView = (hudOverlay.nativeImpl as? AndroidBaseNativeImpl)?.ensureAndroidView(activity)
        expect(layeredView).toBeNotNull(); if (layeredView == null) throw AssertionError("Expected layeredView to be non-null")
        expect(baseView).toBeNotNull(); if (baseView == null) throw AssertionError("Expected baseView to be non-null")
        expect(floatView).toBeNotNull(); if (floatView == null) throw AssertionError("Expected floatView to be non-null")
        expect(centerView).toBeNotNull(); if (centerView == null) throw AssertionError("Expected centerView to be non-null")
        expect(hudView).toBeNotNull(); if (hudView == null) throw AssertionError("Expected hudView to be non-null")

        val hostFrame = FrameLayout(activity)
        (layeredView.parent as? android.view.ViewGroup)?.removeView(layeredView)
        hostFrame.addView(layeredView, FrameLayout.LayoutParams(800, 600))
        activity.setContentView(hostFrame)
        AndroidHostTestKit.idleLooper(activity.mainLooper)

        layeredView.measure(
            MeasureSpec.makeMeasureSpec(800, MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(600, MeasureSpec.EXACTLY)
        )
        layeredView.layout(0, 0, 800, 600)

        // FILL child covers (0, 0, 800, 600) with translationZ = 1
        expect(baseView.left).toEqual(0)
        expect(baseView.top).toEqual(0)
        expect(baseView.right).toEqual(800)
        expect(baseView.bottom).toEqual(600)
        expect(baseView.translationZ).toEqual(1f)

        // FLOAT child overlays at BOTTOM_END (-16, -20), NOT stacked vertically below baseView
        expect(floatView.left).toEqual(800 - 120 - 16)
        expect(floatView.top).toEqual(600 - 48 - 20)
        expect(floatView.right).toEqual(800 - 16)
        expect(floatView.bottom).toEqual(600 - 20)
        expect(floatView.translationZ).toEqual(10f)
        expect(floatView.top < baseView.bottom).toBe(true)

        // CENTER FLOAT child overlays at center
        expect(centerView.left).toEqual(350)
        expect(centerView.top).toEqual(280)
        expect(centerView.right).toEqual(450)
        expect(centerView.bottom).toEqual(320)
        expect(centerView.translationZ).toEqual(20f)

        // Pass-through HUD overlay: tap on HUD button clicks hudBtn, tap on empty HUD area reaches baseBtn
        val downTime1 = SystemClock.uptimeMillis()
        val downOnHudBtn = MotionEvent.obtain(downTime1, downTime1, MotionEvent.ACTION_DOWN, 30f, 30f, 0)
        val upOnHudBtn = MotionEvent.obtain(downTime1, downTime1 + 20, MotionEvent.ACTION_UP, 30f, 30f, 0)
        expect(layeredView.dispatchTouchEvent(downOnHudBtn)).toBe(true)
        expect(layeredView.dispatchTouchEvent(upOnHudBtn)).toBe(true)
        AndroidHostTestKit.idleLooper(activity.mainLooper)
        downOnHudBtn.recycle()
        upOnHudBtn.recycle()
        expect(hudButtonClicks).toEqual(1)
        expect(baseClicks).toEqual(0)

        val downTime2 = SystemClock.uptimeMillis()
        val downOnEmptyHud = MotionEvent.obtain(downTime2, downTime2, MotionEvent.ACTION_DOWN, 250f, 450f, 0)
        val upOnEmptyHud = MotionEvent.obtain(downTime2, downTime2 + 20, MotionEvent.ACTION_UP, 250f, 450f, 0)
        expect(layeredView.dispatchTouchEvent(downOnEmptyHud)).toBe(true)
        expect(layeredView.dispatchTouchEvent(upOnEmptyHud)).toBe(true)
        AndroidHostTestKit.idleLooper(activity.mainLooper)
        downOnEmptyHud.recycle()
        upOnEmptyHud.recycle()
        expect(baseClicks).toEqual(1)
        expect(hudButtonClicks).toEqual(1)

        window.dispose()
        activityController.pause().stop().destroy()

    }


    it("proximalRelativeAndWindowAbsoluteSignedTransformZIndexAndPointerEventsPassThroughInFlexContainers") {

        val factory = AndroidNativeFactory(context)
        GenericUI.initialize(factory)

        val relRoot = AndroidContainerImpl().apply {
            applyComponentStyle(ComponentStyle().apply {
                position = CssPosition.RELATIVE
                width = CssLength.px(400f)
                height = CssLength.px(300f)
            })
        }
        val staticMiddle = AndroidContainerImpl().apply {
            applyComponentStyle(ComponentStyle().apply {
                margin = CssEdgeLengths(top = CssLength.px(50f), left = CssLength.px(20f), right = CssLength.px(0f), bottom = CssLength.px(0f))
                width = CssLength.px(300f)
                height = CssLength.px(200f)
            })
        }

        var lowerClicks = 0
        val lowerBtn = AndroidStyledButtonImpl().apply {
            setOnClick { lowerClicks++ }
            applyComponentStyle(ComponentStyle().apply {
                position = CssPosition.ABSOLUTE
                top = CssLength.px(20f)
                right = CssLength.px(10f)
                zIndex = 5
                width = CssLength.px(80f)
                height = CssLength.px(30f)
            })
        }

        val upperPassThroughSc = AndroidStyledComponentImpl().apply {
            applyComponentStyle(ComponentStyle().apply {
                position = CssPosition.ABSOLUTE
                top = CssLength.px(20f)
                right = CssLength.px(10f)
                zIndex = 25
                width = CssLength.px(80f)
                height = CssLength.px(30f)
                transform = CssTransform(
                    listOf(
                        CssTransformOp.Translate(CssLength.px(-10f), CssLength.px(-5f)),
                        CssTransformOp.Scale(1.25f, 1.25f)
                    )
                )
            })
            applyComponentBootstrap(ComponentBootstrap().apply { pointerEvents = BootstrapPointerEvents.NONE })
        }

        staticMiddle.addChildNative(lowerBtn, -1)
        staticMiddle.addChildNative(upperPassThroughSc, -1)
        relRoot.addChildNative(staticMiddle, -1)

        val relView = relRoot.ensureAndroidView(context) as AndroidFlexContainerView
        val midView = staticMiddle.ensureAndroidView(context) as AndroidFlexContainerView
        val lowerView = lowerBtn.ensureAndroidView(context)!!
        val upperView = upperPassThroughSc.ensureAndroidView(context)!!
        AndroidHostTestKit.idleLooper(context.mainLooper)

        val activityController = AndroidHostTestKit.buildActivity(Activity::class.java).setup()
        val activity = activityController.get()
        val hostFrame = FrameLayout(activity)
        hostFrame.addView(relView, FrameLayout.LayoutParams(400, 300))
        activity.setContentView(hostFrame)
        AndroidHostTestKit.idleLooper(activity.mainLooper)

        relView.measure(MeasureSpec.makeMeasureSpec(400, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(300, MeasureSpec.EXACTLY))
        relView.layout(0, 0, 400, 300)

        // staticMiddle at (20, 50); right=10 top=20 inside relRoot (400x300) => xInRel=310, yInRel=20 => local=(290, -30)
        expect(upperView.left).toEqual(290)
        expect(upperView.top).toEqual(-30)
        expect(upperView.width).toEqual(80)
        expect(upperView.height).toEqual(30)
        expect(upperView.translationX).toEqual(-10f)
        expect(upperView.translationY).toEqual(-5f)
        expect(upperView.scaleX).toEqual(1.25f)
        expect(upperView.translationZ).toEqual(25f)
        expect(lowerView.translationZ).toEqual(5f)

        // Touch in staticMiddle coordinates hitting lowerBtn (290+10, -30+10) passes through upperPassThroughSc?
        // Note: upperView is above lowerView in midView (z=25 > z=5), so pointer-events: none returns false and lets lowerView catch!
        val t = SystemClock.uptimeMillis()
        val down = MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, 295f, -20f, 0)
        val up = MotionEvent.obtain(t, t + 15, MotionEvent.ACTION_UP, 295f, -20f, 0)
        // Dispatch directly to midView? Note: Android standard ViewGroup checks child bounds! Notice lowerView is also at (290, -30)..(370, 0)!
        expect(midView.dispatchTouchEvent(down)).toBe(true)
        expect(midView.dispatchTouchEvent(up)).toBe(true)
        AndroidHostTestKit.idleLooper(activity.mainLooper)
        down.recycle()
        up.recycle()
        expect(lowerClicks).toEqual(1)

        // Direct Window position: absolute + translateX(-50%)
        val win = AndroidWindowImpl()
        win.setWindowSize(Size(800, 600))
        val winAbs = AndroidStyledComponentImpl().apply {
            applyComponentStyle(ComponentStyle().apply {
                position = CssPosition.ABSOLUTE
                top = CssLength.px(20f)
                left = CssLength.percent(50f)
                width = CssLength.px(100f)
                height = CssLength.px(40f)
                transform = CssTransform(listOf(CssTransformOp.Translate(CssLength.percent(-50f), CssLength.ZERO)))
            })
        }
        win.addChildNative(winAbs, -1)
        val winView = win.ensureAndroidView(context) as AndroidFlexContainerView
        val winAbsView = winAbs.ensureAndroidView(context)!!
        AndroidHostTestKit.idleLooper(context.mainLooper)
        winView.measure(MeasureSpec.makeMeasureSpec(800, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(600, MeasureSpec.EXACTLY))
        winView.layout(0, 0, 800, 600)
        expect(winAbsView.left).toEqual(400)
        expect(winAbsView.top).toEqual(20)
        expect(winAbsView.translationX).toEqual(-50f)

        win.dispose()
        activityController.pause().stop().destroy()

    }

    it("flexBoxDefaultsToRowAndWrapsIntrinsicStyledButtonsAcrossLines") {
        val factory = AndroidNativeFactory(context)
        GenericUI.initialize(factory)

        val flexBox = FlexBox().apply {
            bootstrap.flexWrap = FlexWrap.WRAP
            bootstrap.gap = SpacingScale.S2
            bootstrap.width = BootstrapWidth.W_100
        }
        val chips = listOf("A92", "A98", "A99", "347/348", "345/346", "614/615", "B92/B93", "F21/F22").map { label ->
            StyledButton(text = label, type = BootstrapType.PRIMARY, size = BootstrapSize.SM).apply {
                style.padding = CssEdgeLengths.px(8, 12)
            }
        }
        chips.forEach { flexBox.addChild(it) }

        val window = Window(title = "FlexWrapTest")
        window.setContent(flexBox)
        window.show(factory)
        AndroidHostTestKit.idleLooper(context.mainLooper)

        val flexView = (flexBox.nativeImpl as AndroidBaseNativeImpl).ensureAndroidView(context) as AndroidFlexContainerView
        expect(flexView.flexDirection).toEqual(FlexDirection.ROW)
        expect(flexView.flexWrap).toEqual(FlexWrap.WRAP)

        flexView.measure(
            MeasureSpec.makeMeasureSpec(360, MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(800, MeasureSpec.AT_MOST)
        )
        flexView.layout(0, 0, 360, flexView.measuredHeight)

        val chipViews = chips.map { (it.nativeImpl as AndroidBaseNativeImpl).nativeWidget.androidView!! }
        expect(chipViews.all { it.measuredWidth < 360 }).toBe(true)
        expect(chipViews[1].top).toEqual(chipViews[0].top)
        expect(chipViews[1].left > chipViews[0].right).toBe(true)
        expect(chipViews.last().top > chipViews.first().bottom).toBe(true)

        // Verify explicit FlexDirection.COLUMN via bootstrap & CSS override FlexBox default cleanly.
        val colByBootstrap = FlexBox().apply {
            bootstrap.flexDirection = FlexDirection.COLUMN
        }
        val colByCss = FlexBox()
        window.setContent(colByBootstrap)
        AndroidHostTestKit.idleLooper(context.mainLooper)
        val colBootImpl = colByBootstrap.nativeImpl as AndroidBaseNativeImpl
        expect((colBootImpl.nativeWidget.androidView as AndroidFlexContainerView).flexDirection)
            .toEqual(FlexDirection.COLUMN)

        window.setContent(colByCss)
        AndroidHostTestKit.idleLooper(context.mainLooper)
        val colCssImpl = colByCss.nativeImpl as AndroidBaseNativeImpl
        colCssImpl.applyComputedStyle(ComputedStyle(flexDirection = FlexDirection.COLUMN))
        AndroidHostTestKit.idleLooper(context.mainLooper)
        expect((colCssImpl.nativeWidget.androidView as AndroidFlexContainerView).flexDirection)
            .toEqual(FlexDirection.COLUMN)

        window.dispose()
    }

    it("containerStackingModeLayeredDrivesIsLayeredWithoutOverlayTagHardcoding", timeoutMs = 15_000L) {
        val factory = AndroidNativeFactory(context)
        val layered = Container().apply {
            stackingMode = ContainerStackingMode.LAYERED
        }
        val legacyTagOnly = Container().apply {
            addClass("gui-overlay")
            addClass("gui-overlay-host")
            setAttribute("data-genericui-tag", "genericui:overlay")
        }
        val root = FlexBox().apply {
            addChild(layered)
            addChild(legacyTagOnly)
        }
        val window = Window("StackingModeTest").apply { setContent(root) }
        window.show(factory)
        AndroidHostTestKit.idleLooper(context.mainLooper)

        val layeredImpl = layered.nativeImpl as AndroidBaseNativeImpl
        val legacyImpl = legacyTagOnly.nativeImpl as AndroidBaseNativeImpl
        expect(layeredImpl.nativeWidget.isLayeredContainer).toBe(true)
        expect((layeredImpl.nativeWidget.androidView as AndroidFlexContainerView).isLayered).toBe(true)
        expect(legacyImpl.nativeWidget.isLayeredContainer).toBe(false)

        layered.stackingMode = ContainerStackingMode.FLOW
        AndroidHostTestKit.idleLooper(context.mainLooper)
        expect(layeredImpl.nativeWidget.isLayeredContainer).toBe(false)
        window.dispose()
    }

    it("layeredContainerOverlayWithPointerEventsAutoBlocksLowerButtonClicksAndLazyColumnScroll") {
        val activityController = AndroidHostTestKit.buildActivity(Activity::class.java).setup()
        val activity = activityController.get()
        AndroidViewHandle.activeContext = activity
        val factory = AndroidNativeFactory(activity)
        GenericUI.initialize(factory)

        var lowerClicks = 0
        val layered = LayeredContainer()
        val lowerStack = VStack().apply {
            style.width = CssLength.percent(100)
            style.height = CssLength.percent(100)
        }
        val lowerBtn = Button("LowerAction").apply {
            style.width = CssLength.px(200)
            style.height = CssLength.px(60)
            setOnClick { lowerClicks++ }
        }
        val lazyCol = LazyColumn().apply {
            style.width = CssLength.percent(100)
            style.height = CssLength.px(400)
            setItems(count = 40, onLoadItem = { idx ->
                Button("Row $idx").apply {
                    style.height = CssLength.px(60)
                }
            })
        }
        lowerStack.addChild(lowerBtn)
        lowerStack.addChild(lazyCol)

        val overlay = StyledContainer().apply {
            style.opacity = 0f
            style.pointerEvents = CssPointerEvents.AUTO
        }

        layered.addFillLayer(lowerStack, zIndex = 1)
        layered.addFillLayer(overlay, zIndex = 20)

        val window = Window(title = "PointerBlockTest")
        window.setContent(layered)
        window.show(factory)
        AndroidHostTestKit.idleLooper(activity.mainLooper)

        val layeredView = (layered.nativeImpl as AndroidBaseNativeImpl).ensureAndroidView(activity) as AndroidFlexContainerView
        val lowerBtnView = (lowerBtn.nativeImpl as AndroidBaseNativeImpl).ensureAndroidView(activity)!!
        val lazyScrollView = (lazyCol.nativeImpl as AndroidBaseNativeImpl).ensureAndroidView(activity)!!

        val hostFrame = FrameLayout(activity)
        (layeredView.parent as? ViewGroup)?.removeView(layeredView)
        hostFrame.addView(layeredView, FrameLayout.LayoutParams(800, 600))
        activity.setContentView(hostFrame)
        AndroidHostTestKit.idleLooper(activity.mainLooper)

        layeredView.measure(
            MeasureSpec.makeMeasureSpec(800, MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(600, MeasureSpec.EXACTLY)
        )
        layeredView.layout(0, 0, 800, 600)
        AndroidHostTestKit.idleLooper(activity.mainLooper)

        expect(lazyScrollView.canScrollVertically(1)).toBe(true)

        val btnTapX = (lowerBtnView.left + lowerBtnView.right) / 2f
        val btnTapY = (lowerBtnView.top + lowerBtnView.bottom) / 2f
        val t1 = SystemClock.uptimeMillis()
        val downBlocked = MotionEvent.obtain(t1, t1, MotionEvent.ACTION_DOWN, btnTapX, btnTapY, 0)
        val upBlocked = MotionEvent.obtain(t1, t1 + 15, MotionEvent.ACTION_UP, btnTapX, btnTapY, 0)
        expect(layeredView.dispatchTouchEvent(downBlocked)).toBe(true)
        expect(layeredView.dispatchTouchEvent(upBlocked)).toBe(true)
        AndroidHostTestKit.idleLooper(activity.mainLooper)
        downBlocked.recycle()
        upBlocked.recycle()
        expect(lowerClicks).toEqual(0)

        val scrollTapX = (lazyScrollView.left + lazyScrollView.right) / 2f
        val scrollTapY = (lazyScrollView.top + lazyScrollView.bottom) / 2f
        val props = arrayOf(MotionEvent.PointerProperties().apply {
            id = 0
            toolType = MotionEvent.TOOL_TYPE_MOUSE
        })
        val coords = arrayOf(MotionEvent.PointerCoords().apply {
            x = scrollTapX
            y = scrollTapY
            setAxisValue(MotionEvent.AXIS_VSCROLL, -2f)
        })
        val tScroll = SystemClock.uptimeMillis()
        val scrollBlocked = MotionEvent.obtain(
            tScroll, tScroll, MotionEvent.ACTION_SCROLL,
            1, props, coords,
            0, 0, 1f, 1f, 0, 0,
            InputDevice.SOURCE_CLASS_POINTER, 0
        )
        expect(layeredView.dispatchGenericMotionEvent(scrollBlocked)).toBe(true)
        AndroidHostTestKit.idleLooper(activity.mainLooper)
        scrollBlocked.recycle()
        expect(lazyScrollView.scrollY).toEqual(0)

        overlay.style.pointerEvents = CssPointerEvents.NONE
        AndroidHostTestKit.idleLooper(activity.mainLooper)

        val t2 = SystemClock.uptimeMillis()
        val downAllowed = MotionEvent.obtain(t2, t2, MotionEvent.ACTION_DOWN, btnTapX, btnTapY, 0)
        val upAllowed = MotionEvent.obtain(t2, t2 + 15, MotionEvent.ACTION_UP, btnTapX, btnTapY, 0)
        expect(layeredView.dispatchTouchEvent(downAllowed)).toBe(true)
        expect(layeredView.dispatchTouchEvent(upAllowed)).toBe(true)
        AndroidHostTestKit.idleLooper(activity.mainLooper)
        downAllowed.recycle()
        upAllowed.recycle()
        expect(lowerClicks).toEqual(1)

        window.dispose()
        activityController.pause().stop().destroy()
    }

    it("layeredContainerPreservesAncestorBubblingThroughPointerEventsAutoOverlay") {
        val activityController = AndroidHostTestKit.buildActivity(Activity::class.java).setup()
        val activity = activityController.get()
        AndroidViewHandle.activeContext = activity
        val factory = AndroidNativeFactory(activity)
        GenericUI.initialize(factory)

        var ancestorClicks = 0
        val layered = LayeredContainer().apply {
            setOnClick { ancestorClicks++ }
        }
        val lowerNonReceiving = VStack()
        val upperAutoOverlay = StyledContainer().apply {
            style.pointerEvents = CssPointerEvents.AUTO
        }
        layered.addFillLayer(lowerNonReceiving, zIndex = 1)
        layered.addFillLayer(upperAutoOverlay, zIndex = 20)

        val window = Window(title = "AncestorBubbleTest")
        window.setContent(layered)
        window.show(factory)
        AndroidHostTestKit.idleLooper(activity.mainLooper)

        val layeredView = (layered.nativeImpl as AndroidBaseNativeImpl).ensureAndroidView(activity) as AndroidFlexContainerView
        val hostFrame = FrameLayout(activity)
        (layeredView.parent as? ViewGroup)?.removeView(layeredView)
        hostFrame.addView(layeredView, FrameLayout.LayoutParams(800, 600))
        activity.setContentView(hostFrame)
        AndroidHostTestKit.idleLooper(activity.mainLooper)

        layeredView.measure(
            MeasureSpec.makeMeasureSpec(800, MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(600, MeasureSpec.EXACTLY)
        )
        layeredView.layout(0, 0, 800, 600)

        val t = SystemClock.uptimeMillis()
        val down = MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, 400f, 300f, 0)
        val up = MotionEvent.obtain(t, t + 15, MotionEvent.ACTION_UP, 400f, 300f, 0)
        expect(layeredView.dispatchTouchEvent(down)).toBe(true)
        expect(layeredView.dispatchTouchEvent(up)).toBe(true)
        AndroidHostTestKit.idleLooper(activity.mainLooper)
        down.recycle()
        up.recycle()
        expect(ancestorClicks).toEqual(1)

        window.dispose()
        activityController.pause().stop().destroy()
    }

    it("containerSetFocusableDisablesAndRestoresDescendantsIncludingLazyColumnAndHStack") {
        val activityController = AndroidHostTestKit.buildActivity(Activity::class.java).setup()
        val activity = activityController.get()
        AndroidViewHandle.activeContext = activity
        val factory = AndroidNativeFactory(activity)
        GenericUI.initialize(factory)

        val container = VStack()
        val lazyCol = LazyColumn().apply {
            style.height = CssLength.px(200)
            setItems(count = 5, onLoadItem = { idx -> Button("LazyRow $idx") })
        }
        val clickableHStack = HStack().apply {
            setOnClick { }
        }
        val btnEnabled = Button("EnabledBtn")
        val btnSelfDisabled = Button("SelfDisabledBtn").apply {
            setFocusable(false)
        }
        container.addChild(lazyCol)
        container.addChild(clickableHStack)
        container.addChild(btnEnabled)
        container.addChild(btnSelfDisabled)

        val window = Window(title = "FocusablePropagationTest")
        window.setContent(container)
        window.show(factory)
        AndroidHostTestKit.idleLooper(activity.mainLooper)

        val containerImpl = container.nativeImpl as AndroidBaseNativeImpl
        val lazyImpl = lazyCol.nativeImpl as AndroidBaseNativeImpl
        val hStackImpl = clickableHStack.nativeImpl as AndroidBaseNativeImpl
        val btnEnabledImpl = btnEnabled.nativeImpl as AndroidBaseNativeImpl
        val btnSelfDisabledImpl = btnSelfDisabled.nativeImpl as AndroidBaseNativeImpl

        val containerView = containerImpl.ensureAndroidView(activity) as ViewGroup
        val lazyScrollView = lazyImpl.ensureAndroidView(activity) as ViewGroup
        val lazyChildHost = lazyImpl.nativeWidget.childHostViewGroup!!
        val hStackView = hStackImpl.ensureAndroidView(activity) as ViewGroup
        val btnEnabledView = btnEnabledImpl.ensureAndroidView(activity)!!
        val btnSelfDisabledView = btnSelfDisabledImpl.ensureAndroidView(activity)!!

        val hostFrame = FrameLayout(activity)
        (containerView.parent as? ViewGroup)?.removeView(containerView)
        hostFrame.addView(containerView, FrameLayout.LayoutParams(800, 600))
        activity.setContentView(hostFrame)
        AndroidHostTestKit.idleLooper(activity.mainLooper)

        containerView.measure(
            MeasureSpec.makeMeasureSpec(800, MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(600, MeasureSpec.EXACTLY)
        )
        containerView.layout(0, 0, 800, 600)

        btnEnabled.isFocused = true
        AndroidHostTestKit.idleLooper(activity.mainLooper)
        expect(btnEnabledView.hasFocus()).toBe(true)

        container.setFocusable(false)
        AndroidHostTestKit.idleLooper(activity.mainLooper)

        expect(containerView.descendantFocusability).toEqual(ViewGroup.FOCUS_BLOCK_DESCENDANTS)
        expect(containerView.focusable).toEqual(View.NOT_FOCUSABLE)
        expect(containerView.isFocusable).toBe(false)

        expect(lazyScrollView.descendantFocusability).toEqual(ViewGroup.FOCUS_BLOCK_DESCENDANTS)
        expect(lazyScrollView.focusable).toEqual(View.NOT_FOCUSABLE)
        expect(lazyScrollView.isFocusable).toBe(false)

        expect(lazyChildHost.descendantFocusability).toEqual(ViewGroup.FOCUS_BLOCK_DESCENDANTS)
        expect(lazyChildHost.focusable).toEqual(View.NOT_FOCUSABLE)
        expect(lazyChildHost.isFocusable).toBe(false)

        expect(hStackView.descendantFocusability).toEqual(ViewGroup.FOCUS_BLOCK_DESCENDANTS)
        expect(hStackView.focusable).toEqual(View.NOT_FOCUSABLE)
        expect(hStackView.isFocusable).toBe(false)

        expect(btnEnabledView.focusable).toEqual(View.NOT_FOCUSABLE)
        expect(btnEnabledView.isFocusable).toBe(false)
        expect(btnEnabledView.hasFocus()).toBe(false)

        container.setFocusable(true)
        AndroidHostTestKit.idleLooper(activity.mainLooper)

        expect(containerView.descendantFocusability == ViewGroup.FOCUS_BLOCK_DESCENDANTS).toBe(false)
        expect(lazyScrollView.descendantFocusability == ViewGroup.FOCUS_BLOCK_DESCENDANTS).toBe(false)
        expect(lazyChildHost.descendantFocusability == ViewGroup.FOCUS_BLOCK_DESCENDANTS).toBe(false)
        expect(hStackView.isFocusable).toBe(true)
        expect(btnEnabledView.isFocusable).toBe(true)
        expect(btnSelfDisabledView.isFocusable).toBe(false)
        expect(btnSelfDisabledView.focusable).toEqual(View.NOT_FOCUSABLE)

        window.dispose()
        activityController.pause().stop().destroy()
    }
}
