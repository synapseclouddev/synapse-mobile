package dev.synapsecloud.synapse

enum class Phase(val badge: Int, val title: Int, val detail: Int) {
    STOPPED(R.string.badge_stopped, R.string.state_stopped, R.string.detail_stopped),
    STARTING(R.string.badge_starting, R.string.state_starting, R.string.detail_starting),
    PAUSED(R.string.badge_paused, R.string.state_paused, R.string.detail_paused),
    JOINING(R.string.badge_joining, R.string.state_joining, R.string.detail_joining),
    WAITING(R.string.badge_running, R.string.state_running, R.string.detail_waiting),
    RUNNING(R.string.badge_running, R.string.state_running, R.string.detail_running),
}

/** What the agent does now, as the screen and the notification show it. */
data class Worker(val phase: Phase, val blocked: Reason?, val status: Status) {
    val enabled get() = phase != Phase.STOPPED

    companion object {
        private val IDLE = Status(joined = false, running = 0, completed = 0, failed = 0, message = "")

        fun of(enabled: Boolean, running: Boolean, blocked: Reason?, status: () -> Status): Worker {
            if (!enabled || !running) {
                return Worker(if (enabled) Phase.STARTING else Phase.STOPPED, null, IDLE)
            }

            val current = status()

            val phase = when {
                blocked != null -> Phase.PAUSED
                !current.joined -> Phase.JOINING
                current.running == 0 -> Phase.WAITING
                else -> Phase.RUNNING
            }

            return Worker(phase, blocked, current)
        }
    }
}
