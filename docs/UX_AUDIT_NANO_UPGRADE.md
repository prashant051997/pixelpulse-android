# PixelPulse 2.0 — UX Audit (Google Pixel Product Quality Upgrade)

**Date:** 2027-01-01  
**Design Standard:** [PIXEL_DESIGN_PHILOSOPHY.md](PIXEL_DESIGN_PHILOSOPHY.md)  
**Scope:** Every screen, dialog, empty state, and overlay surface in `prashant051997/pixelpulse-android`.

---

## Findings by Screen

| Surface | Issues Found | Action Taken |
| --- | --- | --- |
| **Home** | Clean base after M3 pass, but gives zero honest status for on-device Gemini Nano or Notification Access; bottom capability rows use generic preview copy. | Show truthful Gemini Nano capability status (`Checking` / `Download required` / `Ready` / `Temporarily unavailable` / `Unsupported`) and Notification Access readiness in one calm surface; keep technical metrics strictly in Developer tools. |
| **Island Studio** | Compact notification preview shows `"New message • New"` pill text instead of one small originating app icon beside the camera. | Update compact notification presentation to show a single crisp app badge/icon beside the camera with zero text covering status bar space; expanded state clearly labels `"AI summary • On-device"` and separates summary from original message count. |
| **Features** | Daily Experience lists Notifications as preview-only with no real listener toggle, per-app exclusion controls, or silent-notification filter. | Connect real Notification Intelligence controls (truthfully gated on Notification Access), silent-notification suppression, history cap, and per-app exclusion list; keep unbuilt tools honestly labeled `"Coming later"`. |
| **Appearance** | Clean M3 tonal layout, `ThemeMode`, `Dynamic color`, `idleMarginDp`, and `extraTopSpacingDp` all persisted. | Preserve all working controls; ensure compact spacing and `48dp+` touch targets. |
| **Settings** | Minimal 2-group layout works well; `"Version 2.0"` copy matches About. | Keep calm and concise; ensure AI preferences clearly lead with on-device Gemini Nano (no API key or login required). |
| **Permissions** | Notification access row displays static `"Not requested"` with no real system check or Settings intent. | Check `NotificationManagerCompat.getEnabledListenerPackages(context)` live; show accurate `Enabled` / `Needs permission` state and official `ACTION_NOTIFICATION_LISTENER_SETTINGS` button. |
| **AI preferences** | Still highlights `"Optional Gemini cloud AI"` alongside on-device AI as a co-equal toggle. | Lead with **On-device Gemini Nano** (live status, `Check availability`, `Download model` when `DOWNLOAD_REQUIRED`, zero API key/login/cloud fallback). Keep any legacy/optional cloud controls strictly behind `Advanced`. |
| **Advanced settings** | Mixes AI runtime check with API key controls prominently. | Clarify that primary summarization runs 100% on-device via ML Kit GenAI Summarization API (AICore). |
| **Developer tools** | Appropriately isolated; keeps camera alignment diagnostics, Test Lab, automation logs, and FeatureRegistry. | Retain unchanged so ordinary users never see internal jargon. |
| **Dialogs & empty states** | `CloudConsentPreviewDialog` uses native `AlertDialog` and M3 tokens; notification empty state needs concise copy when no summaries exist yet. | Keep calm, single-sentence empty states (`"No summarized conversations yet"`). |
| **Overlay (WindowManager)** | Compact `ACTIVE` notification mode renders text inside the pill instead of one small icon beside the camera. | Compact notification state shrinks to a camera-anchored single-app icon indicator; expanded view shows the concise summary, app name, AI-generated label, dismiss action, and route to the original notification. |
| **Theme & colors** | Hardcoded dark-only tokens and borders already removed from `app/` and `settings/` in `8ba1c7c`; `PulseIslandPreview` `ExpandedIslandSurface` still uses `PixelPulseColors.SurfaceContainerHighest` on progress tracks. | Replace remaining progress track & border constants inside `PulseIslandPreview.kt` with semantic M3 / subtle contrast tokens. |

---

## Dependency Hygiene Note
- Replaced `com.google.mlkit:genai-prompt:1.0.0` with **`com.google.mlkit:genai-summarization:1.0.0-beta1`** (latest release on Google Maven as of 2027-01-01).
- Zero Firebase Auth, Firestore, Analytics, Crashlytics, or Firebase AI Logic dependencies introduced.
- Transitive Maven note: `com.google.mlkit:genai-summarization:1.0.0-beta1` internally pulls ML Kit's lightweight `com.google.firebase:firebase-encoders` / `firebase-encoders-json` (JSON serialization helpers only, zero cloud services).
- No `kotlinx-coroutines-guava` dependency added; `ListenableFuture` is bridged via a minimal cancellation-safe `suspendCancellableCoroutine` helper.
