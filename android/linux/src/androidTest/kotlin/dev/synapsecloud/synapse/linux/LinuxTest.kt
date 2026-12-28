package dev.synapsecloud.synapse.linux

import android.content.Context
import android.os.ParcelFileDescriptor.AutoCloseInputStream
import android.os.Process
import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.synapsecloud.synapse.Agent
import dev.synapsecloud.synapse.AgentService
import dev.synapsecloud.synapse.Rules
import dev.synapsecloud.synapse.Settings
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** The script of the test sends a command to the cluster and reads its output. Synapse is not installed. */
@RunWith(AndroidJUnit4::class)
class LinuxTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context: Context = instrumentation.targetContext
    private val arguments = InstrumentationRegistry.getArguments()
    private val key = context.noBackupFilesDir.resolve("node.key")
    private val work = context.cacheDir.resolve("work")

    @Before
    fun prepare() {
        key.delete()
        work.deleteRecursively()
        work.mkdirs()

        until("Debian") { Debian.prepare(context) == null }
    }

    @After
    fun stop() {
        Settings.load(context).copy(enabled = false).save(context)
        AgentService.stop(context)
        until("the stop") { !AgentService.running }
    }

    @Test
    fun aCommandOfTheClusterRunsInDebian() {
        Settings(
            server = arguments.getString("server")!!,
            token = arguments.getString("token")!!,
            name = "linux",
            rules = Rules(charging = false, wifi = false, battery = 0, temperature = 60),
            enabled = true,
        ).save(context)

        AgentService.start(context)
        until("the command") { AgentService.running && Agent.read().run { completed + failed } > 0 }

        assertEquals(1, Agent.read().completed)
    }

    @Test
    fun debianDoesNotShowTheFilesOfTheApp() {
        val secret = "key ${System.nanoTime()}"

        key.writeText(secret)

        val storage = "/data/user/0/${context.packageName}"

        val attempts = listOf(
            "cat ${key.path}",
            "cat $storage/no_backup/node.key",
            "cat /data/data/${context.packageName}/no_backup/node.key",
            "ls $storage/no_backup",
            "cat $storage/shared_prefs/*",
            "cat ../no_backup/node.key",
            "ln -s ${key.path} link && cat link",
        )

        for (attempt in attempts) {
            val (code, text) = run("($attempt) && echo reached; echo tried")

            assertEquals(attempt, 0, code)
            assertTrue("$attempt: $text", text.endsWith("tried\n"))
            assertFalse("$attempt: $text", text.contains("reached") || text.contains(secret))
        }

        assertEquals(secret, key.readText())
    }

    @Test
    fun theCacheOfATaskStays() {
        val cache = context.noBackupFilesDir.resolve("cache/test").apply { mkdirs() }
        val variables = mapOf("SYNAPSE_CACHE" to cache.path, "PIP_CACHE_DIR" to "${cache.path}/pip")

        val (code, text) = run("echo kept > \$SYNAPSE_CACHE/file; echo \$PIP_CACHE_DIR", variables)

        assertEquals(text, 0, code)
        assertEquals("/cache/pip\n", text)
        assertEquals("kept\n", cache.resolve("file").readText())
    }

    @Test
    fun aCommandSeesTheTaskAndNothingOfTheApp() {
        work.resolve("in").writeText("of the task")

        val (code, text) = run("cat in; echo; id -u; env; echo changed > in; exit 3", mapOf("GIVEN" to "yes"))

        assertEquals(text, 3, code)
        assertTrue(text, text.startsWith("of the task\n0\n"))
        assertTrue(text, text.contains("GIVEN=yes") && text.contains("HOME=/root"))
        assertFalse(text, text.contains("ANDROID_"))
        assertEquals("changed\n", work.resolve("in").readText())
    }

    @Test
    fun theEndOfACommandEndsEveryProcess() {
        val line = "(setsid sleep 987 &); sh -c 'sleep 987 & sleep 987'"
        val process = launch(listOf("/system/bin/sh", "-c", "echo $$; exec \"$@\"", "sh") + command(line))

        try {
            val number = process.inputStream.bufferedReader().readLine().toInt()

            until("the processes", seconds = 60) { sleeping() == 3 }
            Process.killProcess(number)
            until("the end", seconds = 20) { sleeping() == 0 }
        } finally {
            process.destroyForcibly()
        }
    }

    private fun command(line: String) = Debian.shell(context).toList() + listOf("-c", line)

    private fun launch(command: List<String>, variables: Map<String, String> = emptyMap()): java.lang.Process =
        ProcessBuilder(command)
            .directory(work)
            .redirectErrorStream(true)
            .apply { environment().putAll(variables) }
            .start()

    private fun run(line: String, variables: Map<String, String> = emptyMap()): Pair<Int, String> {
        val process = launch(command(line), variables)
        val text = process.inputStream.bufferedReader().readText()

        return process.waitFor() to text
    }

    private fun sleeping() = shell("ps -A -o ARGS").lines().count { it.trim() == "sleep 987" }

    private fun shell(line: String) =
        AutoCloseInputStream(instrumentation.uiAutomation.executeShellCommand(line)).bufferedReader().readText()

    private fun until(what: String, seconds: Long = 600, done: () -> Boolean) {
        val deadline = SystemClock.elapsedRealtime() + seconds * 1_000

        while (!done()) {
            check(SystemClock.elapsedRealtime() < deadline) { "$what took too long: ${AgentService.describe(context)}" }
            SystemClock.sleep(250)
        }
    }
}
