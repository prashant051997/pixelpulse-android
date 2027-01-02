package com.pixelpulse.android.island

import android.app.Application
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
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
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w412dp-h915dp-xxhdpi")
class OverlayMediaAndTapTest {

    private fun sampleYouTubeEvent(
        title: String = "Secret Song Title Never Logged",
        isPlaying: Boolean = true,
        canPlay: Boolean = true,
        canPause: Boolean = true,
        canSkipNext: Boolean = true,
        canSkipPrevious: Boolean = true
    ): PulseEvent.Media = PulseEvent.Media(
        id = "live-media",
        title = title,
        subtitle = "Channel Name",
        artist = "Channel Name",
        isPlaying = isPlaying,
        progressFraction = 0.5f,
        timestampMillis = 1234L,
        source = PulseEventSource.SYSTEM_PUBLIC_API,
        packageName = "com.google.android.youtube",
        appName = "YouTube",
        canPlay = canPlay,
        canPause = canPause,
        canSkipNext = canSkipNext,
        canSkipPrevious = canSkipPrevious,
        hasSessionActivity = true
    )

    private fun callPrivateBuildMinimalPillView(controller: OverlayController): LinearLayout {
        val method = OverlayController::class.java.getDeclaredMethod("buildMinimalPillView")
        method.isAccessible = true
        return method.invoke(controller) as LinearLayout
    }

    private fun callPrivateApplyModeAndStyle(
        controller: OverlayController,
        view: LinearLayout,
        mode: OverlayIslandMode,
        event: PulseEvent?
    ) {
        val geometry = DisplayGeometrySnapshot(
            screenWidthPx = 1080,
            screenHeightPx = 2424,
            statusBarHeightPx = 136,
            density = 2.625f,
            cutoutRects = listOf(CutoutRect(485, 0, 595, 173)),
            isLandscape = false
        )
        val placement = CutoutAwareLayoutStrategy.computeCameraAnchoredPlacement(
            snapshot = geometry,
            mode = mode,
            compactMediaCutoutPair = mode == OverlayIslandMode.ACTIVE && event is PulseEvent.Media,
            expandedHeightDp = if (mode == OverlayIslandMode.EXPANDED && event is PulseEvent.Media) 108f else 78f
        )
        val method = OverlayController::class.java.getDeclaredMethod(
            "applyModeAndStyle",
            LinearLayout::class.java,
            OverlayIslandMode::class.java,
            com.pixelpulse.android.core.layout.OverlayPlacement::class.java,
            PulseEvent::class.java
        )
        method.isAccessible = true
        method.invoke(controller, view, mode, placement, event)
    }

    private fun setPrivateField(controller: OverlayController, name: String, value: Any?) {
        val field = OverlayController::class.java.getDeclaredField(name)
        field.isAccessible = true
        field.set(controller, value)
    }

    private fun getPrivateField(controller: OverlayController, name: String): Any? {
        val field = OverlayController::class.java.getDeclaredField(name)
        field.isAccessible = true
        return field.get(controller)
    }

    @Test
    fun compactMediaShowsOnlyThumbnailLeftCameraCenterAndAppIconRight() {
        val appContext = ApplicationProvider.getApplicationContext<Application>()
        val controller = OverlayController(appContext)
        val root = callPrivateBuildMinimalPillView(controller)
        val art = Bitmap.createBitmap(32, 32, Bitmap.Config.ARGB_8888)

        controller.updateMediaArtwork(art)
        val event = sampleYouTubeEvent()
        setPrivateField(controller, "lastEvent", event)
        setPrivateField(controller, "lastExpanded", false)
        callPrivateApplyModeAndStyle(controller, root, OverlayIslandMode.ACTIVE, event)

        val compactRow = getPrivateField(controller, "compactMediaRow") as LinearLayout
        val expandedRow = getPrivateField(controller, "expandedMediaRow") as LinearLayout
        val titleView = getPrivateField(controller, "titleView") as TextView
        val subtitleView = getPrivateField(controller, "subtitleView") as TextView
        val notifIcon = getPrivateField(controller, "appIconView") as ImageView
        val mediaArtView = getPrivateField(controller, "mediaArtworkView") as ImageView
        val cameraSpacer = getPrivateField(controller, "mediaCameraSpacer") as View
        val mediaAppIconView = getPrivateField(controller, "mediaAppIconView") as ImageView

        assertEquals(View.VISIBLE, compactRow.visibility)
        assertEquals(View.GONE, expandedRow.visibility)
        assertEquals(View.GONE, titleView.visibility)
        assertEquals(View.GONE, subtitleView.visibility)
        assertEquals(View.GONE, notifIcon.visibility)

        // Strict left-to-right ordering: artwork, camera spacer, app icon.
        assertEquals(3, compactRow.childCount)
        assertSame(mediaArtView, compactRow.getChildAt(0))
        assertSame(cameraSpacer, compactRow.getChildAt(1))
        assertSame(mediaAppIconView, compactRow.getChildAt(2))
        assertFalse(cameraSpacer.isClickable)
        assertTrue(mediaArtView.isClickable)
        assertTrue(mediaAppIconView.isClickable)

        // Spacer must preserve symmetric margins matching layout math.
        val spacerParams = cameraSpacer.layoutParams as LinearLayout.LayoutParams
        assertEquals(spacerParams.marginStart, spacerParams.marginEnd)
        assertTrue(spacerParams.marginStart > 0)

        // Artwork bitmap is bound on left slot.
        val boundDrawable = mediaArtView.drawable as? BitmapDrawable
        assertNotNull(boundDrawable)
        assertSame(art, boundDrawable?.bitmap)
    }

    @Test
    fun missingArtworkFallsBackToAppIconDrawableWithoutCrashing() {
        val appContext = ApplicationProvider.getApplicationContext<Application>()
        val controller = OverlayController(appContext)
        val root = callPrivateBuildMinimalPillView(controller)

        controller.updateMediaArtwork(null)
        val event = sampleYouTubeEvent()
        callPrivateApplyModeAndStyle(controller, root, OverlayIslandMode.ACTIVE, event)

        val mediaArtView = getPrivateField(controller, "mediaArtworkView") as ImageView
        val mediaAppIconView = getPrivateField(controller, "mediaAppIconView") as ImageView
        assertNotNull(mediaArtView.drawable)
        assertNotNull(mediaAppIconView.drawable)
    }

    @Test
    fun expandedMediaDisplaysMetadataAndOnlyAdvertisedControls() {
        val appContext = ApplicationProvider.getApplicationContext<Application>()
        val controller = OverlayController(appContext)
        val root = callPrivateBuildMinimalPillView(controller)
        val art = Bitmap.createBitmap(48, 48, Bitmap.Config.ARGB_8888)
        controller.updateMediaArtwork(art)

        val event = sampleYouTubeEvent(
            title = "Pixel 10 Review",
            isPlaying = true,
            canPlay = false,
            canPause = true,
            canSkipNext = true,
            canSkipPrevious = false
        )
        callPrivateApplyModeAndStyle(controller, root, OverlayIslandMode.EXPANDED, event)

        val compactRow = getPrivateField(controller, "compactMediaRow") as LinearLayout
        val expandedRow = getPrivateField(controller, "expandedMediaRow") as LinearLayout
        val titleView = getPrivateField(controller, "expandedMediaTitleView") as TextView
        val artistView = getPrivateField(controller, "expandedMediaArtistView") as TextView
        val prevBtn = getPrivateField(controller, "prevButton") as ImageButton
        val playPauseBtn = getPrivateField(controller, "playPauseButton") as ImageButton
        val nextBtn = getPrivateField(controller, "nextButton") as ImageButton

        assertEquals(View.GONE, compactRow.visibility)
        assertEquals(View.VISIBLE, expandedRow.visibility)
        assertEquals("Pixel 10 Review", titleView.text.toString())
        assertEquals("Channel Name", artistView.text.toString())
        assertEquals(View.GONE, prevBtn.visibility)
        assertEquals(View.VISIBLE, playPauseBtn.visibility)
        assertEquals(View.VISIBLE, nextBtn.visibility)
    }

    @Test
    fun childControlsAndCompactTapDispatchCallbacksAndLogPrivacySafeDiagnostics() {
        val appContext = ApplicationProvider.getApplicationContext<Application>()
        val controller = OverlayController(appContext)
        val openedTargets = mutableListOf<String>()
        val mediaActions = mutableListOf<MediaControlAction>()
        val expandedChanges = mutableListOf<Boolean>()

        controller.setInteractionCallbacks(object : OverlayInteractionCallbacks {
            override fun onSetExpanded(expanded: Boolean) {
                expandedChanges.add(expanded)
            }

            override fun onOpenMediaApp(target: String) {
                openedTargets.add(target)
            }

            override fun onMediaControl(action: MediaControlAction) {
                mediaActions.add(action)
            }
        })

        val root = callPrivateBuildMinimalPillView(controller)
        val event = sampleYouTubeEvent(title = "Private Track Title XYZ", isPlaying = true)
        setPrivateField(controller, "lastEvent", event)
        setPrivateField(controller, "lastExpanded", false)
        callPrivateApplyModeAndStyle(controller, root, OverlayIslandMode.ACTIVE, event)

        val mediaArtView = getPrivateField(controller, "mediaArtworkView") as ImageView
        val mediaAppIconView = getPrivateField(controller, "mediaAppIconView") as ImageView
        val prevBtn = getPrivateField(controller, "prevButton") as ImageButton
        val playPauseBtn = getPrivateField(controller, "playPauseButton") as ImageButton
        val nextBtn = getPrivateField(controller, "nextButton") as ImageButton

        mediaArtView.performClick()
        mediaAppIconView.performClick()
        prevBtn.performClick()
        playPauseBtn.performClick()
        nextBtn.performClick()

        assertEquals(listOf("MEDIA_ARTWORK", "MEDIA_APP_ICON"), openedTargets)
        assertEquals(
            listOf(MediaControlAction.PREVIOUS, MediaControlAction.PAUSE, MediaControlAction.NEXT),
            mediaActions
        )

        // Dispatch real ACTION_DOWN + ACTION_UP tap on compact root container.
        val now = SystemClock.uptimeMillis()
        val down = MotionEvent.obtain(now, now, MotionEvent.ACTION_DOWN, 10f, 10f, 0)
        val up = MotionEvent.obtain(now, now + 40L, MotionEvent.ACTION_UP, 10f, 10f, 0)
        assertTrue(root.dispatchTouchEvent(down))
        root.dispatchTouchEvent(up)
        down.recycle()
        up.recycle()

        assertEquals(listOf(true), expandedChanges)
        val diag = requireNotNull(controller.lastTapDiagnostics.value)
        assertTrue(diag.tapReceived)
        assertEquals("COMPACT_MEDIA_PILL", diag.targetResolved)
        assertEquals("EXPAND", diag.actionDispatched)
        assertEquals("DISPATCHED", diag.actionResult)
        assertNull(diag.failureReason)
        // Must NEVER leak song title or channel name.
        assertFalse(diag.formatPlainText().contains("Private Track Title"))
        assertFalse(diag.formatPlainText().contains("Channel Name"))
    }

    @Test
    fun activeMediaSessionMonitorStopClearsSessionArtworkAndRouterEvent() {
        val appContext = ApplicationProvider.getApplicationContext<Application>()
        val router = EventRouter()
        val monitor = ActiveMediaSessionMonitor(appContext, router)

        router.submit(sampleYouTubeEvent().copy(id = ActiveMediaSessionMonitor.LIVE_MEDIA_EVENT_ID))
        assertNotNull(router.state.value.activeEvent)

        monitor.stop()
        assertNull(monitor.activeSession.value)
        assertNull(monitor.activeArtwork.value)
        assertNull(router.state.value.activeEvent)
    }
}
