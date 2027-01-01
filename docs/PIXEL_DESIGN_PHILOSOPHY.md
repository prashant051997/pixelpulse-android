# PixelPulse — Google Pixel Product Design Philosophy

This is a **permanent product-design mandate** for all PixelPulse screens, overlays, interactions, and future phases.

## Core Principles

Before building or modifying any screen or feature, evaluate it against these 8 questions:

1. **Native integration:** Does this feel like a feature Google could have shipped with Pixel?
2. **Simplicity:** Can the same functionality be delivered with fewer UI elements and interactions?
3. **Context awareness:** Does the UI adapt to what the user is doing instead of permanently occupying screen space?
4. **Consistency:** Does it follow the same Material 3 design language across the entire application?
5. **System harmony:** Does it respect Android's native UI, navigation, notifications, permissions, and system behavior?
6. **Accessibility:** Is it comfortable across font sizes, display sizes, contrast settings, and TalkBack?
7. **Performance:** Are animations smooth, lightweight, and battery-conscious?
8. **Intelligence:** Does the feature genuinely help the user rather than simply displaying information?

## Concrete Design Rules

- **Material 3 foundation:** Use semantic `MaterialTheme.colorScheme.*` roles (`background`, `surface`, `surfaceContainerLow/High/Highest`, `onSurface`, `onSurfaceVariant`, `outlineVariant`, `primary`, `secondary`, `tertiary`, `error`) everywhere — never hardcode dark-only colors inside UI screens.
- **Light & dark themes:** Respect `isSystemInDarkTheme()` by default (`ThemeMode.SYSTEM`) and offer explicit `Light` and `Dark` overrides in Appearance. Use high-contrast semantic status tokens (`PixelPulseTheme.semanticColors`) so badges remain readable on both light and dark surfaces.
- **Android Dynamic Color:** Support Material You dynamic color palettes (`dynamicLightColorScheme` / `dynamicDarkColorScheme`) on Android 12+ (`API 31+`) while keeping a refined Pixel-inspired fallback scheme on older versions or when disabled.
- **Borderless tonal surfaces:** Prefer calm, borderless tonal container cards (`surfaceContainerLow` / `surfaceContainer`) and subtle `HorizontalDivider`s over repetitive `1.dp` hairline borders, heavy shadows, gradients, or decorative glow effects.
- **Native components first:** Use standard Material 3 `NavigationBar`, `Switch`, `Slider`, `FilterChip`, `AlertDialog`, `Button`, `OutlinedButton`, `HorizontalDivider`, and `SnackbarHost`.
- **Respect system UI:** Adapt edge-to-edge status and navigation bar appearance dynamically to the active light/dark theme; never obscure notifications, privacy indicators, or system navigation gestures.
- **Progressive disclosure:** Keep `Home`, `Island`, `Features`, and `Settings` calm and understandable to non-technical users. Keep provider diagnostics and test controls inside `Advanced` / `Developer tools`.
- **Usability over imitation:** Never sacrifice Android ergonomics or clarity just to imitate another platform's Dynamic Island.

## Pre-Completion Designer Review

Before marking any phase or feature complete, verify:
- Looks and behaves like stock Android / Pixel software in **both** Light and Dark themes.
- Uses no unnecessary borders, shadows, gradients, or technical jargon on primary screens.
- Maintains comfortable `48dp` touch targets, `sp` typography scaling, and clear accessibility labels.
- Only shows `Enabled` states when underlying Android permissions and APIs are truly active.
