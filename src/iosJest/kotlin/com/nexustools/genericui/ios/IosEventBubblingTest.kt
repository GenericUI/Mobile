@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package com.nexustools.genericui.ios

import com.nexustools.genericui.event.KeyEvent
import com.nexustools.genericui.event.PointerEvent
import com.nexustools.genericui.event.PopupMouseCaptureManager
import com.nexustools.genericui.event.WheelEvent
import com.nexustools.knode.jest.dsl.JestSuite
import com.nexustools.knode.jest.dsl.JestSuiteNode
import com.nexustools.knode.jest.dsl.expect
import com.nexustools.knode.jest.dsl.jestSuite
import platform.CoreGraphics.CGRectMake

@JestSuite
val iosEventBubblingSuite: JestSuiteNode = jestSuite("IosEventBubblingTest") {

    beforeEach {
        PopupMouseCaptureManager.clear()
    }

    afterEach {
        PopupMouseCaptureManager.clear()
    }

    describe("IosEventBubbling") {
        it("bubblesAllNineEventTypesThroughSuperviewHierarchyWithLocalizedCoordinates") {
            val root = IosContainerImpl(frame = CGRectMake(0.0, 0.0, 400.0, 400.0))
            val parent = IosContainerImpl(frame = CGRectMake(20.0, 30.0, 200.0, 200.0))
            val child = IosButtonImpl()
            child.nativeWidget.uiView.setFrame(CGRectMake(10.0, 15.0, 80.0, 40.0))

            root.addChildNative(parent, -1)
            parent.addChildNative(child, -1)

            val log = mutableListOf<String>()
            fun attach(impl: IosBaseNativeImpl, label: String) {
                impl.setOnPointerDown { ev ->
                    log += "$label:pointerdown(${ev.x},${ev.y},${ev.screenX},${ev.screenY})"
                }
                impl.setOnPointerMove { ev ->
                    log += "$label:pointermove(${ev.x},${ev.y},${ev.screenX},${ev.screenY})"
                }
                impl.setOnPointerUp { ev ->
                    log += "$label:pointerup(${ev.x},${ev.y},${ev.screenX},${ev.screenY})"
                }
                impl.setOnClick { log += "$label:click" }
                impl.setOnDoubleClick { log += "$label:dblclick" }
                impl.setOnContextMenu { ev ->
                    log += "$label:contextmenu(${ev.x},${ev.y},${ev.screenX},${ev.screenY})"
                }
                impl.setOnWheel { ev ->
                    log += "$label:wheel(${ev.x},${ev.y})"
                }
                impl.setOnKeyDown { ev ->
                    log += "$label:keydown(${ev.key})"
                }
                impl.setOnKeyUp { ev ->
                    log += "$label:keyup(${ev.key})"
                }
            }

            attach(child, "child")
            attach(parent, "parent")
            attach(root, "root")

            child.dispatchPointerDown(PointerEvent(x = 5f, y = 7f, screenX = 105f, screenY = 207f))
            expect(log).toEqual(
                listOf(
                    "child:pointerdown(5.0,7.0,105.0,207.0)",
                    "parent:pointerdown(15.0,22.0,105.0,207.0)",
                    "root:pointerdown(35.0,52.0,105.0,207.0)"
                )
            )
            log.clear()

            child.dispatchPointerMove(PointerEvent(x = 6f, y = 8f, screenX = 106f, screenY = 208f))
            expect(log).toEqual(
                listOf(
                    "child:pointermove(6.0,8.0,106.0,208.0)",
                    "parent:pointermove(16.0,23.0,106.0,208.0)",
                    "root:pointermove(36.0,53.0,106.0,208.0)"
                )
            )
            log.clear()

            child.dispatchPointerUp(PointerEvent(x = 5f, y = 7f, screenX = 105f, screenY = 207f))
            expect(log).toEqual(
                listOf(
                    "child:pointerup(5.0,7.0,105.0,207.0)",
                    "parent:pointerup(15.0,22.0,105.0,207.0)",
                    "root:pointerup(35.0,52.0,105.0,207.0)"
                )
            )
            log.clear()

            // Primary UIControl action bubbles click through UikitControlActionTarget
            child.controlActionTarget().handlePrimaryAction(null)
            expect(log).toEqual(listOf("child:click", "parent:click", "root:click"))
            log.clear()

            child.dispatchDoubleClick()
            expect(log).toEqual(listOf("child:dblclick", "parent:dblclick", "root:dblclick"))
            log.clear()

            child.dispatchContextMenu(PointerEvent(x = 4f, y = 6f, screenX = 104f, screenY = 206f, button = 2))
            expect(log).toEqual(
                listOf(
                    "child:contextmenu(4.0,6.0,104.0,206.0)",
                    "parent:contextmenu(14.0,21.0,104.0,206.0)",
                    "root:contextmenu(34.0,51.0,104.0,206.0)"
                )
            )
            log.clear()

            child.dispatchWheel(WheelEvent(x = 3f, y = 4f, deltaX = 0f, deltaY = -60f))
            expect(log).toEqual(
                listOf(
                    "child:wheel(3.0,4.0)",
                    "parent:wheel(13.0,19.0)",
                    "root:wheel(33.0,49.0)"
                )
            )
            log.clear()

            child.dispatchKeyDown(KeyEvent(key = "Space"))
            child.dispatchKeyUp(KeyEvent(key = "Space"))
            expect(log).toEqual(
                listOf(
                    "child:keydown(Space)", "parent:keydown(Space)", "root:keydown(Space)",
                    "child:keyup(Space)", "parent:keyup(Space)", "root:keyup(Space)"
                )
            )

            root.dispose()
        }

        it("haltsBubblingOnStopPropagationForPointerWheelAndKeyEvents") {
            val root = IosContainerImpl(frame = CGRectMake(0.0, 0.0, 300.0, 300.0))
            val parent = IosContainerImpl(frame = CGRectMake(10.0, 10.0, 150.0, 150.0))
            val child = IosStyledComponentImpl(frame = CGRectMake(5.0, 5.0, 50.0, 50.0))
            root.addChildNative(parent, -1)
            parent.addChildNative(child, -1)

            val log = mutableListOf<String>()
            child.setOnPointerDown { log += "child:down" }
            parent.setOnPointerDown { ev ->
                log += "parent:down"
                ev.stopPropagation()
            }
            root.setOnPointerDown { log += "root:down" }

            val pe = PointerEvent(x = 2f, y = 3f)
            expect(child.dispatchPointerDown(pe)).toBe(true)
            expect(pe.isPropagationStopped).toBe(true)
            expect(log).toEqual(listOf("child:down", "parent:down"))
            log.clear()

            child.setOnWheel { ev ->
                log += "child:wheel"
                ev.stopPropagation()
            }
            parent.setOnWheel { log += "parent:wheel" }
            root.setOnWheel { log += "root:wheel" }

            val we = WheelEvent(x = 1f, y = 2f, deltaX = 0f, deltaY = 10f)
            expect(child.dispatchWheel(we)).toBe(true)
            expect(we.isPropagationStopped).toBe(true)
            expect(log).toEqual(listOf("child:wheel"))
            log.clear()

            child.setOnKeyUp { log += "child:keyup" }
            parent.setOnKeyUp { ev ->
                log += "parent:keyup"
                ev.stopPropagation()
            }
            root.setOnKeyUp { log += "root:keyup" }

            val ke = KeyEvent(key = "Tab")
            expect(child.dispatchKeyUp(ke)).toBe(true)
            expect(ke.isPropagationStopped).toBe(true)
            expect(log).toEqual(listOf("child:keyup", "parent:keyup"))

            root.dispose()
        }

        it("keepsPointerEnterLeaveNonBubblingAndBubblesButtonClickEvenWithoutChildListener") {
            val root = IosContainerImpl(frame = CGRectMake(0.0, 0.0, 300.0, 300.0))
            val parent = IosContainerImpl(frame = CGRectMake(10.0, 10.0, 150.0, 150.0))
            val childBtn = IosButtonImpl()
            root.addChildNative(parent, -1)
            parent.addChildNative(childBtn, -1)

            val log = mutableListOf<String>()
            childBtn.setOnPointerEnter { log += "child:enter" }
            parent.setOnPointerEnter { log += "parent:enter" }
            root.setOnPointerEnter { log += "root:enter" }
            childBtn.setOnPointerLeave { log += "child:leave" }
            parent.setOnPointerLeave { log += "parent:leave" }
            root.setOnPointerLeave { log += "root:leave" }

            childBtn.dispatchPointerEnter(PointerEvent(x = 1f, y = 2f))
            childBtn.dispatchPointerLeave(PointerEvent(x = 1f, y = 2f))
            expect(log).toEqual(listOf("child:enter", "child:leave"))
            log.clear()

            parent.setOnClick { log += "parent:click" }
            root.setOnClick { log += "root:click" }
            childBtn.controlActionTarget().handlePrimaryAction(null)
            expect(log).toEqual(listOf("parent:click", "root:click"))

            root.dispose()
        }
    }
}
