package dev.synapsecloud.synapse

import android.content.Context
import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Joins the server given in the arguments, which has a job waiting. */
@RunWith(AndroidJUnit4::class)
class AgentTest {
    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val arguments = InstrumentationRegistry.getArguments()
    private val open = Rules(charging = false, wifi = false, battery = 0, temperature = 60)

    @After
    fun stop() {
        Settings.load(context).copy(enabled = false).save(context)
        AgentService.stop(context)
        until("the stop") { !AgentService.running }
    }

    @Test
    fun obeysTheRulesAndRunsTheJob() {
        start(closed())
        until("the pause") { AgentService.blocked == Reason.HOURS }
        SystemClock.sleep(3_000)
        assertEquals(0, Agent.read().completed)

        start(open)
        until("the job") { Agent.read().completed >= 2 }
        assertTrue(Agent.read().joined)
        assertEquals(0, Agent.read().failed)
    }

    @Test
    fun aRevokedPhoneStopsAndJoinsAgainWithANewKey() {
        val key = context.noBackupFilesDir.resolve("node.key")

        start(closed(), REVOKED)
        until("the join") { AgentService.running && Agent.read().joined }
        val first = key.readText()

        until("the revocation") { Settings.load(context).ended == Ended.REVOKED }
        until("the stop") { !AgentService.running }
        assertFalse(key.exists())
        assertFalse(Settings.load(context).enabled)
        assertEquals(Phase.REVOKED, AgentService.worker(context).phase)

        start(closed(), REVOKED)
        until("the second join") { AgentService.running && Agent.read().joined }
        assertNotEquals(first, key.readText())
        assertNull(Settings.load(context).ended)
    }

    private fun closed(): Rules {
        val hour = Sensors(context).read().hour

        return open.copy(startHour = (hour + 2) % 24, endHour = (hour + 3) % 24)
    }

    private fun start(rules: Rules, name: String = "emulator") {
        val settings = Settings(
            server = arguments.getString("server")!!,
            token = arguments.getString("token")!!,
            name = name,
            rules = rules,
            enabled = true,
        )

        settings.save(context)
        AgentService.start(context)
    }

    private fun until(what: String, done: () -> Boolean) {
        val deadline = SystemClock.elapsedRealtime() + 120_000

        while (!done()) {
            check(SystemClock.elapsedRealtime() < deadline) { "$what took too long: ${AgentService.describe(context)}" }
            SystemClock.sleep(250)
        }
    }

    private companion object {
        /** The script of the test revokes the node with this name once it joins. */
        const val REVOKED = "revoke-me"
    }
}
