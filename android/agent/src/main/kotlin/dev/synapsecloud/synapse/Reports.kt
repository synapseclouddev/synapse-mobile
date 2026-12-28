package dev.synapsecloud.synapse

import android.content.Context
import io.sentry.Sentry
import io.sentry.SentryEvent
import io.sentry.android.core.SentryAndroid
import io.sentry.protocol.App
import io.sentry.protocol.Device as Phone
import io.sentry.protocol.OperatingSystem
import io.sentry.protocol.SentryStackTrace

/** Reports of crashes, which only an official release sends. They say where the code failed and nothing about its data. */
object Reports {
    val enabled = BuildConfig.REPORTS_DSN.isNotEmpty()

    fun start(context: Context) {
        if (!enabled) {
            return
        }

        SentryAndroid.init(context) { options ->
            options.setDsn(BuildConfig.REPORTS_DSN)
            options.setSendDefaultPii(false)
            options.setEnableAutoSessionTracking(false)
            options.setSendClientReports(false)
            options.setSendModules(false)
            options.setAttachServerName(false)
            options.setCollectAdditionalContext(false)
            options.setEnableRootCheck(false)
            options.setTombstoneEnabled(true)

            options.setBeforeSend { event, hint ->
                hint.clearAttachments()
                clean(event)
            }
        }
    }

    fun send(problem: Throwable) {
        if (enabled) {
            Sentry.captureException(problem)
        }
    }

    /** Leaves the types of the errors, the places in the code, the versions and the model of the phone. */
    internal fun clean(event: SentryEvent): SentryEvent {
        event.setUser(null)
        event.setRequest(null)
        event.setServerName(null)
        event.setMessage(null)
        event.setTransaction(null)
        event.setLogger(null)
        event.setBreadcrumbs(null)
        event.setTags(null)
        event.setExtras(null)
        event.setModules(null)
        event.setUnknown(null)

        for (exception in event.exceptions.orEmpty()) {
            exception.setValue(null)
            exception.setUnknown(null)
            exception.mechanism?.setDescription(null)
            exception.mechanism?.setMeta(null)
            exception.mechanism?.setData(null)
            clean(exception.stacktrace)
        }

        for (thread in event.threads.orEmpty()) {
            thread.setHeldLocks(null)
            thread.setUnknown(null)
            clean(thread.stacktrace)
        }

        for (image in event.debugMeta?.images.orEmpty()) {
            image.setCodeFile(name(image.codeFile))
            image.setDebugFile(name(image.debugFile))
        }

        describe(event)

        return event
    }

    private fun clean(stack: SentryStackTrace?) {
        stack?.setRegisters(null)

        for (frame in stack?.frames.orEmpty()) {
            frame.setVars(null)
            frame.setLock(null)
            frame.setAbsPath(null)
            frame.setFilename(name(frame.filename))
            frame.setPackage(name(frame.`package`))
            frame.setUnknown(null)
        }
    }

    private fun describe(event: SentryEvent) {
        val contexts = event.contexts
        val phone = contexts.device
        val system = contexts.operatingSystem
        val app = contexts.app

        for (key in contexts.keys().toList() - "trace") {
            contexts.remove(key)
        }

        contexts.setDevice(
            Phone().apply {
                setManufacturer(phone?.manufacturer)
                setModel(phone?.model)
                setArchs(phone?.archs)
            },
        )

        contexts.setOperatingSystem(
            OperatingSystem().apply {
                setName(system?.name)
                setVersion(system?.version)
            },
        )

        contexts.setApp(
            App().apply {
                setAppIdentifier(app?.appIdentifier)
                setAppVersion(app?.appVersion)
                setAppBuild(app?.appBuild)
            },
        )
    }

    private fun name(path: String?) = path?.substringAfterLast('/')
}
