package com.nearchat.ui.settings

import android.os.Bundle
import android.text.InputFilter
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Toast
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import com.nearchat.R
import com.nearchat.appContainer
import com.nearchat.core.nav.NavigationHost
import com.nearchat.ui.common.colorOf
import com.nearchat.ui.common.dp
import com.nearchat.ui.common.screenColumn
import com.nearchat.ui.common.textButton
import com.nearchat.ui.common.textOf
import com.nearchat.ui.common.topBar
import kotlinx.coroutines.launch

/** P10 - edit the six quick phrases. */
class PhrasesFragment : Fragment() {

    private val fields = mutableListOf<EditText>()

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        val context = requireContext()
        val nav = (requireActivity() as NavigationHost).navigator

        val root = context.screenColumn()
        root.addView(context.topBar("快捷短语") { nav.back() })

        val scroll = ScrollView(context)
        val content = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        scroll.addView(content)
        root.addView(scroll, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f
        ))

        repeat(6) {
            val layout = TextInputLayout(context).apply {
                boxBackgroundMode = TextInputLayout.BOX_BACKGROUND_OUTLINE
                setBoxCornerRadii(context.dp(12).toFloat(), context.dp(12).toFloat(), context.dp(12).toFloat(), context.dp(12).toFloat())
                hint = "短语 ${it + 1}"
                isCounterEnabled = true
                counterMaxLength = 20
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = context.dp(6) }
            }
            val edit = TextInputEditText(context).apply {
                filters = arrayOf(InputFilter.LengthFilter(20))
                textSize = 12f
                setPadding(0, context.dp(2), 0, context.dp(2))
            }
            layout.addView(edit)
            content.addView(layout)
            fields.add(edit)
        }

        val actions = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = android.view.Gravity.CENTER_VERTICAL
        }
        val reset = context.textButton("恢复默认")
        reset.setOnClickListener {
            DEFAULTS.forEachIndexed { index, text -> fields[index].setText(text) }
        }
        actions.addView(reset, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val save = context.textButton("保存", context.colorOf(R.color.md_primary))
        save.setOnClickListener { save() }
        actions.addView(save)
        root.addView(actions)

        viewLifecycleOwner.lifecycleScope.launch {
            val phrases = context.appContainer.chatRepository.phrases()
            val texts = if (phrases.isEmpty()) DEFAULTS else phrases.take(6).map { it.text }
            texts.forEachIndexed { index, text ->
                fields.getOrNull(index)?.setText(text)
            }
        }

        return root
    }

    private fun save() {
        val context = requireContext()
        val texts = fields.map { it.text.toString().trim() }
        if (texts.any { it.isEmpty() }) {
            Toast.makeText(context, "短语不能为空", Toast.LENGTH_SHORT).show()
            return
        }
        if (texts.any { it.length > 20 }) {
            Toast.makeText(context, "每条最多 20 个字", Toast.LENGTH_SHORT).show()
            return
        }
        viewLifecycleOwner.lifecycleScope.launch {
            context.appContainer.chatRepository.savePhrases(texts)
            Toast.makeText(context, "已保存", Toast.LENGTH_SHORT).show()
        }
    }

    companion object {
        private val DEFAULTS = listOf("在吗", "好的", "马上到", "收到", "晚点说", "先走了")
    }
}
