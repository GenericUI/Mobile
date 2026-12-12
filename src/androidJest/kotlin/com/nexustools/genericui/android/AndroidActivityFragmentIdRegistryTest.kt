package com.nexustools.genericui.android

import com.nexustools.genericui.component.fragment.Fragment
import com.nexustools.knode.jest.dsl.JestSuite
import com.nexustools.knode.jest.dsl.JestSuiteNode
import com.nexustools.knode.jest.dsl.jestSuite

private class SampleVideoFragment : Fragment()
private class SampleVideoActivity : GenericUiFragmentActivity() {
    override fun createFragment(): Fragment = SampleVideoFragment()
}
private class FirstDupHolder {
    class SharedFragment : Fragment()
    class SharedActivity : GenericUiFragmentActivity() {
        override fun createFragment(): Fragment = SharedFragment()
    }
}
private class SecondDupHolder {
    class SharedFragment : Fragment()
    class SharedActivity : GenericUiFragmentActivity() {
        override fun createFragment(): Fragment = SharedFragment()
    }
}

@JestSuite
val androidActivityFragmentIdRegistrySuite: JestSuiteNode = jestSuite("AndroidActivityFragmentIdRegistryTest") {
    beforeEach {

        AndroidActivityRegistry.clear()

    }

    afterEach {

        AndroidActivityRegistry.clear()

    }


    it("registerFragmentId and resolveByFragmentId handle exact and unambiguous suffix matches") {

        AndroidActivityRegistry.registerFragmentId(
            fragmentId = "com.example.SampleVideoFragment",
            activityClass = SampleVideoActivity::class.java
        )

        expect(AndroidActivityRegistry.resolveByFragmentId("com.example.SampleVideoFragment")).toEqual(SampleVideoActivity::class.java)
        expect(AndroidActivityRegistry.resolveByFragmentId("SampleVideoFragment")).toEqual(SampleVideoActivity::class.java)
        expect(AndroidActivityRegistry.resolveByFragmentId("NonExistentFragment")).toBeNull()

        AndroidActivityRegistry.registerFragmentId(
            "com.a.SharedFragment",
            FirstDupHolder.SharedActivity::class.java
        )
        AndroidActivityRegistry.registerFragmentId(
            "com.b.SharedFragment",
            SecondDupHolder.SharedActivity::class.java
        )
        expect(AndroidActivityRegistry.resolveByFragmentId("SharedFragment")).toBeNull()
        expect(AndroidActivityRegistry.resolveByFragmentId("com.b.SharedFragment")).toEqual(SecondDupHolder.SharedActivity::class.java)

        AndroidActivityRegistry.clear()
        expect(AndroidActivityRegistry.resolveByFragmentId("com.example.SampleVideoFragment")).toBeNull()

    }
}
