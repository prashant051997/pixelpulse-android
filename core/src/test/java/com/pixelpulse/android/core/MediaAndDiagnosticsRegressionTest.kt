package com.pixelpulse.android.core

import com.pixelpulse.android.core.layout.IslandTapDiagnostics
import com.pixelpulse.android.core.media.MediaActionFlags
import com.pixelpulse.android.core.media.MediaControlAction
import com.pixelpulse.android.core.media.MediaPlaybackSnapshot
import com.pixelpulse.android.core.media.MediaSessionDiagnostics
import com.pixelpulse.android.core.media.MediaSessionSelector
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaAndDiagnosticsRegressionTest {

    @Test
    fun selectBestIndexPairsPlayingYouTubeWithExactIndex() {
        val paused = MediaPlaybackSnapshot(
            packageName = "com.spotify.music",
            appName = "Spotify",
            title = "Paused Track",
            artist = "Artist",
            isPlaying = false,
            lastUpdatedMillis = 9000L
        )
        val playingYouTube = MediaPlaybackSnapshot(
            packageName = "com.google.android.youtube",
            appName = "YouTube",
            title = "Playing Video",
            artist = "Channel",
            isPlaying = true,
            lastUpdatedMillis = 1000L
        )
        assertEquals(1, MediaSessionSelector.selectBestIndex(listOf(paused, playingYouTube)))
        assertNull(MediaSessionSelector.selectBestIndex(emptyList()))
    }

    @Test
    fun liveActionFlagsRespectPlayPauseNextPreviousAndBufferingState() {
        val maskPlayPauseOnly = MediaActionFlags.ACTION_PLAY_PAUSE

        // While PAUSED with ACTION_PLAY_PAUSE -> PLAY allowed, PAUSE/NEXT/PREVIOUS disallowed.
        assertTrue(MediaActionFlags.isActionAllowedLive(maskPlayPauseOnly, MediaActionFlags.STATE_PAUSED, MediaControlAction.PLAY))
        assertFalse(MediaActionFlags.isActionAllowedLive(maskPlayPauseOnly, MediaActionFlags.STATE_PAUSED, MediaControlAction.PAUSE))
        assertFalse(MediaActionFlags.isActionAllowedLive(maskPlayPauseOnly, MediaActionFlags.STATE_PAUSED, MediaControlAction.NEXT))
        assertFalse(MediaActionFlags.isActionAllowedLive(maskPlayPauseOnly, MediaActionFlags.STATE_PAUSED, MediaControlAction.PREVIOUS))

        // While PLAYING or BUFFERING with ACTION_PLAY_PAUSE -> PAUSE allowed, PLAY disallowed.
        assertTrue(MediaActionFlags.isActionAllowedLive(maskPlayPauseOnly, MediaActionFlags.STATE_PLAYING, MediaControlAction.PAUSE))
        assertFalse(MediaActionFlags.isActionAllowedLive(maskPlayPauseOnly, MediaActionFlags.STATE_PLAYING, MediaControlAction.PLAY))
        assertTrue(MediaActionFlags.isActionAllowedLive(maskPlayPauseOnly, MediaActionFlags.STATE_BUFFERING, MediaControlAction.PAUSE))
        assertFalse(MediaActionFlags.isActionAllowedLive(maskPlayPauseOnly, MediaActionFlags.STATE_BUFFERING, MediaControlAction.PLAY))

        // Explicit NEXT and PREVIOUS flags.
        val fullMask = MediaActionFlags.ACTION_PLAY or
            MediaActionFlags.ACTION_PAUSE or
            MediaActionFlags.ACTION_SKIP_TO_NEXT or
            MediaActionFlags.ACTION_SKIP_TO_PREVIOUS
        assertTrue(MediaActionFlags.isActionAllowedLive(fullMask, MediaActionFlags.STATE_PLAYING, MediaControlAction.NEXT))
        assertTrue(MediaActionFlags.isActionAllowedLive(fullMask, MediaActionFlags.STATE_PLAYING, MediaControlAction.PREVIOUS))
    }

    @Test
    fun mediaSessionDiagnosticsFormatsWithoutPrivateMediaContent() {
        val diag = MediaSessionDiagnostics(
            selectedPackage = "com.google.android.youtube",
            selectedAppName = "YouTube",
            controllerConnected = true,
            activeSessionCount = 2,
            playbackStateCode = MediaActionFlags.STATE_PLAYING,
            playbackStateLabel = "PLAYING",
            supportedActions = listOf("PREVIOUS", "PAUSE", "NEXT"),
            lastClickedAction = "PAUSE",
            lastDispatchResult = "DISPATCHED",
            lastFailureReason = null
        )
        val text = diag.formatPlainText()
        assertTrue(text.contains("Active session count: 2"))
        assertTrue(text.contains("Selected package: com.google.android.youtube"))
        assertTrue(text.contains("Controller connected: true"))
        assertTrue(text.contains("Supported actions: PREVIOUS, PAUSE, NEXT"))
        assertTrue(text.contains("Last click received: PAUSE"))
        assertTrue(text.contains("Dispatch result: DISPATCHED"))
        assertTrue(text.contains("Failure reason: none"))
    }

    @Test
    fun islandTapDiagnosticsIncludesEveryStageField() {
        val diag = IslandTapDiagnostics(
            tapReceived = true,
            targetResolved = "COMPACT_MEDIA_PILL",
            actionDispatched = "EXPAND",
            actionResult = "DISPATCHED",
            failureReason = null,
            touchEventStage = "ACTION_UP_TAP",
            actionDownReceived = true,
            actionUpReceived = true,
            tapRecognized = true,
            callbackInvoked = true,
            stateUpdated = true,
            windowManagerUpdated = true,
            islandMode = "ACTIVE"
        )
        val text = diag.formatPlainText()
        assertTrue(text.contains("Stage: ACTION_UP_TAP"))
        assertTrue(text.contains("ACTION_DOWN received: true"))
        assertTrue(text.contains("ACTION_UP received: true"))
        assertTrue(text.contains("Tap recognized: true"))
        assertTrue(text.contains("Callback invoked: true"))
        assertTrue(text.contains("State updated: true"))
        assertTrue(text.contains("WindowManager updated: true"))
        assertTrue(text.contains("Action result: DISPATCHED"))
    }
}
