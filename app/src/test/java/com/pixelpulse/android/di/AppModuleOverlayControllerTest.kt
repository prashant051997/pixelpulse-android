package com.pixelpulse.android.di

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.pixelpulse.android.core.appearance.AppearancePreferences
import com.pixelpulse.android.core.layout.CutoutAwareLayoutStrategy
import com.pixelpulse.android.core.layout.OverlayIslandMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Verifies the Hilt-provided [com.pixelpulse.android.island.OverlayController] can be
 * created with an application context and initializes diagnostics with default appearance values.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "w412dp-h915dp-xxhdpi")
class AppModuleOverlayControllerTest {

    @Test
    fun hiltProviderCreatesInitializedOverlayController() {
        val appContext = ApplicationProvider.getApplicationContext<Application>()
        val defaults = AppearancePreferences()

        val controller = AppModule.provideOverlayController(appContext)
        val initial = controller.state.value

        assertTrue(initial.isSupported)
        val diagnostics = initial.diagnostics
        assertNotNull("Expected Hilt-provided controller diagnostics to be non-null", diagnostics)
        diagnostics!!

        val expectedPlacement = CutoutAwareLayoutStrategy.computeCameraAnchoredPlacement(
            snapshot = diagnostics.geometry,
            mode = OverlayIslandMode.IDLE,
            activeWidthDp = defaults.islandSize.widthDp,
            extraTopSpacingDp = defaults.extraTopSpacingDp
        )
        assertEquals(OverlayIslandMode.IDLE, diagnostics.islandMode)
        assertEquals(expectedPlacement.maxWidthPx, diagnostics.layoutParamsWidthPx)
        assertEquals(expectedPlacement.yOffsetPx, diagnostics.layoutParamsY)
    }
}
