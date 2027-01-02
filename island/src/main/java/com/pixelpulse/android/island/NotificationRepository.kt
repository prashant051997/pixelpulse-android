package com.pixelpulse.android.island

import android.app.Activity
import android.app.ActivityOptions
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat
import com.pixelpulse.android.core.events.EventPriority
import com.pixelpulse.android.core.events.EventRouter
import com.pixelpulse.android.core.events.PulseEvent
import com.pixelpulse.android.core.events.PulseEventSource
import com.pixelpulse.android.core.island.TransientNotificationController
import com.pixelpulse.android.core.island.TransientNotificationState
import com.pixelpulse.android.core.logging.PrivacyLogger
import com.pixelpulse.android.core.notifications.CapturedNotification
import com.pixelpulse.android.core.notifications.DismissNotificationResult
import com.pixelpulse.android.core.notifications.NotificationConversationGroup
import com.pixelpulse.android.core.notifications.NotificationGrouper
import com.pixelpulse.android.core.notifications.NotificationLaunchDiagnostics
import com.pixelpulse.android.core.notifications.NotificationOpenSource
import com.pixelpulse.android.core.notifications.NotificationPrivacyPreferences
import com.pixelpulse.android.core.notifications.OpenNotificationResult
import com.pixelpulse.android.core.notifications.PendingIntentBalMode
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
    fun isGranted(context: Context): Boolean {
        if (PulseNotificationListenerService.isListenerConnected()) return true
        val enabledPackages = runCatching {
            NotificationManagerCompat.getEnabledListenerPackages(context)
        }.getOrDefault(emptySet())
        if (enabledPackages.contains(context.packageName)) return true
        return isEnabledInSecureSettings(context)
    }

    private fun isEnabledInSecureSettings(context: Context): Boolean = runCatching {
        val flat = Settings.Secure.getString(context.contentResolver, "enabled_notification_listeners")
            ?: return@runCatching false
        val expected = android.content.ComponentName(
            context,
            PulseNotificationListenerService::class.java
        ).flattenToString()
        val expectedShort = android.content.ComponentName(
            context,
            PulseNotificationListenerService::class.java
        ).flattenToShortString()
        flat.split(':').any { entry ->
            entry.equals(expected, ignoreCase = true) ||
                entry.equals(expectedShort, ignoreCase = true) ||
                entry.startsWith("${context.packageName}/")
        }
    }.getOrDefault(false)

    fun buildSettingsIntent(): Intent =
        Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
}

/**
 * Central in-memory coordinator for notification grouping, on-device Gemini Nano summarization,
 * privacy enforcement, safe Activity/Overlay PendingIntent launching with BAL diagnostics,
 * and system dismissal via [PulseNotificationListenerService].
 *
 * Zero network calls and zero logging of titles, senders, messages, or conversation contents.
 */
class NotificationIntelligenceRepository(
    private val context: Context,
    private val eventRouter: EventRouter,
    private val summarizationEngine: OnDeviceSummarizationEngine,
    private val preferencesStore: NotificationPreferencesStore,
    private val notificationAccessChecker: () -> Boolean = { NotificationAccessHelper.isGranted(context) },
    private val systemNotificationCanceler: (String) -> Boolean = PulseNotificationListenerService::cancelSystemNotification,
    private val overlayPermissionChecker: () -> Boolean = { OverlayPermissionHelper.canDrawOverlays(context) },
    private val pendingIntentSender: (PendingIntent, Activity?, PendingIntentBalMode) -> OpenNotificationResult =
        { intent, activity, balMode -> sendPendingIntentSafely(activity ?: context, intent, balMode) }
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val grouper = NotificationGrouper()
    private val pendingIntentsByRawKey = ConcurrentHashMap<String, PendingIntent>()
    private val activeSummaryJobs = ConcurrentHashMap<String, Job>()
    private val transientNotificationController = TransientNotificationController(scope = scope)

    val transientNotifications: StateFlow<TransientNotificationState> =
        transientNotificationController.state

    private val _groups = MutableStateFlow<List<NotificationConversationGroup>>(emptyList())
    val groups: StateFlow<List<NotificationConversationGroup>> = _groups.asStateFlow()

    private val _preferences = MutableStateFlow(NotificationPrivacyPreferences())
    val preferences: StateFlow<NotificationPrivacyPreferences> = _preferences.asStateFlow()

    private val _listenerConnected = MutableStateFlow(false)
    val listenerConnected: StateFlow<Boolean> = _listenerConnected.asStateFlow()

    private val _lastLaunchDiagnostics = MutableStateFlow<NotificationLaunchDiagnostics?>(null)
    val lastLaunchDiagnostics: StateFlow<NotificationLaunchDiagnostics?> = _lastLaunchDiagnostics.asStateFlow()

    init {
        scope.launch {
            preferencesStore.preferences.collect { prefs ->
                _preferences.value = prefs
                if (!prefs.enabled) {
                    cancelAllSummaries()
                    transientNotificationController.clearAll()
                    grouper.clearAll()
                    pendingIntentsByRawKey.clear()
                    _groups.value = emptyList()
                } else {
                    val purged = grouper.purgeExcludedPackages(prefs.excludedPackages)
                    pruneOrphanedIntents(purged)
                    _groups.value = purged
                }
            }
        }
    }

    fun setListenerConnected(connected: Boolean) {
        _listenerConnected.value = connected
        if (!connected) {
            cancelAllSummaries()
            transientNotificationController.clearAll()
        }
    }

    fun onNotificationPosted(
        notification: CapturedNotification,
        contentIntent: PendingIntent?
    ) {
        val prefs = _preferences.value
        if (!notificationAccessChecker() || !prefs.enabled) return

        // CRITICAL: Never touch pendingIntentsByRawKey before filtering out group summaries,
        // excluded apps, silent notifications, or empty non-redacted updates. WhatsApp posts
        // group-summary notifications alongside conversation notifications; rejecting them early
        // guarantees a valid conversation PendingIntent is never accidentally wiped.
        if (notification.isGroupSummary) return
        if (notification.packageName in prefs.excludedPackages) return
        if (prefs.hideSilentNotifications && notification.isSilent) return
        if (notification.text.isBlank() && !notification.isSensitiveRedacted) return

        val rawKey = notification.notificationKey.substringBefore('#')
        if (contentIntent != null) {
            pendingIntentsByRawKey[rawKey] = contentIntent
        }

        val normalized = notification.copy(hasOriginalAction = contentIntent != null)
        val group = grouper.onNotificationPosted(normalized, prefs) ?: return
        val hasLiveIntent = resolvePendingIntent(group) != null
        val syncedGroup = if (group.hasOriginalAction != hasLiveIntent) {
            grouper.updateOriginalActionAvailability(group.conversationKey, hasLiveIntent) ?: group
        } else {
            group
        }
        _groups.value = grouper.snapshot()
        // Show the originating app icon on the right side of the camera for 5 seconds
        // WITHOUT interrupting or replacing any active media playback session.
        transientNotificationController.onNotificationArrived(
            packageName = syncedGroup.packageName,
            appName = syncedGroup.appName,
            conversationKey = syncedGroup.conversationKey
        )
        publishGroupToIsland(syncedGroup)

        if (prefs.summarizationEnabled && !syncedGroup.hasRedactedContent && syncedGroup.messages.isNotEmpty()) {
            scheduleOnDeviceSummary(syncedGroup)
        }
    }

    fun onNotificationRemoved(notificationKey: String) {
        val rawKey = notificationKey.substringBefore('#')
        pendingIntentsByRawKey.remove(rawKey)

        val previousKeys = _groups.value.map { it.conversationKey }.toSet()
        val updated = grouper.onNotificationRemoved(notificationKey)
        val remainingKeys = updated.map { it.conversationKey }.toSet()
        val removedKeys = previousKeys - remainingKeys
        removedKeys.forEach { key ->
            activeSummaryJobs.remove(key)?.cancel()
            transientNotificationController.removeByConversationKey(key)
            eventRouter.dismiss("ntf-$key")
        }
        updated.forEach { group ->
            val hasLiveIntent = resolvePendingIntent(group) != null
            if (group.hasOriginalAction != hasLiveIntent) {
                val fixed = grouper.updateOriginalActionAvailability(group.conversationKey, hasLiveIntent)
                if (fixed != null) {
                    publishGroupToIsland(fixed)
                }
            }
        }
        _groups.value = grouper.snapshot()
    }

    /**
     * Launches the notification's ORIGINAL `PendingIntent` (preserving conversation deep links).
     * Never fabricates a generic app-launch intent as a substitute.
     *
     * Pass a visible [activityContext] when invoked from Compose UI callbacks so the send
     * carries the foreground Activity's visibility/BAL token; never retained beyond this call.
     */
    fun openOriginalNotification(
        conversationKey: String,
        source: NotificationOpenSource = NotificationOpenSource.OTHER,
        activityContext: Activity? = null
    ): OpenNotificationResult {
        val group = _groups.value.firstOrNull { it.conversationKey == conversationKey }
        if (group == null) {
            recordLaunchDiagnostics(
                NotificationLaunchDiagnostics(
                    packageName = "unknown",
                    contentIntentCaptured = false,
                    creatorPackage = null,
                    isActivityIntent = null,
                    invocationSource = source,
                    contextKind = contextKindLabel(activityContext, source),
                    balMode = selectBalMode(
                        sdkInt = Build.VERSION.SDK_INT,
                        hasVisibleActivity = isUsableActivity(activityContext),
                        hasOverlayPermission = overlayPermissionChecker()
                    ),
                    outcome = "MISSING_GROUP",
                    androidBlockedStatus = "No matching conversation group found in memory."
                )
            )
            return OpenNotificationResult.MissingIntent
        }

        val entry = resolvePendingIntentEntry(group)
        val hasVisibleActivity = isUsableActivity(activityContext)
        val balMode = selectBalMode(
            sdkInt = Build.VERSION.SDK_INT,
            hasVisibleActivity = hasVisibleActivity,
            hasOverlayPermission = overlayPermissionChecker()
        )
        val contextKind = contextKindLabel(activityContext, source)

        if (entry == null) {
            markOriginalActionUnavailable(conversationKey)
            recordLaunchDiagnostics(
                NotificationLaunchDiagnostics(
                    packageName = group.packageName,
                    contentIntentCaptured = false,
                    creatorPackage = null,
                    isActivityIntent = null,
                    invocationSource = source,
                    contextKind = contextKind,
                    balMode = balMode,
                    outcome = "MISSING_INTENT",
                    androidBlockedStatus = "Notification did not provide a live contentIntent."
                )
            )
            return OpenNotificationResult.MissingIntent
        }

        val intent = entry.second
        val creatorPkg = runCatching { intent.creatorPackage }.getOrNull()
        val isActivity = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            runCatching { intent.isActivity }.getOrNull()
        } else {
            null
        }

        val effectiveActivity = activityContext?.takeIf { isUsableActivity(it) }
        val result = pendingIntentSender(intent, effectiveActivity, balMode)

        val (outcome, exceptionClass, blockedStatus) = when (result) {
            OpenNotificationResult.Opened -> Triple(
                "SENT_NO_EXCEPTION",
                null,
                if (effectiveActivity != null) {
                    "Dispatched from visible Activity; Android 16 does not throw on silent BAL denial."
                } else {
                    "Dispatched from overlay/background context; Android 16 may silently block BAL if creator/sender rules deny it."
                }
            )
            OpenNotificationResult.MissingIntent -> Triple(
                "MISSING_INTENT",
                null,
                "Original contentIntent missing."
            )
            OpenNotificationResult.CanceledIntent -> Triple(
                "CANCELED_INTENT",
                "PendingIntent.CanceledException",
                "Original PendingIntent expired or was canceled by creator app."
            )
            is OpenNotificationResult.LaunchFailed -> Triple(
                "LAUNCH_FAILED",
                result.reason,
                if (result.reason.contains("SecurityException", ignoreCase = true)) {
                    "Blocked by Android security / BAL policy (${result.reason})."
                } else {
                    "Launch failed (${result.reason})."
                }
            )
        }

        recordLaunchDiagnostics(
            NotificationLaunchDiagnostics(
                packageName = group.packageName,
                contentIntentCaptured = true,
                creatorPackage = creatorPkg,
                isActivityIntent = isActivity,
                invocationSource = source,
                contextKind = contextKind,
                balMode = balMode,
                outcome = outcome,
                exceptionClass = exceptionClass,
                androidBlockedStatus = blockedStatus
            )
        )

        if (result is OpenNotificationResult.CanceledIntent) {
            pendingIntentsByRawKey.remove(entry.first)
            val updatedGroup = _groups.value.firstOrNull { it.conversationKey == conversationKey }
            if (updatedGroup == null || resolvePendingIntent(updatedGroup) == null) {
                markOriginalActionUnavailable(conversationKey)
            }
        }
        return result
    }

    fun dismissGroupLocally(conversationKey: String): DismissNotificationResult {
        val group = _groups.value.firstOrNull { it.conversationKey == conversationKey }
            ?: return DismissNotificationResult(
                removedLocally = false,
                cancelledSystemCount = 0,
                attemptedSystemCount = 0
            )
        activeSummaryJobs.remove(conversationKey)?.cancel()
        transientNotificationController.removeByConversationKey(conversationKey)

        val rawKeys = group.messages.map { it.notificationKey.substringBefore('#') }.distinct()
        var cancelledCount = 0
        rawKeys.forEach { rawKey ->
            pendingIntentsByRawKey.remove(rawKey)
            if (systemNotificationCanceler(rawKey)) {
                cancelledCount += 1
            }
        }
        group.messages.forEach { msg -> grouper.onNotificationRemoved(msg.notificationKey) }
        _groups.value = grouper.snapshot()
        eventRouter.dismiss("ntf-$conversationKey")
        return DismissNotificationResult(
            removedLocally = true,
            cancelledSystemCount = cancelledCount,
            attemptedSystemCount = rawKeys.size
        )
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

    private fun recordLaunchDiagnostics(diag: NotificationLaunchDiagnostics) {
        _lastLaunchDiagnostics.value = diag
        PrivacyLogger.d(
            TAG,
            "open pkg=${diag.packageName} captured=${diag.contentIntentCaptured} " +
                "creator=${diag.creatorPackage ?: "none"} isActivity=${diag.isActivityIntent} " +
                "src=${diag.invocationSource.name} ctx=${diag.contextKind} " +
                "bal=${diag.balMode.name} outcome=${diag.outcome} err=${diag.exceptionClass ?: "none"}"
        )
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

    private fun resolvePendingIntentEntry(group: NotificationConversationGroup): Pair<String, PendingIntent>? {
        for (msg in group.messages.asReversed()) {
            val rawKey = msg.notificationKey.substringBefore('#')
            val intent = pendingIntentsByRawKey[rawKey]
            if (intent != null) return rawKey to intent
        }
        return null
    }

    private fun resolvePendingIntent(group: NotificationConversationGroup): PendingIntent? =
        resolvePendingIntentEntry(group)?.second

    private fun markOriginalActionUnavailable(conversationKey: String) {
        val updated = grouper.updateOriginalActionAvailability(conversationKey, false) ?: return
        _groups.value = grouper.snapshot()
        publishGroupToIsland(updated)
    }

    private fun pruneOrphanedIntents(remainingGroups: List<NotificationConversationGroup>) {
        val activeRawKeys = remainingGroups
            .flatMap { group -> group.messages.map { it.notificationKey.substringBefore('#') } }
            .toSet()
        pendingIntentsByRawKey.keys.removeAll { it !in activeRawKeys }
    }

    private fun cancelAllSummaries() {
        activeSummaryJobs.values.forEach { it.cancel() }
        activeSummaryJobs.clear()
    }

    companion object {
        private const val TAG = "NotifRepo"

        internal fun isUsableActivity(activity: Activity?): Boolean =
            activity != null && !activity.isFinishing && !activity.isDestroyed

        internal fun contextKindLabel(activity: Activity?, source: NotificationOpenSource): String = when {
            isUsableActivity(activity) -> "ACTIVITY_VISIBLE"
            source == NotificationOpenSource.OVERLAY_EXPANDED_TAP ||
                source == NotificationOpenSource.OVERLAY_LONG_PRESS -> "APPLICATION_OVERLAY"
            else -> "APPLICATION_CONTEXT"
        }

        /**
         * Selects the documented Android BAL mode for the sender context:
         * - Visible Activity (API 36+): strict `MODE_BACKGROUND_ACTIVITY_START_ALLOW_IF_VISIBLE`.
         * - Non-Activity overlay tap (API 36+, `SYSTEM_ALERT_WINDOW` granted): `MODE_BACKGROUND_ACTIVITY_START_ALLOW_ALWAYS`
         *   so Android 16 does not silently drop user-initiated overlay launches when no PixelPulse Activity is visible.
         * - API 34-35: `MODE_BACKGROUND_ACTIVITY_START_ALLOWED`.
         */
        internal fun selectBalMode(
            sdkInt: Int,
            hasVisibleActivity: Boolean,
            hasOverlayPermission: Boolean
        ): PendingIntentBalMode = when {
            sdkInt >= 36 -> {
                if (hasVisibleActivity) {
                    PendingIntentBalMode.ALLOW_IF_VISIBLE
                } else if (hasOverlayPermission) {
                    PendingIntentBalMode.ALLOW_ALWAYS
                } else {
                    PendingIntentBalMode.ALLOW_IF_VISIBLE
                }
            }
            sdkInt >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE -> PendingIntentBalMode.ALLOWED_LEGACY
            else -> PendingIntentBalMode.NONE_PRE_API_34
        }

        internal fun sendPendingIntentSafely(
            senderContext: Context,
            intent: PendingIntent,
            balMode: PendingIntentBalMode
        ): OpenNotificationResult = try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                val rawMode = when (balMode) {
                    PendingIntentBalMode.ALLOW_IF_VISIBLE ->
                        if (Build.VERSION.SDK_INT >= 36) {
                            ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOW_IF_VISIBLE
                        } else {
                            @Suppress("DEPRECATION")
                            ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED
                        }
                    PendingIntentBalMode.ALLOW_ALWAYS ->
                        if (Build.VERSION.SDK_INT >= 36) {
                            ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOW_ALWAYS
                        } else {
                            @Suppress("DEPRECATION")
                            ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED
                        }
                    PendingIntentBalMode.ALLOWED_LEGACY -> {
                        @Suppress("DEPRECATION")
                        ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED
                    }
                    PendingIntentBalMode.NONE_PRE_API_34 -> null
                }
                val options = if (rawMode != null) {
                    ActivityOptions.makeBasic()
                        .setPendingIntentBackgroundActivityStartMode(rawMode)
                        .toBundle()
                } else {
                    null
                }
                intent.send(senderContext, 0, null, null, null, null, options)
            } else {
                intent.send()
            }
            OpenNotificationResult.Opened
        } catch (_: PendingIntent.CanceledException) {
            OpenNotificationResult.CanceledIntent
        } catch (t: Throwable) {
            OpenNotificationResult.LaunchFailed(t.javaClass.simpleName)
        }
    }
}
