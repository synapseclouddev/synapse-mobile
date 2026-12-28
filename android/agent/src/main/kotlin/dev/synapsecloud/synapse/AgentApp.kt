package dev.synapsecloud.synapse

import android.app.Application

/** What differs between the apps. As it is here, an app runs only WebAssembly. */
open class AgentApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Reports.start(this)
    }

    /** The program that takes the place of `sh`, or nothing to refuse commands. */
    open fun shell(): Array<String> = emptyArray()

    /** Why the worker has to wait although every rule allows the work. */
    open fun preparing(): Reason? = null

    /** Licences that the build does not find on its own. The first line of each is its title. */
    open fun notices(): List<String> = emptyList()
}
