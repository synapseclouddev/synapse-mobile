package dev.synapsecloud.synapse.linux

import dev.synapsecloud.synapse.notices.LicensesActivity

/** Adds the licences of PRoot and talloc. */
class NoticesActivity : LicensesActivity() {
    override fun first() = Debian.licenses(this)
}
