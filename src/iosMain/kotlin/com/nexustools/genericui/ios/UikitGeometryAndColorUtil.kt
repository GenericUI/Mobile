@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class, kotlinx.cinterop.BetaInteropApi::class)

package com.nexustools.genericui.ios

import com.nexustools.genericui.component.shell.Application
import com.nexustools.genericui.enums.bootstrap.BorderRadiusStyle
import com.nexustools.genericui.enums.bootstrap.BootstrapType
import com.nexustools.genericui.enums.bootstrap.FontWeight
import com.nexustools.genericui.enums.bootstrap.ShadowElevation
import com.nexustools.genericui.enums.bootstrap.SpacingScale
import com.nexustools.genericui.enums.bootstrap.TextAlignment
import com.nexustools.genericui.enums.css.CssFontStyle
import com.nexustools.genericui.enums.css.CssTextDecoration
import com.nexustools.genericui.enums.ui.ObjectFit
import com.nexustools.genericui.enums.ui.ThemeMode
import com.nexustools.genericui.event.KeyEvent
import com.nexustools.genericui.event.KeyShortcut
import com.nexustools.genericui.image.ImageBuffer
import com.nexustools.genericui.image.ImageColorSpace
import com.nexustools.genericui.image.ImageDecodeOptions
import com.nexustools.genericui.image.ImageFormat
import com.nexustools.genericui.image.ImageLoader
import com.nexustools.genericui.image.ImageSource
import com.nexustools.genericui.image.PixelFormat
import com.nexustools.genericui.res.DataUrlCodec
import com.nexustools.genericui.style.color.BootstrapColorPalette
import com.nexustools.genericui.style.color.RgbaColor
import com.nexustools.genericui.style.theme.SystemThemeDetector
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import platform.CoreGraphics.CGBitmapContextCreate
import platform.CoreGraphics.CGBitmapContextCreateImage
import platform.CoreGraphics.CGColorRef
import platform.CoreGraphics.CGColorSpaceCreateDeviceRGB
import platform.CoreGraphics.CGColorSpaceRelease
import platform.CoreGraphics.CGContextDrawImage
import platform.CoreGraphics.CGContextRelease
import platform.CoreGraphics.CGImageAlphaInfo
import platform.CoreGraphics.CGImageGetHeight
import platform.CoreGraphics.CGImageGetWidth
import platform.CoreGraphics.CGImageRef
import platform.CoreGraphics.CGImageRelease
import platform.CoreGraphics.CGRectMake
import platform.CoreGraphics.kCGBitmapByteOrder32Big
import platform.Foundation.NSAttributedString
import platform.Foundation.NSNumber
import platform.Foundation.create
import platform.Foundation.numberWithInt
import platform.UIKit.NSFontAttributeName
import platform.UIKit.NSForegroundColorAttributeName
import platform.UIKit.NSStrikethroughStyleAttributeName
import platform.UIKit.NSTextAlignmentCenter
import platform.UIKit.NSTextAlignmentJustified
import platform.UIKit.NSTextAlignmentLeft
import platform.UIKit.NSTextAlignmentRight
import platform.UIKit.NSUnderlineStyleAttributeName
import platform.UIKit.NSUnderlineStyleSingle
import platform.UIKit.UIColor
import platform.UIKit.UIFont
import platform.UIKit.UIFontDescriptorTraitItalic
import platform.UIKit.UIFontWeightBold
import platform.UIKit.UIFontWeightLight
import platform.UIKit.UIFontWeightMedium
import platform.UIKit.UIFontWeightRegular
import platform.UIKit.UIFontWeightSemibold
import platform.UIKit.UIImage
import platform.UIKit.UIImageOrientation
import platform.UIKit.UIImageRenderingMode
import platform.UIKit.UIKey
import platform.UIKit.UIKeyInputDelete
import platform.UIKit.UIKeyInputDownArrow
import platform.UIKit.UIKeyInputEnd
import platform.UIKit.UIKeyInputEscape
import platform.UIKit.UIKeyInputF1
import platform.UIKit.UIKeyInputF10
import platform.UIKit.UIKeyInputF11
import platform.UIKit.UIKeyInputF12
import platform.UIKit.UIKeyInputF2
import platform.UIKit.UIKeyInputF3
import platform.UIKit.UIKeyInputF4
import platform.UIKit.UIKeyInputF5
import platform.UIKit.UIKeyInputF6
import platform.UIKit.UIKeyInputF7
import platform.UIKit.UIKeyInputF8
import platform.UIKit.UIKeyInputF9
import platform.UIKit.UIKeyInputHome
import platform.UIKit.UIKeyInputLeftArrow
import platform.UIKit.UIKeyInputPageDown
import platform.UIKit.UIKeyInputPageUp
import platform.UIKit.UIKeyInputRightArrow
import platform.UIKit.UIKeyInputUpArrow
import platform.UIKit.UIKeyModifierAlternate
import platform.UIKit.UIKeyModifierCommand
import platform.UIKit.UIKeyModifierControl
import platform.UIKit.UIKeyModifierShift
import platform.UIKit.UIKeyboardHIDUsageKeyboardA
import platform.UIKit.UIKeyboardHIDUsageKeyboardDeleteForward
import platform.UIKit.UIKeyboardHIDUsageKeyboardDeleteOrBackspace
import platform.UIKit.UIKeyboardHIDUsageKeyboardDownArrow
import platform.UIKit.UIKeyboardHIDUsageKeyboardEnd
import platform.UIKit.UIKeyboardHIDUsageKeyboardEscape
import platform.UIKit.UIKeyboardHIDUsageKeyboardF1
import platform.UIKit.UIKeyboardHIDUsageKeyboardF10
import platform.UIKit.UIKeyboardHIDUsageKeyboardF11
import platform.UIKit.UIKeyboardHIDUsageKeyboardF12
import platform.UIKit.UIKeyboardHIDUsageKeyboardF2
import platform.UIKit.UIKeyboardHIDUsageKeyboardF3
import platform.UIKit.UIKeyboardHIDUsageKeyboardF4
import platform.UIKit.UIKeyboardHIDUsageKeyboardF5
import platform.UIKit.UIKeyboardHIDUsageKeyboardF6
import platform.UIKit.UIKeyboardHIDUsageKeyboardF7
import platform.UIKit.UIKeyboardHIDUsageKeyboardF8
import platform.UIKit.UIKeyboardHIDUsageKeyboardF9
import platform.UIKit.UIKeyboardHIDUsageKeyboardHome
import platform.UIKit.UIKeyboardHIDUsageKeyboardLeftArrow
import platform.UIKit.UIKeyboardHIDUsageKeyboardPageDown
import platform.UIKit.UIKeyboardHIDUsageKeyboardPageUp
import platform.UIKit.UIKeyboardHIDUsageKeyboardReturn
import platform.UIKit.UIKeyboardHIDUsageKeyboardReturnOrEnter
import platform.UIKit.UIKeyboardHIDUsageKeyboardRightArrow
import platform.UIKit.UIKeyboardHIDUsageKeyboardSpacebar
import platform.UIKit.UIKeyboardHIDUsageKeyboardTab
import platform.UIKit.UIKeyboardHIDUsageKeyboardUpArrow
import platform.UIKit.UIKeyboardHIDUsageKeyboardZ
import platform.UIKit.UIKeyboardHIDUsageKeypadEnter
import platform.UIKit.UIViewContentMode
import kotlin.math.roundToInt

/**
 * Shared conversion helpers between GenericUI styles, geometry, colors, bitmaps, and shortcuts
 * and their `UIKit` / `CoreGraphics` / `Foundation` equivalents.
 */
object UikitGeometryAndColorUtil {

    fun RgbaColor.toUiColor(): UIColor =
        UIColor.colorWithRed(
            red = r / 255.0,
            green = g / 255.0,
            blue = b / 255.0,
            alpha = a / 255.0
        )

    fun RgbaColor.toCgColor(): CGColorRef? = toUiColor().CGColor

    fun isDarkActive(): Boolean {
        Application.current?.getResolvedTheme()?.let { return it == ThemeMode.DARK }
        val iosMode = IosApplicationImpl.activeInstance?.getThemeMode()
        if (iosMode == ThemeMode.DARK) return true
        if (iosMode == ThemeMode.LIGHT) return false
        return SystemThemeDetector.detectSystemTheme() == ThemeMode.DARK
    }

    fun resolveBootstrapColor(type: BootstrapType?): RgbaColor? {
        if (type == null || type == BootstrapType.NONE) return null
        return BootstrapColorPalette.resolveColor(type, isDarkActive())
    }

    fun contrastForegroundFor(background: RgbaColor): RgbaColor {
        val luminance = (0.299 * background.r + 0.587 * background.g + 0.114 * background.b) / 255.0
        return if (luminance > 0.62) RgbaColor(17, 24, 39, 255) else RgbaColor(255, 255, 255, 255)
    }

    fun resolveBorderRadiusPt(radius: BorderRadiusStyle?): Double =
        (radius?.radiusPx ?: 0).toDouble()

    fun resolveShadow(shadow: ShadowElevation?): Triple<Float, Double, Double> = when (shadow) {
        ShadowElevation.NONE, null -> Triple(0f, 0.0, 0.0)
        ShadowElevation.SMALL -> Triple(0.12f, 2.0, 1.0)
        ShadowElevation.DEFAULT -> Triple(0.18f, 6.0, 3.0)
        ShadowElevation.LARGE -> Triple(0.24f, 14.0, 6.0)
    }

    fun resolveSpacingPt(scale: SpacingScale?): Double =
        scale?.toPixels()?.toDouble() ?: 0.0

    fun resolveTextAlignment(alignment: TextAlignment?): Long = when (alignment) {
        TextAlignment.START, null -> NSTextAlignmentLeft
        TextAlignment.CENTER -> NSTextAlignmentCenter
        TextAlignment.END -> NSTextAlignmentRight
        TextAlignment.JUSTIFY -> NSTextAlignmentJustified
    }

    fun resolveTextAlignmentFromCss(textAlign: String?): Long = when (textAlign?.trim()?.lowercase()) {
        "center" -> NSTextAlignmentCenter
        "right", "end" -> NSTextAlignmentRight
        "justify" -> NSTextAlignmentJustified
        else -> NSTextAlignmentLeft
    }

    fun resolveFont(
        sizePt: Double = 15.0,
        weight: FontWeight? = null,
        weightNumeric: Int? = null,
        fontFamily: String? = null,
        italic: Boolean = false
    ): UIFont {
        val cleanFamily = fontFamily?.trim()?.takeIf { it.isNotEmpty() }
        val resolvedNumeric = weightNumeric ?: weight?.numericWeight ?: 400
        val uiWeight = when {
            resolvedNumeric <= 350 -> UIFontWeightLight
            resolvedNumeric < 475 -> UIFontWeightRegular
            resolvedNumeric < 575 -> UIFontWeightMedium
            resolvedNumeric < 675 -> UIFontWeightSemibold
            else -> UIFontWeightBold
        }
        val baseFont = when {
            cleanFamily?.contains("mono", ignoreCase = true) == true ||
                cleanFamily?.contains("courier", ignoreCase = true) == true ||
                cleanFamily?.contains("menlo", ignoreCase = true) == true ->
                UIFont.monospacedSystemFontOfSize(sizePt, weight = uiWeight)
            cleanFamily != null ->
                UIFont.fontWithName(cleanFamily, size = sizePt) ?: UIFont.systemFontOfSize(sizePt, weight = uiWeight)
            else -> UIFont.systemFontOfSize(sizePt, weight = uiWeight)
        }
        if (!italic) return baseFont
        val italicDesc = baseFont.fontDescriptor.fontDescriptorWithSymbolicTraits(UIFontDescriptorTraitItalic)
        return if (italicDesc != null) UIFont.fontWithDescriptor(italicDesc, size = sizePt) else baseFont
    }

    fun buildAttributedText(
        text: String,
        font: UIFont,
        color: UIColor?,
        decoration: CssTextDecoration? = null
    ): NSAttributedString {
        val attrs = LinkedHashMap<Any?, Any?>()
        NSFontAttributeName?.let { attrs[it] = font }
        if (color != null) {
            NSForegroundColorAttributeName?.let { attrs[it] = color }
        }
        when (decoration) {
            CssTextDecoration.UNDERLINE -> {
                NSUnderlineStyleAttributeName?.let { attrs[it] = NSNumber.numberWithInt(NSUnderlineStyleSingle.toInt()) }
            }
            CssTextDecoration.LINE_THROUGH -> {
                NSStrikethroughStyleAttributeName?.let { attrs[it] = NSNumber.numberWithInt(NSUnderlineStyleSingle.toInt()) }
            }
            else -> Unit
        }
        return NSAttributedString.create(string = text, attributes = attrs)
    }

    fun resolveContentMode(fit: ObjectFit): UIViewContentMode = when (fit) {
        ObjectFit.FILL -> UIViewContentMode.UIViewContentModeScaleToFill
        ObjectFit.CONTAIN, ObjectFit.SCALE_DOWN -> UIViewContentMode.UIViewContentModeScaleAspectFit
        ObjectFit.COVER -> UIViewContentMode.UIViewContentModeScaleAspectFill
        ObjectFit.NONE -> UIViewContentMode.UIViewContentModeCenter
    }

    private val ICON_SOURCE_PREFIXES = listOf(
        "data:",
        "res://",
        "memory://",
        "file://",
        "http://",
        "https://",
        "/"
    )

    private val ICON_IMAGE_EXTENSIONS = listOf(
        ".svg",
        ".svgz",
        ".png",
        ".jpg",
        ".jpeg",
        ".webp",
        ".ico",
        ".gif",
        ".bmp"
    )

    fun isIconSourceUri(iconNameOrPath: String?): Boolean {
        val trimmed = iconNameOrPath?.trim() ?: return false
        if (trimmed.isEmpty()) return false
        if (ICON_SOURCE_PREFIXES.any { trimmed.startsWith(it, ignoreCase = true) }) {
            return true
        }
        val pathWithoutQuery = trimmed.substringBefore('?').substringBefore('#')
        return ICON_IMAGE_EXTENSIONS.any { pathWithoutQuery.endsWith(it, ignoreCase = true) }
    }

    fun resolveSymbolName(iconNameOrPath: String?): String? {
        if (isIconSourceUri(iconNameOrPath)) return null
        val clean = iconNameOrPath?.trim()?.lowercase()?.takeIf { it.isNotEmpty() } ?: return null
        return when {
            clean.contains("close") || clean.contains("times") || clean == "x" -> "xmark"
            clean.contains("add") || clean.contains("plus") -> "plus"
            clean.contains("menu") || clean.contains("bars") || clean.contains("list") -> "line.3.horizontal"
            clean.contains("search") -> "magnifyingglass"
            clean.contains("settings") || clean.contains("gear") -> "gearshape"
            clean.contains("home") -> "house"
            clean.contains("folder") -> "folder"
            clean.contains("file") || clean.contains("doc") -> "doc"
            clean.contains("save") -> "square.and.arrow.down"
            clean.contains("edit") || clean.contains("pen") -> "pencil"
            clean.contains("trash") || clean.contains("delete") -> "trash"
            clean.contains("check") -> "checkmark"
            clean.contains("info") -> "info.circle"
            clean.contains("warn") -> "exclamationmark.triangle"
            clean.contains("error") -> "xmark.octagon"
            clean.contains("chevron-down") || clean.contains("down") -> "chevron.down"
            clean.contains("chevron-right") || clean.contains("right") -> "chevron.right"
            clean.contains("back") || clean.contains("left") -> "chevron.left"
            clean.contains("refresh") || clean.contains("sync") -> "arrow.clockwise"
            clean.contains("copy") -> "doc.on.doc"
            else -> clean.removePrefix("sf:").takeIf { it.matches(Regex("[a-z0-9._-]+")) }
        }
    }

    fun systemIconImage(iconNameOrPath: String?): UIImage? {
        val sym = resolveSymbolName(iconNameOrPath) ?: return null
        return UIImage.systemImageNamed(sym)
    }

    fun decodeButtonIconImage(
        icon: String?,
        sizePt: Float = 18f,
        tintToTheme: Boolean = true,
        onAsyncLoaded: ((UIImage?) -> Unit)? = null
    ): UIImage? {
        val trimmed = icon?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val renderingMode = if (tintToTheme) {
            UIImageRenderingMode.UIImageRenderingModeAlwaysTemplate
        } else {
            UIImageRenderingMode.UIImageRenderingModeAlwaysOriginal
        }
        if (!isIconSourceUri(trimmed)) {
            return systemIconImage(trimmed)?.imageWithRenderingMode(renderingMode)
        }

        val scale = UikitEnvironment.mainScreenScale().coerceAtLeast(1f)
        val px = (sizePt * scale).roundToInt().coerceAtLeast(16)
        val decodeOptions = ImageDecodeOptions(
            targetWidth = px,
            targetHeight = px,
            antialiasing = true
        )

        if (trimmed.startsWith("http://", ignoreCase = true) || trimmed.startsWith("https://", ignoreCase = true)) {
            val remoteSource = ImageSource.fromUrl(trimmed)
            ImageLoader.getCachedInMemory(remoteSource, decodeOptions)?.let { cached ->
                return imageBufferToUiImage(cached, scale.toDouble())?.imageWithRenderingMode(renderingMode)
            }
            if (onAsyncLoaded != null) {
                ImageLoader.launchLoad(
                    source = remoteSource,
                    options = decodeOptions,
                    onLoaded = { buf ->
                        val uiImg = imageBufferToUiImage(buf, scale.toDouble())?.imageWithRenderingMode(renderingMode)
                        UikitEnvironment.runOnUiKitMain {
                            onAsyncLoaded(uiImg)
                        }
                    },
                    onError = {
                        UikitEnvironment.runOnUiKitMain {
                            onAsyncLoaded(null)
                        }
                    }
                )
            }
            return null
        }

        val localSource = when {
            DataUrlCodec.isDataUrl(trimmed) -> {
                val bytes = DataUrlCodec.decodeBytes(trimmed)?.takeIf { it.isNotEmpty() } ?: return null
                val mime = DataUrlCodec.extractMimeType(trimmed)
                val formatHint = if (mime != null && mime.contains("svg", ignoreCase = true)) {
                    ImageFormat.SVG
                } else {
                    ImageFormat.detectFromHeader(bytes)
                }
                ImageSource.fromBytes(bytes, formatHint)
            }
            trimmed.startsWith("res://", ignoreCase = true) -> ImageSource.fromResource(trimmed)
            trimmed.startsWith("memory://", ignoreCase = true) -> ImageSource.fromUrl(trimmed)
            trimmed.startsWith("file://", ignoreCase = true) || trimmed.startsWith("/") -> ImageSource.fromFile(trimmed)
            else -> ImageSource.fromResource(trimmed)
        }
        val buf = ImageLoader.load(localSource, decodeOptions)
        if (buf.width <= 0 || buf.height <= 0) return null
        return imageBufferToUiImage(buf, scale.toDouble())?.imageWithRenderingMode(renderingMode)
    }

    fun imageBufferToUiImage(buffer: ImageBuffer, scale: Double = 1.0): UIImage? {
        if (buffer.width <= 0 || buffer.height <= 0) return null
        val rgba = if (buffer.pixelFormat == PixelFormat.RGBA_8888) buffer else buffer.toRgba8888()
        if (rgba.bytes.size < rgba.width * rgba.height * 4) return null
        val colorSpace = CGColorSpaceCreateDeviceRGB() ?: return null
        return try {
            rgba.bytes.usePinned { pinned ->
                val bitmapInfo = CGImageAlphaInfo.kCGImageAlphaPremultipliedLast.value or kCGBitmapByteOrder32Big
                val context = CGBitmapContextCreate(
                    data = pinned.addressOf(0),
                    width = rgba.width.toULong(),
                    height = rgba.height.toULong(),
                    bitsPerComponent = 8uL,
                    bytesPerRow = (rgba.width * 4).toULong(),
                    space = colorSpace,
                    bitmapInfo = bitmapInfo
                ) ?: return null
                try {
                    val cgImage = CGBitmapContextCreateImage(context) ?: return null
                    try {
                        if (scale > 1.0) {
                            UIImage.imageWithCGImage(
                                cgImage,
                                scale = scale,
                                orientation = UIImageOrientation.UIImageOrientationUp
                            )
                        } else {
                            UIImage.imageWithCGImage(cgImage)
                        }
                    } finally {
                        CGImageRelease(cgImage)
                    }
                } finally {
                    CGContextRelease(context)
                }
            }
        } finally {
            CGColorSpaceRelease(colorSpace)
        }
    }

    fun cgImageToImageBuffer(cgImage: CGImageRef?): ImageBuffer? {
        if (cgImage == null) return null
        val width = CGImageGetWidth(cgImage).toInt()
        val height = CGImageGetHeight(cgImage).toInt()
        if (width <= 0 || height <= 0) return null
        val bytes = ByteArray(width * height * 4)
        val colorSpace = CGColorSpaceCreateDeviceRGB() ?: return null
        return try {
            bytes.usePinned { pinned ->
                val bitmapInfo = CGImageAlphaInfo.kCGImageAlphaPremultipliedLast.value or kCGBitmapByteOrder32Big
                val context = CGBitmapContextCreate(
                    data = pinned.addressOf(0),
                    width = width.toULong(),
                    height = height.toULong(),
                    bitsPerComponent = 8uL,
                    bytesPerRow = (width * 4).toULong(),
                    space = colorSpace,
                    bitmapInfo = bitmapInfo
                ) ?: return null
                try {
                    CGContextDrawImage(context, CGRectMake(0.0, 0.0, width.toDouble(), height.toDouble()), cgImage)
                } finally {
                    CGContextRelease(context)
                }
            }
            ImageBuffer(
                width = width,
                height = height,
                pixelFormat = PixelFormat.RGBA_8888,
                colorSpace = ImageColorSpace.SRGB,
                bytes = bytes
            )
        } finally {
            CGColorSpaceRelease(colorSpace)
        }
    }

    fun toUikitKeyInputAndModifiers(shortcut: KeyShortcut): Pair<String, Long> {
        var flags = 0L
        if (shortcut.meta || shortcut.ctrlOrCmd) flags = flags or UIKeyModifierCommand
        if (shortcut.ctrl) flags = flags or UIKeyModifierControl
        if (shortcut.shift) flags = flags or UIKeyModifierShift
        if (shortcut.alt) flags = flags or UIKeyModifierAlternate
        val key = shortcut.key.trim()
        val mappedInput = when (key.lowercase()) {
            "enter", "return" -> "\r"
            "escape", "esc" -> UIKeyInputEscape
            "tab" -> "\t"
            "backspace" -> "\b"
            "delete", "del" -> UIKeyInputDelete
            "space", "spacebar" -> " "
            "arrowleft", "left" -> UIKeyInputLeftArrow
            "arrowright", "right" -> UIKeyInputRightArrow
            "arrowup", "up" -> UIKeyInputUpArrow
            "arrowdown", "down" -> UIKeyInputDownArrow
            "home" -> UIKeyInputHome
            "end" -> UIKeyInputEnd
            "pageup", "pgup" -> UIKeyInputPageUp
            "pagedown", "pgdn" -> UIKeyInputPageDown
            "f1" -> UIKeyInputF1
            "f2" -> UIKeyInputF2
            "f3" -> UIKeyInputF3
            "f4" -> UIKeyInputF4
            "f5" -> UIKeyInputF5
            "f6" -> UIKeyInputF6
            "f7" -> UIKeyInputF7
            "f8" -> UIKeyInputF8
            "f9" -> UIKeyInputF9
            "f10" -> UIKeyInputF10
            "f11" -> UIKeyInputF11
            "f12" -> UIKeyInputF12
            else -> key.lowercase()
        }
        return mappedInput to flags
    }

    fun uiKeyToKeyEvent(uiKey: UIKey, isTargetTextInput: Boolean): KeyEvent =
        translateUiKey(
            chars = uiKey.charactersIgnoringModifiers.ifEmpty { uiKey.characters },
            keyCode = uiKey.keyCode,
            modifierFlags = uiKey.modifierFlags,
            isTargetTextInput = isTargetTextInput
        )

    internal fun translateUiKey(
        chars: String,
        keyCode: Long,
        modifierFlags: Long,
        isTargetTextInput: Boolean
    ): KeyEvent {
        val shift = (modifierFlags and UIKeyModifierShift) != 0L
        val normalizedKey = when (keyCode) {
            UIKeyboardHIDUsageKeyboardLeftArrow -> "ArrowLeft"
            UIKeyboardHIDUsageKeyboardRightArrow -> "ArrowRight"
            UIKeyboardHIDUsageKeyboardUpArrow -> "ArrowUp"
            UIKeyboardHIDUsageKeyboardDownArrow -> "ArrowDown"
            UIKeyboardHIDUsageKeyboardEscape -> "Escape"
            UIKeyboardHIDUsageKeyboardReturnOrEnter,
            UIKeyboardHIDUsageKeypadEnter,
            UIKeyboardHIDUsageKeyboardReturn -> "Enter"
            UIKeyboardHIDUsageKeyboardTab -> "Tab"
            UIKeyboardHIDUsageKeyboardDeleteOrBackspace -> "Backspace"
            UIKeyboardHIDUsageKeyboardDeleteForward -> "Delete"
            UIKeyboardHIDUsageKeyboardSpacebar -> " "
            UIKeyboardHIDUsageKeyboardHome -> "Home"
            UIKeyboardHIDUsageKeyboardEnd -> "End"
            UIKeyboardHIDUsageKeyboardPageUp -> "PageUp"
            UIKeyboardHIDUsageKeyboardPageDown -> "PageDown"
            UIKeyboardHIDUsageKeyboardF1 -> "F1"
            UIKeyboardHIDUsageKeyboardF2 -> "F2"
            UIKeyboardHIDUsageKeyboardF3 -> "F3"
            UIKeyboardHIDUsageKeyboardF4 -> "F4"
            UIKeyboardHIDUsageKeyboardF5 -> "F5"
            UIKeyboardHIDUsageKeyboardF6 -> "F6"
            UIKeyboardHIDUsageKeyboardF7 -> "F7"
            UIKeyboardHIDUsageKeyboardF8 -> "F8"
            UIKeyboardHIDUsageKeyboardF9 -> "F9"
            UIKeyboardHIDUsageKeyboardF10 -> "F10"
            UIKeyboardHIDUsageKeyboardF11 -> "F11"
            UIKeyboardHIDUsageKeyboardF12 -> "F12"
            else -> when (chars) {
                UIKeyInputLeftArrow -> "ArrowLeft"
                UIKeyInputRightArrow -> "ArrowRight"
                UIKeyInputUpArrow -> "ArrowUp"
                UIKeyInputDownArrow -> "ArrowDown"
                UIKeyInputEscape, "\u001b" -> "Escape"
                UIKeyInputHome -> "Home"
                UIKeyInputEnd -> "End"
                UIKeyInputPageUp -> "PageUp"
                UIKeyInputPageDown -> "PageDown"
                UIKeyInputDelete -> "Delete"
                UIKeyInputF1 -> "F1"
                UIKeyInputF2 -> "F2"
                UIKeyInputF3 -> "F3"
                UIKeyInputF4 -> "F4"
                UIKeyInputF5 -> "F5"
                UIKeyInputF6 -> "F6"
                UIKeyInputF7 -> "F7"
                UIKeyInputF8 -> "F8"
                UIKeyInputF9 -> "F9"
                UIKeyInputF10 -> "F10"
                UIKeyInputF11 -> "F11"
                UIKeyInputF12 -> "F12"
                "\r", "\n" -> "Enter"
                "\t" -> "Tab"
                "\b", "\u007f" -> "Backspace"
                " " -> " "
                else -> {
                    val isControlOnly = chars.isEmpty() || (chars.length == 1 && chars[0].code < 0x20)
                    if (isControlOnly && keyCode in UIKeyboardHIDUsageKeyboardA..UIKeyboardHIDUsageKeyboardZ) {
                        val letter = ('a'.code + (keyCode - UIKeyboardHIDUsageKeyboardA).toInt()).toChar()
                        if (shift) letter.uppercaseChar().toString() else letter.toString()
                    } else {
                        KeyEvent.normalizeKeyName(chars)
                    }
                }
            }
        }
        return KeyEvent(
            key = normalizedKey,
            code = normalizedKey,
            keyCode = keyCode.toInt(),
            shiftKey = shift,
            ctrlKey = (modifierFlags and UIKeyModifierControl) != 0L,
            altKey = (modifierFlags and UIKeyModifierAlternate) != 0L,
            metaKey = (modifierFlags and UIKeyModifierCommand) != 0L,
            isRepeat = false,
            isTargetTextInput = isTargetTextInput
        )
    }

    fun fontWeightToCssItalic(style: CssFontStyle?): Boolean =
        style == CssFontStyle.ITALIC || style == CssFontStyle.OBLIQUE
}
