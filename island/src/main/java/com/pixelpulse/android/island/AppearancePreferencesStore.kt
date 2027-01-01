package com.pixelpulse.android.island

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.pixelpulse.android.core.appearance.AppearancePreferences
import com.pixelpulse.android.core.appearance.IslandAnimationStyle
import com.pixelpulse.android.core.appearance.IslandSize
import com.pixelpulse.android.core.appearance.IslandSurfaceStyle
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.appearanceDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "pixelpulse_appearance_prefs"
)

interface AppearancePreferencesStore {
    val preferences: Flow<AppearancePreferences>
    suspend fun update(transform: (AppearancePreferences) -> AppearancePreferences)
}

class DataStoreAppearancePreferencesStore(
    private val context: Context
) : AppearancePreferencesStore {

    private object Keys {
        val ISLAND_SIZE = stringPreferencesKey("island_size")
        val ANIMATION_STYLE = stringPreferencesKey("animation_style")
        val SURFACE_STYLE = stringPreferencesKey("surface_style")
        val DYNAMIC_COLORS = booleanPreferencesKey("dynamic_colors")
        val HAPTICS_ENABLED = booleanPreferencesKey("haptics_enabled")
        val EXTRA_TOP_SPACING_DP = floatPreferencesKey("extra_top_spacing_dp")
    }

    override val preferences: Flow<AppearancePreferences> =
        context.appearanceDataStore.data.map { prefs ->
            AppearancePreferences(
                islandSize = prefs[Keys.ISLAND_SIZE]
                    ?.let { name -> IslandSize.entries.firstOrNull { it.name == name } }
                    ?: IslandSize.STANDARD,
                animationStyle = prefs[Keys.ANIMATION_STYLE]
                    ?.let { name -> IslandAnimationStyle.entries.firstOrNull { it.name == name } }
                    ?: IslandAnimationStyle.GENTLE,
                surfaceStyle = prefs[Keys.SURFACE_STYLE]
                    ?.let { name -> IslandSurfaceStyle.entries.firstOrNull { it.name == name } }
                    ?: IslandSurfaceStyle.PURE_BLACK,
                dynamicColors = prefs[Keys.DYNAMIC_COLORS] ?: true,
                hapticsEnabled = prefs[Keys.HAPTICS_ENABLED] ?: true,
                extraTopSpacingDp = (prefs[Keys.EXTRA_TOP_SPACING_DP] ?: 0f).coerceIn(
                    AppearancePreferences.MIN_EXTRA_SPACING_DP,
                    AppearancePreferences.MAX_EXTRA_SPACING_DP
                )
            )
        }

    override suspend fun update(transform: (AppearancePreferences) -> AppearancePreferences) {
        context.appearanceDataStore.edit { prefs ->
            val current = AppearancePreferences(
                islandSize = prefs[Keys.ISLAND_SIZE]
                    ?.let { name -> IslandSize.entries.firstOrNull { it.name == name } }
                    ?: IslandSize.STANDARD,
                animationStyle = prefs[Keys.ANIMATION_STYLE]
                    ?.let { name -> IslandAnimationStyle.entries.firstOrNull { it.name == name } }
                    ?: IslandAnimationStyle.GENTLE,
                surfaceStyle = prefs[Keys.SURFACE_STYLE]
                    ?.let { name -> IslandSurfaceStyle.entries.firstOrNull { it.name == name } }
                    ?: IslandSurfaceStyle.PURE_BLACK,
                dynamicColors = prefs[Keys.DYNAMIC_COLORS] ?: true,
                hapticsEnabled = prefs[Keys.HAPTICS_ENABLED] ?: true,
                extraTopSpacingDp = (prefs[Keys.EXTRA_TOP_SPACING_DP] ?: 0f).coerceIn(
                    AppearancePreferences.MIN_EXTRA_SPACING_DP,
                    AppearancePreferences.MAX_EXTRA_SPACING_DP
                )
            )
            val updated = transform(current)
            prefs[Keys.ISLAND_SIZE] = updated.islandSize.name
            prefs[Keys.ANIMATION_STYLE] = updated.animationStyle.name
            prefs[Keys.SURFACE_STYLE] = updated.surfaceStyle.name
            prefs[Keys.DYNAMIC_COLORS] = updated.dynamicColors
            prefs[Keys.HAPTICS_ENABLED] = updated.hapticsEnabled
            prefs[Keys.EXTRA_TOP_SPACING_DP] = updated.extraTopSpacingDp.coerceIn(
                AppearancePreferences.MIN_EXTRA_SPACING_DP,
                AppearancePreferences.MAX_EXTRA_SPACING_DP
            )
        }
    }
}
