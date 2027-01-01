package com.pixelpulse.android

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.pixelpulse.android.core.appearance.AppearancePreferences
import com.pixelpulse.android.core.layout.CutoutAwareLayoutStrategy
import com.pixelpulse.android.core.layout.OverlayIslandMode
import com.pixelpulse.android.di.AppModule
import com.pixelpulse.android.island.OverlayController
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Instrumentation regression tests covering real Android runtime construction of
 * [OverlayController] directly and via [AppModule.provideOverlayController].
 */
@RunWith(AndroidJUnit4::class)
class OverlayControllerStartupTest {

    @Test
    fun directConstructionInitializesStateDiagnosticsAndDefaults() {
        val appContext = ApplicationProvider.getApplicationContext<Application>()
        val defaults = AppearancePreferences()

        val controller = OverlayController(appContext)
        val initial = controller.state.value

        assertTrue(initial.isSupported)
        val diagnostics = initial.diagnostics
        assertNotNull(diagnostics)
        diagnostics!!

        val expectedPlacement = CutoutAwareLayoutStrategy.computeCameraAnchoredPlacement(
            snapshot = diagnostics.geometry,
            mode = OverlayIslandMode.IDLE,
            activeWidthDp = defaults.islandSize.widthDp,
            extraTopSpacingDp = defaults.extraTopSpacingDp
        )
        assertEquals(OverlayIslandMode.IDLE, diagnostics.islandMode)
        assertEquals(0, diagnostics.appliedStatusBarInsetPx)
        assertEquals(expectedPlacement.maxWidthPx, diagnostics.layoutParamsWidthPx)
        assertEquals(expectedPlacement.yOffsetPx, diagnostics.layoutParamsY)
    }

    @Test
    fun hiltProviderCreatesControllerWithInitializedDiagnostics() {
        val appContext = ApplicationProvider.getApplicationContext<Application>()
        val controller = AppModule.provideOverlayController(appContext)
        assertNotNull(controller.state.value.diagnostics)
        assertEquals(OverlayIslandMode.IDLE, controller.state.value.diagnostics?.islandMode)
    }
}
