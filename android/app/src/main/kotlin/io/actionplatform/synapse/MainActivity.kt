package io.actionplatform.synapse

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS
import android.widget.Button
import android.widget.EditText
import android.widget.Switch
import android.widget.TextView

class MainActivity : Activity() {
    private val handler = Handler(Looper.getMainLooper())

    private val refresh = object : Runnable {
        override fun run() {
            findViewById<TextView>(R.id.status).text = AgentService.describe(this@MainActivity)
            handler.postDelayed(this, 1_000)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.main)
        show(Settings.load(this))

        findViewById<Button>(R.id.toggle).setOnClickListener { toggle() }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 0)
        }
    }

    override fun onStart() {
        super.onStart()

        if (Settings.load(this).enabled && Agent.supported) {
            AgentService.start(this)
        }

        refresh.run()
    }

    override fun onStop() {
        handler.removeCallbacks(refresh)
        super.onStop()
    }

    private fun toggle() {
        val saved = Settings.load(this)

        if (saved.enabled) {
            val stopped = saved.copy(enabled = false)

            stopped.save(this)
            AgentService.stop(this)
            show(stopped)

            return
        }

        val settings = entered() ?: return

        settings.save(this)
        AgentService.start(this)
        show(settings)
        askForBattery()
    }

    /** Without the exemption, Android cuts the network of the agent while the phone is idle on its battery. */
    @SuppressLint("BatteryLife")
    private fun askForBattery() {
        if (getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(packageName)) {
            return
        }

        try {
            startActivity(Intent(ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName")))
        } catch (_: ActivityNotFoundException) {
            return
        }
    }

    private fun entered(): Settings? {
        val initial = Settings()
        val rules = initial.rules
        val server = field(R.id.server)
        val token = field(R.id.token)

        val valid = require(Settings.validServer(server.value()), server, R.string.error_server) &&
            require(Settings.validToken(token.value()), token, R.string.error_token) &&
            require(field(R.id.name).value().isNotEmpty(), field(R.id.name), R.string.error_name) &&
            require(Agent.supported, server, R.string.error_library)

        if (!valid) {
            return null
        }

        return Settings(
            server = server.value(),
            token = token.value(),
            name = field(R.id.name).value(),
            concurrency = number(R.id.concurrency, 1..Runtime.getRuntime().availableProcessors(), initial.concurrency),
            memoryMb = number(R.id.memory, 64..4096, initial.memoryMb),
            rules = Rules(
                charging = switch(R.id.charging).isChecked,
                wifi = switch(R.id.wifi).isChecked,
                screenOff = switch(R.id.screen_off).isChecked,
                battery = number(R.id.battery, 0..100, rules.battery),
                temperature = number(R.id.temperature, 25..60, rules.temperature),
                startHour = number(R.id.start_hour, 0..23, rules.startHour),
                endHour = number(R.id.end_hour, 0..23, rules.endHour),
            ),
            enabled = true,
        )
    }

    private fun show(settings: Settings) {
        val fields = mapOf(
            R.id.server to settings.server,
            R.id.token to settings.token,
            R.id.name to settings.name,
            R.id.concurrency to settings.concurrency.toString(),
            R.id.memory to settings.memoryMb.toString(),
            R.id.battery to settings.rules.battery.toString(),
            R.id.temperature to settings.rules.temperature.toString(),
            R.id.start_hour to settings.rules.startHour.toString(),
            R.id.end_hour to settings.rules.endHour.toString(),
        )

        val switches = mapOf(
            R.id.charging to settings.rules.charging,
            R.id.wifi to settings.rules.wifi,
            R.id.screen_off to settings.rules.screenOff,
        )

        for ((id, value) in fields) {
            field(id).setText(value)
            field(id).isEnabled = !settings.enabled
        }

        for ((id, value) in switches) {
            switch(id).isChecked = value
            switch(id).isEnabled = !settings.enabled
        }

        findViewById<Button>(R.id.toggle).setText(if (settings.enabled) R.string.stop else R.string.start)
    }

    private fun require(valid: Boolean, field: EditText, message: Int): Boolean {
        field.error = if (valid) null else getString(message)

        if (!valid) {
            field.requestFocus()
        }

        return valid
    }

    private fun field(id: Int): EditText = findViewById(id)

    private fun switch(id: Int): Switch = findViewById(id)

    private fun EditText.value() = text.toString().trim()

    private fun number(id: Int, allowed: IntRange, otherwise: Int) =
        (field(id).value().toIntOrNull() ?: otherwise).coerceIn(allowed)
}
