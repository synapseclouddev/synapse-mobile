# Android agent

An app for Android 8 or newer that runs WebAssembly tasks of your cluster, under rules about battery, temperature and network that the owner of the phone sets. It works on 64-bit ARM phones. The files of a release have no x86_64 libraries, so for an x86_64 emulator [build the app](#building). To run shell commands too, use the other app, [Synapse Linux](linux.md), which has the same screens and rules.

## Installing

The app is not in a store. Download `Synapse-Android.apk` from the [releases](https://github.com/synapseclouddev/synapse-mobile/releases) and open it on the phone. Android asks for permission to install from the browser or file manager.

To update, uninstall the old version first. Each release is signed with a temporary [key](#signing-key), and Android refuses to install a new version over one with another key. The phone gets a new node key and you have to enter the settings again.

## Joining

1. Get the join token with `synapse join-token --token "$ADMIN"`.
2. Open the app. In **Connection**, enter the server address (`http://SERVER_IP:7878`, or an `https://` address when a proxy adds TLS) and the join token.
3. Choose the rules in **Limits**, then press **Start worker** in **Activity**.
4. Allow the app to ignore battery optimization when Android asks. Without it, Android cuts the network of the app while the phone is idle on its battery.

The phone appears in `synapse nodes` with the system `android` and the label `mobile`. The app accepts only the join token.

A notification stays visible while the agent is on, because Android stops background apps without one. It says what the agent is doing, or which rule paused it.

## Screens

- **Activity** shows the state of the worker, its running, completed and failed tasks since the last start, what this device shares, and the button that starts and stops it.
- **Connection** has the server address, the join token, which stays masked until you press the eye, and the name of the device.
- **Limits** has the rules below.

The app saves the settings when you press **Start worker**. A number outside its range becomes the nearest one allowed. Stop the worker to change the settings.

## Rules

| Rule | Default |
|---|---|
| Charging | On |
| On Wi-Fi or Ethernet | On |
| Screen is off | Off |
| Minimum battery | 30% |
| Max. temperature of the battery | 40 °C |
| Schedule | All day, in whole hours. It may cross midnight, as in 22 to 6 |
| Concurrent tasks | 1 |
| Shared memory | 512 MB. The server sends tasks while their memory limits add up to no more than this |

The app checks the rules every 10 seconds, and at once when the charger or the screen changes. It also pauses when Android reports severe heat. After heat it waits for 3 °C less, and after a low battery for 5% more, so it does not start and stop at the edge of a limit.

## What a pause does

- The agent takes no new task.
- A running task stops using the processor where it is, and goes on when the rules allow. The pause does not count towards its time limit.
- After one minute the agent gives the task up with the outcome `Stopped`, and the server sends it to another node. This uses one of the 3 attempts.
- Heartbeats of a paused task go on. The request that waits for work ends within 25 seconds.

While paused, the app tells the server so, and `synapse nodes` shows the phone as `paused`. It repeats this once a minute while the phone is awake, over any network. The rule about Wi-Fi does not stop these small requests.

The app lets the phone sleep and wakes it every 15 minutes, or a little later, to look at the rules and report again. The server removes a paused phone after an hour without a report. A server of an earlier version does not know about pauses, and removes the phone from the list after 30 seconds.

**Stop worker** ends the running tasks and takes the phone out of the cluster at once. The server sends the tasks to other nodes, without using an attempt.

## One node for each phone

The app gives the agent the Android id of the phone together with the name of the app, and the server sees only a hash of them. A phone that joins again takes the place of its old node. Synapse and Synapse Linux are two nodes, even on the same phone and in the same cluster.

The id changes when the signing key of the app does, so a phone that installed a build with another key counts as a new device.

- When the owner of the cluster revokes the phone, the worker stops, the app says **Removed from the cluster** and deletes the node key. **Start worker** joins as a new node.
- When another worker of the same app on the same phone joins, this one stops and the app says **Replaced by another worker**.

## Differences from the agent on a computer

- It runs no containers. Synapse runs no shell commands. [Synapse Linux](linux.md) does.
- It shares 512 MB by default, not the whole memory. A cluster that has only phones refuses a larger task when it is submitted, so lower `--memory-mb` in `synapse submit`.
- Wasmtime runs with explicit bounds checks instead of signal handlers, which share the process with the Android runtime. Tasks are somewhat slower.
- The node key and the settings are in the private storage of the app and are left out of backups.
- The app asks to be excluded from battery optimization when you press **Start worker**. If you refused, allow it in the system settings. Some brands have one more setting of their own that stops background apps.

## Building

The APK is built by the **Android** workflow. On a pull request the workflow builds it, runs the tests, joins a real server from an emulator and keeps the APK as an artifact of the run. Dispatched with a release version, it does the same from the release tag and attaches the files of both apps to that release. The server of that test comes from the tag of `synapse` that `Cargo.toml` names.

To build on your own machine you need the Android SDK, NDK r27 or newer, JDK 17 or newer and Gradle 9.9:

```bash
export ANDROID_NDK_HOME=/path/to/ndk
android/build-native.sh
android/build-proot.sh
cd android && gradle :app:assembleDebug :linux:assembleDebug
```

### Modules

| Module | Application id | Use |
|---|---|---|
| `android/agent` | None | Library with the screens, the service, the rules and the native agent of both apps |
| `android/app` | `dev.synapsecloud.synapse` | `Synapse-Android.apk`, and the bundle for [Google Play](play-store.md) |
| `android/linux` | `dev.synapsecloud.synapse.linux` | `Synapse-Android-Linux.apk`. It is never for Google Play |

`AgentApp` has the few things in which the apps differ, and `LinuxApp` changes them.

### Signing key

Create a key once and keep it safe. Whoever has it can sign updates of both apps.

```bash
keytool -genkeypair -keystore synapse.keystore -alias synapse -keyalg RSA -keysize 4096 -validity 10000
base64 < synapse.keystore
```

Store the second output as the repository secret `ANDROID_KEYSTORE_BASE64` and the password as `ANDROID_KEYSTORE_PASSWORD`.

## Not verified

The app was tested on an emulator (Android 15, x86_64) only. Behaviour on physical phones, battery use, heat, sleep and the battery managers that some brands add have not been measured. Wasmtime treats Android on ARM as a [tier 3](https://github.com/synapseclouddev/synapse/blob/master/docs/runtime-and-sandbox.md#platform-support) platform.
