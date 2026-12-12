package com.nexustools.genericui.android

import android.animation.ValueAnimator
import android.content.Context
import android.view.View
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
import com.nexustools.genericui.style.css.CssStyleSheet
import com.nexustools.genericui.style.css.CssTransitionProperty
import com.nexustools.genericui.style.transition.CssTimingFunction
import com.nexustools.genericui.style.transition.CssTransitionSpec
import com.nexustools.genericui.system.style.SystemCssAnimationController
import com.nexustools.genericui.threading.GenericUiThreading
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import com.nexustools.genericui.tests.android.AndroidHostTestKit
import com.nexustools.knode.jest.dsl.JestSuite
import com.nexustools.knode.jest.dsl.JestSuiteNode
import com.nexustools.knode.jest.dsl.jestSuite
import com.nexustools.knode.jest.dsl.expect

@JestSuite
val androidAnimationAndTransitionSuite: JestSuiteNode = jestSuite("AndroidAnimationAndTransitionTest") {
    lateinit var context: Context

    var savedActiveFactory: NativeFactory? = null

    fun drainLogicAndMainLooper() {
        AndroidHostTestKit.idleLooper(context.mainLooper)
        if (GenericUiThreading.isSplitThreadingEnabled) {
            val latch = CountDownLatch(1)
            GenericUiThreading.runOnLogic { latch.countDown() }
            val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(3)
            while (!latch.await(5, TimeUnit.MILLISECONDS) && System.nanoTime() < deadline) {
                AndroidHostTestKit.idleLooper(context.mainLooper)
            }
        }
        AndroidHostTestKit.idleLooper(context.mainLooper)
    }

    beforeEach {

        savedActiveFactory = GenericUI.activeFactory
        AndroidHostTestKit.resetChoreographer()
        Animator.cancelAllAnimations()
        Application.current?.dispose()
        context = AndroidHostTestKit.application()
        AndroidViewHandle.activeContext = context
        AndroidPreferenceStoreImpl.applicationContext = context

    }

    afterEach {

        Animator.cancelAllAnimations()
        Application.current?.dispose()
        AndroidHostTestKit.idleLooper(context.mainLooper)
        AndroidHostTestKit.resetChoreographer()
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

        AndroidHostTestKit.idleLooperFor(context.mainLooper, 250L)
        drainLogicAndMainLooper()
        expect(updates.isNotEmpty()).toBe(true)
        expect(completed).toBe(true)
        expect(wasCancelled).toEqual(false)
        expect(handle.isRunning).toBe(false)

        // Verify Choreographer VBlank lifecycle directly on AndroidAnimationNativeImpl
        var vblankTicks = 0
        val watcherId = scheduler.watchVBlank { _, _, _ -> vblankTicks++ }
        expect(scheduler.isChoreographerFrameScheduled).toBe(true)
        AndroidHostTestKit.idleLooperFor(context.mainLooper, 60L)
        expect(vblankTicks > 0).toBe(true)
        scheduler.unwatchVBlank(watcherId)
        expect(scheduler.isChoreographerFrameScheduled).toBe(false)
        val countAtUnwatch = vblankTicks
        AndroidHostTestKit.idleLooperFor(context.mainLooper, 60L)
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

        AndroidHostTestKit.idleLooperFor(context.mainLooper, 300L)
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

        AndroidHostTestKit.setChoreographerPaused(true)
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
            AndroidHostTestKit.idleLooper(context.mainLooper)
        }

    }

    it("nativeAndroidOpacityTransitionIsNotCancelledBySystemCssAnimationControllerAndFadesSmoothlyOutAndIn") {
        val prevScale = try {
            ValueAnimator::class.java.getMethod("getDurationScale").invoke(null) as? Float
        } catch (_: Throwable) {
            null
        }
        try {
            try {
                ValueAnimator::class.java.getMethod("setDurationScale", Float::class.javaPrimitiveType).invoke(null, 1.0f)
            } catch (_: Throwable) {}
            AndroidHostTestKit.setChoreographerPaused(true)

            val factory = AndroidNativeFactory(context)
            GenericUI.initialize(factory)

            val window = Window(title = "Android Overlay Fade Test")
            val host = Container()
            val overlay = Container().apply {
                addClass("overlay-fading-root")
            }
            host.addChild(overlay)
            window.setContent(host)

            try {
                window.show(factory)
                val css = CssStyleSheet.parse(
                    """
                    .overlay-fading-root { opacity: 1; transition: opacity 220ms ease-out; }
                    .overlay-fading-root.hidden { opacity: 0; transition: opacity 320ms ease-in; }
                    .overlay-fading-root.overlay-instant-fade { transition-duration: 0ms; }
                    """.trimIndent()
                )
                host.applyStyleSheet(css)
                drainLogicAndMainLooper()

                val impl = overlay.ensureNativeImpl() as AndroidBaseNativeImpl
                val view = impl.nativeWidget.androidView as View
                expect(kotlin.math.abs(view.alpha - 1f) <= 0.01f).toBe(true)

                // 1. Fade out: Android ObjectAnimator must run without SystemCssAnimationController cancelling it
                overlay.addClass("hidden")
                drainLogicAndMainLooper()
                expect(overlay.transitionController.hasActiveNativeTransition("opacity")).toBe(true)
                expect(SystemCssAnimationController.activeTrackCount()).toEqual(0)

                AndroidHostTestKit.idleLooperFor(context.mainLooper, 150L)
                drainLogicAndMainLooper()
                expect(view.alpha > 0.05f && view.alpha < 0.95f).toBe(true)

                AndroidHostTestKit.idleLooperFor(context.mainLooper, 300L)
                drainLogicAndMainLooper()
                expect(view.alpha <= 0.01f).toBe(true)
                expect(overlay.transitionController.hasActiveNativeTransition("opacity")).toBe(false)

                // 2. Fade in
                overlay.removeClass("hidden")
                drainLogicAndMainLooper()
                expect(overlay.transitionController.hasActiveNativeTransition("opacity")).toBe(true)
                expect(SystemCssAnimationController.activeTrackCount()).toEqual(0)

                AndroidHostTestKit.idleLooperFor(context.mainLooper, 100L)
                drainLogicAndMainLooper()
                expect(view.alpha > 0.05f && view.alpha < 0.95f).toBe(true)

                AndroidHostTestKit.idleLooperFor(context.mainLooper, 250L)
                drainLogicAndMainLooper()
                expect(view.alpha >= 0.99f).toBe(true)
                expect(overlay.transitionController.hasActiveNativeTransition("opacity")).toBe(false)

                // 3. Mid-fade reversal
                overlay.addClass("hidden")
                drainLogicAndMainLooper()
                AndroidHostTestKit.idleLooperFor(context.mainLooper, 100L)
                drainLogicAndMainLooper()
                expect(view.alpha < 0.95f).toBe(true)

                overlay.removeClass("hidden")
                drainLogicAndMainLooper()
                AndroidHostTestKit.idleLooperFor(context.mainLooper, 300L)
                drainLogicAndMainLooper()
                expect(view.alpha >= 0.99f).toBe(true)
                expect(overlay.transitionController.hasActiveNativeTransition("opacity")).toBe(false)

                // 4. Instant transition (transition-duration: 0ms)
                overlay.addClass("overlay-instant-fade")
                overlay.addClass("hidden")
                drainLogicAndMainLooper()
                expect(overlay.transitionController.hasActiveNativeTransition("opacity")).toBe(false)
                expect(view.alpha <= 0.01f).toBe(true)
            } finally {
                Animator.cancelAllAnimations()
                try { overlay.dispose() } catch (_: Throwable) {}
                try { host.dispose() } catch (_: Throwable) {}
                try { window.close() } catch (_: Throwable) {}
                try { window.dispose() } catch (_: Throwable) {}
                AndroidHostTestKit.idleLooper(context.mainLooper)
            }
        } finally {
            if (prevScale != null) {
                try {
                    ValueAnimator::class.java.getMethod("setDurationScale", Float::class.javaPrimitiveType).invoke(null, prevScale)
                } catch (_: Throwable) {}
            }
        }
    }
}
