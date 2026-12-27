package dev.synapsecloud.synapse.linux

import android.app.Service
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Binder
import android.os.IBinder
import android.os.ParcelFileDescriptor
import android.os.Process
import android.util.Log
import dev.synapsecloud.synapse.ILinux
import kotlin.concurrent.thread

/** Runs the commands that Synapse hands over. It accepts no other app, whatever permission that app has. */
class CommandService : Service() {
    private val binder = object : ILinux.Stub() {
        override fun state(): Int {
            checkCaller()

            return Debian.prepare(applicationContext)
        }

        override fun run(socket: ParcelFileDescriptor) {
            checkCaller()
            check(Debian.ready(applicationContext)) { "Debian is not installed" }

            val descriptor = socket.detachFd()

            thread(name = "command") { serve(descriptor) }
        }
    }

    override fun onCreate() {
        super.onCreate()

        if (!cleaned) {
            cleaned = true
            works().deleteRecursively()
        }
    }

    override fun onBind(intent: Intent?): IBinder = binder

    private fun serve(descriptor: Int) {
        val problem = Commands.serve(
            descriptor,
            Debian.program(this),
            Debian.variables(this),
            works().apply { mkdirs() }.path,
            cacheDir.resolve("tasks-cache").path,
        )

        if (problem.isNotEmpty()) {
            Log.w("CommandService", problem)
        }
    }

    private fun works() = noBackupFilesDir.resolve("works")

    private fun checkCaller() {
        val caller = Binder.getCallingUid()
        val signed = packageManager.checkSignatures(caller, Process.myUid()) == PackageManager.SIGNATURE_MATCH
        val synapse = packageManager.getPackagesForUid(caller).orEmpty().contentEquals(arrayOf(SYNAPSE))

        if (!signed || !synapse) {
            throw SecurityException("only Synapse may run commands")
        }
    }

    private companion object {
        const val SYNAPSE = "dev.synapsecloud.synapse"

        var cleaned = false
    }
}
