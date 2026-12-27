package dev.synapsecloud.synapse.linux

import android.app.Activity
import android.app.AlertDialog
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.WindowInsets
import android.widget.TextView
import dev.synapsecloud.synapse.ILinux

/** Says what this app is for. Synapse starts the work. */
class MainActivity : Activity() {
    private val handler = Handler(Looper.getMainLooper())

    private val refresh = object : Runnable {
        override fun run() {
            findViewById<TextView>(R.id.state).setText(state())
            handler.postDelayed(this, 1_000)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.main)
        keepClearOfTheSystem()

        findViewById<View>(R.id.licenses).setOnClickListener {
            AlertDialog.Builder(this)
                .setTitle(R.string.licenses)
                .setMessage(Debian.licenses(this))
                .setPositiveButton(android.R.string.ok, null)
                .show()
        }
    }

    override fun onStart() {
        super.onStart()
        refresh.run()
    }

    override fun onStop() {
        handler.removeCallbacks(refresh)
        super.onStop()
    }

    private fun state() = when (Debian.state(this)) {
        ILinux.READY -> R.string.state_ready
        ILinux.FAILED -> R.string.state_failed
        ILinux.PREPARING -> R.string.state_preparing
        else -> R.string.state_waiting
    }

    @Suppress("DEPRECATION")
    private fun keepClearOfTheSystem() {
        findViewById<View>(R.id.root).setOnApplyWindowInsetsListener { root, insets ->
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val edges = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())

                root.setPadding(edges.left, edges.top, edges.right, edges.bottom)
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
}
