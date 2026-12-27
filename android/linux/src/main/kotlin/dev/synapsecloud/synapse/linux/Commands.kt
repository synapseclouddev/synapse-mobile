package dev.synapsecloud.synapse.linux

/** The native side that runs one command for the other end of a socket. */
object Commands {
    init {
        System.loadLibrary("synapse_linux")
    }

    /** Takes [socket] over, blocks until the command ends and returns what went wrong, or an empty text. */
    @JvmStatic
    external fun serve(socket: Int, program: Array<String>, variables: Array<String>, works: String, caches: String): String
}
