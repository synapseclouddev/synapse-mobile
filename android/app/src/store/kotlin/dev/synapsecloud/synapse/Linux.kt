package dev.synapsecloud.synapse

import android.content.Context

/** This version runs WebAssembly only. */
@Suppress("UNUSED_PARAMETER")
object Linux {
    fun trusted(context: Context) = false

    fun shell(context: Context) = emptyArray<String>()

    fun blocked(context: Context): Reason? = null

    fun disconnect() = Unit

    fun isolation(context: Context) = R.string.isolation to R.string.isolation_text
}
