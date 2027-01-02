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
 * Privacy-safe diagnostics for active media session selection and playback control dispatch.
 * Never records song titles, video titles, artist names, or channel names.
 */
data class MediaSessionDiagnostics(
    val selectedPackage: String? = null,
    val selectedAppName: String? = null,
    val notificationAccessGranted: Boolean = false,
    val listenerConnected: Boolean = false,
    val controllerConnected: Boolean = false,
    val activeSessionCount: Int = 0,
    val playbackStateCode: Int = 0,
    val playbackStateLabel: String = "NONE",
    val supportedActions: List<String> = emptyList(),
    val lastClickedAction: String? = null,
    val lastDispatchResult: String = "NONE",
    val lastFailureReason: String? = null,
    val timestampMillis: Long = System.currentTimeMillis()
) {
    fun formatPlainText(): String = buildString {
        appendLine("PixelPulse Media Diagnostics")
        appendLine("============================")
        appendLine("- Notification access granted: $notificationAccessGranted")
        appendLine("- Notification listener connected: $listenerConnected")
        appendLine("- Active session count: $activeSessionCount")
        appendLine("- Selected package: ${selectedPackage ?: "none"}")
        appendLine("- Selected app: ${selectedAppName ?: "none"}")
        appendLine("- Controller connected: $controllerConnected")
        appendLine("- Playback state: $playbackStateLabel ($playbackStateCode)")
        appendLine("- Supported actions: ${supportedActions.ifEmpty { listOf("none") }.joinToString(", ")}")
        appendLine("- Last click received: ${lastClickedAction ?: "none"}")
        appendLine("- Dispatch result: $lastDispatchResult")
        appendLine("- Failure reason: ${lastFailureReason ?: "none"}")
    }.trimEnd()
}

/**
 * Standard Android `PlaybackState` bitmask & state values (mirrored here so `:core` stays pure JVM-testable).
 */
object MediaActionFlags {
    const val ACTION_PAUSE = 1L shl 1
    const val ACTION_PLAY = 1L shl 2
    const val ACTION_SKIP_TO_PREVIOUS = 1L shl 4
    const val ACTION_SKIP_TO_NEXT = 1L shl 5
    const val ACTION_PLAY_PAUSE = 1L shl 9

    const val STATE_NONE = 0
    const val STATE_STOPPED = 1
    const val STATE_PAUSED = 2
    const val STATE_PLAYING = 3
    const val STATE_FAST_FORWARDING = 4
    const val STATE_REWINDING = 5
    const val STATE_BUFFERING = 6

    fun isActivePlaybackState(stateCode: Int): Boolean =
        stateCode == STATE_PLAYING ||
            stateCode == STATE_BUFFERING ||
            stateCode == STATE_FAST_FORWARDING ||
            stateCode == STATE_REWINDING

    fun stateLabel(stateCode: Int): String = when (stateCode) {
        STATE_NONE -> "NONE"
        STATE_STOPPED -> "STOPPED"
        STATE_PAUSED -> "PAUSED"
        STATE_PLAYING -> "PLAYING"
        STATE_FAST_FORWARDING -> "FAST_FORWARDING"
        STATE_REWINDING -> "REWINDING"
        STATE_BUFFERING -> "BUFFERING"
        else -> "STATE_$stateCode"
    }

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

    fun isActionAllowedLive(actionsBitmask: Long, stateCode: Int, action: MediaControlAction): Boolean {
        val caps = capabilitiesFrom(actionsBitmask, isActivePlaybackState(stateCode))
        return when (action) {
            MediaControlAction.PLAY -> caps.canPlay
            MediaControlAction.PAUSE -> caps.canPause
            MediaControlAction.NEXT -> caps.canSkipNext
            MediaControlAction.PREVIOUS -> caps.canSkipPrevious
        }
    }

    fun supportedActionNames(caps: MediaCapabilities): List<String> = buildList {
        if (caps.canPreviousOrNull()) add("PREVIOUS")
        if (caps.canPlay) add("PLAY")
        if (caps.canPause) add("PAUSE")
        if (caps.canSkipNext) add("NEXT")
    }

    private fun MediaCapabilities.canPreviousOrNull(): Boolean = canSkipPrevious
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
        selectBestIndex(sessions)?.let { sessions[it] }

    fun selectBestIndex(sessions: List<MediaPlaybackSnapshot>): Int? {
        val eligible = sessions.indices.filter { idx ->
            sessions[idx].isPlaying || sessions[idx].title.isNotBlank()
        }
        if (eligible.isEmpty()) return null
        return eligible.maxWithOrNull(
            compareBy<Int>(
                { if (sessions[it].isPlaying) 1 else 0 },
                { if (sessions[it].title.isNotBlank()) 1 else 0 },
                { sessions[it].lastUpdatedMillis }
            )
        )
    }
}
