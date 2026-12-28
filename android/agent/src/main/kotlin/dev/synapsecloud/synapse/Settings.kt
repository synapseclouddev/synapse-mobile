package dev.synapsecloud.synapse

import android.content.Context
import android.os.Build

/** Why the cluster stopped the worker for good. */
enum class Ended { REVOKED, REPLACED }

data class Settings(
    val server: String = "",
    val token: String = "",
    val name: String = Build.MODEL,
    val concurrency: Int = 1,
    val memoryMb: Int = 512,
    val rules: Rules = Rules(),
    val enabled: Boolean = false,
    val ended: Ended? = null,
) {
    fun save(context: Context) {
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit()
            .putString("server", server)
            .putString("token", token)
            .putString("name", name)
            .putInt("concurrency", concurrency)
            .putInt("memory", memoryMb)
            .putBoolean("charging", rules.charging)
            .putBoolean("wifi", rules.wifi)
            .putBoolean("screen_off", rules.screenOff)
            .putInt("battery", rules.battery)
            .putInt("temperature", rules.temperature)
            .putInt("start_hour", rules.startHour)
            .putInt("end_hour", rules.endHour)
            .putBoolean("enabled", enabled)
            .putString("ended", ended?.name)
            .apply()
    }

    companion object {
        private const val FILE = "settings"
        private val JOIN_TOKEN = Regex("syn_join_[0-9a-f]{64}")
        private val SERVER = Regex("https?://[^/\\s]+/?")

        fun validToken(token: String) = JOIN_TOKEN.matches(token)

        fun validServer(server: String) = SERVER.matches(server)

        fun load(context: Context): Settings {
            val saved = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
            val initial = Settings()
            val rules = initial.rules

            return Settings(
                server = saved.getString("server", null) ?: initial.server,
                token = saved.getString("token", null) ?: initial.token,
                name = saved.getString("name", null) ?: context.getString(R.string.default_name, Build.MODEL),
                concurrency = saved.getInt("concurrency", initial.concurrency),
                memoryMb = saved.getInt("memory", initial.memoryMb),
                rules = Rules(
                    charging = saved.getBoolean("charging", rules.charging),
                    wifi = saved.getBoolean("wifi", rules.wifi),
                    screenOff = saved.getBoolean("screen_off", rules.screenOff),
                    battery = saved.getInt("battery", rules.battery),
                    temperature = saved.getInt("temperature", rules.temperature),
                    startHour = saved.getInt("start_hour", rules.startHour),
                    endHour = saved.getInt("end_hour", rules.endHour),
                ),
                enabled = saved.getBoolean("enabled", initial.enabled),
                ended = Ended.entries.find { it.name == saved.getString("ended", null) },
            )
        }
    }
}
