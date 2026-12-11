package com.nearchat.ui.common

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.util.AttributeSet
import android.view.View
import com.nearchat.R

/** Decorative radar used on the scan screen. */
class RadarView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = context.dp(1).toFloat()
    }
    private val dot = Paint(Paint.ANTI_ALIAS_FLAG)
    private val sweep = Paint(Paint.ANTI_ALIAS_FLAG)

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val cx = width / 2f
        val cy = height / 2f
        val maxRadius = minOf(width, height) / 2f - 2f

        ring.color = context.colorOf(R.color.md_outline_variant)
        for (i in 1..3) {
            canvas.drawCircle(cx, cy, maxRadius * i / 3f, ring)
        }

        sweep.color = context.colorOf(R.color.md_primary_container)
        sweep.alpha = 40
        canvas.drawCircle(cx, cy, maxRadius, sweep)
        sweep.alpha = 255

        dot.color = context.colorOf(R.color.md_primary)
        canvas.drawCircle(cx, cy, context.dp(3).toFloat(), dot)

        dot.color = context.colorOf(R.color.md_success)
        canvas.drawCircle(cx + maxRadius * 0.45f, cy - maxRadius * 0.35f, context.dp(3).toFloat(), dot)
        dot.color = context.colorOf(R.color.md_warning)
        canvas.drawCircle(cx - maxRadius * 0.55f, cy + maxRadius * 0.25f, context.dp(3).toFloat(), dot)
        dot.color = context.colorOf(R.color.avatar_purple)
        canvas.drawCircle(cx + maxRadius * 0.2f, cy + maxRadius * 0.6f, context.dp(3).toFloat(), dot)
    }
}
