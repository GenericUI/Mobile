@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package com.nexustools.genericui.ios

import com.nexustools.genericui.enums.ui.ThemeMode
import com.nexustools.genericui.ios.UikitGeometryAndColorUtil.toUiColor
import com.nexustools.genericui.nativeimpl.form.SelectNativeImpl
import com.nexustools.genericui.style.theme.SystemThemeDetector
import com.nexustools.genericui.style.theme.ThemeConfig
import com.nexustools.genericui.threading.GenericUiThreading
import platform.CoreGraphics.CGRectMake
import platform.UIKit.NSLineBreakByTruncatingTail
import platform.UIKit.NSDirectionalEdgeInsetsMake
import platform.UIKit.UIAction
import platform.UIKit.UIButton
import platform.UIKit.UIButtonConfiguration
import platform.UIKit.UIButtonConfigurationCornerStyleDynamic
import platform.UIKit.UIButtonTypeSystem
import platform.UIKit.UIColor
import platform.UIKit.UIControlContentHorizontalAlignmentFill
import platform.UIKit.UIMenu
import platform.UIKit.UIMenuElementState
import platform.UIKit.labelColor
import platform.UIKit.secondarySystemBackgroundColor
import platform.UIKit.separatorColor

/**
 * Native UIKit pull-down `UIButton` + `UIMenu` picker implementation of [SelectNativeImpl].
 */
internal class IosSelectImpl(
    val button: UIButton = UIButton.buttonWithType(UIButtonTypeSystem).apply {
        setFrame(CGRectMake(0.0, 0.0, 160.0, 40.0))
    }
) : IosBaseNativeImpl(
    nativeWidget = UikitViewHandle(button),
    componentClassPrefix = "select"
), SelectNativeImpl<UikitViewHandle> {

    private var options: List<Pair<String, String>> = emptyList()
    private var selectedValue: String? = null
    private var selectionListener: ((String) -> Unit)? = null
    private val systemThemeListener: (ThemeMode) -> Unit = {
        UikitEnvironment.runOnUiKitMain {
            if (!isDisposed) rebuildSelectMenu()
        }
    }

    init {
        button.showsMenuAsPrimaryAction = true
        button.contentHorizontalAlignment = UIControlContentHorizontalAlignmentFill
        UikitViewLayoutRegistry.update(button) { it.copy(preferredHeightPt = 40.0) }
        SystemThemeDetector.addSystemThemeListener(systemThemeListener)
        rebuildSelectMenu()
    }

    override fun setOptions(options: List<Pair<String, String>>) {
        this.options = options
        if (selectedValue == null && options.isNotEmpty()) {
            selectedValue = options.first().first
        }
        rebuildSelectMenu()
    }

    override fun setSelectedValue(value: String?) {
        selectedValue = value
        rebuildSelectMenu()
    }

    override fun getSelectedValue(): String? = selectedValue

    override fun setOnSelectionChanged(listener: ((String) -> Unit)?) {
        selectionListener = listener
    }

    override fun onThemeChanged() {
        super<IosBaseNativeImpl>.onThemeChanged()
        rebuildSelectMenu()
    }

    override fun onStyleEngineModeChanged() {
        super.onStyleEngineModeChanged()
        rebuildSelectMenu()
    }

    override fun dispose() {
        SystemThemeDetector.removeSystemThemeListener(systemThemeListener)
        super.dispose()
    }

    private fun rebuildSelectMenu() {
        val currentTitle = options.firstOrNull { it.first == selectedValue }?.second
            ?: options.firstOrNull()?.second
            ?: "Select..."
        val isDark = UikitGeometryAndColorUtil.isDarkActive()
        val themeConfig = IosApplicationImpl.activeInstance?.getThemeConfig()?.takeIf { it != ThemeConfig.DEFAULT }
        val colors = themeConfig?.resolveEffectiveColors(isDark)
        val surfaceUiColor = colors?.surface?.toUiColor() ?: UIColor.secondarySystemBackgroundColor
        val labelUiColor = (colors?.onSurface ?: colors?.onBackground)?.toUiColor() ?: UIColor.labelColor
        val borderUiColor = if (colors != null) {
            labelUiColor.colorWithAlphaComponent(0.22)
        } else {
            UIColor.separatorColor
        }

        val useLiquidGlass = !isInCustomStyleEngineSubtree() &&
            UikitEnvironment.supportsLiquidGlassEffect() &&
            UikitEnvironment.supportsLiquidGlassButtonConfiguration()
        val config = if (useLiquidGlass) {
            UIButtonConfiguration.glassButtonConfiguration().apply {
                title = currentTitle
                titleLineBreakMode = NSLineBreakByTruncatingTail
                baseForegroundColor = labelUiColor
                cornerStyle = UIButtonConfigurationCornerStyleDynamic
                contentInsets = NSDirectionalEdgeInsetsMake(8.0, 12.0, 8.0, 12.0)
            }
        } else {
            UIButtonConfiguration.plainButtonConfiguration().apply {
                title = currentTitle
                titleLineBreakMode = NSLineBreakByTruncatingTail
                baseForegroundColor = labelUiColor
                contentInsets = NSDirectionalEdgeInsetsMake(8.0, 12.0, 8.0, 12.0)
                val bg = background
                bg.backgroundColor = surfaceUiColor
                bg.strokeColor = borderUiColor
                bg.strokeWidth = 1.0
                bg.cornerRadius = 8.0
                background = bg
            }
        }
        button.tintColor = labelUiColor
        button.configuration = config

        val actions = options.map { (optVal, optLabel) ->
            UIAction.actionWithTitle(
                title = optLabel,
                image = null,
                identifier = optVal,
                handler = { _ ->
                    selectedValue = optVal
                    rebuildSelectMenu()
                    val listener = selectionListener
                    if (listener != null) {
                        if (GenericUiThreading.isSplitThreadingEnabled && !GenericUiThreading.isOnLogicThread()) {
                            GenericUiThreading.runOnLogic { listener(optVal) }
                        } else {
                            listener(optVal)
                        }
                    }
                }
            ).apply {
                state = if (optVal == selectedValue) {
                    UIMenuElementState.UIMenuElementStateOn
                } else {
                    UIMenuElementState.UIMenuElementStateOff
                }
            }
        }
        button.menu = UIMenu.menuWithTitle(title = "", children = actions)
        button.changesSelectionAsPrimaryAction = actions.isNotEmpty()
        invalidateUikitLayoutHierarchy(button)
    }
}
