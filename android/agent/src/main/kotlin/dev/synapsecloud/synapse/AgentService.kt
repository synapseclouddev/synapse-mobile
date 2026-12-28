package dev.synapsecloud.synapse

import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.os.BatteryManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings.Secure

/** Keeps the agent alive with a notification, and pauses it while a rule is broken. */
class AgentService : Service() {
    private val handler = Handler(Looper.getMainLooper())
    private val check = Runnable { check() }

    private val changes = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action != Intent.ACTION_BATTERY_CHANGED) {
                check()

                return
            }

            val source = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0)
            val due = SystemClock.elapsedRealtime() - checked >= CHECK_MS

            if (source != plugged || due) {
                plugged = source
                check()
            }
        }
    }

    private lateinit var sensors: Sensors
    private lateinit var wakeLock: PowerManager.WakeLock
    private lateinit var rules: Rules

    private var started = false
    private var checked = 0L
    private var plugged = 0
    private var shown = ""

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()

        sensors = Sensors(this)
        wakeLock = getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "synapse:agent")
        wakeLock.setReferenceCounted(false)

        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, getString(R.string.channel), NotificationManager.IMPORTANCE_LOW),
        )

        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_BATTERY_CHANGED)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_SCREEN_OFF)
        }

        registerReceiver(changes, filter)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        foreground()

        val settings = Settings.load(this)

        if (!settings.enabled) {
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()

            return START_NOT_STICKY
        }

        rules = settings.rules

        if (!started) {
            started = true
            getSystemService(NotificationManager::class.java).cancel(ENDED)
            join(settings)
        }

        check(woken = true)

        return START_STICKY
    }

    override fun onDestroy() {
        handler.removeCallbacks(check)
        unregisterReceiver(changes)
        getSystemService(AlarmManager::class.java).cancel(alarm())

        if (started) {
            started = false
            Agent.stop()
        }

        wakeLock.release()
        blocked = null
        running = false

        super.onDestroy()
    }

    private fun join(settings: Settings) {
        val tasks = cacheDir.resolve("tasks")

        if (!cleaned) {
            cleaned = true
            tasks.deleteRecursively()
        }

        Agent.start(
            settings.server,
            settings.token,
            settings.name,
            device(),
            !sensors.read().charging,
            settings.concurrency,
            settings.memoryMb,
            key().path,
            tasks.resolve(System.nanoTime().toString()).path,
            (application as AgentApp).shell(),
        )
    }

    private fun check(woken: Boolean = false) {
        if (!started) {
            return
        }

        checked = SystemClock.elapsedRealtime()

        val status = Agent.read()

        if (status.revoked || status.replaced) {
            end(if (status.revoked) Ended.REVOKED else Ended.REPLACED)

            return
        }

        val device = sensors.read()
        val reason = rules.blocked(device, blocked) ?: (application as AgentApp).preparing()

        Agent.setOnBattery(!device.charging)

        val changed = reason != blocked || !running

        if (changed) {
            Agent.setPaused(reason != null)
        }

        blocked = reason
        running = true

        if (reason == null || reason == Reason.LINUX) {
            wakeLock.acquire(WAKE_MS)
        } else {
            if (changed || woken) {
                wakeLock.acquire(REPORT_MS)
            }

            wakeLater()
        }

        val text = describe(this)

        if (text != shown) {
            getSystemService(NotificationManager::class.java).notify(NOTIFICATION, notification(text))
        }

        handler.removeCallbacks(check)
        handler.postDelayed(check, CHECK_MS)
    }

    /** A revoked key never joins again, so the next start makes a new one. */
    private fun end(ended: Ended) {
        if (ended == Ended.REVOKED) {
            key().delete()
        }

        Settings.load(this).copy(enabled = false, ended = ended).save(this)

        val title = if (ended == Ended.REVOKED) R.string.state_revoked else R.string.state_replaced
        val detail = if (ended == Ended.REVOKED) R.string.detail_revoked else R.string.detail_replaced

        getSystemService(NotificationManager::class.java)
            .notify(ENDED, builder(getString(title), getString(detail)).setAutoCancel(true).build())
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun key() = noBackupFilesDir.resolve("node.key")

    /** Android gives the same id to every app with this signing key, and each app is a node of its own. */
    @SuppressLint("HardwareIds")
    private fun device(): String {
        val phone = Secure.getString(contentResolver, Secure.ANDROID_ID).orEmpty()

        return if (phone.isEmpty()) "" else "$phone $packageName"
    }

    private fun wakeLater() {
        getSystemService(AlarmManager::class.java).setAndAllowWhileIdle(
            AlarmManager.ELAPSED_REALTIME_WAKEUP,
            SystemClock.elapsedRealtime() + ALARM_MS,
            alarm(),
        )
    }

    private fun alarm(): PendingIntent = PendingIntent.getForegroundService(
        this,
        0,
        Intent(this, AgentService::class.java),
        PendingIntent.FLAG_IMMUTABLE,
    )

    private fun foreground() {
        val notification = notification(describe(this))

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(NOTIFICATION, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIFICATION, notification)
        }
    }

    private fun notification(text: String): Notification {
        shown = text

        return builder(getString(R.string.app_name), text).setOngoing(true).setOnlyAlertOnce(true).build()
    }

    private fun builder(title: String, text: String): Notification.Builder {
        val open = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE,
        )

        return Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.notification)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(open)
    }

    companion object {
        private const val CHANNEL = "agent"
        private const val NOTIFICATION = 1
        private const val ENDED = 2
        private const val CHECK_MS = 10_000L
        private const val WAKE_MS = 60_000L
        private const val REPORT_MS = 20_000L
        private const val ALARM_MS = 15 * 60_000L

        private var cleaned = false

        @Volatile
        var blocked: Reason? = null
            private set

        @Volatile
        var running = false
            private set

        fun start(context: Context) {
            context.startForegroundService(Intent(context, AgentService::class.java))
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, AgentService::class.java))
        }

        fun worker(context: Context) = Worker.of(Settings.load(context), running, blocked, Agent::read)

        /** What the agent is doing, for the notification. */
        fun describe(context: Context): String {
            val worker = worker(context)
            val status = worker.status

            return when (worker.phase) {
                Phase.STOPPED, Phase.REVOKED, Phase.REPLACED, Phase.STARTING -> context.getString(worker.phase.badge)
                Phase.PAUSED -> context.getString(R.string.paused, context.getString(worker.blocked!!.text))
                Phase.JOINING -> context.getString(R.string.joining, status.message)

                Phase.WAITING, Phase.RUNNING -> context.getString(
                    R.string.working,
                    status.running,
                    status.completed,
                    status.failed,
                    status.message,
                )
            }
        }
    }
}
