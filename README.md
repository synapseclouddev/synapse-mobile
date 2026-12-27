# Synapse Mobile

The mobile apps of [Synapse](https://github.com/synapseclouddev/synapse), which runs tasks on your own machines. A phone joins a cluster and runs WebAssembly tasks in the background, under battery, temperature, network and time rules that its owner sets.

## Download

| System | File |
|---|---|
| Android 8 or newer | [Synapse-Android.apk](https://github.com/synapseclouddev/synapse-mobile/releases/latest/download/Synapse-Android.apk) |
| iOS | Not implemented. See [ios](ios/README.md) |

Every version is in the [releases](https://github.com/synapseclouddev/synapse-mobile/releases). `Synapse-Android-Play.aab` is the bundle for Google Play and does not install on a phone.

## Layout

| Path | Content |
|---|---|
| `android/` | Android app (Kotlin, Gradle) |
| `ios/` | Place of the iOS app |
| `crates/mobile/` | The agent as a native library, shared by the apps |
| `docs/` | [Android agent](docs/android.md) and [Google Play](docs/play-store.md) |

The agent comes from the `synapse` repository, pinned to a release tag in `Cargo.toml`. To take a newer agent, change the tag and run `cargo update -p synapse-agent`.

## License

[Apache License 2.0](LICENSE)
