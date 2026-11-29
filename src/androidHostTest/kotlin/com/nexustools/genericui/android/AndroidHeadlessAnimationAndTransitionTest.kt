package com.nexustools.genericui.android

import com.nexustools.genericui.animation.Animator
import com.nexustools.genericui.component.layout.Container
import com.nexustools.genericui.component.shell.Application
import com.nexustools.genericui.core.GenericUI
import com.nexustools.genericui.core.NativeFactory
import com.nexustools.genericui.style.css.CssLength
import com.nexustools.genericui.style.css.CssProperty
import com.nexustools.genericui.style.css.CssTransitionProperty
import com.nexustools.genericui.style.transition.CssTimingFunction
import com.nexustools.genericui.style.transition.CssTransitionSpec
import kotlin.math.abs
import com.nexustools.knode.jest.dsl.JestSuite
import com.nexustools.knode.jest.dsl.JestSuiteNode
import com.nexustools.knode.jest.dsl.jestSuite

@JestSuite
val androidHeadlessAnimationAndTransitionSuite: JestSuiteNode = jestSuite("AndroidHeadlessAnimationAndTransitionTest") {
    var savedActiveFactory: NativeFactory? = null

    beforeEach {

        savedActiveFactory = GenericUI.activeFactory
        Animator.cancelAllAnimations()
        Application.current?.dispose()
        AndroidViewHandle.activeContext = null
        AndroidPreferenceStoreImpl.applicationContext = null

    }

    afterEach {

        Animator.cancelAllAnimations()
        Application.current?.dispose()
        AndroidViewHandle.activeContext = null
        AndroidPreferenceStoreImpl.applicationContext = null
        GenericUI.activeFactory = savedActiveFactory

    }


    it("headlessAndroidFactoryProvidesAndroidAnimationNativeImplWithSafeVirtualClockFallback") {

        val factory = AndroidNativeFactory()
        val rawScheduler = factory.createAnimationScheduler()
        expect(rawScheduler is AndroidAnimationNativeImpl).toBe(true)
        val scheduler = rawScheduler as AndroidAnimationNativeImpl
        expect(scheduler.getRefreshRateHz()).toEqual(60.0)
        expect(scheduler.isChoreographerFrameScheduled).toBe(false)

        GenericUI.initialize(factory)
        val values = mutableListOf<Float>()
        var completed = false
        var wasCancelled: Boolean? = null

        val handle = Animator.animateFloat(
            from = 0f,
            to = 200f,
            durationMs = 200,
            timingFunction = CssTimingFunction.LINEAR,
            onUpdate = { v -> values.add(v) },
            onComplete = { cancelled ->
                completed = true
                wasCancelled = cancelled
            }
        )
        expect(handle.isRunning).toBe(true)

        Animator.advanceTimeBy(100.0)
        expect(values.isNotEmpty()).toBe(true)
        expect(abs(values.last() - 100f) < 0.05f).toBe(true)
        expect(completed).toBe(false)

        Animator.flushAll()
        expect(values.last()).toEqual(200f)
        expect(completed).toBe(true)
        expect(wasCancelled).toEqual(false)
        expect(handle.isRunning).toBe(false)
        scheduler.dispose()

    }


    it("headlessAndroidBaseNativeImplReturnsFalseWithoutAndroidView") {

        val impl = AndroidContainerImpl()
        val handled = impl.runNativeTransition(
            property = "opacity",
            fromValue = "1.0",
            toValue = "0.0",
            spec = CssTransitionSpec(CssTransitionProperty.Property(CssProperty.OPACITY), CssLength.ms(150f), CssTimingFunction.LINEAR),
            onComplete = {}
        )
        expect(handled).toBe(false)
        impl.dispose()

        val comp = Container()
        comp.transitionController.updateTransitionCss("opacity 200ms linear")
        comp.style.opacity = 1f
        comp.style.opacity = 0f
        expect(comp.transitionController.hasActiveSoftwareTransition("opacity")).toBe(true)

        Animator.advanceTimeBy(100.0)
        expect(abs(comp.transitionController.currentFrameState.opacity - 0.5f) < 0.05f).toBe(true)
        Animator.flushAll()
        expect(comp.transitionController.currentFrameState.opacity).toEqual(0f)
        comp.dispose()

    }
}
