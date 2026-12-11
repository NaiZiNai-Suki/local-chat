package com.nearchat

import android.content.Context
import android.content.Intent
import androidx.fragment.app.Fragment
import com.nearchat.core.nav.Screen
import com.nearchat.ui.chat.ChatFragment
import com.nearchat.ui.home.HomeFragment
import com.nearchat.ui.permissions.PermissionsFragment
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MainActivityTest {

    private fun onboarded(): Context {
        val context: Context = RuntimeEnvironment.getApplication()
        context.getSharedPreferences("nearchat_prefs", Context.MODE_PRIVATE)
            .edit()
            .putBoolean("onboarding_completed", true)
            .commit()
        return context
    }

    @Test
    fun firstLaunch_landsOnPermissions() {
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()

        val fragment: Fragment? = activity.supportFragmentManager
            .findFragmentById(R.id.nav_container)

        assertNotNull(fragment)
        assertTrue(fragment is PermissionsFragment)
        assertEquals(Screen.Permissions.tag, fragment!!.tag)
    }

    @Test
    fun completedOnboarding_landsOnHome() {
        onboarded()

        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()

        val fragment: Fragment? = activity.supportFragmentManager
            .findFragmentById(R.id.nav_container)

        assertNotNull(fragment)
        assertTrue(fragment is HomeFragment)
        assertEquals(Screen.Home.tag, fragment!!.tag)
    }

    @Test
    fun notificationIntent_opensGroupChat() {
        val context = onboarded()
        val intent = Intent(context, MainActivity::class.java)
            .putExtra(MainActivity.EXTRA_ROOM_ID, "n2a")

        val activity = Robolectric.buildActivity(MainActivity::class.java, intent).setup().get()

        val fragment = activity.supportFragmentManager.findFragmentById(R.id.nav_container)
        assertTrue(fragment is ChatFragment)
        assertEquals("n2a", fragment!!.arguments?.getString("roomId"))
    }

    @Test
    fun notificationIntent_opensPrivateChat() {
        val context = onboarded()
        val intent = Intent(context, MainActivity::class.java)
            .putExtra(MainActivity.EXTRA_ROOM_ID, "n2a")
            .putExtra(MainActivity.EXTRA_PEER_ID, "p17")

        val activity = Robolectric.buildActivity(MainActivity::class.java, intent).setup().get()

        val fragment = activity.supportFragmentManager.findFragmentById(R.id.nav_container)
        assertTrue(fragment is ChatFragment)
        assertEquals("p17", fragment!!.arguments?.getString("peerId"))
    }
}
