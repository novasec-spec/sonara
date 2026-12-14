#!/usr/bin/env bash
# Makes two short spoken test songs (espeak-ng voice over a quiet tone; words written for this test)
# for the auto lyrics checks. Each sentence starts at a known time, so the test can check the timing.
set -euo pipefail
out="$1"; mkdir -p "$out"; tmp=$(mktemp -d)
speak() { # file title seconds tag-lyrics "start|sentence"...
  local f="$1" t="$2" len="$3" tag="$4"; shift 4
  local inputs=() filters="" i=1
  for item in "$@"; do
    local at="${item%%|*}" words="${item#*|}"
    espeak-ng -v en-us -s 140 -w "$tmp/s$i.wav" "$words"
    inputs+=(-i "$tmp/s$i.wav")
    filters+="[$i:a]aresample=44100,adelay=$((at*1000)):all=1[v$i];"
    i=$((i+1))
  done
  local mix="[0:a]" n=1
  for _ in "$@"; do mix+="[v$n]"; n=$((n+1)); done
  ffmpeg -loglevel error -y -f lavfi -i "sine=frequency=196:duration=${len}:sample_rate=44100" "${inputs[@]}" \
    -filter_complex "[0:a]volume=0.05[bed];${filters}[bed]$(printf '[v%d]' $(seq 1 $#))amix=inputs=$(( $# + 1 )):duration=first:normalize=0[out]" \
    -map "[out]" -ac 2 -c:a libmp3lame -b:a 128k \
    -metadata title="$t" -metadata artist="Voice Test" -metadata album="Spoken Tests" -metadata genre="Spoken" \
    ${tag:+-metadata "lyrics=$tag"} "$out/$f"
}
# No lyrics at all: SONARA has to hear them.
speak "06 Spoken Story.mp3" "Spoken Story" 32 "" \
  "2|The quick brown fox jumps over the lazy dog." \
  "9|She sells sea shells by the sea shore." \
  "16|Music makes the morning feel brighter." \
  "23|We walk together under the evening sky."
# Plain lyrics with no times: SONARA has to time them.
plain=$'Every river finds its way to the ocean\nBright stars are shining over the city\nHold on to the dreams you carry\nTomorrow brings another chance to sing'
speak "07 Spoken Lines.mp3" "Spoken Lines" 32 "$plain" \
  "3|Every river finds its way to the ocean." \
  "10|Bright stars are shining over the city." \
  "17|Hold on to the dreams you carry." \
  "24|Tomorrow brings another chance to sing."
rm -rf "$tmp"
ls -la "$out"
