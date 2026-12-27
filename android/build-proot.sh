#!/usr/bin/env bash
set -euo pipefail

root="$(cd "$(dirname "$0")/.." && pwd)"
tools="$(echo "${ANDROID_NDK_HOME:?set ANDROID_NDK_HOME to an NDK r27 or newer}"/toolchains/llvm/prebuilt/*/bin)"
sources="$root/android/proot/build/sources"
api=26

fetch() {
  local name="$1" checksum="$2" url="$3"

  mkdir -p "$sources"
  [ -f "$sources/$name" ] || curl -fsSL --retry 5 -o "$sources/$name" "$url"
  echo "$checksum  $sources/$name" | shasum -a 256 --check --quiet
}

build() {
  local triple="$1" abi="$2"
  local work="$root/android/proot/build/$abi"
  local out="$root/android/linux/src/main/jniLibs/$abi"
  local flags="-O2 -fPIE -ffile-prefix-map=$work=."
  local pages="-Wl,-z,max-page-size=16384 -Wl,-z,common-page-size=16384"

  export CC="$tools/$triple$api-clang" STRIP="$tools/llvm-strip" OBJCOPY="$tools/llvm-objcopy" OBJDUMP="$tools/llvm-objdump"

  rm -rf "$work"
  mkdir -p "$work/bin" "$work/lib" "$out"
  ln -s "$tools/llvm-readelf" "$work/bin/readelf"

  for archive in "$sources"/*.tar.gz; do
    tar -xzf "$archive" -C "$work"
  done

  "$CC" $flags -I"$root/android/proot/talloc" -I"$(echo "$work"/talloc-*)" -c "$work"/talloc-*/talloc.c -o "$work/talloc.o"
  "$tools/llvm-ar" rcs "$work/lib/libtalloc.a" "$work/talloc.o"

  PATH="$work/bin:$PATH" \
    CPPFLAGS="-DARG_MAX=131072 -I$(echo "$work"/talloc-*)" \
    CFLAGS="$flags" \
    LOADER_LDFLAGS="$pages" \
    LDFLAGS="-pie -L$work/lib $pages" \
    make -C "$work"/proot-*/src GIT=false PROOT_UNBUNDLE_LOADER=/loader proot

  "$STRIP" -o "$out/libproot.so" "$work"/proot-*/src/proot
  "$STRIP" -o "$out/libproot_loader.so" "$work"/proot-*/src/loader/loader
}

fetch proot-5.1.107.106.tar.gz ed415f801a68dd7eb552881b7b9b27414e6d30bf39ddbaa82037e44f4459806b https://github.com/termux/proot/archive/refs/tags/v5.1.107.106.tar.gz
fetch talloc-2.6.0.tar.gz 26e4cfaaf37ef924b453079fcc08ef5deb612caf6579b11fe29ebedd6f60d93d https://www.samba.org/ftp/talloc/talloc-2.6.0.tar.gz

build aarch64-linux-android arm64-v8a
build x86_64-linux-android x86_64

tar -czf "$root/android/proot/build/Synapse-Android-Linux-source.tar.gz" \
  -C "$sources" proot-5.1.107.106.tar.gz talloc-2.6.0.tar.gz \
  -C "$root" android/build-proot.sh android/proot/talloc/replace.h
