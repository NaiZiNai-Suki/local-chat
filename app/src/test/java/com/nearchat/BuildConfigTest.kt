package com.nearchat

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * M0 smoke test: the build pipeline must produce a debug variant with the
 * agreed application id and version, so later stages can rely on BuildConfig.
 */
class BuildConfigTest {

    @Test
    fun applicationId_isNearchat() {
        assertEquals("com.nearchat", BuildConfig.APPLICATION_ID)
    }

    @Test
    fun versionName_isCurrentRelease() {
        assertEquals("1.7.0", BuildConfig.VERSION_NAME)
    }
}
