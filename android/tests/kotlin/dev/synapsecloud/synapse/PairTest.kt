package dev.synapsecloud.synapse

import android.content.Context
import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** The script of the test runs this in both apps at the same time. */
@RunWith(AndroidJUnit4::class)
class PairTest {
    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val arguments = InstrumentationRegistry.getArguments()

    @After
    fun stop() {
        Settings().save(context)
        AgentService.stop(context)
    }

    @Test
    fun staysInTheClusterBesideTheOtherApp() {
        Settings(
            server = arguments.getString("server")!!,
            token = arguments.getString("token")!!,
            name = context.packageName,
            rules = Rules(charging = false, wifi = false, battery = 0, temperature = 60),
            enabled = true,
        ).save(context)

        AgentService.start(context)

        val deadline = SystemClock.elapsedRealtime() + 60_000

        while (!(AgentService.running && Agent.read().joined)) {
            check(SystemClock.elapsedRealtime() < deadline) { "the join took too long: ${AgentService.describe(context)}" }
            SystemClock.sleep(250)
        }

        SystemClock.sleep(60_000)

        assertTrue(AgentService.describe(context), Agent.read().joined)
        assertFalse(Agent.read().replaced)
        assertTrue(Settings.load(context).enabled)
    }
}
