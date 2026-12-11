package com.nearchat

import android.os.Looper
import android.widget.EditText
import androidx.fragment.app.Fragment
import com.nearchat.core.nav.NavigationHost
import com.nearchat.core.nav.Screen
import com.nearchat.ui.profile.ProfileFragment
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ProfileFlowTest {

    @Test
    fun firstRun_savesNicknameAndGoesHome() {
        val context = RuntimeEnvironment.getApplication()
        TestViews.clearPrefs(context)

        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        val navigator = (activity as NavigationHost).navigator
        navigator.go(Screen.Profile)
        shadowOf(Looper.getMainLooper()).idle()

        val fragment = activity.supportFragmentManager
            .findFragmentById(R.id.nav_container) as ProfileFragment
        val edit = TestViews.allViews(fragment.requireView())
            .filterIsInstance<EditText>()
            .first()
        edit.setText("阿杰")
        shadowOf(Looper.getMainLooper()).idle()

        TestViews.button(fragment.requireView(), "下一步").performClick()
        TestViews.awaitUntil {
            val current = activity.supportFragmentManager.findFragmentById(R.id.nav_container)
            context.appContainer.prefs.onboardingCompleted &&
                context.appContainer.prefs.nickname == "阿杰" &&
                current?.tag == Screen.Home.tag
        }

        assertEquals("阿杰", context.appContainer.prefs.nickname)
        val current: Fragment? = activity.supportFragmentManager
            .findFragmentById(R.id.nav_container)
        assertNotNull(current)
        assertEquals(Screen.Home.tag, current!!.tag)
    }

    @Test
    fun shortNickname_disablesSubmit() {
        val context = RuntimeEnvironment.getApplication()
        TestViews.clearPrefs(context)

        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        (activity as NavigationHost).navigator.go(Screen.Profile)
        shadowOf(Looper.getMainLooper()).idle()

        val fragment = activity.supportFragmentManager
            .findFragmentById(R.id.nav_container) as ProfileFragment
        val edit = TestViews.allViews(fragment.requireView())
            .filterIsInstance<EditText>()
            .first()
        edit.setText("阿")
        shadowOf(Looper.getMainLooper()).idle()

        val button = TestViews.button(fragment.requireView(), "下一步")
        assertTrue(!button.isEnabled)
    }
}
