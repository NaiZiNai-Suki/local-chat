package com.nearchat.ui.chat

import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.nearchat.R
import com.nearchat.appContainer
import com.nearchat.core.nav.NavigationHost
import com.nearchat.core.nav.Screen
import com.nearchat.data.db.MemberEntity
import com.nearchat.ui.common.AvatarView
import com.nearchat.ui.common.colorOf
import com.nearchat.ui.common.dp
import com.nearchat.ui.common.outlinedButton
import com.nearchat.ui.common.textOf
import kotlinx.coroutines.launch

/** O01 - member list with private chat, remove and leave/dissolve. */
class MembersSheet : BottomSheetDialogFragment() {

    private val roomId: String by lazy { requireArguments().getString(ARG_ROOM_ID).orEmpty() }
    private lateinit var rows: LinearLayout
    private lateinit var title: TextView
    private lateinit var action: TextView
    private var selfIsHost = false

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        val context = requireContext()
        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(context.dp(18), context.dp(14), context.dp(18), context.dp(10))
            background = GradientDrawable().apply {
                cornerRadii = floatArrayOf(
                    context.dp(24).toFloat(), context.dp(24).toFloat(),
                    context.dp(24).toFloat(), context.dp(24).toFloat(),
                    0f, 0f, 0f, 0f
                )
                setColor(context.colorOf(R.color.md_surface_container))
            }
        }
        title = context.textOf("成员", 14f, context.colorOf(R.color.md_on_surface), true)
        root.addView(title)
        rows = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, context.dp(4), 0, context.dp(4))
        }
        root.addView(rows)

        action = context.textOf("退出房间", 13f, context.colorOf(R.color.md_error), true)
        action.gravity = Gravity.CENTER
        action.setPadding(0, context.dp(10), 0, context.dp(10))
        action.setOnClickListener { confirmLeave() }
        root.addView(action)

        return root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val repo = requireContext().appContainer.chatRepository
        val prefs = requireContext().appContainer.prefs

        viewLifecycleOwner.lifecycleScope.launch {
            repo.observeMembers(roomId).collect { members ->
                selfIsHost = members.firstOrNull { it.deviceId == prefs.deviceId }?.isHost == true
                render(members)
            }
        }
        viewLifecycleOwner.lifecycleScope.launch {
            val room = repo.room(roomId)
            if (room != null) title.text = "成员 ${room.name}"
        }
    }

    private fun render(members: List<MemberEntity>) {
        val context = requireContext()
        rows.removeAllViews()
        title.text = "成员 ${members.size}/6"
        action.text = if (selfIsHost) "解散房间" else "退出房间"
        action.setTextColor(context.colorOf(R.color.md_error))
        val prefs = context.appContainer.prefs

        members.forEach { member ->
            val row = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, context.dp(6), 0, context.dp(6))
            }
            val avatar = AvatarView(context).apply {
                initial = member.name
                colorIndex = member.avatarColor
                layoutParams = LinearLayout.LayoutParams(context.dp(28), context.dp(28))
            }
            row.addView(avatar)
            val column = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(context.dp(8), 0, 0, 0)
            }
            column.addView(context.textOf(member.name, 13f, context.colorOf(R.color.md_on_surface), true))
            val role = buildString {
                if (member.isHost) append("房主 · ")
                append(if (member.online) "在线" else "离线")
                if (member.deviceId == prefs.deviceId) append(" · 我")
            }
            column.addView(context.textOf(role, 10f, context.colorOf(R.color.md_on_surface_variant)))
            row.addView(column, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

            if (member.unreadCount > 0 && member.deviceId != prefs.deviceId) {
                val badge = TextView(context).apply {
                    text = if (member.unreadCount > 9) "9+" else member.unreadCount.toString()
                    textSize = 10f
                    setTextColor(android.graphics.Color.WHITE)
                    gravity = Gravity.CENTER
                    setPadding(context.dp(6), context.dp(1), context.dp(6), context.dp(1))
                    background = GradientDrawable().apply {
                        cornerRadius = context.dp(9).toFloat()
                        setColor(context.colorOf(R.color.md_error))
                    }
                }
                row.addView(badge)
            }

            if (member.deviceId != prefs.deviceId) {
                row.setOnClickListener {
                    dismiss()
                    (requireActivity() as NavigationHost).navigator
                        .go(Screen.PrivateChat(roomId, member.deviceId))
                }
                if (selfIsHost) {
                    row.setOnLongClickListener {
                        MaterialAlertDialogBuilder(context)
                            .setTitle("移出 ${member.name}？")
                            .setMessage("对方会收到离开提示。")
                            .setPositiveButton("移出") { _, _ ->
                                viewLifecycleOwner.lifecycleScope.launch {
                                    context.appContainer.chatRepository.removeMember(roomId, member.deviceId)
                                    Toast.makeText(context, "已移出", Toast.LENGTH_SHORT).show()
                                }
                            }
                            .setNegativeButton("取消", null)
                            .show()
                        true
                    }
                }
            }
            rows.addView(row)
        }
    }

    private fun confirmLeave() {
        val context = requireContext()
        val message = if (selfIsHost) "解散后所有人都将离开，聊天记录会清空。" else "退出后聊天记录会清空。"
        MaterialAlertDialogBuilder(context)
            .setTitle(if (selfIsHost) "解散房间？" else "退出房间？")
            .setMessage(message)
            .setPositiveButton(if (selfIsHost) "解散" else "退出") { _, _ ->
                viewLifecycleOwner.lifecycleScope.launch {
                    val container = context.appContainer
                    if (selfIsHost) {
                        container.roomManager.dissolveRoom(roomId)
                    } else {
                        container.roomManager.stop()
                        container.chatRepository.leaveRoom(roomId)
                    }
                    dismiss()
                    (requireActivity() as NavigationHost).navigator.start(Screen.Home)
                }
            }
            .setNegativeButton("取消", null)
            .show()
    }

    companion object {
        private const val ARG_ROOM_ID = "roomId"

        fun newInstance(roomId: String) = MembersSheet().apply {
            arguments = Bundle().apply { putString(ARG_ROOM_ID, roomId) }
        }
    }
}
