package com.pixelpulse.android.island

import android.app.Activity
import android.content.Context
import android.content.res.Configuration
import android.graphics.RectF
import android.hardware.display.DisplayManager
import android.os.Build
import android.view.Display
import android.view.DisplayCutout
import android.view.Surface
import android.view.WindowInsets
import android.view.WindowManager
import com.pixelpulse.android.core.layout.CutoutCoordinateTransform
import com.pixelpulse.android.core.layout.CutoutRect
import com.pixelpulse.android.core.layout.DisplayGeometrySnapshot
import kotlin.math.roundToInt

/**
 * Reads runtime display bounds, density, rotation, status bar inset, and DisplayCutout
 * bounding rects / cutout paths using public Android APIs (never hardcoding Pixel 10 coordinates).
 *
 * Coordinate-space invariant:
 * - Default calls read from full-screen `WindowMetrics.windowInsets`, where window origin is `(0, 0)`.
 * - If [overrideWindowInsets] is supplied from a floating/non-fullscreen view, pass its actual
 *   screen origin via [windowOriginX] / [windowOriginY] so BOTH `boundingRects` and `getCutoutPath()`
 *   are explicitly translated into full-screen display coordinates while keeping raw bounds for diagnostics.
 */
object DisplayGeometryReader {

    fun read(
        context: Context,
        overrideWindowInsets: WindowInsets? = null,
        windowOriginX: Int = 0,
        windowOriginY: Int = 0,
        insetsSourceLabel: String? = null
    ): DisplayGeometrySnapshot {
        val displayManager = context.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager
        val defaultDisplay: Display? = displayManager?.getDisplay(Display.DEFAULT_DISPLAY)
        val rotationDegrees = rotationConstantToDegrees(defaultDisplay?.rotation ?: Surface.ROTATION_0)

        val metricsContext: Context = resolveDisplayContext(context, defaultDisplay)
        val resources = metricsContext.resources
        val dm = resources.displayMetrics
        val density = dm.density
        val densityDpi = dm.densityDpi
        val isLandscape = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE

        val statusBarFallbackPx = resources.getIdentifier("status_bar_height", "dimen", "android")
            .takeIf { it > 0 }
            ?.let(resources::getDimensionPixelSize)
            ?: (24f * density).toInt()

        val windowManager = metricsContext.getSystemService(Context.WINDOW_SERVICE) as? WindowManager

        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && windowManager != null) {
            val metrics = windowManager.currentWindowMetrics
            val bounds = metrics.bounds
            val usingOverride = overrideWindowInsets != null
            val insets = overrideWindowInsets ?: metrics.windowInsets
            val effectiveOriginX = if (usingOverride) windowOriginX else bounds.left
            val effectiveOriginY = if (usingOverride) windowOriginY else bounds.top
            val statusBarInsetTop = insets.getInsetsIgnoringVisibility(
                WindowInsets.Type.statusBars()
            ).top
            val cutout: DisplayCutout? = insets.displayCutout
            val rawCutoutRects = cutout?.boundingRects.orEmpty().map { rect ->
                CutoutRect(rect.left, rect.top, rect.right, rect.bottom)
            }
            val screenCutoutRects = rawCutoutRects.map { rect ->
                CutoutCoordinateTransform.windowToScreen(rect, effectiveOriginX, effectiveOriginY)
            }
            val rawPathRect = readCutoutPathRect(cutout)
            val screenPathRect = rawPathRect?.let { rect ->
                CutoutCoordinateTransform.windowToScreen(rect, effectiveOriginX, effectiveOriginY)
            }
            DisplayGeometrySnapshot(
                screenWidthPx = bounds.width(),
                screenHeightPx = bounds.height(),
                statusBarHeightPx = statusBarInsetTop.takeIf { it > 0 } ?: statusBarFallbackPx,
                density = density,
                densityDpi = densityDpi,
                displayRotationDegrees = rotationDegrees,
                windowMetricsLeftPx = bounds.left,
                windowMetricsTopPx = bounds.top,
                windowMetricsRightPx = bounds.right,
                windowMetricsBottomPx = bounds.bottom,
                displayCutoutAvailable = cutout != null,
                safeInsetTopPx = cutout?.safeInsetTop ?: 0,
                safeInsetBottomPx = cutout?.safeInsetBottom ?: 0,
                safeInsetLeftPx = cutout?.safeInsetLeft ?: 0,
                safeInsetRightPx = cutout?.safeInsetRight ?: 0,
                statusBarInsetTopPx = statusBarInsetTop,
                cutoutRects = screenCutoutRects,
                isLandscape = isLandscape,
                coordinateSpace = "FULL_SCREEN_WINDOW_METRICS (fitInsetsTypes=0)",
                windowOriginXPx = effectiveOriginX,
                windowOriginYPx = effectiveOriginY,
                rawCutoutRects = rawCutoutRects,
                cutoutPathRect = screenPathRect,
                rawCutoutPathRect = rawPathRect,
                insetsSourceLabel = insetsSourceLabel
                    ?: if (usingOverride) "overlayView.rootWindowInsets (translated)" else "WindowManager.currentWindowMetrics"
            )
        } else {
            @Suppress("DEPRECATION")
            val cutout: DisplayCutout? = overrideWindowInsets?.displayCutout
            val rawCutoutRects = cutout?.boundingRects.orEmpty().map { rect ->
                CutoutRect(rect.left, rect.top, rect.right, rect.bottom)
            }
            val screenCutoutRects = rawCutoutRects.map { rect ->
                CutoutCoordinateTransform.windowToScreen(rect, windowOriginX, windowOriginY)
            }
            DisplayGeometrySnapshot(
                screenWidthPx = dm.widthPixels,
                screenHeightPx = dm.heightPixels,
                statusBarHeightPx = statusBarFallbackPx,
                density = density,
                densityDpi = densityDpi,
                displayRotationDegrees = rotationDegrees,
                windowMetricsLeftPx = 0,
                windowMetricsTopPx = 0,
                windowMetricsRightPx = dm.widthPixels,
                windowMetricsBottomPx = dm.heightPixels,
                displayCutoutAvailable = cutout != null,
                safeInsetTopPx = cutout?.safeInsetTop ?: 0,
                safeInsetBottomPx = cutout?.safeInsetBottom ?: 0,
                safeInsetLeftPx = cutout?.safeInsetLeft ?: 0,
                safeInsetRightPx = cutout?.safeInsetRight ?: 0,
                statusBarInsetTopPx = statusBarFallbackPx,
                cutoutRects = screenCutoutRects,
                isLandscape = isLandscape,
                coordinateSpace = "DISPLAY_METRICS_API_29 (SHORT_EDGES)",
                windowOriginXPx = windowOriginX,
                windowOriginYPx = windowOriginY,
                rawCutoutRects = rawCutoutRects,
                cutoutPathRect = null,
                rawCutoutPathRect = null,
                insetsSourceLabel = insetsSourceLabel ?: "DisplayMetrics (API 29)"
            )
        }
    }

    private fun readCutoutPathRect(cutout: DisplayCutout?): CutoutRect? {
        if (cutout == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return null
        return runCatching {
            val path = cutout.cutoutPath ?: return null
            val bounds = RectF()
            path.computeBounds(bounds, true)
            if (bounds.isEmpty) return null
            CutoutRect(
                leftPx = bounds.left.roundToInt(),
                topPx = bounds.top.roundToInt(),
                rightPx = bounds.right.roundToInt(),
                bottomPx = bounds.bottom.roundToInt()
            ).takeIf { it.isValid() }
        }.getOrNull()
    }

    internal fun rotationConstantToDegrees(rotation: Int): Int = when (rotation) {
        Surface.ROTATION_90 -> 90
        Surface.ROTATION_180 -> 180
        Surface.ROTATION_270 -> 270
        else -> 0
    }

    private fun resolveDisplayContext(context: Context, defaultDisplay: Display?): Context {
        if (context is Activity) return context
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && context.isUiContext) return context
        return if (defaultDisplay != null) {
            context.createDisplayContext(defaultDisplay)
        } else {
            context
        }
    }
}
