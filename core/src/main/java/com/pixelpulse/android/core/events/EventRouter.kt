package com.pixelpulse.android.core.events

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

enum class EventPriority(val weight: Int) {
    LOW(1),
    NORMAL(2),
    HIGH(3),
    URGENT(4)
}

enum class PulseEventSource {
    SIMULATED_TEST_LAB,
    SYSTEM_PUBLIC_API
}

sealed interface PulseEvent {
    val id: String
    val slotKey: String
    val title: String
    val subtitle: String
    val priority: EventPriority
    val timestampMillis: Long
    val source: PulseEventSource
    val containsSensitiveUserText: Boolean

    data class Charging(
        override val id: String,
        override val title: String,
        override val subtitle: String,
        val batteryPercent: Int,
        val isFastCharging: Boolean,
        override val timestampMillis: Long,
        override val priority: EventPriority = EventPriority.NORMAL,
        override val source: PulseEventSource = PulseEventSource.SIMULATED_TEST_LAB
    ) : PulseEvent {
        override val slotKey: String = "charging"
        override val containsSensitiveUserText: Boolean = false
    }

    data class Notification(
        override val id: String,
        val appName: String,
        override val title: String,
        override val subtitle: String,
        val previewRedacted: Boolean = true,
        override val timestampMillis: Long,
        override val priority: EventPriority = EventPriority.HIGH,
        override val source: PulseEventSource = PulseEventSource.SIMULATED_TEST_LAB,
        val packageName: String? = null,
        val conversationKey: String? = null,
        val messageCount: Int = 1,
        val isAiSummary: Boolean = false,
        val summaryStatusNote: String? = null,
        val importanceHint: String? = null,
        val hasOriginalAction: Boolean = false
    ) : PulseEvent {
        override val slotKey: String = "notification:${conversationKey ?: appName}"
        override val containsSensitiveUserText: Boolean = true
    }

    data class Media(
        override val id: String,
        override val title: String,
        override val subtitle: String,
        val artist: String,
        val isPlaying: Boolean,
        val progressFraction: Float,
        override val timestampMillis: Long,
        override val priority: EventPriority = EventPriority.NORMAL,
        override val source: PulseEventSource = PulseEventSource.SIMULATED_TEST_LAB,
        val packageName: String? = null,
        val appName: String? = null,
        val canPlay: Boolean = false,
        val canPause: Boolean = false,
        val canSkipNext: Boolean = false,
        val canSkipPrevious: Boolean = false,
        val hasSessionActivity: Boolean = false,
        val hasArtwork: Boolean = false,
        val artworkVersion: Long = 0L
    ) : PulseEvent {
        override val slotKey: String = "media"
        override val containsSensitiveUserText: Boolean = false
    }

    data class Timer(
        override val id: String,
        override val title: String,
        override val subtitle: String,
        val remainingSeconds: Int,
        val totalSeconds: Int,
        override val timestampMillis: Long,
        override val priority: EventPriority = EventPriority.URGENT,
        override val source: PulseEventSource = PulseEventSource.SIMULATED_TEST_LAB
    ) : PulseEvent {
        override val slotKey: String = "timer:$id"
        override val containsSensitiveUserText: Boolean = false
    }
}

data class IslandRoutingState(
    val activeEvent: PulseEvent? = null,
    val queuedEvents: List<PulseEvent> = emptyList(),
    val recentHistory: List<PulseEvent> = emptyList(),
    val isExpanded: Boolean = false
)

/**
 * Deterministic, pure-Kotlin event router backing the Phase 1 Island preview
 * and future :pulsequeue module.
 *
 * Rules:
 * - Same `slotKey` replaces the previous event instead of duplicating chips.
 * - Active event is selected by highest [EventPriority.weight], then newest timestamp.
 * - Dismissing the active event promotes the next highest-priority queued event.
 */
class EventRouter(
    private val maxHistorySize: Int = 20
) {
    private val _state = MutableStateFlow(IslandRoutingState())
    val state: StateFlow<IslandRoutingState> = _state.asStateFlow()

    fun submit(event: PulseEvent): IslandRoutingState {
        _state.update { current ->
            val combined = buildList {
                current.activeEvent?.let(::add)
                addAll(current.queuedEvents)
            }.filterNot { it.slotKey == event.slotKey } + event

            val ordered = sortEvents(combined)
            val newHistory = (listOf(event) + current.recentHistory).take(maxHistorySize)

            current.copy(
                activeEvent = ordered.firstOrNull(),
                queuedEvents = ordered.drop(1),
                recentHistory = newHistory
            )
        }
        return _state.value
    }

    fun dismiss(eventId: String): IslandRoutingState {
        _state.update { current ->
            val remaining = buildList {
                current.activeEvent?.let(::add)
                addAll(current.queuedEvents)
            }.filterNot { it.id == eventId }

            val ordered = sortEvents(remaining)
            current.copy(
                activeEvent = ordered.firstOrNull(),
                queuedEvents = ordered.drop(1),
                isExpanded = if (ordered.isEmpty()) false else current.isExpanded
            )
        }
        return _state.value
    }

    fun setExpanded(expanded: Boolean) {
        _state.update { current ->
            current.copy(isExpanded = expanded)
        }
    }

    fun clearAll() {
        _state.update { current ->
            current.copy(
                activeEvent = null,
                queuedEvents = emptyList(),
                isExpanded = false
            )
        }
    }

    private fun sortEvents(events: List<PulseEvent>): List<PulseEvent> =
        events.sortedWith(
            compareByDescending<PulseEvent> { it.priority.weight }
                .thenByDescending { it.timestampMillis }
        )
}
