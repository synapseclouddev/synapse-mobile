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

## License

[Apache License 2.0](LICENSE). Synapse Linux also ships proot and talloc, which have [their own licences](docs/linux.md#licences).

Both apps show the licences of the libraries they are built with, under **Open-source licences** on the Limits tab. The build writes that text from the dependency graph with `android/notices/notices.py`, and fails when a dependency has no licence text. Put the text of a Rust crate that ships none in `android/notices/licenses/<crate>/`.
