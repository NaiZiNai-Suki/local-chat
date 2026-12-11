package com.nearchat.ui.chat

import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.nearchat.R
import com.nearchat.data.db.MemberEntity
import com.nearchat.data.db.MessageEntity
import com.nearchat.data.model.MessageKind
import com.nearchat.data.model.MessageStatus
import com.nearchat.ui.common.AvatarView
import com.nearchat.ui.common.colorOf
import com.nearchat.ui.common.dp
import com.nearchat.ui.common.textOf
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** One visual row of the chat list. */
sealed interface ChatItem {
    data class Separator(val label: String) : ChatItem
    data class System(val text: String) : ChatItem
    data class Bubble(val message: MessageEntity) : ChatItem
}

object ChatItemBuilder {

    private val timeFormat = DateTimeFormatter.ofPattern("HH:mm")
    private val dateFormat = DateTimeFormatter.ofPattern("M月d日")
    private const val GAP_MS = 10 * 60 * 1000L

    fun build(messages: List<MessageEntity>, zone: ZoneId = ZoneId.systemDefault()): List<ChatItem> {
        val out = ArrayList<ChatItem>(messages.size + 6)
        var lastDay: LocalDate? = null
        var lastTs = 0L
        messages.forEach { message ->
            if (message.kind == MessageKind.SYSTEM.name) {
                out.add(ChatItem.System(message.text))
                return@forEach
            }
            val day = Instant.ofEpochMilli(message.createdAt).atZone(zone).toLocalDate()
            if (day != lastDay) {
                out.add(ChatItem.Separator(dateLabel(day, zone)))
                lastDay = day
            } else if (message.createdAt - lastTs > GAP_MS) {
                out.add(ChatItem.Separator(Instant.ofEpochMilli(message.createdAt).atZone(zone).format(timeFormat)))
            }
            lastTs = message.createdAt
            out.add(ChatItem.Bubble(message))
        }
        return out
    }

    private fun dateLabel(day: LocalDate, zone: ZoneId): String {
        val today = LocalDate.now(zone)
        return when (day) {
            today -> "今天"
            today.minusDays(1) -> "昨天"
            else -> day.format(dateFormat)
        }
    }
}

class ChatAdapter(
    private val isGroup: Boolean,
    private val onClick: (MessageEntity) -> Unit,
    private val onLongClick: (MessageEntity) -> Unit
) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

    private var items: List<ChatItem> = emptyList()
    private var members: Map<String, MemberEntity> = emptyMap()

    fun submit(list: List<ChatItem>, memberMap: Map<String, MemberEntity>) {
        items = list
        members = memberMap
        notifyDataSetChanged()
    }

    override fun getItemCount(): Int = items.size

    override fun getItemViewType(position: Int): Int = when (val item = items[position]) {
        is ChatItem.Separator -> TYPE_SEPARATOR
        is ChatItem.System -> TYPE_SYSTEM
        is ChatItem.Bubble -> if (item.message.outgoing) TYPE_OUT else TYPE_IN
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val context = parent.context
        return when (viewType) {
            TYPE_SEPARATOR -> {
                val view = TextView(context).apply {
                    textSize = 10f
                    setTextColor(context.colorOf(R.color.md_on_surface_variant))
                    gravity = Gravity.CENTER_HORIZONTAL
                    setPadding(0, context.dp(8), 0, context.dp(2))
                }
                SimpleHolder(view)
            }
            TYPE_SYSTEM -> {
                val view = TextView(context).apply {
                    textSize = 10f
                    setTextColor(context.colorOf(R.color.md_on_surface_variant))
                    gravity = Gravity.CENTER_HORIZONTAL
                    setPadding(context.dp(4), context.dp(3), context.dp(4), context.dp(3))
                }
                SimpleHolder(view)
            }
            TYPE_IN -> IncomingHolder(buildIncoming(context))
            else -> OutgoingHolder(buildOutgoing(context))
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        when (val item = items[position]) {
            is ChatItem.Separator -> (holder.itemView as TextView).text = item.label
            is ChatItem.System -> (holder.itemView as TextView).text = item.text
            is ChatItem.Bubble -> bindBubble(holder, item.message)
        }
    }

    private fun bindBubble(holder: RecyclerView.ViewHolder, message: MessageEntity) {
        val context = holder.itemView.context
        val bubble = when (holder) {
            is IncomingHolder -> holder.bubble
            is OutgoingHolder -> holder.bubble
            else -> return
        }
        bubble.text = message.text
        bubble.setOnClickListener { onClick(message) }
        bubble.setOnLongClickListener {
            onLongClick(message)
            true
        }

        when (holder) {
            is IncomingHolder -> {
                val member = members[message.senderId]
                val displayName = member?.name ?: message.senderName
                holder.name.text = displayName
                holder.name.visibility = if (isGroup) View.VISIBLE else View.GONE
                holder.avatar.visibility = if (isGroup) View.VISIBLE else View.GONE
                holder.avatar.initial = displayName
                holder.avatar.colorIndex = member?.avatarColor ?: 0
            }
            is OutgoingHolder -> {
                val (label, color) = when (message.status) {
                    MessageStatus.PENDING.name -> "…" to context.colorOf(R.color.md_on_surface_variant)
                    MessageStatus.DELIVERED.name -> "✓✓" to context.colorOf(R.color.md_primary)
                    MessageStatus.FAILED.name -> "!" to context.colorOf(R.color.md_error)
                    else -> "✓" to context.colorOf(R.color.md_on_surface_variant)
                }
                holder.status.text = label
                holder.status.setTextColor(color)
            }
        }
    }

    private fun buildIncoming(context: android.content.Context): LinearLayout {
        val root = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.TOP
            setPadding(0, context.dp(3), 0, context.dp(3))
        }
        val avatar = AvatarView(context).apply {
            layoutParams = LinearLayout.LayoutParams(context.dp(24), context.dp(24))
        }
        root.addView(avatar)
        val column = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(context.dp(6), 0, 0, 0)
        }
        val name = TextView(context).apply {
            textSize = 9f
            setTextColor(context.colorOf(R.color.md_on_surface_variant))
            setPadding(context.dp(2), 0, 0, context.dp(2))
        }
        column.addView(name)
        val bubble = bubbleView(context, incoming = true)
        column.addView(bubble)
        root.addView(column)
        return root
    }

    private fun buildOutgoing(context: android.content.Context): LinearLayout {
        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.END
            setPadding(0, context.dp(3), 0, context.dp(3))
        }
        val bubble = bubbleView(context, incoming = false)
        root.addView(bubble)
        val status = TextView(context).apply {
            textSize = 9f
            setTextColor(context.colorOf(R.color.md_on_surface_variant))
            setPadding(0, context.dp(2), context.dp(4), 0)
            gravity = Gravity.END
        }
        root.addView(status)
        return root
    }

    private fun bubbleView(context: android.content.Context, incoming: Boolean): TextView =
        TextView(context).apply {
            textSize = 14f
            maxLines = 12
            ellipsize = TextUtils.TruncateAt.END
            setPadding(context.dp(10), context.dp(7), context.dp(10), context.dp(7))
            maxWidth = context.dp(166)
            background = GradientDrawable().apply {
                cornerRadius = context.dp(14).toFloat()
                setColor(
                    context.colorOf(
                        if (incoming) R.color.md_surface_container_high else R.color.md_primary_container
                    )
                )
            }
            setTextColor(
                context.colorOf(
                    if (incoming) R.color.md_on_surface else R.color.md_on_primary_container
                )
            )
            typeface = Typeface.create("sans-serif", Typeface.NORMAL)
        }

    private class SimpleHolder(view: View) : RecyclerView.ViewHolder(view)

    private class IncomingHolder(view: LinearLayout) : RecyclerView.ViewHolder(view) {
        val avatar: AvatarView = view.getChildAt(0) as AvatarView
        val name: TextView = ((view.getChildAt(1) as LinearLayout).getChildAt(0)) as TextView
        val bubble: TextView = ((view.getChildAt(1) as LinearLayout).getChildAt(1)) as TextView
    }

    private class OutgoingHolder(view: LinearLayout) : RecyclerView.ViewHolder(view) {
        val bubble: TextView = view.getChildAt(0) as TextView
        val status: TextView = view.getChildAt(1) as TextView
    }

    companion object {
        private const val TYPE_SEPARATOR = 0
        private const val TYPE_SYSTEM = 1
        private const val TYPE_IN = 2
        private const val TYPE_OUT = 3
    }
}
