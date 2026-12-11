package com.nearchat.ui.common

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.annotation.ColorRes
import androidx.core.content.ContextCompat
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.nearchat.R

const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT

fun Context.dp(value: Int): Int = (value * resources.displayMetrics.density + 0.5f).toInt()
fun Context.colorOf(@ColorRes id: Int): Int = ContextCompat.getColor(this, id)

fun Context.textOf(
    text: CharSequence,
    sizeSp: Float = 13f,
    color: Int = colorOf(R.color.md_on_surface),
    medium: Boolean = false
): TextView = TextView(this).apply {
    this.text = text
    textSize = sizeSp
    setTextColor(color)
    includeFontPadding = false
    if (medium) typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
}

fun Context.screenColumn(): ScreenScroll = ScreenScroll(this)

/** Non-scrolling column for screens with a RecyclerView or a fixed bottom bar. */
fun Context.fixedColumn(): LinearLayout = LinearLayout(this).apply {
    orientation = LinearLayout.VERTICAL
    setPadding(dp(12), dp(8), dp(12), dp(6))
    layoutParams = ViewGroup.LayoutParams(MATCH, MATCH)
}

/**
 * Vertical column that scrolls when the 200dp round screen cannot fit all rows.
 * Behaves like a LinearLayout: addView() writes into the inner column.
 */
class ScreenScroll(context: Context) : android.widget.ScrollView(context) {

    val column: LinearLayout = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(context.dp(12), context.dp(8), context.dp(12), context.dp(6))
        layoutParams = ViewGroup.LayoutParams(MATCH, WRAP)
    }

    init {
        isFillViewport = true
        clipToPadding = false
        super.addView(column, ViewGroup.LayoutParams(MATCH, WRAP))
    }

    override fun addView(child: View?) {
        if (child === column) super.addView(child) else column.addView(child)
    }

    override fun addView(child: View?, params: ViewGroup.LayoutParams?) {
        if (child === column) super.addView(child, params) else column.addView(child, params)
    }

    override fun addView(child: View?, index: Int, params: ViewGroup.LayoutParams?) {
        if (child === column) super.addView(child, index, params) else column.addView(child, index, params)
    }

    override fun addView(child: View?, index: Int) {
        if (child === column) super.addView(child, index) else column.addView(child, index)
    }
}

fun Context.row(): LinearLayout = LinearLayout(this).apply {
    orientation = LinearLayout.HORIZONTAL
    gravity = Gravity.CENTER_VERTICAL
}

fun Context.space(widthDp: Int = 0, heightDp: Int = 0): View = View(this).apply {
    layoutParams = LinearLayout.LayoutParams(dp(widthDp), dp(heightDp))
}

fun Context.divider(): View = View(this).apply {
    setBackgroundColor(colorOf(R.color.md_outline_variant))
    layoutParams = LinearLayout.LayoutParams(MATCH, dp(1)).apply {
        topMargin = dp(6)
        bottomMargin = dp(6)
    }
}

fun Context.primaryButton(text: CharSequence): MaterialButton = MaterialButton(this).apply {
    this.text = text
    textSize = 13f
    isAllCaps = false
    setCornerRadius(dp(20))
    minHeight = dp(34)
    insetTop = 0
    insetBottom = 0
    setPadding(dp(12), 0, dp(12), 0)
    backgroundTintList = ColorStateList.valueOf(colorOf(R.color.md_primary_container))
    setTextColor(colorOf(R.color.md_on_primary_container))
    layoutParams = LinearLayout.LayoutParams(MATCH, dp(34))
}

fun Context.outlinedButton(text: CharSequence): MaterialButton = MaterialButton(this).apply {
    this.text = text
    textSize = 13f
    isAllCaps = false
    setCornerRadius(dp(20))
    minHeight = dp(34)
    insetTop = 0
    insetBottom = 0
    setPadding(dp(12), 0, dp(12), 0)
    strokeWidth = dp(1)
    strokeColor = ColorStateList.valueOf(colorOf(R.color.md_outline))
    backgroundTintList = ColorStateList.valueOf(0)
    setTextColor(colorOf(R.color.md_primary))
    layoutParams = LinearLayout.LayoutParams(MATCH, dp(34))
}

fun Context.textButton(text: CharSequence, color: Int = colorOf(R.color.md_primary)): MaterialButton =
    MaterialButton(this, null, com.google.android.material.R.attr.borderlessButtonStyle).apply {
        this.text = text
        textSize = 13f
        isAllCaps = false
        backgroundTintList = ColorStateList.valueOf(0)
        setTextColor(color)
        minWidth = 0
        minimumWidth = 0
        setPadding(dp(8), 0, dp(8), 0)
        layoutParams = LinearLayout.LayoutParams(WRAP, dp(40))
    }

fun Context.card(): MaterialCardView = MaterialCardView(this).apply {
    radius = dp(22).toFloat()
    cardElevation = 0f
    setCardBackgroundColor(colorOf(R.color.md_surface_container))
    strokeWidth = 0
    layoutParams = LinearLayout.LayoutParams(MATCH, WRAP)
}

fun Context.topBar(title: String, onBack: (() -> Unit)? = null): LinearLayout = row().apply {
    if (onBack != null) {
        val back = textButton("\u2039", colorOf(R.color.md_on_surface)).apply {
            textSize = 24f
            layoutParams = LinearLayout.LayoutParams(dp(36), dp(40))
            setOnClickListener { onBack() }
        }
        addView(back)
        addView(space(4))
    }
    val label = textOf(title, 16f, colorOf(R.color.md_on_surface), medium = true).apply {
        maxLines = 1
        ellipsize = android.text.TextUtils.TruncateAt.END
    }
    addView(label, LinearLayout.LayoutParams(0, WRAP, 1f))
}

fun LinearLayout.addLabel(
    text: CharSequence,
    sizeSp: Float = 13f,
    color: Int? = null,
    medium: Boolean = false
): TextView {
    val view = context.textOf(text, sizeSp, color ?: context.colorOf(R.color.md_on_surface), medium)
    addView(view, LinearLayout.LayoutParams(WRAP, WRAP))
    return view
}
