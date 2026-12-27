package dev.synapsecloud.synapse

import android.content.Context
import android.os.ParcelFileDescriptor.AutoCloseInputStream
import android.os.Process.myPid
import android.os.Process.myUid
import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** The script of the test installs Synapse Linux, sends a command to the cluster and reads its output. */
@RunWith(AndroidJUnit4::class)
class LinuxTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context: Context = instrumentation.targetContext
    private val arguments = InstrumentationRegistry.getArguments()
    private val key = context.noBackupFilesDir.resolve("node.key")
    private val work = context.cacheDir.resolve("work")

    @Before
    fun prepare() {
        assertTrue("Synapse Linux is not trusted", Linux.trusted(context))

        key.delete()
        work.deleteRecursively()
        work.mkdirs()

        until("Debian") { onMain { Linux.blocked(context) } == null }
    }

    @After
    fun stop() {
        Settings.load(context).copy(enabled = false).save(context)
        AgentService.stop(context)
        until("the stop") { !AgentService.running }
        onMain { Linux.disconnect() }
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
    fun aCommandCannotReachTheNodeKey() {
        val secret = "key ${System.nanoTime()}"

        key.writeText(secret)

        val storage = "/data/user/0/${context.packageName}"
        val memory = "/proc/${myPid()}"

        val attempts = listOf(
            "cat ${key.path}",
            "cat $storage/no_backup/node.key",
            "cat /data/data/${context.packageName}/no_backup/node.key",
            "ls $storage/no_backup",
            "cat $storage/shared_prefs/*",
            "cat $memory/root${key.path}",
            "cat $memory/environ",
            "cat $memory/maps",
            "exec 3< $memory/mem",
            "exec 3<> $memory/mem",
            "ls $memory/fd",
            "kill -0 ${myPid()}",
        )

        for (attempt in attempts) {
            val (code, text) = run("($attempt) && echo reached; echo tried")

            assertEquals(attempt, 0, code)
            assertTrue("$attempt: $text", text.endsWith("tried\n"))
            assertFalse("$attempt: $text", text.contains("reached") || text.contains(secret))
        }

        assertEquals(secret, asApp(context.packageName, "cat ${key.path}"))
        assertEquals("works", asApp(COMPANION, "echo works"))

        for (attempt in listOf("cat ${key.path}", "ls $storage/no_backup", "cat $memory/environ", "cat $memory/maps")) {
            assertEquals(attempt, "tried", asApp(COMPANION, "$attempt; echo tried"))
        }

        assertNotEquals(asApp(context.packageName, "id -u"), asApp(COMPANION, "id -u"))
        assertEquals(secret, key.readText())
    }

    @Test
    fun aCommandCannotPlantALinkToTheNodeKey() {
        key.writeText("key")

        val up = "../".repeat(12)
        val (code, _) = run(
            "ln -s ${key.path} absolute; ln -s ../../no_backup/node.key near; ln -s $up${key.path.drop(1)} far; echo fine > file",
        )

        assertEquals(0, code)
        assertEquals(listOf("file"), work.list()!!.toList())
        assertEquals("fine\n", work.resolve("file").readText())
    }

    @Test
    fun aCommandSeesTheTaskAndNothingOfTheApp() {
        work.resolve("in").writeText("of the task")

        val (code, text) = run("cat in; echo; id -u; env; echo changed > in; exit 3", mapOf("GIVEN" to "yes"))

        assertEquals(text, 3, code)
        assertTrue(text, text.startsWith("of the task\n0\n"))
        assertTrue(text, text.contains("GIVEN=yes") && text.contains("HOME=/root"))
        assertFalse(text, text.contains("ANDROID_") || text.contains(context.packageName + "/"))
        assertEquals("changed\n", work.resolve("in").readText())
    }

    @Test
    fun theEndOfTheClientEndsEveryProcess() {
        val process = start("(setsid sleep 987 &); sh -c 'sleep 987 & sleep 987'")

        try {
            until("the processes", seconds = 60) { sleeping() == 3 }
            process.destroyForcibly()
            until("the end", seconds = 20) { sleeping() == 0 }
        } finally {
            process.destroyForcibly()
        }
    }

    private fun start(line: String, variables: Map<String, String> = emptyMap()): Process =
        ProcessBuilder(Linux.shell(context).toList() + listOf("-c", line))
            .directory(work)
            .redirectErrorStream(true)
            .apply { environment().putAll(variables) }
            .start()

    private fun run(line: String, variables: Map<String, String> = emptyMap()): Pair<Int, String> {
        val process = start(line, variables)
        val text = process.inputStream.bufferedReader().readText()

        return process.waitFor() to text
    }

    private fun sleeping() = shell("ps -A -o ARGS").lines().count { it.trim() == "sleep 987" }

    /** Runs a command of Android with the rights of an app, outside proot. */
    private fun asApp(name: String, line: String): String {
        val file = File("/data/local/tmp/synapse-attempt.sh")

        shell("cp ${script(line)} ${file.path}")
        shell("chmod 644 ${file.path}")

        return shell("run-as $name sh ${file.path}").trim()
    }

    private fun script(line: String) =
        context.getExternalFilesDir(null)!!.resolve("attempt.sh").apply { writeText("exec 2>/dev/null\n$line\n") }.path

    private fun shell(line: String) =
        AutoCloseInputStream(instrumentation.uiAutomation.executeShellCommand(line)).bufferedReader().readText()

    private fun <T> onMain(block: () -> T): T {
        var result: Result<T>? = null

        instrumentation.runOnMainSync { result = runCatching(block) }

        return result!!.getOrThrow()
    }

    private fun until(what: String, seconds: Long = 600, done: () -> Boolean) {
        val deadline = SystemClock.elapsedRealtime() + seconds * 1_000

        while (!done()) {
            check(SystemClock.elapsedRealtime() < deadline) { "$what took too long: ${AgentService.describe(context)}" }
            SystemClock.sleep(250)
        }
    }

    private companion object {
        const val COMPANION = "dev.synapsecloud.synapse.linux"
    }
}
