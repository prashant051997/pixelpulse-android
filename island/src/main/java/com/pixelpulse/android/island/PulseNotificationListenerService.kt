package com.pixelpulse.android.island

import android.app.Notification
import android.app.NotificationManager
import android.os.Build
import android.os.Bundle
import android.os.Parcelable
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.pixelpulse.android.core.notifications.CapturedNotification
import com.pixelpulse.android.core.notifications.normalizeLanguageTag
import java.lang.ref.WeakReference
import java.util.Locale

/**
 * Optional, user-permitted [NotificationListenerService].
 *
 * Privacy invariants:
 * - Processes notifications strictly on-device and never uploads or logs notification text.
 * - Respects [Notification.VISIBILITY_SECRET] by redacting message content while keeping the
 *   safe `contentIntent` so the user can open the originating app directly.
 * - Only calls [cancelNotification] when the user explicitly taps Dismiss.
 * - Exposes a clean static binding hook registered by `PixelPulseApplication` / Hilt DI.
 */
class PulseNotificationListenerService : NotificationListenerService() {

    override fun onListenerConnected() {
        super.onListenerConnected()
        activeServiceRef = WeakReference(this)
        listenerBridge?.setListenerConnected(true)
        mediaMonitorBridge?.startIfPermitted()
    }

    override fun onListenerDisconnected() {
        if (activeServiceRef?.get() === this) {
            activeServiceRef = null
        }
        listenerBridge?.setListenerConnected(false)
        mediaMonitorBridge?.stop()
        super.onListenerDisconnected()
    }

    override fun onDestroy() {
        if (activeServiceRef?.get() === this) {
            activeServiceRef = null
        }
        mediaMonitorBridge?.stop()
        super.onDestroy()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        val bridge = listenerBridge ?: return
        val notification = sbn?.notification ?: return
        if (sbn.packageName == packageName) return

        val extras = notification.extras ?: Bundle.EMPTY
        val appName = resolveAppLabel(sbn.packageName)
        val isGroupSummary = (notification.flags and Notification.FLAG_GROUP_SUMMARY) != 0
        val isOngoing = sbn.isOngoing || (notification.flags and Notification.FLAG_ONGOING_EVENT) != 0
        val isSensitiveRedacted = notification.visibility == Notification.VISIBILITY_SECRET
        val isSilent = isNotificationSilent(sbn)
        val conversationTitle = extras.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE)?.toString()
        val conversationId = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            sbn.notification.shortcutId ?: sbn.groupKey ?: sbn.key
        } else {
            sbn.groupKey ?: sbn.key
        }
        val languageTag = normalizeLanguageTag(
            rawTag = null,
            fallbackLocaleTag = Locale.getDefault().toLanguageTag()
        )

        val extractedTurns = if (isSensitiveRedacted) emptyList() else extractMessagingTurns(extras)
        if (extractedTurns.isNotEmpty()) {
            extractedTurns.forEachIndexed { index, (sender, text, timestamp) ->
                bridge.onNotificationPosted(
                    CapturedNotification(
                        notificationKey = "${sbn.key}#$index",
                        packageName = sbn.packageName,
                        appName = appName,
                        conversationId = conversationId,
                        conversationTitle = conversationTitle,
                        sender = sender.ifBlank { appName },
                        text = text,
                        timestampMillis = timestamp.takeIf { it > 0L } ?: sbn.postTime,
                        isOngoing = isOngoing,
                        isGroupSummary = isGroupSummary,
                        isSilent = isSilent,
                        isSensitiveRedacted = false,
                        hasOriginalAction = notification.contentIntent != null,
                        languageTag = languageTag
                    ),
                    contentIntent = notification.contentIntent
                )
            }
            return
        }

        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val text = if (isSensitiveRedacted) {
            ""
        } else {
            extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()
                ?: extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
        }

        bridge.onNotificationPosted(
            CapturedNotification(
                notificationKey = sbn.key,
                packageName = sbn.packageName,
                appName = appName,
                conversationId = conversationId,
                conversationTitle = conversationTitle,
                sender = title.ifBlank { appName },
                text = text,
                timestampMillis = sbn.postTime,
                isOngoing = isOngoing,
                isGroupSummary = isGroupSummary,
                isSilent = isSilent,
                isSensitiveRedacted = isSensitiveRedacted,
                hasOriginalAction = notification.contentIntent != null,
                languageTag = languageTag
            ),
            contentIntent = notification.contentIntent
        )
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        val bridge = listenerBridge ?: return
        val key = sbn?.key ?: return
        bridge.onNotificationRemoved(key)
    }

    private fun resolveAppLabel(pkg: String): String = runCatching {
        val info = packageManager.getApplicationInfo(pkg, 0)
        packageManager.getApplicationLabel(info).toString()
    }.getOrDefault(pkg)

    private fun isNotificationSilent(sbn: StatusBarNotification): Boolean =
        runCatching {
            val ranking = Ranking()
            if (currentRanking?.getRanking(sbn.key, ranking) == true) {
                ranking.importance <= NotificationManager.IMPORTANCE_LOW
            } else {
                false
            }
        }.getOrDefault(false)

    private fun extractMessagingTurns(extras: Bundle): List<Triple<String, String, Long>> {
        @Suppress("DEPRECATION")
        val rawMessages: Array<Parcelable>? = extras.getParcelableArray(Notification.EXTRA_MESSAGES)
        if (rawMessages.isNullOrEmpty()) return emptyList()
        return rawMessages.mapNotNull { item ->
            val bundle = item as? Bundle ?: return@mapNotNull null
            val text = bundle.getCharSequence("text")?.toString()?.trim().orEmpty()
            if (text.isEmpty()) return@mapNotNull null
            val sender = bundle.getCharSequence("sender")?.toString()?.trim().orEmpty()
            val time = bundle.getLong("time", 0L)
            Triple(sender, text, time)
        }
    }

    companion object {
        @Volatile
        private var listenerBridge: NotificationIntelligenceRepository? = null

        @Volatile
        private var mediaMonitorBridge: ActiveMediaSessionMonitor? = null

        @Volatile
        private var activeServiceRef: WeakReference<PulseNotificationListenerService>? = null

        fun bind(repository: NotificationIntelligenceRepository) {
            listenerBridge = repository
        }

        fun bindMediaMonitor(monitor: ActiveMediaSessionMonitor) {
            mediaMonitorBridge = monitor
        }

        fun isListenerConnected(): Boolean = activeServiceRef?.get() != null

        /**
         * Dismisses a notification via the official [NotificationListenerService.cancelNotification]
         * API when the listener is connected. Never logs notification content.
         */
        fun cancelSystemNotification(rawKey: String): Boolean {
            if (rawKey.isBlank()) return false
            val service = activeServiceRef?.get() ?: return false
            return runCatching {
                service.cancelNotification(rawKey)
                true
            }.getOrDefault(false)
        }
    }
}
