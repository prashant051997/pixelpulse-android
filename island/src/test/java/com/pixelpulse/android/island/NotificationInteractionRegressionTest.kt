package com.pixelpulse.android.island

import android.app.Application
import android.app.PendingIntent
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import com.pixelpulse.android.core.events.EventRouter
import com.pixelpulse.android.core.notifications.CapturedNotification
import com.pixelpulse.android.core.notifications.NotificationPrivacyPreferences
import com.pixelpulse.android.core.notifications.OpenNotificationResult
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
 * Regression tests for Bug 2: Notification taps doing nothing, missing/canceled PendingIntents,
 * system dismissal via NotificationListenerService, and redacted notifications.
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
        key: String = "0|com.example.chat|10|null|1000",
        conversationId: String = "conv-1",
        text: String = "Hey there!",
        redacted: Boolean = false,
        timestamp: Long = 1000L
    ) = CapturedNotification(
        notificationKey = key,
        packageName = "com.example.chat",
        appName = "Chat",
        conversationId = conversationId,
        conversationTitle = "Alex",
        sender = "Alex",
        text = text,
        timestampMillis = timestamp,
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
            pendingIntentSender = { intent ->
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

        val result = repo.openOriginalNotification(group.conversationKey)
        assertEquals(OpenNotificationResult.Opened, result)
        assertEquals(1, sentIntents.size)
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
            pendingIntentSender = { OpenNotificationResult.CanceledIntent }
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
            pendingIntentSender = {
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
