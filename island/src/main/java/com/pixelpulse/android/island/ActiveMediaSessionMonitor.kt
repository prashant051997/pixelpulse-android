package com.pixelpulse.android.island

import android.app.Activity
import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSession
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import com.pixelpulse.android.core.events.EventPriority
import com.pixelpulse.android.core.events.EventRouter
import com.pixelpulse.android.core.events.PulseEvent
import com.pixelpulse.android.core.events.PulseEventSource
import com.pixelpulse.android.core.island.ActiveMediaState
import com.pixelpulse.android.core.logging.PrivacyLogger
import com.pixelpulse.android.core.media.MediaActionFlags
import com.pixelpulse.android.core.media.MediaControlAction
import com.pixelpulse.android.core.media.MediaPlaybackSnapshot
import com.pixelpulse.android.core.media.MediaSessionDiagnostics
import com.pixelpulse.android.core.media.MediaSessionSelector
import com.pixelpulse.android.core.notifications.OpenNotificationResult
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.max
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * Public Android `MediaSessionManager` monitor (supports YouTube, YouTube Music, Spotify, etc.).
 *
 * Uses ONLY documented public APIs backed by the user's explicit Notification Access grant:
 * - Keyed by `MediaSession.Token` so refreshed `MediaController` wrappers replace stale ones.
 * - Tracks accurate `notificationAccessGranted` & `listenerConnected` states and clears stale
 *   `PERMISSION_DENIED` diagnostics immediately when permission or listener binding is restored.
 * - Evaluates live `PlaybackState.actions` right at click time — never simulates playback success.
 * - Exposes independent [activeMediaState] so incoming notifications NEVER pause, stop, or evict
 *   active media sessions or playback controls.
 */
class ActiveMediaSessionMonitor(
    private val context: Context,
    private val eventRouter: EventRouter
) {
    private data class TrackedSession(
        val controller: MediaController,
        val callback: MediaController.Callback
    )

    private val mediaSessionManager =
        context.getSystemService(Context.MEDIA_SESSION_SERVICE) as? MediaSessionManager
    private val mainHandler = Handler(Looper.getMainLooper())
    private val listenerComponent = ComponentName(context, PulseNotificationListenerService::class.java)

    private val trackedSessions = LinkedHashMap<MediaSession.Token, TrackedSession>()
    private var activeController: MediaController? = null
    private var started = false
    private val artworkVersionSeq = AtomicLong(0L)
    private var lastArtworkSignature: String? = null

    private val _activeSession = MutableStateFlow<MediaPlaybackSnapshot?>(null)
    val activeSession: StateFlow<MediaPlaybackSnapshot?> = _activeSession.asStateFlow()

    private val _activeMediaState = MutableStateFlow(ActiveMediaState())
    val activeMediaState: StateFlow<ActiveMediaState> = _activeMediaState.asStateFlow()

    private val _activeArtwork = MutableStateFlow<Bitmap?>(null)
    val activeArtwork: StateFlow<Bitmap?> = _activeArtwork.asStateFlow()

    private val _mediaDiagnostics = MutableStateFlow(MediaSessionDiagnostics())
    val mediaDiagnostics: StateFlow<MediaSessionDiagnostics> = _mediaDiagnostics.asStateFlow()

    private val sessionsChangedListener = MediaSessionManager.OnActiveSessionsChangedListener { controllers ->
        syncControllers(controllers.orEmpty())
    }

    fun startIfPermitted() {
        val listenerConnected = PulseNotificationListenerService.isListenerConnected()
        val hasAccess = NotificationAccessHelper.isGranted(context) || listenerConnected
        if (!hasAccess) {
            stop()
            _mediaDiagnostics.update {
                it.copy(
                    notificationAccessGranted = false,
                    listenerConnected = false,
                    controllerConnected = false,
                    lastDispatchResult = "PERMISSION_DENIED",
                    lastFailureReason = "NOTIFICATION_ACCESS_NOT_GRANTED"
                )
            }
            return
        }

        // Clear any stale PERMISSION_DENIED error immediately once permission/listener is active.
        _mediaDiagnostics.update { current ->
            val clearStalePermission = current.lastFailureReason == "NOTIFICATION_ACCESS_NOT_GRANTED" ||
                current.lastDispatchResult == "PERMISSION_DENIED"
            current.copy(
                notificationAccessGranted = true,
                listenerConnected = listenerConnected,
                lastDispatchResult = if (clearStalePermission) "READY" else current.lastDispatchResult,
                lastFailureReason = if (clearStalePermission) null else current.lastFailureReason
            )
        }

        val manager = mediaSessionManager ?: run {
            _mediaDiagnostics.update {
                it.copy(
                    controllerConnected = false,
                    lastFailureReason = "MEDIA_SESSION_SERVICE_UNAVAILABLE"
                )
            }
            return
        }
        if (started) {
            reconnectSessions(manager)
            return
        }
        runCatching {
            manager.addOnActiveSessionsChangedListener(sessionsChangedListener, listenerComponent, mainHandler)
            started = true
            syncControllers(manager.getActiveSessions(listenerComponent))
        }.onFailure { err ->
            PrivacyLogger.w(TAG, "Unable to attach MediaSession listener: ${err.javaClass.simpleName}")
            _mediaDiagnostics.update {
                it.copy(
                    notificationAccessGranted = hasAccess,
                    listenerConnected = listenerConnected,
                    controllerConnected = false,
                    lastDispatchResult = "ATTACH_FAILED",
                    lastFailureReason = "ATTACH_FAILED:${err.javaClass.simpleName}"
                )
            }
            stop()
        }
    }

    fun refreshDiagnostics() {
        val listenerConnected = PulseNotificationListenerService.isListenerConnected()
        val hasAccess = NotificationAccessHelper.isGranted(context) || listenerConnected
        if (hasAccess) {
            startIfPermitted()
        } else {
            _mediaDiagnostics.update {
                it.copy(
                    notificationAccessGranted = false,
                    listenerConnected = false,
                    controllerConnected = false,
                    lastDispatchResult = "PERMISSION_DENIED",
                    lastFailureReason = "NOTIFICATION_ACCESS_NOT_GRANTED"
                )
            }
        }
        publishBestSession()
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
        _activeMediaState.value = ActiveMediaState()
        _mediaDiagnostics.update {
            it.copy(
                selectedPackage = null,
                selectedAppName = null,
                notificationAccessGranted = NotificationAccessHelper.isGranted(context),
                listenerConnected = PulseNotificationListenerService.isListenerConnected(),
                controllerConnected = false,
                activeSessionCount = 0,
                playbackStateCode = 0,
                playbackStateLabel = "NONE",
                supportedActions = emptyList()
            )
        }
        eventRouter.dismiss(LIVE_MEDIA_EVENT_ID)
    }

    fun sendControl(action: MediaControlAction): Boolean {
        val listenerConnected = PulseNotificationListenerService.isListenerConnected()
        val hasAccess = NotificationAccessHelper.isGranted(context) || listenerConnected
        if (!hasAccess) {
            _mediaDiagnostics.update {
                it.copy(
                    notificationAccessGranted = false,
                    listenerConnected = false,
                    lastClickedAction = action.name,
                    lastDispatchResult = "PERMISSION_DENIED",
                    lastFailureReason = "NOTIFICATION_ACCESS_NOT_GRANTED",
                    timestampMillis = System.currentTimeMillis()
                )
            }
            return false
        }

        // Attempt a live reconnect if the cached controller was cleared or disconnected.
        if (activeController == null) {
            mediaSessionManager?.let(::reconnectSessions)
        }
        val controller = activeController
        if (controller == null) {
            recordControlAttempt(action, "FAILED", "NO_ACTIVE_CONTROLLER")
            return false
        }
        val liveState = controller.playbackState
        if (liveState == null) {
            recordControlAttempt(action, "FAILED", "PLAYBACK_STATE_NULL")
            return false
        }
        val stateCode = liveState.state
        val actionsBitmask = liveState.actions
        val liveAllowed = MediaActionFlags.isActionAllowedLive(actionsBitmask, stateCode, action)
        if (!liveAllowed) {
            val caps = MediaActionFlags.capabilitiesFrom(
                actionsBitmask,
                MediaActionFlags.isActivePlaybackState(stateCode)
            )
            _mediaDiagnostics.update {
                it.copy(
                    notificationAccessGranted = true,
                    listenerConnected = listenerConnected,
                    playbackStateCode = stateCode,
                    playbackStateLabel = MediaActionFlags.stateLabel(stateCode),
                    supportedActions = MediaActionFlags.supportedActionNames(caps),
                    lastClickedAction = action.name,
                    lastDispatchResult = "REJECTED_UNSUPPORTED",
                    lastFailureReason = "ACTION_${action.name}_NOT_ADVERTISED",
                    timestampMillis = System.currentTimeMillis()
                )
            }
            return false
        }

        val controls = controller.transportControls
        return try {
            when (action) {
                MediaControlAction.PLAY -> controls.play()
                MediaControlAction.PAUSE -> controls.pause()
                MediaControlAction.NEXT -> controls.skipToNext()
                MediaControlAction.PREVIOUS -> controls.skipToPrevious()
            }
            recordControlAttempt(action, "DISPATCHED", null)
            true
        } catch (t: Throwable) {
            PrivacyLogger.w(TAG, "Media control ${action.name} failed: ${t.javaClass.simpleName}")
            recordControlAttempt(action, "FAILED", t.javaClass.simpleName)
            false
        }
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
            if (res is OpenNotificationResult.LaunchFailed) return res
        }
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

    private fun reconnectSessions(manager: MediaSessionManager) {
        runCatching { manager.getActiveSessions(listenerComponent) }
            .onSuccess { syncControllers(it) }
            .onFailure { err ->
                PrivacyLogger.w(TAG, "MediaSession reconnect failed: ${err.javaClass.simpleName}")
                _mediaDiagnostics.update {
                    it.copy(lastFailureReason = "RECONNECT_FAILED:${err.javaClass.simpleName}")
                }
            }
    }

    private fun syncControllers(controllers: List<MediaController>) {
        val incomingTokens = controllers.map { it.sessionToken }.toSet()
        val staleTokens = trackedSessions.keys.filter { it !in incomingTokens }
        staleTokens.forEach { token ->
            trackedSessions.remove(token)?.let { entry ->
                runCatching { entry.controller.unregisterCallback(entry.callback) }
            }
        }
        controllers.forEach { controller ->
            val token = controller.sessionToken
            val existing = trackedSessions[token]
            if (existing != null && existing.controller === controller) {
                return@forEach
            }
            if (existing != null) {
                runCatching { existing.controller.unregisterCallback(existing.callback) }
                trackedSessions.remove(token)
            }
            val callback = object : MediaController.Callback() {
                override fun onPlaybackStateChanged(state: PlaybackState?) {
                    publishBestSession()
                }

                override fun onMetadataChanged(metadata: MediaMetadata?) {
                    publishBestSession()
                }

                override fun onSessionDestroyed() {
                    trackedSessions.remove(token)?.let { removed ->
                        runCatching { removed.controller.unregisterCallback(removed.callback) }
                    }
                    publishBestSession()
                    if (NotificationAccessHelper.isGranted(context) || PulseNotificationListenerService.isListenerConnected()) {
                        mediaSessionManager?.let(::reconnectSessions)
                    }
                }
            }
            runCatching {
                controller.registerCallback(callback, mainHandler)
                trackedSessions[token] = TrackedSession(controller, callback)
            }.onFailure { err ->
                PrivacyLogger.w(TAG, "Unable to register MediaController callback: ${err.javaClass.simpleName}")
            }
        }
        publishBestSession()
    }

    private fun publishBestSession() {
        val listenerConnected = PulseNotificationListenerService.isListenerConnected()
        val hasAccess = NotificationAccessHelper.isGranted(context) || listenerConnected
        val entries = trackedSessions.values.mapNotNull { tracked ->
            snapshotFrom(tracked.controller)?.let { Triple(tracked.controller, it.first, it.second) }
        }
        val bestIndex = MediaSessionSelector.selectBestIndex(entries.map { it.second })
        if (bestIndex == null) {
            activeController = null
            lastArtworkSignature = null
            _activeArtwork.value = null
            _activeSession.value = null
            _activeMediaState.value = ActiveMediaState()
            _mediaDiagnostics.update {
                it.copy(
                    selectedPackage = null,
                    selectedAppName = null,
                    notificationAccessGranted = hasAccess,
                    listenerConnected = listenerConnected,
                    controllerConnected = false,
                    activeSessionCount = trackedSessions.size,
                    playbackStateCode = 0,
                    playbackStateLabel = "NONE",
                    supportedActions = emptyList(),
                    timestampMillis = System.currentTimeMillis()
                )
            }
            eventRouter.dismiss(LIVE_MEDIA_EVENT_ID)
            return
        }
        val (controller, bestSnapshot, rawArtwork) = entries[bestIndex]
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

        val liveState = controller.playbackState
        val stateCode = liveState?.state ?: 0
        val caps = MediaActionFlags.capabilitiesFrom(
            liveState?.actions ?: 0L,
            MediaActionFlags.isActivePlaybackState(stateCode)
        )

        activeController = controller
        _activeArtwork.value = scaledArtwork
        _activeSession.value = finalSnapshot
        _activeMediaState.value = ActiveMediaState(snapshot = finalSnapshot)
        _mediaDiagnostics.update { current ->
            // Clear stale PERMISSION_DENIED error once an active controller is connected and playing.
            val clearStalePermission = current.lastFailureReason == "NOTIFICATION_ACCESS_NOT_GRANTED" ||
                current.lastDispatchResult == "PERMISSION_DENIED"
            current.copy(
                selectedPackage = finalSnapshot.packageName,
                selectedAppName = finalSnapshot.appName,
                notificationAccessGranted = hasAccess,
                listenerConnected = listenerConnected,
                controllerConnected = true,
                activeSessionCount = trackedSessions.size,
                playbackStateCode = stateCode,
                playbackStateLabel = MediaActionFlags.stateLabel(stateCode),
                supportedActions = MediaActionFlags.supportedActionNames(caps),
                lastDispatchResult = if (clearStalePermission) "READY" else current.lastDispatchResult,
                lastFailureReason = if (clearStalePermission) null else current.lastFailureReason,
                timestampMillis = System.currentTimeMillis()
            )
        }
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

    private fun recordControlAttempt(
        action: MediaControlAction,
        result: String,
        failureReason: String?
    ) {
        val controller = activeController
        val liveState = controller?.playbackState
        val stateCode = liveState?.state ?: 0
        val caps = MediaActionFlags.capabilitiesFrom(
            liveState?.actions ?: 0L,
            MediaActionFlags.isActivePlaybackState(stateCode)
        )
        _mediaDiagnostics.update {
            it.copy(
                selectedPackage = _activeSession.value?.packageName ?: it.selectedPackage,
                selectedAppName = _activeSession.value?.appName ?: it.selectedAppName,
                notificationAccessGranted = NotificationAccessHelper.isGranted(context),
                listenerConnected = PulseNotificationListenerService.isListenerConnected(),
                controllerConnected = controller != null,
                playbackStateCode = stateCode,
                playbackStateLabel = MediaActionFlags.stateLabel(stateCode),
                supportedActions = MediaActionFlags.supportedActionNames(caps),
                lastClickedAction = action.name,
                lastDispatchResult = result,
                lastFailureReason = failureReason,
                timestampMillis = System.currentTimeMillis()
            )
        }
        PrivacyLogger.d(
            TAG,
            "media_control action=${action.name} pkg=${_activeSession.value?.packageName ?: "none"} result=$result err=${failureReason ?: "none"}"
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
        val isPlaying = MediaActionFlags.isActivePlaybackState(stateCode)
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
        trackedSessions.values.forEach { entry ->
            runCatching { entry.controller.unregisterCallback(entry.callback) }
        }
        trackedSessions.clear()
    }

    companion object {
        private const val TAG = "ActiveMediaMonitor"
        private const val MAX_ARTWORK_PX = 160
        const val LIVE_MEDIA_EVENT_ID = "media-live"
    }
}
