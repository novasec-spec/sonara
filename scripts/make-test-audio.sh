#!/usr/bin/env bash
# Makes a few short, tagged audio files (generated tones, no copyrighted music) for the emulator test.
set -euo pipefail
out="$1"; mkdir -p "$out"
make() { # file title artist album genre track freq seconds codec-args...
  local f="$1" t="$2" a="$3" al="$4" g="$5" n="$6" hz="$7" s="$8"; shift 8
  ffmpeg -loglevel error -y -f lavfi -i "sine=frequency=${hz}:duration=${s}" \
    -metadata title="$t" -metadata artist="$a" -metadata album="$al" -metadata genre="$g" -metadata track="$n" "$@" "$out/$f"
}
# Synced test lyrics (written for this test) stored inside every file, so whichever song is playing has some.
lrc=""
for i in $(seq 0 14); do lrc+=$(printf '[00:%02d.00]SONARA test lyric line %d' $((i*5)) $((i+1)))$'\n'; done
lyr=(-metadata "lyrics=$lrc")
make "01 Sunrise Tone.mp3"  "Sunrise Tone"  "Test Ensemble" "Smoke Test Album" "Ambient" 1 330 75 -c:a libmp3lame -b:a 128k "${lyr[@]}"
make "02 Midday Hum.mp3"    "Midday Hum"    "Test Ensemble" "Smoke Test Album" "Ambient" 2 440 75 -c:a libmp3lame -b:a 128k "${lyr[@]}"
make "03 Night Drive.ogg"   "Night Drive"   "Signal Choir"  "Second Album"     "Electronic" 1 520 75 -c:a libvorbis "${lyr[@]}"
make "04 Low Tide.flac"     "Low Tide"      "Signal Choir"  "Second Album"     "Electronic" 2 220 75 -c:a flac "${lyr[@]}"
make "05 Short Clip.m4a"    "Short Clip"    "Signal Choir"  "Second Album"     "Electronic" 3 660 75 -c:a aac -b:a 128k "${lyr[@]}"
ls -la "$out"
