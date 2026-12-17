package com.nexustools.genericui.android

import com.nexustools.genericui.component.action.Button
import com.nexustools.genericui.component.layout.VStack
import com.nexustools.genericui.component.shell.Application
import com.nexustools.genericui.component.typography.Text
import com.nexustools.genericui.core.GenericUI
import com.nexustools.knode.jest.dsl.JestSuite
import com.nexustools.knode.jest.dsl.JestSuiteNode
import com.nexustools.knode.jest.dsl.jestSuite

@JestSuite
val androidRealViewsSuite: JestSuiteNode = jestSuite("AndroidRealViewsTest") {

    it("runOnMainThreadAndViewHandleHierarchySyncInHostTests") {

        var executed = false
        AndroidViewHandle.runOnMainThread {
            executed = true
        }
        expect(executed).toBe(true)

        val parent = AndroidViewHandle("android.widget.LinearLayout")
        val child1 = AndroidViewHandle("android.widget.TextView")
        val child2 = AndroidViewHandle("android.widget.Button")

        parent.addChild(child1)
        parent.addChild(child2)
        expect(parent.children).toEqual(listOf(child1, child2))
        expect(child1.parentHandle === parent).toBe(true)
        expect(child2.parentHandle === parent).toBe(true)

        parent.clearChildren()
        expect(parent.children.isEmpty()).toBe(true)
        expect(child1.parentHandle).toBeNull()
        expect(child2.parentHandle).toBeNull()

        val appImpl = AndroidApplicationImpl()
        var invokeLaterRan = false
        appImpl.invokeLater {
            invokeLaterRan = true
        }
        expect(invokeLaterRan).toBe(true)
        expect(appImpl.pendingTasks.isEmpty()).toBe(true)

    }


    it("reparentingDetachedContainerRealizesAndAttachesGrandchildren") {

        val prevFactory = GenericUI.activeFactory
        val factory = AndroidNativeFactory()
        GenericUI.initialize(factory)
        var app: Application? = null
        try {

        val rootStack = VStack()
        val bodyContainer = VStack()
        val setupView = VStack()
        val chipsContainer = VStack()

        setupView.addChild(chipsContainer)
        bodyContainer.addChild(setupView)
        rootStack.addChild(bodyContainer)

        val appInstance = Application(initialContent = rootStack, title = "Reparent Test")
        app = appInstance
        appInstance.run(factory)

        val rootHandle = rootStack.nativeImpl?.nativeWidget as? AndroidViewHandle
        val bodyHandle = bodyContainer.nativeImpl?.nativeWidget as? AndroidViewHandle
        val setupHandle = setupView.nativeImpl?.nativeWidget as? AndroidViewHandle
        val chipsHandle = chipsContainer.nativeImpl?.nativeWidget as? AndroidViewHandle

        expect(rootHandle).toBeNotNull(); if (rootHandle == null) throw AssertionError("Expected rootHandle to be non-null")
        expect(bodyHandle).toBeNotNull(); if (bodyHandle == null) throw AssertionError("Expected bodyHandle to be non-null")
        expect(setupHandle).toBeNotNull(); if (setupHandle == null) throw AssertionError("Expected setupHandle to be non-null")
        expect(chipsHandle).toBeNotNull(); if (chipsHandle == null) throw AssertionError("Expected chipsHandle to be non-null")

        // Simulate background polling teardown & rebuild while detached from rootStack
        rootStack.clearChildren()
        expect(bodyContainer.parent).toBeNull()

        bodyContainer.clearChildren()
        expect(setupView.parent).toBeNull()

        chipsContainer.clearChildren()
        val newChip = Button("A92")
        val newLabel = Text("Normal Priority")
        chipsContainer.addChild(newChip)
        chipsContainer.addChild(newLabel)

        // While detached from rootStack/Window, new grandchildren are not yet realized
        expect(newChip.nativeImpl).toBeNull()
        expect(newLabel.nativeImpl).toBeNull()

        bodyContainer.addChild(setupView)
        // Re-attach bodyContainer to rootStack (which is connected to Window)
        rootStack.addChild(bodyContainer)

        // Grandchildren added while detached must now be realized and attached to chipsContainer's native handle
        expect(newChip.nativeImpl).toBeNotNull()
        expect(newLabel.nativeImpl).toBeNotNull()
        val reattachedChipsHandle = chipsContainer.nativeImpl?.nativeWidget as? AndroidViewHandle
        expect(reattachedChipsHandle).toBeNotNull()
        expect(reattachedChipsHandle?.children?.size).toEqual(2)
        expect(reattachedChipsHandle?.children?.get(0) === newChip.nativeImpl?.nativeWidget).toBe(true)
        expect(reattachedChipsHandle?.children?.get(1) === newLabel.nativeImpl?.nativeWidget).toBe(true)
        } finally {
            app?.dispose()
            GenericUI.activeFactory = prevFactory
        }

    }
}
