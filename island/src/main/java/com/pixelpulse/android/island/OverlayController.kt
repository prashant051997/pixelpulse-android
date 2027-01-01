package com.pixelpulse.android.island

import android.content.Context
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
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
import com.pixelpulse.android.core.layout.CutoutAwareLayoutStrategy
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
    val statusMessage: String = "Off until you turn it on.",
    val technicalStatus: String = "WindowManager overlay detached."
)

/**
 * Minimal, safe WindowManager overlay controller.
 *
 * Safety invariants:
 * - Never attaches and NEVER sets [OverlayRuntimeState.masterSwitchEnabled] to `true`
 *   when `SYSTEM_ALERT_WINDOW` permission is denied.
 * - Uses `FLAG_NOT_FOCUSABLE | FLAG_NOT_TOUCH_MODAL` so system dialogs and back
 *   gestures remain completely unobstructed.
 * - Positioned dynamically *below* the status bar / display cutout so status and
 *   privacy indicators remain completely unobstructed.
 * - Detaches cleanly when disabled or revoked. Uses NO foreground service and NO wake lock.
 */
class OverlayController(
    private val context: Context
) {
    private val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as? WindowManager

    private val _state = MutableStateFlow(initialState())
    val state: StateFlow<OverlayRuntimeState> = _state.asStateFlow()

    private var overlayView: View? = null
    private var titleView: TextView? = null
    private var subtitleView: TextView? = null
    private var lastEvent: PulseEvent? = null
    private var currentAppearance: AppearancePreferences = AppearancePreferences()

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
        return OverlayRuntimeState(
            hasPermission = granted,
            activationState = if (granted) OverlayActivationState.DISABLED else OverlayActivationState.NEEDS_PERMISSION,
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
                "Active below your camera cutout."
            } else {
                "Ready to turn on."
            },
            technicalStatus = if (showing) {
                _state.value.lastPlacement?.strategySummary ?: "Overlay attached."
            } else {
                "SYSTEM_ALERT_WINDOW granted; overlay detached."
            }
        )
    }

    /**
     * Returns `true` if the requested switch state took effect, or `false` if blocked
     * (e.g. permission denied or unsupported device).
     */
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
            return false
        }

        _state.value = _state.value.copy(
            masterSwitchEnabled = true,
            hasPermission = true
        )
        attachOrUpdateOverlay(lastEvent)
        return _state.value.isOverlayShowing
    }

    fun applyAppearance(appearance: AppearancePreferences) {
        currentAppearance = appearance
        if (_state.value.masterSwitchEnabled && _state.value.hasPermission && overlayView != null) {
            applyStyleToView(overlayView!!)
            attachOrUpdateOverlay(lastEvent)
        }
    }

    fun updateEvent(event: PulseEvent?) {
        lastEvent = event
        if (!_state.value.masterSwitchEnabled) return
        if (!OverlayPermissionHelper.canDrawOverlays(context)) {
            refreshPermission()
            return
        }
        attachOrUpdateOverlay(event)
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
    }

    private fun attachOrUpdateOverlay(event: PulseEvent?) {
        val wm = windowManager ?: return
        val geometry = DisplayGeometryReader.read(context)
        val placement = CutoutAwareLayoutStrategy.computePlacement(
            snapshot = geometry,
            desiredWidthDp = currentAppearance.islandSize.widthDp,
            extraTopSpacingDp = currentAppearance.extraTopSpacingDp
        )

        val displayTitle = event?.title ?: "PixelPulse is on"
        val displaySubtitle = when (event) {
            is PulseEvent.Notification -> if (event.previewRedacted) "${event.appName} • Preview hidden" else event.subtitle
            null -> "Waiting for activity"
            else -> event.subtitle
        }

        if (overlayView == null) {
            val view = buildMinimalPillView()
            val params = WindowManager.LayoutParams(
                placement.maxWidthPx.coerceAtLeast(180),
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
                x = placement.xOffsetPx
                y = placement.yOffsetPx
            }

            try {
                wm.addView(view, params)
                overlayView = view
                _state.value = _state.value.copy(
                    isOverlayShowing = true,
                    activationState = OverlayActivationState.ENABLED,
                    lastPlacement = placement,
                    statusMessage = "Active below your camera cutout.",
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
            val params = (overlayView?.layoutParams as? WindowManager.LayoutParams)?.apply {
                width = placement.maxWidthPx.coerceAtLeast(180)
                x = placement.xOffsetPx
                y = placement.yOffsetPx
            }
            if (params != null) {
                runCatching { wm.updateViewLayout(overlayView, params) }
            }
            _state.value = _state.value.copy(
                activationState = OverlayActivationState.ENABLED,
                lastPlacement = placement,
                statusMessage = "Active below your camera cutout.",
                technicalStatus = placement.strategySummary
            )
        }

        titleView?.text = displayTitle
        subtitleView?.text = displaySubtitle
    }

    private fun buildMinimalPillView(): View {
        val density = context.resources.displayMetrics.density

        val container = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            elevation = 8f * density
        }

        val title = TextView(context).apply {
            setTextColor("#FFE8EEF5".toColorInt())
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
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
        applyStyleToView(container)
        return container
    }

    private fun applyStyleToView(view: View) {
        val density = context.resources.displayMetrics.density
        val padH = (currentAppearance.islandSize.horizontalPaddingDp * density).toInt()
        val padV = (currentAppearance.islandSize.verticalPaddingDp * density).toInt()
        view.setPadding(padH, padV, padH, padV)

        val (bgHex, strokeHex) = when (currentAppearance.surfaceStyle) {
            IslandSurfaceStyle.PURE_BLACK -> "#F2000000" to "#FF242B36"
            IslandSurfaceStyle.FROSTED_DARK -> "#E8161C26" to "#FF2E3A4D"
            IslandSurfaceStyle.SUBTLE_BORDER -> "#EE070A0F" to "#FF8AB4F8"
        }

        view.background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = 28f * density
            setColor(bgHex.toColorInt())
            setStroke((1f * density).toInt().coerceAtLeast(1), strokeHex.toColorInt())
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
