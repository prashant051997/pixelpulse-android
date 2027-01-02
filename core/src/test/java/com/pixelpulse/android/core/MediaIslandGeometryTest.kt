package com.pixelpulse.android.core

import com.pixelpulse.android.core.events.EventRouter
import com.pixelpulse.android.core.events.PulseEvent
import com.pixelpulse.android.core.events.PulseEventSource
import com.pixelpulse.android.core.layout.CutoutAwareLayoutStrategy
import com.pixelpulse.android.core.layout.CutoutRect
import com.pixelpulse.android.core.layout.DisplayGeometrySnapshot
import com.pixelpulse.android.core.layout.IslandTapDiagnostics
import com.pixelpulse.android.core.layout.OverlayIslandMode
import com.pixelpulse.android.core.media.MediaPlaybackSnapshot
import com.pixelpulse.android.core.media.MediaSessionSelector
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaIslandGeometryTest {

    private fun pixel10Portrait(): DisplayGeometrySnapshot = DisplayGeometrySnapshot(
        screenWidthPx = 1080,
        screenHeightPx = 2424,
        statusBarHeightPx = 136,
        density = 2.625f,
        cutoutRects = listOf(CutoutRect(leftPx = 485, topPx = 0, rightPx = 595, bottomPx = 173)),
        isLandscape = false
    )

    @Test
    fun compactMediaCutoutPairIsSymmetricallyCenteredOnCameraWithIdleHeight() {
        val snapshot = pixel10Portrait()
        val idle = CutoutAwareLayoutStrategy.computeCameraAnchoredPlacement(
            snapshot = snapshot,
            mode = OverlayIslandMode.IDLE,
            idleMarginDp = 3f
        )
        val compactMedia = CutoutAwareLayoutStrategy.computeCameraAnchoredPlacement(
            snapshot = snapshot,
            mode = OverlayIslandMode.ACTIVE,
            idleMarginDp = 3f,
            compactMediaCutoutPair = true
        )

        // Height matches circular camera ring exactly — no tall vertical stretch.
        assertEquals(idle.heightPx, compactMedia.heightPx)
        // Width grows symmetrically for left artwork + inner gap + pad and right icon + inner gap + pad.
        val sideWing = Math.round((24f + 8f + 6f) * snapshot.density)
        assertEquals(idle.maxWidthPx + sideWing * 2, compactMedia.maxWidthPx)
        // Center remains locked onto the detected camera aperture.
        val apertureCenterX = requireNotNull(snapshot.detectTopCameraAperture()).centerXPx
        assertTrue(abs(compactMedia.plannedCenterXPx - apertureCenterX) <= 1)
        assertEquals(idle.yOffsetPx, compactMedia.yOffsetPx)
        assertEquals(compactMedia.heightPx / 2f, compactMedia.cornerRadiusPx, 0.01f)
    }

    @Test
    fun compactMediaCutoutPairStaysInsideScreenBoundsForOffCenterCutout() {
        val offCenter = DisplayGeometrySnapshot(
            screenWidthPx = 1080,
            screenHeightPx = 2424,
            statusBarHeightPx = 120,
            density = 2.625f,
            cutoutRects = listOf(CutoutRect(leftPx = 20, topPx = 0, rightPx = 110, bottomPx = 120)),
            isLandscape = false
        )
        val placement = CutoutAwareLayoutStrategy.computeCameraAnchoredPlacement(
            snapshot = offCenter,
            mode = OverlayIslandMode.ACTIVE,
            compactMediaCutoutPair = true
        )
        assertTrue(placement.xOffsetPx >= 0)
        assertTrue(placement.xOffsetPx + placement.maxWidthPx <= offCenter.screenWidthPx)
        assertTrue(placement.yOffsetPx >= 0)
    }

    @Test
    fun expandedMediaPillGrowsHorizontallyFromCameraAnchorWithoutExceedingBounds() {
        val snapshot = pixel10Portrait()
        val compactMedia = CutoutAwareLayoutStrategy.computeCameraAnchoredPlacement(
            snapshot = snapshot,
            mode = OverlayIslandMode.ACTIVE,
            compactMediaCutoutPair = true
        )
        val expandedMedia = CutoutAwareLayoutStrategy.computeCameraAnchoredPlacement(
            snapshot = snapshot,
            mode = OverlayIslandMode.EXPANDED,
            expandedHeightDp = 108f
        )
        assertTrue(expandedMedia.maxWidthPx > compactMedia.maxWidthPx)
        assertTrue(expandedMedia.heightPx > compactMedia.heightPx)
        assertTrue(expandedMedia.xOffsetPx >= 0)
        assertTrue(expandedMedia.xOffsetPx + expandedMedia.maxWidthPx <= snapshot.screenWidthPx)
    }

    @Test
    fun islandTapDiagnosticsFormatsPrivacySafePlainText() {
        val diag = IslandTapDiagnostics(
            tapReceived = true,
            targetResolved = "MEDIA_APP_ICON",
            actionDispatched = "OPEN_MEDIA_APP",
            actionResult = "DISPATCHED",
            failureReason = null
        )
        val text = diag.formatPlainText()
        assertTrue(text.contains("Tap received: true"))
        assertTrue(text.contains("Target resolved: MEDIA_APP_ICON"))
        assertTrue(text.contains("Action dispatched: OPEN_MEDIA_APP"))
        assertTrue(text.contains("Action result: DISPATCHED"))
        assertTrue(text.contains("Failure reason: none"))
    }

    @Test
    fun eventRouterPropagatesYouTubeMetadataChangesAndArtworkUpdates() {
        val router = EventRouter()
        val track1 = PulseEvent.Media(
            id = "live-media",
            title = "First Video",
            subtitle = "Channel A",
            artist = "Channel A",
            isPlaying = true,
            progressFraction = 0.2f,
            timestampMillis = 1000L,
            source = PulseEventSource.SYSTEM_PUBLIC_API,
            packageName = "com.google.android.youtube",
            appName = "YouTube",
            canPlay = false,
            canPause = true,
            canSkipNext = true,
            canSkipPrevious = true,
            hasSessionActivity = true,
            hasArtwork = true,
            artworkVersion = 1L
        )
        router.submit(track1)
        val active1 = router.state.value.activeEvent as PulseEvent.Media
        assertEquals("First Video", active1.title)
        assertTrue(active1.hasArtwork)
        assertEquals(1L, active1.artworkVersion)

        // Switching track updates the same slot with incremented artworkVersion.
        val track2 = track1.copy(
            title = "Second Video",
            artist = "Channel B",
            subtitle = "Channel B",
            hasArtwork = false,
            artworkVersion = 2L,
            timestampMillis = 2000L
        )
        router.submit(track2)
        val active2 = router.state.value.activeEvent as PulseEvent.Media
        assertEquals("Second Video", active2.title)
        assertFalse(active2.hasArtwork)
        assertEquals(2L, active2.artworkVersion)
        assertEquals(0, router.state.value.queuedEvents.size)

        // Stopped playback dismisses the event cleanly.
        router.dismiss("live-media")
        assertNull(router.state.value.activeEvent)
    }

    @Test
    fun mediaSessionSelectorPrefersPlayingYouTubeSessionOverPausedOne() {
        val pausedSpotify = MediaPlaybackSnapshot(
            packageName = "com.spotify.music",
            appName = "Spotify",
            title = "Old Track",
            artist = "Artist",
            isPlaying = false,
            lastUpdatedMillis = 5000L,
            hasArtwork = true,
            artworkVersion = 1L
        )
        val playingYouTube = MediaPlaybackSnapshot(
            packageName = "com.google.android.youtube",
            appName = "YouTube",
            title = "Live Demo",
            artist = "Google",
            isPlaying = true,
            lastUpdatedMillis = 3000L,
            hasArtwork = true,
            artworkVersion = 2L
        )
        val best = MediaSessionSelector.selectBest(listOf(pausedSpotify, playingYouTube))
        assertEquals("com.google.android.youtube", best?.packageName)
        assertEquals(2L, best?.artworkVersion)
    }
}
