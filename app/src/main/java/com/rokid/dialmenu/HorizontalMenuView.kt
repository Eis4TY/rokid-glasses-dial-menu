package com.rokid.dialmenu

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View
import androidx.core.content.ContextCompat
import kotlin.math.abs

/**
 * Horizontal carousel menu: icons are laid out left<->right with the selected
 * icon centered and highlighted; the rest sit to either side, dimmed. The
 * caller drives a continuous [scrollOffset] (icon units) plus a stable
 * [selectedIndex] each frame.
 */
class HorizontalMenuView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null, defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private var items: List<MenuItem> = emptyList()
    private var scrollOffset = 0f
    private var selectedIndex = -1

    private val density = resources.displayMetrics.density

    private val baseIconSizePx = 34f * density
    private val selectedIconSizePx = 48f * density
    private val spacingPx = 84f * density
    private val highlightPadPx = 12f * density
    private val cornerPx = 16f * density
    private val indicatorSpacingPx = 18f * density
    private val indicatorMajorHeightPx = 18f * density
    private val indicatorMinorHeightPx = 9f * density
    private val indicatorCursorWidthPx = 14f * density
    private val indicatorCursorHeightPx = 10f * density

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val indicatorPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val cursorPath = Path()
    private val highlightRect = RectF()

    private val colorHighlight = ContextCompat.getColor(context, R.color.selector_highlight)

    fun setMenuItems(items: List<MenuItem>) {
        this.items = items
        invalidate()
    }

    fun setScrollOffset(offset: Float) {
        if (scrollOffset != offset) {
            scrollOffset = offset
            invalidate()
        }
    }

    fun setSelectedIndex(index: Int) {
        if (selectedIndex != index) {
            selectedIndex = index
            invalidate()
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (items.isEmpty()) return
        val cx = width / 2f
        val cy = height / 2f

        drawIndicator(canvas, cx, cy - 116f * density)

        // Draw non-selected icons first, then the selected one on top.
        for (pass in 0..1) {
            for (i in items.indices) {
                val isSelected = i == selectedIndex
                if ((pass == 0 && isSelected) || (pass == 1 && !isSelected)) continue

                val rel = i - scrollOffset
                val x = cx + rel * spacingPx
                if (x < -spacingPx || x > width + spacingPx) continue

                val dist = abs(rel)
                val size = if (isSelected) selectedIconSizePx
                else baseIconSizePx * (1f - 0.12f * dist.coerceAtMost(3f))

                if (isSelected) {
                    val hs = size + highlightPadPx * 2f
                    highlightRect.set(x - hs / 2f, cy - hs / 2f, x + hs / 2f, cy + hs / 2f)
                    fillPaint.color = colorHighlight
                    fillPaint.alpha = 255
                    canvas.drawRoundRect(highlightRect, cornerPx, cornerPx, fillPaint)
                }

                val iconId = context.resources.getIdentifier(
                    items[i].icon, "drawable", context.packageName
                )
                if (iconId != 0) {
                    ContextCompat.getDrawable(context, iconId)?.let { d ->
                        d.setBounds(
                            (x - size / 2f).toInt(), (cy - size / 2f).toInt(),
                            (x + size / 2f).toInt(), (cy + size / 2f).toInt()
                        )
                        d.alpha = if (isSelected) 255
                        else (255 - 90f * dist.coerceAtMost(3f)).toInt().coerceAtLeast(70)
                        d.draw(canvas)
                    }
                }
            }
        }
    }

    private fun drawIndicator(canvas: Canvas, cx: Float, centerY: Float) {
        val count = items.size
        if (count <= 0) return

        val totalWidth = (count - 1) * indicatorSpacingPx
        val startX = cx - totalWidth / 2f

        for (i in 0 until count) {
            val x = startX + i * indicatorSpacingPx
            val isSelected = i == selectedIndex

            indicatorPaint.color = Color.WHITE
            indicatorPaint.strokeWidth = if (isSelected) 2.2f * density else 1.4f * density
            indicatorPaint.alpha = if (isSelected) 235 else 120
            indicatorPaint.style = Paint.Style.STROKE
            canvas.drawLine(
                x,
                centerY - indicatorMajorHeightPx / 2f,
                x,
                centerY + indicatorMajorHeightPx / 2f,
                indicatorPaint
            )

            if (i < count - 1) {
                indicatorPaint.strokeWidth = 1.1f * density
                indicatorPaint.alpha = 75
                for (j in 1..3) {
                    val minorX = x + indicatorSpacingPx * j / 4f
                    val minorHeight = if (j == 2) indicatorMinorHeightPx * 1.15f else indicatorMinorHeightPx
                    canvas.drawLine(
                        minorX,
                        centerY - minorHeight / 2f,
                        minorX,
                        centerY + minorHeight / 2f,
                        indicatorPaint
                    )
                }
            }
        }

        if (selectedIndex in 0 until count) {
            val selectedX = startX + selectedIndex * indicatorSpacingPx
            val arrowBottomY = centerY - indicatorMajorHeightPx / 2f - 5f * density
            val arrowTopY = arrowBottomY - indicatorCursorHeightPx

            cursorPath.reset()
            cursorPath.moveTo(selectedX - indicatorCursorWidthPx / 2f, arrowTopY)
            cursorPath.lineTo(selectedX + indicatorCursorWidthPx / 2f, arrowTopY)
            cursorPath.lineTo(selectedX, arrowBottomY)
            cursorPath.close()

            indicatorPaint.style = Paint.Style.FILL
            indicatorPaint.color = Color.WHITE
            indicatorPaint.alpha = 235
            canvas.drawPath(cursorPath, indicatorPaint)
        }

        indicatorPaint.alpha = 255
    }
}
