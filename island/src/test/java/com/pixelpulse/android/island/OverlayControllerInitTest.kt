package com.pixelpulse.android.island

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.pixelpulse.android.core.appearance.AppearancePreferences
import com.pixelpulse.android.core.events.PulseEvent
import com.pixelpulse.android.core.layout.CutoutAwareLayoutStrategy
import com.pixelpulse.android.core.layout.OverlayIslandMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Regression tests for the Kotlin property initialization-order crash where
 * `_state = MutableStateFlow(initialState())` called `buildDiagnosticsSnapshot()`
 * before `currentAppearance` was initialized.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w412dp-h915dp-xxhdpi")
class OverlayControllerInitTest {

    @Test
    fun constructsWithApplicationContextAndInitializesDiagnostics() {
        val appContext = ApplicationProvider.getApplicationContext<Application>()

        val controller = OverlayController(appContext)
        val initial = controller.state.value

        assertTrue(initial.isSupported)
        assertFalse(initial.masterSwitchEnabled)
        assertFalse(initial.isOverlayShowing)

        val diagnostics = initial.diagnostics
        assertNotNull("Expected initial diagnostics snapshot to be initialized", diagnostics)
        diagnostics!!
        assertEquals(OverlayIslandMode.IDLE, diagnostics.islandMode)
        assertFalse(diagnostics.overlayAttached)
        assertEquals(0, diagnostics.appliedStatusBarInsetPx)

        val formatted = diagnostics.formatPlainText()
        assertTrue(formatted.contains("DISPLAY"))
        assertTrue(formatted.contains("CUTOUT"))
        assertTrue(formatted.contains("OVERLAY"))
    }

    @Test
    fun initialDiagnosticsAndActivePlacementUseDefaultAppearanceValues() {
        val appContext = ApplicationProvider.getApplicationContext<Application>()
        val defaults = AppearancePreferences()

        val controller = OverlayController(appContext)
        val initialDiagnostics = requireNotNull(controller.state.value.diagnostics)

        val expectedIdlePlacement = CutoutAwareLayoutStrategy.computeCameraAnchoredPlacement(
            snapshot = initialDiagnostics.geometry,
            mode = OverlayIslandMode.IDLE,
            activeWidthDp = defaults.islandSize.widthDp,
            extraTopSpacingDp = defaults.extraTopSpacingDp
        )
        assertEquals(expectedIdlePlacement.maxWidthPx, initialDiagnostics.layoutParamsWidthPx)
        assertEquals(expectedIdlePlacement.heightPx, initialDiagnostics.layoutParamsHeightPx)
        assertEquals(expectedIdlePlacement.xOffsetPx, initialDiagnostics.layoutParamsX)
        assertEquals(expectedIdlePlacement.yOffsetPx, initialDiagnostics.layoutParamsY)

        // Transition to ACTIVE without calling applyAppearance() to confirm currentAppearance
        // was initialized with default AppearancePreferences during construction.
        controller.updateEvent(
            PulseEvent.Charging(
                id = "chg-init-test",
                title = "Charging",
                subtitle = "80% • Fast",
                batteryPercent = 80,
                isFastCharging = true,
                timestampMillis = 0L
            ),
            isExpanded = false
        )

        val activeDiagnostics = requireNotNull(controller.state.value.diagnostics)
        val expectedActivePlacement = CutoutAwareLayoutStrategy.computeCameraAnchoredPlacement(
            snapshot = activeDiagnostics.geometry,
            mode = OverlayIslandMode.ACTIVE,
            activeWidthDp = defaults.islandSize.widthDp,
            extraTopSpacingDp = defaults.extraTopSpacingDp
        )
        assertEquals(OverlayIslandMode.ACTIVE, activeDiagnostics.islandMode)
        assertEquals(expectedActivePlacement.maxWidthPx, activeDiagnostics.layoutParamsWidthPx)
        assertEquals(expectedActivePlacement.yOffsetPx, activeDiagnostics.layoutParamsY)
    }
}
