package com.pixelpulse.android.island

import android.app.Application
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.os.SystemClock
import android.provider.Settings
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import androidx.test.core.app.ApplicationProvider
import com.pixelpulse.android.core.events.EventRouter
import com.pixelpulse.android.core.events.PulseEvent
import com.pixelpulse.android.core.island.ActiveMediaState
import com.pixelpulse.android.core.island.TransientNotificationItem
import com.pixelpulse.android.core.island.TransientNotificationState
import com.pixelpulse.android.core.layout.CutoutAwareLayoutStrategy
import com.pixelpulse.android.core.layout.CutoutRect
import com.pixelpulse.android.core.layout.DisplayGeometrySnapshot
import com.pixelpulse.android.core.layout.OverlayIslandMode
import com.pixelpulse.android.core.media.MediaControlAction
import com.pixelpulse.android.core.media.MediaPlaybackSnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w412dp-h915dp-xxhdpi")
class OverlaySimultaneousAndPermissionTest {

    private fun sampleMusicState(): ActiveMediaState = ActiveMediaState(
        snapshot = MediaPlaybackSnapshot(
            packageName = "com.google.android.apps.youtube.music",
            appName = "YouTube Music",
            title = "Track Title",
            artist = "Artist Name",
            isPlaying = true,
            canPlay = false,
            canPause = true,
            canSkipNext = true,
            canSkipPrevious = true,
            hasArtwork = true
        )
    )

    private fun buildRoot(controller: OverlayController): LinearLayout {
        val m = OverlayController::class.java.getDeclaredMethod("buildMinimalPillView")
        m.isAccessible = true
        return m.invoke(controller) as LinearLayout
    }

    private fun resolveEffective(controller: OverlayController): PulseEvent? {
        val m = OverlayController::class.java.getDeclaredMethod("resolveEffectiveEvent")
        m.isAccessible = true
        return m.invoke(controller) as PulseEvent?
    }

    private fun applyMode(controller: OverlayController, view: LinearLayout, mode: OverlayIslandMode, event: PulseEvent?) {
        val geo = DisplayGeometrySnapshot(
            screenWidthPx = 1080,
            screenHeightPx = 2424,
            statusBarHeightPx = 136,
            density = 2.625f,
            cutoutRects = listOf(CutoutRect(485, 0, 595, 173))
        )
        val placement = CutoutAwareLayoutStrategy.computeCameraAnchoredPlacement(
            snapshot = geo,
            mode = mode,
            compactMediaCutoutPair = mode == OverlayIslandMode.ACTIVE && event is PulseEvent.Media,
            expandedHeightDp = if (mode == OverlayIslandMode.EXPANDED && event is PulseEvent.Media) 112f else 78f
        )
        val m = OverlayController::class.java.getDeclaredMethod(
            "applyModeAndStyle",
            LinearLayout::class.java,
            OverlayIslandMode::class.java,
            com.pixelpulse.android.core.layout.OverlayPlacement::class.java,
            PulseEvent::class.java
        )
        m.isAccessible = true
        m.invoke(controller, view, mode, placement, event)
    }

    private fun setField(controller: OverlayController, name: String, value: Any?) {
        val f = OverlayController::class.java.getDeclaredField(name)
        f.isAccessible = true
        f.set(controller, value)
    }

    private fun getField(controller: OverlayController, name: String): Any? {
        val f = OverlayController::class.java.getDeclaredField(name)
        f.isAccessible = true
        return f.get(controller)
    }

    @Test
    fun dispatchTouchEventImmediatelyRecordsActionDownAndUpCounts() {
        val appContext = ApplicationProvider.getApplicationContext<Application>()
        val controller = OverlayController(appContext)
        val root = buildRoot(controller)
        val media = sampleMusicState()
        setField(controller, "activeMediaState", media)
        val eff = resolveEffective(controller)
        applyMode(controller, root, OverlayIslandMode.ACTIVE, eff)

        val now = SystemClock.uptimeMillis()
        val down = MotionEvent.obtain(now, now, MotionEvent.ACTION_DOWN, 12f, 12f, 0)
        val up = MotionEvent.obtain(now, now + 30L, MotionEvent.ACTION_UP, 12f, 12f, 0)
        assertTrue(root.dispatchTouchEvent(down))
        assertTrue(root.dispatchTouchEvent(up))
        down.recycle()
        up.recycle()

        val diag = requireNotNull(controller.lastTapDiagnostics.value)
        assertTrue(diag.actionDownReceived)
        assertTrue(diag.actionUpReceived)
        assertEquals(1, diag.dispatchDownCount)
        assertEquals(1, diag.dispatchUpCount)
        assertEquals("EXPAND", diag.actionDispatched)
        assertTrue(diag.formatPlainText().contains("ACTION_DOWN received: true (count=1)"))
        assertTrue(diag.formatPlainText().contains("ACTION_UP received: true (count=1)"))
    }

    @Test
    fun simultaneousMediaAndTransientNotificationKeepsArtworkLeftAndRestoresMediaIconRight() {
        val appContext = ApplicationProvider.getApplicationContext<Application>()
        val controller = OverlayController(appContext)
        val root = buildRoot(controller)
        val artwork = Bitmap.createBitmap(32, 32, Bitmap.Config.ARGB_8888)
        controller.updateMediaArtwork(artwork)

        val media = sampleMusicState()
        val notif = TransientNotificationState(
            current = TransientNotificationItem(
                packageName = "com.whatsapp",
                appName = "WhatsApp",
                conversationKey = "wa-1",
                token = 1L,
                shownAtMillis = 1000L,
                expiresAtMillis = 6000L
            )
        )

        // While notification is active: LEFT stays artwork, RIGHT shows WhatsApp.
        setField(controller, "activeMediaState", media)
        setField(controller, "transientNotificationState", notif)
        applyMode(controller, root, OverlayIslandMode.ACTIVE, resolveEffective(controller))

        val leftArt = getField(controller, "mediaArtworkView") as ImageView
        val rightIcon = getField(controller, "mediaAppIconView") as ImageView
        val compactRow = getField(controller, "compactMediaRow") as LinearLayout
        assertEquals(View.VISIBLE, compactRow.visibility)
        assertSame(artwork, (leftArt.drawable as? BitmapDrawable)?.bitmap)
        assertEquals("Notification from WhatsApp", rightIcon.contentDescription.toString())

        // After 5-second expiry: RIGHT restores YouTube Music, LEFT artwork remains visible.
        setField(controller, "transientNotificationState", TransientNotificationState())
        applyMode(controller, root, OverlayIslandMode.ACTIVE, resolveEffective(controller))
        assertSame(artwork, (leftArt.drawable as? BitmapDrawable)?.bitmap)
        assertEquals("Open YouTube Music", rightIcon.contentDescription.toString())
    }

    @Test
    fun windowLayoutParamsPreserveTouchabilityAndOutsidePassThrough() {
        val appContext = ApplicationProvider.getApplicationContext<Application>()
        val controller = OverlayController(appContext)
        val placement = requireNotNull(controller.state.value.lastPlacement)
        val params = controller.buildWindowLayoutParamsForInspection(placement)

        assertEquals("PixelPulseIsland", params.title.toString())
        assertEquals(0, params.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE)
        assertTrue((params.flags and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE) != 0)
        assertTrue((params.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL) != 0)
    }

    @Test
    fun notificationAccessRevocationAndRestorationClearStalePermissionDenied() {
        val appContext = ApplicationProvider.getApplicationContext<Application>()
        val router = EventRouter()
        val monitor = ActiveMediaSessionMonitor(appContext, router)

        // Revoked -> reports PERMISSION_DENIED truthfully.
        Settings.Secure.putString(appContext.contentResolver, "enabled_notification_listeners", "")
        assertFalse(NotificationAccessHelper.isGranted(appContext))
        monitor.startIfPermitted()
        assertEquals("PERMISSION_DENIED", monitor.mediaDiagnostics.value.lastDispatchResult)
        assertEquals("NOTIFICATION_ACCESS_NOT_GRANTED", monitor.mediaDiagnostics.value.lastFailureReason)
        assertFalse(monitor.sendControl(MediaControlAction.PLAY))

        // Restored via Settings.Secure -> clears stale PERMISSION_DENIED immediately.
        val component = "${appContext.packageName}/${PulseNotificationListenerService::class.java.name}"
        Settings.Secure.putString(appContext.contentResolver, "enabled_notification_listeners", component)
        assertTrue(NotificationAccessHelper.isGranted(appContext))
        monitor.startIfPermitted()
        assertTrue(monitor.mediaDiagnostics.value.notificationAccessGranted)
        assertFalse(monitor.mediaDiagnostics.value.lastFailureReason == "NOTIFICATION_ACCESS_NOT_GRANTED")
        assertNotNull(monitor.mediaDiagnostics.value.formatPlainText())
    }

    @Test
    fun compactToExpandedToCompactKeepsMediaControlsIndependentlyClickable() {
        val appContext = ApplicationProvider.getApplicationContext<Application>()
        val controller = OverlayController(appContext)
        val actions = mutableListOf<MediaControlAction>()
        val expandedStates = mutableListOf<Boolean>()
        controller.setInteractionCallbacks(object : OverlayInteractionCallbacks {
            override fun onSetExpanded(expanded: Boolean) { expandedStates.add(expanded) }
            override fun onMediaControl(action: MediaControlAction) { actions.add(action) }
        })

        val root = buildRoot(controller)
        setField(controller, "activeMediaState", sampleMusicState())
        setField(controller, "lastExpanded", false)
        applyMode(controller, root, OverlayIslandMode.ACTIVE, resolveEffective(controller))

        // Expand via compact tap.
        val now = SystemClock.uptimeMillis()
        val down = MotionEvent.obtain(now, now, MotionEvent.ACTION_DOWN, 10f, 10f, 0)
        val up = MotionEvent.obtain(now, now + 25L, MotionEvent.ACTION_UP, 10f, 10f, 0)
        root.dispatchTouchEvent(down)
        root.dispatchTouchEvent(up)
        down.recycle()
        up.recycle()
        assertEquals(listOf(true), expandedStates)

        // Expanded playback controls remain clickable.
        applyMode(controller, root, OverlayIslandMode.EXPANDED, resolveEffective(controller))
        (getField(controller, "playPauseButton") as ImageButton).performClick()
        assertEquals(listOf(MediaControlAction.PAUSE), actions)

        // Collapse via header click.
        val expRow = getField(controller, "expandedMediaRow") as LinearLayout
        expRow.getChildAt(1).performClick()
        assertEquals(listOf(true, false), expandedStates)
    }
}
