package com.pixelpulse.android.core.media

/**
 * Standard transport controls supported strictly via public `MediaController.TransportControls`.
 */
enum class MediaControlAction {
    PLAY,
    PAUSE,
    NEXT,
    PREVIOUS
}

/**
 * Pure-Kotlin snapshot of an active Android `MediaSession` (e.g., YouTube, YouTube Music, Spotify).
 * Capabilities reflect the actual `PlaybackState.actions` bitmask advertised by the media app.
 */
data class MediaPlaybackSnapshot(
    val packageName: String,
    val appName: String,
    val title: String,
    val artist: String,
    val album: String = "",
    val isPlaying: Boolean,
    val positionMillis: Long = 0L,
    val durationMillis: Long = 0L,
    val canPlay: Boolean = false,
    val canPause: Boolean = false,
    val canSkipNext: Boolean = false,
    val canSkipPrevious: Boolean = false,
    val hasSessionActivity: Boolean = false,
    val hasArtwork: Boolean = false,
    val artworkVersion: Long = 0L,
    val lastUpdatedMillis: Long = 0L
) {
    val progressFraction: Float
        get() = if (durationMillis > 0L) {
            (positionMillis.toFloat() / durationMillis.toFloat()).coerceIn(0f, 1f)
        } else {
            0f
        }
}

/**
 * Standard Android `PlaybackState` bitmask values (mirrored here so `:core` stays pure JVM-testable).
 */
object MediaActionFlags {
    const val ACTION_PAUSE = 1L shl 1
    const val ACTION_PLAY = 1L shl 2
    const val ACTION_SKIP_TO_PREVIOUS = 1L shl 4
    const val ACTION_SKIP_TO_NEXT = 1L shl 5
    const val ACTION_PLAY_PAUSE = 1L shl 9

    fun capabilitiesFrom(actionsBitmask: Long, isPlaying: Boolean): MediaCapabilities {
        val playPause = (actionsBitmask and ACTION_PLAY_PAUSE) != 0L
        return MediaCapabilities(
            canPlay = (actionsBitmask and ACTION_PLAY) != 0L || (playPause && !isPlaying),
            canPause = (actionsBitmask and ACTION_PAUSE) != 0L || (playPause && isPlaying),
            canSkipNext = (actionsBitmask and ACTION_SKIP_TO_NEXT) != 0L,
            canSkipPrevious = (actionsBitmask and ACTION_SKIP_TO_PREVIOUS) != 0L
        )
    }

    fun isActionAllowed(snapshot: MediaPlaybackSnapshot, action: MediaControlAction): Boolean = when (action) {
        MediaControlAction.PLAY -> snapshot.canPlay
        MediaControlAction.PAUSE -> snapshot.canPause
        MediaControlAction.NEXT -> snapshot.canSkipNext
        MediaControlAction.PREVIOUS -> snapshot.canSkipPrevious
    }
}

data class MediaCapabilities(
    val canPlay: Boolean,
    val canPause: Boolean,
    val canSkipNext: Boolean,
    val canSkipPrevious: Boolean
)

/**
 * Picks the single most relevant active media session without hardcoding one app.
 * Prefers actively playing sessions, then the most recently updated session with a non-blank title.
 */
object MediaSessionSelector {
    fun selectBest(sessions: List<MediaPlaybackSnapshot>): MediaPlaybackSnapshot? =
        sessions
            .filter { it.title.isNotBlank() || it.isPlaying }
            .sortedWith(
                compareByDescending<MediaPlaybackSnapshot> { it.isPlaying }
                    .thenByDescending { it.lastUpdatedMillis }
            )
            .firstOrNull()
}
