package com.pixelpulse.android.island

import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import com.pixelpulse.android.core.events.PulseEvent
import com.pixelpulse.android.core.layout.CutoutAwareLayoutStrategy
import com.pixelpulse.android.core.layout.OverlayPlacement
import com.pixelpulse.android.core.logging.PrivacyLogger
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class OverlayRuntimeState(
    val masterSwitchEnabled: Boolean = false,
    val isOverlayShowing: Boolean = false,
    val hasPermission: Boolean = false,
    val lastPlacement: OverlayPlacement? = null,
    val statusMessage: String = "Overlay disabled. Enable the master switch after granting permission."
)

/**
 * Minimal, safe WindowManager overlay prototype.
 *
 * Safety invariants:
 * - Never attaches without `SYSTEM_ALERT_WINDOW` permission AND master switch ON.
 * - Uses `FLAG_NOT_FOCUSABLE | FLAG_NOT_TOUCH_MODAL` so it does not trap input or
 *   obscure system dialogs.
 * - Positioned dynamically *below* the status bar / display cutout so status and
 *   privacy indicators remain completely unobstructed.
 * - Detaches cleanly when disabled. Uses NO foreground service and NO wake lock.
 */
class OverlayController(
    private val context: Context
) {
    private val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager

    private val _state = MutableStateFlow(
        OverlayRuntimeState(hasPermission = OverlayPermissionHelper.canDrawOverlays(context))
    )
    val state: StateFlow<OverlayRuntimeState> = _state.asStateFlow()

    private var overlayView: View? = null
    private var titleView: TextView? = null
    private var subtitleView: TextView? = null
    private var lastEvent: PulseEvent? = null

    fun refreshPermission() {
        val granted = OverlayPermissionHelper.canDrawOverlays(context)
        val enabled = _state.value.masterSwitchEnabled
        _state.value = _state.value.copy(
            hasPermission = granted,
            statusMessage = when {
                !granted && enabled -> "Permission revoked — overlay stopped cleanly."
                !granted -> "Overlay permission not granted yet."
                enabled && _state.value.isOverlayShowing -> "Overlay active safely below cutout."
                else -> "Permission granted. Ready when you enable the master switch."
            }
        )
        if (!granted && _state.value.isOverlayShowing) {
            detachOverlay()
        }
    }

    fun setMasterSwitchEnabled(enabled: Boolean) {
        if (!enabled) {
            detachOverlay()
            _state.value = _state.value.copy(
                masterSwitchEnabled = false,
                isOverlayShowing = false,
                statusMessage = "Overlay disabled by master switch. All overlay views removed."
            )
            return
        }

        val granted = OverlayPermissionHelper.canDrawOverlays(context)
        _state.value = _state.value.copy(
            masterSwitchEnabled = true,
            hasPermission = granted
        )
        if (!granted) {
            _state.value = _state.value.copy(
                isOverlayShowing = false,
                statusMessage = "Grant Display Over Other Apps permission to show the prototype."
            )
            return
        }

        attachOrUpdateOverlay(lastEvent)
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
        _state.value = _state.value.copy(
            isOverlayShowing = false,
            statusMessage = if (_state.value.masterSwitchEnabled) {
                "Overlay paused cleanly."
            } else {
                "Overlay disabled by master switch."
            }
        )
    }

    private fun attachOrUpdateOverlay(event: PulseEvent?) {
        val geometry = DisplayGeometryReader.read(context)
        val placement = CutoutAwareLayoutStrategy.computePlacement(
            snapshot = geometry,
            desiredWidthDp = 248f
        )

        val displayTitle = event?.title ?: "PixelPulse Ready"
        val displaySubtitle = when (event) {
            is PulseEvent.Notification -> if (event.previewRedacted) "${event.appName} • Preview hidden" else event.subtitle
            null -> "Prototype • Tap in app to test"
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
                windowManager.addView(view, params)
                overlayView = view
                _state.value = _state.value.copy(
                    isOverlayShowing = true,
                    lastPlacement = placement,
                    statusMessage = "Overlay active • ${placement.strategySummary}"
                )
            } catch (t: Throwable) {
                PrivacyLogger.e(TAG, "Failed to attach overlay view: ${t.javaClass.simpleName}")
                overlayView = null
                _state.value = _state.value.copy(
                    isOverlayShowing = false,
                    statusMessage = "Unable to show overlay (${t.javaClass.simpleName})."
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
                runCatching { windowManager.updateViewLayout(overlayView, params) }
            }
            _state.value = _state.value.copy(
                lastPlacement = placement,
                statusMessage = "Overlay active • ${placement.strategySummary}"
            )
        }

        titleView?.text = displayTitle
        subtitleView?.text = displaySubtitle
    }

    private fun buildMinimalPillView(): View {
        val density = context.resources.displayMetrics.density
        val padH = (16f * density).toInt()
        val padV = (10f * density).toInt()

        val background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = 28f * density
            setColor(Color.parseColor("#E60D1117"))
            setStroke((1f * density).toInt().coerceAtLeast(1), Color.parseColor("#FF2A3A52"))
        }

        val container = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            this.background = background
            setPadding(padH, padV, padH, padV)
            elevation = 8f * density
        }

        val title = TextView(context).apply {
            setTextColor(Color.parseColor("#FFE8EEF5"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            paint.isFakeBoldText = true
        }

        val subtitle = TextView(context).apply {
            setTextColor(Color.parseColor("#FF8AB4F8"))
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

    private fun detachOverlay() {
        val view = overlayView ?: return
        try {
            windowManager.removeViewImmediate(view)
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
