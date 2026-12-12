package com.nearchat.ui.home

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.nearchat.R
import com.nearchat.appContainer
import com.nearchat.core.nav.NavigationHost
import com.nearchat.core.nav.Screen
import com.nearchat.core.permissions.Permissions
import com.nearchat.data.db.MemberEntity
import com.nearchat.data.db.MessageEntity
import com.nearchat.data.db.RoomEntity
import com.nearchat.data.media.AvatarStore
import com.nearchat.data.model.RoomMode
import com.nearchat.ui.common.AvatarView
import com.nearchat.ui.common.MATCH
import com.nearchat.ui.common.WRAP
import com.nearchat.ui.common.card
import com.nearchat.ui.common.colorOf
import com.nearchat.ui.common.dp
import com.nearchat.ui.common.outlinedButton
import com.nearchat.ui.common.primaryButton
import com.nearchat.ui.common.row
import com.nearchat.ui.common.screenColumn
import com.nearchat.ui.common.space
import com.nearchat.ui.common.textButton
import com.nearchat.ui.common.textOf
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch

/** P03 - home with two forms: no room, or an active room card. */
@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class HomeFragment : Fragment() {

    private lateinit var root: LinearLayout
    private var state: HomeUi? = null

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        val scroll = requireContext().screenColumn()
        root = scroll.column
        return scroll
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val context = requireContext()
        val repo = context.appContainer.chatRepository
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                repo.observeActiveRoom()
                    .flatMapLatest { room: RoomEntity? ->
                        if (room == null) {
                            flowOf(HomeUi(null, emptyList(), null))
                        } else {
                            combine(
                                repo.observeMembers(room.id),
                                repo.observeLastMessage(room.id)
                            ) { members: List<MemberEntity>, last: MessageEntity? ->
                                HomeUi(room, members, last)
                            }
                        }
                    }
                    .collect { render(it) }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        state?.let { render(it) }
    }

    private fun render(ui: HomeUi) {
        state = ui
        val context = requireContext()
        val prefs = context.appContainer.prefs
        val nav = (requireActivity() as NavigationHost).navigator
        root.removeAllViews()

        val top = context.row()
        val bluetoothOn = Permissions.bluetoothOn(context)
        val stateDot = View(context).apply {
            background = android.graphics.drawable.GradientDrawable().apply {
                shape = android.graphics.drawable.GradientDrawable.OVAL
                setColor(
                    context.colorOf(
                        if (bluetoothOn) R.color.md_success else R.color.md_warning
                    )
                )
            }
        }
        top.addView(stateDot, LinearLayout.LayoutParams(context.dp(8), context.dp(8)).apply {
            rightMargin = context.dp(6)
            gravity = android.view.Gravity.CENTER_VERTICAL
        })
        val avatar = AvatarView(context).apply {
            initial = prefs.nickname
            colorIndex = prefs.avatarColor
            setAvatarBitmap(AvatarStore.load(prefs.avatarPath))
        }
        top.addView(avatar, LinearLayout.LayoutParams(context.dp(28), context.dp(28)))
        top.addView(context.space(widthDp = 6))
        top.addView(
            context.textOf(prefs.nickname, 13f, context.colorOf(R.color.md_on_surface), true),
            LinearLayout.LayoutParams(0, WRAP, 1f)
        )
        val settingsButton = context.textOf("设置", 12f, context.colorOf(R.color.md_primary))
        settingsButton.setPadding(context.dp(8), context.dp(6), context.dp(4), context.dp(6))
        settingsButton.setOnClickListener { nav.go(Screen.Settings) }
        top.addView(settingsButton)
        root.addView(top)

        if (!Permissions.hasNotifications(context)) {
            val banner = context.textOf(
                "通知未开启 · 去开启",
                11f,
                context.colorOf(R.color.md_warning)
            )
            banner.setPadding(0, context.dp(2), 0, context.dp(2))
            banner.setOnClickListener {
                Permissions.openAppSettings(context)
            }
            root.addView(banner, LinearLayout.LayoutParams(MATCH, WRAP))
        }

        val room = ui.room
        if (room == null) {
            renderEmptyHome(ui)
        } else {
            renderRoomHome(ui)
        }
    }

    private fun renderEmptyHome(ui: HomeUi) {
        val context = requireContext()
        val nav = (requireActivity() as NavigationHost).navigator

        root.addView(context.space(heightDp = 4))
        val title = context.textOf("Local Chat", 20f, context.colorOf(R.color.md_on_surface), true)
        title.gravity = android.view.Gravity.CENTER_HORIZONTAL
        root.addView(title, LinearLayout.LayoutParams(MATCH, WRAP))
        val tagline = context.textOf(
            "蓝牙直连 · 不用网络",
            10f,
            context.colorOf(R.color.md_on_surface_variant)
        )
        tagline.gravity = android.view.Gravity.CENTER_HORIZONTAL
        root.addView(tagline, LinearLayout.LayoutParams(MATCH, WRAP))
        root.addView(context.space(heightDp = 4))

        val create = context.primaryButton("创建房间")
        create.setOnClickListener { nav.go(Screen.CreateRoom) }
        root.addView(create, LinearLayout.LayoutParams(MATCH, context.dp(36)))
        root.addView(context.space(heightDp = 4))
        val join = context.outlinedButton("加入房间")
        join.setOnClickListener { nav.go(Screen.Scan) }
        root.addView(join, LinearLayout.LayoutParams(MATCH, context.dp(36)))
    }

    private fun renderRoomHome(ui: HomeUi) {
        val context = requireContext()
        val nav = (requireActivity() as NavigationHost).navigator
        val room = ui.room ?: return

        root.addView(context.space(heightDp = 6))
        val card = context.card()
        val inner = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(context.dp(14), context.dp(12), context.dp(14), context.dp(12))
        }
        val nameRow = context.row()
        nameRow.addView(
            context.textOf(room.name, 18f, context.colorOf(R.color.md_on_surface), true),
            LinearLayout.LayoutParams(0, WRAP, 1f)
        )
        if (room.unreadCount > 0) {
            nameRow.addView(
                context.textOf(" ${room.unreadCount} ", 11f, context.colorOf(R.color.md_on_surface))
                    .apply {
                        setBackgroundColor(context.colorOf(R.color.md_primary_container))
                        setPadding(context.dp(5), 0, context.dp(5), 0)
                    }
            )
        }
        inner.addView(nameRow)

        val mode = if (room.mode == RoomMode.RELAY.name) "中转" else "直连"
        inner.addView(
            context.textOf(
                "$mode · ${ui.members.size}/6 人",
                11f,
                context.colorOf(R.color.md_on_surface_variant)
            )
        )
        inner.addView(context.space(heightDp = 6))
        inner.addView(
            context.textOf(
                ui.last?.text ?: "还没有消息",
                12f,
                context.colorOf(R.color.md_on_surface_variant)
            )
        )
        card.addView(inner)
        card.setOnClickListener { nav.go(Screen.GroupChat(room.id)) }
        root.addView(card)

        root.addView(context.space(heightDp = 8))
        val open = context.primaryButton("进入聊天")
        open.setOnClickListener { nav.go(Screen.GroupChat(room.id)) }
        root.addView(open)

        root.addView(View(context), LinearLayout.LayoutParams(0, 0, 1f))
        val leave = context.textButton("退出房间", context.colorOf(R.color.md_error))
        leave.setOnClickListener { confirmLeave(room.id) }
        root.addView(leave, LinearLayout.LayoutParams(MATCH, WRAP))
    }

    private fun confirmLeave(roomId: String) {
        val context = requireContext()
        MaterialAlertDialogBuilder(context)
            .setTitle("退出房间？")
            .setMessage("退出后，这个房间的聊天记录会从这台手表删除。")
            .setNegativeButton("取消", null)
            .setPositiveButton("退出") { _, _ ->
                viewLifecycleOwner.lifecycleScope.launch {
                    context.appContainer.roomManager.stop()
                    context.appContainer.chatRepository.leaveRoom(roomId)
                }
            }
            .show()
    }
}

data class HomeUi(
    val room: RoomEntity?,
    val members: List<MemberEntity>,
    val last: MessageEntity?
)
