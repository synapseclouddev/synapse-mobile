package io.actionplatform.synapse

import android.content.Context
import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Joins the server given in the arguments, which has a job waiting. */
@RunWith(AndroidJUnit4::class)
class AgentTest {
    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val arguments = InstrumentationRegistry.getArguments()

    @After
    fun stop() {
        Settings.load(context).copy(enabled = false).save(context)
        AgentService.stop(context)
    }

    @Test
    fun obeysTheRulesAndRunsTheJob() {
        val open = Rules(charging = false, wifi = false, battery = 0, temperature = 60)
        val hour = Sensors(context).read().hour
        val closed = open.copy(startHour = (hour + 2) % 24, endHour = (hour + 3) % 24)

        start(closed)
        until("the pause") { AgentService.blocked == Reason.HOURS }
        SystemClock.sleep(3_000)
        assertEquals(0, Agent.read().completed)

        start(open)
        until("the job") { Agent.read().completed >= 2 }
        assertTrue(Agent.read().joined)
        assertEquals(0, Agent.read().failed)
    }

    private fun start(rules: Rules) {
        val settings = Settings(
            server = arguments.getString("server")!!,
            token = arguments.getString("token")!!,
            name = "emulator",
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
}
