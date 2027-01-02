package com.pixelpulse.android.core.island

import com.pixelpulse.android.core.media.MediaPlaybackSnapshot
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Independent state for active media playback (YouTube, YouTube Music, Spotify, etc.).
 * Never overwritten or interrupted by transient notifications.
 */
data class ActiveMediaState(
    val snapshot: MediaPlaybackSnapshot? = null
) {
    val isActive: Boolean get() = snapshot != null
    val packageName: String? get() = snapshot?.packageName
    val appName: String? get() = snapshot?.appName
}

/**
 * Minimal, privacy-safe entry representing an incoming notification icon shown temporarily
 * on the right side of the camera cutout. Contains ZERO message text or sender names.
 */
data class TransientNotificationItem(
    val packageName: String,
    val appName: String,
    val conversationKey: String,
    val token: Long,
    val shownAtMillis: Long,
    val expiresAtMillis: Long
)

/**
 * Independent state for the transient 5-second notification icon on the right side of the camera.
 */
data class TransientNotificationState(
    val current: TransientNotificationItem? = null,
    val queue: List<TransientNotificationItem> = emptyList()
) {
    val isVisible: Boolean get() = current != null
}

/**
 * Independent expansion state for the floating island.
 */
data class IslandExpansionState(
    val isExpanded: Boolean = false
)

/**
 * Resolved left/right compact cutout icon slots ensuring simultaneous media + notification
 * display without interrupting playback or covering the camera cutout.
 *
 * Priority:
 * - LEFT: active media artwork/app icon while media is active.
 * - CENTER: camera cutout (always unobstructed).
 * - RIGHT:
 *   1. Transient notification app icon (5 seconds)
 *   2. Active media app icon (restored automatically after expiry)
 *   3. None (idle circular ring when neither media nor notification is active)
 */
data class IslandCompactSlots(
    val leftMediaPackage: String?,
    val rightIconPackage: String?,
    val rightIconAppName: String?,
    val rightIsNotification: Boolean,
    val hasMediaPair: Boolean
) {
    val isIdle: Boolean get() = leftMediaPackage == null && rightIconPackage == null

    companion object {
        fun resolve(
            media: ActiveMediaState,
            notification: TransientNotificationState
        ): IslandCompactSlots {
            val activeMedia = media.snapshot
            val activeNotif = notification.current
            return when {
                activeMedia != null && activeNotif != null -> IslandCompactSlots(
                    leftMediaPackage = activeMedia.packageName,
                    rightIconPackage = activeNotif.packageName,
                    rightIconAppName = activeNotif.appName,
                    rightIsNotification = true,
                    hasMediaPair = true
                )

                activeMedia != null -> IslandCompactSlots(
                    leftMediaPackage = activeMedia.packageName,
                    rightIconPackage = activeMedia.packageName,
                    rightIconAppName = activeMedia.appName,
                    rightIsNotification = false,
                    hasMediaPair = true
                )

                activeNotif != null -> IslandCompactSlots(
                    leftMediaPackage = null,
                    rightIconPackage = activeNotif.packageName,
                    rightIconAppName = activeNotif.appName,
                    rightIsNotification = true,
                    hasMediaPair = false
                )

                else -> IslandCompactSlots(
                    leftMediaPackage = null,
                    rightIconPackage = null,
                    rightIconAppName = null,
                    rightIsNotification = false,
                    hasMediaPair = false
                )
            }
        }
    }
}

/**
 * Lifecycle-safe coroutine controller managing the exact 5-second transient notification icon
 * lifecycle, safe queueing, burst coalescing, and token-guarded expiry timers.
 *
 * Older timers can NEVER dismiss a newer notification icon.
 */
class TransientNotificationController(
    private val scope: CoroutineScope,
    private val displayDurationMs: Long = NOTIFICATION_DISPLAY_DURATION_MS,
    private val nowMillis: () -> Long = { System.currentTimeMillis() }
) {
    private val lock = Any()
    private val tokenSeq = AtomicLong(0L)
    private var expiryJob: Job? = null

    private val _state = MutableStateFlow(TransientNotificationState())
    val state: StateFlow<TransientNotificationState> = _state.asStateFlow()

    /**
     * Shows a notification icon immediately for [displayDurationMs].
     * If another notification arrives while one is visible, the newest notification takes
     * immediate priority with a fresh 5-second timer and the previous expiry job is cancelled.
     */
    fun onNotificationArrived(
        packageName: String,
        appName: String,
        conversationKey: String
    ) {
        if (packageName.isBlank()) return
        val now = nowMillis()
        val token = tokenSeq.incrementAndGet()
        val newItem = TransientNotificationItem(
            packageName = packageName,
            appName = appName.ifBlank { packageName },
            conversationKey = conversationKey,
            token = token,
            shownAtMillis = now,
            expiresAtMillis = now + displayDurationMs
        )

        synchronized(lock) {
            expiryJob?.cancel()
            val prev = _state.value
            // Queue the displaced notification only if it came from a different package, bounded safely.
            val displacedQueue = buildList {
                val cur = prev.current
                if (cur != null && cur.packageName != packageName) {
                    add(cur)
                }
                prev.queue.forEach { queued ->
                    if (queued.packageName != packageName && none { it.packageName == queued.packageName }) {
                        add(queued)
                    }
                }
            }.take(MAX_QUEUED_NOTIFICATIONS)

            _state.value = TransientNotificationState(
                current = newItem,
                queue = displacedQueue
            )
            scheduleExpiryLocked(token)
        }
    }

    /**
     * Removes a specific notification conversation (e.g., when dismissed by user or system).
     * Never affects active media playback.
     */
    fun removeByConversationKey(conversationKey: String) {
        synchronized(lock) {
            val prev = _state.value
            val filteredQueue = prev.queue.filterNot { it.conversationKey == conversationKey }
            if (prev.current?.conversationKey == conversationKey) {
                expiryJob?.cancel()
                val next = filteredQueue.firstOrNull()
                if (next != null) {
                    val now = nowMillis()
                    val promotedToken = tokenSeq.incrementAndGet()
                    val promoted = next.copy(
                        token = promotedToken,
                        shownAtMillis = now,
                        expiresAtMillis = now + displayDurationMs
                    )
                    _state.value = TransientNotificationState(
                        current = promoted,
                        queue = filteredQueue.drop(1)
                    )
                    scheduleExpiryLocked(promotedToken)
                } else {
                    _state.value = TransientNotificationState()
                }
            } else {
                _state.value = prev.copy(queue = filteredQueue)
            }
        }
    }

    fun clearAll() {
        synchronized(lock) {
            expiryJob?.cancel()
            expiryJob = null
            _state.value = TransientNotificationState()
        }
    }

    private fun scheduleExpiryLocked(expectedToken: Long) {
        expiryJob = scope.launch {
            delay(displayDurationMs)
            synchronized(lock) {
                val cur = _state.value.current ?: return@synchronized
                // Guard against an older timer firing right as a newer notification arrived.
                if (cur.token != expectedToken) return@synchronized
                _state.value = TransientNotificationState(current = null, queue = emptyList())
                expiryJob = null
            }
        }
    }

    companion object {
        const val NOTIFICATION_DISPLAY_DURATION_MS = 5_000L
        const val MAX_QUEUED_NOTIFICATIONS = 5
    }
}
