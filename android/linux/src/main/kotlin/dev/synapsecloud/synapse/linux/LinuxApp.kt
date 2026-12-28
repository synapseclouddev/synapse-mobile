package dev.synapsecloud.synapse.linux

import dev.synapsecloud.synapse.AgentApp
import dev.synapsecloud.synapse.Reason

/** Runs the commands of the cluster in Debian. */
class LinuxApp : AgentApp() {
    override fun shell(): Array<String> = Debian.shell(this)

    override fun preparing(): Reason? = Debian.prepare(this)

    override fun notices(): List<String> = listOf("PRoot and talloc\n\n${Debian.licenses(this)}")
}
