# PixelPulse 2.0

Native Kotlin + Jetpack Compose + Material 3 (AMOLED dark) companion app following Clean Architecture + MVVM with **local-first AI** and strict privacy guardrails.

> **Phone-only workflow:** Built, tested, linted, and packaged on GitHub Actions hosted Ubuntu runners — no laptop, local Android Studio, or local SDK required. Download the debug APK from the **Actions** tab (`pixelpulse-debug-apk` artifact).

## Phase 1 Highlights

- **Pragmatic multi-module architecture:** `:app`, `:core`, `:intelligence`, `:island`, `:automation`, `:settings` (all 16 planned domains tracked in `FeatureRegistry`; see [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md)).
- **Material 3 AMOLED Dashboard:** True-black OLED-friendly theme, interactive compact/expanded Island preview, cutout-aware geometry readout, and status tiles.
- **Safe Overlay Prototype:** Optional `WindowManager` prototype with an explanation onboarding screen, master kill switch, cutout-safe anchoring below status/privacy indicators, and zero foreground services or wake locks.
- **Local-First Intelligence:**
  - `MlKitGeminiNanoProvider` probes official ML Kit GenAI Prompt API (`com.google.mlkit:genai-prompt:1.0.0`) availability at runtime.
  - Optional `GeminiCloudProvider` is **disabled by default**, uses Android Keystore AES-256-GCM encryption for any user-supplied API key, and requires single-use SHA-256-bound per-operation payload consent.
  - **Zero silent cloud fallback.**
- **Proposal Automation:** Suggest-and-approve workflow showing rationale, exact public Android API contract, and affected app/data before execution.
- **Test Lab:** Simulated charging, notification (redacted), media, and timer events with live PulseQueue routing and automation proposal review.
- **CI Pipeline:** [`.github/workflows/android-build.yml`](.github/workflows/android-build.yml) runs unit tests, Android Lint, and `assembleDebug`, uploading `pixelpulse-debug-apk` with least-privilege permissions (`contents: read`).

## Privacy & Security Guarantees

- No advertising SDKs, analytics trackers, or hardcoded API keys.
- No Accessibility Service workarounds, private APIs, or deceptive privacy indicators.
- `android:allowBackup="false"` and encrypted datastore excluded from backups/transfers.
- Notifications, clipboard, OTPs, passwords, payment details, and screen content are never uploaded without explicit per-operation consent.

## Build & Verify (Cloud)

Push to `main`, open a PR, or run **Actions → Android Build & Verify → Run workflow**.
Commands executed on CI:
```bash
./gradlew --no-daemon testDebugUnitTest
./gradlew --no-daemon lintDebug
./gradlew --no-daemon assembleDebug
```
