@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package com.nexustools.genericui.ios

import com.nexustools.genericui.animation.Animator
import com.nexustools.genericui.component.layout.Container
import com.nexustools.genericui.component.shell.Application
import com.nexustools.genericui.component.shell.Window
import com.nexustools.genericui.core.GenericUI
import com.nexustools.genericui.core.NativeFactory
import com.nexustools.genericui.ipados.IpadosNativeFactory
import com.nexustools.genericui.style.color.RgbaColor
import com.nexustools.genericui.style.css.ComputedStyle
import com.nexustools.genericui.style.css.CssLength
import com.nexustools.genericui.style.css.CssTransitionProperty
import com.nexustools.genericui.style.transition.CssTimingFunction
import com.nexustools.genericui.style.transition.CssTransitionSpec
import com.nexustools.genericui.threading.GenericUiThreading
import kotlin.math.abs
import com.nexustools.knode.jest.dsl.JestSuite
import com.nexustools.knode.jest.dsl.JestSuiteNode
import com.nexustools.knode.jest.dsl.jestSuite

@JestSuite
val iosAnimationAndTransitionSuite: JestSuiteNode = jestSuite("IosAnimationAndTransitionTest") {
    var savedActiveFactory: NativeFactory? = null

    beforeEach {

        savedActiveFactory = GenericUI.activeFactory
        Animator.cancelAllAnimations()
        Application.current?.dispose()
        UikitEnvironment.registeredKeyWindow = null
        UikitEnvironment.registeredRootViewController = null

    }

    afterEach {

        Animator.cancelAllAnimations()
        GenericUiThreading.flushAllQueues()
        Application.current?.dispose()
        UikitEnvironment.registeredKeyWindow = null
        UikitEnvironment.registeredRootViewController = null
        GenericUI.activeFactory = savedActiveFactory

    }


    it("iosAndIpadosFactoriesProvideIosAnimationNativeImplWithDisplayLinkLifecycle") {

        val iosFactory = IosNativeFactory()
        val ipadosFactory = IpadosNativeFactory()

        val ipadosScheduler = ipadosFactory.createAnimationScheduler()
        expect(ipadosScheduler is IosAnimationNativeImpl).toBe(true)
        ipadosScheduler.dispose()

        GenericUI.initialize(iosFactory)
        val refreshHz = Animator.getRefreshRateHz()
        expect(refreshHz >= 60.0).toBe(true)

        val values = mutableListOf<Float>()
        var completed = false
        var wasCancelled: Boolean? = null

        val handle = Animator.animateFloat(
            from = 0f,
            to = 100f,
            durationMs = 200,
            timingFunction = CssTimingFunction.LINEAR,
            onUpdate = { v -> values.add(v) },
            onComplete = { cancelled ->
                completed = true
                wasCancelled = cancelled
            }
        )
        expect(handle.isRunning).toBe(true)

        val scheduler = iosFactory.createAnimationScheduler() as IosAnimationNativeImpl
        expect(scheduler.hasDisplayLink).toBe(false)
        expect(scheduler.isDisplayLinkPaused).toBe(true)

        val standaloneValues = mutableListOf<Float>()
        var standaloneDone = false
        scheduler.startAnimation(
            spec = com.nexustools.genericui.animation.AnimationSpec(
                durationMs = 200,
                timingFunction = CssTimingFunction.LINEAR
            ),
            onUpdate = { p -> standaloneValues.add(p) },
            onComplete = { cancelled -> standaloneDone = !cancelled }
        )
        expect(scheduler.hasDisplayLink).toBe(true)
        expect(scheduler.isDisplayLinkPaused).toBe(false)

        scheduler.dispatchNativeVBlankTimestampMsForTest(1000.0)
        scheduler.dispatchNativeVBlankTimestampMsForTest(1083.333)
        expect(standaloneValues.isNotEmpty()).toBe(true)
        expect(abs(standaloneValues.last() - 0.5f) < 0.05f).toBe(true)
        expect(standaloneDone).toBe(false)

        scheduler.dispatchNativeVBlankTimestampMsForTest(1250.0)
        expect(standaloneDone).toBe(true)
        expect(scheduler.isDisplayLinkPaused).toBe(true)

        scheduler.dispose()
        expect(scheduler.hasDisplayLink).toBe(false)

        // Drive Animator.activeScheduler via virtual clock in unit tests
        Animator.advanceTimeBy(100.0)
        GenericUiThreading.flushAllQueues()
        expect(values.isNotEmpty()).toBe(true)
        expect(abs(values.last() - 50f) < 0.05f).toBe(true)
        Animator.advanceTimeBy(100.0)
        GenericUiThreading.flushAllQueues()
        expect(values.last()).toEqual(100f)
        expect(completed).toBe(true)
        expect(wasCancelled).toEqual(false)

    }


    it("iosBaseNativeImplUsesPropertyAnimatorDoesNotSnapOpacityAndRejectsUnsupportedProps") {

        val styled = IosStyledContainerImpl()
        styled.applyOpacityInternal(1f)
        var opacityCompleted = false
        val opacityHandled = styled.runNativeTransition(
            property = "opacity",
            fromValue = "1.0",
            toValue = "0.0",
            spec = CssTransitionSpec(
                property = CssTransitionProperty.parse("opacity")!!,
                duration = CssLength.ms(150f),
                timingFunction = CssTimingFunction(0.4f, 0f, 0.2f, 1f),
                delay = CssLength.ms(50f)
            ),
            onComplete = { opacityCompleted = true }
        )
        expect(opacityHandled).toBe(true)

        // AbstractComponent calls applyOpacityInternal(target) right after starting native transition; must NOT snap during delay
        styled.applyOpacityInternal(0f)
        expect(styled.getOpacityInternal()).toEqual(1f)

        expect(styled.runNativeTransition(
                property = "transform",
                fromValue = "none",
                toValue = "translate(20px, 10px) scale(1.25, 1.25) rotate(45deg)",
                spec = CssTransitionSpec(CssTransitionProperty.parse("transform")!!, CssLength.ms(120f), CssTimingFunction.EASE_OUT),
                onComplete = {}
            )).toBe(true)
        expect(styled.runNativeTransition(
                property = "left",
                fromValue = "0px",
                toValue = "80px",
                spec = CssTransitionSpec(CssTransitionProperty.parse("left")!!, CssLength.ms(120f), CssTimingFunction.EASE_IN_OUT),
                onComplete = {}
            )).toBe(true)
        expect(styled.runNativeTransition(
                property = "background-color",
                fromValue = "rgb(255, 0, 0)",
                toValue = "rgba(0, 128, 255, 0.5)",
                spec = CssTransitionSpec(CssTransitionProperty.parse("background-color")!!, CssLength.ms(120f), CssTimingFunction.EASE),
                onComplete = {}
            )).toBe(true)

        // Unsupported properties must return false so CssTransitionController falls back to VBlank CADisplayLink
        expect(styled.runNativeTransition(
                property = "border-width",
                fromValue = "1px",
                toValue = "4px",
                spec = CssTransitionSpec(CssTransitionProperty.parse("border-width")!!, CssLength.ms(120f), CssTimingFunction.LINEAR),
                onComplete = {}
            )).toBe(false)
        expect(styled.runNativeTransition(
                property = "width",
                fromValue = "50%",
                toValue = "100%",
                spec = CssTransitionSpec(CssTransitionProperty.parse("width")!!, CssLength.ms(120f), CssTimingFunction.LINEAR),
                onComplete = {}
            )).toBe(false)

        val stdContainer = IosContainerImpl()
        expect(stdContainer.runNativeTransition(
                property = "background-color",
                fromValue = "rgb(255, 0, 0)",
                toValue = "rgb(0, 0, 255)",
                spec = CssTransitionSpec(CssTransitionProperty.parse("background-color")!!, CssLength.ms(120f), CssTimingFunction.LINEAR),
                onComplete = {}
            )).toBe(false)
        stdContainer.dispose()

        styled.dispose()
        expect(opacityCompleted).toBe(true)

    }


    it("cssTransitionControllerFallsBackToIosVBlankForNonNativeProperties") {

        val factory = IosNativeFactory()
        GenericUI.initialize(factory)

        val window = Window(title = "iOS Transition Fallback Test")
        val comp = Container()
        window.addChild(comp)
        window.show(factory)

        comp.transitionController.updateTransitionCss("background-color 200ms linear")
        comp.transitionController.onStyleChanged(
            previous = ComputedStyle(backgroundColor = RgbaColor.RED),
            next = ComputedStyle(backgroundColor = RgbaColor.BLUE)
        )
        expect(comp.transitionController.hasActiveSoftwareTransition("background-color")).toBe(true)

        Animator.advanceTimeBy(100.0)
        GenericUiThreading.flushAllQueues()
        val midBg = comp.transitionController.currentFrameState.backgroundColor
        // Bootstrap RgbaColor.RED (220,53,69) -> RgbaColor.BLUE (13,110,253) exact linear 50% midpoint is (117,82,161)
        expect(midBg != null && midBg.r in 114..120 && midBg.g in 79..85 && midBg.b in 158..164).toBe(true)

        Animator.advanceTimeBy(120.0)
        GenericUiThreading.flushAllQueues()
        expect(comp.transitionController.hasActiveSoftwareTransition("background-color")).toBe(false)
        expect(comp.transitionController.currentFrameState.backgroundColor).toEqual(RgbaColor.BLUE)

        window.close()
        window.dispose()

    }
}
