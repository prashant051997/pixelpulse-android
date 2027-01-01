package com.pixelpulse.android.automation

import com.pixelpulse.android.core.automation.ProposalStatus
import com.pixelpulse.android.core.events.PulseEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AutomationEngineTest {

    @Test
    fun lowBatteryChargingCreatesProposalWithoutAutoExecuting() {
        val engine = AutomationEngine()
        val event = PulseEvent.Charging(
            id = "chg-low",
            title = "Fast Charging",
            subtitle = "18%",
            batteryPercent = 18,
            isFastCharging = true,
            timestampMillis = 1_000L
        )

        val proposal = engine.evaluateEvent(event)
        assertNotNull(proposal)
        assertEquals(1, engine.state.value.pendingProposals.size)
        assertTrue(engine.state.value.executionHistory.isEmpty())
    }

    @Test
    fun approveAndExecuteRunsOnlyWhenExplicitlyApproved() {
        val engine = AutomationEngine()
        val event = PulseEvent.Notification(
            id = "ntf-1",
            appName = "Messages",
            title = "New Message",
            subtitle = "Hidden",
            timestampMillis = 1_000L
        )
        val proposal = requireNotNull(engine.evaluateEvent(event))
        var executed = false

        val record = engine.approveAndExecute(proposal.proposalId) {
            executed = true
            Result.success("Cleared preview locally")
        }

        assertTrue(executed)
        assertEquals(ProposalStatus.APPROVED_EXECUTED, record?.status)
        assertTrue(engine.state.value.pendingProposals.isEmpty())
        assertEquals(1, engine.state.value.executionHistory.size)
    }

    @Test
    fun dismissProposalRecordsStatusWithoutExecuting() {
        val engine = AutomationEngine()
        val event = PulseEvent.Media(
            id = "med-1",
            title = "Song",
            subtitle = "Playing",
            artist = "Artist",
            isPlaying = true,
            progressFraction = 0.2f,
            timestampMillis = 1_000L
        )
        val proposal = requireNotNull(engine.evaluateEvent(event))

        engine.dismissProposal(proposal.proposalId)

        assertTrue(engine.state.value.pendingProposals.isEmpty())
        assertEquals(
            ProposalStatus.DISMISSED,
            engine.state.value.executionHistory.first().status
        )
    }

    @Test
    fun failedExecutorRecordsBlockedStatus() {
        val engine = AutomationEngine()
        val event = PulseEvent.Timer(
            id = "tmr-1",
            title = "Timer",
            subtitle = "60s",
            remainingSeconds = 60,
            totalSeconds = 120,
            timestampMillis = 1_000L
        )
        val proposal = requireNotNull(engine.evaluateEvent(event))

        val record = engine.approveAndExecute(proposal.proposalId) {
            Result.failure(UnsupportedOperationException("No public API"))
        }

        assertEquals(ProposalStatus.BLOCKED_UNSUPPORTED_API, record?.status)
    }
}
