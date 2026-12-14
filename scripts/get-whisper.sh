#!/usr/bin/env bash
# Downloads the whisper.cpp source (MIT licence) that SONARA's on-device auto lyrics are built from,
# checks it against a pinned SHA-256, and unpacks it to third_party/whisper.cpp (not committed).
set -euo pipefail
VERSION="v1.8.2"
SHA256="bcee25589bb8052d9e155369f6759a05729a2022d2a8085c1aa4345108523077"
root="$(cd "$(dirname "$0")/.." && pwd)"
dest="$root/third_party/whisper.cpp"
if [ -f "$dest/.sonara-version" ] && [ "$(cat "$dest/.sonara-version")" = "$VERSION" ]; then
  echo "whisper.cpp $VERSION already in place"; exit 0
fi
tmp="$(mktemp -d)"
curl -sSfL --retry 4 "https://codeload.github.com/ggml-org/whisper.cpp/tar.gz/refs/tags/$VERSION" -o "$tmp/w.tgz"
echo "$SHA256  $tmp/w.tgz" | sha256sum -c -
rm -rf "$dest" && mkdir -p "$dest"
tar -xzf "$tmp/w.tgz" -C "$dest" --strip-components=1
echo "$VERSION" > "$dest/.sonara-version"
rm -rf "$tmp"
echo "whisper.cpp $VERSION unpacked to $dest"
