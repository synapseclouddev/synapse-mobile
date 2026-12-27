package dev.synapsecloud.synapse

enum class Reason(val text: Int) {
    HOT(R.string.reason_hot),
    LOW_BATTERY(R.string.reason_battery),
    NOT_CHARGING(R.string.reason_charging),
    NO_WIFI(R.string.reason_wifi),
    SCREEN_ON(R.string.reason_screen),
    HOURS(R.string.reason_hours),
    LINUX(R.string.reason_linux),
    LINUX_FAILED(R.string.reason_linux_failed),
}

data class Device(
    val charging: Boolean,
    val wifi: Boolean,
    val screenOn: Boolean,
    val battery: Int,
    val temperature: Float,
    val overheating: Boolean,
    val hour: Int,
)

/** When the owner allows this phone to work. */
data class Rules(
    val charging: Boolean = true,
    val wifi: Boolean = true,
    val screenOff: Boolean = false,
    val battery: Int = 30,
    val temperature: Int = 40,
    val startHour: Int = 0,
    val endHour: Int = 0,
) {
    /** The rule that stops the work now. [previous] keeps a phone at the edge of a limit from starting and stopping. */
    fun blocked(device: Device, previous: Reason? = null): Reason? {
        val hottest = if (previous == Reason.HOT) temperature - COOLING else temperature
        val lowest = if (previous == Reason.LOW_BATTERY) minOf(battery + RECHARGE, 100) else battery

        return when {
            device.overheating || device.temperature >= hottest -> Reason.HOT
            device.battery < lowest -> Reason.LOW_BATTERY
            charging && !device.charging -> Reason.NOT_CHARGING
            wifi && !device.wifi -> Reason.NO_WIFI
            screenOff && device.screenOn -> Reason.SCREEN_ON
            !within(device.hour) -> Reason.HOURS
            else -> null
        }
    }

    private fun within(hour: Int) = when {
        startHour == endHour -> true
        startHour < endHour -> hour in startHour until endHour
        else -> hour >= startHour || hour < endHour
    }

    private companion object {
        const val COOLING = 3
        const val RECHARGE = 5
    }
}
