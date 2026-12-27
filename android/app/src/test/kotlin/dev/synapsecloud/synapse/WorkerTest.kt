package dev.synapsecloud.synapse

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WorkerTest {
    private val joined = Status(joined = true, running = 0, completed = 3, failed = 1, message = "")

    private fun worker(status: Status = joined, blocked: Reason? = null) =
        Worker.of(enabled = true, running = true, blocked = blocked) { status }

    @Test
    fun `an agent that is off has no counts and is not asked for them`() {
        val stopped = Worker.of(enabled = false, running = true, blocked = null) { error("asked") }
        val starting = Worker.of(enabled = true, running = false, blocked = null) { error("asked") }

        assertEquals(Phase.STOPPED, stopped.phase)
        assertEquals(0, stopped.status.completed)
        assertFalse(stopped.enabled)
        assertEquals(Phase.STARTING, starting.phase)
        assertTrue(starting.enabled)
    }

    @Test
    fun `the phase follows the agent`() {
        assertEquals(Phase.JOINING, worker(joined.copy(joined = false)).phase)
        assertEquals(Phase.WAITING, worker().phase)
        assertEquals(Phase.RUNNING, worker(joined.copy(running = 2)).phase)
    }

    @Test
    fun `a broken rule shows its reason and keeps the counts`() {
        val paused = worker(blocked = Reason.HOURS)

        assertEquals(Phase.PAUSED, paused.phase)
        assertEquals(Reason.HOURS, paused.blocked)
        assertEquals(3, paused.status.completed)
    }
}
