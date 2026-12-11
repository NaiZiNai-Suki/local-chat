package com.nearchat

import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import com.nearchat.core.nav.NavigationHost
import com.nearchat.core.nav.Navigator
import com.nearchat.core.nav.Screen
import com.nearchat.data.prefs.SettingsStore

class MainActivity : AppCompatActivity(), NavigationHost {

    override lateinit var navigator: Navigator
        private set

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        navigator = Navigator(supportFragmentManager, R.id.nav_container)
        if (savedInstanceState == null) {
            val prefs = appContainer.prefs
            val first = if (prefs.onboardingCompleted) Screen.Home else Screen.Permissions
            navigator.start(first)
        }
    }
}
