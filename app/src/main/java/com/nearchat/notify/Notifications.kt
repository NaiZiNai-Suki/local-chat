package com.nearchat.notify

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.nearchat.MainActivity
import com.nearchat.R

/** Notification channels, the active-room notification and message alerts. */
object Notifications {

    const val CHANNEL_ACTIVE = "room_active"
    const val CHANNEL_MESSAGES = "messages"
    const val ACTIVE_ID = 1001

    fun ensureChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_ACTIVE,
                "房间连接",
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = "在房间里时保持连接"
                setShowBadge(false)
            }
        )
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_MESSAGES,
                "新消息",
                NotificationManager.IMPORTANCE_HIGH,
            ).apply {
                description = "收到群聊或私聊消息"
                enableVibration(true)
            }
        )
    }

    fun activeRoom(context: Context, roomName: String): Notification {
        val open = PendingIntent.getActivity(
            context,
            0,
            Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(context, CHANNEL_ACTIVE)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle("Local Chat · 在房间里")
            .setContentText(roomName)
            .setOngoing(true)
            .setSilent(true)
            .setContentIntent(open)
            .build()
    }

    /** Shows (or updates) the alert for a conversation; [count] merges unread messages. */
    fun showMessage(
        context: Context,
        roomId: String,
        peerId: String?,
        title: String,
        text: String,
        count: Int = 1,
    ) {
        if (!canNotify(context)) return
        val intent = Intent(context, MainActivity::class.java).apply {
            putExtra(MainActivity.EXTRA_ROOM_ID, roomId)
            if (peerId != null) putExtra(MainActivity.EXTRA_PEER_ID, peerId)
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val open = PendingIntent.getActivity(
            context,
            roomId.hashCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_MESSAGES)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(title)
            .setContentText(text)
            .setNumber(count)
            .setAutoCancel(true)
            .setOnlyAlertOnce(false)
            .setContentIntent(open)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .build()
        NotificationManagerCompat.from(context).notify(roomId.hashCode(), notification)
    }

    fun cancel(context: Context, roomId: String) {
        NotificationManagerCompat.from(context).cancel(roomId.hashCode())
    }

    fun canNotify(context: Context): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            return false
        }
        return NotificationManagerCompat.from(context).areNotificationsEnabled()
    }
}
