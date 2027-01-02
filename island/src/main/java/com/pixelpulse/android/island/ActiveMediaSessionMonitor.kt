package com.pixelpulse.android.island

import android.app.Activity
import android.content.ComponentName
import android.content.Context
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import com.pixelpulse.android.core.events.EventPriority
import com.pixelpulse.android.core.events.EventRouter
import com.pixelpulse.android.core.events.PulseEvent
import com.pixelpulse.android.core.events.PulseEventSource
import com.pixelpulse.android.core.logging.PrivacyLogger
import com.pixelpulse.android.core.media.MediaActionFlags
import com.pixelpulse.android.core.media.MediaControlAction
import com.pixelpulse.android.core.media.MediaPlaybackSnapshot
import com.pixelpulse.android.core.media.MediaSessionSelector
import com.pixelpulse.android.core.notifications.OpenNotificationResult
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Public Android `MediaSessionManager` monitor (supports YouTube, YouTube Music, Spotify, etc.).
 *
 * Uses ONLY documented public APIs backed by the user's explicit Notification Access grant:
 * - ZERO Accessibility Service scraping, ZERO hidden APIs, ZERO screen scraping.
 * - Exposes transport controls strictly when advertised in `PlaybackState.actions`.
 * - Stops listening cleanly on disconnect/destroy with zero foreground service or wake lock.
 */
class ActiveMediaSessionMonitor(
    private val context: Context,
    private val eventRouter: EventRouter
) {
    private val mediaSessionManager =
        context.getSystemService(Context.MEDIA_SESSION_SERVICE) as? MediaSessionManager
    private val mainHandler = Handler(Looper.getMainLooper())
    private val listenerComponent = ComponentName(context, PulseNotificationListenerService::class.java)

    private val trackedControllers = mutableMapOf<MediaController, MediaController.Callback>()
    private var activeController: MediaController? = null
    private var started = false

    private val _activeSession = MutableStateFlow<MediaPlaybackSnapshot?>(null)
    val activeSession: StateFlow<MediaPlaybackSnapshot?> = _activeSession.asStateFlow()

    private val sessionsChangedListener = MediaSessionManager.OnActiveSessionsChangedListener { controllers ->
        syncControllers(controllers.orEmpty())
    }

    fun startIfPermitted() {
        if (!NotificationAccessHelper.isGranted(context)) {
            stop()
            return
        }
        val manager = mediaSessionManager ?: return
        if (started) {
            runCatching { manager.getActiveSessions(listenerComponent) }
                .onSuccess { syncControllers(it) }
            return
        }
        runCatching {
            manager.addOnActiveSessionsChangedListener(sessionsChangedListener, listenerComponent, mainHandler)
            started = true
            syncControllers(manager.getActiveSessions(listenerComponent))
        }.onFailure { err ->
            PrivacyLogger.w(TAG, "Unable to attach MediaSession listener: ${err.javaClass.simpleName}")
            stop()
        }
    }

    fun stop() {
        val manager = mediaSessionManager
        if (started && manager != null) {
            runCatching { manager.removeOnActiveSessionsChangedListener(sessionsChangedListener) }
        }
        started = false
        clearControllers()
        activeController = null
        _activeSession.value = null
        eventRouter.dismiss(LIVE_MEDIA_EVENT_ID)
    }

    fun sendControl(action: MediaControlAction): Boolean {
        val controller = activeController ?: return false
        val snapshot = _activeSession.value ?: return false
        if (!MediaActionFlags.isActionAllowed(snapshot, action)) return false
        val controls = controller.transportControls
        return runCatching {
            when (action) {
                MediaControlAction.PLAY -> controls.play()
                MediaControlAction.PAUSE -> controls.pause()
                MediaControlAction.NEXT -> controls.skipToNext()
                MediaControlAction.PREVIOUS -> controls.skipToPrevious()
            }
            true
        }.getOrDefault(false)
    }

    fun openActiveMediaApp(activityContext: Activity? = null): OpenNotificationResult {
        val sessionActivity = activeController?.sessionActivity ?: return OpenNotificationResult.MissingIntent
        val hasVisibleActivity = NotificationIntelligenceRepository.isUsableActivity(activityContext)
        val balMode = NotificationIntelligenceRepository.selectBalMode(
            sdkInt = android.os.Build.VERSION.SDK_INT,
            hasVisibleActivity = hasVisibleActivity,
            hasOverlayPermission = OverlayPermissionHelper.canDrawOverlays(context)
        )
        return NotificationIntelligenceRepository.sendPendingIntentSafely(
            senderContext = activityContext?.takeIf { hasVisibleActivity } ?: context,
            intent = sessionActivity,
            balMode = balMode
        )
    }

    private fun syncControllers(controllers: List<MediaController>) {
        val currentTokens = controllers.map { it.sessionToken }.toSet()
        val stale = trackedControllers.keys.filter { it.sessionToken !in currentTokens }
        stale.forEach { controller ->
            trackedControllers.remove(controller)?.let { cb ->
                runCatching { controller.unregisterCallback(cb) }
            }
        }
        controllers.forEach { controller ->
            if (trackedControllers.keys.none { it.sessionToken == controller.sessionToken }) {
                val callback = object : MediaController.Callback() {
                    override fun onPlaybackStateChanged(state: PlaybackState?) {
                        publishBestSession()
                    }

                    override fun onMetadataChanged(metadata: MediaMetadata?) {
                        publishBestSession()
                    }

                    override fun onSessionDestroyed() {
                        trackedControllers.remove(controller)
                        publishBestSession()
                    }
                }
                runCatching {
                    controller.registerCallback(callback, mainHandler)
                    trackedControllers[controller] = callback
                }
            }
        }
        publishBestSession()
    }

    private fun publishBestSession() {
        val pairs = trackedControllers.keys.mapNotNull { controller ->
            snapshotFrom(controller)?.let { controller to it }
        }
        val bestSnapshot = MediaSessionSelector.selectBest(pairs.map { it.second })
        if (bestSnapshot == null) {
            activeController = null
            _activeSession.value = null
            eventRouter.dismiss(LIVE_MEDIA_EVENT_ID)
            return
        }
        activeController = pairs.firstOrNull { it.second == bestSnapshot }?.first
        _activeSession.value = bestSnapshot
        eventRouter.submit(
            PulseEvent.Media(
                id = LIVE_MEDIA_EVENT_ID,
                title = bestSnapshot.title.ifBlank { bestSnapshot.appName },
                subtitle = if (bestSnapshot.artist.isNotBlank()) bestSnapshot.artist else bestSnapshot.appName,
                artist = bestSnapshot.artist.ifBlank { bestSnapshot.appName },
                isPlaying = bestSnapshot.isPlaying,
                progressFraction = bestSnapshot.progressFraction,
                timestampMillis = bestSnapshot.lastUpdatedMillis,
                priority = if (bestSnapshot.isPlaying) EventPriority.NORMAL else EventPriority.LOW,
                source = PulseEventSource.SYSTEM_PUBLIC_API,
                packageName = bestSnapshot.packageName,
                appName = bestSnapshot.appName,
                canPlay = bestSnapshot.canPlay,
                canPause = bestSnapshot.canPause,
                canSkipNext = bestSnapshot.canSkipNext,
                canSkipPrevious = bestSnapshot.canSkipPrevious,
                hasSessionActivity = bestSnapshot.hasSessionActivity
            )
        )
    }

    private fun snapshotFrom(controller: MediaController): MediaPlaybackSnapshot? {
        val pkg = controller.packageName ?: return null
        val playbackState = controller.playbackState ?: return null
        val stateCode = playbackState.state
        if (stateCode == PlaybackState.STATE_NONE || stateCode == PlaybackState.STATE_STOPPED) {
            return null
        }
        val metadata = controller.metadata
        val title = metadata?.getString(MediaMetadata.METADATA_KEY_TITLE).orEmpty()
            .ifBlank { metadata?.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE).orEmpty() }
        val artist = metadata?.getString(MediaMetadata.METADATA_KEY_ARTIST).orEmpty()
            .ifBlank { metadata?.getString(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE).orEmpty() }
            .ifBlank { metadata?.getString(MediaMetadata.METADATA_KEY_AUTHOR).orEmpty() }
        val album = metadata?.getString(MediaMetadata.METADATA_KEY_ALBUM).orEmpty()
        val duration = metadata?.getLong(MediaMetadata.METADATA_KEY_DURATION)?.coerceAtLeast(0L) ?: 0L
        val isPlaying = stateCode == PlaybackState.STATE_PLAYING
        val capabilities = MediaActionFlags.capabilitiesFrom(playbackState.actions, isPlaying)

        return MediaPlaybackSnapshot(
            packageName = pkg,
            appName = resolveAppLabel(pkg),
            title = title,
            artist = artist,
            album = album,
            isPlaying = isPlaying,
            positionMillis = playbackState.position.coerceAtLeast(0L),
            durationMillis = duration,
            canPlay = capabilities.canPlay,
            canPause = capabilities.canPause,
            canSkipNext = capabilities.canSkipNext,
            canSkipPrevious = capabilities.canSkipPrevious,
            hasSessionActivity = controller.sessionActivity != null,
            lastUpdatedMillis = playbackState.lastPositionUpdateTime.takeIf { it > 0L }
                ?: System.currentTimeMillis()
        )
    }

    private fun resolveAppLabel(pkg: String): String = runCatching {
        val info = context.packageManager.getApplicationInfo(pkg, 0)
        context.packageManager.getApplicationLabel(info).toString()
    }.getOrDefault(pkg)

    private fun clearControllers() {
        trackedControllers.forEach { (controller, callback) ->
            runCatching { controller.unregisterCallback(callback) }
        }
        trackedControllers.clear()
    }

    companion object {
        private const val TAG = "ActiveMediaMonitor"
        const val LIVE_MEDIA_EVENT_ID = "media-live"
    }
}
