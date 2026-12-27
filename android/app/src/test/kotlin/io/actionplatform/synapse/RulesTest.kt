package io.actionplatform.synapse

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RulesTest {
    private val ready = Device(
        charging = true,
        wifi = true,
        screenOn = true,
        battery = 80,
        temperature = 30f,
        overheating = false,
        hour = 12,
    )

    @Test
    fun `a phone that keeps every rule works`() {
        assertNull(Rules().blocked(ready))
    }

    @Test
    fun `each rule stops the work`() {
        assertEquals(Reason.NOT_CHARGING, Rules().blocked(ready.copy(charging = false)))
        assertEquals(Reason.NO_WIFI, Rules().blocked(ready.copy(wifi = false)))
        assertEquals(Reason.LOW_BATTERY, Rules().blocked(ready.copy(battery = 29)))
        assertEquals(Reason.HOT, Rules().blocked(ready.copy(temperature = 40f)))
        assertEquals(Reason.HOT, Rules().blocked(ready.copy(overheating = true)))
        assertEquals(Reason.SCREEN_ON, Rules(screenOff = true).blocked(ready))
    }

    @Test
    fun `a rule that is off does not stop the work`() {
        val rules = Rules(charging = false, wifi = false)

        assertNull(rules.blocked(ready.copy(charging = false, wifi = false)))
    }

    @Test
    fun `working hours may cross midnight`() {
        val night = Rules(startHour = 22, endHour = 6)

        assertNull(night.blocked(ready.copy(hour = 23)))
        assertNull(night.blocked(ready.copy(hour = 5)))
        assertEquals(Reason.HOURS, night.blocked(ready.copy(hour = 6)))
        assertEquals(Reason.HOURS, Rules(startHour = 8, endHour = 12).blocked(ready))
    }

    @Test
    fun `a phone waits to cool down and to charge a little more`() {
        assertEquals(Reason.HOT, Rules().blocked(ready.copy(temperature = 38f), Reason.HOT))
        assertNull(Rules().blocked(ready.copy(temperature = 36f), Reason.HOT))
        assertEquals(Reason.LOW_BATTERY, Rules().blocked(ready.copy(battery = 33), Reason.LOW_BATTERY))
        assertNull(Rules().blocked(ready.copy(battery = 35), Reason.LOW_BATTERY))
    }

    @Test
    fun `checks the address and the token`() {
        assertTrue(Settings.validServer("http://10.0.0.2:7878"))
        assertTrue(Settings.validServer("https://synapse.example.com"))
        assertFalse(Settings.validServer("10.0.0.2:7878"))
        assertTrue(Settings.validToken("syn_join_" + "a1".repeat(32)))
        assertFalse(Settings.validToken("syn_admin_" + "a1".repeat(32)))
    }
}
