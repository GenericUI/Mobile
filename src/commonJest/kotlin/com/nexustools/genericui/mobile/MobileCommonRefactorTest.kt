package com.nexustools.genericui.mobile

import com.nexustools.genericui.component.dialog.FileBrowserRequest
import com.nexustools.genericui.component.dialog.FileTypeFilter
import com.nexustools.genericui.component.layout.AdaptiveCardLayout
import com.nexustools.genericui.component.layout.AdaptiveNavigationScaffoldLayout
import com.nexustools.genericui.component.layout.AspectRatioLayout
import com.nexustools.genericui.component.layout.Box
import com.nexustools.genericui.component.layout.CollapsibleBottomDockLayout
import com.nexustools.genericui.component.layout.CollapsiblePanelLayout
import com.nexustools.genericui.component.layout.ColumnLayout
import com.nexustools.genericui.component.layout.HybridColumnLayout
import com.nexustools.genericui.component.layout.HybridSplitNavigationLayout
import com.nexustools.genericui.component.layout.LayeredLayout
import com.nexustools.genericui.component.layout.ResponsiveBentoGridLayout
import com.nexustools.genericui.component.layout.ResponsiveMasterDetailLayout
import com.nexustools.genericui.component.layout.SplitPaneLayout
import com.nexustools.genericui.enums.dialog.FileBrowserMode
import com.nexustools.genericui.mobile.layout.MobileLayoutFactory
import com.nexustools.genericui.mobile.system.MobileDocumentPickerBridge
import com.nexustools.knode.jest.dsl.JestSuite
import com.nexustools.knode.jest.dsl.JestSuiteNode
import com.nexustools.knode.jest.dsl.jestSuite

@JestSuite
val mobileCommonRefactorSuite: JestSuiteNode = jestSuite("MobileCommonRefactorTest") {

    it("mobileLayoutFactoryCreatesAllCommonLayoutImplementations") {

        val sampleChild = Box()
        expect(MobileLayoutFactory.createColumnLayout(ColumnLayout())).toBeNotNull()
        expect(MobileLayoutFactory.createAdaptiveCardLayout(AdaptiveCardLayout())).toBeNotNull()
        expect(MobileLayoutFactory.createHybridColumnLayout(HybridColumnLayout())).toBeNotNull()
        expect(MobileLayoutFactory.createHybridSplitNavigationLayout(HybridSplitNavigationLayout())).toBeNotNull()
        expect(MobileLayoutFactory.createCollapsibleBottomDockLayout(CollapsibleBottomDockLayout())).toBeNotNull()
        expect(MobileLayoutFactory.createResponsiveMasterDetailLayout(ResponsiveMasterDetailLayout())).toBeNotNull()
        expect(MobileLayoutFactory.createResponsiveBentoGridLayout(ResponsiveBentoGridLayout())).toBeNotNull()
        expect(MobileLayoutFactory.createAdaptiveNavigationScaffoldLayout(AdaptiveNavigationScaffoldLayout())).toBeNotNull()
        expect(MobileLayoutFactory.createSplitPaneLayout(SplitPaneLayout().setPanes(sampleChild, Box()))).toBeNotNull()
        expect(MobileLayoutFactory.createCollapsiblePanelLayout(CollapsiblePanelLayout(title = "Panel"))).toBeNotNull()
        expect(MobileLayoutFactory.createAspectRatioLayout(AspectRatioLayout())).toBeNotNull()
        expect(MobileLayoutFactory.createLayeredLayout(LayeredLayout())).toBeNotNull()

    }


    it("mobileDocumentPickerBridgeMapsWildcardAndExtendedFormatsToUtis") {

        val bridge = MobileDocumentPickerBridge()
        val request = FileBrowserRequest(
            mode = FileBrowserMode.OPEN_SINGLE_FILE,
            filters = listOf(
                FileTypeFilter(
                    description = "Extended Assets",
                    extensions = listOf("*.heic", "csv", "flac", "ttf", "*"),
                    mimeTypes = listOf("image/bmp", "text/html", "*/*")
                )
            )
        )
        val utis = bridge.resolveIosUniformTypeIdentifiers(request)
        expect("public.heic" in utis).toBe(true)
        expect("public.comma-separated-values-text" in utis).toBe(true)
        expect("org.xiph.flac" in utis).toBe(true)
        expect("public.truetype-ttf-font" in utis).toBe(true)
        expect("com.microsoft.bmp" in utis).toBe(true)
        expect("public.html" in utis).toBe(true)
        expect("public.item" in utis).toBe(true)

        val folderUtis = bridge.resolveIosUniformTypeIdentifiers(
            FileBrowserRequest(mode = FileBrowserMode.SELECT_FOLDER)
        )
        expect(folderUtis == listOf("public.folder")).toBe(true)

    }
}
