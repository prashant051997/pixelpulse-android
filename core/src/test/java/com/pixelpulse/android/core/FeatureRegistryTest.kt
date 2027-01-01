package com.pixelpulse.android.core

import com.pixelpulse.android.core.registry.FeatureId
import com.pixelpulse.android.core.registry.FeatureRegistry
import com.pixelpulse.android.core.registry.InMemoryFeatureFlagRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FeatureRegistryTest {

    @Test
    fun registersAllSixteenArchitecturalDomains() {
        assertEquals(16, FeatureId.entries.size)
        assertEquals(16, FeatureRegistry.features.size)
        val registeredIds = FeatureRegistry.features.map { it.id }.toSet()
        assertEquals(FeatureId.entries.toSet(), registeredIds)
    }

    @Test
    fun activeGradleModulesHaveNoEmptyPlaceholders() {
        val activeModules = FeatureRegistry.activeModules().mapNotNull { it.gradleModule }.toSet()
        assertEquals(
            setOf(":core", ":island", ":intelligence", ":automation", ":settings"),
            activeModules
        )
        assertEquals(6, FeatureRegistry.activeModules().size)
        assertEquals(10, FeatureRegistry.deferredAreas().size)
    }

    @Test
    fun privacySensitiveDeferredFeaturesDefaultDisabled() {
        val defaults = FeatureRegistry.defaultFlags()
        assertFalse(defaults.getValue(FeatureId.NOTIFICATIONS))
        assertFalse(defaults.getValue(FeatureId.CALLS))
        assertFalse(defaults.getValue(FeatureId.CLIPBOARD))
    }

    @Test
    fun nonToggleableCoreFeatureCannotBeDisabled() {
        val repo = InMemoryFeatureFlagRepository()
        assertFalse(repo.setEnabled(FeatureId.CORE, false))
        assertTrue(repo.isEnabled(FeatureId.CORE))
        assertFalse(repo.setEnabled(FeatureId.SETTINGS, false))
        assertTrue(repo.isEnabled(FeatureId.SETTINGS))
    }

    @Test
    fun toggleableFeatureUpdatesAndResetsToDefaults() {
        val repo = InMemoryFeatureFlagRepository()
        assertTrue(repo.isEnabled(FeatureId.ISLAND))
        assertTrue(repo.setEnabled(FeatureId.ISLAND, false))
        assertFalse(repo.isEnabled(FeatureId.ISLAND))

        repo.resetToDefaults()
        assertTrue(repo.isEnabled(FeatureId.ISLAND))
    }
}
