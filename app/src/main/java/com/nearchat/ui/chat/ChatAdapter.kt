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
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/** One visual row of the chat list. */
sealed interface ChatItem {
    data class Separator(val label: String) : ChatItem
    data class System(val text: String) : ChatItem
    data class Bubble(val message: MessageEntity) : ChatItem
}

object ChatItemBuilder {

    private const val GAP_MS = 10 * 60 * 1000L

    fun build(
        messages: List<MessageEntity>,
        zone: TimeZone = TimeZone.getDefault()
    ): List<ChatItem> {
        val out = ArrayList<ChatItem>(messages.size + 6)
        val calendar = Calendar.getInstance(zone)
        val now = System.currentTimeMillis()
        var lastDay = -1L
        var lastTs = 0L
        messages.forEach { message ->
            if (message.kind == MessageKind.SYSTEM.name) {
                out.add(ChatItem.System(message.text))
                return@forEach
            }
            val day = dayKey(message.createdAt, calendar)
            if (day != lastDay) {
                out.add(ChatItem.Separator(dateLabel(message.createdAt, now, zone)))
                lastDay = day
            } else if (message.createdAt - lastTs > GAP_MS) {
                out.add(ChatItem.Separator(format(message.createdAt, zone, "HH:mm")))
            }
            lastTs = message.createdAt
            out.add(ChatItem.Bubble(message))
        }
        return out
    }

    /** Year * 1000 + day-of-year, stable for comparing calendar days in [zone]. */
    private fun dayKey(timestamp: Long, calendar: Calendar): Long {
        calendar.timeInMillis = timestamp
        return calendar.get(Calendar.YEAR) * 1000L + calendar.get(Calendar.DAY_OF_YEAR)
    }

    private fun dateLabel(timestamp: Long, now: Long, zone: TimeZone): String {
        val calendar = Calendar.getInstance(zone)
        val day = dayKey(timestamp, calendar)
        val today = dayKey(now, calendar)
        calendar.timeInMillis = now
        calendar.add(Calendar.DAY_OF_YEAR, -1)
        val yesterday = calendar.get(Calendar.YEAR) * 1000L + calendar.get(Calendar.DAY_OF_YEAR)
        return when (day) {
            today -> "今天"
            yesterday -> "昨天"
            else -> format(timestamp, zone, "M月d日")
        }
    }

    private fun format(timestamp: Long, zone: TimeZone, pattern: String): String {
        val formatter = SimpleDateFormat(pattern, Locale.CHINA)
        formatter.timeZone = zone
        return formatter.format(Date(timestamp))
    }
}

class ChatAdapter(
    private val isGroup: Boolean,
    private val selfName: String,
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
            TYPE_IN -> {
                val built = buildIncoming(context)
                IncomingHolder(built.first, built.second)
            }
            else -> {
                val built = buildOutgoing(context)
                OutgoingHolder(built.first, built.second)
            }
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
                holder.name.visibility = View.VISIBLE
            }
            is OutgoingHolder -> {
                holder.name.text = selfName.ifBlank { "我" }
                holder.name.visibility = View.VISIBLE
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

    private fun buildIncoming(context: android.content.Context): Pair<LinearLayout, LinearLayout> {
        val column = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.START
        }
        val name = TextView(context).apply {
            textSize = 9f
            setTextColor(context.colorOf(R.color.md_on_surface_variant))
            setPadding(context.dp(4), 0, 0, context.dp(2))
        }
        column.addView(name)
        val bubble = bubbleView(context, incoming = true)
        column.addView(bubble)

        val root = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = RecyclerView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
            setPadding(0, context.dp(3), 0, context.dp(3))
        }
        root.addView(column, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ))
        root.addView(View(context), LinearLayout.LayoutParams(0, 0, 1f))
        return root to column
    }

    private fun buildOutgoing(context: android.content.Context): Pair<LinearLayout, LinearLayout> {
        val column = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.END
        }
        val name = TextView(context).apply {
            textSize = 9f
            setTextColor(context.colorOf(R.color.md_on_surface_variant))
            setPadding(0, 0, context.dp(4), context.dp(2))
            gravity = Gravity.END
        }
        column.addView(name)
        val bubble = bubbleView(context, incoming = false)
        column.addView(bubble)
        val status = TextView(context).apply {
            textSize = 9f
            setTextColor(context.colorOf(R.color.md_on_surface_variant))
            setPadding(0, context.dp(2), context.dp(4), 0)
            gravity = Gravity.END
        }
        column.addView(status)

        val root = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = RecyclerView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
            setPadding(0, context.dp(3), 0, context.dp(3))
        }
        root.addView(View(context), LinearLayout.LayoutParams(0, 0, 1f))
        root.addView(column, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ))
        return root to column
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
            tag = "bubble"
        }

    private class SimpleHolder(view: View) : RecyclerView.ViewHolder(view)

    private class IncomingHolder(view: LinearLayout, column: LinearLayout) :
        RecyclerView.ViewHolder(view) {
        val name: TextView = column.getChildAt(0) as TextView
        val bubble: TextView = column.getChildAt(1) as TextView
    }

    private class OutgoingHolder(view: LinearLayout, column: LinearLayout) :
        RecyclerView.ViewHolder(view) {
        val name: TextView = column.getChildAt(0) as TextView
        val bubble: TextView = column.getChildAt(1) as TextView
        val status: TextView = column.getChildAt(2) as TextView
    }

    companion object {
        private const val TYPE_SEPARATOR = 0
        private const val TYPE_SYSTEM = 1
        private const val TYPE_IN = 2
        private const val TYPE_OUT = 3
    }
}
