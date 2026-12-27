package dev.synapsecloud.synapse

import org.json.JSONObject

data class Status(
    val joined: Boolean,
    val running: Int,
    val completed: Int,
    val failed: Int,
    val message: String,
    val revoked: Boolean = false,
    val replaced: Boolean = false,
)

/** The native agent. It starts paused and ends with the process. */
object Agent {
    val supported: Boolean = try {
        System.loadLibrary("synapse_mobile")
        true
    } catch (_: UnsatisfiedLinkError) {
        false
    }

    @JvmStatic
    external fun start(
        server: String,
        token: String,
        name: String,
        device: String,
        onBattery: Boolean,
        concurrency: Int,
        memoryMb: Int,
        keyFile: String,
        workDir: String,
        shell: Array<String>,
    )

    @JvmStatic
    external fun setPaused(paused: Boolean)

    @JvmStatic
    external fun setOnBattery(onBattery: Boolean)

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
            revoked = json.getBoolean("revoked"),
            replaced = json.getBoolean("replaced"),
        )
    }
}
