package com.nexustools.genericui.android

import android.content.Context
import android.view.MotionEvent
import android.view.View.MeasureSpec
import com.nexustools.genericui.component.shell.Application
import com.nexustools.genericui.core.GenericUI
import com.nexustools.genericui.event.PopupMouseCaptureManager
import com.nexustools.genericui.geometry.Rect
import com.nexustools.genericui.tests.android.AndroidHostTestKit
import com.nexustools.knode.jest.dsl.JestSuite
import com.nexustools.knode.jest.dsl.JestSuiteNode
import com.nexustools.knode.jest.dsl.expect
import com.nexustools.knode.jest.dsl.jestSuite

@JestSuite
val androidEventBubblingSuite: JestSuiteNode = jestSuite("AndroidEventBubblingTest") {
    lateinit var context: Context

    beforeEach {
        PopupMouseCaptureManager.clear()
        Application.current?.dispose()
        GenericUI.activeFactory = null
        context = AndroidHostTestKit.application()
        AndroidViewHandle.activeContext = context
        GenericUI.initialize(AndroidNativeFactory(context))
    }

    afterEach {
        PopupMouseCaptureManager.clear()
        Application.current?.dispose()
        GenericUI.activeFactory = null
        AndroidViewHandle.activeContext = null
    }

    describe("AndroidMotionEventDedup") {
        it("deduplicatesAndroidMotionEventAcrossChildAndAncestorOnTouchListeners") {
            val root = AndroidContainerImpl()
            val parent = AndroidContainerImpl()
            val child = AndroidBaseNativeImpl()

            parent.nativeWidget.bounds = Rect(10, 10, 180, 180)
            child.nativeWidget.bounds = Rect(5, 5, 80, 80)

            root.addChildNative(parent, -1)
            parent.addChildNative(child, -1)
            AndroidHostTestKit.idleLooper(context.mainLooper)

            val log = mutableListOf<String>()
            child.setOnPointerDown { ev -> log += "child:down(${ev.x},${ev.y})" }
            parent.setOnPointerDown { ev -> log += "parent:down(${ev.x},${ev.y})" }
            root.setOnPointerDown { ev -> log += "root:down(${ev.x},${ev.y})" }

            child.setOnPointerMove { log += "child:move" }
            parent.setOnPointerMove { log += "parent:move" }
            root.setOnPointerMove { log += "root:move" }

            child.setOnPointerUp { log += "child:up" }
            parent.setOnPointerUp { log += "parent:up" }
            root.setOnPointerUp { log += "root:up" }

            val rootView = root.nativeWidget.androidView!!
            val parentView = parent.nativeWidget.androidView!!
            val childView = child.nativeWidget.androidView!!
            rootView.measure(
                MeasureSpec.makeMeasureSpec(300, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(300, MeasureSpec.EXACTLY)
            )
            rootView.layout(0, 0, 300, 300)
            parentView.layout(10, 10, 190, 190)
            childView.layout(5, 5, 85, 85)

            // Dispatching the same MotionEvent through childView then parentView (simulating
            // Android ViewGroup fallback when child's OnTouchListener returns false) must bubble once.
            val downMotion = MotionEvent.obtain(100L, 100L, MotionEvent.ACTION_DOWN, 3f, 4f, 0)
            childView.dispatchTouchEvent(downMotion)
            parentView.dispatchTouchEvent(downMotion)
            downMotion.recycle()
            expect(log).toEqual(
                listOf(
                    "child:down(3.0,4.0)",
                    "parent:down(8.0,9.0)",
                    "root:down(18.0,19.0)"
                )
            )
            log.clear()

            val moveMotion = MotionEvent.obtain(100L, 116L, MotionEvent.ACTION_MOVE, 4f, 5f, 0)
            childView.dispatchTouchEvent(moveMotion)
            parentView.dispatchTouchEvent(moveMotion)
            moveMotion.recycle()
            expect(log).toEqual(listOf("child:move", "parent:move", "root:move"))
            log.clear()

            val upMotion = MotionEvent.obtain(100L, 132L, MotionEvent.ACTION_UP, 4f, 5f, 0)
            childView.dispatchTouchEvent(upMotion)
            parentView.dispatchTouchEvent(upMotion)
            upMotion.recycle()
            expect(log).toEqual(listOf("child:up", "parent:up", "root:up"))

            root.dispose()
        }

        it("interceptsPopupOnAndroidMotionEventDownOnceBeforeSubsequentMotionEventBubbles") {
            val root = AndroidContainerImpl()
            val parent = AndroidContainerImpl()
            val child = AndroidBaseNativeImpl()
            val popup = AndroidContainerImpl()

            root.addChildNative(parent, -1)
            parent.addChildNative(child, -1)
            AndroidHostTestKit.idleLooper(context.mainLooper)

            val log = mutableListOf<String>()
            child.setOnPointerDown { log += "child:down" }
            parent.setOnPointerDown { log += "parent:down" }

            var dismissed = 0
            PopupMouseCaptureManager.registerNativePopup(popup) {
                dismissed++
            }

            val childView = child.nativeWidget.androidView!!
            val interceptedDown = MotionEvent.obtain(200L, 200L, MotionEvent.ACTION_DOWN, 2f, 2f, 0)
            expect(childView.dispatchTouchEvent(interceptedDown)).toBe(true)
            interceptedDown.recycle()
            expect(dismissed).toEqual(1)
            expect(log).toEqual(emptyList<String>())

            val normalDown = MotionEvent.obtain(210L, 210L, MotionEvent.ACTION_DOWN, 3f, 4f, 0)
            childView.dispatchTouchEvent(normalDown)
            normalDown.recycle()
            expect(log).toEqual(listOf("child:down", "parent:down"))

            popup.dispose()
            root.dispose()
        }
    }
}
