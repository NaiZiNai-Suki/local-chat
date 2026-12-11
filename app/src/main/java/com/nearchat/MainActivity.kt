package com.nearchat

import android.content.Intent
import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import com.nearchat.core.AppVisibility
import com.nearchat.core.nav.NavigationHost
import com.nearchat.core.nav.Navigator
import com.nearchat.core.nav.Screen
import com.nearchat.notify.Notifications

class MainActivity : AppCompatActivity(), NavigationHost {

    override lateinit var navigator: Navigator
        private set

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        Notifications.ensureChannels(this)
        navigator = Navigator(supportFragmentManager, R.id.nav_container)
        if (savedInstanceState == null) {
            if (!openFromIntent(intent)) {
                val prefs = appContainer.prefs
                val first = if (prefs.onboardingCompleted) Screen.Home else Screen.Permissions
                navigator.start(first)
            }
        }
    }

    override fun onStart() {
        super.onStart()
        AppVisibility.visible = true
    }

    override fun onStop() {
        AppVisibility.visible = false
        super.onStop()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        openFromIntent(intent)
    }

    /** Opens a chat straight from a notification tap. */
    private fun openFromIntent(intent: Intent?): Boolean {
        val roomId = intent?.getStringExtra(EXTRA_ROOM_ID) ?: return false
        if (!appContainer.prefs.onboardingCompleted) return false
        val peerId = intent.getStringExtra(EXTRA_PEER_ID)
        val target = if (peerId.isNullOrEmpty()) {
            Screen.GroupChat(roomId)
        } else {
            Screen.PrivateChat(roomId, peerId)
        }
        Notifications.cancel(this, roomId)
        navigator.start(target)
        intent.removeExtra(EXTRA_ROOM_ID)
        intent.removeExtra(EXTRA_PEER_ID)
        return true
    }

    companion object {
        const val EXTRA_ROOM_ID = "com.nearchat.extra.ROOM_ID"
        const val EXTRA_PEER_ID = "com.nearchat.extra.PEER_ID"
    }
}
