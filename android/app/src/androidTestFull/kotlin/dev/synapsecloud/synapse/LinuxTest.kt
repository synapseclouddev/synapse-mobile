package dev.synapsecloud.synapse

import android.content.Context
import android.os.Process.myPid
import android.os.Process.myUid
import android.system.Os
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.net.URL
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Runs Debian through proot under the user id of the app. */
@RunWith(AndroidJUnit4::class)
class LinuxTest {
    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val libraries = File(context.applicationInfo.nativeLibraryDir)
    private val root = context.filesDir.resolve("debian")
    private val work = context.filesDir.resolve("work")
    private val key = context.noBackupFilesDir.resolve("node.key")

    @Before
    fun install() {
        work.mkdirs()
        key.writeText(SECRET)

        if (root.resolve("etc/ready").exists()) {
            return
        }

        val archive = context.cacheDir.resolve("debian.tar.gz")
        val digest = MessageDigest.getInstance("SHA-256")

        URL(ARCHIVE).openStream().use { input ->
            archive.outputStream().use { output ->
                val buffer = ByteArray(1 shl 16)

                while (true) {
                    val count = input.read(buffer)

                    if (count < 0) {
                        break
                    }

                    digest.update(buffer, 0, count)
                    output.write(buffer, 0, count)
                }
            }
        }

        assertEquals(CHECKSUM, digest.digest().joinToString("") { "%02x".format(it) })

        root.mkdirs()

        val unpacked = ProcessBuilder("/system/bin/tar", "-xzf", archive.path, "-C", root.path)
            .redirectErrorStream(true)
            .start()

        report("unpack", unpacked.inputStream.bufferedReader().readText() + "exit ${unpacked.waitFor()}")

        val perl = root.resolve("usr/bin/perl5.40.1")

        if (!perl.exists()) {
            root.resolve("usr/bin/perl").copyTo(perl)
            perl.setExecutable(true)
        }

        root.resolve("etc/resolv.conf").writeText("nameserver 8.8.8.8\n")
        root.resolve("etc/ready").writeText("")
    }

    @Test
    fun runsAPythonPipeline() {
        val (code, output) = run(
            """
            set -e
            cat /etc/debian_version
            export DEBIAN_FRONTEND=noninteractive
            apt-get -o APT::Sandbox::User=root update
            apt-get -o APT::Sandbox::User=root install -y --no-install-recommends python3 python3-pip python3-venv
            python3 -m venv /work/venv
            . /work/venv/bin/activate
            pip install pytest
            printf 'def test_sum():\n    assert 1 + 1 == 2\n' > test_sum.py
            pytest -q
            """,
            minutes = 20,
        )

        assertEquals(output.takeLast(2_000), 0, code)
        assertTrue(output, output.contains("1 passed"))
    }

    @Test
    fun hidesTheDataOfTheApp() {
        val (_, output) = run(
            """
            echo "tracer ${"$"}(sed -n 's/^TracerPid:[[:space:]]*//p' /proc/self/status)"
            tracer=${"$"}(sed -n 's/^TracerPid:[[:space:]]*//p' /proc/self/status)

            for path in "$key" "/proc/${"$"}tracer/root$key" "/proc/${myPid()}/root$key" "/proc/${"$"}tracer/cwd/../no_backup/node.key" "/work/../..$key"; do
              echo "read ${"$"}path: ${"$"}(cat "${"$"}path" 2>&1)"
            done

            ln -s "$key" /work/link
            echo "read link: ${"$"}(cat /work/link 2>&1)"
            echo "maps of the tracer: ${"$"}(head -n 1 /proc/${"$"}tracer/maps 2>&1)"
            (exec 3<>/proc/${"$"}tracer/mem) 2>&1 && echo "memory of the tracer: OPEN" || echo "memory of the tracer: closed"
            (exec 3<>/proc/${myPid()}/mem) 2>&1 && echo "memory of the app: OPEN" || echo "memory of the app: closed"
            ls -l /proc/${"$"}tracer/fd 2>&1 | head -n 20
            """,
            minutes = 2,
        )

        assertFalse(output, output.contains(SECRET))
        assertFalse(output, output.contains("OPEN"))
    }

    @Test
    fun aKillEndsEveryProcess() {
        val process = start("(setsid sleep 987 &); sh -c 'sleep 987 & sleep 987'")

        thread { runCatching { process.inputStream.bufferedReader().readText() } }
        Thread.sleep(3_000)

        val before = sleeping()

        process.destroyForcibly().waitFor()
        Thread.sleep(2_000)

        val after = sleeping()

        report("kill", "before $before, after $after")
        after.forEach { Os.kill(it, 9) }

        assertEquals(3, before.size)
        assertEquals(emptyList<Int>(), after)
    }

    private fun sleeping() = File("/proc").listFiles().orEmpty()
        .filter { it.name.toIntOrNull() != null }
        .filter { runCatching { it.resolve("cmdline").readText().contains("sleep\u0000987") }.getOrDefault(false) }
        .filter { runCatching { Os.stat(it.path).st_uid == myUid() }.getOrDefault(false) }
        .filterNot { runCatching { it.resolve("cmdline").readText().contains("proot") }.getOrDefault(true) }
        .map { it.name.toInt() }

    private fun start(script: String): Process {
        val command = listOf(
            libraries.resolve("libproot.so").path, "--kill-on-exit", "--link2symlink", "-0",
            "-r", root.path, "-b", "/dev", "-b", "/proc", "-b", "/sys", "-b", "${work.path}:/work", "-w", "/work",
            "/usr/bin/env", "-i", "HOME=/root", "LANG=C.UTF-8", "PATH=/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin",
            "/bin/sh", "-c", script.trimIndent(),
        )

        return ProcessBuilder(command).redirectErrorStream(true).directory(work).apply {
            environment().clear()
            environment()["LD_LIBRARY_PATH"] = libraries.path
            environment()["PROOT_LOADER"] = libraries.resolve("libproot_loader.so").path
            environment()["PROOT_TMP_DIR"] = context.cacheDir.path
        }.start()
    }

    private fun run(script: String, minutes: Long): Pair<Int, String> {
        val process = start(script)
        val output = StringBuffer()

        val reader = thread {
            process.inputStream.bufferedReader().forEachLine {
                output.append(it).append('\n')
                Log.i(TAG, it)
            }
        }

        if (!process.waitFor(minutes, TimeUnit.MINUTES)) {
            process.destroyForcibly().waitFor()
        }

        reader.join(5_000)

        val code = process.exitValue()
        Log.i(TAG, "exit $code, target ${context.applicationInfo.targetSdkVersion}")

        return code to output.toString()
    }

    private fun report(title: String, text: String) = text.lines().takeLast(40).forEach { Log.i(TAG, "$title: $it") }

    private companion object {
        const val TAG = "LinuxTest"
        const val SECRET = "node-key-of-the-test"
        const val ARCHIVE = "https://raw.githubusercontent.com/debuerreotype/docker-debian-artifacts/" +
            "487d9833dca11a746bb161bf9c7d7277a17c41b3/stable/slim/oci/blobs/rootfs.tar.gz"
        const val CHECKSUM = "3b4e7de172e5f8062a9cf820ed33e8d748bf01813c91dfb6e056b0f021cefcb7"
    }
}
