package com.nexustools.genericui.android

import android.app.Activity
import android.content.Context
import android.graphics.Color
import android.graphics.Rect
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.View.MeasureSpec
import android.widget.FrameLayout
import android.widget.TextView
import com.nexustools.genericui.tests.android.AndroidHostTestKit
import com.nexustools.genericui.component.action.Button
import com.nexustools.genericui.component.form.TextField
import com.nexustools.genericui.component.layout.Container
import com.nexustools.genericui.component.layout.HStack
import com.nexustools.genericui.component.layout.Spacer
import com.nexustools.genericui.component.layout.VStack
import com.nexustools.genericui.component.lazy.LazyList
import com.nexustools.genericui.component.media.Image
import com.nexustools.genericui.component.shell.Application
import com.nexustools.genericui.component.shell.Window
import com.nexustools.genericui.component.surface.styled.StyledComponent
import com.nexustools.genericui.component.tabs.TabPosition
import com.nexustools.genericui.component.typography.Text
import com.nexustools.genericui.core.GenericUI
import com.nexustools.genericui.enums.bootstrap.BorderRadiusStyle
import com.nexustools.genericui.enums.bootstrap.BootstrapSize
import com.nexustools.genericui.enums.bootstrap.BootstrapType
import com.nexustools.genericui.enums.bootstrap.SpacingScale
import com.nexustools.genericui.enums.css.CssPosition
import com.nexustools.genericui.style.bootstrap.ComponentBootstrap
import com.nexustools.genericui.style.color.BootstrapColorPalette
import com.nexustools.genericui.style.color.RgbaColor
import com.nexustools.genericui.style.css.CssLength
import com.nexustools.genericui.style.theme.ThemeColorSet
import com.nexustools.genericui.style.theme.ThemeConfig
import com.nexustools.genericui.threading.GenericUiThreading
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import com.nexustools.knode.jest.dsl.JestSuite
import com.nexustools.knode.jest.dsl.JestSuiteNode
import com.nexustools.knode.jest.dsl.jestSuite
import com.nexustools.knode.jest.dsl.expect

@JestSuite
val androidCoreFixesSuite: JestSuiteNode = jestSuite("AndroidCoreFixesTest") {
    lateinit var context: Context

    beforeEach {

        Application.current?.dispose()
        GenericUI.activeFactory = null
        context = AndroidHostTestKit.application()
        AndroidViewHandle.activeContext = context
        AndroidPreferenceStoreImpl.applicationContext = context

    }

    afterEach {

        Application.current?.dispose()
        GenericUI.activeFactory = null
        GenericUI.defaultThemeConfig = ThemeConfig.DEFAULT
        AndroidViewHandle.activeContext = null
        AndroidPreferenceStoreImpl.applicationContext = null

    }


    it("lazyListRapidItemCountUpdatesAndRemovalsLeaveZeroZombieViews") {

        val factory = AndroidNativeFactory(context)
        GenericUI.initialize(factory)

        val lazyList = LazyList(estimatedItemExtentPx = 48f, overscanItems = 2)
        val root = VStack().apply {
            addChild(lazyList)
        }
        val window = Window(title = "LazyZombieTest")
        window.setContent(root)
        window.show(factory)
        AndroidHostTestKit.idleLooper(context.mainLooper)

        val lazyImpl = lazyList.nativeImpl as? AndroidLazyListImpl
        expect(lazyImpl).toBeNotNull(); if (lazyImpl == null) throw AssertionError("Expected lazyImpl to be non-null")
        val itemsHost = lazyImpl.nativeWidget.childHostViewGroup as? AndroidFlexContainerView
        expect(itemsHost).toBeNotNull(); if (itemsHost == null) throw AssertionError("Expected itemsHost to be non-null")

        // Rapidly replace items on the Android Logic thread before Main Looper drains
        GenericUiThreading.runOnLogic {
            lazyList.setItems(20, onLoadItem = { idx -> Button("Batch1-$idx") })
            lazyList.setItems(12, onLoadItem = { idx -> Button("Batch2-$idx") }, onUnloadItem = { _, c -> c.dispose() })
            lazyList.setItems(0, onLoadItem = { idx -> Button("Empty-$idx") })
            lazyList.setItems(4, onLoadItem = { idx -> Button("Final-$idx") }, onUnloadItem = { _, c -> c.dispose() })
        }
        AndroidHostTestKit.idleLooper(context.mainLooper)

        expect(lazyList.loadedItemCount).toEqual(4)
        expect(lazyImpl.nativeWidget.children.size).toEqual(4)
        expect(itemsHost.childCount).toEqual(4)
        for (i in 0 until itemsHost.childCount) {
            val btn = itemsHost.getChildAt(i) as? android.widget.TextView
            expect(btn).toBeNotNull(); if (btn == null) throw AssertionError("Expected btn to be non-null")
            expect(btn.text?.toString()).toEqual("Final-$i")
        }

        // Clearing back to 0 must sweep all rows cleanly with zero zombie views
        GenericUiThreading.runOnLogic {
            lazyList.setItems(0, onLoadItem = { idx -> Button("None-$idx") })
        }
        AndroidHostTestKit.idleLooper(context.mainLooper)

        expect(lazyList.loadedItemCount).toEqual(0)
        expect(lazyImpl.nativeWidget.children.size).toEqual(0)
        expect(itemsHost.childCount).toEqual(0)

        window.dispose()

    }


    it("hstackDefaultGapAndCustomGapsApplyToAndroidFlexContainerView") {

        val factory = AndroidNativeFactory(context)
        GenericUI.initialize(factory)

        val defaultHStack = HStack()
        val zeroHStack = HStack(0)
        val customHStack = HStack(20)
        val scaleHStack = HStack(SpacingScale.THREE)

        val container = VStack().apply {
            addChild(defaultHStack)
            addChild(zeroHStack)
            addChild(customHStack)
            addChild(scaleHStack)
        }
        val window = Window(title = "HStackGapTest")
        window.setContent(container)
        window.show(factory)
        AndroidHostTestKit.idleLooper(context.mainLooper)

        val defaultView = (defaultHStack.nativeImpl as? AndroidBaseNativeImpl)?.nativeWidget?.androidView as? AndroidFlexContainerView
        val zeroView = (zeroHStack.nativeImpl as? AndroidBaseNativeImpl)?.nativeWidget?.androidView as? AndroidFlexContainerView
        val customView = (customHStack.nativeImpl as? AndroidBaseNativeImpl)?.nativeWidget?.androidView as? AndroidFlexContainerView
        val scaleView = (scaleHStack.nativeImpl as? AndroidBaseNativeImpl)?.nativeWidget?.androidView as? AndroidFlexContainerView

        expect(defaultView).toBeNotNull(); if (defaultView == null) throw AssertionError("Expected defaultView to be non-null")
        expect(zeroView).toBeNotNull(); if (zeroView == null) throw AssertionError("Expected zeroView to be non-null")
        expect(customView).toBeNotNull(); if (customView == null) throw AssertionError("Expected customView to be non-null")
        expect(scaleView).toBeNotNull(); if (scaleView == null) throw AssertionError("Expected scaleView to be non-null")

        expect(defaultView.gapPx).toEqual(AndroidViewHandle.dpToPx(8))
        expect(zeroView.gapPx).toEqual(0)
        expect(customView.gapPx).toEqual(AndroidViewHandle.dpToPx(20))
        expect(scaleView.gapPx).toEqual(AndroidViewHandle.dpToPx(16))

        window.dispose()

    }


    it("dispatchToLogicFromBackgroundThreadPostsUiWorkToMainLooper") {

        val dispatcher = AndroidUiThreadDispatcherNativeImpl()
        val mainLooperThread = context.mainLooper.thread
        val uiExecutedThread = AtomicReference<Thread?>(null)
        val logicExecutedOnLogicThread = AtomicReference<Boolean?>(null)
        val logicReportedNotUiThread = AtomicReference<Boolean?>(null)
        val uiReportedUiThread = AtomicReference<Boolean?>(null)
        val bgDoneLatch = CountDownLatch(1)
        val bgFailure = AtomicReference<Throwable?>(null)

        Thread({
            try {
                dispatcher.dispatchToLogic {
                    logicExecutedOnLogicThread.set(dispatcher.isOnLogicThread())
                    logicReportedNotUiThread.set(!dispatcher.isOnUiThread())
                    dispatcher.dispatchToUi {
                        uiExecutedThread.set(Thread.currentThread())
                        uiReportedUiThread.set(dispatcher.isOnUiThread())
                    }
                }
                // Before Main Looper idles, UI callback must NOT have executed on the background thread
                expect(uiExecutedThread.get()).toBeNull()
            } catch (t: Throwable) {
                bgFailure.set(t)
            } finally {
                bgDoneLatch.countDown()
            }
        }, "Test-Bg-Coroutine-Thread").start()

        expect(bgDoneLatch.await(5, TimeUnit.SECONDS)).toBe(true)
        expect(bgFailure.get()).toBeNull()
        expect(logicExecutedOnLogicThread.get()).toEqual(true)
        expect(logicReportedNotUiThread.get()).toEqual(true)
        expect(uiExecutedThread.get()).toBeNull()

        AndroidHostTestKit.idleLooper(context.mainLooper)
        expect(uiExecutedThread.get()).toEqual(mainLooperThread)
        expect(uiReportedUiThread.get()).toEqual(true)

    }


    it("genuineMaterialTabLayoutAndUntintedNativeProgressBarInRobolectric") {

        val pb = AndroidProgressBarImpl()
        pb.setProgress(0.5f)
        pb.applyComponentBootstrap(ComponentBootstrap().apply { type = BootstrapType.DANGER })
        val nativePb = pb.nativeWidget.androidView as android.widget.ProgressBar
        expect(nativePb.progress).toEqual(500)
        expect(nativePb.progressTintList).toBeNull()
        expect(nativePb.indeterminateTintList).toBeNull()
        expect(nativePb.backgroundTintList).toBeNull()

        val sp = AndroidSpinnerImpl()
        sp.applyComponentBootstrap(ComponentBootstrap().apply { type = BootstrapType.PRIMARY })
        val nativeSp = sp.nativeWidget.androidView as android.widget.ProgressBar
        expect(nativeSp.indeterminateTintList).toBeNull()

        val tc = AndroidTabContainerImpl()
        tc.applyComponentBootstrap(ComponentBootstrap().apply { type = BootstrapType.DANGER })
        val matTabLayout = tc.tabLayout
        expect(matTabLayout).toBeNotNull(); if (matTabLayout == null) throw AssertionError("AndroidTabContainerImpl must use genuine Material TabLayout")
        expect(tc.nativeWidget.androidView?.backgroundTintList).toBeNull()

        val tab0 = AndroidTabImpl().apply { setTitleNative("Overview") }
        val tab1 = AndroidTabImpl().apply { setTitleNative("Settings") }
        val c0 = AndroidContainerImpl()
        val c1 = AndroidContainerImpl()
        var selectedCallbackIdx = -1
        tc.setOnTabSelected { idx -> selectedCallbackIdx = idx }
        tc.addTabNative(tab0, c0, -1)
        tc.addTabNative(tab1, c1, -1)
        expect(matTabLayout.tabCount).toEqual(2)
        expect(matTabLayout.getTabAt(0)?.text?.toString()).toEqual("Overview")
        expect(matTabLayout.getTabAt(1)?.text?.toString()).toEqual("Settings")

        matTabLayout.getTabAt(1)?.select()
        expect(tc.getSelectedTabIndex()).toEqual(1)
        expect(selectedCallbackIdx).toEqual(1)

        tc.setTabPositionNative(TabPosition.BOTTOM)
        val root = tc.nativeWidget.androidView as android.widget.LinearLayout
        expect(root.getChildAt(root.childCount - 1)).toEqual(matTabLayout)

        val dropdown = AndroidDropdownImpl()
        dropdown.setLabel("Filter")
        val dropdownBs = ComponentBootstrap().apply { type = BootstrapType.NONE }
        dropdown.applyComponentBootstrap(dropdownBs)
        AndroidHostTestKit.idleLooper(context.mainLooper)
        val dropdownView = dropdown.nativeWidget.androidView as? androidx.appcompat.widget.AppCompatButton
        expect(dropdownView).toBeNotNull(); if (dropdownView == null) throw AssertionError("Expected dropdownView to be non-null")
        expect(dropdownView.backgroundTintList).toBeNull()
        dropdownBs.type = BootstrapType.PRIMARY
        dropdown.applyComponentBootstrap(dropdownBs)
        AndroidHostTestKit.idleLooper(context.mainLooper)
        expect(dropdown.nativeWidget.attributes["useSystemControlAppearance"]).toEqual("true")
        expect(dropdown.nativeWidget.attributes["nativeButtonTinted"]).toBeNull()
        expect(dropdown.nativeWidget.attributes["offscreenSpriteTinted"]).toBeNull()
        expect(dropdown.nativeWidget.attributes["bootstrapTintColor"]).toBeNull()
        expect(dropdownView.backgroundTintList).toBeNull()

    }


    it("nativeAndroidButtonUsesBackgroundTintListAndRippleGradientDrawablesInRobolectric") {

        val customPrimary = RgbaColor(200, 40, 90, 255)
        val app = AndroidApplicationImpl()
        try {
            app.setThemeConfig(
                ThemeConfig(
                    lightColors = ThemeColorSet(primary = customPrimary),
                    darkColors = ThemeColorSet(primary = customPrimary)
                )
            )
            val btn = AndroidButtonImpl()
            btn.setText("Confirm")
            val bs = ComponentBootstrap().apply { type = BootstrapType.NONE }
            btn.applyComponentBootstrap(bs)
            AndroidHostTestKit.idleLooper(context.mainLooper)

            val btnView = (btn.nativeWidget.androidView as? androidx.appcompat.widget.AppCompatButton).also { expect(it).toBeNotNull() }!!
            val defaultBg = btnView.background
            expect(btnView.backgroundTintList).toBeNull()
            expect(btn.nativeWidget.attributes["useSystemControlAppearance"]).toEqual("true")
            expect(btn.nativeWidget.attributes["nativeButtonTinted"]).toBeNull()

            // Standard filled semantic button uses native backgroundTintList
            bs.type = BootstrapType.PRIMARY
            btn.applyComponentBootstrap(bs)
            AndroidHostTestKit.idleLooper(context.mainLooper)
            expect(btn.nativeWidget.attributes["useSystemControlAppearance"]).toEqual("false")
            expect(btn.nativeWidget.attributes["nativeButtonTinted"]).toEqual("true")
            val tintList = btnView.backgroundTintList
            expect(tintList).toBeNotNull(); if (tintList == null) throw AssertionError("Expected backgroundTintList to be non-null")
            expect(tintList.defaultColor).toEqual(customPrimary.toArgbInt())

            // Outlined pill button uses RippleDrawable wrapping GradientDrawable with transparent fill & rounded corners
            bs.outline = true
            bs.borderRadius = BorderRadiusStyle.PILL
            btn.applyComponentBootstrap(bs)
            AndroidHostTestKit.idleLooper(context.mainLooper)
            expect(btnView.backgroundTintList).toBeNull()
            val outlineRipple = (btnView.background as? RippleDrawable).also { expect(it).toBeNotNull() }!!
            val outlineShape = (outlineRipple.getDrawable(0) as? GradientDrawable).also { expect(it).toBeNotNull() }!!
            expect(outlineShape.color?.defaultColor).toEqual(Color.TRANSPARENT)
            expect(outlineShape.cornerRadius > 0f).toBe(true)
            expect(btnView.currentTextColor).toEqual(customPrimary.toArgbInt())

            // Filled pill button uses RippleDrawable wrapping filled rounded GradientDrawable
            bs.outline = false
            btn.applyComponentBootstrap(bs)
            AndroidHostTestKit.idleLooper(context.mainLooper)
            expect(btnView.backgroundTintList).toBeNull()
            val filledRipple = (btnView.background as? RippleDrawable).also { expect(it).toBeNotNull() }!!
            val filledShape = (filledRipple.getDrawable(0) as? GradientDrawable).also { expect(it).toBeNotNull() }!!
            expect(filledShape.color?.defaultColor).toEqual(customPrimary.toArgbInt())
            expect(filledShape.cornerRadius > 0f).toBe(true)

            // Link button uses transparent GradientDrawable inside RippleDrawable with primary text color
            bs.type = BootstrapType.LINK
            bs.borderRadius = null
            btn.applyComponentBootstrap(bs)
            AndroidHostTestKit.idleLooper(context.mainLooper)
            expect(btnView.backgroundTintList).toBeNull()
            val linkRipple = (btnView.background as? RippleDrawable).also { expect(it).toBeNotNull() }!!
            val linkShape = (linkRipple.getDrawable(0) as? GradientDrawable).also { expect(it).toBeNotNull() }!!
            expect(linkShape.color?.defaultColor).toEqual(Color.TRANSPARENT)
            expect(btnView.currentTextColor).toEqual(customPrimary.toArgbInt())

            // Reverting to NONE restores system control background and clears backgroundTintList
            bs.type = BootstrapType.NONE
            btn.applyComponentBootstrap(bs)
            AndroidHostTestKit.idleLooper(context.mainLooper)
            expect(btnView.backgroundTintList).toBeNull()
            expect(btn.nativeWidget.attributes["useSystemControlAppearance"]).toEqual("true")
            expect(btn.nativeWidget.attributes["nativeButtonTinted"]).toBeNull()
            expect(btnView.background !== linkRipple).toBe(true)
            if (defaultBg != null) {
                expect(btnView.background).toBeNotNull()
            }
        } finally {
            app.dispose()
        }

    }

    it("solidAndOutlinedButtonsShareZeroInsetPaddingAndMeasuredHeightOnAndroid") {
        val app = AndroidApplicationImpl()
        try {
            val sizes = listOf(BootstrapSize.SM, BootstrapSize.MD)
            for (sz in sizes) {
                val solid = AndroidButtonImpl().apply {
                    setText("Action")
                    applyComponentBootstrap(ComponentBootstrap().apply {
                        type = BootstrapType.SUCCESS
                        size = sz
                        outline = false
                    })
                }
                val defaultBtn = AndroidButtonImpl().apply {
                    setText("Action")
                    applyComponentBootstrap(ComponentBootstrap().apply {
                        type = BootstrapType.NONE
                        size = sz
                        outline = false
                    })
                }
                val outlined = AndroidButtonImpl().apply {
                    setText("Action")
                    applyComponentBootstrap(ComponentBootstrap().apply {
                        type = BootstrapType.PRIMARY
                        size = sz
                        outline = true
                    })
                }
                AndroidHostTestKit.idleLooper(context.mainLooper)
                val views = listOf(solid, defaultBtn, outlined).map {
                    (it.nativeWidget.androidView as TextView).also { tv ->
                        tv.measure(
                            MeasureSpec.makeMeasureSpec(1080, MeasureSpec.AT_MOST),
                            MeasureSpec.makeMeasureSpec(400, MeasureSpec.AT_MOST)
                        )
                    }
                }
                val (solidTv, defaultTv, outlinedTv) = views
                for (tv in views) {
                    val bgPad = Rect()
                    val hasBgPad = tv.background?.getPadding(bgPad) == true
                    if (hasBgPad) {
                        expect(bgPad.left).toEqual(0)
                        expect(bgPad.top).toEqual(0)
                        expect(bgPad.right).toEqual(0)
                        expect(bgPad.bottom).toEqual(0)
                    }
                }
                expect(solidTv.paddingLeft).toEqual(outlinedTv.paddingLeft)
                expect(solidTv.paddingTop).toEqual(outlinedTv.paddingTop)
                expect(solidTv.paddingRight).toEqual(outlinedTv.paddingRight)
                expect(solidTv.paddingBottom).toEqual(outlinedTv.paddingBottom)
                expect(defaultTv.paddingLeft).toEqual(outlinedTv.paddingLeft)
                expect(defaultTv.paddingTop).toEqual(outlinedTv.paddingTop)
                expect(solidTv.measuredHeight).toEqual(outlinedTv.measuredHeight)
                expect(defaultTv.measuredHeight).toEqual(outlinedTv.measuredHeight)
            }
        } finally {
            app.dispose()
        }
    }

    it("androidStyledComponentViewDoesNotExpandToContainerAtMostHeightAndSyncsExplicitHeight") {
        val factory = AndroidNativeFactory(context)
        GenericUI.activeFactory = factory
        val win = Window("StyledComponentMeasureTest")
        try {
            val container = Container().apply {
                style.width = CssLength.px(320)
                style.height = CssLength.px(16)
                style.position = CssPosition.RELATIVE
            }
            val progressLeaf = StyledComponent("styled-slider-progress").apply {
                style.position = CssPosition.ABSOLUTE
                style.left = CssLength.px(0)
                style.top = CssLength.percent(50f)
                style.height = CssLength.px(3)
                style.width = CssLength.percent(45f)
            }
            container.addChild(progressLeaf)
            win.addChild(container)
            win.show()
            AndroidHostTestKit.idleLooper(context.mainLooper)

            val containerView = (container.nativeImpl as AndroidBaseNativeImpl).nativeWidget.androidView as AndroidFlexContainerView
            val leafImpl = progressLeaf.nativeImpl as AndroidStyledComponentImpl
            val leafView = leafImpl.nativeWidget.androidView as View

            containerView.measure(
                MeasureSpec.makeMeasureSpec(320, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(16, MeasureSpec.EXACTLY)
            )
            containerView.layout(0, 0, 320, 16)
            expect(leafView.height).toEqual(3)

            // Even if lp.height ever drops to WRAP_CONTENT under AT_MOST(16), onMeasure must not expand to 16
            leafView.measure(
                MeasureSpec.makeMeasureSpec(144, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(16, MeasureSpec.AT_MOST)
            )
            expect(leafView.measuredHeight <= 1).toBe(true)

            // Updating width percentage must preserve explicit 3px height
            progressLeaf.style.width = CssLength.percent(72f)
            AndroidHostTestKit.idleLooper(context.mainLooper)
            containerView.measure(
                MeasureSpec.makeMeasureSpec(320, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(16, MeasureSpec.EXACTLY)
            )
            containerView.layout(0, 0, 320, 16)
            expect(leafView.height).toEqual(3)
            expect(leafView.width > 200).toBe(true)
        } finally {
            win.dispose()
        }
    }

    it("clearingContextMenuClearsLongClickableAfterSetOnLongClickListenerNullSoChildTapsReachParentRow") {
        val activityController = AndroidHostTestKit.buildActivity(Activity::class.java).setup()
        val activity = activityController.get()
        val factory = AndroidNativeFactory(activity)
        GenericUI.initialize(factory)

        var rowClicks = 0
        var contextMenuCount = 0

        val leftStack = HStack().apply {
            val icon = Image()
            val title = Text("The Expanse")
            val detail = Text("S2E4 • Godspeed")
            val textStack = VStack().apply {
                addChild(title)
                addChild(detail)
            }
            addChild(icon)
            addChild(textStack)
        }
        val spacer = Spacer.fill()
        val row = HStack().apply {
            onClick = { rowClicks++ }
            addChild(leftStack)
            addChild(spacer)
        }
        val contextTarget = Text("Right click target").apply {
            onContextMenu = { contextMenuCount++ }
        }
        val textField = TextField(value = "Hello")

        val root = VStack().apply {
            addChild(row)
            addChild(contextTarget)
            addChild(textField)
        }
        val window = Window(title = "LongClickClearTest")
        window.setContent(root)
        window.show(factory)
        AndroidHostTestKit.idleLooper(activity.mainLooper)

        try {
            // Re-sync components including explicit setOnContextMenu(null)
            row.children.forEach { it.onContextMenu = null }
            val textStack = leftStack.children[1] as VStack
            val titleComp = textStack.children[0] as Text
            val titleView = (titleComp.nativeImpl as AndroidBaseNativeImpl).nativeWidget.androidView!!
            val leftView = (leftStack.nativeImpl as AndroidBaseNativeImpl).nativeWidget.androidView!!
            val rowView = (row.nativeImpl as AndroidBaseNativeImpl).nativeWidget.androidView as AndroidFlexContainerView
            val textStackView = (textStack.nativeImpl as AndroidBaseNativeImpl).nativeWidget.androidView!!
            val spacerView = (spacer.nativeImpl as AndroidBaseNativeImpl).nativeWidget.androidView!!

            AndroidHostTestKit.idleLooper(activity.mainLooper)

            expect(rowView.isClickable).toBe(true)
            expect(leftView.isLongClickable).toBe(false)
            expect(leftView.isClickable).toBe(false)
            expect(textStackView.isLongClickable).toBe(false)
            expect(textStackView.isClickable).toBe(false)
            expect(titleView.isLongClickable).toBe(false)
            expect(titleView.isClickable).toBe(false)
            expect(spacerView.isLongClickable).toBe(false)

            // Attach rowView to Activity so Android AttachInfo is active (required for View.post(mPerformClick))
            val hostFrame = FrameLayout(activity)
            (rowView.parent as? android.view.ViewGroup)?.removeView(rowView)
            hostFrame.addView(rowView, FrameLayout.LayoutParams(800, 120))
            activity.setContentView(hostFrame)
            AndroidHostTestKit.idleLooper(activity.mainLooper)

            // Layout row & children so MotionEvent hit-testing targets the child Text view directly
            rowView.measure(
                MeasureSpec.makeMeasureSpec(800, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(120, MeasureSpec.EXACTLY)
            )
            rowView.layout(0, 0, 800, 120)

            val tapX = (leftView.left + textStackView.left + titleView.left + (titleView.width / 2f)).coerceAtLeast(10f)
            val tapY = (leftView.top + textStackView.top + titleView.top + (titleView.height / 2f)).coerceAtLeast(10f)
            val now = SystemClock.uptimeMillis()
            val down = MotionEvent.obtain(now, now, MotionEvent.ACTION_DOWN, tapX, tapY, 0)
            val up = MotionEvent.obtain(now, now + 25L, MotionEvent.ACTION_UP, tapX, tapY, 0)
            expect(rowView.dispatchTouchEvent(down)).toBe(true)
            expect(rowView.dispatchTouchEvent(up)).toBe(true)
            down.recycle()
            up.recycle()
            AndroidHostTestKit.idleLooper(activity.mainLooper)

            expect(rowClicks).toEqual(1)

            // Explicit onContextMenu must keep long-clickable = true, and clearing it restores false
            val ctxView = (contextTarget.nativeImpl as AndroidBaseNativeImpl).nativeWidget.androidView!!
            expect(ctxView.isLongClickable).toBe(true)
            ctxView.performLongClick()
            expect(contextMenuCount).toEqual(1)

            contextTarget.onContextMenu = null
            AndroidHostTestKit.idleLooper(activity.mainLooper)
            expect(ctxView.isLongClickable).toBe(false)

            // TextField preserves native long-clickable for selection/paste
            val inputView = (textField.nativeImpl as AndroidBaseNativeImpl).nativeWidget.androidView!!
            expect(inputView.isLongClickable).toBe(true)
        } finally {
            window.dispose()
            activityController.pause().stop().destroy()
        }
    }

    it("transparentOutlinedBadgeClearsBackgroundTintAndUsesWhiteStrokeAndText") {
        val activityController = AndroidHostTestKit.buildActivity(Activity::class.java).setup()
        val activity = activityController.get()
        val factory = AndroidNativeFactory(activity)
        GenericUI.initialize(factory)
        val win = Window("Badge Test")
        try {
            val host = VStack()
            val badge = com.nexustools.genericui.component.typography.Badge("4K", BootstrapType.NONE).apply {
                addClass("outlined-feature-badge")
            }
            host.addChild(badge)
            win.setContent(host)
            win.show(factory)
            val css = com.nexustools.genericui.style.css.CssStyleSheet.parse(
                """
                .outlined-feature-badge {
                    background-color: transparent;
                    border: 1px solid #ffffff;
                    color: #ffffff;
                }
                """.trimIndent()
            )
            host.applyStyleSheet(css)
            AndroidHostTestKit.idleLooper(activity.mainLooper)

            // Outside custom style engine, Badge ignores arbitrary CSS background/border/color overrides
            val tv = (badge.ensureNativeImpl() as AndroidTextImpl).nativeWidget.androidView as TextView
            val expectedNativeFg = BootstrapColorPalette.resolveForegroundOn(
                BootstrapType.PRIMARY,
                AndroidViewHandle.isDarkTheme()
            ).toArgbInt()
            expect(tv.backgroundTintList).toBeNull()
            expect(tv.currentTextColor).toEqual(expectedNativeFg)
            expect(tv.background is GradientDrawable).toBe(true)

            // Inside custom style engine (Alien), Badge honors full CSS overrides
            host.setAttribute("data-style-engine", "custom")
            badge.setAttribute("data-style-engine", "custom")
            host.applyStyleSheet(css)
            AndroidHostTestKit.idleLooper(activity.mainLooper)

            expect(tv.backgroundTintList).toBeNull()
            expect(tv.currentTextColor).toEqual(Color.WHITE)
            expect(tv.background is GradientDrawable).toBe(true)
        } finally {
            win.dispose()
            activityController.pause().stop().destroy()
        }
    }
}
