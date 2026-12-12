package com.nearchat.ui.chat

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.nearchat.R
import com.nearchat.appContainer
import com.nearchat.core.nav.NavigationHost
import com.nearchat.core.nav.Screen
import com.nearchat.data.db.MemberEntity
import com.nearchat.data.db.MessageEntity
import com.nearchat.data.model.MessageStatus
import com.nearchat.data.model.groupConversationId
import com.nearchat.data.model.privateConversationId
import com.nearchat.ui.common.colorOf
import com.nearchat.ui.common.dp
import com.nearchat.ui.common.fixedColumn
import com.nearchat.ui.common.textOf
import com.nearchat.ui.common.topBar
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch

/** P07 group chat and P08 private chat share this screen. */
class ChatFragment : Fragment() {

    private val roomId: String by lazy { requireArguments().getString(ARG_ROOM_ID).orEmpty() }
    private val peerId: String? by lazy { requireArguments().getString(ARG_PEER_ID) }
    private val isGroup: Boolean get() = peerId == null
    private val conversationId: String by lazy {
        if (isGroup) groupConversationId(roomId) else privateConversationId(roomId, peerId!!)
    }

    private lateinit var adapter: ChatAdapter
    private lateinit var recycler: RecyclerView
    private lateinit var titleView: TextView
    private lateinit var trailing: TextView
    private lateinit var banner: TextView
    private lateinit var inputHint: TextView

    private var members: List<MemberEntity> = emptyList()
    private var autoScroll = true

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        val context = requireContext()
        val nav = (requireActivity() as NavigationHost).navigator

        val root = context.fixedColumn().apply {
            setPadding(context.dp(12), context.dp(18), context.dp(12), context.dp(8))
        }

        val top = context.topBar(if (isGroup) "群聊" else "私聊") { nav.back() }
        titleView = top.getChildAt(top.childCount - 1) as TextView
        trailing = TextView(context).apply {
            textSize = 11f
            setTextColor(context.colorOf(R.color.md_primary))
            setPadding(context.dp(8), context.dp(3), context.dp(8), context.dp(3))
            background = GradientDrawable().apply {
                cornerRadius = context.dp(12).toFloat()
                setColor(context.colorOf(R.color.md_surface_container_high))
            }
            setOnClickListener {
                if (isGroup) {
                    MembersSheet.newInstance(roomId)
                        .show(requireActivity().supportFragmentManager, "members")
                }
            }
        }
        top.addView(trailing)
        root.addView(top)

        banner = TextView(context).apply {
            textSize = 11f
            setTextColor(context.colorOf(R.color.md_on_warning))
            background = GradientDrawable().apply {
                cornerRadius = context.dp(10).toFloat()
                setColor(context.colorOf(R.color.md_warning))
            }
            setPadding(context.dp(8), context.dp(4), context.dp(8), context.dp(4))
            gravity = Gravity.CENTER
            visibility = View.GONE
            text = "连接已断开，正在重连…"
            setOnClickListener {
                requireContext().appContainer.roomManager.retryReconnect()
            }
        }
        root.addView(banner)

        recycler = RecyclerView(context).apply {
            layoutManager = LinearLayoutManager(context).apply { stackFromEnd = true }
            setPadding(0, context.dp(4), 0, context.dp(4))
            clipToPadding = false
            overScrollMode = View.OVER_SCROLL_NEVER
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f
            )
        }
        adapter = ChatAdapter(
            isGroup = isGroup,
            selfName = requireContext().appContainer.prefs.nickname,
            onClick = { message -> onMessageClick(message) },
            onLongClick = { message -> onMessageLongClick(message) }
        )
        recycler.adapter = adapter
        recycler.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(rv: RecyclerView, dx: Int, dy: Int) {
                autoScroll = !rv.canScrollVertically(1)
            }
        })
        root.addView(recycler)

        inputHint = TextView(context).apply {
            text = "说点什么…"
            textSize = 13f
            setTextColor(context.colorOf(R.color.md_on_surface_variant))
            setPadding(context.dp(12), 0, context.dp(12), 0)
            gravity = Gravity.CENTER_VERTICAL
            background = GradientDrawable().apply {
                cornerRadius = context.dp(20).toFloat()
                setColor(context.colorOf(R.color.md_surface_container_high))
            }
            setOnClickListener {
                InputSheet.newInstance(conversationId)
                    .show(requireActivity().supportFragmentManager, "input")
            }
        }
        root.addView(inputHint, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, context.dp(40)
        ).apply { topMargin = context.dp(6) })

        return root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val repo = requireContext().appContainer.chatRepository
        val manager = requireActivity().supportFragmentManager

        manager.setFragmentResultListener(InputSheet.RESULT_KEY, viewLifecycleOwner) { _, result ->
            val text = result.getString(InputSheet.RESULT_TEXT).orEmpty()
            if (text.isNotBlank()) send(text)
        }

        viewLifecycleOwner.lifecycleScope.launch {
            repo.observeMessages(conversationId).collect { list ->
                val items = ChatItemBuilder.build(list)
                adapter.submit(items, members.associateBy { it.deviceId })
                if (isGroup) {
                    repo.markGroupRead(roomId)
                } else {
                    repo.markPrivateRead(roomId, peerId!!)
                }
                val last = adapter.itemCount - 1
                if (last >= 0) {
                    recycler.post {
                        recycler.scrollToPosition(last)
                    }
                }
            }
        }

        val roomManager = requireContext().appContainer.roomManager
        viewLifecycleOwner.lifecycleScope.launch {
            roomManager.linkLost.collect { lost ->
                banner.visibility = if (lost) View.VISIBLE else View.GONE
                inputHint.alpha = if (lost) 0.4f else 1f
                inputHint.isEnabled = !lost
            }
        }

        viewLifecycleOwner.lifecycleScope.launch {
            roomManager.roomEnded.collect { ended ->
                if (!ended) return@collect
                roomManager.clearRoomEnded()
                com.google.android.material.dialog.MaterialAlertDialogBuilder(requireContext())
                    .setTitle("房间已结束")
                    .setMessage("房主已经解散房间。")
                    .setCancelable(false)
                    .setPositiveButton("回到首页") { _, _ ->
                        (requireActivity() as com.nearchat.core.nav.NavigationHost)
                            .navigator.start(com.nearchat.core.nav.Screen.Home)
                    }
                    .show()
            }
        }

        viewLifecycleOwner.lifecycleScope.launch {
            roomManager.hostError.filterNotNull().collect { error ->
                roomManager.hostError.value = null
                com.google.android.material.dialog.MaterialAlertDialogBuilder(requireContext())
                    .setTitle("无法创建房间")
                    .setMessage(error)
                    .setCancelable(false)
                    .setPositiveButton("回到首页") { _, _ ->
                        roomManager.stop()
                        viewLifecycleOwner.lifecycleScope.launch {
                            repo.leaveRoom(roomId)
                            (requireActivity() as com.nearchat.core.nav.NavigationHost)
                                .navigator.start(com.nearchat.core.nav.Screen.Home)
                        }
                    }
                    .show()
            }
        }

        viewLifecycleOwner.lifecycleScope.launch {
            repo.observeMembers(roomId).collect { list ->
                members = list
                renderHeader()
                adapter.submit(
                    ChatItemBuilder.build(repo.messages(conversationId)),
                    list.associateBy { it.deviceId }
                )
            }
        }

        viewLifecycleOwner.lifecycleScope.launch {
            val room = repo.room(roomId)
            if (room != null) {
                if (isGroup) titleView.text = room.name
                trailing.text = if (isGroup) "…" else "私聊"
            }
            if (!isGroup) {
                val peer = repo.members(roomId).firstOrNull { it.deviceId == peerId }
                titleView.text = peer?.name ?: "私聊"
                trailing.text = if (peer?.online == true) "在线" else "离线"
            }
        }

        if (isGroup) {
            viewLifecycleOwner.lifecycleScope.launch { repo.markGroupRead(roomId) }
        } else {
            viewLifecycleOwner.lifecycleScope.launch { repo.markPrivateRead(roomId, peerId!!) }
        }
    }

    private fun renderHeader() {
        if (isGroup) {
            trailing.text = "${members.size}人"
        } else {
            val peer = members.firstOrNull { it.deviceId == peerId }
            trailing.text = if (peer?.online == true) "在线" else "离线"
        }
    }

    private fun send(text: String) {
        val manager = requireContext().appContainer.roomManager
        if (isGroup) {
            manager.sendText(roomId, conversationId, text)
        } else {
            manager.sendPrivateText(roomId, peerId!!, text)
        }
        autoScroll = true
    }

    private fun onMessageClick(message: MessageEntity) {
        if (message.status != MessageStatus.FAILED.name) return
        val repo = requireContext().appContainer.chatRepository
        val manager = requireContext().appContainer.roomManager
        viewLifecycleOwner.lifecycleScope.launch {
            repo.deleteMessage(message.id)
            if (isGroup) {
                manager.sendText(roomId, conversationId, message.text)
            } else {
                manager.sendPrivateText(roomId, peerId!!, message.text)
            }
            Toast.makeText(requireContext(), "正在重发", Toast.LENGTH_SHORT).show()
        }
    }

    private fun onMessageLongClick(message: MessageEntity) {
        val context = requireContext()
        val nav = (requireActivity() as NavigationHost).navigator
        val actions = mutableListOf<String>()
        actions.add("复制")
        if (message.outgoing) actions.add("删除")
        if (isGroup && !message.outgoing) actions.add("私聊 TA")

        MaterialAlertDialogBuilder(context)
            .setItems(actions.toTypedArray()) { _, which ->
                when (actions[which]) {
                    "复制" -> {
                        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        clipboard.setPrimaryClip(ClipData.newPlainText("message", message.text))
                        Toast.makeText(context, "已复制", Toast.LENGTH_SHORT).show()
                    }
                    "删除" -> viewLifecycleOwner.lifecycleScope.launch {
                        context.appContainer.chatRepository.deleteMessage(message.id)
                    }
                    "私聊 TA" -> nav.go(Screen.PrivateChat(roomId, message.senderId))
                }
            }
            .show()
    }

    companion object {
        private const val ARG_ROOM_ID = "roomId"
        private const val ARG_PEER_ID = "peerId"

        fun group(roomId: String) = ChatFragment().apply {
            arguments = Bundle().apply { putString(ARG_ROOM_ID, roomId) }
        }

        fun private(roomId: String, peerId: String) = ChatFragment().apply {
            arguments = Bundle().apply {
                putString(ARG_ROOM_ID, roomId)
                putString(ARG_PEER_ID, peerId)
            }
        }
    }
}
