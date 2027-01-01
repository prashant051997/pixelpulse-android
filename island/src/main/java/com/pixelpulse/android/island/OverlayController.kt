package com.pixelpulse.android.island

import android.content.Context
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.graphics.toColorInt
import com.pixelpulse.android.core.appearance.AppearancePreferences
import com.pixelpulse.android.core.appearance.IslandSurfaceStyle
import com.pixelpulse.android.core.events.PulseEvent
import com.pixelpulse.android.core.layout.CameraAlignmentDiagnostics
import com.pixelpulse.android.core.layout.CutoutAwareLayoutStrategy
import com.pixelpulse.android.core.layout.CutoutRect
import com.pixelpulse.android.core.layout.OverlayIslandMode
import com.pixelpulse.android.core.layout.OverlayPlacement
import com.pixelpulse.android.core.logging.PrivacyLogger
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
 * Safe, camera-anchored WindowManager overlay controller.
 *
 * Coordinate-space invariant (fixes Pixel 10 double-inset bug):
 * - Uses `Gravity.TOP | Gravity.START`.
 * - On API 30+, sets `layoutInDisplayCutoutMode = LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS`
 *   AND `fitInsetsTypes = 0` so `(x, y)` map directly to physical screen pixels
 *   instead of being shifted down below the status bar and cutout by WindowManager.
 * - On API 29, sets `layoutInDisplayCutoutMode = LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES`.
 * - Never adds status bar inset on top of `DisplayCutout` coordinates.
 *
 * Safety invariants:
 * - Never attaches and NEVER sets [OverlayRuntimeState.masterSwitchEnabled] to `true`
 *   when `SYSTEM_ALERT_WINDOW` permission is denied.
 * - Uses `FLAG_NOT_FOCUSABLE | FLAG_NOT_TOUCH_MODAL` so system dialogs and back
 *   gestures remain completely unobstructed.
 * - Detaches cleanly when disabled or revoked. Uses NO foreground service and NO wake lock.
 */
class OverlayController(
    private val context: Context
) {
    private val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as? WindowManager

    // Declare mutable backing fields before _state because initialState() runs immediately
    // and invokes buildDiagnosticsSnapshot(), which reads currentAppearance.
    private var overlayView: LinearLayout? = null
    private var titleView: TextView? = null
    private var subtitleView: TextView? = null
    private var lastEvent: PulseEvent? = null
    private var lastExpanded: Boolean = false
    private var currentAppearance: AppearancePreferences = AppearancePreferences()

    private val _state = MutableStateFlow(initialState())
    val state: StateFlow<OverlayRuntimeState> = _state.asStateFlow()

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
        val diag = buildDiagnosticsSnapshot(
            mode = OverlayIslandMode.IDLE,
            placement = null,
            attached = false,
            measuredRect = null,
            viewInsetsSource = "WindowManager.currentWindowMetrics (detached)"
        )
        return OverlayRuntimeState(
            hasPermission = granted,
            activationState = if (granted) OverlayActivationState.DISABLED else OverlayActivationState.NEEDS_PERMISSION,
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
        val mode = resolveMode(lastEvent, lastExpanded)
        val view = overlayView
        if (view != null && _state.value.isOverlayShowing) {
            captureMeasuredDiagnostics(view, mode, _state.value.lastPlacement)
        } else {
            val geometry = DisplayGeometryReader.read(context)
            val placement = CutoutAwareLayoutStrategy.computeCameraAnchoredPlacement(
                snapshot = geometry,
                mode = mode,
                activeWidthDp = currentAppearance.islandSize.widthDp,
                extraTopSpacingDp = currentAppearance.extraTopSpacingDp
            )
            val diag = buildDiagnosticsSnapshot(
                mode = mode,
                placement = placement,
                attached = false,
                measuredRect = null,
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

    private fun resolveMode(event: PulseEvent?, isExpanded: Boolean): OverlayIslandMode = when {
        event == null -> OverlayIslandMode.IDLE
        isExpanded -> OverlayIslandMode.EXPANDED
        else -> OverlayIslandMode.ACTIVE
    }

    private fun attachOrUpdateOverlay(event: PulseEvent?, isExpanded: Boolean) {
        val wm = windowManager ?: return
        val mode = resolveMode(event, isExpanded)
        val geometry = DisplayGeometryReader.read(context, overlayView?.rootWindowInsets)
        val placement = CutoutAwareLayoutStrategy.computeCameraAnchoredPlacement(
            snapshot = geometry,
            mode = mode,
            activeWidthDp = currentAppearance.islandSize.widthDp,
            extraTopSpacingDp = currentAppearance.extraTopSpacingDp
        )

        val view = overlayView ?: buildMinimalPillView()
        applyModeAndStyle(view, mode, placement, event)

        val targetHeight = if (mode == OverlayIslandMode.IDLE) {
            placement.heightPx
        } else {
            WindowManager.LayoutParams.WRAP_CONTENT
        }

        if (overlayView == null) {
            val params = buildWindowLayoutParams(placement, targetHeight)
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
            val params = (view.layoutParams as? WindowManager.LayoutParams)?.apply {
                width = placement.maxWidthPx
                height = targetHeight
                gravity = Gravity.TOP or Gravity.START
                x = placement.xOffsetPx
                y = placement.yOffsetPx
                applyCutoutAndInsetFlags(this)
            }
            if (params != null) {
                runCatching { wm.updateViewLayout(view, params) }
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

        // Measure actual on-screen coordinates once WindowManager lays out the view.
        view.post {
            if (overlayView === view) {
                captureMeasuredDiagnostics(view, mode, placement)
            }
        }
    }

    private fun buildWindowLayoutParams(
        placement: OverlayPlacement,
        heightPx: Int
    ): WindowManager.LayoutParams =
        WindowManager.LayoutParams(
            placement.maxWidthPx,
            heightPx,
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
            // Critical: prevents WindowManager from shifting y=0 below status bar / cutout.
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
        val measured = if (view.width > 0 && view.height > 0) {
            CutoutRect(
                leftPx = location[0],
                topPx = location[1],
                rightPx = location[0] + view.width,
                bottomPx = location[1] + view.height
            )
        } else {
            null
        }
        val rootInsets = view.rootWindowInsets
        val geometry = DisplayGeometryReader.read(context, rootInsets)
        val updatedPlacement = CutoutAwareLayoutStrategy.computeCameraAnchoredPlacement(
            snapshot = geometry,
            mode = mode,
            activeWidthDp = currentAppearance.islandSize.widthDp,
            extraTopSpacingDp = currentAppearance.extraTopSpacingDp
        )
        val params = view.layoutParams as? WindowManager.LayoutParams
        val diag = CameraAlignmentDiagnostics(
            geometry = geometry,
            cameraRect = updatedPlacement.cameraRect,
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
            windowInsetsSource = if (rootInsets != null) {
                "overlayView.rootWindowInsets"
            } else {
                "WindowManager.currentWindowMetrics"
            }
        )
        _state.value = _state.value.copy(
            lastPlacement = updatedPlacement,
            diagnostics = diag
        )
    }

    private fun buildDiagnosticsSnapshot(
        mode: OverlayIslandMode,
        placement: OverlayPlacement?,
        attached: Boolean,
        measuredRect: CutoutRect?,
        viewInsetsSource: String
    ): CameraAlignmentDiagnostics {
        val geometry = DisplayGeometryReader.read(context)
        val effective = placement ?: CutoutAwareLayoutStrategy.computeCameraAnchoredPlacement(
            snapshot = geometry,
            mode = mode,
            activeWidthDp = currentAppearance.islandSize.widthDp,
            extraTopSpacingDp = currentAppearance.extraTopSpacingDp
        )
        return CameraAlignmentDiagnostics(
            geometry = geometry,
            cameraRect = effective.cameraRect,
            islandMode = mode,
            overlayAttached = attached,
            layoutParamsWidthPx = effective.maxWidthPx,
            layoutParamsHeightPx = effective.heightPx,
            gravityLabel = effective.gravityLabel,
            layoutParamsX = effective.xOffsetPx,
            layoutParamsY = effective.yOffsetPx,
            appliedStatusBarInsetPx = effective.appliedStatusBarInsetPx,
            cutoutLayoutModeLabel = cutoutModeLabel(),
            fitInsetsTypesLabel = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) "0 (none)" else "N/A (API 29)",
            plannedCenterXPx = effective.plannedCenterXPx,
            plannedCenterYPx = effective.plannedCenterYPx,
            measuredRect = measuredRect,
            windowInsetsSource = viewInsetsSource
        )
    }

    private fun cutoutModeLabel(): String =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            "LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS"
        } else {
            "LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES"
        }

    private fun buildMinimalPillView(): LinearLayout {
        val density = context.resources.displayMetrics.density

        val container = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            elevation = 6f * density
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
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }

        container.addView(title)
        container.addView(subtitle)

        titleView = title
        subtitleView = subtitle
        return container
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
            // Match physical camera diameter as a sleek circular cutout ring — no wide pill or text.
            view.setPadding(0, 0, 0, 0)
            titleView?.visibility = View.GONE
            subtitleView?.visibility = View.GONE
            val radius = (placement.maxWidthPx.coerceAtLeast(placement.heightPx)) / 2f
            view.background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                cornerRadius = radius
                setColor(bgHex.toColorInt())
                setStroke((1.2f * density).toInt().coerceAtLeast(1), strokeHex.toColorInt())
            }
        } else {
            val padH = (currentAppearance.islandSize.horizontalPaddingDp * density).toInt()
            val padV = (8f * density).toInt()
            val extraTop = ((placement.cameraRect?.heightPx ?: 0) / 3).coerceAtLeast(0)
            view.setPadding(padH, padV + if (mode == OverlayIslandMode.EXPANDED) extraTop else 0, padH, padV)
            titleView?.visibility = View.VISIBLE
            subtitleView?.visibility = if (mode == OverlayIslandMode.EXPANDED) View.VISIBLE else View.GONE
            titleView?.text = event?.title.orEmpty()
            subtitleView?.text = when (event) {
                is PulseEvent.Notification -> if (event.previewRedacted) "${event.appName} • Hidden" else event.subtitle
                null -> ""
                else -> event.subtitle
            }
            view.background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 28f * density
                setColor(bgHex.toColorInt())
                setStroke((1f * density).toInt().coerceAtLeast(1), strokeHex.toColorInt())
            }
        }
    }

    private fun detachOverlay() {
        val wm = windowManager ?: return
        val view = overlayView ?: return
        try {
            wm.removeViewImmediate(view)
        } catch (t: Throwable) {
            PrivacyLogger.w(TAG, "Error removing overlay view: ${t.javaClass.simpleName}")
        } finally {
            overlayView = null
            titleView = null
            subtitleView = null
        }
    }

    private companion object {
        const val TAG = "OverlayController"
    }
}
