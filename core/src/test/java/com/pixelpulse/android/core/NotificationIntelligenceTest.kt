package com.pixelpulse.android.core

import com.pixelpulse.android.core.events.PulseEvent
import com.pixelpulse.android.core.layout.CutoutAwareLayoutStrategy
import com.pixelpulse.android.core.layout.CutoutRect
import com.pixelpulse.android.core.layout.DisplayGeometrySnapshot
import com.pixelpulse.android.core.layout.OverlayIslandMode
import com.pixelpulse.android.core.notifications.CapturedNotification
import com.pixelpulse.android.core.notifications.ImportanceSource
import com.pixelpulse.android.core.notifications.NotificationActionSuggester
import com.pixelpulse.android.core.notifications.NotificationGrouper
import com.pixelpulse.android.core.notifications.NotificationImportanceDetector
import com.pixelpulse.android.core.notifications.NotificationPrivacyPreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Unit tests for notification grouping, privacy exclusions, deduplication, removal,
 * deterministic importance hints, user-approved actions, and compact island presentation.
 */
class NotificationIntelligenceTest {

    private fun notification(
        key: String = "pkg|1",
        pkg: String = "com.example.chat",
        appName: String = "Messages",
        conversationId: String = "thread-1",
        conversationTitle: String? = "Family",
        sender: String = "Alex",
        text: String = "On my way home",
        timestampMillis: Long = 1000L,
        isGroupSummary: Boolean = false,
        isSilent: Boolean = false,
        isSensitiveRedacted: Boolean = false,
        hasOriginalAction: Boolean = true
    ) = CapturedNotification(
        notificationKey = key,
        packageName = pkg,
        appName = appName,
        conversationId = conversationId,
        conversationTitle = conversationTitle,
        sender = sender,
        text = text,
        timestampMillis = timestampMillis,
        isGroupSummary = isGroupSummary,
        isSilent = isSilent,
        isSensitiveRedacted = isSensitiveRedacted,
        hasOriginalAction = hasOriginalAction
    )

    @Test
    fun disabledPreferencesIgnoreAllNotifications() {
        val grouper = NotificationGrouper()
        val prefs = NotificationPrivacyPreferences(enabled = false)
        assertNull(grouper.onNotificationPosted(notification(), prefs))
        assertTrue(grouper.snapshot().isEmpty())
    }

    @Test
    fun emptyNonRedactedAndGroupSummaryNotificationsAreIgnored() {
        val grouper = NotificationGrouper()
        val prefs = NotificationPrivacyPreferences(enabled = true)

        assertNull(grouper.onNotificationPosted(notification(text = "   ", isSensitiveRedacted = false), prefs))
        assertNull(grouper.onNotificationPosted(notification(isGroupSummary = true), prefs))
        assertTrue(grouper.snapshot().isEmpty())

        // Redacted lock-screen notification is tracked without exposing text.
        val redacted = grouper.onNotificationPosted(
            notification(key = "pkg|redacted", text = "", isSensitiveRedacted = true),
            prefs
        )
        assertNotNull(redacted)
        assertTrue(redacted!!.hasRedactedContent)
    }

    @Test
    fun duplicateNotificationsAreDeduplicated() {
        val grouper = NotificationGrouper()
        val prefs = NotificationPrivacyPreferences(enabled = true)
        val first = notification(key = "pkg|1", text = "See you at 5", timestampMillis = 2000L)
        grouper.onNotificationPosted(first, prefs)
        grouper.onNotificationPosted(first, prefs)

        val snapshot = grouper.snapshot()
        assertEquals(1, snapshot.size)
        assertEquals(1, snapshot.first().messageCount)
    }

    @Test
    fun conversationGroupingOrdersByImportanceAndRecencyAndCapsHistory() {
        val grouper = NotificationGrouper()
        val prefs = NotificationPrivacyPreferences(enabled = true, maxHistoryPerGroup = 4)

        for (i in 1..6) {
            grouper.onNotificationPosted(
                notification(
                    key = "pkg|normal-$i",
                    conversationId = "normal",
                    conversationTitle = "Casual Chat",
                    text = "Hello $i",
                    timestampMillis = i * 1000L
                ),
                prefs
            )
        }
        grouper.onNotificationPosted(
            notification(
                key = "pkg|flight",
                conversationId = "flight",
                conversationTitle = "Airlines",
                text = "Your flight gate changed and boarding starts soon",
                timestampMillis = 500L
            ),
            prefs
        )

        val snapshot = grouper.snapshot()
        assertEquals(2, snapshot.size)
        // Older time-sensitive conversation ranks ahead of newer casual chat.
        assertEquals("Airlines", snapshot[0].title)
        assertTrue(snapshot[0].importance.isPotentiallyImportant)
        assertEquals(ImportanceSource.DETERMINISTIC_RULE, snapshot[0].importance.source)

        // Casual chat respects maxHistoryPerGroup cap of 4.
        assertEquals("Casual Chat", snapshot[1].title)
        assertEquals(4, snapshot[1].messageCount)
        assertEquals("Hello 3", snapshot[1].messages.first().text)
        assertEquals("Hello 6", snapshot[1].messages.last().text)
    }

    @Test
    fun notificationRemovalHandlesSingleKeyAndMultiTurnKeyPrefixes() {
        val grouper = NotificationGrouper()
        val prefs = NotificationPrivacyPreferences(enabled = true)

        grouper.onNotificationPosted(notification(key = "sbn|10#0", conversationId = "c1", text = "First", timestampMillis = 1L), prefs)
        grouper.onNotificationPosted(notification(key = "sbn|10#1", conversationId = "c1", text = "Second", timestampMillis = 2L), prefs)
        grouper.onNotificationPosted(notification(key = "sbn|20", conversationId = "c2", text = "Keep me", timestampMillis = 3L), prefs)

        val afterRemove = grouper.onNotificationRemoved("sbn|10")
        assertEquals(1, afterRemove.size)
        assertEquals("Keep me", afterRemove.first().messages.first().text)

        val afterRemoveAll = grouper.onNotificationRemoved("sbn|20")
        assertTrue(afterRemoveAll.isEmpty())
    }

    @Test
    fun silentFilterAndPerAppExclusionsAndPurgeWork() {
        val grouper = NotificationGrouper()
        val prefs = NotificationPrivacyPreferences(
            enabled = true,
            hideSilentNotifications = true,
            excludedPackages = setOf("com.blocked.app")
        )

        assertNull(grouper.onNotificationPosted(notification(pkg = "com.blocked.app", key = "b|1"), prefs))
        assertNull(grouper.onNotificationPosted(notification(pkg = "com.silent.app", key = "s|1", isSilent = true), prefs))
        assertNotNull(grouper.onNotificationPosted(notification(pkg = "com.allowed.app", key = "a|1"), prefs))

        val purged = grouper.purgeExcludedPackages(setOf("com.allowed.app"))
        assertTrue(purged.isEmpty())
    }

    @Test
    fun summaryPresentationPreservesAiAttributionAndClearsWhenNewMessageArrives() {
        val grouper = NotificationGrouper()
        val prefs = NotificationPrivacyPreferences(enabled = true)
        val first = grouper.onNotificationPosted(notification(key = "p|1", text = "Let's meet at noon", timestampMillis = 100L), prefs)!!

        val summarized = grouper.applySummary(
            conversationKey = first.conversationKey,
            summaryText = "Alex suggested meeting at noon.",
            isAiGenerated = true,
            statusNote = "On-device summary",
            truncated = false
        )!!
        assertTrue(summarized.isSummaryAiGenerated)
        assertEquals("Alex suggested meeting at noon.", summarized.aiSummary)

        // New message clears stale summary so outdated text isn't presented as current.
        val updated = grouper.onNotificationPosted(notification(key = "p|2", text = "Actually make it 1 PM", timestampMillis = 200L), prefs)!!
        assertNull(updated.aiSummary)
        assertFalse(updated.isSummaryAiGenerated)
    }

    @Test
    fun importanceDetectorNeverClaimsAiGuessAndActionsAlwaysRequireApproval() {
        val redactedUrgent = listOf(notification(text = "URGENT", isSensitiveRedacted = true))
        val assessment = NotificationImportanceDetector.assess(redactedUrgent)
        assertFalse(assessment.isPotentiallyImportant)
        assertEquals(ImportanceSource.NONE, assessment.source)

        val grouper = NotificationGrouper()
        val group = grouper.onNotificationPosted(
            notification(hasOriginalAction = true),
            NotificationPrivacyPreferences(enabled = true)
        )!!
        val actions = NotificationActionSuggester.suggestFor(group)
        assertTrue(actions.isNotEmpty())
        assertTrue(actions.all { it.requiresApproval })
        assertTrue(actions.any { it.actionId == NotificationActionSuggester.ACTION_OPEN_ORIGINAL })
    }

    @Test
    fun compactNotificationPlacementIsSmallerThanFullActivePillAndKeepsCameraAnchor() {
        val snapshot = DisplayGeometrySnapshot(
            screenWidthPx = 1080,
            screenHeightPx = 2424,
            density = 2.625f,
            statusBarHeightPx = 132,
            cutoutRects = listOf(CutoutRect(leftPx = 490, topPx = 18, rightPx = 590, bottomPx = 118))
        )
        val idle = CutoutAwareLayoutStrategy.computeCameraAnchoredPlacement(snapshot, OverlayIslandMode.IDLE)
        val compactNotif = CutoutAwareLayoutStrategy.computeCameraAnchoredPlacement(
            snapshot = snapshot,
            mode = OverlayIslandMode.ACTIVE,
            compactNotificationIconOnly = true
        )
        val fullActive = CutoutAwareLayoutStrategy.computeCameraAnchoredPlacement(
            snapshot = snapshot,
            mode = OverlayIslandMode.ACTIVE,
            compactNotificationIconOnly = false
        )

        assertEquals(idle.maxWidthPx, idle.heightPx)
        assertTrue(compactNotif.maxWidthPx > idle.maxWidthPx)
        assertTrue(compactNotif.maxWidthPx < fullActive.maxWidthPx)
        assertEquals(idle.heightPx, compactNotif.heightPx)
        assertEquals(0, compactNotif.appliedStatusBarInsetPx)

        val event = PulseEvent.Notification(
            id = "e1",
            appName = "Messages",
            title = "New message",
            subtitle = "AI summary",
            previewRedacted = false,
            timestampMillis = 1L,
            packageName = "com.example.chat",
            isAiSummary = true,
            hasOriginalAction = true
        )
        assertTrue(event.isAiSummary)
        assertEquals("com.example.chat", event.packageName)
    }
}
