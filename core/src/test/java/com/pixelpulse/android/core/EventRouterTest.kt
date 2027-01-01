package com.pixelpulse.android.core

import com.pixelpulse.android.core.events.EventPriority
import com.pixelpulse.android.core.events.EventRouter
import com.pixelpulse.android.core.events.PulseEvent
import com.pixelpulse.android.core.layout.CutoutAwareLayoutStrategy
import com.pixelpulse.android.core.layout.CutoutRect
import com.pixelpulse.android.core.layout.DisplayGeometrySnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EventRouterTest {

    @Test
    fun higherPriorityEventPreemptsLowerPriorityEvent() {
        val router = EventRouter()
        val charging = PulseEvent.Charging(
            id = "chg-1",
            title = "Charging",
            subtitle = "50%",
            batteryPercent = 50,
            isFastCharging = false,
            timestampMillis = 1_000L,
            priority = EventPriority.NORMAL
        )
        val timer = PulseEvent.Timer(
            id = "tmr-1",
            title = "Focus Timer",
            subtitle = "4:00",
            remainingSeconds = 240,
            totalSeconds = 600,
            timestampMillis = 1_100L,
            priority = EventPriority.URGENT
        )

        router.submit(charging)
        val afterTimer = router.submit(timer)

        assertEquals("tmr-1", afterTimer.activeEvent?.id)
        assertEquals(listOf("chg-1"), afterTimer.queuedEvents.map { it.id })
    }

    @Test
    fun sameSlotKeyReplacesPreviousEventInsteadOfDuplicating() {
        val router = EventRouter()
        router.submit(
            PulseEvent.Charging(
                id = "chg-1",
                title = "Charging",
                subtitle = "20%",
                batteryPercent = 20,
                isFastCharging = false,
                timestampMillis = 1_000L
            )
        )
        val state = router.submit(
            PulseEvent.Charging(
                id = "chg-2",
                title = "Fast Charging",
                subtitle = "22%",
                batteryPercent = 22,
                isFastCharging = true,
                timestampMillis = 2_000L
            )
        )

        assertEquals("chg-2", state.activeEvent?.id)
        assertTrue(state.queuedEvents.isEmpty())
    }

    @Test
    fun dismissingActiveEventPromotesNextQueuedEventAndCollapsesWhenEmpty() {
        val router = EventRouter()
        router.submit(
            PulseEvent.Media(
                id = "med-1",
                title = "Track",
                subtitle = "Playing",
                artist = "Artist",
                isPlaying = true,
                progressFraction = 0.3f,
                timestampMillis = 1_000L
            )
        )
        router.submit(
            PulseEvent.Notification(
                id = "ntf-1",
                appName = "Chat",
                title = "New Message",
                subtitle = "Hidden",
                timestampMillis = 2_000L
            )
        )
        router.setExpanded(true)

        val afterDismissActive = router.dismiss("ntf-1")
        assertEquals("med-1", afterDismissActive.activeEvent?.id)
        assertTrue(afterDismissActive.isExpanded)

        val afterDismissLast = router.dismiss("med-1")
        assertNull(afterDismissLast.activeEvent)
        assertFalse(afterDismissLast.isExpanded)
    }

    @Test
    fun clearAllRemovesActiveAndQueuedEvents() {
        val router = EventRouter()
        router.submit(
            PulseEvent.Media(
                id = "med-1",
                title = "Track",
                subtitle = "Playing",
                artist = "Artist",
                isPlaying = true,
                progressFraction = 0.5f,
                timestampMillis = 1_000L
            )
        )
        router.setExpanded(true)
        router.clearAll()

        val state = router.state.value
        assertNull(state.activeEvent)
        assertTrue(state.queuedEvents.isEmpty())
        assertFalse(state.isExpanded)
    }

    @Test
    fun cutoutAwarePlacementAlwaysClearsTopCutoutAndStatusBar() {
        val tallCutoutSnapshot = DisplayGeometrySnapshot(
            screenWidthPx = 1080,
            screenHeightPx = 2424,
            statusBarHeightPx = 120,
            density = 2.75f,
            cutoutRects = listOf(CutoutRect(leftPx = 490, topPx = 0, rightPx = 590, bottomPx = 152)),
            isLandscape = false
        )

        val placement = CutoutAwareLayoutStrategy.computePlacement(tallCutoutSnapshot)
        assertTrue(placement.yOffsetPx > 152)
        assertTrue(placement.avoidsCutout)
        assertTrue(placement.avoidsStatusIndicators)
        assertTrue(placement.maxWidthPx in 1..1080)
    }

    @Test
    fun cutoutAwarePlacementHandlesLandscapeSideCutout() {
        val landscapeSnapshot = DisplayGeometrySnapshot(
            screenWidthPx = 2400,
            screenHeightPx = 1080,
            statusBarHeightPx = 80,
            density = 2.75f,
            cutoutRects = listOf(CutoutRect(leftPx = 0, topPx = 480, rightPx = 140, bottomPx = 600)),
            isLandscape = true
        )

        val placement = CutoutAwareLayoutStrategy.computePlacement(landscapeSnapshot)
        assertTrue(placement.xOffsetPx > 0)
        assertTrue(placement.yOffsetPx > 80)
    }

    @Test
    fun cutoutAwarePlacementClampsExtraTopSpacingSafely() {
        val snapshot = DisplayGeometrySnapshot(
            screenWidthPx = 1080,
            screenHeightPx = 2424,
            statusBarHeightPx = 120,
            density = 2.0f,
            cutoutRects = listOf(CutoutRect(leftPx = 490, topPx = 0, rightPx = 590, bottomPx = 140)),
            isLandscape = false
        )

        val base = CutoutAwareLayoutStrategy.computePlacement(snapshot, extraTopSpacingDp = 0f)
        val negative = CutoutAwareLayoutStrategy.computePlacement(snapshot, extraTopSpacingDp = -50f)
        val max = CutoutAwareLayoutStrategy.computePlacement(snapshot, extraTopSpacingDp = 32f)
        val overflow = CutoutAwareLayoutStrategy.computePlacement(snapshot, extraTopSpacingDp = 200f)

        assertEquals(base.yOffsetPx, negative.yOffsetPx)
        assertTrue(negative.yOffsetPx > 140)
        assertEquals(base.yOffsetPx + 64, max.yOffsetPx)
        assertEquals(max.yOffsetPx, overflow.yOffsetPx)
    }

    @Test
    fun idleCameraAnchoredPlacementCentersTightlyOnCutoutWithoutDoubleInset() {
        val snapshot = DisplayGeometrySnapshot(
            screenWidthPx = 1080,
            screenHeightPx = 2424,
            statusBarHeightPx = 132,
            density = 3.0f,
            cutoutRects = listOf(CutoutRect(leftPx = 500, topPx = 28, rightPx = 580, bottomPx = 108)),
            isLandscape = false,
            densityDpi = 480,
            displayRotationDegrees = 0,
            safeInsetTopPx = 108,
            statusBarInsetTopPx = 132
        )

        val idle = CutoutAwareLayoutStrategy.computeCameraAnchoredPlacement(
            snapshot = snapshot,
            mode = com.pixelpulse.android.core.layout.OverlayIslandMode.IDLE
        )

        val camera = requireNotNull(idle.cameraRect)
        // Camera is 80x80 at center (540, 68). Idle ring adds 6dp * 3.0 = 18px -> 98x98 centered at (540, 68).
        assertEquals(98, idle.maxWidthPx)
        assertEquals(98, idle.heightPx)
        assertEquals(0, idle.appliedStatusBarInsetPx)
        assertEquals(camera.centerXPx, idle.plannedCenterXPx)
        assertEquals(camera.centerYPx, idle.plannedCenterYPx)
        assertTrue(idle.isIdleMode)
        assertEquals("TOP|START", idle.gravityLabel)
    }

    @Test
    fun expandedCameraAnchoredPlacementPreservesHorizontalCameraAnchorAndFormatsDiagnostics() {
        val snapshot = DisplayGeometrySnapshot(
            screenWidthPx = 1080,
            screenHeightPx = 2424,
            statusBarHeightPx = 132,
            density = 3.0f,
            cutoutRects = listOf(CutoutRect(leftPx = 500, topPx = 28, rightPx = 580, bottomPx = 108)),
            isLandscape = false,
            densityDpi = 480,
            displayRotationDegrees = 0,
            safeInsetTopPx = 108,
            statusBarInsetTopPx = 132
        )

        val expanded = CutoutAwareLayoutStrategy.computeCameraAnchoredPlacement(
            snapshot = snapshot,
            mode = com.pixelpulse.android.core.layout.OverlayIslandMode.EXPANDED
        )
        val camera = requireNotNull(expanded.cameraRect)

        assertEquals(0, expanded.appliedStatusBarInsetPx)
        assertEquals(camera.centerXPx, expanded.plannedCenterXPx)
        assertFalse(expanded.isIdleMode)

        val diag = com.pixelpulse.android.core.layout.CameraAlignmentDiagnostics(
            geometry = snapshot,
            cameraRect = camera,
            islandMode = com.pixelpulse.android.core.layout.OverlayIslandMode.IDLE,
            overlayAttached = true,
            layoutParamsWidthPx = 98,
            layoutParamsHeightPx = 98,
            gravityLabel = "TOP|START",
            layoutParamsX = 491,
            layoutParamsY = 19,
            appliedStatusBarInsetPx = 0,
            cutoutLayoutModeLabel = "LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS",
            fitInsetsTypesLabel = "0 (none)",
            plannedCenterXPx = 540,
            plannedCenterYPx = 68,
            measuredRect = CutoutRect(491, 19, 589, 117)
        )
        val text = diag.formatPlainText()
        assertTrue(text.contains("DISPLAY"))
        assertTrue(text.contains("CUTOUT"))
        assertTrue(text.contains("OVERLAY"))
        assertTrue(text.contains("WindowMetrics bounds"))
        assertTrue(text.contains("safeInsetTop: 108 px"))
        assertTrue(text.contains("Delta (overlay centre - camera centre): (dx=0, dy=0) px"))
    }
}
