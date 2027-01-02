package com.pixelpulse.android.island

import android.app.Application
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import androidx.test.core.app.ApplicationProvider
import com.pixelpulse.android.core.events.EventRouter
import com.pixelpulse.android.core.events.PulseEvent
import com.pixelpulse.android.core.events.PulseEventSource
import com.pixelpulse.android.core.layout.CutoutAwareLayoutStrategy
import com.pixelpulse.android.core.layout.CutoutRect
import com.pixelpulse.android.core.layout.DisplayGeometrySnapshot
import com.pixelpulse.android.core.layout.OverlayIslandMode
import com.pixelpulse.android.core.media.MediaControlAction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w412dp-h915dp-xxhdpi")
class OverlayTouchAndMediaControlTest {

    private fun sampleMediaEvent(
        canPlay: Boolean = true,
        canPause: Boolean = true,
        canSkipNext: Boolean = false,
        canSkipPrevious: Boolean = false,
        isPlaying: Boolean = true
    ): PulseEvent.Media = PulseEvent.Media(
        id = ActiveMediaSessionMonitor.LIVE_MEDIA_EVENT_ID,
        title = "Hidden Track Name",
        subtitle = "Hidden Channel",
        artist = "Hidden Channel",
        isPlaying = isPlaying,
        progressFraction = 0.25f,
        timestampMillis = 1000L,
        source = PulseEventSource.SYSTEM_PUBLIC_API,
        packageName = "com.google.android.youtube",
        appName = "YouTube",
        canPlay = canPlay,
        canPause = canPause,
        canSkipNext = canSkipNext,
        canSkipPrevious = canSkipPrevious,
        hasSessionActivity = true
    )

    private fun buildRoot(controller: OverlayController): LinearLayout {
        val m = OverlayController::class.java.getDeclaredMethod("buildMinimalPillView")
        m.isAccessible = true
        return m.invoke(controller) as LinearLayout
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
    fun compactTapExpandsImmediatelyWithSmallBezelDriftAndRecordsEveryStage() {
        val appContext = ApplicationProvider.getApplicationContext<Application>()
        val controller = OverlayController(appContext)
        val expandedEvents = mutableListOf<Boolean>()
        controller.setInteractionCallbacks(object : OverlayInteractionCallbacks {
            override fun onSetExpanded(expanded: Boolean) {
                expandedEvents.add(expanded)
            }
        })

        val root = buildRoot(controller)
        val media = sampleMediaEvent()
        setField(controller, "lastEvent", media)
        setField(controller, "lastExpanded", false)
        applyMode(controller, root, OverlayIslandMode.ACTIVE, media)

        val now = SystemClock.uptimeMillis()
        val down = MotionEvent.obtain(now, now, MotionEvent.ACTION_DOWN, 50f, 10f, 0)
        val slightMove = MotionEvent.obtain(now, now + 15L, MotionEvent.ACTION_MOVE, 58f, 16f, 0)
        val up = MotionEvent.obtain(now, now + 35L, MotionEvent.ACTION_UP, 58f, 16f, 0)

        assertFalse(root.onInterceptTouchEvent(down))
        assertTrue(root.onTouchEvent(down))
        root.onTouchEvent(slightMove)
        assertTrue(root.onTouchEvent(up))

        down.recycle()
        slightMove.recycle()
        up.recycle()

        assertEquals(listOf(true), expandedEvents)
        assertEquals(true, getField(controller, "lastExpanded"))
        val diag = requireNotNull(controller.lastTapDiagnostics.value)
        assertTrue(diag.actionDownReceived)
        assertTrue(diag.actionUpReceived)
        assertTrue(diag.tapRecognized)
        assertTrue(diag.callbackInvoked)
        assertTrue(diag.stateUpdated)
        assertEquals("EXPAND", diag.actionDispatched)
        assertEquals("ACTION_UP_TAP", diag.touchEventStage)
    }

    @Test
    fun expandedHeaderClickCollapsesAndSwipeDismisses() {
        val appContext = ApplicationProvider.getApplicationContext<Application>()
        val controller = OverlayController(appContext)
        val expandedChanges = mutableListOf<Boolean>()
        val dismissed = mutableListOf<String>()
        controller.setInteractionCallbacks(object : OverlayInteractionCallbacks {
            override fun onSetExpanded(expanded: Boolean) {
                expandedChanges.add(expanded)
            }
            override fun onDismissEvent(eventId: String) {
                dismissed.add(eventId)
            }
        })

        val root = buildRoot(controller)
        val media = sampleMediaEvent()
        setField(controller, "lastEvent", media)
        setField(controller, "lastExpanded", true)
        applyMode(controller, root, OverlayIslandMode.EXPANDED, media)

        val expRow = getField(controller, "expandedMediaRow") as LinearLayout
        val headerCol = expRow.getChildAt(1)
        headerCol.performClick()

        assertEquals(listOf(false), expandedChanges)
        assertEquals(false, getField(controller, "lastExpanded"))
        assertEquals("HEADER_CLICK", controller.lastTapDiagnostics.value?.touchEventStage)

        // Horizontal swipe dismisses active event.
        val now = SystemClock.uptimeMillis()
        val down = MotionEvent.obtain(now, now, MotionEvent.ACTION_DOWN, 100f, 20f, 0)
        val move = MotionEvent.obtain(now, now + 20L, MotionEvent.ACTION_MOVE, 240f, 22f, 0)
        val up = MotionEvent.obtain(now, now + 40L, MotionEvent.ACTION_UP, 240f, 22f, 0)
        assertFalse(root.onInterceptTouchEvent(down))
        assertTrue(root.onInterceptTouchEvent(move))
        assertTrue(root.onTouchEvent(down))
        root.onTouchEvent(up)
        down.recycle()
        move.recycle()
        up.recycle()

        assertEquals(listOf(ActiveMediaSessionMonitor.LIVE_MEDIA_EVENT_ID), dismissed)
    }

    @Test
    fun parentDoesNotStealChildMediaButtonClicksAndHidesUnsupportedControls() {
        val appContext = ApplicationProvider.getApplicationContext<Application>()
        val controller = OverlayController(appContext)
        val actions = mutableListOf<MediaControlAction>()
        controller.setInteractionCallbacks(object : OverlayInteractionCallbacks {
            override fun onMediaControl(action: MediaControlAction) {
                actions.add(action)
            }
        })

        val root = buildRoot(controller)
        val media = sampleMediaEvent(
            canPlay = false,
            canPause = true,
            canSkipNext = false,
            canSkipPrevious = false,
            isPlaying = true
        )
        setField(controller, "lastEvent", media)
        setField(controller, "lastExpanded", true)
        applyMode(controller, root, OverlayIslandMode.EXPANDED, media)

        val prevBtn = getField(controller, "prevButton") as ImageButton
        val playPauseBtn = getField(controller, "playPauseButton") as ImageButton
        val nextBtn = getField(controller, "nextButton") as ImageButton

        // Unsupported prev/next controls must stay hidden.
        assertEquals(View.GONE, prevBtn.visibility)
        assertEquals(View.GONE, nextBtn.visibility)
        assertEquals(View.VISIBLE, playPauseBtn.visibility)
        assertTrue(playPauseBtn.layoutParams.width >= 44)
        assertTrue(playPauseBtn.layoutParams.height >= 44)

        // Small jitter on child button does NOT cause parent interception.
        val now = SystemClock.uptimeMillis()
        val down = MotionEvent.obtain(now, now, MotionEvent.ACTION_DOWN, 20f, 20f, 0)
        val smallJitter = MotionEvent.obtain(now, now + 10L, MotionEvent.ACTION_MOVE, 24f, 22f, 0)
        assertFalse(root.onInterceptTouchEvent(down))
        assertFalse(root.onInterceptTouchEvent(smallJitter))
        down.recycle()
        smallJitter.recycle()

        playPauseBtn.performClick()
        assertEquals(listOf(MediaControlAction.PAUSE), actions)
    }

    @Test
    fun windowLayoutParamsKeepOutsideTouchPassThroughEnabled() {
        val appContext = ApplicationProvider.getApplicationContext<Application>()
        val controller = OverlayController(appContext)
        val placement = requireNotNull(controller.state.value.lastPlacement)
        val params = controller.buildWindowLayoutParamsForInspection(placement)

        assertTrue((params.flags and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE) != 0)
        assertTrue((params.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL) != 0)
        assertEquals(WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, params.type)
    }

    @Test
    fun disconnectedMediaControllerNeverSimulatesSuccessAndRecordsDiagnostics() {
        val appContext = ApplicationProvider.getApplicationContext<Application>()
        val router = EventRouter()
        val monitor = ActiveMediaSessionMonitor(appContext, router)

        val dispatched = monitor.sendControl(MediaControlAction.PLAY)
        assertFalse(dispatched)

        val diag = monitor.mediaDiagnostics.value
        assertFalse(diag.controllerConnected)
        assertEquals("PLAY", diag.lastClickedAction)
        assertEquals("FAILED", diag.lastDispatchResult)
        assertEquals("NO_ACTIVE_CONTROLLER", diag.lastFailureReason)
        assertNull(monitor.activeSession.value)
        assertNotNull(diag.formatPlainText())
    }
}
