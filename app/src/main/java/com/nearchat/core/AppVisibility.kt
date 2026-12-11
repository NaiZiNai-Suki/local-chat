package com.nearchat.core

/** Tracks whether any app activity is visible, so notifications only appear in the background. */
object AppVisibility {
    @Volatile
    var visible: Boolean = false
}
