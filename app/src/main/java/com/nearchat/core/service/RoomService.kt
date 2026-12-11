package com.nearchat.core.service

import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.IBinder
import androidx.core.content.ContextCompat
import com.nearchat.notify.Notifications

/** Keeps the room connection alive while the app is in the background. */
class RoomService : Service() {

    override fun onCreate() {
        super.onCreate()
        Notifications.ensureChannels(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val roomName = intent?.getStringExtra(EXTRA_ROOM_NAME).orEmpty()
        startForeground(
            Notifications.ACTIVE_ID,
            Notifications.activeRoom(this, roomName),
        )
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        private const val EXTRA_ROOM_NAME = "roomName"

        fun start(context: Context, roomName: String) {
            val intent = Intent(context, RoomService::class.java)
                .putExtra(EXTRA_ROOM_NAME, roomName)
            ContextCompat.startForegroundService(context, intent)
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, RoomService::class.java))
        }
    }
}
