package com.nearchat.ui.chat

import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.Editable
import android.text.InputFilter
import android.text.TextWatcher
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.getSystemService
import androidx.fragment.app.DialogFragment
import androidx.lifecycle.lifecycleScope
import com.nearchat.R
import com.nearchat.appContainer
import com.nearchat.ui.common.colorOf
import com.nearchat.ui.common.dp
import com.nearchat.ui.common.textButton
import com.nearchat.ui.common.textOf
import kotlinx.coroutines.launch

/** O02 - full screen composer. Chat text uses the system IME. */
class InputSheet : DialogFragment() {

    private lateinit var edit: EditText
    private lateinit var counter: TextView
    private lateinit var send: TextView
    private var draftText: String = ""

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        val context = requireContext()
        val conversationId = requireArguments().getString(ARG_CONVERSATION).orEmpty()

        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(context.colorOf(R.color.md_background))
            setPadding(context.dp(16), context.dp(18), context.dp(16), context.dp(12))
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
            )
        }

        val top = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
        val close = context.textButton("×", context.colorOf(R.color.md_on_surface)).apply {
            textSize = 20f
            setOnClickListener { dismiss() }
        }
        top.addView(close)
        top.addView(
            context.textOf("发消息", 15f, context.colorOf(R.color.md_on_surface), true),
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )
        send = context.textButton("发送", context.colorOf(R.color.md_primary)).apply {
            isEnabled = false
            alpha = 0.4f
            setOnClickListener { submit() }
        }
        top.addView(send)
        root.addView(top)

        edit = EditText(context).apply {
            background = null
            hint = "说点什么…"
            textSize = 15f
            setTextColor(context.colorOf(R.color.md_on_surface))
            setHintTextColor(context.colorOf(R.color.md_on_surface_variant))
            gravity = Gravity.TOP or Gravity.START
            filters = arrayOf(InputFilter.LengthFilter(1000))
            minLines = 2
            maxLines = 4
            setPadding(0, context.dp(8), 0, context.dp(4))
        }
        root.addView(edit)

        counter = context.textOf("", 10f, context.colorOf(R.color.md_on_surface_variant)).apply {
            gravity = Gravity.END
            visibility = View.GONE
        }
        root.addView(counter)

        val chips = HorizontalScrollView(context).apply {
            isHorizontalScrollBarEnabled = false
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = context.dp(10) }
        }
        val chipRow = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
        chips.addView(chipRow)
        root.addView(chips)

        edit.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                val length = s?.length ?: 0
                draftText = s?.toString().orEmpty()
                counter.visibility = if (length >= 800) View.VISIBLE else View.GONE
                counter.text = "$length/1000"
                val enabled = s?.toString()?.isNotBlank() == true
                send.isEnabled = enabled
                send.alpha = if (enabled) 1f else 0.4f
            }
        })

        val repo = context.appContainer.chatRepository
        viewLifecycleOwner.lifecycleScope.launch {
            val draft = repo.loadDraft(conversationId)
            if (draft.isNotEmpty() && edit.text.isEmpty()) {
                edit.setText(draft)
                edit.setSelection(draft.length)
            }
            repo.phrases().forEach { phrase ->
                val chip = TextView(context).apply {
                    text = phrase.text
                    textSize = 11f
                    setTextColor(context.colorOf(R.color.md_on_surface))
                    setPadding(context.dp(10), context.dp(6), context.dp(10), context.dp(6))
                    background = GradientDrawable().apply {
                        cornerRadius = context.dp(12).toFloat()
                        setColor(context.colorOf(R.color.md_surface_container_high))
                    }
                    setOnClickListener {
                        val value = phrase.text
                        if (edit.length() + value.length <= 1000) {
                            edit.text.append(value)
                            edit.setSelection(edit.length())
                        }
                    }
                }
                chipRow.addView(chip, LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { rightMargin = context.dp(6) })
            }
        }

        return root
    }

    override fun onStart() {
        super.onStart()
        dialog?.window?.apply {
            setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            setBackgroundDrawable(ColorDrawable(Color.BLACK))
            setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        }
        edit.postDelayed({
            edit.requestFocus()
            val imm = requireContext().getSystemService<InputMethodManager>()
            imm?.showSoftInput(edit, InputMethodManager.SHOW_IMPLICIT)
        }, 120)
    }

    override fun onDismiss(dialog: android.content.DialogInterface) {
        val context = context ?: return
        val conversationId = arguments?.getString(ARG_CONVERSATION).orEmpty()
        val text = draftText
        context.appContainer.appScope.launch {
            context.appContainer.chatRepository.saveDraft(conversationId, text)
        }
        super.onDismiss(dialog)
    }

    private fun submit() {
        val text = edit.text.toString().trim()
        if (text.isEmpty()) return
        val imm = requireContext().getSystemService<InputMethodManager>()
        imm?.hideSoftInputFromWindow(edit.windowToken, 0)
        parentFragmentManager.setFragmentResult(
            RESULT_KEY,
            Bundle().apply { putString(RESULT_TEXT, text) }
        )
        draftText = ""
        edit.setText("")
        dismiss()
    }

    companion object {
        const val RESULT_KEY = "chat_send_result"
        const val RESULT_TEXT = "text"
        private const val ARG_CONVERSATION = "conversationId"

        fun newInstance(conversationId: String) = InputSheet().apply {
            arguments = Bundle().apply { putString(ARG_CONVERSATION, conversationId) }
        }
    }
}
