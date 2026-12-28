package dev.synapsecloud.synapse

import io.sentry.Breadcrumb
import io.sentry.JsonSerializer
import io.sentry.SentryEvent
import io.sentry.SentryOptions
import io.sentry.protocol.DebugImage
import io.sentry.protocol.DebugMeta
import io.sentry.protocol.Device as Phone
import io.sentry.protocol.Mechanism
import io.sentry.protocol.Message
import io.sentry.protocol.Request
import io.sentry.protocol.SentryException
import io.sentry.protocol.SentryStackFrame
import io.sentry.protocol.SentryStackTrace
import io.sentry.protocol.SentryThread
import io.sentry.protocol.User
import java.io.StringWriter
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReportsTest {
    @Test
    fun `a report has the place of the error and nothing of the data`() {
        val frame = SentryStackFrame().apply {
            setFunction("join")
            setFilename("AgentService.kt")
            setAbsPath("/$SECRET/AgentService.kt")
            setPackage("/data/app/$SECRET/libsynapse_mobile.so")
            setVars(mapOf("line" to SECRET))
        }

        val stack = SentryStackTrace(listOf(frame)).apply { setRegisters(mapOf("x0" to SECRET)) }

        val event = SentryEvent().apply {
            setUser(User().apply { setId(SECRET) })
            setRequest(Request().apply { setUrl("http://$SECRET") })
            setMessage(Message().apply { setFormatted(SECRET) })
            setServerName(SECRET)
            setTransaction(SECRET)
            setTags(mapOf("tag" to SECRET))
            setExtras(mapOf("extra" to SECRET))
            setBreadcrumbs(listOf(Breadcrumb(SECRET)))
            setDebugMeta(DebugMeta().apply { setImages(listOf(DebugImage().apply { setCodeFile("/$SECRET/libc.so") })) })
            setThreads(listOf(SentryThread().apply { setStacktrace(stack) }))
            setExceptions(
                listOf(
                    SentryException().apply {
                        setType("IllegalStateException")
                        setValue(SECRET)
                        setStacktrace(stack)
                        setMechanism(Mechanism().apply { setData(mapOf("data" to SECRET)) })
                    },
                ),
            )

            contexts.put("other", mapOf("name" to SECRET))
            contexts.setDevice(
                Phone().apply {
                    setModel("Pixel")
                    setName(SECRET)
                    setId(SECRET)
                },
            )
        }

        val text = StringWriter().also { JsonSerializer(SentryOptions()).serialize(Reports.clean(event), it) }.toString()

        assertFalse(text, text.contains(SECRET))

        for (kept in listOf("IllegalStateException", "AgentService.kt", "join", "libsynapse_mobile.so", "libc.so", "Pixel")) {
            assertTrue("$kept is not in $text", text.contains(kept))
        }
    }

    private companion object {
        const val SECRET = "syn_join_secret"
    }
}
