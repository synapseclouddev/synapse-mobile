# Google Play

Synapse (`android/app`) is the app for Google Play. It runs only WebAssembly. [Synapse Linux](linux.md) must never be uploaded to Play. `android/check-store.sh` stops the build when a file for shell commands or a link to Synapse Linux gets into Synapse.

## Ready in the repository

| Requirement | State |
|---|---|
| Android App Bundle | `Synapse-Android-Play.aab`, built by `:app:bundleRelease` and attached to each release |
| Target API level | 36. Since August 31, 2026, Play [refuses](https://developer.android.com/google/play/requirements/target-sdk) new apps and updates below it |
| 16 KB memory pages | `android/check-page-size.sh` checks the segments and the read-only relocations of each native library, as Android [describes](https://developer.android.com/guide/practices/page-sizes) |
| 64-bit libraries | `arm64-v8a` and `x86_64` in the bundle. Play delivers only the one that a device needs |

## Needed first

- **A permanent signing key.** Without the secrets `ANDROID_KEYSTORE_BASE64` and `ANDROID_KEYSTORE_PASSWORD`, each build has a temporary key and Play does not take the bundle. See [Signing key](android.md#signing-key).
- **A choice about Play App Signing.** Play signs what it delivers. To let a phone move between the APK of the site and the app of the store, give Play the same key as its app signing key. If Google creates that key, the two cannot update each other, and this cannot be changed later for the installed apps.
- **A developer account**, with the identity of its owner verified.

## In the Play Console

### Store listing

- Name, short description (80 characters) and full description (4,000 characters).
- Icon of 512 x 512, feature graphic of 1024 x 500 and at least two screenshots of a phone.
- Category, contact email and the address of the privacy policy.

### App content

| Form | Notes for this app |
|---|---|
| Privacy policy | Required. It names what the phone sends to the server that the user chose, and the [crash reports](../README.md#crash-reports) that go to Sentry |
| App access | Reviewers need a server address and a join token of a demonstration cluster that stays online |
| Ads | None |
| Content rating | Questionnaire |
| Target audience | Adults |
| Data safety | See below |
| Foreground service | See below |

### Data safety

The app sends data to the server its user enters: the name of the phone (its model by default), a public key, the system, processor count and shared memory, the use of processor and memory, whether it runs on battery, and the output of tasks. It has no analytics and no advertising.

A release also sends [crash reports](../README.md#crash-reports) to Sentry, in the United States: the type and the place of the error, the version of the app and of Android, and the model of the phone. They have no commands, output, logs, tokens, addresses, names of files or identifiers of the user. The user cannot turn them off in the app. Declare:


- Crash logs, under **App info and performance**: collected, for app functionality, not optional, encrypted in transit, and processed by Sentry on behalf of the developer.
- Whether what goes to the server counts as collection, because the server belongs to the user or to an organization the user joined. Decide with the definitions in the form.
- Encryption in transit. The app accepts `http://` servers, so the answer "all data is encrypted" is false until Synapse requires `https://`.
- How a user asks for deletion.

### Foreground service

The app declares the type `specialUse`. The [declaration](https://support.google.com/googleplay/android-developer/answer/13392821) asks for a description, the impact of a deferral or an interruption, and a link to a video that shows how the user starts the feature. A proposal:

> The user joins a compute cluster of their own and presses Start. The service then runs the tasks of that cluster while the battery, temperature, network and time rules of the user allow it. A notification shows the state, and Stop ends the service. If the system defers or interrupts it, running tasks are lost and go to another machine. No other type fits: the work is neither a data transfer nor a short service, and it lasts as long as the user leaves the agent on.

### Battery exemption

The app asks for `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`, whose use Play restricts. Check the current policy before the first submission. If it is refused, the app has to open the battery settings instead of asking directly.

### Code from outside the store

Tasks are WebAssembly modules that arrive from the server and run in a sandbox. Read the Device and Network Abuse policy on downloaded code before submitting, and describe the sandbox in the notes for the reviewer.

## Closed testing

A personal developer account created after November 13, 2023 [must run](https://support.google.com/googleplay/android-developer/answer/14151465) a closed test with at least 12 testers, opted in for 14 days without a break, before it can ask for production access.

## Later

From target API level 37, access to the local network needs a permission. Most clusters are on the local network, so raising the target needs that request in the app first.
