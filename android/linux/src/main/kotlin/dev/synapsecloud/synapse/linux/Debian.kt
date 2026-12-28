package dev.synapsecloud.synapse.linux

import android.content.Context
import android.net.ConnectivityManager
import android.os.Build
import android.os.SystemClock
import android.util.Log
import dev.synapsecloud.synapse.Reason
import dev.synapsecloud.synapse.Reports
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.net.URL
import java.security.MessageDigest
import java.util.zip.GZIPInputStream
import kotlin.concurrent.thread

/** Debian for the commands of the cluster. They run through proot, with the rights of this app. */
object Debian {
    private const val TAG = "Debian"
    private const val RETRY_MS = 60_000L
    private const val PERL = "usr/bin/perl5.40.1"
    private const val PATH = "/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin"
    private const val IMAGES = "https://raw.githubusercontent.com/debuerreotype/docker-debian-artifacts"

    private class Image(val commit: String, val checksum: String)

    private val image = when (Build.SUPPORTED_64_BIT_ABIS.firstOrNull()) {
        "x86_64" -> Image(
            "487d9833dca11a746bb161bf9c7d7277a17c41b3",
            "3b4e7de172e5f8062a9cf820ed33e8d748bf01813c91dfb6e056b0f021cefcb7",
        )

        else -> Image(
            "c6456e3451089a15330de6fa33c75d47fa1ef247",
            "27f9300073fff2424dabbf4d00c5eab865239fe665f7c5a16ba009442ee9e309",
        )
    }

    private var working = false
    private var tried: Long? = null
    private var failed = false

    /** The program that takes the place of `sh`, on the folder it starts in. `-c` and the command follow it. */
    fun shell(context: Context): Array<String> {
        val libraries = File(context.applicationInfo.nativeLibraryDir)
        val launcher = arrayOf(libraries.resolve("libsynapse_linux.so").path, System.getenv("PATH").orEmpty())

        return launcher + variables(context) + arrayOf(
            "--", libraries.resolve("libproot.so").path, "--kill-on-exit", "--link2symlink", "-0",
            "-r", root(context).path, "-b", "/dev", "-b", "/proc", "-b", "/sys", "-b", ".:/work", "-w", "/work", "/bin/sh",
        )
    }

    private fun variables(context: Context): Array<String> {
        val libraries = File(context.applicationInfo.nativeLibraryDir)
        val temporary = context.cacheDir.resolve("proot").apply { mkdirs() }

        return arrayOf(
            "PATH=$PATH",
            "HOME=/root",
            "LANG=C.UTF-8",
            "TMPDIR=/tmp",
            "PROOT_LOADER=${libraries.resolve("libproot_loader.so").path}",
            "PROOT_TMP_DIR=${temporary.path}",
        )
    }

    /**
     * Why commands have to wait, or nothing when they can run. Downloads Debian once, and tries again a minute after a
     * failure. Keeps its name servers those of the phone.
     */
    @Synchronized
    fun prepare(context: Context): Reason? {
        if (root(context).exists()) {
            network(context)

            return null
        }

        if (!working && tried?.let { SystemClock.elapsedRealtime() - it < RETRY_MS } != true) {
            working = true
            thread(name = "debian") { attempt(context) }
        }

        return if (failed) Reason.LINUX_FAILED else Reason.LINUX
    }

    fun licenses(context: Context): String = listOf("NOTICE", "GPL-3.0", "LGPL-3.0", "GPL-2.0")
        .joinToString("\n\n\n") { name -> context.assets.open("licenses/$name.txt").bufferedReader().use { it.readText() } }

    private fun root(context: Context) = context.filesDir.resolve("debian-${image.checksum.take(12)}")

    private fun attempt(context: Context) {
        val result = runCatching { install(context) }

        result.exceptionOrNull()?.let {
            Log.w(TAG, "Debian was not installed", it)

            if (it !is IOException) {
                Reports.send(it)
            }
        }

        synchronized(this) {
            working = false
            failed = result.isFailure
            tried = SystemClock.elapsedRealtime()
        }
    }

    private fun install(context: Context) {
        val archive = context.cacheDir.resolve("debian.tar.gz")
        val partial = context.filesDir.resolve("debian-partial")

        try {
            remove(context)
            URL("$IMAGES/${image.commit}/stable/slim/oci/blobs/rootfs.tar.gz").openConnection().run {
                connectTimeout = 30_000
                readTimeout = 30_000
                getInputStream().use { download(it, archive) }
            }

            partial.mkdirs()
            unpack(archive, partial)
            configure(partial)

            check(partial.renameTo(root(context))) { "the files of Debian cannot be moved" }
        } finally {
            archive.delete()
        }
    }

    private fun remove(context: Context) {
        val old = context.filesDir.listFiles { file -> file.name.startsWith("debian-") }.orEmpty()

        if (old.isEmpty()) {
            return
        }

        ProcessBuilder(listOf("/system/bin/rm", "-rf") + old.map { it.path }).start().waitFor()
    }

    private fun download(input: InputStream, archive: File) {
        val digest = MessageDigest.getInstance("SHA-256")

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

        val checksum = digest.digest().joinToString("") { "%02x".format(it) }

        check(checksum == image.checksum) { "the download of Debian has the checksum $checksum" }
    }

    /** Android refuses hard links, so `tar` reports an error for the only one in the archive, a second name of perl. */
    private fun unpack(archive: File, target: File) {
        val process = ProcessBuilder("/system/bin/tar", "-xf", "-", "-C", target.path)
            .redirectErrorStream(true)
            .start()

        val messages = StringBuffer()
        val reader = thread { runCatching { process.inputStream.bufferedReader().forEachLine { messages.append(it).append('\n') } } }

        GZIPInputStream(archive.inputStream()).use { input -> process.outputStream.use { input.copyTo(it) } }
        process.waitFor()
        reader.join()

        val perl = target.resolve(PERL)

        if (!perl.exists()) {
            target.resolve("usr/bin/perl").copyTo(perl)
            perl.setExecutable(true, false)
        }

        val problems = messages.lines().filterNot { it.isBlank() || it.contains(PERL) || it.endsWith("had errors") }

        check(problems.isEmpty()) { problems.take(5).joinToString("\n") }
    }

    private fun configure(target: File) {
        target.resolve("etc/hosts").writeText("127.0.0.1 localhost\n::1 localhost\n")
        target.resolve("etc/resolv.conf").apply { delete() }.writeText("nameserver 8.8.8.8\n")
        target.resolve("etc/apt/apt.conf.d/99-synapse").writeText("APT::Sandbox::User \"root\";\n")
    }

    private fun network(context: Context) {
        val networks = context.getSystemService(ConnectivityManager::class.java)
        val servers = networks.getLinkProperties(networks.activeNetwork)?.dnsServers.orEmpty().filterNot { it.isLinkLocalAddress }

        if (servers.isEmpty()) {
            return
        }

        val text = servers.joinToString("") { "nameserver ${it.hostAddress}\n" }
        val file = root(context).resolve("etc/resolv.conf")

        if (runCatching { file.readText() }.getOrNull() != text) {
            file.writeText(text)
        }
    }
}
