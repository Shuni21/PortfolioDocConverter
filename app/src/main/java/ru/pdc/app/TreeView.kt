package ru.pdc.app

import android.content.Context
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.RectF
import android.os.SystemClock
import android.text.TextPaint
import android.util.TypedValue
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.widget.ScrollView
import androidx.core.content.ContextCompat

/**
 * Дерево портфолио с пунктирными связями, как на макете:
 * под иконкой родителя идёт вертикальный пунктир вниз к последнему потомку,
 * от него — горизонтальные отрезки к иконкам каждого потомка.
 */
class TreeView @JvmOverloads constructor(
    context: Context,
    attrs: android.util.AttributeSet? = null
) : View(context, attrs) {

    class Row(
        val name: String,
        val isDirectory: Boolean,
        val size: Long,
        val depth: Int,
        /** Относительный путь от корня портфолио; null — строка некликабельна. */
        val relPath: String?,
        var parent: Int = -1,
        var lastChild: Int = -1
    )

    var rows: List<Row> = emptyList()
        set(value) {
            field = value
            pressed = -1
            marqueeStart = SystemClock.uptimeMillis()
            requestLayout()
            invalidate()
        }

    var onRowClick: ((Row) -> Unit)? = null

    private val density = resources.displayMetrics.density
    private val rowHeight = 60f * density
    private val iconSlotWidth = 30f * density
    private val iconSlotHeight = 26f * density
    private val step = 30f * density
    private val padStart = 14f * density
    private val padEnd = 12f * density
    private val textGap = 10f * density

    private var pressed = -1
    private var downY = 0f
    private var lastY = 0f
    private var scrolling = false
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop

    // Бегущая строка для длинных названий: пауза в начале, прокрутка, пауза в конце.
    private val marqueeSpeed = 38f * density // пикселей в секунду
    private val marqueeStartPause = 1200L
    private val marqueeEndPause = 700L
    private var marqueeStart = SystemClock.uptimeMillis()

    private val textPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.text_primary)
        textSize = TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_SP,
            22f,
            resources.displayMetrics
        )
    }
    private val dashPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.text_primary)
        style = Paint.Style.STROKE
        strokeWidth = 2.2f * density
        strokeCap = Paint.Cap.ROUND
        pathEffect = DashPathEffect(floatArrayOf(0.01f, 6f * density), 0f)
    }
    private val pressPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.surface_secondary)
    }

    private val folderIcon = ContextCompat.getDrawable(context, R.drawable.ic_folder_description)
    private val fileIcon = ContextCompat.getDrawable(context, R.drawable.ic_description)
    private val pressRect = RectF()
    private val path = android.graphics.Path()

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val width =
            if (MeasureSpec.getMode(widthMeasureSpec) == MeasureSpec.UNSPECIFIED) {
                resources.displayMetrics.widthPixels
            } else {
                MeasureSpec.getSize(widthMeasureSpec)
            }
        val height = (rows.size * rowHeight).toInt() + paddingTop + paddingBottom
        setMeasuredDimension(width, height)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (rows.isEmpty()) return

        // Подсветка нажатой строки
        if (pressed in rows.indices) {
            val top = paddingTop + pressed * rowHeight
            pressRect.set(4f * density, top + 3f * density, width - 4f * density, top + rowHeight - 3f * density)
            canvas.drawRoundRect(pressRect, 10f * density, 10f * density, pressPaint)
        }

        // Пунктирные связи: сначала все линии одним путём
        path.reset()
        rows.forEachIndexed { index, row ->
            val centerY = paddingTop + index * rowHeight + rowHeight / 2
            if (row.lastChild >= 0) {
                val x = padStart + row.depth * step + iconSlotWidth / 2
                val y0 = paddingTop + index * rowHeight + (rowHeight - iconSlotHeight) / 2 + iconSlotHeight
                val y1 = paddingTop + row.lastChild * rowHeight + rowHeight / 2
                if (y1 > y0) {
                    path.moveTo(x, y0)
                    path.lineTo(x, y1)
                }
            }
            if (row.parent >= 0) {
                val parent = rows[row.parent]
                val x0 = padStart + parent.depth * step + iconSlotWidth / 2
                val x1 = padStart + row.depth * step
                if (x1 > x0) {
                    path.moveTo(x0, centerY)
                    path.lineTo(x1, centerY)
                }
            }
        }
        canvas.drawPath(path, dashPaint)

        // Иконки и подписи
        var needsMarquee = false
        val now = SystemClock.uptimeMillis()
        rows.forEachIndexed { index, row ->
            val top = paddingTop + index * rowHeight
            val iconLeft = padStart + row.depth * step
            val iconTop = top + (rowHeight - iconSlotHeight) / 2

            val icon = if (row.isDirectory) folderIcon else fileIcon
            if (icon != null && icon.intrinsicWidth > 0 && icon.intrinsicHeight > 0) {
                val scale = minOf(
                    iconSlotWidth / icon.intrinsicWidth,
                    iconSlotHeight / icon.intrinsicHeight
                )
                val iconWidth = icon.intrinsicWidth * scale
                val iconHeight = icon.intrinsicHeight * scale
                val left = iconLeft + (iconSlotWidth - iconWidth) / 2
                val iconTopCentered = iconTop + (iconSlotHeight - iconHeight) / 2
                icon.setBounds(
                    left.toInt(),
                    iconTopCentered.toInt(),
                    (left + iconWidth).toInt(),
                    (iconTopCentered + iconHeight).toInt()
                )
                icon.draw(canvas)
            }

            val textX = iconLeft + iconSlotWidth + textGap
            val available = width - textX - padEnd
            if (available <= 0f) return@forEachIndexed

            val fullWidth = textPaint.measureText(row.name)
            val baseline = top + rowHeight / 2 - (textPaint.descent() + textPaint.ascent()) / 2

            if (fullWidth > available) {
                // Название не помещается — запускаем бегущую строку.
                needsMarquee = true
                val overflow = fullWidth - available
                val durationMs = (overflow / marqueeSpeed * 1000f).toLong()
                val cycleMs = marqueeStartPause + durationMs + marqueeEndPause
                val t = (now - marqueeStart) % cycleMs
                val offset = when {
                    t < marqueeStartPause -> 0f
                    t < marqueeStartPause + durationMs ->
                        (t - marqueeStartPause) / 1000f * marqueeSpeed
                    else -> overflow
                }.coerceIn(0f, overflow)

                canvas.save()
                canvas.clipRect(textX, top + 2f, textX + available, top + rowHeight - 2f)
                canvas.drawText(row.name, textX - offset, baseline, textPaint)
                canvas.restore()
            } else {
                canvas.drawText(row.name, textX, baseline, textPaint)
            }
        }
        if (needsMarquee) postInvalidateOnAnimation()
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val index = ((event.y - paddingTop) / rowHeight).toInt()
        val valid = index in rows.indices && rows[index].relPath != null

        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downY = event.y
                lastY = event.y
                scrolling = false
                pressed = if (valid) index else -1
                invalidate()
                return true
            }

            MotionEvent.ACTION_MOVE -> {
                if (!scrolling && kotlin.math.abs(event.y - downY) > touchSlop) {
                    scrolling = true
                    pressed = -1
                    invalidate()
                }
                if (scrolling) {
                    val delta = (lastY - event.y).toInt()
                    if (delta != 0) findScrollView()?.scrollBy(0, delta)
                } else if (valid != (pressed >= 0)) {
                    pressed = if (valid) index else -1
                    invalidate()
                }
                lastY = event.y
                return true
            }

            MotionEvent.ACTION_UP -> {
                val click = !scrolling && pressed >= 0 && valid && index == pressed
                pressed = -1
                invalidate()
                if (click) {
                    performClick()
                    onRowClick?.invoke(rows[index])
                }
                return true
            }

            MotionEvent.ACTION_CANCEL -> {
                pressed = -1
                invalidate()
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    override fun performClick(): Boolean {
        super.performClick()
        return true
    }

    private fun findScrollView(): ScrollView? {
        var current: android.view.ViewParent? = parent
        while (current != null) {
            if (current is ScrollView) return current
            current = current.parent
        }
        return null
    }
}
