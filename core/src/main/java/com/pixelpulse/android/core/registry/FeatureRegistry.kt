package com.pixelpulse.android.core.registry

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * Canonical identifiers for all 16 PixelPulse 2.0 architectural domains.
 *
 * Only pragmatic modules with real Phase 1 code exist as Gradle subprojects.
 * Deferred areas stay registered here so navigation, feature flags, and roadmap
 * visibility remain consistent without empty placeholder modules.
 */
enum class FeatureId(val key: String) {
    CORE("core"),
    ISLAND("island"),
    PULSE_QUEUE("pulsequeue"),
    PULSE_SHELF("pulseshelf"),
    NOTIFICATIONS("notifications"),
    MEDIA("media"),
    CALLS("calls"),
    CHARGING("charging"),
    NAVIGATION("navigation"),
    TOOLS("tools"),
    CONNECTIVITY("connectivity"),
    INTELLIGENCE("intelligence"),
    CLIPBOARD("clipboard"),
    AUTOMATION("automation"),
    HARDWARE("hardware"),
    SETTINGS("settings")
}

enum class FeatureStatus(val label: String) {
    ACTIVE("Active in Phase 1"),
    SIMULATED("Simulated in Test Lab"),
    DEFERRED("Deferred")
}

enum class FeatureMilestone(val label: String) {
    PHASE_1("Phase 1 — Foundation"),
    PHASE_2("Phase 2 — Live Surfaces"),
    PHASE_3("Phase 3 — Shelf & Context"),
    PHASE_4("Phase 4 — Hardware & Clipboard")
}

data class FeatureDescriptor(
    val id: FeatureId,
    val title: String,
    val description: String,
    val gradleModule: String?,
    val status: FeatureStatus,
    val milestone: FeatureMilestone,
    val defaultEnabled: Boolean,
    val userToggleable: Boolean,
    val requiresPermissionNote: String? = null,
    val privacySensitive: Boolean = false
)

/**
 * Single source of truth for PixelPulse 2.0 modules, flags, and safe defaults.
 */
object FeatureRegistry {
    val features: List<FeatureDescriptor> = listOf(
        FeatureDescriptor(
            id = FeatureId.CORE,
            title = "Core Foundation",
            description = "Feature registry, event routing, cutout math, privacy logger, and AMOLED theme.",
            gradleModule = ":core",
            status = FeatureStatus.ACTIVE,
            milestone = FeatureMilestone.PHASE_1,
            defaultEnabled = true,
            userToggleable = false
        ),
        FeatureDescriptor(
            id = FeatureId.ISLAND,
            title = "Pulse Island",
            description = "Cutout-aware compact/expanded preview and optional WindowManager overlay prototype.",
            gradleModule = ":island",
            status = FeatureStatus.ACTIVE,
            milestone = FeatureMilestone.PHASE_1,
            defaultEnabled = true,
            userToggleable = true,
            requiresPermissionNote = "SYSTEM_ALERT_WINDOW is requested only after explanation and opt-in."
        ),
        FeatureDescriptor(
            id = FeatureId.INTELLIGENCE,
            title = "Gemini Nano Summarization",
            description = "On-device ML Kit GenAI Summarization API (AICore) with runtime checks, zero API key, and no cloud fallback.",
            gradleModule = ":intelligence",
            status = FeatureStatus.ACTIVE,
            milestone = FeatureMilestone.PHASE_1,
            defaultEnabled = true,
            userToggleable = true,
            privacySensitive = true
        ),
        FeatureDescriptor(
            id = FeatureId.AUTOMATION,
            title = "Proposal Automation",
            description = "Suggest-and-approve workflow using public Android APIs. Never executes consequential actions silently.",
            gradleModule = ":automation",
            status = FeatureStatus.ACTIVE,
            milestone = FeatureMilestone.PHASE_1,
            defaultEnabled = true,
            userToggleable = true
        ),
        FeatureDescriptor(
            id = FeatureId.SETTINGS,
            title = "Privacy & Settings",
            description = "Overlay kill switch, on-device AI controls, notification privacy exclusions, and appearance settings.",
            gradleModule = ":settings",
            status = FeatureStatus.ACTIVE,
            milestone = FeatureMilestone.PHASE_1,
            defaultEnabled = true,
            userToggleable = false
        ),
        FeatureDescriptor(
            id = FeatureId.PULSE_QUEUE,
            title = "PulseQueue",
            description = "Priority event queue. Minimal routing lives in :core; full module deferred.",
            gradleModule = null,
            status = FeatureStatus.DEFERRED,
            milestone = FeatureMilestone.PHASE_2,
            defaultEnabled = true,
            userToggleable = false
        ),
        FeatureDescriptor(
            id = FeatureId.CHARGING,
            title = "Charging Monitor",
            description = "Simulated in Test Lab. Live public battery broadcast listener deferred.",
            gradleModule = null,
            status = FeatureStatus.SIMULATED,
            milestone = FeatureMilestone.PHASE_2,
            defaultEnabled = true,
            userToggleable = true
        ),
        FeatureDescriptor(
            id = FeatureId.NOTIFICATIONS,
            title = "Notification Intelligence",
            description = "Optional NotificationListenerService with conversation grouping, per-app exclusions, silent filtering, and on-device Nano summaries.",
            gradleModule = ":island",
            status = FeatureStatus.ACTIVE,
            milestone = FeatureMilestone.PHASE_2,
            defaultEnabled = false,
            userToggleable = true,
            requiresPermissionNote = "Requires explicit Notification Access. Never uploads or logs notification text.",
            privacySensitive = true
        ),
        FeatureDescriptor(
            id = FeatureId.MEDIA,
            title = "Media Sessions",
            description = "Tracks active playback sessions (including YouTube) via public MediaSessionManager APIs with supported transport controls.",
            gradleModule = ":island",
            status = FeatureStatus.ACTIVE,
            milestone = FeatureMilestone.PHASE_2,
            defaultEnabled = true,
            userToggleable = true,
            requiresPermissionNote = "Requires Notification Access to observe active media sessions.",
            privacySensitive = true
        ),
        FeatureDescriptor(
            id = FeatureId.TOOLS,
            title = "Quick Tools & Timers",
            description = "Timer event simulated in Phase 1 Test Lab. Stopwatch and quick utilities deferred.",
            gradleModule = null,
            status = FeatureStatus.SIMULATED,
            milestone = FeatureMilestone.PHASE_3,
            defaultEnabled = true,
            userToggleable = true
        ),
        FeatureDescriptor(
            id = FeatureId.CALLS,
            title = "Calls",
            description = "Ongoing call surface using public telecom/notification APIs only. Deferred.",
            gradleModule = null,
            status = FeatureStatus.DEFERRED,
            milestone = FeatureMilestone.PHASE_2,
            defaultEnabled = false,
            userToggleable = true,
            privacySensitive = true
        ),
        FeatureDescriptor(
            id = FeatureId.PULSE_SHELF,
            title = "PulseShelf",
            description = "Pinned quick-access shelf inside expanded island. Deferred.",
            gradleModule = null,
            status = FeatureStatus.DEFERRED,
            milestone = FeatureMilestone.PHASE_3,
            defaultEnabled = false,
            userToggleable = true
        ),
        FeatureDescriptor(
            id = FeatureId.NAVIGATION,
            title = "Navigation",
            description = "Turn-by-turn progress capsule from standard navigation notifications. Deferred.",
            gradleModule = null,
            status = FeatureStatus.DEFERRED,
            milestone = FeatureMilestone.PHASE_3,
            defaultEnabled = false,
            userToggleable = true
        ),
        FeatureDescriptor(
            id = FeatureId.CONNECTIVITY,
            title = "Connectivity",
            description = "Public Bluetooth/Wi-Fi/hotspot status indicators. Deferred.",
            gradleModule = null,
            status = FeatureStatus.DEFERRED,
            milestone = FeatureMilestone.PHASE_3,
            defaultEnabled = false,
            userToggleable = true
        ),
        FeatureDescriptor(
            id = FeatureId.CLIPBOARD,
            title = "Clipboard Guard",
            description = "Foreground explicit-consent clipboard actions only (respects Android 10+ restrictions). Deferred.",
            gradleModule = null,
            status = FeatureStatus.DEFERRED,
            milestone = FeatureMilestone.PHASE_4,
            defaultEnabled = false,
            userToggleable = true,
            requiresPermissionNote = "Never reads or uploads clipboard contents in the background.",
            privacySensitive = true
        ),
        FeatureDescriptor(
            id = FeatureId.HARDWARE,
            title = "Hardware Status",
            description = "Public sensor, thermal, and audio output summaries. No hidden/private APIs. Deferred.",
            gradleModule = null,
            status = FeatureStatus.DEFERRED,
            milestone = FeatureMilestone.PHASE_4,
            defaultEnabled = false,
            userToggleable = true
        )
    )

    private val byId: Map<FeatureId, FeatureDescriptor> = features.associateBy { it.id }

    fun get(id: FeatureId): FeatureDescriptor =
        requireNotNull(byId[id]) { "Unregistered feature: $id" }

    fun activeModules(): List<FeatureDescriptor> =
        features.filter { it.gradleModule != null }

    fun deferredAreas(): List<FeatureDescriptor> =
        features.filter { it.gradleModule == null }

    fun defaultFlags(): Map<FeatureId, Boolean> =
        features.associate { it.id to it.defaultEnabled }
}

/**
 * Runtime feature flag state holder respecting non-toggleable core modules and safe defaults.
 */
interface FeatureFlagRepository {
    val flags: StateFlow<Map<FeatureId, Boolean>>
    fun isEnabled(id: FeatureId): Boolean
    fun setEnabled(id: FeatureId, enabled: Boolean): Boolean
    fun resetToDefaults()
}

class InMemoryFeatureFlagRepository(
    initialFlags: Map<FeatureId, Boolean> = FeatureRegistry.defaultFlags()
) : FeatureFlagRepository {

    private val _flags = MutableStateFlow(FeatureRegistry.defaultFlags() + initialFlags)
    override val flags: StateFlow<Map<FeatureId, Boolean>> = _flags.asStateFlow()

    override fun isEnabled(id: FeatureId): Boolean = _flags.value[id] ?: false

    override fun setEnabled(id: FeatureId, enabled: Boolean): Boolean {
        val descriptor = FeatureRegistry.get(id)
        if (!descriptor.userToggleable) return false
        _flags.update { current -> current + (id to enabled) }
        return true
    }

    override fun resetToDefaults() {
        _flags.value = FeatureRegistry.defaultFlags()
    }
}
