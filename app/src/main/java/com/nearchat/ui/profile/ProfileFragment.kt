package com.nearchat.ui.profile

import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import androidx.activity.result.contract.ActivityResultContracts
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.google.android.material.button.MaterialButton
import com.nearchat.R
import com.nearchat.appContainer
import com.nearchat.core.nav.NavigationHost
import com.nearchat.core.nav.Screen
import com.nearchat.data.media.AvatarStore
import com.nearchat.ui.common.AvatarView
import com.nearchat.ui.common.colorOf
import com.nearchat.ui.common.dp
import com.nearchat.ui.common.primaryButton
import com.nearchat.ui.common.row
import com.nearchat.ui.common.screenColumn
import com.nearchat.ui.common.space
import com.nearchat.ui.common.textOf
import com.nearchat.ui.common.topBar
import kotlinx.coroutines.launch

/** P02 - nickname and avatar, used both on first run and from settings. */
class ProfileFragment : Fragment() {

    private var selectedColor = 0
    private var firstRun = false

    private lateinit var avatar: AvatarView
    private lateinit var input: EditText
    private lateinit var submit: MaterialButton

    private val pickImage = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri == null) return@registerForActivityResult
        val context = requireContext()
        val path = AvatarStore.save(context, uri) ?: return@registerForActivityResult
        context.appContainer.prefs.avatarPath = path
        avatar.setAvatarBitmap(AvatarStore.load(path))
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        val context = requireContext()
        val prefs = context.appContainer.prefs
        firstRun = !prefs.onboardingCompleted
        selectedColor = prefs.avatarColor

        val root = context.screenColumn()
        val nav = (requireActivity() as NavigationHost).navigator
        if (!firstRun) {
            root.addView(
                context.topBar(
                    "昵称与头像",
                    if (nav.canGoBack()) ({ nav.back() }) else null
                )
            )
        } else {
            root.addView(
                context.textOf("给自己起个名字", 16f, context.colorOf(R.color.md_on_surface), true)
            )
            root.addView(context.space(heightDp = 2))
        }

        avatar = AvatarView(context).apply {
            initial = prefs.nickname
            colorIndex = selectedColor
            setAvatarBitmap(AvatarStore.load(prefs.avatarPath))
        }
        val avatarRow = context.row().apply { gravity = android.view.Gravity.CENTER_HORIZONTAL }
        avatarRow.addView(avatar, LinearLayout.LayoutParams(context.dp(40), context.dp(40)))
        root.addView(avatarRow, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = context.dp(2) })

        val pick = context.textOf("选择头像", 10f, context.colorOf(R.color.md_primary))
        pick.gravity = android.view.Gravity.CENTER_HORIZONTAL
        pick.setPadding(0, context.dp(2), 0, context.dp(2))
        pick.setOnClickListener { pickImage.launch("image/*") }
        root.addView(pick, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ))

        input = EditText(context).apply {
            hint = "昵称（2–12 个字）"
            setText(prefs.nickname)
            setSingleLine(true)
            setSelectAllOnFocus(true)
            textSize = 14f
            setPadding(context.dp(12), 0, context.dp(12), 0)
            background = android.graphics.drawable.GradientDrawable().apply {
                cornerRadius = context.dp(14).toFloat()
                setColor(context.colorOf(R.color.md_surface))
                setStroke(context.dp(1), context.colorOf(R.color.md_outline))
            }
        }
        root.addView(input, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            context.dp(42)
        ))

        val colors = context.row().apply { setPadding(0, context.dp(6), 0, 0) }
        repeat(AvatarView.AVATAR_COLORS.size) { index ->
            val dot = View(context).apply {
                background = dotDrawable(index, index == selectedColor)
                setOnClickListener {
                    selectedColor = index
                    avatar.colorIndex = index
                    colors.children().forEachIndexed { i, child ->
                        child.background = dotDrawable(i, i == index)
                    }
                }
            }
            colors.addView(dot, LinearLayout.LayoutParams(context.dp(20), context.dp(20)).apply {
                leftMargin = context.dp(4)
                rightMargin = context.dp(4)
            })
        }
        root.addView(colors)

        submit = context.primaryButton(if (firstRun) "下一步" else "保存")
        submit.setOnClickListener { save() }
        root.addView(submit, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            context.dp(34)
        ).apply { topMargin = context.dp(6) })

        input.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                avatar.initial = s?.toString().orEmpty()
                validate()
            }

            override fun afterTextChanged(s: Editable?) = Unit
        })
        validate()
        return root
    }

    private fun validate() {
        val length = input.text.toString().trim().length
        val valid = length in 2..12
        submit.isEnabled = valid
        submit.alpha = if (valid) 1f else 0.4f
    }

    private fun save() {
        val name = input.text.toString().trim()
        if (name.length !in 2..12) return
        val context = requireContext()
        val nav = (requireActivity() as NavigationHost).navigator
        viewLifecycleOwner.lifecycleScope.launch {
            context.appContainer.chatRepository.saveProfile(name, selectedColor)
            if (firstRun) {
                context.appContainer.prefs.onboardingCompleted = true
                nav.start(Screen.Home)
            } else {
                nav.back()
            }
        }
    }

    private fun dotDrawable(colorIndex: Int, selected: Boolean) = android.graphics.drawable.GradientDrawable().apply {
        val ctx = requireContext()
        shape = android.graphics.drawable.GradientDrawable.OVAL
        setColor(ctx.colorOf(AvatarView.AVATAR_COLORS[colorIndex]))
        if (selected) {
            setStroke(ctx.dp(2), ctx.colorOf(R.color.md_on_surface))
        }
    }
}

private fun ViewGroup.children(): List<View> = (0 until childCount).map { getChildAt(it) }
