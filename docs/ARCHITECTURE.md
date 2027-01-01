# PixelPulse 2.0 — Architecture & Phase 1 Design

## Pragmatic Gradle Module Structure

Only modules with real, tested Phase 1 code exist as Gradle subprojects. Deferred domains remain registered in [`:core`'s `FeatureRegistry`](../core/src/main/java/com/pixelpulse/android/core/registry/FeatureRegistry.kt) instead of empty placeholder modules.

| Module | Phase 1 Status | Responsibility |
| --- | --- | --- |
| `:app` | Active | Hilt DI graph, `MainActivity`, Navigation Compose shell, Dashboard, Test Lab, Permissions onboarding, and Cloud Consent Preview dialog. |
| `:core` | Active | `FeatureRegistry` (all 16 domains), `FeatureFlagRepository`, `PulseEvent` & priority `EventRouter`, `AutomationModels`, `CutoutAwareLayoutStrategy`, `PrivacyLogger`, and AMOLED Material 3 theme. |
| `:intelligence` | Active | `LocalIntelligenceProvider` (ML Kit GenAI Prompt API runtime check), `GeminiCloudProvider` (optional, off by default), `IntelligenceRouter` (zero silent cloud fallback), `CloudConsentManager` (single-use SHA-256-bound approval tickets), `SensitiveContentDetector`, and `AndroidKeystoreApiKeyStore`. |
| `:island` | Active | Compose compact/expanded `PulseIslandPreviewCard`, `DisplayGeometryReader`, `OverlayPermissionHelper`, and minimal safe `WindowManager` `OverlayController`. |
| `:automation` | Active | Proposal/approval `AutomationEngine` with local execution status history. Never executes consequential actions automatically. |
| `:settings` | Active | `SettingsScreen` (master overlay kill switch, on-device AI check, disabled-by-default cloud toggle, Keystore API key entry, feature flag toggles, privacy guarantees). |

### Deferred Feature Areas (No Empty Modules Created)

| Domain | Target Phase | Rationale & Public API Notes |
| --- | --- | --- |
| `pulsequeue` | Phase 2 | Minimal priority/slot routing lives in `:core`'s `EventRouter` for Phase 1. |
| `charging` | Phase 2 | Simulated in Test Lab. Live `ACTION_BATTERY_CHANGED` receiver deferred. |
| `notifications` | Phase 2 | Simulated in Test Lab. `NotificationListenerService` deferred with strict consent filtering. |
| `media` | Phase 2 | Simulated in Test Lab. Public `MediaSessionManager` / `MediaController` deferred. |
| `calls` | Phase 2 | Deferred. Will use public telecom/notification APIs only. |
| `pulseshelf` | Phase 3 | Pinned quick-access shelf inside expanded Island. |
| `navigation` | Phase 3 | Turn-by-turn capsule derived from standard navigation notifications. |
| `tools` | Phase 3 | Timer simulated in Test Lab; stopwatch and quick utilities deferred. |
| `connectivity` | Phase 3 | Public Bluetooth / Wi-Fi / hotspot summaries. |
| `clipboard` | Phase 4 | Android 10+ restricts background clipboard reads. Will operate strictly in foreground with explicit per-operation consent. |
| `hardware` | Phase 4 | Public sensor, thermal, and audio output summaries only (no private APIs). |

## ML Kit GenAI / Gemini Nano Findings

- Official dependency: `com.google.mlkit:genai-prompt:1.0.0` (uses Android **AICore** system service for Gemini Nano).
- Runtime conditions checked via `Generation.getClient().checkStatus()`: `AVAILABLE`, `DOWNLOADABLE`, `DOWNLOADING`, `UNAVAILABLE`, or exception (`CHECK_FAILED`).
- **No device assumptions**: PixelPulse does not assume every Pixel 10 feature is supported purely because the hardware is a Pixel.
- **Transitive dependency disclosure**: `com.google.mlkit:genai-prompt:1.0.0` brings in `play-services-basement`, `play-services-tasks`, and `com.google.android.datatransport:transport-backend-cct` internally for ML Kit/AICore operational plumbing. PixelPulse itself includes **zero** advertising SDKs, **zero** analytics trackers, and **zero** custom telemetry.
- Note: The ML Kit GenAI API Additional Terms of Service apply to using `com.google.mlkit:genai-prompt`.

## Toolchain

- **AGP**: `8.13.2`
- **Gradle Wrapper**: `8.13`
- **JDK**: `21` in CI (compatible bytecode target `17`)
- **Kotlin / KSP**: `2.2.21` / `2.2.21-2.0.4`
- **Hilt**: `2.57.2`
- **Compose BOM**: `2025.12.00`
- **SDK**: `minSdk = 29`, `compileSdk = 36`, `targetSdk = 36`, Build Tools `35.0.0`

## Overlay & Platform Limitations

- `SYSTEM_ALERT_WINDOW` is requested only after the explanation screen and explicit user action.
- The minimal prototype anchors **below** the runtime status bar / `DisplayCutout` bounds so clock, battery, microphone/camera privacy indicators, and system dialogs are never obscured.
- No foreground service or wake lock is used in Phase 1; Android may reclaim the process when backgrounded if the OS is under memory pressure.
- No Accessibility Service workarounds or private/hidden Android APIs are used.
