package com.pixelpulse.android.core

import com.pixelpulse.android.core.island.ActiveMediaState
import com.pixelpulse.android.core.island.IslandCompactSlots
import com.pixelpulse.android.core.island.TransientNotificationController
import com.pixelpulse.android.core.media.MediaPlaybackSnapshot
import com.pixelpulse.android.core.media.MediaSessionDiagnostics
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class IslandSimultaneousStateTest {

    private fun playingYouTubeMusic(): ActiveMediaState = ActiveMediaState(
        snapshot = MediaPlaybackSnapshot(
            packageName = "com.google.android.apps.youtube.music",
            appName = "YouTube Music",
            title = "Sample Track",
            artist = "Sample Artist",
            isPlaying = true,
            canPause = true,
            canSkipNext = true,
            canSkipPrevious = true,
            hasArtwork = true
        )
    )

    @Test
    fun notificationAppearsImmediatelyAndExpiresAfterExactlyFiveSeconds() = runTest {
        val controller = TransientNotificationController(scope = this, nowMillis = { testScheduler.currentTime })
        val media = playingYouTubeMusic()

        controller.onNotificationArrived("com.whatsapp", "WhatsApp", "conv-1")
        assertTrue(controller.state.value.isVisible)
        assertEquals("com.whatsapp", controller.state.value.current?.packageName)

        // While visible, LEFT remains media artwork and RIGHT shows WhatsApp.
        val during = IslandCompactSlots.resolve(media, controller.state.value)
        assertEquals("com.google.android.apps.youtube.music", during.leftMediaPackage)
        assertEquals("com.whatsapp", during.rightIconPackage)
        assertTrue(during.rightIsNotification)
        assertTrue(media.isActive)

        // At 4,999ms notification icon is still visible.
        advanceTimeBy(4_999L)
        runCurrent()
        assertTrue(controller.state.value.isVisible)
        assertEquals("com.whatsapp", controller.state.value.current?.packageName)

        // At 5,000ms notification expires automatically and right slot restores YouTube Music.
        advanceTimeBy(1L)
        runCurrent()
        assertFalse(controller.state.value.isVisible)
        assertNull(controller.state.value.current)

        val after = IslandCompactSlots.resolve(media, controller.state.value)
        assertEquals("com.google.android.apps.youtube.music", after.leftMediaPackage)
        assertEquals("com.google.android.apps.youtube.music", after.rightIconPackage)
        assertFalse(after.rightIsNotification)
        assertTrue(after.hasMediaPair)
    }

    @Test
    fun newerNotificationReplacesOlderTimerAndOlderTimerNeverClearsNewerIcon() = runTest {
        val controller = TransientNotificationController(scope = this, nowMillis = { testScheduler.currentTime })

        controller.onNotificationArrived("com.whatsapp", "WhatsApp", "conv-1")
        advanceTimeBy(3_000L)
        runCurrent()

        // Second notification arrives 3s in -> replaces immediately with fresh 5s timer.
        controller.onNotificationArrived("com.google.android.apps.messaging", "Messages", "conv-2")
        assertEquals("com.google.android.apps.messaging", controller.state.value.current?.packageName)

        // 2s later (5s since WhatsApp arrived), Messages MUST still be visible.
        advanceTimeBy(2_000L)
        runCurrent()
        assertTrue(controller.state.value.isVisible)
        assertEquals("com.google.android.apps.messaging", controller.state.value.current?.packageName)

        // 2,999ms more -> still visible.
        advanceTimeBy(2_999L)
        runCurrent()
        assertTrue(controller.state.value.isVisible)

        // Final 1ms (5s since Messages arrived) -> expires cleanly.
        advanceTimeBy(1L)
        runCurrent()
        assertFalse(controller.state.value.isVisible)
    }

    @Test
    fun notificationOnlyReturnsToIdleAfterFiveSeconds() = runTest {
        val controller = TransientNotificationController(scope = this, nowMillis = { testScheduler.currentTime })
        val noMedia = ActiveMediaState()

        controller.onNotificationArrived("com.whatsapp", "WhatsApp", "conv-1")
        val during = IslandCompactSlots.resolve(noMedia, controller.state.value)
        assertNull(during.leftMediaPackage)
        assertEquals("com.whatsapp", during.rightIconPackage)
        assertTrue(during.rightIsNotification)
        assertFalse(during.isIdle)

        advanceTimeBy(5_000L)
        runCurrent()
        val after = IslandCompactSlots.resolve(noMedia, controller.state.value)
        assertTrue(after.isIdle)
    }

    @Test
    fun removingNotificationDoesNotAffectActiveMediaAndBurstCoalescesCleanly() = runTest {
        val controller = TransientNotificationController(scope = this, nowMillis = { testScheduler.currentTime })
        val media = playingYouTubeMusic()

        repeat(5) {
            controller.onNotificationArrived("com.whatsapp", "WhatsApp", "conv-1")
            advanceTimeBy(200L)
        }
        assertEquals("com.whatsapp", controller.state.value.current?.packageName)
        assertTrue(controller.state.value.queue.isEmpty())

        controller.removeByConversationKey("conv-1")
        assertNull(controller.state.value.current)

        val resolved = IslandCompactSlots.resolve(media, controller.state.value)
        assertEquals("com.google.android.apps.youtube.music", resolved.leftMediaPackage)
        assertEquals("com.google.android.apps.youtube.music", resolved.rightIconPackage)
        assertFalse(resolved.rightIsNotification)
    }

    @Test
    fun mediaSessionDiagnosticsPrintsPermissionAndListenerState() {
        val diag = MediaSessionDiagnostics(
            selectedPackage = "com.google.android.apps.youtube.music",
            selectedAppName = "YouTube Music",
            notificationAccessGranted = true,
            listenerConnected = true,
            controllerConnected = true,
            playbackStateLabel = "PLAYING",
            playbackStateCode = 3,
            supportedActions = listOf("PREVIOUS", "PAUSE", "NEXT"),
            lastDispatchResult = "READY",
            lastFailureReason = null
        )
        val text = diag.formatPlainText()
        assertNotNull(text)
        assertTrue(text.contains("Notification access granted: true"))
        assertTrue(text.contains("Notification listener connected: true"))
        assertTrue(text.contains("Dispatch result: READY"))
        assertTrue(text.contains("Failure reason: none"))
    }
}
