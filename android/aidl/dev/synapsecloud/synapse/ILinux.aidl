package dev.synapsecloud.synapse;

/** What Synapse asks of Synapse Linux. */
interface ILinux {
    const int PREPARING = 0;
    const int READY = 1;
    const int FAILED = 2;

    int state();

    /** Runs the command that arrives through the socket. The command ends when the other end closes. */
    void run(in ParcelFileDescriptor socket);
}
