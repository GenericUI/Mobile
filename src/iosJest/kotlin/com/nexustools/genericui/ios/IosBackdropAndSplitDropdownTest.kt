@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package com.nexustools.genericui.ios

import com.nexustools.genericui.component.layout.LayoutBackendTarget
import com.nexustools.genericui.enums.bootstrap.BootstrapType
import com.nexustools.genericui.enums.css.CssBorderStyle
import com.nexustools.genericui.style.bootstrap.ComponentBootstrap
import com.nexustools.genericui.style.color.RgbaColor
import com.nexustools.genericui.style.css.ComponentStyle
import com.nexustools.genericui.style.css.CssCornerRadii
import com.nexustools.genericui.style.css.CssFilter
import com.nexustools.genericui.style.css.CssLength
import com.nexustools.genericui.style.css.CssShadow
import com.nexustools.genericui.style.css.StyledVisualSpec
import com.nexustools.genericui.style.gradient.Gradient.GradientStop
import com.nexustools.genericui.style.gradient.Gradient.RadialGradient
import com.nexustools.genericui.style.gradient.Gradient.RadialGradientShape
import platform.CoreGraphics.CGRectMake
import platform.UIKit.UIView
import com.nexustools.knode.jest.dsl.JestSuite
import com.nexustools.knode.jest.dsl.JestSuiteNode
import com.nexustools.knode.jest.dsl.jestSuite

@JestSuite
val iosBackdropAndSplitDropdownSuite: JestSuiteNode = jestSuite("IosBackdropAndSplitDropdownTest") {

    it("uikitBackdropSwitchesBetweenNativeBlurAndCoreImageTenFunctionUnderlay") {

        val parent = UIView(frame = CGRectMake(0.0, 0.0, 200.0, 140.0))
        parent.backgroundColor = platform.UIKit.UIColor.blueColor
        val container = IosStyledContainerImpl(
            frame = CGRectMake(20.0, 20.0, 140.0, 90.0),
            layoutTarget = LayoutBackendTarget.IOS
        )
        parent.addSubview(container.nativeWidget.uiView)

        container.setStyledVisuals(
            StyledVisualSpec(
                backdropBlurPx = 12f,
                borderRadiusPx = 10f
            )
        )
        expect(container.backdropController.isActive).toBe(true)
        expect(container.backdropController.isUsingCoreImageUnderlay).toBe(true)

        container.setStyledVisuals(
            StyledVisualSpec(
                backgroundColor = RgbaColor(255, 255, 255, 48),
                backdropFilter = CssFilter(
                    blur = CssLength.px(8f),
                    grayscale = 0.75f,
                    contrast = 1.15f,
                    hueRotate = CssLength.deg(30f),
                    dropShadow = CssShadow.px(2f, 4f, 6f, color = RgbaColor(0, 0, 0, 160))
                ),
                borderRadiusPx = 10f
            )
        )
        expect(container.backdropController.isActive).toBe(true)
        expect(container.backdropController.isUsingCoreImageUnderlay).toBe(true)

        container.setStyledVisuals(StyledVisualSpec(backdropFilter = CssFilter.NONE))
        expect(container.backdropController.isActive).toBe(false)
        expect(container.backdropController.isUsingCoreImageUnderlay).toBe(false)
        container.dispose()

    }


    it("styledComponentAndButtonUseSharedVisualPolicyAndSurfaceChrome") {

        val styledComp = IosStyledComponentImpl(frame = CGRectMake(0.0, 0.0, 120.0, 60.0))
        styledComp.applyComponentBootstrap(ComponentBootstrap().apply { type = BootstrapType.DANGER })
        expect(styledComp.resolveCurrentVisuals().backgroundColor).toBeNull()

        val style = ComponentStyle().apply {
            borderRadius = CssCornerRadii.px(16, 4, 12, 8)
            borderColor = RgbaColor(255, 100, 50, 255)
            borderWidth = com.nexustools.genericui.style.css.CssEdgeLengths.all(CssLength.px(3f))
            borderStyle = CssBorderStyle.DASHED
        }
        styledComp.applyComponentStyle(style)
        val compSpec = styledComp.resolveCurrentVisuals()
        expect(compSpec.borderStyle).toEqual(CssBorderStyle.DASHED)
        expect(compSpec.borderWidthPx).toEqual(3f)
        expect(styledComp.nativeWidget.caLayer.sublayers?.firstOrNull()).toBeNotNull()
        styledComp.dispose()

        val styledBtn = IosStyledButtonImpl()
        styledBtn.applyComponentBootstrap(ComponentBootstrap().apply { type = BootstrapType.PRIMARY })
        expect(styledBtn.resolveCurrentVisuals().backgroundColor).toBeNotNull()
        styledBtn.setBaseVisuals(
            StyledVisualSpec(
                backgroundGradient = RadialGradient(
                    shape = RadialGradientShape.CIRCLE,
                    stops = listOf(
                        GradientStop(RgbaColor(255, 0, 128, 255), 0f),
                        GradientStop(RgbaColor(64, 0, 255, 255), 1f)
                    )
                )
            )
        )
        expect(styledBtn.resolveCurrentVisuals().backgroundGradient).toBeNotNull()
        styledBtn.dispose()

    }


    it("iosDropdownSupportsPrimaryActionForSplitDropdownButton") {

        val dropdown = IosDropdownImpl()
        dropdown.setLabel("Run")
        dropdown.setItems(listOf("debug" to "Debug", "release" to "Release"))
        expect(dropdown.button.showsMenuAsPrimaryAction).toBe(true)

        var primaryClicks = 0
        dropdown.setOnPrimaryAction { primaryClicks++ }
        expect(dropdown.button.showsMenuAsPrimaryAction).toBe(false)
        expect(dropdown.triggerPrimaryAction()).toBe(true)
        expect(primaryClicks).toEqual(1)

        dropdown.setOnPrimaryAction(null)
        expect(dropdown.button.showsMenuAsPrimaryAction).toBe(true)
        expect(dropdown.triggerPrimaryAction()).toBe(false)

    }
}
