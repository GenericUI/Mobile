package com.nexustools.genericui.android

import android.content.Context
import com.nexustools.genericui.animation.Animator
import com.nexustools.genericui.component.layout.Container
import com.nexustools.genericui.component.shell.Application
import com.nexustools.genericui.component.shell.Window
import com.nexustools.genericui.core.GenericUI
import com.nexustools.genericui.core.NativeFactory
import com.nexustools.genericui.style.color.RgbaColor
import com.nexustools.genericui.style.css.ComputedStyle
import com.nexustools.genericui.style.css.CssLength
import com.nexustools.genericui.style.css.CssProperty
import com.nexustools.genericui.style.css.CssTransitionProperty
import com.nexustools.genericui.style.transition.CssTimingFunction
import com.nexustools.genericui.style.transition.CssTransitionSpec
import com.nexustools.genericui.threading.GenericUiThreading
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowChoreographer
import com.nexustools.knode.jest.dsl.JestSuite
import com.nexustools.knode.jest.dsl.JestSuiteNode
import com.nexustools.knode.jest.dsl.jestSuite
import com.nexustools.knode.jest.dsl.expect

private class AndroidAnimationAndTransitionTestProvider : java.util.function.Supplier<Any> {
    override fun get(): Any = jestSuite("AndroidAnimationAndTransitionTest") {
    lateinit var context: Context

    var savedActiveFactory: NativeFactory? = null

    fun drainLogicAndMainLooper() {
        shadowOf(context.mainLooper).idle()
        if (GenericUiThreading.isSplitThreadingEnabled) {
            val latch = CountDownLatch(1)
            GenericUiThreading.runOnLogic { latch.countDown() }
            val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(3)
            while (!latch.await(5, TimeUnit.MILLISECONDS) && System.nanoTime() < deadline) {
                shadowOf(context.mainLooper).idle()
            }
        }
        shadowOf(context.mainLooper).idle()
    }

    beforeEach {

        savedActiveFactory = GenericUI.activeFactory
        ShadowChoreographer.reset()
        Animator.cancelAllAnimations()
        Application.current?.dispose()
        context = RuntimeEnvironment.getApplication()
        AndroidViewHandle.activeContext = context
        AndroidPreferenceStoreImpl.applicationContext = context

    }

    afterEach {

        Animator.cancelAllAnimations()
        Application.current?.dispose()
        shadowOf(context.mainLooper).idle()
        ShadowChoreographer.reset()
        AndroidViewHandle.activeContext = null
        AndroidPreferenceStoreImpl.applicationContext = null
        GenericUI.activeFactory = savedActiveFactory

    }


    it("robolectricValueAnimatorAndChoreographerDriveProgressAndStopAtIdle") {

        val factory = AndroidNativeFactory(context)
        GenericUI.initialize(factory)

        val scheduler = factory.createAnimationScheduler() as AndroidAnimationNativeImpl
        expect(scheduler.getRefreshRateHz() > 0.0).toBe(true)
        expect(scheduler.isChoreographerFrameScheduled).toBe(false)

        val updates = mutableListOf<Float>()
        var completed = false
        var wasCancelled: Boolean? = null

        val handle = Animator.animateFloat(
            from = 0f,
            to = 100f,
            durationMs = 150,
            timingFunction = CssTimingFunction.LINEAR,
            onUpdate = { v -> updates.add(v) },
            onComplete = { cancelled ->
                completed = true
                wasCancelled = cancelled
            }
        )
        expect(handle.isRunning).toBe(true)

        shadowOf(context.mainLooper).idleFor(250, TimeUnit.MILLISECONDS)
        drainLogicAndMainLooper()
        expect(updates.isNotEmpty()).toBe(true)
        expect(completed).toBe(true)
        expect(wasCancelled).toEqual(false)
        expect(handle.isRunning).toBe(false)

        // Verify Choreographer VBlank lifecycle directly on AndroidAnimationNativeImpl
        var vblankTicks = 0
        val watcherId = scheduler.watchVBlank { _, _, _ -> vblankTicks++ }
        expect(scheduler.isChoreographerFrameScheduled).toBe(true)
        shadowOf(context.mainLooper).idleFor(60, TimeUnit.MILLISECONDS)
        expect(vblankTicks > 0).toBe(true)
        scheduler.unwatchVBlank(watcherId)
        expect(scheduler.isChoreographerFrameScheduled).toBe(false)
        val countAtUnwatch = vblankTicks
        shadowOf(context.mainLooper).idleFor(60, TimeUnit.MILLISECONDS)
        expect(vblankTicks).toEqual(countAtUnwatch)
        scheduler.dispose()

    }


    it("androidBaseNativeImplAnimatesOpacityAndTransformWithoutPrematureSnapAndRejectsUnhandledProps") {

        val impl = AndroidContainerImpl()
        val view = impl.nativeWidget.androidView
        expect(view).toBeNotNull(); if (view == null) throw AssertionError("Expected view to be non-null")
        impl.applyOpacityInternal(1f)
        expect(view.alpha).toEqual(1f)

        var opacityCompleted = false
        val handledOpacity = impl.runNativeTransition(
            property = "opacity",
            fromValue = "1.0",
            toValue = "0.0",
            spec = CssTransitionSpec(
                CssTransitionProperty.Property(CssProperty.OPACITY),
                CssLength.ms(160f),
                CssTimingFunction(0.4f, 0f, 0.2f, 1f),
                delay = CssLength.ms(40f)
            ),
            onComplete = { opacityCompleted = true }
        )
        expect(handledOpacity).toBe(true)

        // applyComponentStyle invokes applyOpacityInternal(target) immediately after runNativeTransition; must not snap view.alpha
        impl.applyOpacityInternal(0f)
        expect(kotlin.math.abs(view.alpha - 1f) <= 0.001f).toBe(true)

        var transformCompleted = false
        val handledTransform = impl.runNativeTransition(
            property = "transform",
            fromValue = "none",
            toValue = "translate(30px, 15px) scale(1.5, 1.5) rotate(45deg)",
            spec = CssTransitionSpec(CssTransitionProperty.Property(CssProperty.TRANSFORM), CssLength.ms(160f), CssTimingFunction.EASE_OUT),
            onComplete = { transformCompleted = true }
        )
        expect(handledTransform).toBe(true)

        // Unhandled properties must return false so CssTransitionController handles them
        expect(impl.runNativeTransition(
                property = "background-color",
                fromValue = "rgb(255, 0, 0)",
                toValue = "rgb(0, 0, 255)",
                spec = CssTransitionSpec(CssTransitionProperty.Property(CssProperty.BACKGROUND_COLOR), CssLength.ms(150f), CssTimingFunction.LINEAR),
                onComplete = {}
            )).toBe(false)

        shadowOf(context.mainLooper).idleFor(300, TimeUnit.MILLISECONDS)
        expect(opacityCompleted).toBe(true)
        expect(transformCompleted).toBe(true)
        expect(kotlin.math.abs((view.alpha) - (0f)) <= (0.01f)).toBe(true)
        expect(kotlin.math.abs((view.translationX) - (30f)) <= (0.5f)).toBe(true)
        expect(kotlin.math.abs((view.translationY) - (15f)) <= (0.5f)).toBe(true)
        expect(kotlin.math.abs((view.scaleX) - (1.5f)) <= (0.01f)).toBe(true)
        expect(kotlin.math.abs((view.rotation) - (45f)) <= (0.5f)).toBe(true)
        impl.dispose()

    }


    it("cssTransitionControllerFallsBackForNonNativePropertyWithAndroidFactory") {

        ShadowChoreographer.setPaused(true)
        val factory = AndroidNativeFactory(context)
        GenericUI.initialize(factory)

        val window = Window(title = "Android Fallback Test")
        val comp = Container()
        window.addChild(comp)
        try {
            window.show(factory)
            drainLogicAndMainLooper()

            comp.transitionController.updateTransitionCss("background-color 200ms linear")
            comp.transitionController.onStyleChanged(
                previous = ComputedStyle(backgroundColor = RgbaColor.RED),
                next = ComputedStyle(backgroundColor = RgbaColor.BLUE)
            )
            drainLogicAndMainLooper()
            expect(comp.transitionController.hasActiveSoftwareTransition("background-color")).toBe(true)

            Animator.advanceTimeBy(100.0)
            drainLogicAndMainLooper()
            val mid = comp.transitionController.currentFrameState.backgroundColor
            expect(mid).toBeNotNull(); if (mid == null) throw AssertionError("Expected non-null midpoint backgroundColor")
            val expectedMidR = (RgbaColor.RED.r + RgbaColor.BLUE.r) / 2
            val expectedMidB = (RgbaColor.RED.b + RgbaColor.BLUE.b) / 2
            expect(kotlin.math.abs(mid.r - expectedMidR) <= 25 && kotlin.math.abs(mid.b - expectedMidB) <= 25).toBe(true)

            Animator.flushAll()
            drainLogicAndMainLooper()
            expect(comp.transitionController.hasActiveSoftwareTransition("background-color")).toBe(false)
            expect(comp.transitionController.currentFrameState.backgroundColor).toEqual(RgbaColor.BLUE)
        } finally {
            Animator.cancelAllAnimations()
            try { comp.dispose() } catch (_: Throwable) {}
            try { window.close() } catch (_: Throwable) {}
            try { window.dispose() } catch (_: Throwable) {}
            shadowOf(context.mainLooper).idle()
        }

    }
    }
}

@JestSuite
val androidAnimationAndTransitionSuite: JestSuiteNode = MobileRobolectricJestSandbox.suite(
    name = "AndroidAnimationAndTransitionTest",
    providerClassName = AndroidAnimationAndTransitionTestProvider::class.java.name,
    sdk = 35
)
