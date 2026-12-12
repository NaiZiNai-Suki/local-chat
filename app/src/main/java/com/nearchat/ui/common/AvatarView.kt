package com.nearchat.ui.common

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.Typeface
import android.util.AttributeSet
import android.view.View
import androidx.core.content.ContextCompat
import com.nearchat.R

/** Circular avatar: a photo when one is set, otherwise a coloured initial. */
class AvatarView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private val circle = Paint(Paint.ANTI_ALIAS_FLAG)
    private val photo = Paint(Paint.ANTI_ALIAS_FLAG)
    private val matrix = Matrix()
    private var bitmap: Bitmap? = null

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

    fun setAvatarBitmap(value: Bitmap?) {
        bitmap = value
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val radius = minOf(width, height) / 2f
        val centerX = width / 2f
        val centerY = height / 2f

        val bmp = bitmap
        if (bmp != null && radius > 0f) {
            val scale = (radius * 2f) / minOf(bmp.width, bmp.height).toFloat()
            matrix.reset()
            matrix.setScale(scale, scale)
            matrix.postTranslate(
                centerX - bmp.width * scale / 2f,
                centerY - bmp.height * scale / 2f
            )
            photo.shader = BitmapShader(bmp, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply {
                setLocalMatrix(matrix)
            }
            canvas.drawCircle(centerX, centerY, radius, photo)
            return
        }

        circle.color = ContextCompat.getColor(
            context,
            AVATAR_COLORS[Math.floorMod(colorIndex, AVATAR_COLORS.size)]
        )
        canvas.drawCircle(centerX, centerY, radius, circle)

        val text = initial.trim().take(1)
        if (text.isNotEmpty()) {
            letter.textSize = radius * 0.92f
            val metrics = letter.fontMetrics
            val baseline = centerY - (metrics.ascent + metrics.descent) / 2f
            canvas.drawText(text, centerX, baseline, letter)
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
