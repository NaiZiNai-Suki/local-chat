package com.nearchat.ui.createroom

import android.content.res.ColorStateList
import android.os.Bundle
import android.text.InputFilter
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.google.android.material.button.MaterialButton
import com.google.android.material.materialswitch.MaterialSwitch
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import com.nearchat.R
import com.nearchat.appContainer
import com.nearchat.core.nav.NavigationHost
import com.nearchat.core.nav.Screen
import com.nearchat.core.permissions.Permissions
import com.nearchat.data.model.RoomMode
import com.nearchat.ui.common.PasscodePad
import com.nearchat.ui.common.colorOf
import com.nearchat.ui.common.dp
import com.nearchat.ui.common.primaryButton
import com.nearchat.ui.common.row
import com.nearchat.ui.common.screenColumn
import com.nearchat.ui.common.space
import com.nearchat.ui.common.textOf
import com.nearchat.ui.common.topBar
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** P04 - create a room: name, optional passcode, direct or relay mode. */
class CreateRoomFragment : Fragment() {

    private var mode = RoomMode.DIRECT
    private var passcodeEnabled = false
    private var creating = false

    private lateinit var nameInput: EditText
    private lateinit var createButton: MaterialButton
    private lateinit var directButton: MaterialButton
    private lateinit var relayButton: MaterialButton
    private lateinit var modeDescription: TextView
    private lateinit var passcodePad: PasscodePad

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        val context = requireContext()
        val prefs = context.appContainer.prefs
        val nav = (requireActivity() as NavigationHost).navigator

        val frame = android.widget.FrameLayout(context)
        val root = context.screenColumn()
        frame.addView(
            root,
            android.widget.FrameLayout.LayoutParams(
                android.widget.FrameLayout.LayoutParams.MATCH_PARENT,
                android.widget.FrameLayout.LayoutParams.MATCH_PARENT
            )
        )
        root.addView(context.topBar("创建房间") { nav.back() })

        nameInput = EditText(context).apply {
            hint = "房间名"
            setText(prefs.nickname + "的房间")
            filters = arrayOf(InputFilter.LengthFilter(16))
            setSingleLine(true)
            textSize = 14f
            setPadding(context.dp(12), 0, context.dp(12), 0)
            background = android.graphics.drawable.GradientDrawable().apply {
                cornerRadius = context.dp(14).toFloat()
                setColor(context.colorOf(R.color.md_surface))
                setStroke(context.dp(1), context.colorOf(R.color.md_outline))
            }
        }
        root.addView(nameInput, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            context.dp(44)
        ))

        val passcodeRow = context.row().apply {
            setPadding(0, context.dp(6), 0, context.dp(2))
        }
        passcodeRow.addView(
            context.textOf("口令保护", 14f, context.colorOf(R.color.md_on_surface), true),
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        )
        val passcodeSwitch = MaterialSwitch(context).apply {
            isChecked = false
            setOnCheckedChangeListener { _, checked ->
                passcodeEnabled = checked
                passcodePad.visibility = if (checked) View.VISIBLE else View.GONE
                validate()
            }
        }
        passcodeRow.addView(passcodeSwitch)
        root.addView(passcodeRow)

        passcodePad = PasscodePad(context).apply {
            visibility = View.GONE
            onDigit = { validate() }
        }
        root.addView(passcodePad)

        root.addView(context.space(heightDp = 2))
        root.addView(context.textOf("连接模式", 11f, context.colorOf(R.color.md_on_surface_variant)))

        val modes = context.row().apply { setPadding(0, context.dp(4), 0, 0) }
        directButton = MaterialButton(context).apply {
            text = "直连"
            textSize = 13f
            isAllCaps = false
            setCornerRadius(context.dp(20))
            layoutParams = LinearLayout.LayoutParams(0, context.dp(38), 1f).apply {
                rightMargin = context.dp(4)
            }
            setOnClickListener { selectMode(RoomMode.DIRECT) }
        }
        relayButton = MaterialButton(context).apply {
            text = "中转"
            textSize = 13f
            isAllCaps = false
            setCornerRadius(context.dp(20))
            layoutParams = LinearLayout.LayoutParams(0, context.dp(38), 1f).apply {
                leftMargin = context.dp(4)
            }
            setOnClickListener { selectMode(RoomMode.RELAY) }
        }
        modes.addView(directButton)
        modes.addView(relayButton)
        root.addView(modes)

        modeDescription = context.textOf(
            "",
            9f,
            context.colorOf(R.color.md_on_surface_variant)
        ).apply { setPadding(0, context.dp(2), 0, 0) }
        root.addView(modeDescription)

        root.setPadding(
            0, 0, 0, context.dp(60)
        )
        createButton = context.primaryButton("创建并进入")
        createButton.setOnClickListener { createRoom() }
        val bar = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(context.colorOf(R.color.md_background))
            setPadding(context.dp(20), context.dp(8), context.dp(20), context.dp(6))
        }
        bar.addView(createButton, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            context.dp(36)
        ))
        frame.addView(
            bar,
            android.widget.FrameLayout.LayoutParams(
                android.widget.FrameLayout.LayoutParams.MATCH_PARENT,
                android.widget.FrameLayout.LayoutParams.WRAP_CONTENT
            ).apply { gravity = android.view.Gravity.BOTTOM }
        )

        selectMode(RoomMode.DIRECT)
        validate()
        return frame
    }

    private fun selectMode(value: RoomMode) {
        mode = value
        val context = requireContext()
        val selectedBg = context.colorOf(R.color.md_primary_container)
        val selectedText = context.colorOf(R.color.md_on_primary_container)
        val normalBg = context.colorOf(R.color.md_surface_container_high)
        val normalText = context.colorOf(R.color.md_on_surface)

        directButton.backgroundTintList =
            ColorStateList.valueOf(if (value == RoomMode.DIRECT) selectedBg else normalBg)
        directButton.setTextColor(if (value == RoomMode.DIRECT) selectedText else normalText)
        relayButton.backgroundTintList =
            ColorStateList.valueOf(if (value == RoomMode.RELAY) selectedBg else normalBg)
        relayButton.setTextColor(if (value == RoomMode.RELAY) selectedText else normalText)

        modeDescription.text = if (value == RoomMode.DIRECT) {
            "大家互相直连，房主离开也不影响聊天。"
        } else {
            "所有人只连房主，更省电；房主离开则房间结束。"
        }
    }

    private fun validate() {
        val nameOk = nameInput.text.toString().trim().isNotEmpty()
        val passOk = !passcodeEnabled || passcodePad.value().length == 4
        createButton.isEnabled = !creating && nameOk && passOk
        createButton.alpha = if (createButton.isEnabled) 1f else 0.4f
    }

    private fun createRoom() {
        if (creating) return
        val context = requireContext()
        val nav = (requireActivity() as NavigationHost).navigator
        if (!Permissions.bluetoothOn(context) || !Permissions.hasBlePermissions(context)) {
            Toast.makeText(context, "请先开启蓝牙和附近设备权限", Toast.LENGTH_SHORT).show()
            nav.go(Screen.Permissions)
            return
        }
        val name = nameInput.text.toString().trim()
        if (name.isEmpty()) return
        val passcode = if (passcodeEnabled) passcodePad.value() else null
        if (passcodeEnabled && (passcode == null || passcode.length != 4)) {
            Toast.makeText(context, "请设置 4 位口令", Toast.LENGTH_SHORT).show()
            return
        }
        creating = true
        createButton.text = "正在创建…"
        validate()

        viewLifecycleOwner.lifecycleScope.launch {
            val room = withTimeoutOrNull(5_000) {
                context.appContainer.chatRepository.createRoom(name, mode, passcode)
            }
            creating = false
            createButton.text = "创建并进入"
            validate()
            if (room == null) {
                Toast.makeText(context, "创建失败，请确认蓝牙已开启", Toast.LENGTH_SHORT).show()
            } else {
                runCatching {
                    context.appContainer.roomManager.hostRoom(room, passcode?.hashCode() ?: 0)
                }
                nav.go(Screen.GroupChat(room.id))
            }
        }
    }
}
