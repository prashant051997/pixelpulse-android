package com.pixelpulse.android.core.appearance

enum class IslandSize(
    val label: String,
    val widthDp: Float,
    val verticalPaddingDp: Float,
    val horizontalPaddingDp: Float
) {
    COMPACT("Compact", widthDp = 212f, verticalPaddingDp = 8f, horizontalPaddingDp = 14f),
    STANDARD("Standard", widthDp = 248f, verticalPaddingDp = 10f, horizontalPaddingDp = 16f),
    LARGE("Large", widthDp = 288f, verticalPaddingDp = 12f, horizontalPaddingDp = 18f)
}

enum class IslandAnimationStyle(val label: String, val description: String) {
    GENTLE("Gentle", "Smooth, relaxed spring motion"),
    SNAPPY("Snappy", "Quick, crisp transitions"),
    MINIMAL("Minimal", "Reduced motion, instant fades")
}

enum class IslandSurfaceStyle(val label: String, val description: String) {
    PURE_BLACK("Pure black", "Blends seamlessly on OLED"),
    FROSTED_DARK("Soft dark", "Elevated charcoal capsule"),
    SUBTLE_BORDER("Outlined", "Thin accent rim")
}

enum class ThemeMode(val label: String) {
    SYSTEM("Match phone"),
    LIGHT("Light"),
    DARK("Dark")
}

data class AppearancePreferences(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val islandSize: IslandSize = IslandSize.STANDARD,
    val animationStyle: IslandAnimationStyle = IslandAnimationStyle.GENTLE,
    val surfaceStyle: IslandSurfaceStyle = IslandSurfaceStyle.PURE_BLACK,
    val dynamicColors: Boolean = true,
    val hapticsEnabled: Boolean = true,
    val extraTopSpacingDp: Float = 0f,
    val idleMarginDp: Float = 3f
) {
    companion object {
        const val MIN_EXTRA_SPACING_DP = 0f
        const val MAX_EXTRA_SPACING_DP = 32f
        const val MIN_IDLE_MARGIN_DP = 0f
        const val MAX_IDLE_MARGIN_DP = 12f
    }
}
