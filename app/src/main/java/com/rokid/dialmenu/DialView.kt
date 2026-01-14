package com.rokid.dialmenu

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View
import androidx.core.content.ContextCompat
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.min

class DialView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null, defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var menuItems: List<MenuItem> = emptyList()
    private var selectedIndex = -1
    private val dialRect = RectF()
    private var radius = 0f
    private var centerX = 0f
    private var centerY = 0f

    // Colors
    private val colorBackground = ContextCompat.getColor(context, R.color.dial_background)
    private val colorHighlight = ContextCompat.getColor(context, R.color.selector_highlight)

    fun setMenuItems(items: List<MenuItem>) {
        this.menuItems = items
        invalidate()
    }

    fun setSelectedIndex(index: Int) {
        if (this.selectedIndex != index) {
            this.selectedIndex = index
            invalidate()
        }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        centerX = w / 2f
        centerY = h / 2f
        // Leave some padding
        radius = min(w, h) / 2f * 0.8f
        dialRect.set(centerX - radius, centerY - radius, centerX + radius, centerY + radius)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (menuItems.isEmpty()) return

        val sectorAngle = 360f / menuItems.size
        // Shift start angle so that index 0 is at Top (270 degrees)
        // DrawArc starts at 3 o'clock (0 degrees).
        // To have sector 0 centered at 270:
        // Sector 0 range: 270 - 22.5 to 270 + 22.5
        // Start angle = 270 - 22.5 = 247.5
        val startOffset = 270f - (sectorAngle / 2f)

        for (i in menuItems.indices) {
            val startAngle = startOffset + (i * sectorAngle)
            
            // Draw Sector Background
            paint.style = Paint.Style.FILL
            if (i == selectedIndex) {
                paint.color = colorHighlight
                paint.alpha = 255
            } else {
                paint.color = colorBackground
                // colorBackground is #80000000 so alpha is already handled by color, 
                // but we can ensure consistency if we want
            }
            
            canvas.drawArc(dialRect, startAngle, sectorAngle, true, paint)

            // Draw Icon
            // Calculate icon position
            // Icon should be at middle of sector
            val midAngleDeg = startAngle + (sectorAngle / 2f)
            val midAngleRad = Math.toRadians(midAngleDeg.toDouble())
            
            // Place icon at 60% of radius
            val iconDist = radius * 0.6f
            val iconX = centerX + iconDist * cos(midAngleRad).toFloat()
            val iconY = centerY + iconDist * sin(midAngleRad).toFloat()

            val item = menuItems[i]
            val iconId = context.resources.getIdentifier(item.icon, "drawable", context.packageName)
            if (iconId != 0) {
                val drawable = ContextCompat.getDrawable(context, iconId)
                drawable?.let {
                    // 32dp size? PRD says actual size 32*32. 
                    // Let's assume the pngs are sized correctly or we scale them.
                    // Let's use intrinsic size or fixed size. 
                    // PRD: "icon is 2x, actual size 32*32". So 32dp?
                    val size = (32 * resources.displayMetrics.density).toInt()
                    val halfSize = size / 2
                    it.setBounds(
                        (iconX - halfSize).toInt(),
                        (iconY - halfSize).toInt(), 
                        (iconX + halfSize).toInt(), 
                        (iconY + halfSize).toInt()
                    )
                    
                    if (i == selectedIndex) {
                        it.alpha = 255
                    } else {
                        it.alpha = 128 // Semi-transparent
                    }
                    it.draw(canvas)
                }
            }
        }
    }
}
