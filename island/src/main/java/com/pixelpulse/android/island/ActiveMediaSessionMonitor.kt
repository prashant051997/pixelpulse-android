package com.pixelpulse.android.island

import android.app.Activity
import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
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
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.max
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Public Android `MediaSessionManager` monitor (supports YouTube, YouTube Music, Spotify, etc.).
 *
 * Uses ONLY documented public APIs backed by the user's explicit Notification Access grant:
 * - ZERO Accessibility Service scraping, ZERO hidden APIs, ZERO screen scraping.
 * - Extracts thumbnail/album artwork bitmaps directly from `MediaMetadata` (downscaled safely).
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
    private val artworkVersionSeq = AtomicLong(0L)
    private var lastArtworkSignature: String? = null

    private val _activeSession = MutableStateFlow<MediaPlaybackSnapshot?>(null)
    val activeSession: StateFlow<MediaPlaybackSnapshot?> = _activeSession.asStateFlow()

    private val _activeArtwork = MutableStateFlow<Bitmap?>(null)
    val activeArtwork: StateFlow<Bitmap?> = _activeArtwork.asStateFlow()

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
        lastArtworkSignature = null
        _activeArtwork.value = null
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
        val controller = activeController
        val pkg = _activeSession.value?.packageName
        val sessionActivity = controller?.sessionActivity
        if (sessionActivity != null) {
            val hasVisibleActivity = NotificationIntelligenceRepository.isUsableActivity(activityContext)
            val balMode = NotificationIntelligenceRepository.selectBalMode(
                sdkInt = android.os.Build.VERSION.SDK_INT,
                hasVisibleActivity = hasVisibleActivity,
                hasOverlayPermission = OverlayPermissionHelper.canDrawOverlays(context)
            )
            val res = NotificationIntelligenceRepository.sendPendingIntentSafely(
                senderContext = activityContext?.takeIf { hasVisibleActivity } ?: context,
                intent = sessionActivity,
                balMode = balMode
            )
            if (res == OpenNotificationResult.Opened) return res
            // If sessionActivity was canceled/failed, fall through to package launch intent only if missing/canceled.
            if (res is OpenNotificationResult.LaunchFailed) return res
        }
        // Fallback only for media apps that do not expose sessionActivity (e.g., some sessions).
        val launchIntent = pkg?.let {
            context.packageManager.getLaunchIntentForPackage(it)
                ?.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_ACTIVITY_SINGLE_TOP)
        } ?: return OpenNotificationResult.MissingIntent
        return try {
            (activityContext?.takeIf { NotificationIntelligenceRepository.isUsableActivity(it) } ?: context)
                .startActivity(launchIntent)
            OpenNotificationResult.Opened
        } catch (t: Throwable) {
            OpenNotificationResult.LaunchFailed(t.javaClass.simpleName)
        }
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
            snapshotFrom(controller)?.let { Triple(controller, it.first, it.second) }
        }
        val bestSnapshot = MediaSessionSelector.selectBest(pairs.map { it.second })
        if (bestSnapshot == null) {
            activeController = null
            lastArtworkSignature = null
            _activeArtwork.value = null
            _activeSession.value = null
            eventRouter.dismiss(LIVE_MEDIA_EVENT_ID)
            return
        }
        val winner = pairs.firstOrNull { it.second == bestSnapshot } ?: return
        val controller = winner.first
        val rawArtwork = winner.third
        val scaledArtwork = rawArtwork?.let(::downscaleArtworkSafely)
        val signature = "${bestSnapshot.packageName}|${bestSnapshot.title}|${bestSnapshot.artist}|${rawArtwork?.generationId ?: 0}"
        val artworkVersion = if (signature != lastArtworkSignature) {
            lastArtworkSignature = signature
            artworkVersionSeq.incrementAndGet()
        } else {
            artworkVersionSeq.get()
        }
        val finalSnapshot = bestSnapshot.copy(
            hasArtwork = scaledArtwork != null,
            artworkVersion = artworkVersion
        )

        activeController = controller
        _activeArtwork.value = scaledArtwork
        _activeSession.value = finalSnapshot
        eventRouter.submit(
            PulseEvent.Media(
                id = LIVE_MEDIA_EVENT_ID,
                title = finalSnapshot.title.ifBlank { finalSnapshot.appName },
                subtitle = if (finalSnapshot.artist.isNotBlank()) finalSnapshot.artist else finalSnapshot.appName,
                artist = finalSnapshot.artist.ifBlank { finalSnapshot.appName },
                isPlaying = finalSnapshot.isPlaying,
                progressFraction = finalSnapshot.progressFraction,
                timestampMillis = finalSnapshot.lastUpdatedMillis,
                priority = if (finalSnapshot.isPlaying) EventPriority.NORMAL else EventPriority.LOW,
                source = PulseEventSource.SYSTEM_PUBLIC_API,
                packageName = finalSnapshot.packageName,
                appName = finalSnapshot.appName,
                canPlay = finalSnapshot.canPlay,
                canPause = finalSnapshot.canPause,
                canSkipNext = finalSnapshot.canSkipNext,
                canSkipPrevious = finalSnapshot.canSkipPrevious,
                hasSessionActivity = finalSnapshot.hasSessionActivity,
                hasArtwork = finalSnapshot.hasArtwork,
                artworkVersion = finalSnapshot.artworkVersion
            )
        )
    }

    private fun snapshotFrom(controller: MediaController): Pair<MediaPlaybackSnapshot, Bitmap?>? {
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

        val artwork = extractArtworkBitmap(metadata)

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
            hasArtwork = artwork != null,
            lastUpdatedMillis = playbackState.lastPositionUpdateTime.takeIf { it > 0L }
                ?: System.currentTimeMillis()
        ) to artwork
    }

    private fun extractArtworkBitmap(metadata: MediaMetadata?): Bitmap? {
        metadata ?: return null
        return metadata.getBitmap(MediaMetadata.METADATA_KEY_ART)
            ?: metadata.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
            ?: metadata.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON)
    }

    private fun downscaleArtworkSafely(source: Bitmap): Bitmap = runCatching {
        if (source.isRecycled) return@runCatching source
        val maxDim = max(source.width, source.height)
        if (maxDim <= MAX_ARTWORK_PX) return@runCatching source
        val scale = MAX_ARTWORK_PX.toFloat() / maxDim.toFloat()
        val targetW = (source.width * scale).roundToInt().coerceAtLeast(1)
        val targetH = (source.height * scale).roundToInt().coerceAtLeast(1)
        Bitmap.createScaledBitmap(source, targetW, targetH, true)
    }.getOrDefault(source)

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
        private const val MAX_ARTWORK_PX = 160
        const val LIVE_MEDIA_EVENT_ID = "media-live"
    }
}
