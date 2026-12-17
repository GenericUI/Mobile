@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package com.nexustools.genericui.ios

import com.nexustools.genericui.component.tabs.TabBarStyle
import com.nexustools.genericui.component.tabs.TabIconPlacement
import com.nexustools.genericui.component.tabs.TabPosition
import com.nexustools.genericui.core.NativeImpl
import com.nexustools.genericui.enums.bootstrap.AlignItems
import com.nexustools.genericui.enums.bootstrap.BootstrapType
import com.nexustools.genericui.enums.bootstrap.FlexDirection
import com.nexustools.genericui.enums.bootstrap.OverflowBehavior
import com.nexustools.genericui.enums.css.CssPosition
import com.nexustools.genericui.enums.system.BackendTarget
import com.nexustools.genericui.enums.ui.ThemeMode
import com.nexustools.genericui.geometry.Size
import com.nexustools.genericui.ios.UikitGeometryAndColorUtil.toUiColor
import com.nexustools.genericui.nativeimpl.tabs.TabContainerNativeImpl
import com.nexustools.genericui.nativeimpl.tabs.TabNativeImpl
import com.nexustools.genericui.style.color.BootstrapColorPalette
import com.nexustools.genericui.style.css.CssLength
import com.nexustools.genericui.style.theme.SystemThemeDetector
import com.nexustools.genericui.style.theme.ThemeConfig
import kotlinx.cinterop.CValue
import kotlinx.cinterop.useContents
import platform.CoreGraphics.CGRect
import platform.CoreGraphics.CGRectMake
import platform.CoreGraphics.CGSize
import platform.CoreGraphics.CGSizeMake
import platform.Foundation.NSAttributedString
import platform.Foundation.create
import platform.QuartzCore.kCACornerCurveContinuous
import platform.UIKit.NSFontAttributeName
import platform.UIKit.NSLineBreakByTruncatingTail
import platform.UIKit.NSDirectionalEdgeInsetsMake
import platform.UIKit.NSDirectionalRectEdgeLeading
import platform.UIKit.NSDirectionalRectEdgeTop
import platform.UIKit.UIBlurEffect
import platform.UIKit.UIBlurEffectStyle
import platform.UIKit.UIButton
import platform.UIKit.UIButtonConfiguration
import platform.UIKit.UIControlEventTouchUpInside
import platform.UIKit.UIControlEventValueChanged
import platform.UIKit.UIColor
import platform.UIKit.UICornerConfiguration
import platform.UIKit.UICornerRadius
import platform.UIKit.UIFont
import platform.UIKit.UIFontWeightRegular
import platform.UIKit.UIFontWeightSemibold
import platform.UIKit.UIGlassEffect
import platform.UIKit.UIGlassEffectStyle
import platform.UIKit.UISegmentedControl
import platform.UIKit.UITabBar
import platform.UIKit.UITabBarItem
import platform.UIKit.UIView
import platform.UIKit.UIViewAutoresizingFlexibleHeight
import platform.UIKit.UIViewAutoresizingFlexibleWidth
import platform.UIKit.UIVisualEffectView
import platform.UIKit.secondaryLabelColor
import platform.UIKit.separatorColor
import kotlin.math.abs
import kotlin.math.max

internal fun applyTabGlassOverlayMetadata(
    sub: UIView,
    topPt: Double,
    bottomPt: Double,
    leftPt: Double,
    rightPt: Double
): Boolean {
    val subMeta = UikitViewLayoutRegistry.get(sub)
    val subImpl = IosBaseNativeImpl.resolveImplForView(sub)
    val isDirectUnderscroll = subImpl?.participatesInGlassUnderscroll == true
    val overlayChanged = if (isDirectUnderscroll) {
        abs(subMeta.autoGlassContentInsetTopPt - topPt) > 0.25 ||
            abs(subMeta.autoGlassContentInsetBottomPt - bottomPt) > 0.25 ||
            abs(subMeta.autoGlassContentInsetLeftPt - leftPt) > 0.25 ||
            abs(subMeta.autoGlassContentInsetRightPt - rightPt) > 0.25 ||
            subMeta.inheritedGlassOverlayTopPt != 0.0 ||
            subMeta.inheritedGlassOverlayBottomPt != 0.0 ||
            subMeta.inheritedGlassOverlayLeftPt != 0.0 ||
            subMeta.inheritedGlassOverlayRightPt != 0.0
    } else {
        abs(subMeta.inheritedGlassOverlayTopPt - topPt) > 0.25 ||
            abs(subMeta.inheritedGlassOverlayBottomPt - bottomPt) > 0.25 ||
            abs(subMeta.inheritedGlassOverlayLeftPt - leftPt) > 0.25 ||
            abs(subMeta.inheritedGlassOverlayRightPt - rightPt) > 0.25 ||
            subMeta.autoGlassContentInsetTopPt != 0.0 ||
            subMeta.autoGlassContentInsetBottomPt != 0.0 ||
            subMeta.autoGlassContentInsetLeftPt != 0.0 ||
            subMeta.autoGlassContentInsetRightPt != 0.0
    }
    if (overlayChanged) {
        UikitViewLayoutRegistry.update(sub) {
            if (isDirectUnderscroll) {
                it.copy(
                    inheritedGlassOverlayTopPt = 0.0,
                    inheritedGlassOverlayBottomPt = 0.0,
                    inheritedGlassOverlayLeftPt = 0.0,
                    inheritedGlassOverlayRightPt = 0.0,
                    autoGlassContentInsetTopPt = topPt,
                    autoGlassContentInsetBottomPt = bottomPt,
                    autoGlassContentInsetLeftPt = leftPt,
                    autoGlassContentInsetRightPt = rightPt
                )
            } else {
                it.copy(
                    inheritedGlassOverlayTopPt = topPt,
                    inheritedGlassOverlayBottomPt = bottomPt,
                    inheritedGlassOverlayLeftPt = leftPt,
                    inheritedGlassOverlayRightPt = rightPt,
                    autoGlassContentInsetTopPt = 0.0,
                    autoGlassContentInsetBottomPt = 0.0,
                    autoGlassContentInsetLeftPt = 0.0,
                    autoGlassContentInsetRightPt = 0.0
                )
            }
        }
    }
    if (isDirectUnderscroll) {
        subImpl?.syncGlassContentInsetsIfNeeded()
    }
    return overlayChanged
}

internal class UikitTabContentHostView(
    frame: CValue<CGRect>
) : UIView(frame = frame) {
    override fun sizeThatFits(size: CValue<CGSize>): CValue<CGSize> {
        val visible = subviews.filterIsInstance<UIView>().firstOrNull { !it.hidden }
            ?: return CGSizeMake(0.0, 0.0)
        return visible.sizeThatFits(size)
    }

    override fun layoutSubviews() {
        super.layoutSubviews()
        val hostBounds = bounds
        val (bw, bh) = hostBounds.useContents { size.width to size.height }
        if (bw <= 0.0 && bh <= 0.0) return
        val hostMeta = UikitViewLayoutRegistry.get(this)
        val inheritTop = hostMeta.inheritedGlassOverlayTopPt
        val inheritBottom = hostMeta.inheritedGlassOverlayBottomPt
        val inheritLeft = hostMeta.inheritedGlassOverlayLeftPt
        val inheritRight = hostMeta.inheritedGlassOverlayRightPt
        for (sub in subviews.filterIsInstance<UIView>()) {
            if (sub.hidden) continue
            val overlayChanged = applyTabGlassOverlayMetadata(
                sub = sub,
                topPt = inheritTop,
                bottomPt = inheritBottom,
                leftPt = inheritLeft,
                rightPt = inheritRight
            )
            val changed = sub.frame.useContents {
                abs(origin.x) > 0.25 || abs(origin.y) > 0.25 ||
                    abs(size.width - bw) > 0.25 || abs(size.height - bh) > 0.25
            }
            if (changed || overlayChanged) {
                if (changed) {
                    sub.setFrame(hostBounds)
                }
                sub.setNeedsLayout()
                sub.layoutIfNeeded()
                val subImpl = IosBaseNativeImpl.resolveImplForView(sub)
                if (subImpl?.participatesInGlassUnderscroll == true) {
                    subImpl.syncGlassContentInsetsIfNeeded()
                }
            }
        }
    }
}

/**
 * Native UIKit tab bar + content switcher implementing [TabContainerNativeImpl].
 *
 * - Defaults to [TabPosition.BOTTOM] on [BackendTarget.IOS] using a genuine floating Liquid Glass
 *   `UITabBar` + `UITabBarItem`s (with 24pt template icons), and [TabPosition.TOP] on [BackendTarget.IPadOS].
 * - Uses native `UISegmentedControl` (Liquid Glass on 26+) for top text tabs and a
 *   `UIVisualEffectView(UIGlassEffect)` bar for top icon+label / closable tabs.
 * - On iOS/iPadOS 26+, layers `tabContentHost` full-bounds underneath floating Liquid Glass bars
 *   and propagates automatic glass overlay insets down to scrollable content.
 */
internal class IosTabContainerImpl(
    val backendTarget: BackendTarget = BackendTarget.IOS
) : IosBaseContainerNativeImpl(
    nativeWidget = UikitViewHandle(
        UikitFlexContainerView(CGRectMake(0.0, 0.0, 360.0, 420.0)).apply {
            flexDirection = FlexDirection.COLUMN
            alignItems = AlignItems.STRETCH
        }
    ),
    componentClassPrefix = "tab-container"
), TabContainerNativeImpl<UikitViewHandle> {

    private data class TabSlot(
        val tabImpl: IosTabImpl?,
        val contentImpl: NativeImpl<*>?,
        val isButtonTab: Boolean
    )

    val bottomTabBar: UITabBar = UITabBar(frame = CGRectMake(0.0, 0.0, 390.0, BOTTOM_TAB_BAR_MIN_HEIGHT_PT)).apply {
        hidden = true
    }
    private val defaultBottomTabBarTintColor: platform.UIKit.UIColor = bottomTabBar.tintColor
    val segmentedControl: UISegmentedControl = UISegmentedControl(frame = CGRectMake(0.0, 0.0, 360.0, SEGMENTED_HEIGHT_PT))
    val richTabBarContainer: UikitFlexContainerView = UikitFlexContainerView(CGRectMake(0.0, 0.0, 360.0, 56.0)).apply {
        flexDirection = FlexDirection.COLUMN
        alignItems = AlignItems.STRETCH
        backgroundColor = UIColor.clearColor
        hidden = true
    }
    private val richTabEffectView: UIVisualEffectView = UIVisualEffectView(effect = null).apply {
        userInteractionEnabled = false
        autoresizingMask = UIViewAutoresizingFlexibleWidth or UIViewAutoresizingFlexibleHeight
        layer.zPosition = -1000.0
        if (UikitEnvironment.supportsLiquidGlassEffect()) {
            cornerConfiguration = UICornerConfiguration.configurationWithRadius(
                UICornerRadius.fixedRadius(RICH_TAB_CORNER_RADIUS_PT)
            )
            layer.cornerRadius = 0.0
            clipsToBounds = false
        } else {
            layer.cornerRadius = RICH_TAB_CORNER_RADIUS_PT
            layer.cornerCurve = kCACornerCurveContinuous
            clipsToBounds = true
        }
    }
    private val richTabButtonsRow: UikitFlexContainerView = UikitFlexContainerView(CGRectMake(0.0, 0.0, 360.0, 55.0)).apply {
        flexDirection = FlexDirection.ROW
        alignItems = AlignItems.STRETCH
        backgroundColor = UIColor.clearColor
    }
    private val richTabSeparator: UIView = UIView(frame = CGRectMake(0.0, 0.0, 360.0, 0.5)).apply {
        backgroundColor = UIColor.separatorColor
    }
    val tabContentHost: UIView = UikitTabContentHostView(frame = CGRectMake(0.0, 0.0, 360.0, 388.0))
    private val segmentTarget = UikitControlActionTarget(segmentedControl)
    private var bottomTabBarItems: List<UITabBarItem> = emptyList()
    private val bottomTabBarDelegate = UikitTabBarDelegate { index ->
        handleTabSlotClicked(index, fromSegment = false, fromBottomTabBar = true)
    }
    private val richTabTargets = mutableListOf<UikitControlActionTarget>()
    private val richTabButtons = mutableListOf<UIButton>()
    private val richTabIndicators = mutableListOf<UIView>()
    private val systemThemeListener: (ThemeMode) -> Unit = {
        UikitEnvironment.runOnUiKitMain {
            if (!isDisposed) rebuildTabBar()
        }
    }

    private val slots = mutableListOf<TabSlot>()
    private var selectedIndex: Int = -1
    private var tabPosition: TabPosition = if (backendTarget == BackendTarget.IOS) TabPosition.BOTTOM else TabPosition.TOP
    private var tabBarStyle: TabBarStyle = TabBarStyle.TABS
    private var fullWidthTabs: Boolean = false
    private var suppressSegmentEvent: Boolean = false
    private var isUpdatingTabLayoutOrder: Boolean = false
    private var lastParentOverlayTopPt: Double = 0.0
    private var lastParentOverlayBottomPt: Double = 0.0
    private var lastParentOverlayLeftPt: Double = 0.0
    private var lastParentOverlayRightPt: Double = 0.0
    private var onTabSelectedListener: ((Int) -> Unit)? = null
    private var onTabCloseRequestedListener: ((Int) -> Boolean)? = null

    override val defaultTabPosition: TabPosition
        get() = if (backendTarget == BackendTarget.IOS) TabPosition.BOTTOM else TabPosition.TOP

    override val defaultTabBarStyle: TabBarStyle
        get() = TabBarStyle.TABS

    override val supportsNativeFadeTransition: Boolean = true

    init {
        richTabBarContainer.insertSubview(richTabEffectView, atIndex = 0L)
        richTabBarContainer.backdropChromeView = richTabEffectView
        richTabBarContainer.addManagedChild(richTabButtonsRow)
        richTabBarContainer.addManagedChild(richTabSeparator)
        UikitViewLayoutRegistry.update(richTabButtonsRow) {
            it.copy(fillMaxWidth = true, flexGrow = 1f, flexShrink = 1f)
        }
        UikitViewLayoutRegistry.update(richTabSeparator) {
            it.copy(fillMaxWidth = true, preferredHeightPt = 0.5, flexGrow = 0f, flexShrink = 0f, zIndex = 5)
        }
        richTabButtonsRow.onLayoutSubviewsCallback = {
            syncRichTabIndicatorFrames()
        }

        val host = uiView as UikitFlexContainerView
        host.addManagedChild(tabContentHost)
        host.addManagedChild(segmentedControl)
        host.addManagedChild(richTabBarContainer)
        host.addManagedChild(bottomTabBar)

        bottomTabBar.delegate = bottomTabBarDelegate
        segmentedControl.addTarget(
            target = segmentTarget,
            action = UikitControlActionTarget.SEL_VALUE_CHANGED,
            forControlEvents = UIControlEventValueChanged
        )
        segmentTarget.onValueChanged = {
            if (!suppressSegmentEvent) {
                val idx = segmentedControl.selectedSegmentIndex.toInt()
                handleTabSlotClicked(idx, fromSegment = true, fromBottomTabBar = false)
            }
        }
        SystemThemeDetector.addSystemThemeListener(systemThemeListener)
        UikitViewLayoutRegistry.update(host) {
            it.copy(position = CssPosition.RELATIVE)
        }
        host.onLayoutSubviewsCallback = {
            val hostMeta = UikitViewLayoutRegistry.get(host)
            if (!isUpdatingTabLayoutOrder &&
                (abs(hostMeta.inheritedGlassOverlayTopPt - lastParentOverlayTopPt) > 0.25 ||
                    abs(hostMeta.inheritedGlassOverlayBottomPt - lastParentOverlayBottomPt) > 0.25 ||
                    abs(hostMeta.inheritedGlassOverlayLeftPt - lastParentOverlayLeftPt) > 0.25 ||
                    abs(hostMeta.inheritedGlassOverlayRightPt - lastParentOverlayRightPt) > 0.25)
            ) {
                updateTabLayoutOrder(rebuildBar = false)
            }
        }
        updateTabLayoutOrder()
    }

    private fun handleTabSlotClicked(idx: Int, fromSegment: Boolean, fromBottomTabBar: Boolean) {
        if (idx !in slots.indices) return
        val slot = slots[idx]
        if (slot.isButtonTab) {
            onTabSelectedListener?.invoke(idx)
            if (fromSegment) {
                suppressSegmentEvent = true
                try {
                    segmentedControl.selectedSegmentIndex =
                        if (selectedIndex in slots.indices) selectedIndex.toLong() else NO_SEGMENT_INDEX
                } finally {
                    suppressSegmentEvent = false
                }
            }
            if (fromBottomTabBar) {
                bottomTabBar.selectedItem = bottomTabBarItems.getOrNull(selectedIndex)
            }
        } else {
            setSelectedTabIndex(idx, fadeTransition = true)
            onTabSelectedListener?.invoke(idx)
        }
    }

    private fun useRichTabBar(): Boolean {
        if (tabPosition != TabPosition.TOP) return false
        return slots.any { slot ->
            val t = slot.tabImpl ?: return@any false
            t.hasIcon() || t.isClosable() || t.hasCustomHeader() || t.currentTitle().length > 10
        }
    }

    private fun resolvedRichBarHeightPt(): Double {
        val hasTopOrBottomIconTitle = slots.any { slot ->
            val t = slot.tabImpl ?: return@any false
            t.hasIcon() && t.currentTitle().isNotEmpty() &&
                t.currentIconPlacement() == TabIconPlacement.TOP
        }
        return if (hasTopOrBottomIconTitle) 58.0 else 44.0
    }

    private fun resolvedBottomTabBarHeightPt(): Double {
        val hostW = uiView.bounds.useContents { size.width }.takeIf { it > 0.0 } ?: 390.0
        val fitted = bottomTabBar.sizeThatFits(CGSizeMake(hostW, UIKIT_UNBOUNDED_MEASURE_PT)).useContents { height }
        return max(BOTTOM_TAB_BAR_MIN_HEIGHT_PT, fitted).coerceAtMost(88.0)
    }

    override fun contentContainerView(): UIView = tabContentHost

    override fun addChildNative(childImpl: NativeImpl<*>, index: Int) {
        if (childImpl is TabNativeImpl<*>) return
        super.addChildNative(childImpl, index)
    }

    override fun applyPreferredSizeInternal(size: Size?) {
        super.applyPreferredSizeInternal(size)
        updateTabLayoutOrder()
        syncSelectedTabContent(fadeTransition = false)
    }

    override fun addTabNative(tabImpl: TabNativeImpl<*>, contentImpl: NativeImpl<*>, index: Int) {
        val iosTab = tabImpl as? IosTabImpl
        val insertIdx = if (index < 0 || index > slots.size) slots.size else index
        slots.add(insertIdx, TabSlot(iosTab, contentImpl, isButtonTab = false))
        wireTabCallbacks(iosTab)
        (contentImpl.nativeWidget as? UikitViewHandle)?.uiView?.let { contentView ->
            contentView.hidden = true
            tabContentHost.addSubview(contentView)
        }
        if (selectedIndex < 0) {
            selectedIndex = 0
        }
        updateTabLayoutOrder()
        setSelectedTabIndex(selectedIndex, fadeTransition = false)
    }

    override fun addButtonTabNative(tabImpl: TabNativeImpl<*>, index: Int) {
        val iosTab = tabImpl as? IosTabImpl
        val insertIdx = if (index < 0 || index > slots.size) slots.size else index
        slots.add(insertIdx, TabSlot(iosTab, null, isButtonTab = true))
        wireTabCallbacks(iosTab)
        updateTabLayoutOrder()
    }

    override fun addTabNative(title: String, contentImpl: NativeImpl<*>, index: Int) {
        val tab = IosTabImpl(closable = false).apply {
            setTitleNative(title)
        }
        addTabNative(tab, contentImpl, index)
    }

    override fun updateTabNative(index: Int, tabImpl: TabNativeImpl<*>) {
        if (index !in slots.indices) return
        val existing = slots[index]
        existing.tabImpl?.onTabUpdated = null
        val iosTab = tabImpl as? IosTabImpl
        slots[index] = existing.copy(tabImpl = iosTab)
        wireTabCallbacks(iosTab)
        updateTabLayoutOrder()
    }

    override fun removeTabNative(index: Int) {
        if (index !in slots.indices) return
        val removed = slots.removeAt(index)
        removed.tabImpl?.onTabUpdated = null
        removed.tabImpl?.nativeWidget?.uiView?.removeFromSuperview()
        (removed.contentImpl?.nativeWidget as? UikitViewHandle)?.uiView?.removeFromSuperview()
        if (slots.isEmpty()) {
            selectedIndex = -1
        } else if (selectedIndex >= slots.size) {
            selectedIndex = slots.lastIndex
        }
        updateTabLayoutOrder()
        if (selectedIndex in slots.indices) {
            for ((i, item) in slots.withIndex()) {
                item.tabImpl?.setSelectedNative(i == selectedIndex)
            }
            syncSelectedTabContent(fadeTransition = false)
        }
    }

    override fun setTabTitleNative(index: Int, title: String) {
        slots.getOrNull(index)?.tabImpl?.setTitleNative(title)
    }

    override fun setTabPositionNative(position: TabPosition) {
        if (tabPosition == position) return
        tabPosition = position
        updateTabLayoutOrder()
    }

    override fun setTabBarStyleNative(style: TabBarStyle) {
        tabBarStyle = style
    }

    override fun setFullWidthTabsNative(fullWidth: Boolean) {
        fullWidthTabs = fullWidth
        rebuildTabBar()
    }

    override fun onThemeChanged() {
        super<IosBaseContainerNativeImpl>.onThemeChanged()
        if (!isDisposed) {
            rebuildTabBar()
        }
    }

    override fun onStyleEngineModeChanged() {
        super.onStyleEngineModeChanged()
        if (!isDisposed) {
            updateTabLayoutOrder(rebuildBar = true)
        }
    }

    override fun setSelectedTabIndex(index: Int, fadeTransition: Boolean) {
        if (index !in slots.indices) return
        val slot = slots[index]
        if (slot.isButtonTab) return
        selectedIndex = index
        suppressSegmentEvent = true
        try {
            segmentedControl.selectedSegmentIndex = index.toLong()
        } finally {
            suppressSegmentEvent = false
        }
        bottomTabBar.selectedItem = bottomTabBarItems.getOrNull(index)
        for ((i, item) in slots.withIndex()) {
            item.tabImpl?.setSelectedNative(i == index)
        }
        updateRichTabButtonStyles()
        syncSelectedTabContent(fadeTransition)
    }

    override fun getSelectedTabIndex(): Int = selectedIndex

    override fun setOnTabSelected(listener: ((Int) -> Unit)?) {
        onTabSelectedListener = listener
    }

    override fun setOnTabCloseRequested(listener: ((Int) -> Boolean)?) {
        onTabCloseRequestedListener = listener
    }

    private fun wireTabCallbacks(tab: IosTabImpl?) {
        tab ?: return
        tab.onTabUpdated = { rebuildTabBar() }
        tab.onSelectTabRequested = {
            val idx = slots.indexOfFirst { it.tabImpl === tab }
            if (idx >= 0) {
                setSelectedTabIndex(idx, fadeTransition = true)
                onTabSelectedListener?.invoke(idx)
            }
        }
        tab.setOnCloseClicked {
            val idx = slots.indexOfFirst { it.tabImpl === tab }
            if (idx >= 0 && onTabCloseRequestedListener?.invoke(idx) != false) {
                removeTabNative(idx)
            }
        }
    }

    private fun rebuildTabBar() {
        val isBottom = tabPosition == TabPosition.BOTTOM
        val rich = useRichTabBar()
        val wasBottom = !bottomTabBar.hidden
        val wasRich = !richTabBarContainer.hidden

        bottomTabBar.hidden = !isBottom
        segmentedControl.hidden = isBottom || rich
        richTabBarContainer.hidden = isBottom || !rich

        if (isBottom) {
            rebuildBottomTabBar()
            clearRichTabButtons()
        } else {
            rebuildSegmentedControl()
            if (rich) {
                UikitViewLayoutRegistry.update(richTabBarContainer) {
                    it.copy(preferredHeightPt = resolvedRichBarHeightPt())
                }
                rebuildRichTabButtons()
            } else {
                clearRichTabButtons()
            }
        }
        if (!isUpdatingTabLayoutOrder && (wasBottom != isBottom || wasRich != rich)) {
            updateTabLayoutOrder(rebuildBar = false)
            updateRichTabButtonStylesIfNeeded(isBottom, rich)
            return
        }
    }

    private fun updateRichTabButtonStylesIfNeeded(isBottom: Boolean, rich: Boolean) {
        if (!isBottom && rich) {
            updateRichTabButtonStyles()
        }
    }

    private fun clearRichTabButtons() {
        for (btn in richTabButtons) {
            UikitViewLayoutRegistry.remove(btn)
            richTabButtonsRow.removeManagedChild(btn)
        }
        richTabButtons.clear()
        richTabIndicators.clear()
        richTabTargets.clear()
    }

    private fun rebuildBottomTabBar() {
        val isDark = UikitGeometryAndColorUtil.isDarkActive()
        val themeConfig = IosApplicationImpl.activeInstance?.getThemeConfig()?.takeIf { it != ThemeConfig.DEFAULT }
        if (themeConfig != null) {
            bottomTabBar.tintColor = BootstrapColorPalette
                .resolveColor(BootstrapType.PRIMARY, isDark, themeConfig)
                .toUiColor()
        } else {
            bottomTabBar.tintColor = defaultBottomTabBarTintColor
        }

        val built = slots.mapIndexed { idx, slot ->
            val tab = slot.tabImpl
            val rawTitle = tab?.currentTitle().orEmpty()
            val title = buildString {
                if (tab?.isPinned() == true) append("\uD83D\uDCCC ")
                if (tab?.isDirty() == true) append("\u2022 ")
                append(rawTitle)
            }
            val iconImage = tab?.resolvedTabBarUiImage(24.0)
            UITabBarItem(title = title, image = iconImage, tag = idx.toLong()).apply {
                badgeValue = tab?.currentBadgeText()
            }
        }
        bottomTabBarItems = built
        bottomTabBar.setItems(built, animated = false)
        bottomTabBar.selectedItem = if (selectedIndex in built.indices && !slots[selectedIndex].isButtonTab) {
            built[selectedIndex]
        } else {
            null
        }
    }

    private fun rebuildRichTabButtons() {
        clearRichTabButtons()

        richTabButtonsRow.setOverflowPolicy(
            if (fullWidthTabs) OverflowBehavior.VISIBLE else OverflowBehavior.AUTO,
            OverflowBehavior.CLIP
        )

        for ((idx, _) in slots.withIndex()) {
            val btn = UIButton(frame = CGRectMake(0.0, 0.0, 80.0, 54.0))
            val target = UikitControlActionTarget(btn)
            btn.addTarget(
                target = target,
                action = UikitControlActionTarget.SEL_PRIMARY_ACTION,
                forControlEvents = UIControlEventTouchUpInside
            )
            target.onPrimaryAction = {
                handleTabSlotClicked(idx, fromSegment = false, fromBottomTabBar = false)
            }
            val indicator = UIView(frame = CGRectMake(6.0, 51.5, 68.0, 2.5)).apply {
                userInteractionEnabled = false
                hidden = true
            }
            btn.addSubview(indicator)
            richTabButtonsRow.addManagedChild(btn)
            UikitViewLayoutRegistry.update(btn) {
                it.copy(
                    width = null,
                    minWidth = if (fullWidthTabs) CssLength.ZERO else null,
                    flexGrow = if (fullWidthTabs) 1f else 0f,
                    flexShrink = if (fullWidthTabs) 1f else 0f,
                    flexBasis = if (fullWidthTabs) CssLength.percent(0f) else null,
                    fillMaxHeight = true
                )
            }
            richTabTargets += target
            richTabButtons += btn
            richTabIndicators += indicator
        }
        updateRichTabButtonStyles()
        invalidateUikitLayoutHierarchy(richTabBarContainer)
    }

    private fun syncRichTabIndicatorFrames() {
        for (idx in richTabButtons.indices) {
            val btn = richTabButtons[idx]
            val indicator = richTabIndicators.getOrNull(idx) ?: continue
            btn.bounds.useContents {
                if (size.width > 0.0 && size.height > 0.0) {
                    indicator.setFrame(
                        CGRectMake(
                            6.0,
                            (size.height - 2.5).coerceAtLeast(0.0),
                            (size.width - 12.0).coerceAtLeast(0.0),
                            2.5
                        )
                    )
                }
            }
        }
    }

    private fun refreshRichTabEffectChrome() {
        richTabBarContainer.backgroundColor = UIColor.clearColor
        if (isInCustomStyleEngineSubtree()) {
            richTabEffectView.hidden = true
            richTabEffectView.effect = null
            return
        }
        richTabEffectView.hidden = false
        if (UikitEnvironment.supportsLiquidGlassEffect()) {
            val glass = UIGlassEffect.effectWithStyle(UIGlassEffectStyle.UIGlassEffectStyleRegular)
            glass.interactive = false
            glass.tintColor = null
            richTabEffectView.effect = glass
            richTabEffectView.cornerConfiguration = UICornerConfiguration.configurationWithRadius(
                UICornerRadius.fixedRadius(RICH_TAB_CORNER_RADIUS_PT)
            )
            richTabEffectView.layer.cornerRadius = 0.0
            richTabEffectView.clipsToBounds = false
        } else {
            richTabEffectView.effect = UIBlurEffect.effectWithStyle(
                UIBlurEffectStyle.UIBlurEffectStyleSystemChromeMaterial
            )
            richTabEffectView.layer.cornerRadius = RICH_TAB_CORNER_RADIUS_PT
            richTabEffectView.layer.cornerCurve = kCACornerCurveContinuous
            richTabEffectView.clipsToBounds = true
        }
        richTabEffectView.setFrame(richTabBarContainer.bounds)
        if (!sameObjCObject(richTabBarContainer.subviews.firstOrNull(), richTabEffectView)) {
            richTabBarContainer.sendSubviewToBack(richTabEffectView)
        }
    }

    private fun updateRichTabButtonStyles() {
        if (richTabBarContainer.hidden) return
        val isDark = UikitGeometryAndColorUtil.isDarkActive()
        val themeConfig = IosApplicationImpl.activeInstance?.getThemeConfig()?.takeIf { it != ThemeConfig.DEFAULT }
        val colors = themeConfig?.resolveEffectiveColors(isDark)
        val primaryUiColor = BootstrapColorPalette.resolveColor(BootstrapType.PRIMARY, isDark, themeConfig ?: ThemeConfig.DEFAULT).toUiColor()
        val themeOnSurface = (colors?.onSurface ?: colors?.onBackground)?.toUiColor()
        val inactiveUiColor = themeOnSurface?.colorWithAlphaComponent(0.65) ?: UIColor.secondaryLabelColor
        refreshRichTabEffectChrome()
        richTabSeparator.backgroundColor = themeOnSurface?.colorWithAlphaComponent(0.14) ?: UIColor.separatorColor

        for ((idx, slot) in slots.withIndex()) {
            val btn = richTabButtons.getOrNull(idx) ?: continue
            val indicator = richTabIndicators.getOrNull(idx)
            val tab = slot.tabImpl
            val isSelected = idx == selectedIndex
            val fg = if (isSelected) primaryUiColor else inactiveUiColor
            val rawTitle = tab?.currentTitle().orEmpty()
            val displayTitle = buildString {
                if (tab?.isPinned() == true) append("\uD83D\uDCCC ")
                if (tab?.isDirty() == true) append("\u2022 ")
                append(rawTitle)
                val badge = tab?.currentBadgeText()
                if (!badge.isNullOrEmpty()) append(" ($badge)")
            }
            val iconImage = tab?.resolvedTabUiImage()
            val fontPt = if (iconImage != null && displayTitle.isNotEmpty()) 11.0 else 12.5
            val fontWeight = if (isSelected) UIFontWeightSemibold else UIFontWeightRegular
            val titleFont = UIFont.systemFontOfSize(fontPt, weight = fontWeight)

            val config = UIButtonConfiguration.plainButtonConfiguration().apply {
                baseForegroundColor = fg
                if (displayTitle.isNotEmpty()) {
                    val attrs = linkedMapOf<Any?, Any?>()
                    NSFontAttributeName?.let { attrs[it] = titleFont }
                    attributedTitle = NSAttributedString.create(string = displayTitle, attributes = attrs)
                    titleLineBreakMode = NSLineBreakByTruncatingTail
                }
                image = iconImage
                if (iconImage != null) {
                    imagePlacement = when (tab?.currentIconPlacement()) {
                        TabIconPlacement.TOP -> NSDirectionalRectEdgeTop
                        else -> NSDirectionalRectEdgeLeading
                    }
                    imagePadding = if (displayTitle.isNotEmpty()) 3.0 else 0.0
                }
                contentInsets = NSDirectionalEdgeInsetsMake(4.0, 4.0, 6.0, 4.0)
            }
            btn.tintColor = fg
            btn.configuration = config
            if (indicator != null) {
                indicator.backgroundColor = primaryUiColor
                indicator.hidden = !isSelected
            }
        }
        syncRichTabIndicatorFrames()
    }

    private fun rebuildSegmentedControl() {
        suppressSegmentEvent = true
        try {
            segmentedControl.removeAllSegments()
            segmentedControl.apportionsSegmentWidthsByContent = !fullWidthTabs
            for ((idx, slot) in slots.withIndex()) {
                val tab = slot.tabImpl
                val rawTitle = tab?.currentTitle().orEmpty()
                val displayTitle = buildString {
                    if (tab?.isPinned() == true) append("\uD83D\uDCCC ")
                    if (tab?.isDirty() == true) append("\u2022 ")
                    append(rawTitle)
                    val badge = tab?.currentBadgeText()
                    if (!badge.isNullOrEmpty()) {
                        append(" (").append(badge).append(')')
                    }
                }
                val iconImage = tab?.resolvedTabUiImage()
                if (displayTitle.isEmpty() && iconImage != null) {
                    segmentedControl.insertSegmentWithImage(iconImage, atIndex = idx.toULong(), animated = false)
                } else {
                    segmentedControl.insertSegmentWithTitle(displayTitle, atIndex = idx.toULong(), animated = false)
                }
            }
            segmentedControl.selectedSegmentIndex =
                if (selectedIndex in slots.indices) selectedIndex.toLong() else NO_SEGMENT_INDEX
        } finally {
            suppressSegmentEvent = false
        }
    }

    private fun syncSelectedTabContent(fadeTransition: Boolean) {
        val targetBounds = tabContentHost.bounds
        val hostMeta = UikitViewLayoutRegistry.get(tabContentHost)
        val inheritTop = hostMeta.inheritedGlassOverlayTopPt
        val inheritBottom = hostMeta.inheritedGlassOverlayBottomPt
        val inheritLeft = hostMeta.inheritedGlassOverlayLeftPt
        val inheritRight = hostMeta.inheritedGlassOverlayRightPt
        for ((i, slot) in slots.withIndex()) {
            val contentView = (slot.contentImpl?.nativeWidget as? UikitViewHandle)?.uiView ?: continue
            val active = i == selectedIndex
            if (active) {
                applyTabGlassOverlayMetadata(
                    sub = contentView,
                    topPt = inheritTop,
                    bottomPt = inheritBottom,
                    leftPt = inheritLeft,
                    rightPt = inheritRight
                )
                contentView.setFrame(targetBounds)
                contentView.hidden = false
                contentView.setNeedsLayout()
                contentView.layoutIfNeeded()
                val contentImpl = IosBaseNativeImpl.resolveImplForView(contentView)
                if (contentImpl?.participatesInGlassUnderscroll == true) {
                    contentImpl.syncGlassContentInsetsIfNeeded()
                }
                if (fadeTransition) {
                    contentView.alpha = 0.0
                    UIView.animateWithDuration(0.18) { contentView.alpha = 1.0 }
                } else {
                    contentView.alpha = 1.0
                }
            } else {
                contentView.hidden = true
            }
        }
        invalidateUikitLayoutHierarchy(tabContentHost)
    }

    private fun updateTabLayoutOrder(rebuildBar: Boolean = true) {
        if (isUpdatingTabLayoutOrder) return
        isUpdatingTabLayoutOrder = true
        try {
            val host = uiView as UikitFlexContainerView
            UikitViewLayoutRegistry.update(host) {
                it.copy(position = CssPosition.RELATIVE)
            }
            host.isFlexDisplay = true
            host.removeManagedChild(bottomTabBar)
            host.removeManagedChild(segmentedControl)
            host.removeManagedChild(richTabBarContainer)
            host.removeManagedChild(tabContentHost)

        val parentMeta = UikitViewLayoutRegistry.get(host)
        val parentTop = parentMeta.inheritedGlassOverlayTopPt.coerceAtLeast(0.0)
        val parentBottom = parentMeta.inheritedGlassOverlayBottomPt.coerceAtLeast(0.0)
        val parentLeft = parentMeta.inheritedGlassOverlayLeftPt.coerceAtLeast(0.0)
        val parentRight = parentMeta.inheritedGlassOverlayRightPt.coerceAtLeast(0.0)
        lastParentOverlayTopPt = parentTop
        lastParentOverlayBottomPt = parentBottom
        lastParentOverlayLeftPt = parentLeft
        lastParentOverlayRightPt = parentRight

        val useGlassUnderlap = !isInCustomStyleEngineSubtree() && UikitEnvironment.supportsLiquidGlassEffect()
        val rich = useRichTabBar()
        val richBarH = resolvedRichBarHeightPt()
        val bottomBarH = resolvedBottomTabBarHeightPt()
        var ownOverlayTopPt = 0.0
        var ownOverlayBottomPt = 0.0

        when (tabPosition) {
            TabPosition.TOP -> {
                host.flexDirection = FlexDirection.COLUMN
                host.alignItems = AlignItems.STRETCH
                val activeTopBarH = if (rich) richBarH else SEGMENTED_HEIGHT_PT
                if (useGlassUnderlap) {
                    ownOverlayTopPt = activeTopBarH
                    host.addManagedChild(tabContentHost)
                    host.addManagedChild(segmentedControl)
                    host.addManagedChild(richTabBarContainer)
                    UikitViewLayoutRegistry.update(tabContentHost) {
                        it.copy(
                            position = CssPosition.STATIC,
                            width = null,
                            height = null,
                            fillMaxWidth = true,
                            fillMaxHeight = true,
                            flexGrow = 1f,
                            flexShrink = 1f,
                            flexBasis = CssLength.ZERO,
                            preferredHeightPt = null,
                            zIndex = 0
                        )
                    }
                    UikitViewLayoutRegistry.update(segmentedControl) {
                        it.copy(
                            position = CssPosition.ABSOLUTE,
                            top = CssLength.px(parentTop.toFloat()),
                            left = CssLength.px(parentLeft.toFloat()),
                            right = CssLength.px(parentRight.toFloat()),
                            bottom = null,
                            width = null,
                            height = null,
                            fillMaxWidth = false,
                            fillMaxHeight = false,
                            flexGrow = 0f,
                            flexShrink = 0f,
                            preferredHeightPt = SEGMENTED_HEIGHT_PT,
                            zIndex = 50
                        )
                    }
                    UikitViewLayoutRegistry.update(richTabBarContainer) {
                        it.copy(
                            position = CssPosition.ABSOLUTE,
                            top = CssLength.px(parentTop.toFloat()),
                            left = CssLength.px(parentLeft.toFloat()),
                            right = CssLength.px(parentRight.toFloat()),
                            bottom = null,
                            width = null,
                            height = null,
                            fillMaxWidth = false,
                            fillMaxHeight = false,
                            flexGrow = 0f,
                            flexShrink = 0f,
                            preferredHeightPt = richBarH,
                            zIndex = 50
                        )
                    }
                } else {
                    host.addManagedChild(segmentedControl)
                    host.addManagedChild(richTabBarContainer)
                    host.addManagedChild(tabContentHost)
                    UikitViewLayoutRegistry.update(segmentedControl) {
                        it.copy(
                            position = CssPosition.STATIC,
                            top = null, left = null, right = null, bottom = null,
                            width = null,
                            height = null,
                            fillMaxWidth = true,
                            fillMaxHeight = false,
                            flexGrow = 0f,
                            flexShrink = 0f,
                            preferredHeightPt = SEGMENTED_HEIGHT_PT,
                            zIndex = 0
                        )
                    }
                    UikitViewLayoutRegistry.update(richTabBarContainer) {
                        it.copy(
                            position = CssPosition.STATIC,
                            top = null, left = null, right = null, bottom = null,
                            width = null,
                            height = null,
                            fillMaxWidth = true,
                            fillMaxHeight = false,
                            flexGrow = 0f,
                            flexShrink = 0f,
                            preferredHeightPt = richBarH,
                            zIndex = 0
                        )
                    }
                    UikitViewLayoutRegistry.update(tabContentHost) {
                        it.copy(
                            position = CssPosition.STATIC,
                            width = null,
                            height = null,
                            fillMaxWidth = true,
                            fillMaxHeight = false,
                            flexGrow = 1f,
                            flexShrink = 1f,
                            flexBasis = CssLength.ZERO,
                            preferredHeightPt = null,
                            zIndex = 0
                        )
                    }
                }
            }
            TabPosition.BOTTOM -> {
                host.flexDirection = FlexDirection.COLUMN
                host.alignItems = AlignItems.STRETCH
                host.addManagedChild(tabContentHost)
                host.addManagedChild(bottomTabBar)
                if (useGlassUnderlap) {
                    ownOverlayBottomPt = bottomBarH
                    UikitViewLayoutRegistry.update(tabContentHost) {
                        it.copy(
                            position = CssPosition.STATIC,
                            width = null,
                            height = null,
                            fillMaxWidth = true,
                            fillMaxHeight = true,
                            flexGrow = 1f,
                            flexShrink = 1f,
                            flexBasis = CssLength.ZERO,
                            preferredHeightPt = null,
                            zIndex = 0
                        )
                    }
                    UikitViewLayoutRegistry.update(bottomTabBar) {
                        it.copy(
                            position = CssPosition.ABSOLUTE,
                            top = null,
                            left = CssLength.px(parentLeft.toFloat()),
                            right = CssLength.px(parentRight.toFloat()),
                            bottom = CssLength.px(parentBottom.toFloat()),
                            width = null,
                            height = null,
                            fillMaxWidth = false,
                            fillMaxHeight = false,
                            flexGrow = 0f,
                            flexShrink = 0f,
                            preferredHeightPt = bottomBarH,
                            zIndex = 50
                        )
                    }
                } else {
                    UikitViewLayoutRegistry.update(tabContentHost) {
                        it.copy(
                            position = CssPosition.STATIC,
                            width = null,
                            height = null,
                            fillMaxWidth = true,
                            fillMaxHeight = false,
                            flexGrow = 1f,
                            flexShrink = 1f,
                            flexBasis = CssLength.ZERO,
                            preferredHeightPt = null,
                            zIndex = 0
                        )
                    }
                    UikitViewLayoutRegistry.update(bottomTabBar) {
                        it.copy(
                            position = CssPosition.STATIC,
                            top = null, left = null, right = null, bottom = null,
                            width = null,
                            height = null,
                            fillMaxWidth = true,
                            fillMaxHeight = false,
                            flexGrow = 0f,
                            flexShrink = 0f,
                            preferredHeightPt = bottomBarH,
                            zIndex = 0
                        )
                    }
                }
            }
            TabPosition.LEFT -> {
                host.flexDirection = FlexDirection.ROW
                host.alignItems = AlignItems.STRETCH
                host.addManagedChild(segmentedControl)
                host.addManagedChild(tabContentHost)
                UikitViewLayoutRegistry.update(segmentedControl) {
                    it.copy(
                        position = CssPosition.STATIC,
                        top = null, left = null, right = null, bottom = null,
                        width = CssLength.px(SIDE_STRIP_WIDTH_PT.toFloat()),
                        height = null,
                        fillMaxWidth = false,
                        fillMaxHeight = false,
                        flexGrow = 0f,
                        flexShrink = 0f,
                        preferredHeightPt = SEGMENTED_HEIGHT_PT,
                        zIndex = 0
                    )
                }
                UikitViewLayoutRegistry.update(tabContentHost) {
                    it.copy(
                        position = CssPosition.STATIC,
                        width = null,
                        height = null,
                        fillMaxWidth = false,
                        fillMaxHeight = true,
                        flexGrow = 1f,
                        flexShrink = 1f,
                        flexBasis = CssLength.ZERO,
                        preferredHeightPt = null,
                        zIndex = 0
                    )
                }
            }
            TabPosition.RIGHT -> {
                host.flexDirection = FlexDirection.ROW
                host.alignItems = AlignItems.STRETCH
                host.addManagedChild(tabContentHost)
                host.addManagedChild(segmentedControl)
                UikitViewLayoutRegistry.update(tabContentHost) {
                    it.copy(
                        position = CssPosition.STATIC,
                        width = null,
                        height = null,
                        fillMaxWidth = false,
                        fillMaxHeight = true,
                        flexGrow = 1f,
                        flexShrink = 1f,
                        flexBasis = CssLength.ZERO,
                        preferredHeightPt = null,
                        zIndex = 0
                    )
                }
                UikitViewLayoutRegistry.update(segmentedControl) {
                    it.copy(
                        position = CssPosition.STATIC,
                        top = null, left = null, right = null, bottom = null,
                        width = CssLength.px(SIDE_STRIP_WIDTH_PT.toFloat()),
                        height = null,
                        fillMaxWidth = false,
                        fillMaxHeight = false,
                        flexGrow = 0f,
                        flexShrink = 0f,
                        preferredHeightPt = SEGMENTED_HEIGHT_PT,
                        zIndex = 0
                    )
                }
            }
        }
        val composedTop = parentTop + ownOverlayTopPt
        val composedBottom = parentBottom + ownOverlayBottomPt
        val composedLeft = parentLeft
        val composedRight = parentRight
        UikitViewLayoutRegistry.update(tabContentHost) {
            it.copy(
                inheritedGlassOverlayTopPt = composedTop,
                inheritedGlassOverlayBottomPt = composedBottom,
                inheritedGlassOverlayLeftPt = composedLeft,
                inheritedGlassOverlayRightPt = composedRight
            )
        }
        for (slot in slots) {
            val contentView = (slot.contentImpl?.nativeWidget as? UikitViewHandle)?.uiView ?: continue
            applyTabGlassOverlayMetadata(
                sub = contentView,
                topPt = composedTop,
                bottomPt = composedBottom,
                leftPt = composedLeft,
                rightPt = composedRight
            )
        }
        if (rebuildBar) {
            rebuildTabBar()
        }
        tabContentHost.setNeedsLayout()
        host.setNeedsLayout()
        host.layoutIfNeeded()
        if (tabPosition == TabPosition.BOTTOM) {
            host.bringSubviewToFront(bottomTabBar)
        } else if (tabPosition == TabPosition.TOP && rich) {
            updateRichTabButtonStyles()
            host.bringSubviewToFront(richTabBarContainer)
        } else if (tabPosition == TabPosition.TOP) {
            host.bringSubviewToFront(segmentedControl)
        }
        } finally {
            isUpdatingTabLayoutOrder = false
        }
    }

    override fun dispose() {
        SystemThemeDetector.removeSystemThemeListener(systemThemeListener)
        richTabButtonsRow.onLayoutSubviewsCallback = null
        (uiView as? UikitFlexContainerView)?.onLayoutSubviewsCallback = null
        super.dispose()
    }

    private companion object {
        const val SEGMENTED_HEIGHT_PT: Double = 32.0
        const val BOTTOM_TAB_BAR_MIN_HEIGHT_PT: Double = 56.0
        const val RICH_TAB_CORNER_RADIUS_PT: Double = 14.0
        const val SIDE_STRIP_WIDTH_PT: Double = 140.0
        const val NO_SEGMENT_INDEX: Long = -1L
    }
}
