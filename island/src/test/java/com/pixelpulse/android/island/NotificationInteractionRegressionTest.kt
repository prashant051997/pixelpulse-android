package com.pixelpulse.android.island

import android.app.Application
import android.app.PendingIntent
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import com.pixelpulse.android.core.events.EventRouter
import com.pixelpulse.android.core.notifications.CapturedNotification
import com.pixelpulse.android.core.notifications.NotificationPrivacyPreferences
import com.pixelpulse.android.core.notifications.NotificationOpenSource
import com.pixelpulse.android.core.notifications.OpenNotificationResult
import com.pixelpulse.android.core.notifications.PendingIntentBalMode
import com.pixelpulse.android.intelligence.NanoCapabilityState
import com.pixelpulse.android.intelligence.NanoCapabilityStatus
import com.pixelpulse.android.intelligence.NotificationSummaryRequest
import com.pixelpulse.android.intelligence.NotificationSummaryResult
import com.pixelpulse.android.intelligence.OnDeviceSummarizationEngine
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Regression tests for Bug 2: Notification taps doing nothing, WhatsApp group summary wiping
 * valid PendingIntents, API 36 BAL mode selection, missing/canceled PendingIntents,
 * system dismissal via NotificationListenerService, and privacy-safe launch diagnostics.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class NotificationInteractionRegressionTest {

    private class FakePrefsStore(
        initial: NotificationPrivacyPreferences
    ) : NotificationPreferencesStore {
        private val flow = MutableStateFlow(initial)
        override val preferences: Flow<NotificationPrivacyPreferences> = flow
        override suspend fun update(transform: (NotificationPrivacyPreferences) -> NotificationPrivacyPreferences) {
            flow.value = transform(flow.value)
        }
    }

    private class FakeNanoEngine : OnDeviceSummarizationEngine {
        var summarizeCalls = 0
        private val _cap = MutableStateFlow(NanoCapabilityStatus(NanoCapabilityState.READY, "Ready"))
        override val capability: StateFlow<NanoCapabilityStatus> = _cap
        override suspend fun checkAvailability(): NanoCapabilityStatus = _cap.value
        override suspend fun downloadModel(): NanoCapabilityStatus = _cap.value
        override suspend fun summarize(request: NotificationSummaryRequest): NotificationSummaryResult {
            summarizeCalls += 1
            return NotificationSummaryResult.Success("Summary", 1, request.turns.size, false)
        }
    }

    private fun awaitEnabled(repo: NotificationIntelligenceRepository) = runBlocking {
        repeat(100) {
            if (repo.preferences.value.enabled) return@runBlocking
            delay(10)
        }
        error("Repository preferences did not become enabled in time")
    }

    private fun samplePendingIntent(context: Application, reqCode: Int): PendingIntent =
        PendingIntent.getActivity(
            context,
            reqCode,
            Intent(Intent.ACTION_MAIN).setPackage(context.packageName),
            PendingIntent.FLAG_IMMUTABLE
        )

    private fun sampleNotification(
        key: String = "0|com.whatsapp|10|null|1000",
        pkg: String = "com.whatsapp",
        conversationId: String = "conv-1",
        text: String = "Secret private message body",
        redacted: Boolean = false,
        groupSummary: Boolean = false,
        timestamp: Long = 1000L
    ) = CapturedNotification(
        notificationKey = key,
        packageName = pkg,
        appName = "WhatsApp",
        conversationId = conversationId,
        conversationTitle = "Private Group Name",
        sender = "Private Sender Name",
        text = text,
        timestampMillis = timestamp,
        isGroupSummary = groupSummary,
        isSensitiveRedacted = redacted,
        hasOriginalAction = true
    )

    @Test
    fun tapInvokesPendingIntentSenderAndLaunchesOriginatingApp() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val eventRouter = EventRouter()
        val sentIntents = mutableListOf<PendingIntent>()
        val repo = NotificationIntelligenceRepository(
            context = context,
            eventRouter = eventRouter,
            summarizationEngine = FakeNanoEngine(),
            preferencesStore = FakePrefsStore(NotificationPrivacyPreferences(enabled = true, summarizationEnabled = false)),
            notificationAccessChecker = { true },
            overlayPermissionChecker = { true },
            pendingIntentSender = { intent, _, _ ->
                sentIntents.add(intent)
                OpenNotificationResult.Opened
            }
        )
        awaitEnabled(repo)

        val pi = samplePendingIntent(context, 1)
        val notif = sampleNotification()
        repo.onNotificationPosted(notif, pi)

        val group = repo.groups.value.single()
        assertTrue(group.hasOriginalAction)

        val result = repo.openOriginalNotification(group.conversationKey, NotificationOpenSource.FEATURES_OPEN_BUTTON)
        assertEquals(OpenNotificationResult.Opened, result)
        assertEquals(1, sentIntents.size)

        val diag = requireNotNull(repo.lastLaunchDiagnostics.value)
        assertEquals("com.whatsapp", diag.packageName)
        assertTrue(diag.contentIntentCaptured)
        assertEquals(NotificationOpenSource.FEATURES_OPEN_BUTTON, diag.invocationSource)
        assertEquals("SENT_NO_EXCEPTION", diag.outcome)
        val formatted = diag.formatPlainText()
        assertFalse("Diagnostics must never contain message body", formatted.contains("Secret private message body"))
        assertFalse("Diagnostics must never contain sender name", formatted.contains("Private Sender Name"))
        assertFalse("Diagnostics must never contain group title", formatted.contains("Private Group Name"))
    }

    @Test
    fun whatsappGroupSummaryWithoutIntentDoesNotWipeValidConversationIntent() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val eventRouter = EventRouter()
        val sentIntents = mutableListOf<PendingIntent>()
        val repo = NotificationIntelligenceRepository(
            context = context,
            eventRouter = eventRouter,
            summarizationEngine = FakeNanoEngine(),
            preferencesStore = FakePrefsStore(NotificationPrivacyPreferences(enabled = true, summarizationEnabled = false)),
            notificationAccessChecker = { true },
            pendingIntentSender = { intent, _, _ ->
                sentIntents.add(intent)
                OpenNotificationResult.Opened
            }
        )
        awaitEnabled(repo)

        val validPi = samplePendingIntent(context, 10)
        // Real WhatsApp message notification with valid deep-link PendingIntent.
        repo.onNotificationPosted(sampleNotification(key = "0|com.whatsapp|10|grp|1000"), validPi)
        // Subsequent WhatsApp group-summary notification sharing same raw key with null contentIntent.
        repo.onNotificationPosted(
            sampleNotification(key = "0|com.whatsapp|10|grp|1000", groupSummary = true, timestamp = 1500L),
            contentIntent = null
        )

        val group = repo.groups.value.single()
        assertTrue("Group summary must never wipe valid PendingIntent", group.hasOriginalAction)
        assertEquals(OpenNotificationResult.Opened, repo.openOriginalNotification(group.conversationKey, NotificationOpenSource.FEATURES_CARD))
        assertEquals(1, sentIntents.size)
        assertEquals(validPi, sentIntents.single())
    }

    @Test
    fun selectBalModeHandlesApi36ActivityVsOverlayAndLegacySdks() {
        assertEquals(
            PendingIntentBalMode.ALLOW_IF_VISIBLE,
            NotificationIntelligenceRepository.selectBalMode(
                sdkInt = 36,
                hasVisibleActivity = true,
                hasOverlayPermission = true
            )
        )
        assertEquals(
            PendingIntentBalMode.ALLOW_ALWAYS,
            NotificationIntelligenceRepository.selectBalMode(
                sdkInt = 36,
                hasVisibleActivity = false,
                hasOverlayPermission = true
            )
        )
        assertEquals(
            PendingIntentBalMode.ALLOWED_LEGACY,
            NotificationIntelligenceRepository.selectBalMode(
                sdkInt = 35,
                hasVisibleActivity = false,
                hasOverlayPermission = true
            )
        )
        assertEquals(
            PendingIntentBalMode.NONE_PRE_API_34,
            NotificationIntelligenceRepository.selectBalMode(
                sdkInt = 33,
                hasVisibleActivity = false,
                hasOverlayPermission = false
            )
        )
    }

    @Test
    fun securityExceptionRecordsBlockedLaunchStatusHonestly() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val eventRouter = EventRouter()
        val repo = NotificationIntelligenceRepository(
            context = context,
            eventRouter = eventRouter,
            summarizationEngine = FakeNanoEngine(),
            preferencesStore = FakePrefsStore(NotificationPrivacyPreferences(enabled = true, summarizationEnabled = false)),
            notificationAccessChecker = { true },
            overlayPermissionChecker = { true },
            pendingIntentSender = { _, _, _ -> OpenNotificationResult.LaunchFailed("SecurityException") }
        )
        awaitEnabled(repo)

        repo.onNotificationPosted(sampleNotification(), samplePendingIntent(context, 11))
        val group = repo.groups.value.single()
        val res = repo.openOriginalNotification(group.conversationKey, NotificationOpenSource.OVERLAY_EXPANDED_TAP)
        assertEquals(OpenNotificationResult.LaunchFailed("SecurityException"), res)

        val diag = requireNotNull(repo.lastLaunchDiagnostics.value)
        assertEquals("LAUNCH_FAILED", diag.outcome)
        assertEquals("SecurityException", diag.exceptionClass)
        assertEquals("APPLICATION_OVERLAY", diag.contextKind)
        assertTrue(diag.androidBlockedStatus.contains("Blocked", ignoreCase = true))
    }

    @Test
    fun missingPendingIntentReportsUnavailableAndClearsHasOriginalAction() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val eventRouter = EventRouter()
        val repo = NotificationIntelligenceRepository(
            context = context,
            eventRouter = eventRouter,
            summarizationEngine = FakeNanoEngine(),
            preferencesStore = FakePrefsStore(NotificationPrivacyPreferences(enabled = true, summarizationEnabled = false)),
            notificationAccessChecker = { true }
        )
        awaitEnabled(repo)

        val notif = sampleNotification()
        repo.onNotificationPosted(notif, contentIntent = null)

        val group = repo.groups.value.single()
        assertFalse("Group without contentIntent must not report hasOriginalAction", group.hasOriginalAction)
        assertEquals(OpenNotificationResult.MissingIntent, repo.openOriginalNotification(group.conversationKey))
    }

    @Test
    fun canceledPendingIntentEvictsStaleIntentAndUpdatesUiAvailability() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val eventRouter = EventRouter()
        val repo = NotificationIntelligenceRepository(
            context = context,
            eventRouter = eventRouter,
            summarizationEngine = FakeNanoEngine(),
            preferencesStore = FakePrefsStore(NotificationPrivacyPreferences(enabled = true, summarizationEnabled = false)),
            notificationAccessChecker = { true },
            pendingIntentSender = { _, _, _ -> OpenNotificationResult.CanceledIntent }
        )
        awaitEnabled(repo)

        val notif = sampleNotification()
        repo.onNotificationPosted(notif, samplePendingIntent(context, 2))

        val initialGroup = repo.groups.value.single()
        assertTrue(initialGroup.hasOriginalAction)

        val firstAttempt = repo.openOriginalNotification(initialGroup.conversationKey)
        assertEquals(OpenNotificationResult.CanceledIntent, firstAttempt)

        val updatedGroup = repo.groups.value.single()
        assertFalse("Canceled intent must update hasOriginalAction=false", updatedGroup.hasOriginalAction)
        assertEquals(OpenNotificationResult.MissingIntent, repo.openOriginalNotification(initialGroup.conversationKey))
    }

    @Test
    fun dismissCancelsRawSystemNotificationKeysAndClearsIsland() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val eventRouter = EventRouter()
        val cancelledKeys = mutableListOf<String>()
        val repo = NotificationIntelligenceRepository(
            context = context,
            eventRouter = eventRouter,
            summarizationEngine = FakeNanoEngine(),
            preferencesStore = FakePrefsStore(NotificationPrivacyPreferences(enabled = true, summarizationEnabled = false)),
            notificationAccessChecker = { true },
            systemNotificationCanceler = { rawKey ->
                cancelledKeys.add(rawKey)
                true
            }
        )
        awaitEnabled(repo)

        val pi = samplePendingIntent(context, 3)
        repo.onNotificationPosted(sampleNotification(key = "raw-key-1#0", text = "First", timestamp = 100L), pi)
        repo.onNotificationPosted(sampleNotification(key = "raw-key-1#1", text = "Second", timestamp = 200L), pi)
        val group = repo.groups.value.single()

        val dismissResult = repo.dismissGroupLocally(group.conversationKey)
        assertTrue(dismissResult.removedLocally)
        assertTrue(dismissResult.cancelledInSystem)
        assertEquals(listOf("raw-key-1"), cancelledKeys)
        assertTrue(repo.groups.value.isEmpty())
        assertNull(eventRouter.state.value.activeEvent)
    }

    @Test
    fun redactedNotificationSkipsSummarizationAndStaysOpenable() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val eventRouter = EventRouter()
        val engine = FakeNanoEngine()
        var openCalls = 0
        val repo = NotificationIntelligenceRepository(
            context = context,
            eventRouter = eventRouter,
            summarizationEngine = engine,
            preferencesStore = FakePrefsStore(NotificationPrivacyPreferences(enabled = true, summarizationEnabled = true)),
            notificationAccessChecker = { true },
            pendingIntentSender = { _, _, _ ->
                openCalls += 1
                OpenNotificationResult.Opened
            }
        )
        awaitEnabled(repo)

        val redacted = sampleNotification(
            key = "raw-secret",
            text = "",
            redacted = true
        )
        repo.onNotificationPosted(redacted, samplePendingIntent(context, 4))

        val group = repo.groups.value.single()
        assertTrue(group.hasRedactedContent)
        assertTrue(group.hasOriginalAction)
        assertEquals(0, engine.summarizeCalls)
        assertEquals(OpenNotificationResult.Opened, repo.openOriginalNotification(group.conversationKey))
        assertEquals(1, openCalls)
    }
}
