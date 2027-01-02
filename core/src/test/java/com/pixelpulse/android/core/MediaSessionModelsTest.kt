package com.pixelpulse.android.core

import com.pixelpulse.android.core.media.MediaActionFlags
import com.pixelpulse.android.core.media.MediaControlAction
import com.pixelpulse.android.core.media.MediaPlaybackSnapshot
import com.pixelpulse.android.core.media.MediaSessionSelector
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Unit tests for public MediaSession capability bitmask evaluation and session selection
 * (covers YouTube playback metadata and advertised transport controls).
 */
class MediaSessionModelsTest {

    @Test
    fun capabilitiesFromRespectsAdvertisedPlaybackStateBitmask() {
        val playingYouTube = MediaActionFlags.capabilitiesFrom(
            actionsBitmask = MediaActionFlags.ACTION_PAUSE or MediaActionFlags.ACTION_SKIP_TO_NEXT,
            isPlaying = true
        )
        assertTrue(playingYouTube.canPause)
        assertFalse(playingYouTube.canPlay)
        assertTrue(playingYouTube.canSkipNext)
        assertFalse(playingYouTube.canSkipPrevious)

        val pausedToggleOnly = MediaActionFlags.capabilitiesFrom(
            actionsBitmask = MediaActionFlags.ACTION_PLAY_PAUSE,
            isPlaying = false
        )
        assertTrue(pausedToggleOnly.canPlay)
        assertFalse(pausedToggleOnly.canPause)
        assertFalse(pausedToggleOnly.canSkipNext)
        assertFalse(pausedToggleOnly.canSkipPrevious)
    }

    @Test
    fun selectBestPrefersActiveYouTubeSessionOverNewerPausedSession() {
        val pausedMusic = MediaPlaybackSnapshot(
            packageName = "com.example.music",
            appName = "Music",
            title = "Paused Track",
            artist = "Artist",
            isPlaying = false,
            lastUpdatedMillis = 5000L
        )
        val playingYouTube = MediaPlaybackSnapshot(
            packageName = "com.google.android.youtube",
            appName = "YouTube",
            title = "Pixel 10 Deep Dive",
            artist = "Creator",
            isPlaying = true,
            positionMillis = 30_000L,
            durationMillis = 120_000L,
            canPause = true,
            canSkipNext = true,
            lastUpdatedMillis = 2000L
        )

        val selected = MediaSessionSelector.selectBest(listOf(pausedMusic, playingYouTube))
        assertEquals("com.google.android.youtube", selected?.packageName)
        assertEquals(0.25f, selected?.progressFraction ?: 0f, 0.001f)
        assertTrue(MediaActionFlags.isActionAllowed(playingYouTube, MediaControlAction.PAUSE))
        assertFalse(MediaActionFlags.isActionAllowed(playingYouTube, MediaControlAction.PREVIOUS))
    }

    @Test
    fun selectBestIgnoresEmptyStoppedSessionsAndClampsProgress() {
        val blank = MediaPlaybackSnapshot(
            packageName = "com.example.empty",
            appName = "Empty",
            title = " ",
            artist = "",
            isPlaying = false,
            durationMillis = 0L
        )
        assertNull(MediaSessionSelector.selectBest(listOf(blank)))
        assertEquals(0f, blank.progressFraction, 0.001f)

        val overDuration = blank.copy(title = "Video", positionMillis = 500L, durationMillis = 100L)
        assertEquals(1f, overDuration.progressFraction, 0.001f)
    }
}
