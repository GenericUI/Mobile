package com.nexustools.genericui.android

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.View.MeasureSpec
import android.view.ViewGroup
import com.nexustools.genericui.animation.Animator
import com.nexustools.genericui.component.shell.Application
import com.nexustools.genericui.core.GenericUI
import com.nexustools.genericui.core.NativeFactory
import com.nexustools.genericui.enums.bootstrap.BootstrapType
import com.nexustools.genericui.enums.bootstrap.BootstrapVisibility
import com.nexustools.genericui.enums.bootstrap.OverflowBehavior
import com.nexustools.genericui.enums.bootstrap.PositionMode
import com.nexustools.genericui.enums.bootstrap.TextAlignment
import com.nexustools.genericui.enums.css.CssBorderStyle
import com.nexustools.genericui.enums.css.CssVisibility
import com.nexustools.genericui.event.PointerDragManager
import com.nexustools.genericui.event.PointerEvent
import com.nexustools.genericui.event.PopupMouseCaptureManager
import com.nexustools.genericui.geometry.Rect
import com.nexustools.genericui.geometry.Size
import com.nexustools.genericui.image.ImageLoader
import com.nexustools.genericui.style.bootstrap.ComponentBootstrap
import com.nexustools.genericui.style.color.RgbaColor
import com.nexustools.genericui.style.css.ComponentStyle
import com.nexustools.genericui.style.css.ComputedStyle
import com.nexustools.genericui.style.css.CssFilter
import com.nexustools.genericui.style.css.CssLength
import com.nexustools.genericui.style.css.CssProperty
import com.nexustools.genericui.style.css.CssTransitionProperty
import com.nexustools.genericui.style.css.StyledVisualSpec
import com.nexustools.genericui.style.transition.CssTimingFunction
import com.nexustools.genericui.style.transition.CssTransitionSpec
import com.nexustools.genericui.threading.GenericUiThreading
import com.nexustools.knode.jest.dsl.JestSuite
import com.nexustools.knode.jest.dsl.JestSuiteNode
import com.nexustools.knode.jest.dsl.expect
import com.nexustools.knode.jest.dsl.jestSuite
import com.nexustools.knode.loop.KNodeEventLoop
import com.nexustools.genericui.tests.android.AndroidHostTestKit
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

private class Wave5TestableBaseNativeImpl(
    classPrefix: String = "",
    tagName: String = ""
) : AndroidBaseNativeImpl(
    viewClassName = "android.view.View",
    componentClassPrefix = classPrefix,
    initialTagName = tagName
) {
    fun callEnsureOwnAndroidView(ctx: Context? = AndroidViewHandle.activeContext): View? =
        ensureOwnAndroidView(ctx)

    fun callResolveEffectiveBorderRadiusPx(defaultDp: Float = 6f): Float =
        resolveEffectiveBorderRadiusPx(defaultDp)

    fun callApplyFocusableStateToView(view: View, focusable: Boolean) =
        applyFocusableStateToView(view, focusable)

    fun callHasNonNullProtectedListeners(): Boolean {
        return onClickListener == null &&
            onDoubleClickListener == null &&
            onContextMenuListener == null &&
            onPointerDownListener == null &&
            onPointerMoveListener == null &&
            onPointerUpListener == null &&
            onPointerEnterListener == null &&
            onPointerLeaveListener == null &&
            onWheelListener == null &&
            onKeyDownListener == null &&
            onKeyUpListener == null
    }
}

private class Wave5BaseHostActivity : GenericUiFragmentActivity() {
    override fun createFragment() = com.nexustools.genericui.component.fragment.Fragment()
}

@JestSuite
val wave5AndroidNativeFactoryBaseAndStyledSuite: JestSuiteNode = jestSuite("Wave5AndroidNativeFactoryBaseAndStyledTest") {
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
        GenericUiThreading.customDispatcherOverride = null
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

    it("androidNativeFactoryCoversCapabilitiesAllCreateMethodsAndRuntimeConfiguration") {
        val nullFactory = AndroidNativeFactory(null)
        expect(nullFactory.backendName).toEqual("android")
        expect(nullFactory.displayDensityScale).toBeGreaterThan(0f)
        expect(nullFactory.defaultTitleCapabilities.isEmulated).toBe(true)
        expect(nullFactory.supportsMultipleWindows).toBe(false)
        expect(nullFactory.supportsToolModalWindows).toBe(false)
        expect(nullFactory.supportsServices).toBe(true)
        expect(nullFactory.supportsSystemTray).toBe(false)
        expect(nullFactory.supportsScreenWakeLock).toBe(true)
        expect(nullFactory.supportsClipboardService).toBe(true)

        val factory = AndroidNativeFactory(context)
        expect(factory.displayDensityScale).toBeGreaterThan(0f)

        val created = listOf<Any>(
            factory.createApplication(),
            factory.createWindow(),
            factory.createMenuBar(),
            factory.createMenu(),
            factory.createMenuItem(checkable = true, radio = false),
            factory.createMenuItem(checkable = false, radio = true),
            factory.createContextMenu(),
            factory.createDockWorkspace(),
            factory.createDockArea(),
            factory.createDockGroup(),
            factory.createDockPanel(),
            factory.createDockWindow(),
            factory.createToolPalette(),
            factory.createContainer("box"),
            factory.createStyledContainer("card", "div"),
            factory.createStyledComponent("badge", "span"),
            factory.createBookContainer(),
            factory.createScrollView(),
            factory.createDivider(),
            factory.createText("p", "lead"),
            factory.createMarkdownView(),
            factory.createImage(),
            factory.createTable(),
            factory.createButton("btn"),
            factory.createStyledButton("sbtn"),
            factory.createDropdown(),
            factory.createTextInput(multiline = true),
            factory.createStyledTextInput(multiline = true, classPrefix = "input"),
            factory.createSelect(),
            factory.createCheckbox(switchStyle = true, radioStyle = false),
            factory.createRangeSlider(),
            factory.createTab(closable = true),
            factory.createTabContainer(),
            factory.createNavbar(),
            factory.createBottomNavigationBar(),
            factory.createProgressBar(),
            factory.createSpinner(),
            factory.createPopover(),
            factory.createDialogWindow(),
            factory.createFileBrowserDialog(),
            factory.createStandardDialogs(),
            factory.createLazyList(),
            factory.createLazyGrid(),
            factory.createTreeView(),
            factory.createUiThreadDispatcher(),
            factory.createUiTimerScheduler(),
            factory.createAnimationScheduler(),
            factory.createPermissionManager(),
            factory.createSystemTray(),
            factory.createScreenWakeLock(),
            factory.createClipboardService(),
            factory.createNetworkMonitor(),
            factory.createPreferenceStore("wave5_prefs"),
            factory.createConfigDirectory("wave5_app", "cfg"),
            factory.createCacheDirectory("wave5_app", "cache"),
            factory.createDatabase("wave5_factory_db", filePath = null, version = 1),
            factory.createResourceResolver()
        )
        expect(created.size).toEqual(57)

        factory.configureKNodeRuntime(KNodeEventLoop.default)

        AndroidViewHandle.activeContext = null
        AndroidPreferenceStoreImpl.applicationContext = null
        nullFactory.configureKNodeRuntime(KNodeEventLoop.default)
        expect(ImageLoader.activeNativeCodec).toBeNotNull()
    }

    it("androidBaseNativeImplCoversBackgroundCreationFocusSyncTransitionsAndLayoutCallbacks") {
        AndroidViewHandle.activeContext = null
        val impl = Wave5TestableBaseNativeImpl(classPrefix = "btn", tagName = "genericui:card")
        expect(impl.callHasNonNullProtectedListeners()).toBe(true)
        expect(impl.callResolveEffectiveBorderRadiusPx(6f)).toBeGreaterThan(0f)

        // Queue pendingFocusSync before Android View exists
        impl.setFocusable(true)
        impl.setFocusedState(true)

        // Off-main-thread ensureOwnAndroidView
        var bgThreadView: View? = null
        val bgThread = Thread {
            bgThreadView = impl.callEnsureOwnAndroidView(context)
        }
        bgThread.start()
        bgThread.join(2000L)
        expect(bgThreadView).toBeNull()
        AndroidHostTestKit.idleMainLooper()
        AndroidViewHandle.activeContext = context
        val createdView = impl.nativeWidget.androidView
        expect(createdView).toBeNotNull()

        // Exercise pendingFocusSync applied on syncAndroidView + clearing focus when focusable=false
        impl.setFocusedState(true)
        AndroidHostTestKit.idleMainLooper()
        impl.callApplyFocusableStateToView(createdView!!, false)
        impl.callApplyFocusableStateToView(createdView, true)

        // Style & computed style fallback paths (STICKY, aspectRatio, auto size, visibility, alignment, borderType)
        impl.applyPreferredSizeInternal(Size(120, 60))
        impl.applyComponentBootstrap(
            ComponentBootstrap().apply {
                position = PositionMode.STICKY
                borderType = BootstrapType.PRIMARY
            }
        )
        impl.applyComponentStyle(
            ComponentStyle().apply {
                width = CssLength.AUTO
                height = CssLength.AUTO
                textAlign = TextAlignment.START
                overflow = OverflowBehavior.CLIP
                visibility = CssVisibility.HIDDEN
            }
        )
        expect(impl.nativeWidget.bounds.width).toEqual(120)
        expect(impl.nativeWidget.bounds.height).toEqual(60)
        expect(impl.nativeWidget.attributes["visibility"]).toEqual("INVISIBLE")
        AndroidHostTestKit.idleMainLooper()
        expect(createdView.visibility).toEqual(View.INVISIBLE)

        impl.applyComponentBootstrap(
            ComponentBootstrap().apply {
                visibility = BootstrapVisibility.INVISIBLE
            }
        )
        expect(impl.nativeWidget.attributes["visibility"]).toEqual("INVISIBLE")
        impl.applyComponentBootstrap(
            ComponentBootstrap().apply {
                visibility = BootstrapVisibility.VISIBLE
            }
        )
        expect(impl.nativeWidget.attributes["visibility"]).toEqual("VISIBLE")

        impl.applyComponentStyle(
            ComponentStyle().apply {
                visibility = CssVisibility.VISIBLE
                textAlign = TextAlignment.CENTER
            }
        )
        impl.applyComponentStyle(
            ComponentStyle().apply {
                textAlign = TextAlignment.END
            }
        )
        impl.applyComponentStyle(
            ComponentStyle().apply {
                textAlign = TextAlignment.JUSTIFY
            }
        )
        impl.applyComputedStyle(
            ComputedStyle(
                width = CssLength.AUTO,
                height = CssLength.AUTO,
                overflow = OverflowBehavior.SCROLL
            )
        )
        impl.setAttribute("data-bs-aspect-ratio", "16:9")
        AndroidHostTestKit.idleMainLooper()
        expect(impl.nativeWidget.aspectRatio).toBeCloseTo(16f / 9f, 3)
        impl.setAttribute("data-bs-aspect-ratio", "bad:ratio")
        AndroidHostTestKit.idleMainLooper()
        impl.setAttribute("data-bs-aspect-ratio", "1.25")
        AndroidHostTestKit.idleMainLooper()
        expect(impl.nativeWidget.aspectRatio).toBeCloseTo(1.25f, 3)
        impl.applyComponentStyle(
            ComponentStyle().apply {
                width = CssLength.px(140)
                height = CssLength.px(75)
            }
        )
        expect(impl.nativeWidget.hasExplicitPreferredWidth).toBe(true)
        expect(impl.nativeWidget.hasExplicitPreferredHeight).toBe(true)

        // Opacity and immediate/cancelled property transitions
        impl.applyOpacityInternal(0.6f)
        expect(impl.nativeWidget.alpha).toBeCloseTo(0.6f, 2)
        var t1Done = false
        val started = impl.runNativeTransition(
            property = "opacity",
            fromValue = "0.6",
            toValue = "0.2",
            spec = CssTransitionSpec(
                CssTransitionProperty.Property(CssProperty.OPACITY),
                CssLength.ms(200f),
                CssTimingFunction.LINEAR
            ),
            onComplete = { t1Done = true }
        )
        expect(started).toBe(true)
        // Cancel by starting a replacement transition before idle
        var t2Done = false
        impl.runNativeTransition(
            property = "opacity",
            fromValue = null,
            toValue = "0.9",
            spec = CssTransitionSpec(
                CssTransitionProperty.Property(CssProperty.OPACITY),
                CssLength.ms(0f),
                CssTimingFunction.LINEAR
            ),
            onComplete = { t2Done = true }
        )
        AndroidHostTestKit.idleMainLooper()
        expect(t1Done).toBe(true)
        expect(t2Done).toBe(true)

        // Pointer enter/leave & long-press & touch move context menu + PointerDragManager handoff
        var entered = 0
        var left = 0
        var ctxMenus = 0
        impl.setOnPointerEnter { entered++ }
        impl.setOnPointerLeave { left++ }
        impl.setOnContextMenu { ctxMenus++ }
        impl.dispatchPointerEnter(PointerEvent(x = 3f, y = 4f))
        impl.dispatchPointerLeave(PointerEvent(x = 3f, y = 4f))
        expect(entered).toEqual(1)
        expect(left).toEqual(1)
        expect(impl.performLongPress(5f, 6f)).toBe(true)
        expect(ctxMenus).toEqual(1)

        val downAt = SystemClock.uptimeMillis()
        val downEv = MotionEvent.obtain(downAt, downAt, MotionEvent.ACTION_DOWN, 10f, 10f, 0)
        createdView.dispatchTouchEvent(downEv)
        downEv.recycle()
        val moveEv = MotionEvent.obtain(downAt, downAt + 600L, MotionEvent.ACTION_MOVE, 11f, 11f, 0)
        createdView.dispatchTouchEvent(moveEv)
        moveEv.recycle()
        expect(ctxMenus).toEqual(2)

        // Test layout size changed callback when view already has dimensions and under split threading
        val hostController = AndroidHostTestKit.buildActivity(Wave5BaseHostActivity::class.java).setup()
        try {
            val hostActivity = hostController.get()
            val hostContainer = android.widget.FrameLayout(hostActivity)
            hostActivity.setContentView(hostContainer)
            hostContainer.addView(createdView, ViewGroup.LayoutParams(200, 100))
            createdView.layout(0, 0, 200, 100)
            val sizes = mutableListOf<Pair<Int, Int>>()
            impl.setOnLayoutSizeChanged { w, h -> sizes.add(w to h) }
            AndroidHostTestKit.idleMainLooper()
            expect(sizes.isNotEmpty()).toBe(true)

            GenericUI.initialize(AndroidNativeFactory(context))
            val splitLatch = CountDownLatch(1)
            impl.setOnLayoutSizeChanged { _, _ -> splitLatch.countDown() }
            createdView.layout(0, 0, 240, 120)
            AndroidHostTestKit.idleMainLooper()
            expect(splitLatch.await(2, TimeUnit.SECONDS)).toBe(true)
        } finally {
            hostController.pause().stop().destroy()
        }

        impl.dispose()
    }

    it("androidViewHandleAndBaseContainerCoverLayoutParamsStaleChildRemovalAndScrollMetrics") {
        expect(AndroidViewHandle.fontScale()).toBeGreaterThan(0f)
        expect(AndroidViewHandle.spToPxFloat(14f)).toBeGreaterThan(0f)
        expect(AndroidViewHandle.resolveThemedUiContext(context)).toBeNotNull()

        val parent = AndroidContainerImpl()
        val parentView = parent.ensureAndroidView(context) as AndroidFlexContainerView
        val child1 = Wave5TestableBaseNativeImpl().apply {
            nativeWidget.fillMaxWidth = true
            nativeWidget.fillMaxHeight = true
        }
        val child2 = Wave5TestableBaseNativeImpl().apply {
            nativeWidget.hasExplicitPreferredWidth = true
            nativeWidget.hasExplicitPreferredHeight = true
            nativeWidget.bounds = Rect(0, 0, 80, 40)
        }
        parent.addChildNative(child1, -1)
        parent.addChildNative(child2, -1)
        parent.ensureAndroidView(context)
        AndroidHostTestKit.idleMainLooper()
        expect(parentView.childCount).toEqual(2)

        val scrollRecords = mutableListOf<Pair<Int, Int>>()
        parent.nativeWidget.onScrollListener = { sx, sy -> scrollRecords.add(sx to sy) }
        parent.ensureAndroidView(context)
        AndroidHostTestKit.idleMainLooper()
        parentView.onScrollListener?.invoke(30, 50)
        expect(scrollRecords.size).toEqual(1)

        parentView.layout(0, 0, 300, 200)
        parent.syncOverflowPolicy(OverflowBehavior.SCROLL, OverflowBehavior.SCROLL)
        parent.getScrollX()
        parent.getScrollWidth()

        // Dispose child1 and re-ensure parent so stale view branch runs
        child1.dispose()
        parent.ensureAndroidView(context)
        AndroidHostTestKit.idleMainLooper()
        expect(parentView.childCount).toEqual(1)

        parent.dispose()
    }

    it("androidStyledComponentAndContainerCoverFocusHoverBackdropBoxShadowMeasureAndDraw") {
        val comp = AndroidStyledComponentImpl("card", "div")
        val visuals = StyledVisualSpec(
            backgroundColor = RgbaColor(20, 40, 60, 0.8f),
            borderColor = RgbaColor(255, 255, 255, 0.5f),
            borderWidthPx = 2f,
            borderStyle = CssBorderStyle.SOLID,
            borderRadiusPx = 12f,
            boxShadowColor = RgbaColor(0, 0, 0, 0.5f),
            boxShadowBlurPx = 8f,
            focusRingColor = RgbaColor(0, 120, 255, 1f),
            focusRingWidthPx = 3f,
            backdropBlurPx = 10f,
            backdropFilter = CssFilter(blur = CssLength.px(10))
        )
        comp.setStyledVisuals(visuals)
        comp.setHoverVisuals(visuals.copy(opacity = 0.9f))
        comp.setFocusVisuals(visuals.copy(borderWidthPx = 3f))
        comp.setActiveVisuals(visuals.copy(opacity = 0.7f))
        comp.setDisabledVisuals(visuals.copy(opacity = 0.4f))

        val view = comp.ensureAndroidView(context)!!
        AndroidHostTestKit.idleMainLooper()
        expect(comp.nativeWidget.attributes["backdropBlurPx"]).toBeNotNull()
        expect(comp.nativeWidget.attributes["boxShadowBlurPx"]).toBeNotNull()
        expect(comp.nativeWidget.attributes["boxShadowColor"]).toBeNotNull()

        // Dispatch touch, hover, focus, measure (EXACTLY, AT_MOST, UNSPECIFIED), and draw
        val t = SystemClock.uptimeMillis()
        val down = MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, 10f, 10f, 0)
        val up = MotionEvent.obtain(t, t + 10L, MotionEvent.ACTION_UP, 10f, 10f, 0)
        val hoverEnter = MotionEvent.obtain(t, t + 20L, MotionEvent.ACTION_HOVER_ENTER, 10f, 10f, 0)
        val hoverExit = MotionEvent.obtain(t, t + 30L, MotionEvent.ACTION_HOVER_EXIT, 10f, 10f, 0)
        view.dispatchTouchEvent(down)
        expect(comp.isActivePressedState()).toBe(true)
        view.dispatchTouchEvent(up)
        expect(comp.isActivePressedState()).toBe(false)
        view.dispatchGenericMotionEvent(hoverEnter)
        view.dispatchGenericMotionEvent(hoverExit)
        down.recycle()
        up.recycle()
        hoverEnter.recycle()
        hoverExit.recycle()

        view.onFocusChangeListener?.onFocusChange(view, true)
        expect(comp.isFocusedState()).toBe(true)
        view.onFocusChangeListener?.onFocusChange(view, false)

        view.measure(
            MeasureSpec.makeMeasureSpec(120, MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(80, MeasureSpec.AT_MOST)
        )
        view.measure(
            MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED),
            MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED)
        )
        view.layout(0, 0, 120, 80)
        val bmp = Bitmap.createBitmap(120, 80, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        view.draw(canvas)
        bmp.recycle()

        // Clear backdrop and disable to exercise clear/disabled paths
        comp.setStyledVisuals(StyledVisualSpec(backgroundColor = RgbaColor(10, 20, 30, 1f)))
        comp.setEnabled(false)
        expect(comp.isFocusedState()).toBe(false)
        expect(comp.isHoveredState()).toBe(false)
        expect(comp.isActivePressedState()).toBe(false)

        val container = AndroidStyledContainerImpl("panel", "section")
        container.setStyledVisuals(visuals)
        val cView = container.ensureAndroidView(context)!!
        AndroidHostTestKit.idleMainLooper()
        // AndroidStyledContainerImpl.createDefaultAndroidView checks View.isFocusable() inside apply without setting isFocusable = true
        cView.isFocusable = true
        cView.onFocusChangeListener?.onFocusChange(cView, true)
        container.setHoveredState(true)
        expect(container.isHoveredState()).toBe(true)
        expect(container.isFocusedState()).toBe(true)
        container.setEnabled(false)
        expect(container.isHoveredState()).toBe(false)
        expect(container.isFocusedState()).toBe(false)
        expect(container.isActivePressedState()).toBe(false)

        comp.dispose()
        container.dispose()
    }
}
