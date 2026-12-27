#!/usr/bin/env bash
set -euo pipefail

root="$(cd "$(dirname "$0")/.." && pwd)"
libraries="$root/android/app/src/full/jniLibs/x86_64"
work="$(mktemp -d)"
trap 'rm -rf "$work"' EXIT

fetch() {
  local path="$1" checksum="$2"

  curl -fsSL -o "$work/package.deb" "https://packages.termux.dev/apt/termux-main/pool/main/$path"
  echo "$checksum  $work/package.deb" | sha256sum --check --quiet
  dpkg-deb -x "$work/package.deb" "$work/files"
}

fetch p/proot/proot_5.1.107.106_x86_64.deb e7d830fac451b3af5de9b86fb1aa593d6b63cd3c31794b794342f80347e60dfc
fetch libt/libtalloc/libtalloc_2.6.0_x86_64.deb 55769ac31bb6ff4ac4ef3df9e12d4d78a48ac788047d3b45581bdcf577c93fff
fetch liba/libandroid-shmem/libandroid-shmem_0.7_x86_64.deb ffa9e4c87467b158b148d0ff92dda796aa038276c2075af3269cdcdb06f25797

prefix="$work/files/data/data/com.termux/files/usr"
mkdir -p "$libraries"
cp "$prefix/bin/proot" "$libraries/libproot.so"
cp "$prefix/libexec/proot/loader" "$libraries/libproot_loader.so"
cp -L "$prefix/lib/libtalloc.so.2" "$libraries/libtalloc.so"
cp -L "$prefix/lib/libandroid-shmem.so" "$libraries/libandroid-shmem.so"

patchelf --set-soname libtalloc.so "$libraries/libtalloc.so"
patchelf --replace-needed libtalloc.so.2 libtalloc.so "$libraries/libproot.so"
patchelf --print-needed "$libraries/libproot.so"
