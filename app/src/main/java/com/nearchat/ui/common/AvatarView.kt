package com.nearchat.ui.common

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.util.AttributeSet
import android.view.View
import androidx.core.content.ContextCompat
import com.nearchat.R

/** Circular avatar with a coloured background and the first character of a name. */
class AvatarView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private val circle = Paint(Paint.ANTI_ALIAS_FLAG)
    private val letter = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.WHITE
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    }

    var initial: String = ""
        set(value) {
            field = value
            invalidate()
        }

    var colorIndex: Int = 0
        set(value) {
            field = value
            invalidate()
        }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val radius = minOf(width, height) / 2f
        circle.color = ContextCompat.getColor(
            context,
            AVATAR_COLORS[Math.floorMod(colorIndex, AVATAR_COLORS.size)]
        )
        canvas.drawCircle(width / 2f, height / 2f, radius, circle)

        val text = initial.trim().take(1)
        if (text.isNotEmpty()) {
            letter.textSize = radius * 0.92f
            val metrics = letter.fontMetrics
            val baseline = height / 2f - (metrics.ascent + metrics.descent) / 2f
            canvas.drawText(text, width / 2f, baseline, letter)
        }
    }

    companion object {
        val AVATAR_COLORS = intArrayOf(
            R.color.avatar_blue,
            R.color.avatar_green,
            R.color.avatar_orange,
            R.color.avatar_purple,
            R.color.avatar_pink,
            R.color.avatar_teal
        )
    }
}
