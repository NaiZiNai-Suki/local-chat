package com.nearchat.ui.common

import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.util.AttributeSet
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.google.android.material.button.MaterialButton
import com.nearchat.R

/**
 * A 4-digit passcode entry pad drawn by the app: four dots plus a 3x4 numeric
 * keypad. Used when creating a room and when joining a protected room, so the
 * system keyboard never covers the entry.
 */
class PasscodePad @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : LinearLayout(context, attrs) {

    var onComplete: ((String) -> Unit)? = null
    var onDigit: (() -> Unit)? = null

    private val entered = StringBuilder()
    private val dots = mutableListOf<View>()
    private var errorView: TextView? = null

    private val dotSize = context.dp(12)

    init {
        orientation = VERTICAL
        gravity = Gravity.CENTER_HORIZONTAL
        buildDots()
        buildKeys()
        errorView = context.textOf("", 12f, context.colorOf(R.color.md_error)).apply {
            layoutParams = LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = context.dp(4) }
            gravity = Gravity.CENTER_HORIZONTAL
            visibility = GONE
        }
        addView(errorView)
    }

    private fun buildDots() {
        val row = context.row().apply { gravity = Gravity.CENTER_HORIZONTAL }
        repeat(4) {
            val dot = View(context).apply {
                layoutParams = LinearLayout.LayoutParams(dotSize, dotSize).apply {
                    leftMargin = context.dp(5)
                    rightMargin = context.dp(5)
                }
            }
            dots += dot
            row.addView(dot)
        }
        addView(row, LinearLayout.LayoutParams(WRAP, WRAP).apply { bottomMargin = context.dp(8) })
        updateDots()
    }

    private fun buildKeys() {
        val labels = listOf(
            listOf("1", "2", "3"),
            listOf("4", "5", "6"),
            listOf("7", "8", "9"),
            listOf("", "0", "\u232B")
        )
        labels.forEach { line ->
            val row = context.row()
            line.forEach { label ->
                if (label.isEmpty()) {
                    row.addView(context.space(), LinearLayout.LayoutParams(0, context.dp(44), 1f))
                } else {
                    val key = MaterialButton(context, null, com.google.android.material.R.attr.borderlessButtonStyle).apply {
                        text = label
                        textSize = if (label.length > 1) 16f else 18f
                        isAllCaps = false
                        minWidth = 0
                        minimumWidth = 0
                        setPadding(0, 0, 0, 0)
                        setTextColor(context.colorOf(R.color.md_on_surface))
                        backgroundTintList = android.content.res.ColorStateList.valueOf(
                            context.colorOf(R.color.md_surface_container_high)
                        )
                        setCornerRadius(context.dp(14))
                        setOnClickListener {
                            if (label == "\u232B") backspace() else digit(label)
                        }
                    }
                    row.addView(key, LinearLayout.LayoutParams(0, context.dp(44), 1f).apply {
                        leftMargin = context.dp(3)
                        rightMargin = context.dp(3)
                        topMargin = context.dp(3)
                        bottomMargin = context.dp(3)
                    })
                }
            }
            addView(row, LinearLayout.LayoutParams(MATCH, WRAP))
        }
    }

    private fun digit(value: String) {
        if (entered.length >= 4) return
        entered.append(value)
        onDigit?.invoke()
        updateDots()
        if (entered.length == 4) onComplete?.invoke(entered.toString())
    }

    private fun backspace() {
        if (entered.isNotEmpty()) {
            entered.deleteCharAt(entered.length - 1)
            updateDots()
        }
    }

    fun clear() {
        entered.clear()
        updateDots()
    }

    fun showError(message: String) {
        errorView?.text = message
        errorView?.visibility = if (message.isEmpty()) View.GONE else View.VISIBLE
    }

    fun value(): String = entered.toString()

    private fun updateDots() {
        dots.forEachIndexed { index, dot ->
            val filled = index < entered.length
            dot.background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(
                    if (filled) ContextCompat.getColor(context, R.color.md_primary_container)
                    else android.graphics.Color.TRANSPARENT
                )
                setStroke(context.dp(1), ContextCompat.getColor(context, R.color.md_outline))
            }
        }
    }
}
