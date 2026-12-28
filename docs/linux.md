# Synapse Linux

An Android app that joins your cluster and runs its shell commands and pipelines on the phone, inside Debian. It also runs WebAssembly tasks. It works alone: you do not need Synapse on the phone.

It has the screens, the rules and the pauses of Synapse, which [Android agent](android.md) describes. It is not for Google Play.

## Installing

1. Download `Synapse-Android-Linux.apk` from the [releases](https://github.com/synapseclouddev/synapse-mobile/releases) and open it on the phone.
2. In **Connection**, enter the server address and the join token. In **Limits**, choose the rules.
3. In **Activity**, press **Start worker**.

When the rules first allow work, the app downloads Debian 13, about 30 MB. Until then the worker shows **Paused: downloading Debian**. It checks the file against a fixed checksum, and tries again after a minute when the download fails.

To update, uninstall the old version first, because each release has a temporary [key](android.md#signing-key).

## Beside Synapse

You can install both apps, and in the same cluster they are two nodes. They know nothing of each other: each has its own settings, rules, node key and limits. If both share memory and processor, the phone gives the sum of both.

Up to version 0.14, Synapse Linux had no settings and ran commands for Synapse. After the update, set it up as above. Synapse no longer runs shell commands.

## Who can send work

> [!IMPORTANT]
> Let only people you trust send work. A command runs with the rights of the app that holds the node key and the join token.

| What | Can a command reach it? |
|---|---|
| Your photos, files and other apps, Synapse included | No. Android keeps apps apart, and the app asks for no permission to read files |
| The node key, the join token and the settings of this app | Debian does not show them, but a command made to get around that can read them |
| The network of the phone, with everything reachable from there | Yes |
| What earlier commands left in Debian | Yes, to read and to change |

proot shows Debian to the commands. It is a view of the files and not a security barrier, because commands and the agent are the same user for Android. With the node key and the join token, somebody can join the cluster in the name of this phone or as a new node.

If you do not trust everybody who can send work, use Synapse, which runs only WebAssembly in a sandbox. If a command may have read the secrets, revoke the node and replace the join token of the cluster.

## Running commands

```bash
synapse run --runs-on mobile "apt-get update && apt-get install -y git && git --version"
```

- Commands run as `root` inside Debian. This is not the root user of the phone.
- Each command starts in its own folder, `/work`, which is deleted afterwards.
- Installed packages stay for the next commands, until you uninstall the app or delete its data.
- Two `apt-get` at once wait for each other or fail, because all commands share one Debian. Keep **Concurrent tasks** at 1 if your commands install packages.
- A command without `--runs-on` can reach the phone as well as your computers. To keep other work away from phones, use `--avoid mobile` or a label of the computers.

## Limits

- There are no containers, so a job with an image does not run on the phone.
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

Every pull request and release runs on an emulator (Android 16, x86_64). Without Synapse on the phone, Synapse Linux joins a real server, runs a pipeline with `apt-get`, `venv`, `pip` and `pytest`, and runs a WebAssembly job. The test checks that Debian does not show the node key and the settings, that the cache of a task stays, and that every process ends when its task does. Then both apps join the same cluster at the same time, and both have to stay.

Nothing was measured on a physical phone, on an ARM processor or on Android 15 and older.
