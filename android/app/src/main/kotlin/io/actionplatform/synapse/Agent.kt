package io.actionplatform.synapse

import org.json.JSONObject

data class Status(
    val joined: Boolean,
    val running: Int,
    val completed: Int,
    val failed: Int,
    val message: String,
)

/** The native agent. It starts paused and ends with the process. */
object Agent {
    val supported: Boolean = try {
        System.loadLibrary("synapse_android")
        true
    } catch (_: UnsatisfiedLinkError) {
        false
    }

    @JvmStatic
    external fun start(
        server: String,
        token: String,
        name: String,
        concurrency: Int,
        memoryMb: Int,
        keyFile: String,
        workDir: String,
    )

    @JvmStatic
    external fun setPaused(paused: Boolean)

    @JvmStatic
    external fun stop()

    @JvmStatic
    private external fun status(): String

    fun read(): Status {
        val json = JSONObject(status())

        return Status(
            joined = json.getBoolean("joined"),
            running = json.getInt("running"),
            completed = json.getInt("completed"),
            failed = json.getInt("failed"),
            message = json.getString("message"),
        )
    }
}
