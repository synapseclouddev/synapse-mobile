# Linux proof

An experiment, not a feature. No published build runs shell commands: the `full` flavor contains no Linux, and `.github/workflows/linux-proof.yml` adds it only to its own test build.

The proof starts Debian through [proot](https://github.com/termux/proot) from the app's own process, on an Android 16 emulator (x86_64, target API 36, debuggable build).

## What the tests show

| Question | Result |
|---|---|
| Can a pipeline run? | Yes. `apt-get`, `python3 -m venv`, `pip install pytest` and `pytest` finish with exit code 0 |
| Can a command read `node.key` by its path, through `/proc` or through a link? | No, the paths that were tried do not open |
| Is the app isolated from a command? | **No.** A command opens the memory of the app and of proot for reading and writing |
| Does a kill end every process? | With `SIGKILL` to proot, yes. `SIGTERM` ends nothing |

proot changes the paths a command sees. It does not change the user id, so a command has the same rights as the app and can take `node.key` or the join token from its memory. Closed paths are not protection.

## What must happen before a release

- Commands must run under another user id, for example in a separate app that does not hold the key.
- The proof must pass on an ARM phone and with a build that is not debuggable. Neither was tested.
- Every binary that ships needs its licence text and its source. proot is under GPL-2.0-or-later; check the licence of each library that comes with it.

The proot packages come from the Termux repository at fixed versions and checksums. Termux removes old versions, so the download in `android/fetch-proot.sh` fails once a newer one replaces them.
