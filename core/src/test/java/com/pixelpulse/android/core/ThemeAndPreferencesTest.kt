package com.pixelpulse.android.core

import com.pixelpulse.android.core.appearance.AppearancePreferences
import com.pixelpulse.android.core.appearance.ThemeMode
import com.pixelpulse.android.core.theme.resolveIsDarkTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Verifies Pixel-native Material 3 theme defaults and light/dark resolution.
 */
class ThemeAndPreferencesTest {

    @Test
    fun defaultsMatchStockAndroidSystemBehavior() {
        val defaults = AppearancePreferences()
        assertEquals(ThemeMode.SYSTEM, defaults.themeMode)
        assertTrue(defaults.dynamicColors)
    }

    @Test
    fun resolvesDarkThemeAccuratelyForAllModes() {
        assertFalse(resolveIsDarkTheme(ThemeMode.SYSTEM, systemIsDark = false))
        assertTrue(resolveIsDarkTheme(ThemeMode.SYSTEM, systemIsDark = true))
        assertFalse(resolveIsDarkTheme(ThemeMode.LIGHT, systemIsDark = true))
        assertTrue(resolveIsDarkTheme(ThemeMode.DARK, systemIsDark = false))
    }
}
