package com.nexustools.genericui.android

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.view.Gravity
import android.view.MotionEvent
import androidx.appcompat.widget.AppCompatButton
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Custom `AppCompatButton` view used by [AndroidStyledButtonImpl], pairing styled gradients,
 * borders, typography, and centered icon rendering with real-time [AndroidHardwareBackdropBlurController]
 * `backdrop-filter` glass compositing.
 */
class AndroidStyledButtonView(
    context: Context,
    private val implProvider: () -> AndroidStyledButtonImpl?
) : AppCompatButton(context) {

    internal val backdropController = AndroidHardwareBackdropBlurController(this)
    private val measurePaint = Paint(Paint.ANTI_ALIAS_FLAG)

    init {
        isAllCaps = false
        gravity = Gravity.CENTER
        includeFontPadding = false
        minWidth = 0
        minimumWidth = 0
        setHorizontallyScrolling(false)
        stateListAnimator = null
        elevation = 0f
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        backdropController.release()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
        val impl = implProvider()
        if (impl != null && MeasureSpec.getMode(widthMeasureSpec) != MeasureSpec.EXACTLY) {
            val label = text?.toString().orEmpty()
            val leftIcon = compoundDrawables.getOrNull(0)
            val iconW = leftIcon?.bounds?.width()?.takeIf { it > 0 }
                ?: leftIcon?.intrinsicWidth?.takeIf { it > 0 }
                ?: 0
            if (label.isNotEmpty() || iconW > 0) {
                measurePaint.textSize = textSize
                measurePaint.typeface = typeface ?: Typeface.DEFAULT
                val textW = if (label.isNotEmpty()) measurePaint.measureText(label) else 0f
                val gap = if (iconW > 0 && label.isNotEmpty()) AndroidViewHandle.dpToPx(6) else 0
                val safetyPx = AndroidViewHandle.dpToPx(4)
                val requiredW = (textW + iconW + gap + paddingLeft + paddingRight + safetyPx).roundToInt()
                if (requiredW > measuredWidth) {
                    setMeasuredDimension(resolveSize(requiredW, widthMeasureSpec), measuredHeight)
                }
            }
        }
    }

    override fun dispatchTouchEvent(event: MotionEvent?): Boolean {
        if (implProvider()?.nativeWidget?.layerPassThrough == true) return false
        return super.dispatchTouchEvent(event)
    }

    override fun onDraw(canvas: Canvas) {
        backdropController.drawBackdropIfActive(canvas)
        backdropController.drawOverlayDrawable(canvas)
        super.onDraw(canvas)
        val impl = implProvider()
        val iconDrawable = impl?.resolvedStyledIconDrawable
        if (iconDrawable != null && width > 0 && height > 0) {
            if (text.isNullOrEmpty()) {
                val minSide = min(width, height)
                val maxSafe = (minSide - AndroidViewHandle.dpToPx(8)).coerceAtLeast(AndroidViewHandle.dpToPx(14))
                val targetSize = (minSide * 0.50f).roundToInt().coerceIn(
                    AndroidViewHandle.dpToPx(18).coerceAtMost(maxSafe),
                    AndroidViewHandle.dpToPx(44).coerceAtMost(maxSafe)
                )
                val left = (width - targetSize) / 2
                val top = (height - targetSize) / 2
                iconDrawable.setBounds(left, top, left + targetSize, top + targetSize)
                iconDrawable.draw(canvas)
            } else {
                val iconSize = impl.resolvedInlineIconSizePx.takeIf { it > 0 } ?: AndroidViewHandle.dpToPx(18)
                val gap = impl.resolvedInlineIconGapPx.takeIf { it > 0 } ?: AndroidViewHandle.dpToPx(6)
                val label = text?.toString().orEmpty()
                val textW = layout?.takeIf { it.lineCount > 0 }?.getLineWidth(0)
                    ?: run {
                        measurePaint.textSize = textSize
                        measurePaint.typeface = typeface ?: Typeface.DEFAULT
                        measurePaint.measureText(label)
                    }
                val basePadLeft = (paddingLeft - iconSize - gap).coerceAtLeast(0)
                val textBoxW = (width - paddingLeft - paddingRight).coerceAtLeast(0).toFloat()
                val textLeft = paddingLeft.toFloat() + ((textBoxW - textW) / 2f).coerceAtLeast(0f)
                val iconLeft = (textLeft - gap - iconSize).roundToInt().coerceAtLeast(basePadLeft)
                val contentH = (height - paddingTop - paddingBottom).coerceAtLeast(iconSize)
                val iconTop = paddingTop + (contentH - iconSize) / 2
                iconDrawable.setBounds(iconLeft, iconTop, iconLeft + iconSize, iconTop + iconSize)
                iconDrawable.draw(canvas)
            }
        }
    }
}
