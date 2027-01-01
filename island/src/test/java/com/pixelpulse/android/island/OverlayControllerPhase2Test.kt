package com.pixelpulse.android.island

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.pixelpulse.android.core.appearance.AppearancePreferences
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
 * Phase 2 regression tests for IslandGestureHandler transitions, circular idle enforcement,
 * appearance updates, permission-gated attach/detach, and lifecycle restart behavior.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w412dp-h915dp-xxhdpi")
class OverlayControllerPhase2Test {

    @Test
    fun gestureHandlerMapsTapLongPressAndSwipeTransitions() {
        // Single tap
        assertEquals(
            IslandGestureAction.OPEN_APP,
            IslandGestureHandler.onSingleTap(OverlayIslandMode.IDLE, hasActiveEvent = false)
        )
        assertEquals(
            IslandGestureAction.EXPAND,
            IslandGestureHandler.onSingleTap(OverlayIslandMode.ACTIVE, hasActiveEvent = true)
        )
        assertEquals(
            IslandGestureAction.COLLAPSE,
            IslandGestureHandler.onSingleTap(OverlayIslandMode.EXPANDED, hasActiveEvent = true)
        )

        // Long press
        assertEquals(IslandGestureAction.OPEN_APP, IslandGestureHandler.onLongPress())

        // Swipes
        assertEquals(
            IslandGestureAction.DISMISS_ACTIVITY,
            IslandGestureHandler.onSwipe(
                deltaX = 160f,
                deltaY = 10f,
                thresholdPx = 80f,
                mode = OverlayIslandMode.ACTIVE,
                hasActiveEvent = true
            )
        )
        assertEquals(
            IslandGestureAction.DISMISS_ACTIVITY,
            IslandGestureHandler.onSwipe(
                deltaX = 0f,
                deltaY = -120f,
                thresholdPx = 80f,
                mode = OverlayIslandMode.EXPANDED,
                hasActiveEvent = true
            )
        )
        assertEquals(
            IslandGestureAction.EXPAND,
            IslandGestureHandler.onSwipe(
                deltaX = 5f,
                deltaY = 120f,
                thresholdPx = 80f,
                mode = OverlayIslandMode.ACTIVE,
                hasActiveEvent = true
            )
        )
        assertEquals(
            IslandGestureAction.NONE,
            IslandGestureHandler.onSwipe(
                deltaX = 20f,
                deltaY = 15f,
                thresholdPx = 80f,
                mode = OverlayIslandMode.ACTIVE,
                hasActiveEvent = true
            )
        )
        assertEquals(
            IslandGestureAction.NONE,
            IslandGestureHandler.onSwipe(
                deltaX = 200f,
                deltaY = 0f,
                thresholdPx = 80f,
                mode = OverlayIslandMode.IDLE,
                hasActiveEvent = false
            )
        )
    }

    @Test
    fun idleOverlayRemainsStrictlyCircularAndRespondsToMarginPreference() {
        val appContext = ApplicationProvider.getApplicationContext<Application>()
        val controller = OverlayController(appContext)

        val initialPlacement = requireNotNull(controller.state.value.lastPlacement)
        assertEquals(initialPlacement.maxWidthPx, initialPlacement.heightPx)

        controller.applyAppearance(AppearancePreferences(idleMarginDp = 8f))
        val widerPlacement = requireNotNull(controller.state.value.lastPlacement)
        assertEquals(widerPlacement.maxWidthPx, widerPlacement.heightPx)
        assertTrue(
            "Increasing idleMarginDp must grow circular diameter symmetrically",
            widerPlacement.maxWidthPx > initialPlacement.maxWidthPx
        )
    }

    @Test
    fun refusesEnableWhenPermissionDeniedAndStopsCleanlyOnRestart() {
        val appContext = ApplicationProvider.getApplicationContext<Application>()
        val controller = OverlayController(appContext)

        // Robolectric defaults SYSTEM_ALERT_WINDOW to denied.
        val enabled = controller.setMasterSwitchEnabled(true)
        assertFalse(enabled)
        assertFalse(controller.state.value.masterSwitchEnabled)
        assertFalse(controller.state.value.isOverlayShowing)
        assertEquals(OverlayActivationState.NEEDS_PERMISSION, controller.state.value.activationState)

        controller.stopCleanly()
        assertFalse(controller.state.value.isOverlayShowing)
        assertNotNull(controller.state.value.diagnostics)

        // Simulated process restart: fresh controller initializes cleanly with valid circular placement.
        val restartedController = OverlayController(appContext)
        val restartedPlacement = requireNotNull(restartedController.state.value.lastPlacement)
        assertEquals(restartedPlacement.maxWidthPx, restartedPlacement.heightPx)
        assertNotNull(restartedController.state.value.diagnostics?.formatPlainText())
    }
}
