package com.nexustools.genericui.mobile

import com.nexustools.genericui.geometry.Point
import com.nexustools.genericui.mobile.gesture.MobileFlingPhysics
import com.nexustools.genericui.mobile.gesture.MobileGestureRecognizer
import com.nexustools.genericui.mobile.gesture.MobileGestureType
import com.nexustools.knode.jest.dsl.JestSuite
import com.nexustools.knode.jest.dsl.JestSuiteNode
import com.nexustools.knode.jest.dsl.jestSuite
import kotlin.math.abs

private data class RecordedGestureEvent(
    val type: MobileGestureType,
    val focal: Point,
    val dx: Float,
    val dy: Float,
    val scale: Float,
    val rotation: Float
)

@JestSuite
val mobileGestureAndPhysicsSuite: JestSuiteNode = jestSuite("MobileGestureAndPhysicsTest") {

    it("recognizesTapDoubleTapAndTimeoutReset") {
        val recognizer = MobileGestureRecognizer(
            touchSlopPx = 8f,
            edgeSwipeThresholdPx = 24f,
            doubleTapTimeoutMs = 300L,
            longPressTimeoutMs = 500L,
            minimumFlingVelocityPxPerSec = 250f
        )
        val events = mutableListOf<RecordedGestureEvent>()
        recognizer.onGestureDetected = { type, focal, dx, dy, scale, rot ->
            events.add(RecordedGestureEvent(type, focal, dx, dy, scale, rot))
        }

        // First tap
        recognizer.onPointerDown(0, 100f, 120f, 1000L)
        recognizer.onPointerUp(0, 102f, 122f, 1060L)
        expect(events.map { it.type }).toEqual(listOf(MobileGestureType.TAP))

        // Second tap within doubleTapTimeoutMs and touchSlopPx * 3 -> DOUBLE_TAP
        recognizer.onPointerDown(0, 104f, 123f, 1200L)
        recognizer.onPointerUp(0, 105f, 124f, 1240L)
        expect(events.map { it.type }).toEqual(listOf(MobileGestureType.TAP, MobileGestureType.DOUBLE_TAP))

        // Third tap immediately after double-tap -> resets and emits TAP again
        recognizer.onPointerDown(0, 105f, 124f, 1300L)
        recognizer.onPointerUp(0, 105f, 124f, 1340L)
        expect(events.last().type).toEqual(MobileGestureType.TAP)

        // Tap too far away -> TAP, not DOUBLE_TAP
        recognizer.onPointerDown(0, 220f, 220f, 1400L)
        recognizer.onPointerUp(0, 220f, 220f, 1430L)
        expect(events.last().type).toEqual(MobileGestureType.TAP)

        // Tap after timeout expired -> TAP
        recognizer.onPointerDown(0, 220f, 220f, 2000L)
        recognizer.onPointerUp(0, 220f, 220f, 2050L)
        expect(events.last().type).toEqual(MobileGestureType.TAP)
    }

    it("recognizesLongPressAcrossMoveUpStationaryAndManualTriggers") {
        val recognizer = MobileGestureRecognizer(touchSlopPx = 8f, longPressTimeoutMs = 500L)
        val detected = mutableListOf<MobileGestureType>()
        val longPressPoints = mutableListOf<Point>()
        recognizer.onGestureDetected = { type, _, _, _, _, _ -> detected.add(type) }
        recognizer.onLongPress = { x, y -> longPressPoints.add(Point(x, y)) }

        // 1. Long press triggered during stationary move past longPressTimeoutMs (fires once, not again on up)
        recognizer.onPointerDown(1, 50f, 60f, 100L)
        recognizer.onPointerMove(1, 51f, 61f, 400L) // < 500ms
        expect(detected.isEmpty()).toBe(true)
        recognizer.onPointerMove(1, 52f, 62f, 650L) // >= 500ms
        recognizer.onPointerUp(1, 52f, 62f, 700L)
        expect(detected).toEqual(listOf(MobileGestureType.LONG_PRESS))
        expect(longPressPoints).toEqual(listOf(Point(52f, 62f)))

        // 2. Long press triggered directly on pointerUp without move
        detected.clear()
        longPressPoints.clear()
        recognizer.onPointerDown(2, 80f, 90f, 1000L)
        recognizer.onPointerUp(2, 81f, 91f, 1550L)
        expect(detected).toEqual(listOf(MobileGestureType.LONG_PRESS))
        expect(longPressPoints).toEqual(listOf(Point(81f, 91f)))

        // 3. triggerLongPressIfStationary: active single stationary pointer -> triggers once; unknown/multi/panning -> ignored
        detected.clear()
        longPressPoints.clear()
        recognizer.triggerLongPressIfStationary(999)
        expect(detected.isEmpty()).toBe(true)

        recognizer.onPointerDown(3, 30f, 40f, 2000L)
        recognizer.triggerLongPressIfStationary(3)
        recognizer.triggerLongPressIfStationary(3) // second call ignored
        expect(detected).toEqual(listOf(MobileGestureType.LONG_PRESS))
        expect(longPressPoints).toEqual(listOf(Point(30f, 40f)))
        recognizer.onPointerUp(3, 30f, 40f, 2100L)

        // 4. Multi-pointer prevents triggerLongPressIfStationary
        detected.clear()
        recognizer.onPointerDown(4, 10f, 10f, 3000L)
        recognizer.onPointerDown(5, 40f, 10f, 3010L)
        recognizer.triggerLongPressIfStationary(4)
        expect(detected.isEmpty()).toBe(true)
        recognizer.reset()

        // 5. performLongPress direct helper
        detected.clear()
        longPressPoints.clear()
        recognizer.performLongPress(12f, 34f)
        expect(detected).toEqual(listOf(MobileGestureType.LONG_PRESS))
        expect(longPressPoints).toEqual(listOf(Point(12f, 34f)))
    }

    it("recognizesEdgeSwipeBackPanFlingAndSlowDragWithoutFling") {
        val recognizer = MobileGestureRecognizer(
            touchSlopPx = 8f,
            edgeSwipeThresholdPx = 24f,
            minimumFlingVelocityPxPerSec = 250f
        )
        val events = mutableListOf<RecordedGestureEvent>()
        recognizer.onGestureDetected = { type, focal, dx, dy, scale, rot ->
            events.add(RecordedGestureEvent(type, focal, dx, dy, scale, rot))
        }

        // Edge swipe from left edge (startX <= 24f and x - startX > touchSlopPx)
        recognizer.onPointerDown(0, 10f, 200f, 100L)
        recognizer.onPointerMove(0, 30f, 200f, 120L)
        expect(events.map { it.type }).toEqual(listOf(MobileGestureType.EDGE_SWIPE_BACK))
        // Subsequent move emits PAN, fast release emits FLING
        recognizer.onPointerMove(0, 80f, 200f, 140L)
        recognizer.onPointerUp(0, 80f, 200f, 145L)
        expect(events.map { it.type }).toEqual(
            listOf(MobileGestureType.EDGE_SWIPE_BACK, MobileGestureType.PAN, MobileGestureType.FLING)
        )
        expect(recognizer.lastVelocityX).toBeGreaterThan(250f)

        // Slow pan that does not meet minimumFlingVelocityPxPerSec -> PAN only, no FLING
        events.clear()
        recognizer.onPointerDown(0, 100f, 100f, 1000L)
        recognizer.onPointerMove(0, 120f, 105f, 2000L) // ~20 px/s
        recognizer.onPointerUp(0, 120f, 105f, 2010L)
        expect(events.map { it.type }).toEqual(listOf(MobileGestureType.PAN))
        expect(abs(recognizer.lastVelocityX) < 250f).toBe(true)

        // Unknown pointer move/up ignored cleanly, and reset() clears state
        events.clear()
        recognizer.onPointerMove(77, 50f, 50f, 3000L)
        recognizer.onPointerUp(77, 50f, 50f, 3010L)
        expect(events.isEmpty()).toBe(true)

        recognizer.onPointerDown(0, 100f, 100f, 4000L)
        recognizer.onPointerMove(0, 200f, 100f, 4010L)
        recognizer.reset()
        expect(recognizer.lastVelocityX).toBe(0f)
        expect(recognizer.lastVelocityY).toBe(0f)
    }

    it("recognizesMultiTouchPinchZoomAndTwoFingerRotation") {
        val recognizer = MobileGestureRecognizer()
        val events = mutableListOf<RecordedGestureEvent>()
        recognizer.onGestureDetected = { type, focal, dx, dy, scale, rot ->
            events.add(RecordedGestureEvent(type, focal, dx, dy, scale, rot))
        }

        // Two pointers horizontally 100px apart -> pinch zoom out + rotate
        recognizer.onPointerDown(0, 100f, 100f, 1000L)
        recognizer.onPointerDown(1, 200f, 100f, 1005L)

        // Move pointer 1 further right and down -> scale > 1 and rotation > 0.01 rad
        recognizer.onPointerMove(1, 250f, 160f, 1020L)
        expect(events.any { it.type == MobileGestureType.PINCH_ZOOM && it.scale > 1f }).toBe(true)
        expect(events.any { it.type == MobileGestureType.TWO_FINGER_ROTATE && abs(it.rotation) > 0.01f }).toBe(true)

        // Tiny radial expansion without rotation -> PINCH_ZOOM only (no TWO_FINGER_ROTATE)
        events.clear()
        val curAngleDx = 150f
        val curAngleDy = 60f
        recognizer.onPointerMove(1, 100f + curAngleDx * 1.2f, 100f + curAngleDy * 1.2f, 1040L)
        expect(events.any { it.type == MobileGestureType.PINCH_ZOOM }).toBe(true)
        expect(events.any { it.type == MobileGestureType.TWO_FINGER_ROTATE }).toBe(false)

        // Coincident pointers (initialPinchDistance <= 1f) fallback scale == 1f
        recognizer.reset()
        events.clear()
        recognizer.onPointerDown(0, 50f, 50f, 2000L)
        recognizer.onPointerDown(1, 50f, 50f, 2005L)
        recognizer.onPointerMove(1, 90f, 50f, 2020L)
        expect(events.first().type).toEqual(MobileGestureType.PINCH_ZOOM)
        expect(events.first().scale).toBe(1f)

        // Release one pointer while second stays down -> no single-pointer tap emitted yet
        events.clear()
        recognizer.onPointerUp(1, 90f, 50f, 2040L)
        expect(events.isEmpty()).toBe(true)
        recognizer.onPointerUp(0, 50f, 50f, 2050L)
        expect(events.map { it.type }).toEqual(listOf(MobileGestureType.TAP))
    }

    it("computesFlingDistanceDurationAndOverscrollSpringPhysics") {
        val physics = MobileFlingPhysics()

        // Stationary / sub-threshold velocity returns 0
        expect(physics.predictFlingDistancePx(0.5f)).toBe(0f)
        expect(physics.predictFlingDistancePx(-0.5f)).toBe(0f)
        expect(physics.predictFlingDurationMs(0.5f)).toBe(0)
        expect(physics.predictFlingDurationMs(-0.5f)).toBe(0)

        // Positive and negative velocities produce symmetric signed distances and positive durations
        val distPos = physics.predictFlingDistancePx(2400f, densityDpi = 160f)
        val distNeg = physics.predictFlingDistancePx(-2400f, densityDpi = 160f)
        expect(distPos).toBeGreaterThan(0f)
        expect(distNeg).toBeCloseTo(-distPos, 3)

        val durLow = physics.predictFlingDurationMs(1200f, densityDpi = 160f)
        val durHigh = physics.predictFlingDurationMs(4800f, densityDpi = 160f)
        expect(durLow).toBeGreaterThan(0)
        expect(durHigh).toBeGreaterThan(durLow)

        // Higher DPI scales deceleration proportionally
        val distHighDpi = physics.predictFlingDistancePx(2400f, densityDpi = 480f)
        expect(distHighDpi).toBeLessThan(distPos)

        // Overscroll spring: large displacement pulls back toward 0, tiny displacement snaps to (0, 0)
        val (pos1, vel1) = physics.stepOverscrollSpring(
            currentOverscrollPx = 120f,
            currentVelocityPxPerSec = 0f,
            deltaMs = 16.0
        )
        expect(pos1).toBeLessThan(120f)
        expect(vel1).toBeLessThan(0f)

        // Delta clamping works for extreme values (0.1ms -> 1ms, 500ms -> 50ms)
        val (posClampedSmall, _) = physics.stepOverscrollSpring(100f, 0f, 0.05)
        expect(posClampedSmall).toBeLessThan(100f)
        val (posClampedLarge, _) = physics.stepOverscrollSpring(100f, 0f, 500.0)
        expect(posClampedLarge).toBeLessThan(100f)

        // Settled near rest snaps cleanly to 0f to 0f
        val (settledPos, settledVel) = physics.stepOverscrollSpring(0.2f, 1.0f, 16.0)
        expect(settledPos).toBe(0f)
        expect(settledVel).toBe(0f)
    }
}
