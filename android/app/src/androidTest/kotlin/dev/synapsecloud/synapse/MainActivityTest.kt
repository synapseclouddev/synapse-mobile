package dev.synapsecloud.synapse

import android.Manifest
import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.text.InputType
import android.view.View
import android.widget.EditText
import android.widget.Spinner
import android.widget.Switch
import android.widget.TextView
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeNotNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MainActivityTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context: Context = instrumentation.targetContext
    private val arguments = InstrumentationRegistry.getArguments()
    private lateinit var scenario: ActivityScenario<MainActivity>

    @Before
    fun open() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            instrumentation.uiAutomation.grantRuntimePermission(
                context.packageName,
                Manifest.permission.POST_NOTIFICATIONS,
            )
        }

        shell("dumpsys deviceidle whitelist +${context.packageName}")
        Settings().save(context)
        scenario = ActivityScenario.launch(MainActivity::class.java)
    }

    @After
    fun close() {
        Settings().save(context)
        AgentService.stop(context)
        until("the stop") { !AgentService.running }
        scenario.close()
    }

    @Test
    fun eachTabShowsItsScreen() {
        val screens = mapOf(
            R.id.tab_connection to R.id.connection,
            R.id.tab_limits to R.id.limits,
            R.id.tab_activity to R.id.activity,
        )

        for ((tab, screen) in screens) {
            press(tab)

            onScreen {
                for (other in screens.values) {
                    assertEquals(other == screen, view<View>(other).isShown)
                }

                assertTrue(view<View>(R.id.navigation).isShown)
            }

            capture("stopped-${context.resources.getResourceEntryName(screen)}")
        }
    }

    @Test
    fun keepsWhatWasTypedAcrossTabsAndRecreation() {
        onScreen {
            text(R.id.name, "My phone")
            text(R.id.memory, "1024")
            view<Switch>(R.id.wifi).isChecked = false
            view<Spinner>(R.id.start_hour).setSelection(22)
        }

        press(R.id.tab_limits)
        scenario.recreate()

        onScreen {
            assertTrue(view<View>(R.id.limits).isShown)
            assertFalse(view<Switch>(R.id.wifi).isChecked)
            assertEquals("22:00", view<Spinner>(R.id.start_hour).selectedItem)
        }

        press(R.id.tab_activity)

        onScreen {
            assertEquals("My phone", read(R.id.device_name))
            assertEquals("1024 MB", read(R.id.device_memory))
        }

        assertEquals(512, Settings.load(context).memoryMb)
    }

    @Test
    fun anInvalidConnectionOpensItsTabAndDoesNotStart() {
        press(R.id.toggle)

        onScreen {
            assertTrue(view<View>(R.id.connection).isShown)
            assertTrue(view<View>(R.id.server_error).isShown)
            assertTrue(view<View>(R.id.token_error).isShown)
            assertFalse(view<View>(R.id.name_error).isShown)
            text(R.id.server, "http://10.0.0.2:7878")
            assertFalse(view<View>(R.id.server_error).isShown)
        }

        assertFalse(Settings.load(context).enabled)
        assertFalse(AgentService.running)
    }

    @Test
    fun theTokenIsMaskedUntilItIsShown() {
        press(R.id.tab_connection)
        onScreen { assertNotNull(view<EditText>(R.id.token).transformationMethod) }

        press(R.id.reveal)

        onScreen {
            assertNull(view<EditText>(R.id.token).transformationMethod)
            assertEquals(context.getString(R.string.hide_token), view<View>(R.id.reveal).contentDescription)
        }

        press(R.id.reveal)
        onScreen { assertNotNull(view<EditText>(R.id.token).transformationMethod) }
    }

    @Test
    fun numbersUseANumericKeyboard() = onScreen {
        for (id in listOf(R.id.concurrency, R.id.memory, R.id.battery, R.id.temperature)) {
            assertEquals(InputType.TYPE_CLASS_NUMBER, view<EditText>(id).inputType)
        }
    }

    @Test
    fun startsAndStopsWithTheLimitsThatWereEntered() {
        val server = arguments.getString("server")
        val token = arguments.getString("token")

        assumeNotNull(server, token)

        val hour = Sensors(context).read().hour
        val from = (hour + 2) % 24
        val to = (hour + 3) % 24

        onScreen {
            text(R.id.server, server!!)
            text(R.id.token, token!!)
            text(R.id.name, "emulator")
            text(R.id.concurrency, "0")
            text(R.id.memory, "99999")
            text(R.id.battery, "")
            text(R.id.temperature, "60")
            view<Switch>(R.id.charging).isChecked = false
            view<Switch>(R.id.wifi).isChecked = false
            view<Switch>(R.id.screen_off).isChecked = true
            view<Spinner>(R.id.start_hour).setSelection(from)
            view<Spinner>(R.id.end_hour).setSelection(to)
        }

        press(R.id.toggle)
        until("the pause") { AgentService.blocked != null }

        val saved = Settings.load(context)

        assertTrue(saved.enabled)
        assertEquals(1, saved.concurrency)
        assertEquals(4096, saved.memoryMb)
        assertEquals(
            Rules(
                charging = false,
                wifi = false,
                screenOff = true,
                battery = 30,
                temperature = 60,
                startHour = from,
                endHour = to,
            ),
            saved.rules,
        )

        until("the badge") { shown(R.id.activity_badge) == context.getString(R.string.badge_paused) }
        assertEquals(context.getString(R.string.stop), shown(R.id.toggle).trim())
        capture("paused-activity")

        for (tab in listOf(R.id.tab_connection, R.id.tab_limits)) {
            press(tab)
            capture("paused-${context.resources.getResourceEntryName(tab)}")
        }

        scenario.recreate()
        assertTrue(AgentService.running)

        onScreen {
            for (id in listOf(R.id.server, R.id.token, R.id.name, R.id.memory, R.id.wifi, R.id.start_hour)) {
                assertFalse(view<View>(id).isEnabled)
            }

            assertEquals("4096", read(R.id.memory))
            assertTrue(view<View>(R.id.limits_locked).isShown)
        }

        press(R.id.toggle)
        until("the stop") { !AgentService.running }

        assertFalse(Settings.load(context).enabled)
        assertEquals(saved.copy(enabled = false), Settings.load(context))

        onScreen {
            assertEquals(context.getString(R.string.badge_stopped), read(R.id.activity_badge))
            assertTrue(view<View>(R.id.server).isEnabled)
            assertFalse(view<View>(R.id.limits_locked).isShown)
        }
    }

    private fun onScreen(check: MainActivity.() -> Unit) {
        scenario.onActivity { it.check() }
        instrumentation.waitForIdleSync()
    }

    private fun press(id: Int) = onScreen { view<View>(id).performClick() }

    private fun shown(id: Int): String {
        var text = ""

        onScreen { text = read(id) }

        return text
    }

    private fun <T : View> MainActivity.view(id: Int): T = findViewById(id)

    private fun MainActivity.read(id: Int) = view<TextView>(id).text.toString()

    private fun MainActivity.text(id: Int, value: String) = view<EditText>(id).setText(value)

    private fun capture(name: String) {
        SystemClock.sleep(500)

        val image = instrumentation.uiAutomation.takeScreenshot() ?: return
        val folder = context.getExternalFilesDir("screens") ?: return

        folder.resolve("$name.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun shell(command: String) {
        val output = instrumentation.uiAutomation.executeShellCommand(command)

        ParcelFileDescriptor.AutoCloseInputStream(output).use { it.readBytes() }
    }

    private fun until(what: String, done: () -> Boolean) {
        val deadline = SystemClock.elapsedRealtime() + 60_000

        while (!done()) {
            check(SystemClock.elapsedRealtime() < deadline) { "$what took too long: ${AgentService.describe(context)}" }
            SystemClock.sleep(250)
        }
    }
}
