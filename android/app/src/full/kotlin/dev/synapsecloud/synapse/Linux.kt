package dev.synapsecloud.synapse

import android.annotation.SuppressLint
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.net.LocalServerSocket
import android.net.LocalSocket
import android.net.LocalSocketAddress
import android.os.IBinder
import android.os.ParcelFileDescriptor
import android.os.Process
import android.util.Log
import java.io.File
import kotlin.concurrent.thread

/**
 * Hands the commands of the cluster to Synapse Linux, an app of its own that never gets the node key.
 *
 * The agent starts a small program in the place of `sh`. That program connects to a socket in the private storage of this
 * app, and this object passes the connected socket on.
 */
@SuppressLint("StaticFieldLeak")
object Linux {
    private const val TAG = "Linux"
    private const val COMPANION = "dev.synapsecloud.synapse.linux"
    private const val PERMISSION = "dev.synapsecloud.synapse.permission.RUN"

    private var bound: Context? = null
    private var listening: LocalSocket? = null

    @Volatile
    private var service: ILinux? = null

    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName, binder: IBinder) {
            service = ILinux.Stub.asInterface(binder)
        }

        override fun onServiceDisconnected(name: ComponentName) {
            service = null
        }

        override fun onBindingDied(name: ComponentName) = disconnect()
    }

    /** Whether the companion is there, signed with the key of this app. */
    fun trusted(context: Context) =
        context.packageManager.checkSignatures(context.packageName, COMPANION) == PackageManager.SIGNATURE_MATCH &&
            context.checkSelfPermission(PERMISSION) == PackageManager.PERMISSION_GRANTED

    /** The program that takes the place of `sh`. `-c` and the command follow it. */
    fun shell(context: Context): Array<String> {
        val client = File(context.applicationInfo.nativeLibraryDir).resolve("libsynapse_linux_client.so")

        return arrayOf(client.path, listen(context).path, System.getenv("PATH").orEmpty())
    }

    /** Why the worker has to wait for the companion. */
    fun blocked(context: Context): Reason? {
        connect(context.applicationContext)

        return when (runCatching { service?.state() }.getOrNull()) {
            ILinux.READY -> null
            ILinux.FAILED -> Reason.LINUX_FAILED
            else -> Reason.LINUX
        }
    }

    fun disconnect() {
        bound?.unbindService(connection)
        bound = null
        service = null
    }

    fun isolation(context: Context): Pair<Int, Int> = when {
        trusted(context) -> R.string.linux_ready to R.string.linux_ready_text
        installed(context) -> R.string.linux_foreign to R.string.linux_foreign_text
        else -> R.string.isolation to R.string.linux_absent_text
    }

    private fun installed(context: Context) =
        context.packageManager.checkSignatures(context.packageName, COMPANION) != PackageManager.SIGNATURE_UNKNOWN_PACKAGE

    private fun connect(context: Context) {
        if (bound != null) {
            return
        }

        val intent = Intent()
            .setComponent(ComponentName(COMPANION, "$COMPANION.CommandService"))
            .addFlags(Intent.FLAG_INCLUDE_STOPPED_PACKAGES)

        val found = runCatching {
            context.bindService(intent, connection, Context.BIND_AUTO_CREATE or Context.BIND_IMPORTANT)
        }

        found.exceptionOrNull()?.let { Log.w(TAG, "Synapse Linux refused the connection", it) }

        if (found.getOrDefault(false)) {
            bound = context
        } else {
            context.unbindService(connection)
        }
    }

    @Synchronized
    private fun listen(context: Context): File {
        val file = context.filesDir.resolve("linux.sock")

        if (listening != null) {
            return file
        }

        file.delete()

        val socket = LocalSocket().apply { bind(LocalSocketAddress(file.path, LocalSocketAddress.Namespace.FILESYSTEM)) }
        val server = LocalServerSocket(socket.fileDescriptor)

        listening = socket

        thread(name = "linux", isDaemon = true) {
            while (true) {
                runCatching { server.accept().use(::pass) }.exceptionOrNull()?.let { Log.w(TAG, "A command was not passed on", it) }
            }
        }

        return file
    }

    private fun pass(socket: LocalSocket) {
        check(socket.peerCredentials.uid == Process.myUid()) { "another app connected" }

        val linux = checkNotNull(service) { "Synapse Linux is not connected" }

        ParcelFileDescriptor.dup(socket.fileDescriptor).use(linux::run)
    }
}
