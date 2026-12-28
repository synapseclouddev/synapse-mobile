# Changelog

## v0.15.0 — 2026-12-28

### Breaking Changes
- **android:** make Synapse Linux an app of its own and report crashes (#25)

### Bug Fixes
- **android:** list the libraries and open each licence on tap (#22) (#23)

### Performance
- **android:** update the notification only when its text changes (#28) (#32)
- **android:** ship only arm64 in the APKs of a release (#27) (#31)
- **android:** build smaller native libraries (#26) (#30)

### Docs
- add a quick start and troubleshooting to the README (#20) (#21)

### CI
- **android:** cache the Rust dependencies for pull requests (#29) (#33)

### Chores
- **platform:** restore platform.toml (#12) (#19)

## v0.14.1 — 2026-12-27

### Bug Fixes
- **android:** ship the licence notices of the libraries (#17)

## v0.14.0 — 2026-12-27

### Features
- **android:** run shell commands in a companion app without the node key (#14)

### Tests
- **android:** run a Python pipeline in Debian on an emulator (#3) (#4)

### Chores
- **platform:** remove platform.toml (#12) (#13)

## v0.13.0 — 2026-12-27

### Features
- keep one node for each phone and stop when the cluster removes it (#8) (#10)
- split the Android screen into Activity, Connection and Limits (#6) (#7)

## v0.12.0 — 2026-12-27

### Breaking Changes
- rename the application identifiers to dev.synapsecloud.synapse (#155)
- **server:** give each cluster an owner with an email and a password (#134) (#139)
- **agent:** always run shell commands (#119)

### Features
- build and release the Android app from this repository (#1) (#2)
- let jobs avoid nodes and nodes refuse jobs (#96) (#105)
- **android:** run the agent on a phone under battery, heat and network rules (#38)

### Bug Fixes
- **android:** keep a paused phone in the list of nodes (#136) (#137)

### Docs
- add Apache-2.0 license and fix stale security and CLI docs (#10)

### Chores
- point the repository back at actionplatform (#125) (#126)
- point the repository at dotflow-io (#110)
