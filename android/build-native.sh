#!/usr/bin/env bash
set -euo pipefail

root="$(cd "$(dirname "$0")/.." && pwd)"
target="${CARGO_TARGET_DIR:-$root/target}"
tools="$(echo "${ANDROID_NDK_HOME:?set ANDROID_NDK_HOME to an NDK r27 or newer}"/toolchains/llvm/prebuilt/*/bin)"
api=26

build() {
  local triple="$1" abi="$2"
  local name="${triple//-/_}"
  local clang="$tools/$triple$api-clang"

  rustup target add "$triple"

  env \
    "CC_$name=$clang" \
    "AR_$name=$tools/llvm-ar" \
    "CARGO_TARGET_$(echo "$name" | tr '[:lower:]' '[:upper:]')_LINKER=$clang" \
    "CARGO_TARGET_$(echo "$name" | tr '[:lower:]' '[:upper:]')_RUSTFLAGS=-Clink-arg=-Wl,-z,max-page-size=16384 -Clink-arg=-Wl,-z,common-page-size=16384" \
    cargo build --release --locked --manifest-path "$root/Cargo.toml" -p synapse-mobile -p synapse-linux --target "$triple"

  local built="$target/$triple/release"
  local app="$root/android/app/src"
  local linux="$root/android/linux/src/main/jniLibs/$abi"

  install -d "$app/main/jniLibs/$abi" "$app/full/jniLibs/$abi" "$linux"
  cp "$built/libsynapse_mobile.so" "$app/main/jniLibs/$abi/"
  cp "$built/synapse-linux-client" "$app/full/jniLibs/$abi/libsynapse_linux_client.so"
  cp "$built/libsynapse_linux.so" "$linux/"
}

build aarch64-linux-android arm64-v8a
build x86_64-linux-android x86_64
