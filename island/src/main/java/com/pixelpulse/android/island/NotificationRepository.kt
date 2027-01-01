package com.pixelpulse.android.island

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat
import com.pixelpulse.android.core.events.EventPriority
import com.pixelpulse.android.core.events.EventRouter
import com.pixelpulse.android.core.events.PulseEvent
import com.pixelpulse.android.core.events.PulseEventSource
import com.pixelpulse.android.core.notifications.CapturedNotification
import com.pixelpulse.android.core.notifications.NotificationConversationGroup
import com.pixelpulse.android.core.notifications.NotificationGrouper
import com.pixelpulse.android.core.notifications.NotificationPrivacyPreferences
import com.pixelpulse.android.intelligence.ConversationTurn
import com.pixelpulse.android.intelligence.NanoCapabilityState
import com.pixelpulse.android.intelligence.NotificationSummaryRequest
import com.pixelpulse.android.intelligence.NotificationSummaryResult
import com.pixelpulse.android.intelligence.OnDeviceSummarizationEngine
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Helper for checking Android Notification Listener access and launching the official settings page.
 */
object NotificationAccessHelper {
    fun isGranted(context: Context): Boolean =
        NotificationManagerCompat.getEnabledListenerPackages(context).contains(context.packageName)

    fun buildSettingsIntent(): Intent =
        Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
}

/**
 * Central in-memory coordinator for notification grouping, on-device Gemini Nano summarization,
 * privacy enforcement, and routing compact summaries into [EventRouter].
 *
 * Zero network calls, zero private text logging, and original system notifications are never cancelled.
 */
class NotificationIntelligenceRepository(
    private val context: Context,
    private val eventRouter: EventRouter,
    private val summarizationEngine: OnDeviceSummarizationEngine,
    private val preferencesStore: NotificationPreferencesStore
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val grouper = NotificationGrouper()
    private val pendingIntents = ConcurrentHashMap<String, PendingIntent>()
    private val activeSummaryJobs = ConcurrentHashMap<String, Job>()

    private val _groups = MutableStateFlow<List<NotificationConversationGroup>>(emptyList())
    val groups: StateFlow<List<NotificationConversationGroup>> = _groups.asStateFlow()

    private val _preferences = MutableStateFlow(NotificationPrivacyPreferences())
    val preferences: StateFlow<NotificationPrivacyPreferences> = _preferences.asStateFlow()

    private val _listenerConnected = MutableStateFlow(false)
    val listenerConnected: StateFlow<Boolean> = _listenerConnected.asStateFlow()

    init {
        scope.launch {
            preferencesStore.preferences.collect { prefs ->
                _preferences.value = prefs
                if (!prefs.enabled) {
                    cancelAllSummaries()
                    grouper.clearAll()
                    pendingIntents.clear()
                    _groups.value = emptyList()
                } else {
                    val purged = grouper.purgeExcludedPackages(prefs.excludedPackages)
                    _groups.value = purged
                }
            }
        }
    }

    fun setListenerConnected(connected: Boolean) {
        _listenerConnected.value = connected
        if (!connected) {
            cancelAllSummaries()
        }
    }

    fun onNotificationPosted(
        notification: CapturedNotification,
        contentIntent: PendingIntent?
    ) {
        val prefs = _preferences.value
        if (!NotificationAccessHelper.isGranted(context) || !prefs.enabled) return

        val group = grouper.onNotificationPosted(notification, prefs) ?: return
        if (contentIntent != null) {
            pendingIntents[group.conversationKey] = contentIntent
        }
        _groups.value = grouper.snapshot()
        publishGroupToIsland(group)

        if (prefs.summarizationEnabled && !group.hasRedactedContent && group.messages.isNotEmpty()) {
            scheduleOnDeviceSummary(group)
        }
    }

    fun onNotificationRemoved(notificationKey: String) {
        val previousKeys = _groups.value.map { it.conversationKey }.toSet()
        val updated = grouper.onNotificationRemoved(notificationKey)
        _groups.value = updated
        val remainingKeys = updated.map { it.conversationKey }.toSet()
        val removedKeys = previousKeys - remainingKeys
        removedKeys.forEach { key ->
            pendingIntents.remove(key)
            activeSummaryJobs.remove(key)?.cancel()
            eventRouter.dismiss("ntf-$key")
        }
    }

    fun openOriginalNotification(conversationKey: String): Boolean {
        val intent = pendingIntents[conversationKey] ?: return false
        return runCatching {
            intent.send()
            true
        }.getOrDefault(false)
    }

    fun dismissGroupLocally(conversationKey: String) {
        val group = _groups.value.firstOrNull { it.conversationKey == conversationKey } ?: return
        activeSummaryJobs.remove(conversationKey)?.cancel()
        group.messages.forEach { msg -> grouper.onNotificationRemoved(msg.notificationKey) }
        pendingIntents.remove(conversationKey)
        _groups.value = grouper.snapshot()
        eventRouter.dismiss("ntf-$conversationKey")
    }

    fun updatePreferences(transform: (NotificationPrivacyPreferences) -> NotificationPrivacyPreferences) {
        scope.launch {
            preferencesStore.update(transform)
        }
    }

    fun requestSummaryForGroup(conversationKey: String) {
        val group = _groups.value.firstOrNull { it.conversationKey == conversationKey } ?: return
        if (group.hasRedactedContent || !_preferences.value.summarizationEnabled) return
        scheduleOnDeviceSummary(group)
    }

    private fun scheduleOnDeviceSummary(group: NotificationConversationGroup) {
        activeSummaryJobs.remove(group.conversationKey)?.cancel()
        val job = scope.launch {
            val request = NotificationSummaryRequest(
                conversationKey = group.conversationKey,
                appName = group.appName,
                turns = group.messages.map {
                    ConversationTurn(
                        sender = it.sender,
                        message = it.text,
                        timestampMillis = it.timestampMillis
                    )
                },
                languageTag = group.latestLanguageTag,
                maxBullets = if (group.messages.size >= 3) 2 else 1
            )
            when (val result = summarizationEngine.summarize(request)) {
                is NotificationSummaryResult.Success -> {
                    val updated = grouper.applySummary(
                        conversationKey = group.conversationKey,
                        summaryText = result.summaryText,
                        isAiGenerated = true,
                        statusNote = "AI summary • On-device",
                        truncated = result.truncated
                    )
                    if (updated != null) {
                        _groups.value = grouper.snapshot()
                        publishGroupToIsland(updated)
                    }
                }

                is NotificationSummaryResult.UnsupportedLanguage -> {
                    grouper.applySummary(
                        conversationKey = group.conversationKey,
                        summaryText = null,
                        isAiGenerated = false,
                        statusNote = "Language '${result.languageTag}' isn't supported yet for summaries."
                    )
                    _groups.value = grouper.snapshot()
                }

                is NotificationSummaryResult.Unavailable -> {
                    val note = when (result.capability.state) {
                        NanoCapabilityState.DOWNLOAD_REQUIRED -> "Download the on-device model to summarize."
                        NanoCapabilityState.DOWNLOADING -> "Downloading on-device model…"
                        NanoCapabilityState.UNSUPPORTED -> "On-device summaries unavailable on this phone."
                        else -> "On-device AI temporarily unavailable."
                    }
                    grouper.applySummary(
                        conversationKey = group.conversationKey,
                        summaryText = null,
                        isAiGenerated = false,
                        statusNote = note
                    )
                    _groups.value = grouper.snapshot()
                }

                is NotificationSummaryResult.InputTooLong -> {
                    grouper.applySummary(
                        conversationKey = group.conversationKey,
                        summaryText = null,
                        isAiGenerated = false,
                        statusNote = "Conversation is too long to summarize at once."
                    )
                    _groups.value = grouper.snapshot()
                }

                is NotificationSummaryResult.Error -> {
                    grouper.applySummary(
                        conversationKey = group.conversationKey,
                        summaryText = null,
                        isAiGenerated = false,
                        statusNote = result.reason
                    )
                    _groups.value = grouper.snapshot()
                }

                is NotificationSummaryResult.EmptyInput -> Unit
            }
        }
        activeSummaryJobs[group.conversationKey] = job
    }

    private fun publishGroupToIsland(group: NotificationConversationGroup) {
        val subtitle = when {
            group.hasRedactedContent -> "Hidden for privacy"
            group.aiSummary != null -> group.aiSummary!!
            group.messageCount > 1 -> "${group.messageCount} messages"
            else -> group.messages.lastOrNull()?.text.orEmpty()
        }
        eventRouter.submit(
            PulseEvent.Notification(
                id = "ntf-${group.conversationKey}",
                appName = group.appName,
                title = group.title,
                subtitle = subtitle,
                previewRedacted = group.hasRedactedContent,
                timestampMillis = group.lastTimestampMillis,
                priority = if (group.importance.isPotentiallyImportant) EventPriority.URGENT else EventPriority.HIGH,
                source = PulseEventSource.SYSTEM_PUBLIC_API,
                packageName = group.packageName,
                conversationKey = group.conversationKey,
                messageCount = group.messageCount,
                isAiSummary = group.isSummaryAiGenerated,
                summaryStatusNote = group.summaryStatusNote,
                importanceHint = group.importance.reason,
                hasOriginalAction = group.hasOriginalAction
            )
        )
    }

    private fun cancelAllSummaries() {
        activeSummaryJobs.values.forEach { it.cancel() }
        activeSummaryJobs.clear()
    }
}
