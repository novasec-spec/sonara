#!/usr/bin/env bash
# Emulator smoke test: installs the APK, adds test audio, opens SONARA, starts playback through the UI
# and checks the media session, notification and headset-style media keys. Saves screenshots.
set -uo pipefail
dir="$1"; out="$dir/out"; mkdir -p "$out"
log="$out/smoke-log.txt"; : > "$log"
pkg=com.novasec.sonara
pass=0; fail=0
note() { echo "$*" | tee -a "$log"; }
check() { if eval "$2"; then pass=$((pass+1)); note "PASS: $1"; else fail=$((fail+1)); note "FAIL: $1"; fi; }
shot() { adb exec-out screencap -p > "$out/$1.png"; note "screenshot: $1.png"; }
ui_tap() { # tap the first node whose text or content-desc matches $1
  adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1
  adb pull /sdcard/ui.xml "$out/ui.xml" >/dev/null 2>&1
  local xy
  xy=$(python3 - "$out/ui.xml" "$1" <<'PY'
import re, sys, xml.etree.ElementTree as ET
want = sys.argv[2].lower()
for n in ET.parse(sys.argv[1]).getroot().iter("node"):
    label = (n.get("text") or "") + "|" + (n.get("content-desc") or "")
    if want in label.lower():
        x1, y1, x2, y2 = map(int, re.findall(r"\d+", n.get("bounds")))
        print((x1 + x2) // 2, (y1 + y2) // 2); break
PY
)
  if [ -n "$xy" ]; then adb shell input tap $xy; note "tapped '$1' at $xy"; return 0; fi
  note "could not find '$1' on screen"; return 1
}
session() { adb shell dumpsys media_session > "$out/media_session.txt"; }

adb wait-for-device
adb shell settings put global window_animation_scale 0
adb install -r -g "$dir"/sonara-*.apk >> "$log" 2>&1
check "APK installs" "adb shell pm path $pkg | grep -q package:"

adb shell mkdir -p /sdcard/Music/SonaraTest
for f in "$dir"/audio/*; do adb push "$f" /sdcard/Music/SonaraTest/ >/dev/null; done
adb shell content call --uri content://media --method scan_volume --arg external_primary >> "$log" 2>&1 || true
for f in "$dir"/audio/*; do adb shell am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d "file:///sdcard/Music/SonaraTest/$(basename "$f" | sed 's/ /%20/g')" >/dev/null 2>&1 || true; done
sleep 8
adb shell pm grant $pkg android.permission.READ_MEDIA_AUDIO 2>/dev/null || true
adb shell pm grant $pkg android.permission.POST_NOTIFICATIONS 2>/dev/null || true

adb logcat -c
adb shell am start -W -n $pkg/.ui.MainActivity >> "$log" 2>&1
sleep 6
shot 01-home
check "App is running after launch" "adb shell pidof $pkg >/dev/null"

ui_tap "Library" && sleep 3 && shot 02-library-songs
adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1; adb pull /sdcard/ui.xml "$out/ui.xml" >/dev/null 2>&1
check "Library lists the test songs" "grep -q 'Sunrise Tone' '$out/ui.xml' && grep -q 'Night Drive' '$out/ui.xml'"

ui_tap "Albums" && sleep 2 && shot 03-library-albums
ui_tap "Songs" && sleep 2
ui_tap "Shuffle" ; sleep 4
session
check "Media session is playing" "grep -Eq 'state=PlaybackState \\{state=(PLAYING\\()?3' '$out/media_session.txt'"
shot 04-mini-player

adb shell dumpsys notification --noredact > "$out/notifications.txt"
check "Playback notification is posted" "grep -q 'pkg=$pkg' '$out/notifications.txt'"

before=$(grep -m1 -o 'description=[^,]*' "$out/media_session.txt" || true)
adb shell input keyevent KEYCODE_MEDIA_NEXT; sleep 3; session
after=$(grep -m1 -o 'description=[^,]*' "$out/media_session.txt" || true)
note "track before next key: $before / after: $after"
check "Media 'next' key changes track" "[ -n \"$after\" ] && [ \"$before\" != \"$after\" ]"

adb shell input keyevent KEYCODE_MEDIA_PAUSE; sleep 2; session
check "Media 'pause' key pauses" "grep -Eq 'state=PlaybackState \\{state=(PAUSED\\()?2' '$out/media_session.txt'"
cp "$out/media_session.txt" "$out/media-session-paused.txt"
adb shell input keyevent KEYCODE_MEDIA_PLAY; sleep 2

# Open Now Playing by tapping the mini player's title area (left of its Pause button).
adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1; adb pull /sdcard/ui.xml "$out/ui.xml" >/dev/null 2>&1
xy=$(python3 - "$out/ui.xml" <<'PY'
import re, sys, xml.etree.ElementTree as ET
for n in ET.parse(sys.argv[1]).getroot().iter("node"):
    if (n.get("content-desc") or "") == "Pause":
        x1, y1, x2, y2 = map(int, re.findall(r"\d+", n.get("bounds"))); print(x1 // 2, (y1 + y2) // 2); break
PY
)
if [ -n "$xy" ]; then adb shell input tap $xy; note "tapped mini player at $xy"; fi
sleep 3
shot 05-now-playing
adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1; adb pull /sdcard/ui.xml "$out/ui.xml" >/dev/null 2>&1
check "Now Playing opens from the mini player" "grep -q 'Close player' '$out/ui.xml'"
ui_tap "Queue" ; sleep 2 ; shot 06-queue
adb shell input keyevent KEYCODE_BACK; sleep 1

# Milestone 2: synced lyrics stored inside the test files
ui_tap "Lyrics" ; sleep 4 ; shot 09-lyrics
adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1; adb pull /sdcard/ui.xml "$out/ui.xml" >/dev/null 2>&1
cp "$out/ui.xml" "$out/ui-lyrics.xml"
check "Lyrics from the song file show on Now Playing" "grep -q 'SONARA test lyric line' '$out/ui.xml' && grep -q 'Stored inside the song file' '$out/ui.xml'"

# Milestone 2: equalizer, opened from Now Playing
ui_tap "Equalizer" ; sleep 3 ; shot 10-equalizer
adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1; adb pull /sdcard/ui.xml "$out/ui.xml" >/dev/null 2>&1
check "Equalizer screen opens" "grep -q 'Equalizer off' '$out/ui.xml' && grep -q 'Presets' '$out/ui.xml'"
ui_tap "Equalizer off" ; sleep 1
ui_tap "Rock" ; sleep 2 ; shot 11-equalizer-rock
adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1; adb pull /sdcard/ui.xml "$out/ui.xml" >/dev/null 2>&1
check "Equalizer turns on with a preset" "grep -q 'Equalizer on' '$out/ui.xml'"
adb shell input swipe 160 450 160 120 400; sleep 1; adb shell input swipe 160 450 160 120 400; sleep 2; shot 12-equalizer-bands
adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1; adb pull /sdcard/ui.xml "$out/ui.xml" >/dev/null 2>&1
check "Equalizer band sliders show" "grep -q 'hertz band' '$out/ui.xml'"
adb shell dumpsys media.audio_flinger > "$out/audio_flinger.txt" 2>&1 || true
note "audio_flinger lines mentioning Equalizer: $(grep -ci equalizer "$out/audio_flinger.txt" || true)"
session
check "Music keeps playing with the equalizer on" "grep -Eq 'state=PlaybackState \\{state=(PLAYING\\()?3' '$out/media_session.txt'"
adb shell input keyevent KEYCODE_BACK; sleep 1

# Milestone 2: home screen widgets are registered with Android
adb shell dumpsys appwidget > "$out/appwidget.txt" 2>&1 || true
check "Both home screen widgets are available" "grep -q 'widget.BarWidget' '$out/appwidget.txt' && grep -q 'widget.SquareWidget' '$out/appwidget.txt'"

adb shell cmd statusbar expand-notifications; sleep 2; shot 07-notification
adb shell cmd statusbar collapse

ui_tap "Search" ; sleep 2 ; shot 08-search

adb logcat -d > "$out/logcat.txt"
check "No crash in the log" "! grep -q 'FATAL EXCEPTION' '$out/logcat.txt'"
grep -A20 'FATAL EXCEPTION' "$out/logcat.txt" >> "$log" || true
check "App still running at the end" "adb shell pidof $pkg >/dev/null"

{
  echo "### Emulator smoke test (Android 14): $pass passed, $fail failed"
  grep -E '^(PASS|FAIL)' "$log" | sed 's/^/- /'
} > "$out/summary.md"
cat "$out/summary.md"
exit 0
