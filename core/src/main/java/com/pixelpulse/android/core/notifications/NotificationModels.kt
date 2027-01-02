package com.pixelpulse.android.core.notifications

import java.util.Locale

data class NotificationPrivacyPreferences(
    val enabled: Boolean = false,
    val summarizationEnabled: Boolean = true,
    val excludedPackages: Set<String> = emptySet(),
    val hideSilentNotifications: Boolean = true,
    val maxHistoryPerGroup: Int = DEFAULT_MAX_HISTORY_PER_GROUP
) {
    companion object {
        const val MIN_HISTORY_PER_GROUP = 4
        const val MAX_HISTORY_PER_GROUP = 30
        const val DEFAULT_MAX_HISTORY_PER_GROUP = 12
    }
}

data class CapturedNotification(
    val notificationKey: String,
    val packageName: String,
    val appName: String,
    val conversationId: String,
    val conversationTitle: String?,
    val sender: String,
    val text: String,
    val timestampMillis: Long,
    val isOngoing: Boolean = false,
    val isGroupSummary: Boolean = false,
    val isSilent: Boolean = false,
    val isSensitiveRedacted: Boolean = false,
    val hasOriginalAction: Boolean = false,
    val languageTag: String? = null
) {
    val conversationKey: String
        get() = "$packageName::${conversationId.ifBlank { conversationTitle.orEmpty().ifBlank { sender } }}"
}

enum class ImportanceSource(val label: String) {
    NONE("Standard"),
    DETERMINISTIC_RULE("Rule-based time-sensitive hint"),
    ON_DEVICE_AI_HINT("Possible priority hint (AI — verify original)")
}

data class ImportanceAssessment(
    val isPotentiallyImportant: Boolean,
    val reason: String?,
    val source: ImportanceSource
)

data class NotificationSuggestedAction(
    val actionId: String,
    val label: String,
    val requiresApproval: Boolean = true
)

sealed interface OpenNotificationResult {
    data object Opened : OpenNotificationResult
    data object MissingIntent : OpenNotificationResult
    data object CanceledIntent : OpenNotificationResult
    data class LaunchFailed(val reason: String) : OpenNotificationResult
}

data class DismissNotificationResult(
    val removedLocally: Boolean,
    val cancelledSystemCount: Int,
    val attemptedSystemCount: Int
) {
    val cancelledInSystem: Boolean
        get() = attemptedSystemCount > 0 && cancelledSystemCount > 0
}

enum class NotificationOpenSource(val label: String) {
    FEATURES_CARD("Features card"),
    FEATURES_OPEN_BUTTON("Features Open button"),
    HOME_EXPANDED_ISLAND("Home expanded island"),
    OVERLAY_EXPANDED_TAP("Overlay expanded tap"),
    OVERLAY_LONG_PRESS("Overlay long press"),
    OTHER("Other")
}

enum class PendingIntentBalMode(val label: String) {
    ALLOW_IF_VISIBLE("MODE_BACKGROUND_ACTIVITY_START_ALLOW_IF_VISIBLE (API 36+)"),
    ALLOW_ALWAYS("MODE_BACKGROUND_ACTIVITY_START_ALLOW_ALWAYS (API 36+ overlay)"),
    ALLOWED_LEGACY("MODE_BACKGROUND_ACTIVITY_START_ALLOWED (API 34-35)"),
    NONE_PRE_API_34("None (API < 34)")
}

/**
 * Privacy-safe diagnostics for notification PendingIntent launches.
 * Never stores title, sender, message body, or conversation contents.
 */
data class NotificationLaunchDiagnostics(
    val packageName: String,
    val contentIntentCaptured: Boolean,
    val creatorPackage: String?,
    val isActivityIntent: Boolean?,
    val invocationSource: NotificationOpenSource,
    val contextKind: String,
    val balMode: PendingIntentBalMode,
    val outcome: String,
    val exceptionClass: String? = null,
    val androidBlockedStatus: String,
    val timestampMillis: Long = System.currentTimeMillis()
) {
    fun formatPlainText(): String = buildString {
        appendLine("PixelPulse Last Notification Launch Diagnostics")
        appendLine("===============================================")
        appendLine("- Notification package: $packageName")
        appendLine("- contentIntent captured: $contentIntentCaptured")
        appendLine("- PendingIntent creator package: ${creatorPackage ?: "unavailable"}")
        appendLine("- Is activity PendingIntent: ${isActivityIntent?.toString() ?: "unknown (API < 31)"}")
        appendLine("- Invoked from: ${invocationSource.label}")
        appendLine("- Sender context: $contextKind")
        appendLine("- BAL mode: ${balMode.label}")
        appendLine("- Send outcome: $outcome")
        appendLine("- Exception class: ${exceptionClass ?: "none"}")
        appendLine("- Launch block status: $androidBlockedStatus")
    }.trimEnd()
}

data class NotificationConversationGroup(
    val conversationKey: String,
    val packageName: String,
    val appName: String,
    val title: String,
    val messages: List<CapturedNotification>,
    val lastTimestampMillis: Long,
    val importance: ImportanceAssessment,
    val aiSummary: String? = null,
    val isSummaryAiGenerated: Boolean = false,
    val summaryStatusNote: String? = null,
    val summaryTruncated: Boolean = false,
    val suggestedActions: List<NotificationSuggestedAction> = emptyList(),
    val hasOriginalAction: Boolean = false
) {
    val messageCount: Int get() = messages.size
    val latestNotificationKey: String? get() = messages.lastOrNull()?.notificationKey
    val latestLanguageTag: String? get() = messages.lastOrNull()?.languageTag
    val hasRedactedContent: Boolean get() = messages.any { it.isSensitiveRedacted }
}

/**
 * Deterministic, zero-cloud local heuristic for potentially time-sensitive notifications.
 * Never claims an AI inference is a confirmed fact.
 */
object NotificationImportanceDetector {
    private val timeSensitiveRegex = Regex(
        """(?i)\b(urgent|asap|right now|deadline|delayed|arriving|boarding|gate|flight|meeting in|rescheduled|cancelled|emergency|otp|verification code|expires? in)\b"""
    )

    fun assess(messages: List<CapturedNotification>): ImportanceAssessment {
        val hit = messages.lastOrNull { msg ->
            !msg.isSensitiveRedacted && timeSensitiveRegex.containsMatchIn(msg.text)
        }
        return if (hit != null) {
            ImportanceAssessment(
                isPotentiallyImportant = true,
                reason = "Matches time-sensitive keyword in local check.",
                source = ImportanceSource.DETERMINISTIC_RULE
            )
        } else {
            ImportanceAssessment(
                isPotentiallyImportant = false,
                reason = null,
                source = ImportanceSource.NONE
            )
        }
    }
}

/**
 * Generates safe, optional user-approved suggestions using supported local actions only.
 * Never sends messages, places calls, or executes external actions automatically.
 */
object NotificationActionSuggester {
    fun suggestFor(group: NotificationConversationGroup): List<NotificationSuggestedAction> = buildList {
        if (group.hasOriginalAction) {
            add(
                NotificationSuggestedAction(
                    actionId = ACTION_OPEN_ORIGINAL,
                    label = "Open notification",
                    requiresApproval = true
                )
            )
        }
        add(
            NotificationSuggestedAction(
                actionId = ACTION_DISMISS_LOCAL,
                label = "Dismiss preview",
                requiresApproval = true
            )
        )
    }

    const val ACTION_OPEN_ORIGINAL = "open_original_notification"
    const val ACTION_DISMISS_LOCAL = "dismiss_local_preview"
}

/**
 * Pure Kotlin grouping, deduplication, privacy filtering, and history-capping engine.
 * Keeps original system notifications untouched.
 */
class NotificationGrouper {
    private val groupsByKey = LinkedHashMap<String, NotificationConversationGroup>()
    private val notificationKeyToGroupKey = HashMap<String, String>()

    @Synchronized
    fun onNotificationPosted(
        notification: CapturedNotification,
        preferences: NotificationPrivacyPreferences
    ): NotificationConversationGroup? {
        if (!preferences.enabled) return null
        if (notification.isGroupSummary) return null
        if (notification.packageName in preferences.excludedPackages) return null
        if (preferences.hideSilentNotifications && notification.isSilent) return null
        if (notification.text.isBlank() && !notification.isSensitiveRedacted) return null

        val groupKey = notification.conversationKey
        val existing = groupsByKey[groupKey]
        val existingMessages = existing?.messages.orEmpty()

        // Deduplicate by notificationKey or identical (sender, text, timestamp).
        val duplicate = existingMessages.any { msg ->
            msg.notificationKey == notification.notificationKey &&
                msg.sender == notification.sender &&
                msg.text == notification.text &&
                msg.timestampMillis == notification.timestampMillis
        }
        if (duplicate) return existing

        val maxHistory = preferences.maxHistoryPerGroup.coerceIn(
            NotificationPrivacyPreferences.MIN_HISTORY_PER_GROUP,
            NotificationPrivacyPreferences.MAX_HISTORY_PER_GROUP
        )
        val merged = (existingMessages.filterNot {
            it.notificationKey == notification.notificationKey && it.timestampMillis == notification.timestampMillis
        } + notification)
            .sortedBy { it.timestampMillis }
            .takeLast(maxHistory)

        val displayTitle = notification.conversationTitle?.takeIf { it.isNotBlank() }
            ?: existing?.title
            ?: notification.sender.ifBlank { notification.appName }

        val importance = NotificationImportanceDetector.assess(merged)
        val updatedDraft = NotificationConversationGroup(
            conversationKey = groupKey,
            packageName = notification.packageName,
            appName = notification.appName,
            title = displayTitle,
            messages = merged,
            lastTimestampMillis = merged.maxOf { it.timestampMillis },
            importance = importance,
            // Clear stale summary when new messages arrive until re-summarized.
            aiSummary = null,
            isSummaryAiGenerated = false,
            summaryStatusNote = null,
            summaryTruncated = false,
            hasOriginalAction = merged.any { it.hasOriginalAction }
        )
        val updated = updatedDraft.copy(
            suggestedActions = NotificationActionSuggester.suggestFor(updatedDraft)
        )
        groupsByKey[groupKey] = updated
        notificationKeyToGroupKey[notification.notificationKey] = groupKey
        return updated
    }

    @Synchronized
    fun onNotificationRemoved(notificationKey: String): List<NotificationConversationGroup> {
        val matchingKeys = notificationKeyToGroupKey.keys.filter { key ->
            key == notificationKey || key.startsWith("$notificationKey#")
        }
        if (matchingKeys.isEmpty()) return snapshot()
        val affectedGroupKeys = matchingKeys.mapNotNull { notificationKeyToGroupKey.remove(it) }.toSet()
        affectedGroupKeys.forEach { groupKey ->
            val existing = groupsByKey[groupKey] ?: return@forEach
            val remaining = existing.messages.filterNot { msg ->
                msg.notificationKey == notificationKey || msg.notificationKey.startsWith("$notificationKey#")
            }
            if (remaining.isEmpty()) {
                groupsByKey.remove(groupKey)
            } else {
                val draft = existing.copy(
                    messages = remaining,
                    lastTimestampMillis = remaining.maxOf { it.timestampMillis },
                    importance = NotificationImportanceDetector.assess(remaining),
                    aiSummary = null,
                    isSummaryAiGenerated = false,
                    summaryStatusNote = null,
                    hasOriginalAction = remaining.any { it.hasOriginalAction }
                )
                groupsByKey[groupKey] = draft.copy(
                    suggestedActions = NotificationActionSuggester.suggestFor(draft)
                )
            }
        }
        return snapshot()
    }

    @Synchronized
    fun applySummary(
        conversationKey: String,
        summaryText: String?,
        isAiGenerated: Boolean,
        statusNote: String?,
        truncated: Boolean = false
    ): NotificationConversationGroup? {
        val existing = groupsByKey[conversationKey] ?: return null
        val updated = existing.copy(
            aiSummary = summaryText,
            isSummaryAiGenerated = isAiGenerated,
            summaryStatusNote = statusNote,
            summaryTruncated = truncated
        )
        groupsByKey[conversationKey] = updated
        return updated
    }

    @Synchronized
    fun updateOriginalActionAvailability(
        conversationKey: String,
        available: Boolean
    ): NotificationConversationGroup? {
        val existing = groupsByKey[conversationKey] ?: return null
        val updatedDraft = existing.copy(hasOriginalAction = available)
        val updated = updatedDraft.copy(
            suggestedActions = NotificationActionSuggester.suggestFor(updatedDraft)
        )
        groupsByKey[conversationKey] = updated
        return updated
    }

    @Synchronized
    fun purgeExcludedPackages(excludedPackages: Set<String>): List<NotificationConversationGroup> {
        val toRemove = groupsByKey.values
            .filter { it.packageName in excludedPackages }
            .map { it.conversationKey }
        toRemove.forEach { key ->
            groupsByKey.remove(key)?.messages?.forEach { msg ->
                notificationKeyToGroupKey.remove(msg.notificationKey)
            }
        }
        return snapshot()
    }

    @Synchronized
    fun clearAll() {
        groupsByKey.clear()
        notificationKeyToGroupKey.clear()
    }

    @Synchronized
    fun snapshot(): List<NotificationConversationGroup> =
        groupsByKey.values.sortedWith(
            compareByDescending<NotificationConversationGroup> { it.importance.isPotentiallyImportant }
                .thenByDescending { it.lastTimestampMillis }
        )
}

/**
 * Picks a BCP-47 language tag safely from device/notification locale info.
 */
fun normalizeLanguageTag(rawTag: String?, fallbackLocaleTag: String = Locale.getDefault().toLanguageTag()): String =
    rawTag?.takeIf { it.isNotBlank() } ?: fallbackLocaleTag
