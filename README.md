# Synapse Mobile

The mobile apps of [Synapse](https://github.com/synapseclouddev/synapse), which runs tasks on your own machines. A phone joins a cluster and runs its tasks in the background, under battery, temperature, network and time rules that its owner sets.

There are two apps, and neither needs the other. **Synapse** runs WebAssembly tasks, which cannot reach the network, the files of the phone or a shell. **Synapse Linux** runs those and also shell commands and pipelines, inside Debian.

## Download

| System | File |
|---|---|
| Synapse, Android 8 or newer | [Synapse-Android.apk](https://github.com/synapseclouddev/synapse-mobile/releases/latest/download/Synapse-Android.apk) |
| Synapse Linux, Android 8 or newer | [Synapse-Android-Linux.apk](https://github.com/synapseclouddev/synapse-mobile/releases/latest/download/Synapse-Android-Linux.apk). Read [who can send work](docs/linux.md#who-can-send-work) first |
| iOS | Not implemented. See [ios](ios/README.md) |

Every version is in the [releases](https://github.com/synapseclouddev/synapse-mobile/releases). `Synapse-Android-Play.aab` is the bundle for Google Play and does not install on a phone.

## Quick start

You need a running cluster and a 64-bit phone with Android 8 or newer. To start a cluster, create one in the [dashboard](https://app.synapsecloud.dev/dashboard) or run your own [server](https://github.com/synapseclouddev/synapse).

1. Download `Synapse-Android.apk` on the phone and open it. Allow the browser or file manager to install it.
2. Get the join token of the cluster. In the dashboard it is part of the command under **Nodes > Add a machine**. With the command line it is `synapse join-token --token "$ADMIN"`. It starts with `syn_join_`.
3. In the app, open **Connection** and enter the server address, the join token and a name for the phone. The address of the public server is `https://server.synapsecloud.dev`. Your own server is `http://SERVER_IP:7878`, or an `https://` address behind a proxy.
4. Look at the rules in **Limits**. By default the phone works only while it is charging and on Wi-Fi or Ethernet.
5. In **Activity**, press **Start worker**, and allow the app to ignore battery optimization when Android asks.

The phone is ready when the app says **Worker is running**. It appears in `synapse nodes` and in the dashboard with the system `android` and the label `mobile`. It runs WebAssembly tasks. For shell commands, also install [Synapse Linux](docs/linux.md#installing) from the same release.

## Troubleshooting

| Symptom | What to do |
|---|---|
| Android refuses to install a new version | Uninstall the app, and Synapse Linux if you have it, then install the files of one release. Enter the settings again |
| **Start worker** is disabled and the app says the phone is not supported | The phone or its Android system is 32-bit. The app needs a 64-bit processor |
| The server address is rejected | Start it with `http://` or `https://` and leave out any path |
| The join token is rejected | Use the join token, which starts with `syn_join_`, not the admin token |
| The app stays on **Joining the cluster** | Read the message below it. Check that the phone reaches the server address: `localhost` is the phone itself, and a server on your network needs the phone on the same network |
| **Worker is paused** | The reason is on the screen. Plug in the charger, connect to Wi-Fi, or wait for the battery, the temperature or the schedule. **Limits** changes the rules after you press **Stop worker** |
| The worker stops answering while the phone is idle | Allow the app to ignore battery optimization in the system settings. Some brands have one more setting that stops background apps |
| **Removed from the cluster** | The owner revoked the phone. **Start worker** joins it as a new node |
| **Replaced by another worker** | Another worker of the same phone joined the cluster, and this one stopped |
| A task stays pending | A phone shares 512 MB by default. Raise **Shared memory** in **Limits**, or lower `--memory-mb` of the task |
| A shell command does not run on the phone | Install [Synapse Linux](docs/linux.md) from the same release as the app |
| **Synapse Linux is of another release** | Uninstall both apps, then install the two files of one release |
| Paused with **waiting for Synapse Linux** | It downloads Debian, about 30 MB, the first time. Leave the phone on the network. It tries again after a failed download |

More in [Android agent](docs/android.md) and [Synapse Linux](docs/linux.md).

## Layout

| Path | Content |
|---|---|
| `android/agent/` | What both apps share: the screens, the rules, the service and the settings (Kotlin, Gradle) |
| `android/app/` | Synapse |
| `android/linux/` | Synapse Linux: Debian and proot |
| `android/tests/` | Tests that run in both apps on an emulator |
| `ios/` | Place of the iOS app |
| `crates/mobile/` | The agent as a native library, shared by the apps |
| `crates/linux/` | The program that starts a command in Debian |
| `docs/` | [Android agent](docs/android.md), [Synapse Linux](docs/linux.md) and [Google Play](docs/play-store.md) |

The agent comes from the `synapse` repository, pinned to a release tag in `Cargo.toml`. To take a newer agent, change the tag and run `cargo update -p synapse-agent`.

## Crash reports

The apps of the official releases send a report to [Sentry](https://sentry.io) when they crash, stop responding or fail to install Debian. Builds of pull requests and your own builds send nothing.

| In a report | Never in a report |
|---|---|
| Type of the error and the place in the code of each thread | Text of the error, which could quote data |
| Name and version of the app | Commands, their output, logs and names of files |
| Version of Android, maker, model and processor type of the phone | Server address, join token, node key and name of the device |
| Time of the error and random numbers of the report | Identifiers of the user, the phone or the installation |

There are no usage statistics, sessions or performance data. As with every request, Sentry sees the IP address that a report comes from. The app does not put it in the report.

`Reports.kt` in `android/agent` removes everything else before a report leaves the phone, and `ReportsTest.kt` checks it. The workflow passes the address of the Sentry project in `SENTRY_DSN` only when it builds a release.

## License

[Apache License 2.0](LICENSE). Synapse Linux also ships proot and talloc, which have [their own licences](docs/linux.md#licences).

Both apps show the licences of the libraries they are built with, under **Open-source licences** on the Limits tab. The build writes that text from the dependency graph with `android/notices/notices.py`, and fails when a dependency has no licence text. Put the text of a Rust crate that ships none in `android/notices/licenses/<crate>/`.
