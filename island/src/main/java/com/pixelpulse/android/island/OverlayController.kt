package com.pixelpulse.android.island

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Outline
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewOutlineProvider
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.graphics.toColorInt
import com.pixelpulse.android.core.appearance.AppearancePreferences
import com.pixelpulse.android.core.appearance.IslandAnimationStyle
import com.pixelpulse.android.core.appearance.IslandSurfaceStyle
import com.pixelpulse.android.core.events.PulseEvent
import com.pixelpulse.android.core.island.ActiveMediaState
import com.pixelpulse.android.core.island.IslandCompactSlots
import com.pixelpulse.android.core.island.IslandExpansionState
import com.pixelpulse.android.core.island.TransientNotificationState
import com.pixelpulse.android.core.layout.CameraAlignmentDiagnostics
import com.pixelpulse.android.core.layout.CutoutAwareLayoutStrategy
import com.pixelpulse.android.core.layout.CutoutRect
import com.pixelpulse.android.core.layout.IslandTapDiagnostics
import com.pixelpulse.android.core.layout.OverlayIslandMode
import com.pixelpulse.android.core.layout.OverlayPlacement
import com.pixelpulse.android.core.logging.PrivacyLogger
import com.pixelpulse.android.core.media.MediaControlAction
import com.pixelpulse.android.core.notifications.NotificationOpenSource
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Accurate user-facing activation states.
 * Never reports ENABLED when the underlying Android overlay permission is denied.
 */
enum class OverlayActivationState(val label: String) {
    ENABLED("Enabled"),
    NEEDS_PERMISSION("Needs permission"),
    DISABLED("Disabled"),
    NOT_SUPPORTED("Not supported")
}

data class OverlayRuntimeState(
    val masterSwitchEnabled: Boolean = false,
    val isOverlayShowing: Boolean = false,
    val hasPermission: Boolean = false,
    val isSupported: Boolean = true,
    val activationState: OverlayActivationState = OverlayActivationState.DISABLED,
    val lastPlacement: OverlayPlacement? = null,
    val diagnostics: CameraAlignmentDiagnostics? = null,
    val statusMessage: String = "Off until you turn it on.",
    val technicalStatus: String = "WindowManager overlay detached."
)

/**
 * Callbacks invoked when the user interacts directly with the floating overlay.
 */
interface OverlayInteractionCallbacks {
    fun onSetExpanded(expanded: Boolean) {}
    fun onDismissEvent(eventId: String) {}
    fun onOpenNotification(
        conversationKey: String,
        source: NotificationOpenSource = NotificationOpenSource.OVERLAY_EXPANDED_TAP
    ) {}
    fun onOpenMediaApp(target: String = "MEDIA_APP_ICON") {}
    fun onMediaControl(action: MediaControlAction) {}
    fun onOpenApp() {}
}

/**
 * Safe, camera-anchored WindowManager overlay controller.
 *
 * Layout invariants:
 * - Full-screen `(0, 0)` display geometry with `Gravity.TOP | Gravity.START`,
 *   `LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS` (API 30+), and `fitInsetsTypes = 0`.
 * - IDLE: strictly circular (`width == height`) AMOLED-black camera ring.
 * - COMPACT MEDIA: thumbnail artwork LEFT of camera, actual app icon RIGHT of camera,
 *   camera aperture completely unobstructed — ZERO text, waveform, or progress bar.
 * - COMPACT NOTIFICATION: one small originating app icon beside the camera, zero text.
 * - EXPANDED MEDIA: artwork, title, artist/channel, and advertised MediaController controls.
 *
 * Touch invariants:
 * - Uses `onSingleTapUp` (no 300ms `onSingleTapConfirmed` drop).
 * - Every interactive child control handles its own click events (`isClickable = true`).
 * - Outside touches pass straight through via `FLAG_NOT_FOCUSABLE | FLAG_NOT_TOUCH_MODAL`.
 * - Records privacy-safe [IslandTapDiagnostics] (zero song titles, senders, or message text).
 */
class OverlayController(
    private val context: Context
) {
    private val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as? WindowManager

    // Declare all mutable backing fields BEFORE _state because initialState() runs immediately
    // and invokes buildDiagnosticsSnapshot(), which reads currentAppearance.
    private var overlayView: LinearLayout? = null
    private var compactMediaRow: LinearLayout? = null
    private var mediaArtworkView: ImageView? = null
    private var mediaCameraSpacer: View? = null
    private var mediaAppIconView: ImageView? = null
    private var expandedMediaRow: LinearLayout? = null
    private var expandedArtworkView: ImageView? = null
    private var expandedMediaTitleView: TextView? = null
    private var expandedMediaArtistView: TextView? = null
    private var prevButton: ImageButton? = null
    private var playPauseButton: ImageButton? = null
    private var nextButton: ImageButton? = null
    private var appIconView: ImageView? = null
    private var titleView: TextView? = null
    private var subtitleView: TextView? = null

    private var lastEvent: PulseEvent? = null
    private var lastExpanded: Boolean = false
    private var activeMediaState: ActiveMediaState = ActiveMediaState()
    private var transientNotificationState: TransientNotificationState = TransientNotificationState()
    private var expansionState: IslandExpansionState = IslandExpansionState()
    private var dispatchDownCount: Int = 0
    private var dispatchUpCount: Int = 0
    private var currentMediaArtwork: Bitmap? = null
    private var currentAppearance: AppearancePreferences = AppearancePreferences()
    private var sizeAnimator: ValueAnimator? = null
    private var interactionCallbacks: OverlayInteractionCallbacks = object : OverlayInteractionCallbacks {}

    private val _state = MutableStateFlow(initialState())
    val state: StateFlow<OverlayRuntimeState> = _state.asStateFlow()

    private val _lastTapDiagnostics = MutableStateFlow<IslandTapDiagnostics?>(null)
    val lastTapDiagnostics: StateFlow<IslandTapDiagnostics?> = _lastTapDiagnostics.asStateFlow()

    fun setInteractionCallbacks(callbacks: OverlayInteractionCallbacks) {
        interactionCallbacks = callbacks
    }

    private fun initialState(): OverlayRuntimeState {
        if (windowManager == null) {
            return OverlayRuntimeState(
                isSupported = false,
                activationState = OverlayActivationState.NOT_SUPPORTED,
                statusMessage = "Floating island isn't supported on this device.",
                technicalStatus = "WindowManager system service unavailable."
            )
        }
        val granted = OverlayPermissionHelper.canDrawOverlays(context)
        val geometry = DisplayGeometryReader.read(context)
        val placement = computePlacement(geometry, OverlayIslandMode.IDLE)
        val diag = buildDiagnosticsSnapshot(
            geometry = geometry,
            mode = OverlayIslandMode.IDLE,
            placement = placement,
            attached = false,
            measuredRect = null,
            overlayOriginX = 0,
            overlayOriginY = 0,
            viewInsetsSource = "WindowManager.currentWindowMetrics (detached)"
        )
        return OverlayRuntimeState(
            hasPermission = granted,
            activationState = if (granted) OverlayActivationState.DISABLED else OverlayActivationState.NEEDS_PERMISSION,
            lastPlacement = placement,
            diagnostics = diag,
            statusMessage = if (granted) {
                "Ready to turn on."
            } else {
                "Needs display over other apps permission."
            },
            technicalStatus = if (granted) {
                "SYSTEM_ALERT_WINDOW granted; overlay detached."
            } else {
                "SYSTEM_ALERT_WINDOW denied; overlay detached."
            }
        )
    }

    fun refreshDiagnostics() {
        val mode = CutoutAwareLayoutStrategy.resolveMode(lastEvent != null, lastExpanded)
        val view = overlayView
        if (view != null && _state.value.isOverlayShowing) {
            captureMeasuredDiagnostics(view, mode, _state.value.lastPlacement)
        } else {
            val geometry = DisplayGeometryReader.read(context)
            val placement = computePlacement(geometry, mode)
            val diag = buildDiagnosticsSnapshot(
                geometry = geometry,
                mode = mode,
                placement = placement,
                attached = false,
                measuredRect = null,
                overlayOriginX = 0,
                overlayOriginY = 0,
                viewInsetsSource = "WindowManager.currentWindowMetrics (detached)"
            )
            _state.value = _state.value.copy(
                lastPlacement = placement,
                diagnostics = diag
            )
        }
    }

    fun refreshPermission() {
        if (windowManager == null) {
            _state.value = initialState()
            return
        }
        val granted = OverlayPermissionHelper.canDrawOverlays(context)
        val currentlyEnabled = _state.value.masterSwitchEnabled

        if (!granted) {
            detachOverlay()
            _state.value = _state.value.copy(
                masterSwitchEnabled = false,
                isOverlayShowing = false,
                hasPermission = false,
                activationState = OverlayActivationState.NEEDS_PERMISSION,
                statusMessage = if (currentlyEnabled) {
                    "Permission was turned off, so PixelPulse paused."
                } else {
                    "Needs display over other apps permission."
                },
                technicalStatus = "SYSTEM_ALERT_WINDOW denied; switch forced off and view detached."
            )
            refreshDiagnostics()
            return
        }

        val showing = currentlyEnabled && _state.value.isOverlayShowing
        _state.value = _state.value.copy(
            hasPermission = true,
            activationState = if (currentlyEnabled) {
                OverlayActivationState.ENABLED
            } else {
                OverlayActivationState.DISABLED
            },
            statusMessage = if (showing) {
                "Active at camera cutout."
            } else {
                "Ready to turn on."
            },
            technicalStatus = if (showing) {
                _state.value.lastPlacement?.strategySummary ?: "Overlay attached."
            } else {
                "SYSTEM_ALERT_WINDOW granted; overlay detached."
            }
        )
        refreshDiagnostics()
    }

    fun setMasterSwitchEnabled(enabled: Boolean): Boolean {
        if (windowManager == null) {
            _state.value = initialState()
            return false
        }
        if (!enabled) {
            detachOverlay()
            val granted = OverlayPermissionHelper.canDrawOverlays(context)
            _state.value = _state.value.copy(
                masterSwitchEnabled = false,
                isOverlayShowing = false,
                hasPermission = granted,
                activationState = if (granted) {
                    OverlayActivationState.DISABLED
                } else {
                    OverlayActivationState.NEEDS_PERMISSION
                },
                statusMessage = "Floating island is off.",
                technicalStatus = "Detached cleanly by user toggle."
            )
            refreshDiagnostics()
            return true
        }

        val granted = OverlayPermissionHelper.canDrawOverlays(context)
        if (!granted) {
            detachOverlay()
            _state.value = _state.value.copy(
                masterSwitchEnabled = false,
                isOverlayShowing = false,
                hasPermission = false,
                activationState = OverlayActivationState.NEEDS_PERMISSION,
                statusMessage = "Allow display over other apps to turn on the island.",
                technicalStatus = "Refused enabling switch while SYSTEM_ALERT_WINDOW is denied."
            )
            refreshDiagnostics()
            return false
        }

        _state.value = _state.value.copy(
            masterSwitchEnabled = true,
            hasPermission = true
        )
        attachOrUpdateOverlay(lastEvent, lastExpanded)
        return _state.value.isOverlayShowing
    }

    fun applyAppearance(appearance: AppearancePreferences) {
        currentAppearance = appearance
        if (_state.value.masterSwitchEnabled && _state.value.hasPermission && overlayView != null) {
            attachOrUpdateOverlay(lastEvent, lastExpanded)
        } else {
            refreshDiagnostics()
        }
    }

    fun updateMediaArtwork(artwork: Bitmap?) {
        currentMediaArtwork = artwork
        if (_state.value.masterSwitchEnabled && _state.value.hasPermission && overlayView != null && (activeMediaState.isActive || lastEvent is PulseEvent.Media)) {
            attachOrUpdateOverlay(resolveEffectiveEvent(), lastExpanded)
        }
    }

    /**
     * Authoritative state updater separating active media, transient 5-second notification icons,
     * and island expansion so notifications never replace or interrupt media playback.
     */
    fun updateIslandStates(
        mediaState: ActiveMediaState,
        notificationState: TransientNotificationState,
        isExpanded: Boolean,
        fallbackEvent: PulseEvent? = lastEvent
    ) {
        activeMediaState = mediaState
        transientNotificationState = notificationState
        expansionState = IslandExpansionState(isExpanded = isExpanded)
        lastExpanded = isExpanded
        lastEvent = fallbackEvent
        if (!_state.value.masterSwitchEnabled) {
            refreshDiagnostics()
            return
        }
        if (!OverlayPermissionHelper.canDrawOverlays(context)) {
            refreshPermission()
            return
        }
        attachOrUpdateOverlay(resolveEffectiveEvent(), isExpanded)
    }

    fun updateEvent(event: PulseEvent?, isExpanded: Boolean = false) {
        lastEvent = event
        lastExpanded = isExpanded
        expansionState = IslandExpansionState(isExpanded = isExpanded)
        if (!_state.value.masterSwitchEnabled) {
            refreshDiagnostics()
            return
        }
        if (!OverlayPermissionHelper.canDrawOverlays(context)) {
            refreshPermission()
            return
        }
        attachOrUpdateOverlay(resolveEffectiveEvent(), isExpanded)
    }

    private fun resolveEffectiveEvent(): PulseEvent? {
        val snap = activeMediaState.snapshot
        if (snap != null) {
            return PulseEvent.Media(
                id = ActiveMediaSessionMonitor.LIVE_MEDIA_EVENT_ID,
                title = snap.title.ifBlank { snap.appName },
                subtitle = snap.artist.ifBlank { snap.appName },
                artist = snap.artist.ifBlank { snap.appName },
                isPlaying = snap.isPlaying,
                progressFraction = snap.progressFraction,
                timestampMillis = snap.lastUpdatedMillis,
                source = com.pixelpulse.android.core.events.PulseEventSource.SYSTEM_PUBLIC_API,
                packageName = snap.packageName,
                appName = snap.appName,
                canPlay = snap.canPlay,
                canPause = snap.canPause,
                canSkipNext = snap.canSkipNext,
                canSkipPrevious = snap.canSkipPrevious,
                hasSessionActivity = snap.hasSessionActivity,
                hasArtwork = snap.hasArtwork,
                artworkVersion = snap.artworkVersion
            )
        }
        val notif = transientNotificationState.current
        if (notif != null) {
            return PulseEvent.Notification(
                id = "ntf-${notif.conversationKey}",
                appName = notif.appName,
                title = notif.appName,
                subtitle = "",
                previewRedacted = true,
                timestampMillis = notif.shownAtMillis,
                source = com.pixelpulse.android.core.events.PulseEventSource.SYSTEM_PUBLIC_API,
                packageName = notif.packageName,
                conversationKey = notif.conversationKey
            )
        }
        return lastEvent
    }

    fun stopCleanly() {
        detachOverlay()
        val granted = windowManager != null && OverlayPermissionHelper.canDrawOverlays(context)
        _state.value = _state.value.copy(
            isOverlayShowing = false,
            activationState = when {
                windowManager == null -> OverlayActivationState.NOT_SUPPORTED
                !granted -> OverlayActivationState.NEEDS_PERMISSION
                else -> OverlayActivationState.DISABLED
            },
            masterSwitchEnabled = false,
            statusMessage = "Floating island paused.",
            technicalStatus = "Overlay detached cleanly on lifecycle stop."
        )
        refreshDiagnostics()
    }

    /**
     * Records a privacy-safe stage-by-stage tap diagnostic event without logging any
     * notification text, sender names, song titles, or personal content.
     */
    internal fun recordTapDiagnostic(
        targetResolved: String,
        actionDispatched: String,
        actionResult: String,
        failureReason: String? = null,
        touchEventStage: String = "TAP",
        actionDownReceived: Boolean = true,
        actionUpReceived: Boolean = true,
        tapRecognized: Boolean = true,
        callbackInvoked: Boolean = actionResult == "DISPATCHED" || actionResult == "COMPLETED",
        stateUpdated: Boolean = false,
        windowManagerUpdated: Boolean = false
    ) {
        val effective = resolveEffectiveEvent()
        val mode = CutoutAwareLayoutStrategy.resolveMode(effective != null, lastExpanded)
        val view = overlayView
        val params = view?.layoutParams as? WindowManager.LayoutParams
        val boundsLabel = if (params != null) {
            "[${params.x}, ${params.y} - ${params.x + params.width}, ${params.y + params.height}] (${params.width}x${params.height}px)"
        } else null
        val flagsHex = params?.let { "0x${it.flags.toString(16)}" }
        val diag = IslandTapDiagnostics(
            tapReceived = actionDownReceived || actionUpReceived || tapRecognized,
            targetResolved = targetResolved,
            actionDispatched = actionDispatched,
            actionResult = actionResult,
            failureReason = failureReason,
            touchEventStage = touchEventStage,
            actionDownReceived = actionDownReceived,
            actionUpReceived = actionUpReceived,
            tapRecognized = tapRecognized,
            callbackInvoked = callbackInvoked,
            stateUpdated = stateUpdated,
            windowManagerUpdated = windowManagerUpdated,
            islandMode = mode.label,
            windowAttached = view != null && _state.value.isOverlayShowing,
            windowBoundsLabel = boundsLabel,
            windowFlagsHex = flagsHex,
            dispatchDownCount = dispatchDownCount,
            dispatchUpCount = dispatchUpCount
        )
        _lastTapDiagnostics.value = diag
        PrivacyLogger.d(
            TAG,
            "tap stage=$touchEventStage mode=${mode.label} attached=${diag.windowAttached} down=$dispatchDownCount up=$dispatchUpCount target=$targetResolved action=$actionDispatched wm=$windowManagerUpdated result=$actionResult err=${failureReason ?: "none"}"
        )
    }

    internal fun buildWindowLayoutParamsForInspection(placement: OverlayPlacement): WindowManager.LayoutParams =
        buildWindowLayoutParams(placement)

    private fun computePlacement(
        geometry: com.pixelpulse.android.core.layout.DisplayGeometrySnapshot,
        mode: OverlayIslandMode
    ): OverlayPlacement {
        val effective = resolveEffectiveEvent()
        val slots = IslandCompactSlots.resolve(activeMediaState, transientNotificationState)
        val useCompactMediaPair = mode == OverlayIslandMode.ACTIVE && (slots.hasMediaPair || effective is PulseEvent.Media)
        val useCompactNotifOnly = mode == OverlayIslandMode.ACTIVE && !useCompactMediaPair &&
            (slots.rightIsNotification || effective is PulseEvent.Notification)
        return CutoutAwareLayoutStrategy.computeCameraAnchoredPlacement(
            snapshot = geometry,
            mode = mode,
            activeWidthDp = currentAppearance.islandSize.widthDp,
            extraTopSpacingDp = currentAppearance.extraTopSpacingDp,
            idleMarginDp = currentAppearance.idleMarginDp,
            expandedHeightDp = if (mode == OverlayIslandMode.EXPANDED && effective is PulseEvent.Media) 112f else 78f,
            compactNotificationIconOnly = useCompactNotifOnly,
            compactMediaCutoutPair = useCompactMediaPair
        )
    }

    private var lastWindowUpdateError: String? = null

    private fun attachOrUpdateOverlay(event: PulseEvent?, isExpanded: Boolean): Boolean {
        val wm = windowManager ?: run {
            lastWindowUpdateError = "WINDOW_MANAGER_NULL"
            return false
        }
        val mode = CutoutAwareLayoutStrategy.resolveMode(event != null, isExpanded)
        val geometry = DisplayGeometryReader.read(context)
        val placement = computePlacement(geometry, mode)

        val view = overlayView ?: buildMinimalPillView()
        applyModeAndStyle(view, mode, placement, event)

        val wmUpdated: Boolean
        if (overlayView == null) {
            val params = buildWindowLayoutParams(placement)
            try {
                wm.addView(view, params)
                overlayView = view
                lastWindowUpdateError = null
                wmUpdated = true
                _state.value = _state.value.copy(
                    isOverlayShowing = true,
                    activationState = OverlayActivationState.ENABLED,
                    lastPlacement = placement,
                    statusMessage = if (mode == OverlayIslandMode.IDLE) {
                        "Aligned around your front camera."
                    } else {
                        "Active at camera cutout."
                    },
                    technicalStatus = placement.strategySummary
                )
            } catch (t: Throwable) {
                PrivacyLogger.e(TAG, "Failed to attach overlay view: ${t.javaClass.simpleName}")
                overlayView = null
                lastWindowUpdateError = "addView:${t.javaClass.simpleName}"
                _state.value = _state.value.copy(
                    masterSwitchEnabled = false,
                    isOverlayShowing = false,
                    activationState = OverlayActivationState.DISABLED,
                    statusMessage = "Couldn't show the floating island right now.",
                    technicalStatus = "addView failed: ${t.javaClass.simpleName}"
                )
                return false
            }
        } else {
            val params = view.layoutParams as? WindowManager.LayoutParams
            wmUpdated = if (params != null) {
                animateLayoutUpdate(wm, view, params, placement)
            } else {
                lastWindowUpdateError = "LAYOUT_PARAMS_MISSING"
                false
            }
            view.requestLayout()
            _state.value = _state.value.copy(
                activationState = OverlayActivationState.ENABLED,
                lastPlacement = placement,
                statusMessage = if (mode == OverlayIslandMode.IDLE) {
                    "Aligned around your front camera."
                } else {
                    "Active at camera cutout."
                },
                technicalStatus = if (wmUpdated) placement.strategySummary else "updateViewLayout failed: ${lastWindowUpdateError ?: "unknown"}"
            )
        }

        view.post {
            if (overlayView === view) {
                captureMeasuredDiagnostics(view, mode, placement)
            }
        }
        return wmUpdated
    }

    private fun animateLayoutUpdate(
        wm: WindowManager,
        view: View,
        params: WindowManager.LayoutParams,
        target: OverlayPlacement
    ): Boolean {
        sizeAnimator?.cancel()
        val durationMs = when (currentAppearance.animationStyle) {
            IslandAnimationStyle.MINIMAL -> 0L
            IslandAnimationStyle.SNAPPY -> 140L
            IslandAnimationStyle.GENTLE -> 240L
        }
        val startW = params.width
        val startH = params.height
        val startX = params.x
        val startY = params.y

        if (durationMs == 0L || (startW == target.maxWidthPx && startH == target.heightPx && startX == target.xOffsetPx && startY == target.yOffsetPx)) {
            params.width = target.maxWidthPx
            params.height = target.heightPx
            params.gravity = Gravity.TOP or Gravity.START
            params.x = target.xOffsetPx
            params.y = target.yOffsetPx
            applyCutoutAndInsetFlags(params)
            return applyWindowLayoutUpdate(wm, view, params)
        }

        // Apply first frame immediately so WindowManager dimensions respond without waiting on choreographer.
        var appliedFirstFrame = applyWindowLayoutUpdate(wm, view, params)
        sizeAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = durationMs
            interpolator = DecelerateInterpolator()
            addUpdateListener { anim ->
                if (overlayView !== view) {
                    anim.cancel()
                    return@addUpdateListener
                }
                val f = anim.animatedValue as Float
                params.width = (startW + (target.maxWidthPx - startW) * f).roundToInt()
                params.height = (startH + (target.heightPx - startH) * f).roundToInt()
                params.gravity = Gravity.TOP or Gravity.START
                params.x = (startX + (target.xOffsetPx - startX) * f).roundToInt()
                params.y = (startY + (target.yOffsetPx - startY) * f).roundToInt()
                applyCutoutAndInsetFlags(params)
                appliedFirstFrame = applyWindowLayoutUpdate(wm, view, params) || appliedFirstFrame
            }
            start()
        }
        return appliedFirstFrame
    }

    private fun applyWindowLayoutUpdate(
        wm: WindowManager,
        view: View,
        params: WindowManager.LayoutParams
    ): Boolean = try {
        wm.updateViewLayout(view, params)
        lastWindowUpdateError = null
        true
    } catch (t: Throwable) {
        lastWindowUpdateError = "updateViewLayout:${t.javaClass.simpleName}"
        PrivacyLogger.w(TAG, "updateViewLayout failed: ${t.javaClass.simpleName}")
        false
    }

    private fun buildWindowLayoutParams(
        placement: OverlayPlacement
    ): WindowManager.LayoutParams =
        WindowManager.LayoutParams(
            placement.maxWidthPx,
            placement.heightPx,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            title = "PixelPulseIsland"
            gravity = Gravity.TOP or Gravity.START
            x = placement.xOffsetPx
            y = placement.yOffsetPx
            applyCutoutAndInsetFlags(this)
        }

    private fun applyCutoutAndInsetFlags(params: WindowManager.LayoutParams) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            params.layoutInDisplayCutoutMode =
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            params.fitInsetsTypes = 0
        } else {
            params.layoutInDisplayCutoutMode =
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
    }

    private fun captureMeasuredDiagnostics(
        view: View,
        mode: OverlayIslandMode,
        placement: OverlayPlacement?
    ) {
        val location = IntArray(2)
        view.getLocationOnScreen(location)
        val originX = location[0]
        val originY = location[1]
        val measured = if (view.width > 0 && view.height > 0) {
            CutoutRect(
                leftPx = originX,
                topPx = originY,
                rightPx = originX + view.width,
                bottomPx = originY + view.height
            )
        } else {
            null
        }
        val rootInsets = view.rootWindowInsets
        val geometry = if (rootInsets != null) {
            DisplayGeometryReader.read(
                context = context,
                overrideWindowInsets = rootInsets,
                windowOriginX = originX,
                windowOriginY = originY,
                insetsSourceLabel = "overlayView.rootWindowInsets (translated by ($originX, $originY))"
            )
        } else {
            DisplayGeometryReader.read(context)
        }
        val updatedPlacement = placement ?: computePlacement(geometry, mode)
        val params = view.layoutParams as? WindowManager.LayoutParams
        val diag = CameraAlignmentDiagnostics(
            geometry = geometry,
            cameraRect = updatedPlacement.cameraRect ?: geometry.detectTopCameraRect(),
            islandMode = mode,
            overlayAttached = true,
            layoutParamsWidthPx = params?.width ?: updatedPlacement.maxWidthPx,
            layoutParamsHeightPx = params?.height ?: updatedPlacement.heightPx,
            gravityLabel = updatedPlacement.gravityLabel,
            layoutParamsX = params?.x ?: updatedPlacement.xOffsetPx,
            layoutParamsY = params?.y ?: updatedPlacement.yOffsetPx,
            appliedStatusBarInsetPx = updatedPlacement.appliedStatusBarInsetPx,
            cutoutLayoutModeLabel = cutoutModeLabel(),
            fitInsetsTypesLabel = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) "0 (none)" else "N/A (API 29)",
            plannedCenterXPx = updatedPlacement.plannedCenterXPx,
            plannedCenterYPx = updatedPlacement.plannedCenterYPx,
            measuredRect = measured,
            windowInsetsSource = geometry.insetsSourceLabel,
            aperture = updatedPlacement.aperture ?: geometry.detectTopCameraAperture(),
            overlayWindowOriginXPx = originX,
            overlayWindowOriginYPx = originY
        )
        _state.value = _state.value.copy(
            lastPlacement = updatedPlacement,
            diagnostics = diag
        )
    }

    private fun buildDiagnosticsSnapshot(
        geometry: com.pixelpulse.android.core.layout.DisplayGeometrySnapshot,
        mode: OverlayIslandMode,
        placement: OverlayPlacement,
        attached: Boolean,
        measuredRect: CutoutRect?,
        overlayOriginX: Int,
        overlayOriginY: Int,
        viewInsetsSource: String
    ): CameraAlignmentDiagnostics = CameraAlignmentDiagnostics(
        geometry = geometry,
        cameraRect = placement.cameraRect,
        islandMode = mode,
        overlayAttached = attached,
        layoutParamsWidthPx = placement.maxWidthPx,
        layoutParamsHeightPx = placement.heightPx,
        gravityLabel = placement.gravityLabel,
        layoutParamsX = placement.xOffsetPx,
        layoutParamsY = placement.yOffsetPx,
        appliedStatusBarInsetPx = placement.appliedStatusBarInsetPx,
        cutoutLayoutModeLabel = cutoutModeLabel(),
        fitInsetsTypesLabel = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) "0 (none)" else "N/A (API 29)",
        plannedCenterXPx = placement.plannedCenterXPx,
        plannedCenterYPx = placement.plannedCenterYPx,
        measuredRect = measuredRect,
        windowInsetsSource = viewInsetsSource,
        aperture = placement.aperture,
        overlayWindowOriginXPx = overlayOriginX,
        overlayWindowOriginYPx = overlayOriginY
    )

    private fun cutoutModeLabel(): String =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            "LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS"
        } else {
            "LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES"
        }

    private fun applyCircularClip(view: View) {
        view.outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(v: View, outline: Outline) {
                outline.setOval(0, 0, v.width, v.height)
            }
        }
        view.clipToOutline = true
    }

    private fun applyRoundedClip(view: View, radiusPx: Float) {
        view.outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(v: View, outline: Outline) {
                outline.setRoundRect(0, 0, v.width, v.height, radiusPx)
            }
        }
        view.clipToOutline = true
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun buildMinimalPillView(): LinearLayout {
        val density = context.resources.displayMetrics.density
        val swipeThresholdPx = 28f * density
        val slotPx = (24f * density).roundToInt()
        val gapPx = (8f * density).roundToInt()
        val edgePadPx = (6f * density).roundToInt()
        val btnPx = (44f * density).roundToInt()
        val expArtPx = (42f * density).roundToInt()

        val touchSlopPx = ViewConfiguration.get(context).scaledTouchSlop.coerceAtLeast((8f * density).roundToInt())
        val container = OverlayTouchContainer(
            context = context,
            touchSlopPx = touchSlopPx,
            swipeThresholdPx = swipeThresholdPx,
            longPressTimeoutMs = ViewConfiguration.getLongPressTimeout().toLong(),
            onActionDown = {
                dispatchDownCount += 1
                recordTapDiagnostic(
                    targetResolved = resolveTapTargetLabel(),
                    actionDispatched = "PENDING",
                    actionResult = "DOWN_RECEIVED",
                    touchEventStage = "ACTION_DOWN",
                    actionDownReceived = true,
                    actionUpReceived = false,
                    tapRecognized = false,
                    callbackInvoked = false
                )
            },
            onActionUp = {
                dispatchUpCount += 1
                recordTapDiagnostic(
                    targetResolved = resolveTapTargetLabel(),
                    actionDispatched = "PENDING",
                    actionResult = "UP_RECEIVED",
                    touchEventStage = "ACTION_UP",
                    actionDownReceived = dispatchDownCount > 0,
                    actionUpReceived = true,
                    tapRecognized = false,
                    callbackInvoked = false
                )
            },
            onTap = { targetView ->
                val effective = resolveEffectiveEvent()
                val mode = CutoutAwareLayoutStrategy.resolveMode(effective != null, lastExpanded)
                dispatchGestureAction(
                    view = targetView,
                    action = IslandGestureHandler.onSingleTap(mode, effective != null),
                    targetResolved = resolveTapTargetLabel(),
                    isLongPress = false,
                    touchEventStage = "ACTION_UP_TAP"
                )
            },
            onLongPress = { targetView ->
                dispatchGestureAction(
                    view = targetView,
                    action = IslandGestureHandler.onLongPress(),
                    targetResolved = "ISLAND_LONG_PRESS",
                    isLongPress = true,
                    touchEventStage = "LONG_PRESS"
                )
            },
            onSwipe = { targetView, deltaX, deltaY ->
                val effective = resolveEffectiveEvent()
                val mode = CutoutAwareLayoutStrategy.resolveMode(effective != null, lastExpanded)
                val action = IslandGestureHandler.onSwipe(
                    deltaX = deltaX,
                    deltaY = deltaY,
                    thresholdPx = swipeThresholdPx,
                    mode = mode,
                    hasActiveEvent = effective != null
                )
                if (action != IslandGestureAction.NONE) {
                    dispatchGestureAction(
                        view = targetView,
                        action = action,
                        targetResolved = "ISLAND_SWIPE",
                        isLongPress = false,
                        touchEventStage = "SWIPE"
                    )
                    true
                } else {
                    false
                }
            }
        ).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            elevation = 6f * density
            isClickable = true
            isFocusable = false
            contentDescription = "PixelPulse floating island"
        }

        // Compact Media Row: [artwork LEFT] [unobstructed camera CENTER] [app icon RIGHT]
        val mediaRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            visibility = View.GONE
            setPadding(edgePadPx, 0, edgePadPx, 0)
        }
        val mediaArt = ImageView(context).apply {
            layoutParams = LinearLayout.LayoutParams(slotPx, slotPx)
            scaleType = ImageView.ScaleType.CENTER_CROP
            isClickable = true
            isFocusable = false
            contentDescription = "Media artwork"
            applyCircularClip(this)
            setOnClickListener {
                performTapHaptic(it)
                dispatchMediaAppOpen("MEDIA_ARTWORK")
            }
        }
        val cameraSpacer = View(context).apply {
            layoutParams = LinearLayout.LayoutParams(slotPx, slotPx).apply {
                marginStart = gapPx
                marginEnd = gapPx
            }
            isClickable = false
            isFocusable = false
        }
        val mediaAppIcon = ImageView(context).apply {
            layoutParams = LinearLayout.LayoutParams(slotPx, slotPx)
            scaleType = ImageView.ScaleType.FIT_CENTER
            isClickable = true
            isFocusable = false
            contentDescription = "Open media app"
            applyCircularClip(this)
            setOnClickListener {
                performTapHaptic(it)
                dispatchMediaAppOpen("MEDIA_APP_ICON")
            }
        }
        mediaRow.addView(mediaArt)
        mediaRow.addView(cameraSpacer)
        mediaRow.addView(mediaAppIcon)

        // Expanded Media Row: artwork + title/artist + advertised playback controls
        val expMediaRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }
        val expArt = ImageView(context).apply {
            layoutParams = LinearLayout.LayoutParams(expArtPx, expArtPx).apply {
                marginEnd = (10f * density).roundToInt()
            }
            scaleType = ImageView.ScaleType.CENTER_CROP
            isClickable = true
            isFocusable = false
            contentDescription = "Open media app"
            applyRoundedClip(this, 10f * density)
            setOnClickListener {
                performTapHaptic(it)
                dispatchMediaAppOpen("MEDIA_ARTWORK")
            }
        }
        val expTextCol = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            isClickable = true
            isFocusable = false
            setOnClickListener {
                performTapHaptic(it)
                dispatchCollapseFrom("EXPANDED_MEDIA_HEADER")
            }
        }
        val expTitle = TextView(context).apply {
            setTextColor("#FFE8EEF5".toColorInt())
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            paint.isFakeBoldText = true
        }
        val expArtist = TextView(context).apply {
            setTextColor("#FF9AA7B8".toColorInt())
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        expTextCol.addView(expTitle)
        expTextCol.addView(expArtist)

        val controlsRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val prevBtn = ImageButton(context).apply {
            layoutParams = LinearLayout.LayoutParams(btnPx, btnPx)
            background = null
            setImageResource(android.R.drawable.ic_media_previous)
            setColorFilter("#FFE8EEF5".toColorInt())
            contentDescription = "Previous"
            isClickable = true
            isFocusable = false
            setOnClickListener {
                performTapHaptic(it)
                dispatchMediaControl(MediaControlAction.PREVIOUS, "CONTROL_PREVIOUS")
            }
        }
        val playPauseBtn = ImageButton(context).apply {
            layoutParams = LinearLayout.LayoutParams(btnPx, btnPx)
            background = null
            setImageResource(android.R.drawable.ic_media_pause)
            setColorFilter("#FF7CE2F2".toColorInt())
            contentDescription = "Play or pause"
            isClickable = true
            isFocusable = false
            setOnClickListener {
                performTapHaptic(it)
                val media = resolveEffectiveEvent() as? PulseEvent.Media
                val action = if (media?.isPlaying == true) MediaControlAction.PAUSE else MediaControlAction.PLAY
                val target = if (action == MediaControlAction.PAUSE) "CONTROL_PAUSE" else "CONTROL_PLAY"
                dispatchMediaControl(action, target)
            }
        }
        val nextBtn = ImageButton(context).apply {
            layoutParams = LinearLayout.LayoutParams(btnPx, btnPx)
            background = null
            setImageResource(android.R.drawable.ic_media_next)
            setColorFilter("#FFE8EEF5".toColorInt())
            contentDescription = "Next"
            isClickable = true
            isFocusable = false
            setOnClickListener {
                performTapHaptic(it)
                dispatchMediaControl(MediaControlAction.NEXT, "CONTROL_NEXT")
            }
        }
        controlsRow.addView(prevBtn)
        controlsRow.addView(playPauseBtn)
        controlsRow.addView(nextBtn)

        expMediaRow.addView(expArt)
        expMediaRow.addView(expTextCol)
        expMediaRow.addView(controlsRow)

        // Compact Notification Icon
        val appIcon = ImageView(context).apply {
            val iconPx = (18f * density).toInt()
            layoutParams = LinearLayout.LayoutParams(iconPx, iconPx).apply {
                gravity = Gravity.END or Gravity.CENTER_VERTICAL
            }
            scaleType = ImageView.ScaleType.FIT_CENTER
            visibility = View.GONE
            isClickable = false
            isFocusable = false
        }

        val title = TextView(context).apply {
            setTextColor("#FFE8EEF5".toColorInt())
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            paint.isFakeBoldText = true
        }

        val subtitle = TextView(context).apply {
            setTextColor("#FF8AB4F8".toColorInt())
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
        }

        container.addView(mediaRow)
        container.addView(expMediaRow)
        container.addView(appIcon)
        container.addView(title)
        container.addView(subtitle)

        compactMediaRow = mediaRow
        mediaArtworkView = mediaArt
        mediaCameraSpacer = cameraSpacer
        mediaAppIconView = mediaAppIcon
        expandedMediaRow = expMediaRow
        expandedArtworkView = expArt
        expandedMediaTitleView = expTitle
        expandedMediaArtistView = expArtist
        prevButton = prevBtn
        playPauseButton = playPauseBtn
        nextButton = nextBtn
        appIconView = appIcon
        titleView = title
        subtitleView = subtitle
        return container
    }

    private fun resolveTapTargetLabel(): String {
        val effective = resolveEffectiveEvent()
        val mode = CutoutAwareLayoutStrategy.resolveMode(effective != null, lastExpanded)
        return when {
            mode == OverlayIslandMode.IDLE -> "IDLE_RING"
            mode == OverlayIslandMode.ACTIVE && effective is PulseEvent.Media -> "COMPACT_MEDIA_PILL"
            mode == OverlayIslandMode.ACTIVE -> "COMPACT_ISLAND"
            else -> "EXPANDED_BACKGROUND"
        }
    }

    private fun performTapHaptic(view: View) {
        if (currentAppearance.hapticsEnabled) {
            view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
        }
    }

    private fun dispatchMediaAppOpen(target: String) {
        try {
            interactionCallbacks.onOpenMediaApp(target)
            recordTapDiagnostic(
                targetResolved = target,
                actionDispatched = "OPEN_MEDIA_APP",
                actionResult = "DISPATCHED",
                touchEventStage = "CHILD_CLICK",
                callbackInvoked = true
            )
        } catch (t: Throwable) {
            recordTapDiagnostic(
                targetResolved = target,
                actionDispatched = "OPEN_MEDIA_APP",
                actionResult = "FAILED",
                failureReason = t.javaClass.simpleName,
                touchEventStage = "CHILD_CLICK",
                callbackInvoked = false
            )
        }
    }

    private fun dispatchMediaControl(action: MediaControlAction, target: String) {
        try {
            interactionCallbacks.onMediaControl(action)
            recordTapDiagnostic(
                targetResolved = target,
                actionDispatched = "MEDIA_${action.name}",
                actionResult = "DISPATCHED",
                touchEventStage = "CHILD_CLICK",
                callbackInvoked = true
            )
        } catch (t: Throwable) {
            recordTapDiagnostic(
                targetResolved = target,
                actionDispatched = "MEDIA_${action.name}",
                actionResult = "FAILED",
                failureReason = t.javaClass.simpleName,
                touchEventStage = "CHILD_CLICK",
                callbackInvoked = false
            )
        }
    }

    private fun dispatchCollapseFrom(target: String) {
        try {
            val wmUpdated = applyImmediateExpandedTransition(expanded = false)
            interactionCallbacks.onSetExpanded(false)
            recordTapDiagnostic(
                targetResolved = target,
                actionDispatched = "COLLAPSE",
                actionResult = "DISPATCHED",
                failureReason = if (!wmUpdated && overlayView != null) lastWindowUpdateError else null,
                touchEventStage = "HEADER_CLICK",
                callbackInvoked = true,
                stateUpdated = true,
                windowManagerUpdated = wmUpdated
            )
        } catch (t: Throwable) {
            recordTapDiagnostic(
                targetResolved = target,
                actionDispatched = "COLLAPSE",
                actionResult = "FAILED",
                failureReason = t.javaClass.simpleName,
                touchEventStage = "HEADER_CLICK",
                callbackInvoked = false
            )
        }
    }

    private fun applyImmediateExpandedTransition(expanded: Boolean): Boolean {
        lastExpanded = expanded
        expansionState = IslandExpansionState(isExpanded = expanded)
        return if (_state.value.masterSwitchEnabled && _state.value.hasPermission && overlayView != null) {
            attachOrUpdateOverlay(resolveEffectiveEvent(), expanded)
        } else {
            false
        }
    }

    private fun dispatchGestureAction(
        view: View,
        action: IslandGestureAction,
        targetResolved: String,
        isLongPress: Boolean,
        touchEventStage: String = "ACTION_UP_TAP"
    ) {
        if (currentAppearance.hapticsEnabled && action != IslandGestureAction.NONE) {
            val constant = if (isLongPress) {
                HapticFeedbackConstants.LONG_PRESS
            } else {
                HapticFeedbackConstants.VIRTUAL_KEY
            }
            view.performHapticFeedback(constant)
        }
        try {
            when (action) {
                IslandGestureAction.EXPAND -> {
                    val wmUpdated = applyImmediateExpandedTransition(expanded = true)
                    interactionCallbacks.onSetExpanded(true)
                    recordTapDiagnostic(
                        targetResolved = targetResolved,
                        actionDispatched = "EXPAND",
                        actionResult = "DISPATCHED",
                        failureReason = if (!wmUpdated && overlayView != null) lastWindowUpdateError else null,
                        touchEventStage = touchEventStage,
                        callbackInvoked = true,
                        stateUpdated = true,
                        windowManagerUpdated = wmUpdated
                    )
                }
                IslandGestureAction.COLLAPSE -> {
                    val wmUpdated = applyImmediateExpandedTransition(expanded = false)
                    interactionCallbacks.onSetExpanded(false)
                    recordTapDiagnostic(
                        targetResolved = targetResolved,
                        actionDispatched = "COLLAPSE",
                        actionResult = "DISPATCHED",
                        failureReason = if (!wmUpdated && overlayView != null) lastWindowUpdateError else null,
                        touchEventStage = touchEventStage,
                        callbackInvoked = true,
                        stateUpdated = true,
                        windowManagerUpdated = wmUpdated
                    )
                }
                IslandGestureAction.DISMISS_ACTIVITY -> {
                    val event = lastEvent
                    if (event != null) {
                        interactionCallbacks.onDismissEvent(event.id)
                        recordTapDiagnostic(
                            targetResolved = targetResolved,
                            actionDispatched = "DISMISS_ACTIVITY",
                            actionResult = "DISPATCHED",
                            touchEventStage = touchEventStage,
                            callbackInvoked = true,
                            stateUpdated = true
                        )
                    } else {
                        recordTapDiagnostic(
                            targetResolved = targetResolved,
                            actionDispatched = "DISMISS_ACTIVITY",
                            actionResult = "IGNORED",
                            failureReason = "NO_ACTIVE_EVENT",
                            touchEventStage = touchEventStage,
                            callbackInvoked = false
                        )
                    }
                }
                IslandGestureAction.OPEN_APP -> {
                    val current = lastEvent
                    when {
                        current is PulseEvent.Notification && current.conversationKey != null -> {
                            interactionCallbacks.onOpenNotification(
                                conversationKey = current.conversationKey!!,
                                source = NotificationOpenSource.OVERLAY_LONG_PRESS
                            )
                            recordTapDiagnostic(
                                targetResolved = targetResolved,
                                actionDispatched = "OPEN_NOTIFICATION",
                                actionResult = "DISPATCHED",
                                touchEventStage = touchEventStage,
                                callbackInvoked = true
                            )
                        }
                        current is PulseEvent.Media -> {
                            interactionCallbacks.onOpenMediaApp(targetResolved)
                            recordTapDiagnostic(
                                targetResolved = targetResolved,
                                actionDispatched = "OPEN_MEDIA_APP",
                                actionResult = "DISPATCHED",
                                touchEventStage = touchEventStage,
                                callbackInvoked = true
                            )
                        }
                        else -> {
                            interactionCallbacks.onOpenApp()
                            recordTapDiagnostic(
                                targetResolved = targetResolved,
                                actionDispatched = "OPEN_APP",
                                actionResult = "DISPATCHED",
                                touchEventStage = touchEventStage,
                                callbackInvoked = true
                            )
                        }
                    }
                }
                IslandGestureAction.NONE -> {
                    recordTapDiagnostic(
                        targetResolved = targetResolved,
                        actionDispatched = "NONE",
                        actionResult = "IGNORED",
                        touchEventStage = touchEventStage,
                        callbackInvoked = false
                    )
                }
            }
        } catch (t: Throwable) {
            recordTapDiagnostic(
                targetResolved = targetResolved,
                actionDispatched = action.name,
                actionResult = "FAILED",
                failureReason = t.javaClass.simpleName,
                touchEventStage = touchEventStage,
                callbackInvoked = false
            )
        }
    }

    private fun applyModeAndStyle(
        view: LinearLayout,
        mode: OverlayIslandMode,
        placement: OverlayPlacement,
        event: PulseEvent?
    ) {
        val density = context.resources.displayMetrics.density
        val (bgHex, strokeHex) = when (currentAppearance.surfaceStyle) {
            IslandSurfaceStyle.PURE_BLACK -> "#FF000000" to "#FF2A3240"
            IslandSurfaceStyle.FROSTED_DARK -> "#F0161C26" to "#FF334155"
            IslandSurfaceStyle.SUBTLE_BORDER -> "#FF000000" to "#FF8AB4F8"
        }

        // Hide all mode-specific groups first.
        compactMediaRow?.visibility = View.GONE
        expandedMediaRow?.visibility = View.GONE
        appIconView?.visibility = View.GONE
        titleView?.visibility = View.GONE
        titleView?.setOnClickListener(null)
        subtitleView?.visibility = View.GONE
        subtitleView?.setOnClickListener(null)

        when {
            mode == OverlayIslandMode.IDLE -> {
                view.orientation = LinearLayout.VERTICAL
                view.gravity = Gravity.CENTER
                view.setPadding(0, 0, 0, 0)
                view.background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor("#FF000000".toColorInt())
                    setStroke((1.2f * density).toInt().coerceAtLeast(1), strokeHex.toColorInt())
                }
            }

            mode == OverlayIslandMode.ACTIVE && event is PulseEvent.Media -> {
                // Compact Simultaneous Island:
                // LEFT: Media artwork (always preserved while media is active).
                // CENTER: Unobstructed physical camera cutout.
                // RIGHT: 5-second notification app icon OR active media app icon (auto-restored after 5s).
                val slots = IslandCompactSlots.resolve(activeMediaState, transientNotificationState)
                val rightPkg = slots.rightIconPackage ?: event.packageName
                val rightLabel = slots.rightIconAppName ?: event.appName ?: "media app"
                view.orientation = LinearLayout.HORIZONTAL
                view.gravity = Gravity.CENTER
                view.setPadding(0, 0, 0, 0)
                val ringWidthPx = placement.heightPx
                val gapPx = (8f * density).roundToInt()
                mediaCameraSpacer?.layoutParams = LinearLayout.LayoutParams(ringWidthPx, ringWidthPx).apply {
                    marginStart = gapPx
                    marginEnd = gapPx
                }
                bindArtworkOrAppIcon(mediaArtworkView, currentMediaArtwork, event.packageName)
                bindAppIconOnly(
                    view = mediaAppIconView,
                    packageName = rightPkg,
                    fallbackResId = if (slots.rightIsNotification) android.R.drawable.ic_popup_reminder else android.R.drawable.ic_media_play
                )
                mediaAppIconView?.contentDescription = if (slots.rightIsNotification) {
                    "Notification from $rightLabel"
                } else {
                    "Open $rightLabel"
                }
                mediaAppIconView?.setOnClickListener {
                    performTapHaptic(it)
                    val notif = transientNotificationState.current
                    if (slots.rightIsNotification && notif != null) {
                        interactionCallbacks.onOpenNotification(
                            conversationKey = notif.conversationKey,
                            source = NotificationOpenSource.OVERLAY_EXPANDED_TAP
                        )
                        recordTapDiagnostic(
                            targetResolved = "NOTIFICATION_ICON_RIGHT",
                            actionDispatched = "OPEN_NOTIFICATION",
                            actionResult = "DISPATCHED",
                            touchEventStage = "CHILD_CLICK",
                            callbackInvoked = true
                        )
                    } else {
                        dispatchMediaAppOpen("MEDIA_APP_ICON")
                    }
                }
                compactMediaRow?.layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.MATCH_PARENT
                )
                compactMediaRow?.visibility = View.VISIBLE
                view.background = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = placement.cornerRadiusPx
                    setColor("#FF000000".toColorInt())
                    setStroke((1f * density).toInt().coerceAtLeast(1), strokeHex.toColorInt())
                }
            }

            mode == OverlayIslandMode.EXPANDED && event is PulseEvent.Media -> {
                view.orientation = LinearLayout.VERTICAL
                view.gravity = Gravity.CENTER
                val padH = (14f * density).roundToInt()
                val padV = (10f * density).roundToInt()
                view.setPadding(padH, padV, padH, padV)
                bindArtworkOrAppIcon(expandedArtworkView, currentMediaArtwork, event.packageName)
                expandedMediaTitleView?.text = event.title
                expandedMediaArtistView?.text = event.artist
                prevButton?.visibility = if (event.canSkipPrevious) View.VISIBLE else View.GONE
                nextButton?.visibility = if (event.canSkipNext) View.VISIBLE else View.GONE
                val showPlayPause = (event.isPlaying && event.canPause) || (!event.isPlaying && event.canPlay)
                playPauseButton?.apply {
                    visibility = if (showPlayPause) View.VISIBLE else View.GONE
                    setImageResource(
                        if (event.isPlaying) android.R.drawable.ic_media_pause
                        else android.R.drawable.ic_media_play
                    )
                    contentDescription = if (event.isPlaying) "Pause" else "Play"
                }
                expandedMediaRow?.visibility = View.VISIBLE
                view.background = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = placement.cornerRadiusPx
                    setColor(bgHex.toColorInt())
                    setStroke((1f * density).toInt().coerceAtLeast(1), strokeHex.toColorInt())
                }
            }

            mode == OverlayIslandMode.ACTIVE && event is PulseEvent.Notification -> {
                view.orientation = LinearLayout.HORIZONTAL
                view.gravity = Gravity.END or Gravity.CENTER_VERTICAL
                val padEnd = (8f * density).toInt()
                view.setPadding(0, 0, padEnd, 0)
                appIconView?.apply {
                    visibility = View.VISIBLE
                    contentDescription = "Notification from ${event.appName}"
                    bindAppIconOnly(this, event.packageName, android.R.drawable.ic_popup_reminder)
                }
                view.background = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = placement.cornerRadiusPx
                    setColor(bgHex.toColorInt())
                    setStroke((1f * density).toInt().coerceAtLeast(1), strokeHex.toColorInt())
                }
            }

            else -> {
                view.orientation = LinearLayout.VERTICAL
                view.gravity = Gravity.CENTER
                val padH = (currentAppearance.islandSize.horizontalPaddingDp * density).toInt()
                val padV = (8f * density).toInt()
                view.setPadding(padH, padV, padH, padV)
                titleView?.visibility = View.VISIBLE
                subtitleView?.visibility = if (mode == OverlayIslandMode.EXPANDED) View.VISIBLE else View.GONE
                titleView?.text = when (event) {
                    is PulseEvent.Notification -> if (event.isAiSummary) {
                        "${event.appName} • AI summary"
                    } else {
                        event.title
                    }
                    null -> ""
                    else -> event.title
                }
                subtitleView?.text = when (event) {
                    is PulseEvent.Notification -> when {
                        event.previewRedacted -> "${event.appName} • Hidden for privacy"
                        event.isAiSummary -> "${event.subtitle} (on-device)"
                        else -> event.subtitle
                    }
                    null -> ""
                    else -> event.subtitle
                }
                val openClickListener: View.OnClickListener? =
                    if (mode == OverlayIslandMode.EXPANDED &&
                        event is PulseEvent.Notification &&
                        event.conversationKey != null &&
                        event.hasOriginalAction
                    ) {
                        val key = event.conversationKey!!
                        View.OnClickListener {
                            performTapHaptic(it)
                            try {
                                interactionCallbacks.onOpenNotification(
                                    conversationKey = key,
                                    source = NotificationOpenSource.OVERLAY_EXPANDED_TAP
                                )
                                recordTapDiagnostic("NOTIFICATION_CONTENT", "OPEN_NOTIFICATION", "DISPATCHED")
                            } catch (t: Throwable) {
                                recordTapDiagnostic("NOTIFICATION_CONTENT", "OPEN_NOTIFICATION", "FAILED", t.javaClass.simpleName)
                            }
                        }
                    } else {
                        null
                    }
                val textWidth = if (openClickListener != null) {
                    LinearLayout.LayoutParams.MATCH_PARENT
                } else {
                    LinearLayout.LayoutParams.WRAP_CONTENT
                }
                titleView?.apply {
                    layoutParams = LinearLayout.LayoutParams(textWidth, LinearLayout.LayoutParams.WRAP_CONTENT)
                    gravity = if (openClickListener != null) Gravity.CENTER_HORIZONTAL else Gravity.START
                    setOnClickListener(openClickListener)
                    isClickable = openClickListener != null
                }
                subtitleView?.apply {
                    layoutParams = LinearLayout.LayoutParams(textWidth, LinearLayout.LayoutParams.WRAP_CONTENT)
                    gravity = if (openClickListener != null) Gravity.CENTER_HORIZONTAL else Gravity.START
                    setOnClickListener(openClickListener)
                    isClickable = openClickListener != null
                }
                view.background = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = placement.cornerRadiusPx
                    setColor(bgHex.toColorInt())
                    setStroke((1f * density).toInt().coerceAtLeast(1), strokeHex.toColorInt())
                }
            }
        }
    }

    private fun bindArtworkOrAppIcon(view: ImageView?, artwork: Bitmap?, packageName: String?) {
        view ?: return
        if (artwork != null && !artwork.isRecycled) {
            view.setImageBitmap(artwork)
        } else {
            bindAppIconOnly(view, packageName)
        }
    }

    private fun bindAppIconOnly(
        view: ImageView?,
        packageName: String?,
        fallbackResId: Int = android.R.drawable.ic_media_play
    ) {
        view ?: return
        val drawable = packageName?.let { pkg ->
            runCatching { context.packageManager.getApplicationIcon(pkg) }.getOrNull()
        }
        if (drawable != null) {
            view.setImageDrawable(drawable)
        } else {
            view.setImageResource(fallbackResId)
        }
    }

    private fun detachOverlay() {
        sizeAnimator?.cancel()
        sizeAnimator = null
        val wm = windowManager ?: return
        val view = overlayView ?: return
        try {
            wm.removeViewImmediate(view)
        } catch (t: Throwable) {
            PrivacyLogger.w(TAG, "Error removing overlay view: ${t.javaClass.simpleName}")
        } finally {
            overlayView = null
            compactMediaRow = null
            mediaArtworkView = null
            mediaCameraSpacer = null
            mediaAppIconView = null
            expandedMediaRow = null
            expandedArtworkView = null
            expandedMediaTitleView = null
            expandedMediaArtistView = null
            prevButton = null
            playPauseButton = null
            nextButton = null
            appIconView = null
            titleView = null
            subtitleView = null
        }
    }

    private companion object {
        const val TAG = "OverlayController"
    }
}

/**
 * Deterministic touch state machine for the floating island overlay window.
 *
 * - Never steals child button clicks (`onInterceptTouchEvent` only intercepts real swipes).
 * - Replaces `GestureDetector` so small top-edge bezel drift never silently drops taps.
 * - Cancels long-press timers cleanly on move, up, cancel, and window detach.
 */
@SuppressLint("ViewConstructor", "ClickableViewAccessibility")
internal class OverlayTouchContainer(
    context: Context,
    private val touchSlopPx: Int,
    private val swipeThresholdPx: Float,
    private val longPressTimeoutMs: Long,
    private val onActionDown: () -> Unit,
    private val onActionUp: () -> Unit = {},
    private val onTap: (View) -> Unit,
    private val onLongPress: (View) -> Unit,
    private val onSwipe: (View, Float, Float) -> Boolean
) : LinearLayout(context) {

    private val handler = Handler(Looper.getMainLooper())
    private var downRawX = 0f
    private var downRawY = 0f
    private var longPressFired = false
    private var movedPastSlop = false
    private var tracking = false

    private val longPressRunnable = Runnable {
        if (tracking && !movedPastSlop) {
            longPressFired = true
            onLongPress(this)
        }
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> onActionDown()
            MotionEvent.ACTION_UP -> onActionUp()
        }
        return super.dispatchTouchEvent(ev)
    }

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downRawX = ev.rawX
                downRawY = ev.rawY
                movedPastSlop = false
                longPressFired = false
                tracking = true
                // Let clickable child controls handle their own ACTION_DOWN/ACTION_UP.
                return false
            }

            MotionEvent.ACTION_MOVE -> {
                if (!tracking) return false
                val dx = ev.rawX - downRawX
                val dy = ev.rawY - downRawY
                val dist = kotlin.math.hypot(dx.toDouble(), dy.toDouble()).toFloat()
                if (dist > touchSlopPx) {
                    movedPastSlop = true
                    handler.removeCallbacks(longPressRunnable)
                }
                // Intercept only on genuine swipe so child buttons never lose normal clicks.
                return kotlin.math.abs(dx) >= swipeThresholdPx || kotlin.math.abs(dy) >= swipeThresholdPx
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                tracking = false
                handler.removeCallbacks(longPressRunnable)
                return false
            }
        }
        return false
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downRawX = event.rawX
                downRawY = event.rawY
                movedPastSlop = false
                longPressFired = false
                tracking = true
                handler.removeCallbacks(longPressRunnable)
                handler.postDelayed(longPressRunnable, longPressTimeoutMs)
                return true
            }

            MotionEvent.ACTION_MOVE -> {
                val dx = event.rawX - downRawX
                val dy = event.rawY - downRawY
                val dist = kotlin.math.hypot(dx.toDouble(), dy.toDouble()).toFloat()
                if (dist > touchSlopPx) {
                    movedPastSlop = true
                    handler.removeCallbacks(longPressRunnable)
                }
                return true
            }

            MotionEvent.ACTION_UP -> {
                handler.removeCallbacks(longPressRunnable)
                if (!tracking) return false
                tracking = false
                if (longPressFired) return true

                val dx = event.rawX - downRawX
                val dy = event.rawY - downRawY
                if (kotlin.math.abs(dx) >= swipeThresholdPx || kotlin.math.abs(dy) >= swipeThresholdPx) {
                    onSwipe(this, dx, dy)
                    return true
                }
                onTap(this)
                return true
            }

            MotionEvent.ACTION_CANCEL -> {
                tracking = false
                handler.removeCallbacks(longPressRunnable)
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    override fun onDetachedFromWindow() {
        tracking = false
        handler.removeCallbacks(longPressRunnable)
        super.onDetachedFromWindow()
    }
}

