# Synapse Linux

A second Android app that runs the shell commands and pipelines of your cluster on the phone, inside Debian. Synapse keeps the node key and talks to the server. Synapse Linux gets one command at a time and never the key.

Without it, Synapse runs only WebAssembly. Neither shell commands nor the connection to this app are in the bundle for Google Play.

## Installing

1. Download `Synapse-Android.apk` and `Synapse-Android-Linux.apk` from **the same** [release](https://github.com/synapseclouddev/synapse-mobile/releases), and install both.
2. Set up and start the worker in **Synapse**, as in [Android agent](android.md#joining). Its first screen then says **Commands run in Synapse Linux**.

Android connects the two only when they have the same signing key. The releases have a temporary [key](android.md#signing-key) each, so an app of one release does not work with the other app of another release. Synapse then says **Synapse Linux is of another release**. To update, uninstall both and install both files of the new release.

When the rules first allow work, Synapse Linux downloads Debian 13, about 30 MB. Until then the worker shows **Paused: waiting for Synapse Linux**. It checks the file against a fixed checksum, and tries again after a minute when the download fails.

## What keeps the key away

| Barrier | Effect |
|---|---|
| Two apps | Android gives each its own user. A command has the rights of Synapse Linux and cannot open the files, the memory or the processes of Synapse |
| Permission `dev.synapsecloud.synapse.permission.RUN` | Only an app with the same signing key can connect to Synapse Linux |
| Check on each side | Synapse compares the key of the companion before it connects. Synapse Linux compares the key and the application id of whoever calls |
| Copies, not shared folders | The files of a task go through a socket and come back as copies. A link that leads out of the folder of the task is refused, so a command cannot trick Synapse into sending the key |

proot shows Debian to the commands. It is not one of the barriers: a command can leave it and still has only the rights of Synapse Linux.

> [!IMPORTANT]
> Let only people you trust send work. A command can use the network of the phone, with everything that is reachable from there, and its processor and storage. It can also read and change what earlier commands left in Synapse Linux.

## Running commands

```bash
synapse run --runs-on mobile "apt-get update && apt-get install -y git && git --version"
```

- Commands run as `root` inside Debian. This is not the root user of the phone.
- Each command starts in its own folder, `/work`, which is deleted afterwards.
- Installed packages stay for the next commands, until you uninstall Synapse Linux or delete its data.
- Two `apt-get` at once wait for each other or fail, because all commands share one Debian. Keep **Concurrent tasks** at 1 if your commands install packages.
- A command without `--runs-on` can reach the phone as well as your computers. To keep other work away from phones, use `--avoid mobile` or a label of the computers.

## Limits

- There are no containers, so a job with an image does not run on the phone.
- What a command leaves in `/work` is copied back to Synapse when it ends. Put large folders that you do not need, such as a `venv`, in `/tmp`.
- The memory limit of a task is used to choose the node. Nothing stops a command that uses more.
- The CPU limits of a node or a task do not slow a command down.
- A pause does not freeze a command. After one minute the app ends it and the server sends it to another node.
- Android 12 and newer may end apps that start many processes, or that use the processor for long in the background.
- Programs start more slowly than on Linux, because every system call passes through proot. 32-bit programs do not run.

## Licences

Debian runs through [proot](https://github.com/termux/proot), a separate program that Synapse Linux starts.

| Part | Licence |
|---|---|
| proot 5.1.107.106 | GPL-2.0-or-later |
| talloc 2.6.0, inside proot | LGPL-3.0-or-later |
| Both together, as shipped | GPL-3.0 |
| Synapse Mobile | Apache-2.0 |

The texts are in Synapse Linux, under **Open-source licences**. `Synapse-Android-Linux-source.tar.gz`, on the same release page, has the source of both and the script that builds them. Keep it beside the APK if you pass the APK on.

`android/build-proot.sh` builds them from source at fixed versions and checksums. Debian is not in the APK: each phone downloads it from the [images of Debian](https://github.com/debuerreotype/docker-debian-artifacts).

## What is tested

Every pull request and release runs both apps on an emulator (Android 16, x86_64). From a command, and also with the rights of Synapse Linux outside proot, the test tries to read the node key, the settings and the memory of Synapse. It checks that the same key can be read by Synapse, that links to it do not come back, that another program cannot start the companion, that a pipeline with `apt-get`, `venv`, `pip` and `pytest` passes, and that every process ends when its task does.

Nothing was measured on a physical phone, on an ARM processor or on Android 15 and older.
