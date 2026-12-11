package com.nearchat.core.nav

import androidx.fragment.app.FragmentManager
/**
 * A very small, explicit back stack on top of FragmentManager. Watch apps have
 * shallow navigation, so there is no need for a navigation graph.
 */
class Navigator(
    private val fragmentManager: FragmentManager,
    private val containerId: Int
) {

    fun start(screen: Screen) {
        fragmentManager.popBackStackImmediate(
            null,
            FragmentManager.POP_BACK_STACK_INCLUSIVE
        )
        fragmentManager.beginTransaction()
            .setReorderingAllowed(true)
            .replace(containerId, ScreenFactory.create(screen), screen.tag)
            .commitNow()
    }

    fun go(screen: Screen) {
        fragmentManager.beginTransaction()
            .setReorderingAllowed(true)
            .replace(containerId, ScreenFactory.create(screen), screen.tag)
            .addToBackStack(screen.tag)
            .commit()
    }

    fun back(): Boolean {
        if (fragmentManager.backStackEntryCount == 0) return false
        fragmentManager.popBackStack()
        return true
    }

    fun canGoBack(): Boolean = fragmentManager.backStackEntryCount > 0

    fun currentTag(): String? = fragmentManager.findFragmentById(containerId)?.tag
}
