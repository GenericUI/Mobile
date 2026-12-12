package com.nexustools.genericui.android

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.View.MeasureSpec
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.TextView
import com.nexustools.genericui.animation.Animator
import com.nexustools.genericui.component.shell.Application
import com.nexustools.genericui.core.GenericUI
import com.nexustools.genericui.core.NativeFactory
import com.nexustools.genericui.enums.bootstrap.BootstrapType
import com.nexustools.genericui.enums.bootstrap.BootstrapVisibility
import com.nexustools.genericui.enums.bootstrap.OverflowBehavior
import com.nexustools.genericui.enums.bootstrap.ShadowElevation
import com.nexustools.genericui.enums.css.CssBorderStyle
import com.nexustools.genericui.enums.css.CssVisibility
import com.nexustools.genericui.enums.ui.ThemeMode
import com.nexustools.genericui.event.PointerDragManager
import com.nexustools.genericui.event.PointerEvent
import com.nexustools.genericui.event.PopupMouseCaptureManager
import com.nexustools.genericui.geometry.EdgeInsets
import com.nexustools.genericui.geometry.Rect
import com.nexustools.genericui.geometry.Size
import com.nexustools.genericui.style.bootstrap.ComponentBootstrap
import com.nexustools.genericui.style.color.RgbaColor
import com.nexustools.genericui.style.css.ComponentStyle
import com.nexustools.genericui.style.css.ComputedStyle
import com.nexustools.genericui.style.css.CssLength
import com.nexustools.genericui.style.css.CssProperty
import com.nexustools.genericui.style.css.CssTransitionProperty
import com.nexustools.genericui.style.css.StyledVisualSpec
import com.nexustools.genericui.style.theme.ThemeColorSet
import com.nexustools.genericui.style.theme.ThemeConfig
import com.nexustools.genericui.style.transition.CssTimingFunction
import com.nexustools.genericui.style.transition.CssTransitionSpec
import com.nexustools.genericui.threading.GenericUiThreading
import com.nexustools.genericui.window.WindowPresentationMode
import com.nexustools.knode.jest.dsl.JestSuite
import com.nexustools.knode.jest.dsl.JestSuiteNode
import com.nexustools.knode.jest.dsl.expect
import com.nexustools.knode.jest.dsl.jestSuite
import com.nexustools.genericui.tests.android.AndroidHostTestKit
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

private class Wave9BaseActivity : GenericUiFragmentActivity() {
    override fun createFragment() = com.nexustools.genericui.component.fragment.Fragment()
}

private class Wave9AlwaysThrowingViewBaseImpl : AndroidBaseNativeImpl(
    viewClassName = "android.view.View",
    componentClassPrefix = "btn",
    initialTagName = "genericui:card"
) {
    override fun createDefaultAndroidView(context: Context): View? {
        throw IllegalStateException("Simulated createDefaultAndroidView failure")
    }

    fun callEnsureOwnAndroidView(ctx: Context? = AndroidViewHandle.activeContext): View? =
        ensureOwnAndroidView(ctx)
}

private class Wave9ThrowingOrCustomBaseImpl(
    private val customViewFactory: ((Context) -> View)? = null,
    private val nullFocusTargetOnCallIndex: Int = -1
) : AndroidBaseNativeImpl(
    viewClassName = "android.view.View",
    componentClassPrefix = "btn",
    initialTagName = "genericui:card"
) {
    private var focusLookupCount = 0

    override fun createDefaultAndroidView(context: Context): View? {
        return customViewFactory?.invoke(context) ?: super.createDefaultAndroidView(context)
    }

    override fun resolveFocusTargetAndroidView(): View? {
        focusLookupCount++
        if (nullFocusTargetOnCallIndex > 0 && focusLookupCount == nullFocusTargetOnCallIndex) {
            return null
        }
        return super.resolveFocusTargetAndroidView()
    }

    fun callEnsureOwnAndroidView(ctx: Context? = AndroidViewHandle.activeContext): View? =
        ensureOwnAndroidView(ctx)

    fun callResolveEffectiveBorderRadiusPx(defaultDp: Float = 6f): Float =
        resolveEffectiveBorderRadiusPx(defaultDp)

    fun callAllowsBootstrapTintingForControl(): Boolean =
        allowsBootstrapTintingForControl()
}

private class Wave9ThrowingTintTextView(
    context: Context,
    private val throwOnBgColorToo: Boolean = false
) : TextView(context) {
    override fun setBackgroundTintList(tint: ColorStateList?) {
        throw UnsupportedOperationException("No tint list")
    }

    override fun setBackgroundColor(color: Int) {
        if (throwOnBgColorToo) {
            throw UnsupportedOperationException("No bg color")
        }
        super.setBackgroundColor(color)
    }

    override fun setTextColor(color: Int) {
        if (throwOnBgColorToo) {
            throw UnsupportedOperationException("No text color")
        }
        super.setTextColor(color)
    }

    override fun setElevation(elevation: Float) {
        if (throwOnBgColorToo) {
            throw UnsupportedOperationException("No elevation")
        }
        super.setElevation(elevation)
    }

    override fun setVisibility(visibility: Int) {
        if (throwOnBgColorToo && visibility == View.INVISIBLE) {
            throw UnsupportedOperationException("No invisible")
        }
        super.setVisibility(visibility)
    }
}

@JestSuite
val wave9AndroidBaseViewHandleAndDispatcherSuite: JestSuiteNode = jestSuite("Wave9AndroidBaseViewHandleAndDispatcherTest") {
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

    it("androidUiThreadDispatcherCoversMainSyncBackgroundSyncAndRethrow") {
        val dispatcher = AndroidUiThreadDispatcherNativeImpl()
        expect(dispatcher.isOnUiThread()).toBe(true)
        expect(dispatcher.isSplitThreadingEnabled).toBe(true)

        var mainSyncRan = false
        expect(dispatcher.runOnUiBlocking { mainSyncRan = true; true }).toBe(true)
        expect(mainSyncRan).toBe(true)

        var postedRan = false
        val postThread = Thread {
            expect(dispatcher.isOnUiThread()).toBe(false)
            dispatcher.dispatchToUi { postedRan = true }
        }
        postThread.start()
        postThread.join(2000L)
        AndroidHostTestKit.idleMainLooper()
        expect(postedRan).toBe(true)

        // Logic-thread sync execution pumped by main looper idle
        val syncDone = CountDownLatch(1)
        val syncResult = AtomicReference<Boolean?>(null)
        var ranOnMainFromLogic = false
        dispatcher.postToLogic {
            val ok = dispatcher.runOnUiBlocking {
                ranOnMainFromLogic = Looper.myLooper() === Looper.getMainLooper()
                true
            }
            syncResult.set(ok)
            syncDone.countDown()
        }
        val deadline1 = System.currentTimeMillis() + 3000L
        while (syncDone.count > 0 && System.currentTimeMillis() < deadline1) {
            AndroidHostTestKit.idleMainLooper()
            Thread.sleep(5)
        }
        expect(syncDone.await(1, TimeUnit.SECONDS)).toBe(true)
        expect(syncResult.get()).toEqual(true)
        expect(ranOnMainFromLogic).toBe(true)

        // Logic-thread sync exception rethrow path
        val errDone = CountDownLatch(1)
        val caughtRef = AtomicReference<Throwable?>(null)
        dispatcher.postToLogic {
            try {
                dispatcher.runOnUiBlocking {
                    throw IllegalStateException("wave9_sync_boom")
                }
            } catch (t: Throwable) {
                caughtRef.set(t)
            } finally {
                errDone.countDown()
            }
        }
        val deadline2 = System.currentTimeMillis() + 3000L
        while (errDone.count > 0 && System.currentTimeMillis() < deadline2) {
            AndroidHostTestKit.idleMainLooper()
            Thread.sleep(5)
        }
        expect(errDone.await(1, TimeUnit.SECONDS)).toBe(true)
        expect(caughtRef.get()?.message).toEqual("wave9_sync_boom")
    }

    it("androidBaseNativeImplCoversDefaultCtorThrowingViewsTintFallbacksTransitionsAndTouch") {
        val defaultBase = AndroidBaseNativeImpl()
        expect(defaultBase.componentTagName).toEqual("")
        expect(defaultBase.nativeWidget.androidView).toBeNotNull()
        expect(defaultBase.allowsBootstrapTintingForControl()).toBe(false)
        defaultBase.dispose()

        // Throwing createDefaultAndroidView in init, main-thread ensureOwnAndroidView, and bg-thread ensureOwnAndroidView
        val throwingInit = Wave9AlwaysThrowingViewBaseImpl()
        expect(throwingInit.nativeWidget.androidView).toBeNull()
        expect(throwingInit.callEnsureOwnAndroidView(context)).toBeNull()
        val bgThrowThread = Thread { throwingInit.callEnsureOwnAndroidView(context) }
        bgThrowThread.start()
        bgThrowThread.join(2000L)
        AndroidHostTestKit.idleMainLooper()
        expect(throwingInit.nativeWidget.androidView).toBeNull()
        throwingInit.dispose()

        // Background creation with onLayoutSizeChangedListener + parentHandle attached
        AndroidViewHandle.activeContext = null
        val parentContainer = AndroidContainerImpl()
        val bgChild = Wave9ThrowingOrCustomBaseImpl()
        bgChild.setOnLayoutSizeChanged { _, _ -> }
        parentContainer.nativeWidget.addChild(bgChild.nativeWidget)
        val bgAttachThread = Thread { bgChild.callEnsureOwnAndroidView(context) }
        bgAttachThread.start()
        bgAttachThread.join(2000L)
        AndroidHostTestKit.idleMainLooper()
        AndroidViewHandle.activeContext = context
        expect(bgChild.nativeWidget.androidView).toBeNotNull()
        expect(bgChild.callResolveEffectiveBorderRadiusPx()).toBeGreaterThan(0f)
        expect(bgChild.callAllowsBootstrapTintingForControl()).toBe(true)
        bgChild.dispose()
        parentContainer.dispose()

        // StyledButton covers allowsBootstrapTintingForControl() & textColorType
        val styledBtn = AndroidStyledButtonImpl("btn")
        expect(styledBtn.allowsBootstrapTintingForControl()).toBe(true)
        styledBtn.applyComponentBootstrap(
            ComponentBootstrap().apply {
                type = BootstrapType.PRIMARY
                textColorType = BootstrapType.WARNING
            }
        )
        expect(styledBtn.nativeWidget.attributes["bootstrapForegroundColor"]).toBeNotNull()
        styledBtn.dispose()

        // View that throws on setBackgroundTintList (falls back to setBackgroundColor), and one that throws on everything
        val fallbackTintImpl = Wave9ThrowingOrCustomBaseImpl(
            customViewFactory = { ctx -> Wave9ThrowingTintTextView(ctx, throwOnBgColorToo = false) }
        )
        fallbackTintImpl.setAttribute("data-style-engine", "custom")
        fallbackTintImpl.applyComponentBootstrap(
            ComponentBootstrap().apply {
                type = BootstrapType.SUCCESS
                shadow = ShadowElevation.SMALL
                visibility = BootstrapVisibility.INVISIBLE
            }
        )
        fallbackTintImpl.applyComponentBootstrap(
            ComponentBootstrap().apply {
                shadow = ShadowElevation.DEFAULT
                visibility = BootstrapVisibility.VISIBLE
            }
        )
        fallbackTintImpl.applyComponentBootstrap(
            ComponentBootstrap().apply {
                shadow = ShadowElevation.LARGE
            }
        )
        fallbackTintImpl.applyComponentBootstrap(
            ComponentBootstrap().apply {
                shadow = ShadowElevation.NONE
            }
        )
        AndroidHostTestKit.idleMainLooper()
        fallbackTintImpl.dispose()

        val fullThrowImpl = Wave9ThrowingOrCustomBaseImpl(
            customViewFactory = { ctx -> Wave9ThrowingTintTextView(ctx, throwOnBgColorToo = true) }
        )
        fullThrowImpl.setAttribute("data-style-engine", "custom")
        fullThrowImpl.applyComponentBootstrap(
            ComponentBootstrap().apply {
                type = BootstrapType.DANGER
                textColorType = BootstrapType.INFO
                shadow = ShadowElevation.SMALL
                visibility = BootstrapVisibility.INVISIBLE
            }
        )
        fullThrowImpl.applyComponentBootstrap(
            ComponentBootstrap().apply {
                visibility = BootstrapVisibility.VISIBLE
            }
        )
        fullThrowImpl.applyComponentStyle(
            ComponentStyle().apply {
                visibility = CssVisibility.HIDDEN
            }
        )
        fullThrowImpl.applyComponentStyle(
            ComponentStyle().apply {
                visibility = CssVisibility.VISIBLE
            }
        )
        AndroidHostTestKit.idleMainLooper()
        fullThrowImpl.dispose()

        // pendingFocusSync during syncAndroidView + null target in runOnMainThread
        AndroidViewHandle.activeContext = null
        val pendingFocusImpl = Wave9ThrowingOrCustomBaseImpl()
        pendingFocusImpl.setFocusable(true)
        pendingFocusImpl.setFocusedState(true)
        AndroidViewHandle.activeContext = context
        val createdFocusView = pendingFocusImpl.ensureAndroidView(context)!!
        createdFocusView.isFocusable = true
        pendingFocusImpl.setFocusedState(true)
        AndroidHostTestKit.idleMainLooper()
        pendingFocusImpl.dispose()

        val twoCallFocusImpl = Wave9ThrowingOrCustomBaseImpl(nullFocusTargetOnCallIndex = 2)
        twoCallFocusImpl.setFocusable(true)
        twoCallFocusImpl.setFocusedState(true)
        AndroidHostTestKit.idleMainLooper()
        twoCallFocusImpl.dispose()

        // Aspect ratio edge cases, overflow fallback, bounds sync, and non-flex LP inside AndroidFlexContainerView
        val flexHost = AndroidFlexContainerView(context)
        val plainChildImpl = Wave9ThrowingOrCustomBaseImpl()
        val plainChildView = plainChildImpl.ensureAndroidView(context)!!
        flexHost.addView(plainChildView, ViewGroup.LayoutParams(50, 30))
        plainChildImpl.setAttribute("data-bs-aspect-ratio", "16:9:2")
        plainChildImpl.applyComponentBootstrap(
            ComponentBootstrap().apply {
                overflow = OverflowBehavior.SCROLL
            }
        )
        plainChildImpl.applyComponentStyle(
            ComponentStyle().apply {
                width = CssLength.px(110)
                height = CssLength.px(55)
            }
        )
        AndroidHostTestKit.idleMainLooper()
        expect(plainChildView.layoutParams is AndroidFlexContainerView.LayoutParams).toBe(true)

        // Layer pass through & click / focusable / hover / context menu
        plainChildImpl.setOnClick { }
        plainChildImpl.setFocusable(false)
        plainChildImpl.setOnClick(null)
        plainChildImpl.setAttribute("layerPassThrough", "true")
        AndroidHostTestKit.idleMainLooper()
        plainChildImpl.setOnClick { }
        AndroidHostTestKit.idleMainLooper()

        plainChildImpl.setAttribute("layerPassThrough", null)
        plainChildImpl.setFocusable(true)
        var hoveredIn = 0
        var hoveredOut = 0
        plainChildImpl.setOnPointerEnter { hoveredIn++ }
        plainChildImpl.setOnPointerLeave { hoveredOut++ }
        plainChildImpl.dispatchPointerEnter()
        plainChildImpl.dispatchPointerLeave()
        expect(hoveredIn).toEqual(1)
        expect(hoveredOut).toEqual(1)

        val now = SystemClock.uptimeMillis()
        val hEnter = MotionEvent.obtain(now, now, MotionEvent.ACTION_HOVER_ENTER, 5f, 5f, 0)
        val hExit = MotionEvent.obtain(now, now + 10L, MotionEvent.ACTION_HOVER_EXIT, 5f, 5f, 0)
        plainChildView.dispatchGenericMotionEvent(hEnter)
        plainChildView.dispatchGenericMotionEvent(hExit)
        hEnter.recycle()
        hExit.recycle()
        expect(hoveredIn).toEqual(2)
        expect(hoveredOut).toEqual(2)

        // performLongPress when listener is null vs non-null
        expect(plainChildImpl.performLongPress()).toBe(false)
        var ctxCount = 0
        plainChildImpl.setOnContextMenu { ctxCount++ }
        AndroidHostTestKit.idleMainLooper()
        expect(plainChildImpl.performLongPress(4f, 6f)).toBe(true)
        expect(ctxCount).toEqual(1)

        // Touch: PointerDragManager ownership -> drag cleared before ACTION_MOVE (hits lines 2281-2282)
        plainChildImpl.setOnPointerDown { ev ->
            PointerDragManager.startDrag(
                target = com.nexustools.genericui.component.action.Button("drag"),
                initialEvent = ev,
                onDragMove = {},
                onDragEnd = { _, _ -> }
            )
        }
        val dDrag = MotionEvent.obtain(now, now + 20L, MotionEvent.ACTION_DOWN, 12f, 12f, 0)
        plainChildView.dispatchTouchEvent(dDrag)
        dDrag.recycle()
        expect(PointerDragManager.isDragging).toBe(true)
        PointerDragManager.cancelActiveDrag()
        val mAfterCancel = MotionEvent.obtain(now, now + 30L, MotionEvent.ACTION_MOVE, 13f, 13f, 0)
        plainChildView.dispatchTouchEvent(mAfterCancel)
        mAfterCancel.recycle()

        // Transform transition + dispose-before-idle cancellation
        var trDone = false
        val trStarted = plainChildImpl.runNativeTransition(
            property = "transform",
            fromValue = "translate(0px, 0px) scale(1) rotate(0deg)",
            toValue = "translate(10px, 20px) scale(1.25) rotate(15deg)",
            spec = CssTransitionSpec(
                CssTransitionProperty.Property(CssProperty.TRANSFORM),
                CssLength.ms(150f),
                CssTimingFunction.EASE
            ),
            onComplete = { trDone = true }
        )
        expect(trStarted).toBe(true)
        // Dispose cancels active transitions
        plainChildImpl.dispose()
        AndroidHostTestKit.idleMainLooper()
        expect(trDone).toBe(true)

        // Transition cancelled on disposed widget during main thread callback
        val disposeRaceImpl = Wave9ThrowingOrCustomBaseImpl()
        disposeRaceImpl.ensureAndroidView(context)
        var raceDone = false
        disposeRaceImpl.runNativeTransition(
            property = "opacity",
            fromValue = "1.0",
            toValue = "0.3",
            spec = CssTransitionSpec(
                CssTransitionProperty.Property(CssProperty.OPACITY),
                CssLength.ms(100f),
                CssTimingFunction.LINEAR
            ),
            onComplete = { raceDone = true }
        )
        disposeRaceImpl.dispose()
        AndroidHostTestKit.idleMainLooper()
        expect(raceDone).toBe(true)
    }

    it("androidViewHandleCoversChildOpsDensityHelpersAndContextResolution") {
        val parentHandle = AndroidViewHandle("android.widget.FrameLayout")
        val frameHost = FrameLayout(context)
        parentHandle.androidView = frameHost

        val childA = AndroidViewHandle("android.view.View").apply {
            androidView = View(context)
            fillMaxWidth = true
            fillMaxHeight = true
            margin = EdgeInsets(2, 4, 6, 8)
        }
        val childB = AndroidViewHandle("android.view.View").apply {
            androidView = View(context)
            hasExplicitPreferredWidth = true
            hasExplicitPreferredHeight = true
            bounds = Rect(0, 0, 90, 45)
        }
        val grandChild = AndroidViewHandle("android.view.View").apply {
            androidView = View(context)
        }
        childA.addChild(grandChild, 0)
        parentHandle.addChild(childA, 0)
        parentHandle.addChild(childB, 0)
        AndroidHostTestKit.idleMainLooper()
        expect(parentHandle.children.size).toEqual(2)
        expect(frameHost.childCount).toEqual(2)

        parentHandle.removeChild(childB)
        AndroidHostTestKit.idleMainLooper()
        expect(parentHandle.children.size).toEqual(1)

        parentHandle.clearChildren()
        AndroidHostTestKit.idleMainLooper()
        expect(parentHandle.children.isEmpty()).toBe(true)
        expect(frameHost.childCount).toEqual(0)

        expect(AndroidViewHandle.pxToDp(AndroidViewHandle.dpToPx(24f))).toEqual(24)
        expect(AndroidViewHandle.dpToPxFloat(12f)).toBeGreaterThan(0f)
        expect(AndroidViewHandle.resolveContext(100f, context).densityScale).toBeGreaterThan(0f)
        expect(AndroidViewHandle.resolveDpContext(context).densityScale).toEqual(1f)

        var posted = false
        AndroidViewHandle.postOnMainThread { posted = true }
        AndroidHostTestKit.idleMainLooper()
        expect(posted).toBe(true)

        val controller = AndroidHostTestKit.buildActivity(Wave9BaseActivity::class.java).setup()
        try {
            val act = controller.get()
            val wrappedAct = ContextWrapper(act)
            AndroidViewHandle.updateActiveContextIfAppropriate(wrappedAct)
            expect(AndroidViewHandle.activeContext).toBe(wrappedAct)
            // Application context should NOT overwrite live activity context
            AndroidViewHandle.updateActiveContextIfAppropriate(context)
            expect(AndroidViewHandle.activeContext).toBe(wrappedAct)

            val themedLight = AndroidViewHandle.resolveThemedUiContext(context)
            expect(themedLight).toBeNotNull()
            val app = AndroidApplicationImpl()
            app.setThemeMode(ThemeMode.DARK)
            GenericUI.initialize(AndroidNativeFactory(act))
            Application.current?.setThemeMode(ThemeMode.DARK)
            val themedDark = AndroidViewHandle.resolveThemedUiContext(context)
            expect(themedDark).toBeNotNull()
            app.dispose()
        } finally {
            controller.pause().stop().destroy()
        }

        parentHandle.dispose()
    }

    it("androidStyledComponentImplCoversGettersReentrantSyncFlexLpAndFocusRingDraw") {
        val comp = AndroidStyledComponentImpl("card", "div")

        val baseSpec = StyledVisualSpec(
            backgroundColor = RgbaColor(30, 60, 90, 1f),
            borderColor = RgbaColor(200, 210, 220, 1f),
            borderWidthPx = 2f,
            borderStyle = CssBorderStyle.SOLID,
            borderRadiusPx = 10f,
            focusRingColor = RgbaColor(0, 150, 255, 1f),
            focusRingWidthPx = 3f
        )
        val hoverSpec = baseSpec.copy(opacity = 0.85f)
        val focusSpec = baseSpec.copy(borderWidthPx = 4f)
        val activeSpec = baseSpec.copy(opacity = 0.7f)
        val disabledSpec = baseSpec.copy(opacity = 0.4f)

        comp.setStyledVisuals(baseSpec)
        comp.setHoverVisuals(hoverSpec)
        comp.setFocusVisuals(focusSpec)
        comp.setActiveVisuals(activeSpec)
        comp.setDisabledVisuals(disabledSpec)

        expect(comp.getStyledVisuals()).toEqual(baseSpec)
        expect(comp.getHoverVisuals()).toEqual(hoverSpec)
        expect(comp.getFocusVisuals()).toEqual(focusSpec)
        expect(comp.getActiveVisuals()).toEqual(activeSpec)
        expect(comp.getDisabledVisuals()).toEqual(disabledSpec)

        val flexParent = AndroidFlexContainerView(context)
        val view = comp.ensureAndroidView(context)!!
        flexParent.addView(view, ViewGroup.LayoutParams(100, 50))

        // Trigger re-entrant syncCurrentVisuals during onViewMutated
        var reentered = false
        comp.nativeWidget.onViewMutated = {
            if (!reentered) {
                reentered = true
                comp.setHoveredState(true)
            }
        }
        comp.setFocusedState(true)
        AndroidHostTestKit.idleMainLooper()
        expect(reentered).toBe(true)
        expect(comp.isFocusedState()).toBe(true)

        // Draw WHILE focused so focusRingColorArgb != null && width > 0 && height > 0 executes
        view.measure(
            MeasureSpec.makeMeasureSpec(100, MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(50, MeasureSpec.EXACTLY)
        )
        view.layout(0, 0, 100, 50)
        val bmp = Bitmap.createBitmap(100, 50, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        view.draw(canvas)
        bmp.recycle()

        comp.dispose()
    }

    it("androidApplicationAndWindowCoverThemeColorsMenuBarSyncAndFullscreen") {
        val controller = AndroidHostTestKit.buildActivity(Wave9BaseActivity::class.java).setup()
        try {
            val act = controller.get()
            AndroidViewHandle.activeContext = act
            val app = AndroidApplicationImpl()
            app.invokeLater { }
            app.setThemeMode(ThemeMode.LIGHT)
            app.setThemeMode(ThemeMode.DARK)
            app.setThemeMode(ThemeMode.AUTO)
            app.setThemeColor("  #336699  ")
            expect(app.getThemeColor()).toEqual("#336699")
            app.setThemeColor("   ")
            expect(app.getThemeColor()).toBeNull()

            val customCfg = ThemeConfig(
                mode = ThemeMode.DARK,
                darkColors = ThemeColorSet(
                    primary = RgbaColor(100, 140, 250),
                    surface = RgbaColor(20, 24, 32),
                    background = RgbaColor(12, 14, 18),
                    statusBar = RgbaColor(16, 18, 24)
                )
            )
            app.setThemeConfig(customCfg)
            expect(app.getThemeConfig()).toEqual(customCfg)
            app.runEventLoop { }
            app.exitApplication(0)
            app.dispose()

            // AndroidWindowImpl: plain FrameLayout parent host + childHostViewGroup + fullscreen state transitions
            val win = AndroidWindowImpl()
            val hostFrame = FrameLayout(act)
            win.nativeWidget.childHostViewGroup = hostFrame
            val childText = AndroidTextImpl("p").apply { setText("WinChild") }
            win.addChildNative(childText, -1)
            win.ensureAndroidView(act)
            AndroidHostTestKit.idleMainLooper()
            expect(hostFrame.childCount).toEqual(1)

            win.setWindowState(com.nexustools.genericui.enums.window.WindowState.MAXIMIZED)
            win.setWindowState(com.nexustools.genericui.enums.window.WindowState.FULLSCREEN)
            expect(win.getWindowState()).toEqual(com.nexustools.genericui.enums.window.WindowState.FULLSCREEN)
            win.setFullscreen(false)
            expect(win.getWindowState()).toEqual(com.nexustools.genericui.enums.window.WindowState.MAXIMIZED)
            win.setMinWindowSize(null)
            win.configureAsToolModalWindow(null, showInTaskbar = false, minimizable = false, alwaysOnTopOfOwner = true)
            win.dispose()
        } finally {
            controller.pause().stop().destroy()
        }
    }
}
