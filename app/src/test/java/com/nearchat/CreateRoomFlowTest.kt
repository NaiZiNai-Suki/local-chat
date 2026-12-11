package com.nearchat

import android.bluetooth.BluetoothManager
import android.os.Looper
import android.widget.EditText
import androidx.fragment.app.Fragment
import com.nearchat.core.nav.NavigationHost
import com.nearchat.core.nav.Screen
import com.nearchat.ui.createroom.CreateRoomFragment
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CreateRoomFlowTest {

    @Test
    fun createRoom_persistsAndOpensGroupChat() {
        val context = RuntimeEnvironment.getApplication()
        TestViews.clearPrefs(context)
        context.appContainer.prefs.onboardingCompleted = true
        val adapter = context.getSystemService(BluetoothManager::class.java).adapter
        shadowOf(adapter).setEnabled(true)
        shadowOf(context).grantPermissions(
            android.Manifest.permission.BLUETOOTH_SCAN,
            android.Manifest.permission.BLUETOOTH_CONNECT,
            android.Manifest.permission.BLUETOOTH_ADVERTISE
        )

        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        (activity as NavigationHost).navigator.go(Screen.CreateRoom)
        shadowOf(Looper.getMainLooper()).idle()

        val fragment = activity.supportFragmentManager
            .findFragmentById(R.id.nav_container) as CreateRoomFragment
        val name = TestViews.allViews(fragment.requireView())
            .filterIsInstance<EditText>()
            .first()
        name.setText("周末爬山")
        shadowOf(Looper.getMainLooper()).idle()

        TestViews.button(fragment.requireView(), "创建并进入").performClick()

        TestViews.awaitUntil {
            val current: Fragment? = activity.supportFragmentManager
                .findFragmentById(R.id.nav_container)
            current?.tag == Screen.GroupChat("x").tag
        }

        val room = runBlocking(Dispatchers.IO) {
            context.appContainer.chatRepository.activeRoom()
        }
        assertNotNull(room)
        assertEquals("周末爬山", room!!.name)
    }
}
