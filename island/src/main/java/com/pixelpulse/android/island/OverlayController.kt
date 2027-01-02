package com.pixelpulse.android.island

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.text.TextUtils
import android.util.TypedValue
import android.view.GestureDetector
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.graphics.toColorInt
import com.pixelpulse.android.core.appearance.AppearancePreferences
import com.pixelpulse.android.core.appearance.IslandAnimationStyle
import com.pixelpulse.android.core.appearance.IslandSurfaceStyle
import com.pixelpulse.android.core.events.PulseEvent
import com.pixelpulse.android.core.layout.CameraAlignmentDiagnostics
import com.pixelpulse.android.core.layout.CutoutAwareLayoutStrategy
import com.pixelpulse.android.core.layout.CutoutRect
import com.pixelpulse.android.core.layout.OverlayIslandMode
import com.pixelpulse.android.core.layout.OverlayPlacement
import com.pixelpulse.android.core.logging.PrivacyLogger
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
    fun onOpenApp() {}
}

/**
 * Safe, camera-anchored WindowManager overlay controller.
 *
 * Coordinate-space invariant (fixes Pixel 10 477px shift & tall oval bug):
 * - Placement ALWAYS uses full-screen `(0, 0)` display geometry from [DisplayGeometryReader.read]
 *   with `Gravity.TOP | Gravity.START`, `LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS` (API 30+),
 *   and `fitInsetsTypes = 0`.
 * - NEVER feeds untranslated `overlayView.rootWindowInsets` back into placement math.
 * - Idle state is strictly circular (`width == height`) anchored on the estimated camera aperture.
 * - Active/Expanded states animate horizontally from the same camera anchor with controlled height.
 *
 * Safety invariants:
 * - Never attaches and NEVER sets [OverlayRuntimeState.masterSwitchEnabled] to `true`
 *   when `SYSTEM_ALERT_WINDOW` permission is denied.
 * - Uses `FLAG_NOT_FOCUSABLE | FLAG_NOT_TOUCH_MODAL` so touches outside the pill pass straight
 *   through to system notifications, status bar, and underlying apps.
 * - Detaches cleanly when disabled or revoked. Uses NO foreground service and NO wake lock.
 */
class OverlayController(
    private val context: Context
) {
    private val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as? WindowManager

    // Declare all mutable backing fields BEFORE _state because initialState() runs immediately
    // and invokes buildDiagnosticsSnapshot(), which reads currentAppearance.
    private var overlayView: LinearLayout? = null
    private var appIconView: ImageView? = null
    private var titleView: TextView? = null
    private var subtitleView: TextView? = null
    private var lastEvent: PulseEvent? = null
    private var lastExpanded: Boolean = false
    private var currentAppearance: AppearancePreferences = AppearancePreferences()
    private var sizeAnimator: ValueAnimator? = null
    private var interactionCallbacks: OverlayInteractionCallbacks = object : OverlayInteractionCallbacks {}

    private val _state = MutableStateFlow(initialState())
    val state: StateFlow<OverlayRuntimeState> = _state.asStateFlow()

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

    fun updateEvent(event: PulseEvent?, isExpanded: Boolean = false) {
        lastEvent = event
        lastExpanded = isExpanded
        if (!_state.value.masterSwitchEnabled) {
            refreshDiagnostics()
            return
        }
        if (!OverlayPermissionHelper.canDrawOverlays(context)) {
            refreshPermission()
            return
        }
        attachOrUpdateOverlay(event, isExpanded)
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

    private fun computePlacement(
        geometry: com.pixelpulse.android.core.layout.DisplayGeometrySnapshot,
        mode: OverlayIslandMode
    ): OverlayPlacement = CutoutAwareLayoutStrategy.computeCameraAnchoredPlacement(
        snapshot = geometry,
        mode = mode,
        activeWidthDp = currentAppearance.islandSize.widthDp,
        extraTopSpacingDp = currentAppearance.extraTopSpacingDp,
        idleMarginDp = currentAppearance.idleMarginDp,
        compactNotificationIconOnly = mode == OverlayIslandMode.ACTIVE && lastEvent is PulseEvent.Notification
    )

    private fun attachOrUpdateOverlay(event: PulseEvent?, isExpanded: Boolean) {
        val wm = windowManager ?: return
        val mode = CutoutAwareLayoutStrategy.resolveMode(event != null, isExpanded)

        // Always read authoritative full-screen display geometry (origin = (0, 0)).
        // Passing overlayView.rootWindowInsets without origin translation caused the 477px shift.
        val geometry = DisplayGeometryReader.read(context)
        val placement = computePlacement(geometry, mode)

        val view = overlayView ?: buildMinimalPillView()
        applyModeAndStyle(view, mode, placement, event)

        if (overlayView == null) {
            val params = buildWindowLayoutParams(placement)
            try {
                wm.addView(view, params)
                overlayView = view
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
                _state.value = _state.value.copy(
                    masterSwitchEnabled = false,
                    isOverlayShowing = false,
                    activationState = OverlayActivationState.DISABLED,
                    statusMessage = "Couldn't show the floating island right now.",
                    technicalStatus = "addView failed: ${t.javaClass.simpleName}"
                )
                return
            }
        } else {
            val params = view.layoutParams as? WindowManager.LayoutParams
            if (params != null) {
                animateLayoutUpdate(wm, view, params, placement)
            }
            _state.value = _state.value.copy(
                activationState = OverlayActivationState.ENABLED,
                lastPlacement = placement,
                statusMessage = if (mode == OverlayIslandMode.IDLE) {
                    "Aligned around your front camera."
                } else {
                    "Active at camera cutout."
                },
                technicalStatus = placement.strategySummary
            )
        }

        // Measure actual on-screen coordinates once WindowManager finishes laying out the view.
        view.post {
            if (overlayView === view) {
                captureMeasuredDiagnostics(view, mode, placement)
            }
        }
    }

    private fun animateLayoutUpdate(
        wm: WindowManager,
        view: View,
        params: WindowManager.LayoutParams,
        target: OverlayPlacement
    ) {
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
            runCatching { wm.updateViewLayout(view, params) }
            return
        }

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
                runCatching { wm.updateViewLayout(view, params) }
            }
            start()
        }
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
            gravity = Gravity.TOP or Gravity.START
            x = placement.xOffsetPx
            y = placement.yOffsetPx
            applyCutoutAndInsetFlags(this)
        }

    private fun applyCutoutAndInsetFlags(params: WindowManager.LayoutParams) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            params.layoutInDisplayCutoutMode =
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            // Prevents WindowManager from shifting y=0 below status bar / cutout.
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
        // Explicitly translate window-local rootWindowInsets by the overlay's measured screen origin
        // so diagnostics accurately compare raw vs transformed bounds without a 477px shift.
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

    @SuppressLint("ClickableViewAccessibility")
    private fun buildMinimalPillView(): LinearLayout {
        val density = context.resources.displayMetrics.density
        val swipeThresholdPx = 28f * density

        val container = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            elevation = 6f * density
            contentDescription = "PixelPulse floating island"
        }

        val appIcon = ImageView(context).apply {
            val iconPx = (18f * density).toInt()
            layoutParams = LinearLayout.LayoutParams(iconPx, iconPx).apply {
                gravity = Gravity.END or Gravity.CENTER_VERTICAL
            }
            scaleType = ImageView.ScaleType.FIT_CENTER
            visibility = View.GONE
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

        container.addView(appIcon)
        container.addView(title)
        container.addView(subtitle)

        val gestureDetector = GestureDetector(
            context,
            object : GestureDetector.SimpleOnGestureListener() {
                override fun onDown(e: MotionEvent): Boolean = true

                override fun onSingleTapConfirmed(e: MotionEvent): Boolean {
                    val mode = CutoutAwareLayoutStrategy.resolveMode(lastEvent != null, lastExpanded)
                    dispatchGestureAction(
                        view = container,
                        action = IslandGestureHandler.onSingleTap(mode, lastEvent != null),
                        isLongPress = false
                    )
                    return true
                }

                override fun onLongPress(e: MotionEvent) {
                    dispatchGestureAction(
                        view = container,
                        action = IslandGestureHandler.onLongPress(),
                        isLongPress = true
                    )
                }

                override fun onFling(
                    e1: MotionEvent?,
                    e2: MotionEvent,
                    velocityX: Float,
                    velocityY: Float
                ): Boolean {
                    if (e1 == null) return false
                    val mode = CutoutAwareLayoutStrategy.resolveMode(lastEvent != null, lastExpanded)
                    val action = IslandGestureHandler.onSwipe(
                        deltaX = e2.rawX - e1.rawX,
                        deltaY = e2.rawY - e1.rawY,
                        thresholdPx = swipeThresholdPx,
                        mode = mode,
                        hasActiveEvent = lastEvent != null
                    )
                    if (action != IslandGestureAction.NONE) {
                        dispatchGestureAction(view = container, action = action, isLongPress = false)
                        return true
                    }
                    return false
                }
            }
        )

        container.setOnTouchListener { _, event ->
            gestureDetector.onTouchEvent(event)
        }

        appIconView = appIcon
        titleView = title
        subtitleView = subtitle
        return container
    }

    private fun dispatchGestureAction(
        view: View,
        action: IslandGestureAction,
        isLongPress: Boolean
    ) {
        if (currentAppearance.hapticsEnabled && action != IslandGestureAction.NONE) {
            val constant = if (isLongPress) {
                HapticFeedbackConstants.LONG_PRESS
            } else {
                HapticFeedbackConstants.VIRTUAL_KEY
            }
            view.performHapticFeedback(constant)
        }
        when (action) {
            IslandGestureAction.EXPAND -> interactionCallbacks.onSetExpanded(true)
            IslandGestureAction.COLLAPSE -> interactionCallbacks.onSetExpanded(false)
            IslandGestureAction.DISMISS_ACTIVITY -> lastEvent?.let { interactionCallbacks.onDismissEvent(it.id) }
            IslandGestureAction.OPEN_APP -> {
                val notif = lastEvent as? PulseEvent.Notification
                val key = notif?.conversationKey
                if (key != null) {
                    interactionCallbacks.onOpenNotification(
                        conversationKey = key,
                        source = NotificationOpenSource.OVERLAY_LONG_PRESS
                    )
                } else {
                    interactionCallbacks.onOpenApp()
                }
            }
            IslandGestureAction.NONE -> Unit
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

        if (mode == OverlayIslandMode.IDLE) {
            // Strictly circular AMOLED-black cutout ring — no text, no elongated oval.
            view.orientation = LinearLayout.VERTICAL
            view.gravity = Gravity.CENTER
            view.setPadding(0, 0, 0, 0)
            appIconView?.visibility = View.GONE
            titleView?.visibility = View.GONE
            titleView?.setOnClickListener(null)
            subtitleView?.visibility = View.GONE
            subtitleView?.setOnClickListener(null)
            view.background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor("#FF000000".toColorInt())
                setStroke((1.2f * density).toInt().coerceAtLeast(1), strokeHex.toColorInt())
            }
        } else if (mode == OverlayIslandMode.ACTIVE && event is PulseEvent.Notification) {
            // Compact notification state: ONE small originating app icon beside the camera, zero text.
            view.orientation = LinearLayout.HORIZONTAL
            view.gravity = Gravity.END or Gravity.CENTER_VERTICAL
            val padEnd = (8f * density).toInt()
            view.setPadding(0, 0, padEnd, 0)
            titleView?.visibility = View.GONE
            titleView?.setOnClickListener(null)
            subtitleView?.visibility = View.GONE
            subtitleView?.setOnClickListener(null)
            appIconView?.apply {
                visibility = View.VISIBLE
                contentDescription = "Notification from ${event.appName}"
                val drawable = event.packageName?.let { pkg ->
                    runCatching { context.packageManager.getApplicationIcon(pkg) }.getOrNull()
                }
                if (drawable != null) {
                    setImageDrawable(drawable)
                } else {
                    setImageResource(android.R.drawable.ic_popup_reminder)
                }
            }
            view.background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = placement.cornerRadiusPx
                setColor(bgHex.toColorInt())
                setStroke((1f * density).toInt().coerceAtLeast(1), strokeHex.toColorInt())
            }
        } else {
            view.orientation = LinearLayout.VERTICAL
            view.gravity = Gravity.CENTER
            val padH = (currentAppearance.islandSize.horizontalPaddingDp * density).toInt()
            val padV = (8f * density).toInt()
            view.setPadding(padH, padV, padH, padV)
            appIconView?.visibility = View.GONE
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
            // In expanded real-notification mode, widen the text tap target so tapping anywhere
            // on the notification title/body invokes the original contentIntent directly.
            val openClickListener: View.OnClickListener? =
                if (mode == OverlayIslandMode.EXPANDED &&
                    event is PulseEvent.Notification &&
                    event.conversationKey != null &&
                    event.hasOriginalAction
                ) {
                    val key = event.conversationKey!!
                    View.OnClickListener {
                        if (currentAppearance.hapticsEnabled) {
                            it.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                        }
                        interactionCallbacks.onOpenNotification(
                            conversationKey = key,
                            source = NotificationOpenSource.OVERLAY_EXPANDED_TAP
                        )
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
            appIconView = null
            titleView = null
            subtitleView = null
        }
    }

    private companion object {
        const val TAG = "OverlayController"
    }
}
