# Synapse Mobile

The mobile apps of [Synapse](https://github.com/synapseclouddev/synapse), which runs tasks on your own machines. A phone joins a cluster and runs WebAssembly tasks in the background, under battery, temperature, network and time rules that its owner sets.

## Download

| System | File |
|---|---|
| Android 8 or newer | [Synapse-Android.apk](https://github.com/synapseclouddev/synapse-mobile/releases/latest/download/Synapse-Android.apk) |
| Companion that runs shell commands | [Synapse-Android-Linux.apk](https://github.com/synapseclouddev/synapse-mobile/releases/latest/download/Synapse-Android-Linux.apk), installed beside the app of the same release. See [Synapse Linux](docs/linux.md) |
| iOS | Not implemented. See [ios](ios/README.md) |

Every version is in the [releases](https://github.com/synapseclouddev/synapse-mobile/releases). `Synapse-Android-Play.aab` is the bundle for Google Play and does not install on a phone.

## Layout

| Path | Content |
|---|---|
| `android/app/` | Android app (Kotlin, Gradle) |
| `android/linux/` | Synapse Linux, the companion that runs shell commands |
| `ios/` | Place of the iOS app |
| `crates/mobile/` | The agent as a native library, shared by the apps |
| `crates/linux/` | How a command and its files go from one app to the other |
| `docs/` | [Android agent](docs/android.md), [Synapse Linux](docs/linux.md) and [Google Play](docs/play-store.md) |

The agent comes from the `synapse` repository, pinned to a release tag in `Cargo.toml`. To take a newer agent, change the tag and run `cargo update -p synapse-agent`.

## License

[Apache License 2.0](LICENSE). Synapse Linux also ships proot and talloc, which have [their own licences](docs/linux.md#licences).

Both apps show the licences of the libraries they are built with, under **Open-source licences** (in Synapse, on the Limits tab). The build writes that text from the dependency graph with `android/notices/notices.py`, and fails when a dependency has no licence text. Put the text of a Rust crate that ships none in `android/notices/licenses/<crate>/`.
