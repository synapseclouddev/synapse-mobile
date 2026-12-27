package dev.synapsecloud.synapse

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Rect
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS
import android.text.Editable
import android.text.SpannableString
import android.text.Spanned
import android.text.TextWatcher
import android.text.method.PasswordTransformationMethod
import android.text.style.ImageSpan
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.WindowInsets
import android.view.inputmethod.InputMethodManager
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.Spinner
import android.widget.Switch
import android.widget.TextView
import dev.synapsecloud.synapse.notices.LicensesActivity

class MainActivity : Activity() {
    private val handler = Handler(Looper.getMainLooper())
    private var shown: Worker? = null

    private val refresh = object : Runnable {
        override fun run() {
            render(AgentService.worker(this@MainActivity))
            handler.postDelayed(this, 1_000)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.main)

        keepClearOfTheSystem()
        stackWhenNarrow()
        prepareFields()
        show(Settings.load(this))

        findViewById<Button>(R.id.toggle).setOnClickListener { toggle() }
        findViewById<Button>(R.id.licenses).setOnClickListener {
            startActivity(Intent(this, LicensesActivity::class.java))
        }

        val tabs = findViewById<RadioGroup>(R.id.tabs)

        tabs.setOnCheckedChangeListener { _, tab -> open(tab) }
        open(tabs.checkedRadioButtonId)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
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

    override fun onResume() {
        super.onResume()
        describeDevice()
        describeIsolation()
    }

    override fun onStop() {
        handler.removeCallbacks(refresh)
        super.onStop()
    }

    private fun open(tab: Int) {
        val screens = mapOf(
            R.id.tab_activity to R.id.activity,
            R.id.tab_connection to R.id.connection,
            R.id.tab_limits to R.id.limits,
        )

        for ((button, screen) in screens) {
            findViewById<View>(screen).visibility = if (button == tab) View.VISIBLE else View.GONE
        }

        val root = findViewById<View>(R.id.screens)

        root.requestFocus()
        getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(root.windowToken, 0)
        describeDevice()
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

        if (!valid()) {
            return
        }

        val settings = entered().copy(enabled = true)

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

    private fun valid(): Boolean {
        val invalid = listOf(
            Triple(R.id.server, R.id.server_error, R.string.error_server) to Settings.validServer(value(R.id.server)),
            Triple(R.id.token, R.id.token_error, R.string.error_token) to Settings.validToken(value(R.id.token)),
            Triple(R.id.name, R.id.name_error, R.string.error_name) to value(R.id.name).isNotEmpty(),
        ).filterNot { it.second }.map { it.first }

        if (invalid.isEmpty()) {
            return true
        }

        findViewById<RadioGroup>(R.id.tabs).check(R.id.tab_connection)

        for ((_, error, message) in invalid) {
            findViewById<TextView>(error).setText(message)
            findViewById<View>(error).visibility = View.VISIBLE
        }

        field(invalid.first().first).requestFocus()

        return false
    }

    private fun entered(): Settings {
        val initial = Settings()
        val rules = initial.rules

        return Settings(
            server = value(R.id.server),
            token = value(R.id.token),
            name = value(R.id.name),
            concurrency = number(R.id.concurrency, 1..Runtime.getRuntime().availableProcessors(), initial.concurrency),
            memoryMb = number(R.id.memory, 64..4096, initial.memoryMb),
            rules = Rules(
                charging = switch(R.id.charging).isChecked,
                wifi = switch(R.id.wifi).isChecked,
                screenOff = switch(R.id.screen_off).isChecked,
                battery = number(R.id.battery, 0..100, rules.battery),
                temperature = number(R.id.temperature, 25..60, rules.temperature),
                startHour = hour(R.id.start_hour).selectedItemPosition,
                endHour = hour(R.id.end_hour).selectedItemPosition,
            ),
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
        )

        val switches = mapOf(
            R.id.charging to settings.rules.charging,
            R.id.wifi to settings.rules.wifi,
            R.id.screen_off to settings.rules.screenOff,
        )

        val hours = mapOf(
            R.id.start_hour to settings.rules.startHour,
            R.id.end_hour to settings.rules.endHour,
        )

        for ((id, value) in fields) {
            field(id).setText(value)
        }

        for ((id, value) in switches) {
            switch(id).isChecked = value
        }

        for ((id, value) in hours) {
            hour(id).setSelection(value)
        }

        edit(!settings.enabled)
        describeDevice()
        render(AgentService.worker(this))
    }

    private fun edit(allowed: Boolean) {
        for (id in INPUTS) {
            findViewById<View>(id).isEnabled = allowed
        }

        for (id in listOf(R.id.connection_locked, R.id.limits_locked)) {
            findViewById<View>(id).visibility = if (allowed) View.GONE else View.VISIBLE
        }
    }

    private fun render(worker: Worker) {
        if (worker == shown) {
            return
        }

        if (shown?.enabled == true && !worker.enabled) {
            edit(true)
        }

        shown = worker

        val active = worker.phase == Phase.WAITING || worker.phase == Phase.RUNNING

        val color = when {
            active -> R.color.accent
            worker.phase == Phase.REVOKED || worker.phase == Phase.REPLACED -> R.color.error
            worker.enabled -> R.color.waiting
            else -> R.color.secondary
        }

        for (id in BADGES) {
            val badge = findViewById<TextView>(id)

            badge.setText(worker.phase.badge)
            badge.setBackgroundResource(if (active) R.drawable.badge_active else R.drawable.badge)
            badge.compoundDrawableTintList = ColorStateList.valueOf(getColor(color))
        }

        val state = findViewById<TextView>(R.id.state)

        state.setText(worker.phase.title)
        state.compoundDrawableTintList = ColorStateList.valueOf(getColor(color))

        findViewById<View>(R.id.summary).setBackgroundResource(if (active) R.drawable.card_active else R.drawable.card)
        findViewById<TextView>(R.id.detail).text = detail(worker)
        findViewById<TextView>(R.id.running).text = worker.status.running.toString()
        findViewById<TextView>(R.id.completed).text = worker.status.completed.toString()
        findViewById<TextView>(R.id.failed).text = worker.status.failed.toString()

        val toggle = findViewById<Button>(R.id.toggle)
        val ink = getColor(if (worker.enabled) R.color.text else R.color.on_accent)

        toggle.isEnabled = worker.enabled || Agent.supported
        toggle.alpha = if (toggle.isEnabled) 1f else 0.5f
        toggle.setTextColor(ink)
        toggle.setBackgroundResource(if (worker.enabled) R.drawable.button_secondary else R.drawable.button_primary)
        toggle.text = action(
            if (worker.enabled) R.string.stop else R.string.start,
            if (worker.enabled) R.drawable.stop else R.drawable.start,
            ink,
        )
    }

    private fun detail(worker: Worker): String {
        if (!Agent.supported) {
            return getString(R.string.error_library)
        }

        val text = getString(worker.phase.detail, worker.blocked?.let { getString(it.text) })

        return listOf(text, worker.status.message).filter(String::isNotEmpty).joinToString("\n")
    }

    private fun action(text: Int, icon: Int, color: Int): CharSequence {
        val size = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 12f, resources.displayMetrics).toInt()

        val image = getDrawable(icon)!!.mutate().apply {
            setBounds(0, 0, size, size)
            setTint(color)
        }

        return SpannableString("   ${getString(text)}").apply {
            setSpan(ImageSpan(image, ImageSpan.ALIGN_BASELINE), 0, 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
    }

    private fun describeDevice() {
        val settings = entered()

        findViewById<TextView>(R.id.device_name).text = settings.name.ifEmpty { getString(R.string.unnamed) }
        findViewById<TextView>(R.id.device_tasks).text = settings.concurrency.toString()
        findViewById<TextView>(R.id.device_memory).text = getString(R.string.megabytes, settings.memoryMb)
    }

    private fun prepareFields() {
        val hours = (0..23).map { getString(R.string.hour, it) }

        for (id in listOf(R.id.start_hour, R.id.end_hour)) {
            hour(id).adapter = ArrayAdapter(this, R.layout.hour, android.R.id.text1, hours)
        }

        val errors = mapOf(
            R.id.server to R.id.server_error,
            R.id.token to R.id.token_error,
            R.id.name to R.id.name_error,
        )

        for ((id, error) in errors) {
            field(id).addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(text: CharSequence?, start: Int, count: Int, after: Int) = Unit

                override fun onTextChanged(text: CharSequence?, start: Int, before: Int, count: Int) = Unit

                override fun afterTextChanged(text: Editable?) {
                    findViewById<View>(error).visibility = View.GONE
                }
            })
        }

        findViewById<View>(R.id.reveal).setOnClickListener { reveal() }
    }

    private fun describeIsolation() {
        val (title, text) = Linux.isolation(this)

        findViewById<TextView>(R.id.isolation).setText(title)
        findViewById<TextView>(R.id.isolation_text).setText(text)
    }

    private fun reveal() {
        val token = field(R.id.token)
        val button = findViewById<ImageButton>(R.id.reveal)
        val hidden = token.transformationMethod != null
        val cursor = token.selectionEnd

        token.transformationMethod = if (hidden) null else PasswordTransformationMethod.getInstance()
        token.setSelection(cursor.coerceAtLeast(0))
        button.setImageResource(if (hidden) R.drawable.eye_off else R.drawable.eye)
        button.contentDescription = getString(if (hidden) R.string.hide_token else R.string.show_token)
    }

    @Suppress("DEPRECATION")
    private fun keepClearOfTheSystem() {
        findViewById<View>(R.id.root).setOnApplyWindowInsetsListener { root, insets ->
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val types = WindowInsets.Type.systemBars() or
                    WindowInsets.Type.displayCutout() or
                    WindowInsets.Type.ime()
                val edges = insets.getInsets(types)
                val typing = insets.isVisible(WindowInsets.Type.ime())

                root.setPadding(edges.left, edges.top, edges.right, edges.bottom)
                findViewById<View>(R.id.navigation).visibility = if (typing) View.GONE else View.VISIBLE

                if (typing) {
                    root.post { reachFocusedField() }
                }
            } else {
                root.setPadding(
                    insets.systemWindowInsetLeft,
                    insets.systemWindowInsetTop,
                    insets.systemWindowInsetRight,
                    insets.systemWindowInsetBottom,
                )
            }

            insets
        }
    }

    private fun reachFocusedField() {
        val focused = currentFocus as? EditText ?: return
        val margin = (MARGIN_DP * resources.displayMetrics.density).toInt()

        focused.requestRectangleOnScreen(Rect(0, 0, focused.width, focused.height + margin))
    }

    private fun stackWhenNarrow() {
        val screen = resources.configuration

        if (screen.screenWidthDp / screen.fontScale >= ROOMY_DP) {
            return
        }

        for (id in BADGES) {
            val badge = findViewById<View>(id)
            val header = badge.parent as LinearLayout

            header.orientation = LinearLayout.VERTICAL
            header.gravity = Gravity.START
            header.getChildAt(0).layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT)
            badge.layoutParams = LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT)
        }

        for (id in listOf(R.id.counts, R.id.resources, R.id.protection, R.id.schedule)) {
            val pair = findViewById<LinearLayout>(id)

            pair.orientation = LinearLayout.VERTICAL

            for (index in 0 until pair.childCount) {
                pair.getChildAt(index).layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT)
            }
        }

        for (id in listOf(R.id.tab_activity, R.id.tab_connection, R.id.tab_limits)) {
            findViewById<RadioButton>(id).setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14f)
        }
    }

    private fun field(id: Int): EditText = findViewById(id)

    private fun switch(id: Int): Switch = findViewById(id)

    private fun hour(id: Int): Spinner = findViewById(id)

    private fun value(id: Int) = field(id).text.toString().trim()

    private fun number(id: Int, allowed: IntRange, otherwise: Int) =
        (value(id).toIntOrNull() ?: otherwise).coerceIn(allowed)

    private companion object {
        const val MARGIN_DP = 16
        const val ROOMY_DP = 300

        val INPUTS = listOf(
            R.id.server,
            R.id.token,
            R.id.name,
            R.id.concurrency,
            R.id.memory,
            R.id.charging,
            R.id.wifi,
            R.id.screen_off,
            R.id.battery,
            R.id.temperature,
            R.id.start_hour,
            R.id.end_hour,
        )

        val BADGES = listOf(R.id.activity_badge, R.id.connection_badge, R.id.limits_badge)
    }
}
