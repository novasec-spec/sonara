#!/usr/bin/env bash
# Emulator smoke test: installs the APK, adds test audio, opens SONARA, starts playback through the UI
# and checks the media session, notification and headset-style media keys. Saves screenshots.
set -uo pipefail
dir="$1"; out="$dir/out"; mkdir -p "$out"
log="$out/smoke-log.txt"; : > "$log"
pkg=com.novasec.sonara
here=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)
pass=0; fail=0
note() { echo "$*" | tee -a "$log"; }
check() { if eval "$2"; then pass=$((pass+1)); note "PASS: $1"; else fail=$((fail+1)); note "FAIL: $1"; fi; }
shot() { adb exec-out screencap -p > "$out/$1.png"; note "screenshot: $1.png"; }
dump() { # save the screen's UI tree; retries because a dump fails while something is animating
  local i
  for i in 1 2 3 4 5; do
    adb shell rm -f /sdcard/ui.xml >/dev/null 2>&1
    adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1
    if adb pull /sdcard/ui.xml "$out/ui.xml" >/dev/null 2>&1 && grep -q '<hierarchy' "$out/ui.xml"; then
      # The emulator sometimes shows "<app> isn't responding" for its own launcher; press Wait and look again.
      if grep -q "isn.*t responding" "$out/ui.xml"; then
        local w
        w=$(python3 - "$out/ui.xml" <<'PY2'
import re, sys, xml.etree.ElementTree as ET
for n in ET.parse(sys.argv[1]).getroot().iter("node"):
    if (n.get("text") or "") == "Wait":
        x1, y1, x2, y2 = map(int, re.findall(r"\d+", n.get("bounds")))
        print((x1 + x2) // 2, (y1 + y2) // 2); break
PY2
)
        note "closing a system 'isn't responding' dialog"
        if [ -n "$w" ]; then adb shell input tap $w; else adb shell input keyevent KEYCODE_BACK; fi
        sleep 2; continue
      fi
      # Rows covered by the floating glass bars are in the tree but can't be tapped; leave them out.
      python3 "$here/hide-under-bars.py" "$out/ui.xml" 2>/dev/null
      return 0
    fi
    sleep 1
  done
  note "UI dump failed"; : > "$out/ui.xml"; return 1
}
ui_tap() { # tap the first node whose text or content-desc matches $1
  dump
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
ui_scroll_tap() { # scroll down until a node matching $1 shows, then tap it
  for _ in 1 2 3 4 5 6 7 8; do
    dump; if grep -qi "$1" "$out/ui.xml"; then ui_tap "$1"; return $?; fi
    adb shell input swipe 160 380 160 110 400; sleep 1  # stay above the mini player: swiping up on it opens Now Playing
  done
  note "could not find '$1' after scrolling"; return 1
}
ui_tap_exact() { # tap the first node whose whole text is $1
  dump
  local xy
  xy=$(python3 - "$out/ui.xml" "$1" <<'PY2'
import re, sys, xml.etree.ElementTree as ET
for n in ET.parse(sys.argv[1]).getroot().iter("node"):
    if (n.get("text") or "").strip().lower() == sys.argv[2].lower():
        x1, y1, x2, y2 = map(int, re.findall(r"\d+", n.get("bounds")))
        print((x1 + x2) // 2, (y1 + y2) // 2); break
PY2
)
  if [ -n "$xy" ]; then adb shell input tap $xy; note "tapped exactly '$1' at $xy"; return 0; fi
  note "could not find exactly '$1'"; return 1
}
ui_tap_field() { # tap the text box whose value matches $1
  dump
  local xy
  xy=$(python3 - "$out/ui.xml" "$1" <<'PY2'
import re, sys, xml.etree.ElementTree as ET
want = sys.argv[2].lower()
for n in ET.parse(sys.argv[1]).getroot().iter("node"):
    if "EditText" in (n.get("class") or "") and want in (n.get("text") or "").lower():
        x1, y1, x2, y2 = map(int, re.findall(r"\d+", n.get("bounds")))
        print((x1 + x2) // 2, (y1 + y2) // 2); break
PY2
)
  if [ -n "$xy" ]; then adb shell input tap $xy; note "tapped text box '$1' at $xy"; return 0; fi
  note "could not find text box '$1'"; return 1
}
ui_long_press() { # long-press the first node matching $1
  dump
  local xy
  xy=$(python3 - "$out/ui.xml" "$1" <<'PY2'
import re, sys, xml.etree.ElementTree as ET
want = sys.argv[2].lower()
for n in ET.parse(sys.argv[1]).getroot().iter("node"):
    if want in ((n.get("text") or "") + "|" + (n.get("content-desc") or "")).lower():
        x1, y1, x2, y2 = map(int, re.findall(r"\d+", n.get("bounds")))
        print((x1 + x2) // 2, (y1 + y2) // 2); break
PY2
)
  if [ -n "$xy" ]; then adb shell input swipe $xy $xy 900; note "long-pressed '$1' at $xy"; return 0; fi
  note "could not find '$1' to long-press"; return 1
}

ui_tap_below() { # tap the first row under the line of text that starts with $1
  dump
  local xy
  xy=$(python3 - "$out/ui.xml" "$1" <<'PY2'
import re, sys, xml.etree.ElementTree as ET
nodes = []
for n in ET.parse(sys.argv[1]).getroot().iter("node"):
    x1, y1, x2, y2 = map(int, re.findall(r"\d+", n.get("bounds")))
    nodes.append(((n.get("text") or "").strip(), x1, y1, x2, y2))
head = next((b for b in nodes if b[0].lower().startswith(sys.argv[2].lower())), None)
if head:
    below = [b for b in nodes if b[0] and b[2] >= head[4] and b[1] > 40]
    if below:
        t = min(below, key=lambda b: b[2])
        print((t[1] + t[3]) // 2, (t[2] + t[4]) // 2)
PY2
)
  if [ -n "$xy" ]; then adb shell input tap $xy; note "tapped the first row under '$1' at $xy"; return 0; fi
  note "could not find '$1'"; return 1
}
ui_tap_desc_prefix() { # tap the first button whose description starts with $1
  dump
  local xy
  xy=$(python3 - "$out/ui.xml" "$1" <<'PY2'
import re, sys, xml.etree.ElementTree as ET
for n in ET.parse(sys.argv[1]).getroot().iter("node"):
    if (n.get("content-desc") or "").startswith(sys.argv[2]) and not (n.get("text") or ""):
        x1, y1, x2, y2 = map(int, re.findall(r"\d+", n.get("bounds")))
        print((x1 + x2) // 2, (y1 + y2) // 2); break
PY2
)
  if [ -n "$xy" ]; then adb shell input tap $xy; note "tapped button '$1...' at $xy"; return 0; fi
  note "could not find a button starting '$1'"; return 1
}
wait_rows() { # wait up to $1 seconds for an online list to load (rows have a "More options" button)
  for _ in $(seq 1 "$1"); do
    dump
    if [ "$(grep -o 'More options' "$out/ui.xml" | wc -l)" -ge 3 ]; then return 0; fi
    if grep -q 'Try again' "$out/ui.xml"; then note "the list shows an error"; return 1; fi
    sleep 1
  done
  return 1
}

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
dump
check "Glass look: the floating glass bars show" "grep -q 'glass_bars' '$out/ui.xml'"

ui_tap "Library" && sleep 3 && shot 02-library-songs
dump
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
dump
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
dump
check "Now Playing opens from the mini player" "grep -q 'Close player' '$out/ui.xml'"
ui_tap "Queue" ; sleep 2 ; shot 06-queue
adb shell input keyevent KEYCODE_BACK; sleep 1

# Milestone 2: synced lyrics stored inside the test files
ui_tap "Lyrics" ; sleep 4 ; shot 09-lyrics
dump
cp "$out/ui.xml" "$out/ui-lyrics.xml"
check "Lyrics from the song file show on Now Playing" "grep -q 'SONARA test lyric line' '$out/ui.xml' && grep -q 'Stored inside the song file' '$out/ui.xml'"

# Milestone 2: equalizer, opened from Now Playing
ui_tap "Equalizer" ; sleep 3 ; shot 10-equalizer
dump
check "Equalizer screen opens" "grep -q 'Equalizer off' '$out/ui.xml' && grep -q 'Presets' '$out/ui.xml'"
ui_tap "Equalizer off" ; sleep 1
ui_tap "Rock" ; sleep 2 ; shot 11-equalizer-rock
dump
check "Equalizer turns on with a preset" "grep -q 'Equalizer on' '$out/ui.xml'"
adb shell input swipe 160 450 160 120 400; sleep 1; adb shell input swipe 160 450 160 120 400; sleep 2; shot 12-equalizer-bands
dump
check "Equalizer band sliders show" "grep -q 'hertz band' '$out/ui.xml'"
adb shell dumpsys media.audio_flinger > "$out/audio_flinger.txt" 2>&1 || true
note "audio_flinger lines mentioning Equalizer: $(grep -ci equalizer "$out/audio_flinger.txt" || true)"
session
check "Music keeps playing with the equalizer on" "grep -Eq 'state=PlaybackState \\{state=(PLAYING\\()?3' '$out/media_session.txt'"
adb shell input keyevent KEYCODE_BACK; sleep 1

# Milestone 2: home screen widgets are registered with Android
adb shell dumpsys appwidget > "$out/appwidget.txt" 2>&1 || true
check "Both home screen widgets are available" "grep -q 'widget.BarWidget' '$out/appwidget.txt' && grep -q 'widget.SquareWidget' '$out/appwidget.txt'"

# Milestone 3: crossfade, balance and mono, tag editing, SONARA Wrapped
sleep 2
ui_tap "Close player" ; sleep 2
dump; cp "$out/ui.xml" "$out/ui-before-settings.xml"
ui_tap "Settings" ; sleep 3
ui_scroll_tap "6 s" ; sleep 2 ; shot 13-settings-crossfade
sleep 1; dump
check "Crossfade length can be picked" "grep -q 'over 6 seconds' '$out/ui.xml'"
ui_scroll_tap "Keep albums seamless" ; sleep 1   # turn it off so the test album's songs crossfade too
ui_scroll_tap "Mono audio" ; sleep 2 ; shot 14-settings-mono
dump
check "Balance and mono settings show" "grep -q 'Centred' '$out/ui.xml' && grep -q 'Mono audio' '$out/ui.xml'"
session
check "Music keeps playing with mono audio on" "grep -Eq 'state=PlaybackState \\{state=(PLAYING\\()?3' '$out/media_session.txt'"
# Start a fresh queue so there is always a next song to fade into
ui_tap "Library" ; sleep 2 ; ui_tap "Songs" ; sleep 2 ; ui_tap "Shuffle" ; sleep 3
note "waiting up to 90 s for the song to reach its last 6 seconds"
cf=0
for _ in $(seq 1 45); do
  if adb logcat -d -s SonaraCrossfade:I | grep -q 'Crossfade finished'; then cf=1; break; fi
  sleep 2
done
adb logcat -d -s SonaraCrossfade:I > "$out/crossfade-log.txt"
check "Crossfade runs between two songs" "grep -q 'Crossfade started' '$out/crossfade-log.txt' && grep -q 'Crossfade finished' '$out/crossfade-log.txt'"
session
check "Playback continues on the next song after the crossfade" "grep -Eq 'state=PlaybackState \\{state=(PLAYING\\()?3' '$out/media_session.txt'"

# Tag editing on one of the test files
ui_tap "Library" ; sleep 3
ui_tap "Songs" ; sleep 2
ui_long_press "Midday Hum" ; sleep 2 ; shot 15-song-menu
ui_tap "Edit tags" ; sleep 3 ; shot 16-tag-editor
dump
check "Tag editor opens with the song's tags" "grep -q 'Save tags' '$out/ui.xml' && grep -q 'Midday Hum' '$out/ui.xml'"
ui_tap_field "Midday Hum" ; sleep 1
adb shell input keyevent KEYCODE_MOVE_END
for _ in $(seq 1 14); do adb shell input keyevent KEYCODE_DEL; done
adb shell input text "Edited%sHum" ; sleep 1
ui_scroll_tap "Save tags" ; sleep 3 ; shot 17-write-permission
ui_tap_exact "Allow" ; sleep 8 ; shot 18-after-save
ui_tap "Songs" ; sleep 2 ; dump
check "Edited title shows in the library" "grep -q 'Edited Hum' '$out/ui.xml'"
adb shell content query --uri content://media/external/audio/media --projection title:_display_name > "$out/mediastore.txt" 2>&1 || true
check "Android's media store sees the new title" "grep -q 'title=Edited Hum' '$out/mediastore.txt'"

# SONARA Wrapped
ui_tap "Home" ; sleep 2
ui_tap "Listening stats" ; sleep 3
ui_tap "Wrapped" ; sleep 4 ; shot 19-wrapped
dump
check "SONARA Wrapped opens" "grep -q 'SONARA Wrapped' '$out/ui.xml'"
check "Wrapped shows this year's listening" "grep -q 'minutes of music' '$out/ui.xml'"
adb shell input swipe 280 350 40 350 300 ; sleep 2 ; shot 20-wrapped-page-2
adb shell input keyevent KEYCODE_BACK ; sleep 1
adb shell input keyevent KEYCODE_BACK ; sleep 1

# Milestone 4: Discover (Audius, Internet Archive, Radio Browser). Needs the emulator's internet.
ui_tap "Discover" ; sleep 3 ; shot 21-discover-off
dump
check "Discover stays off until the listener turns it on" "grep -q 'Turn on Discover' '$out/ui.xml'"
ui_tap "Turn on Discover" ; sleep 2
wait_rows 40 ; shot 22-discover-audius
check "Audius trending loads" "grep -q 'Trending this week' '$out/ui.xml' && [ \$(grep -o 'More options' '$out/ui.xml' | wc -l) -ge 3 ]"
ui_tap_below "Trending this week" ; sleep 12
session
check "An Audius track streams" "grep -Eq 'state=PlaybackState \\{state=(PLAYING\\()?3' '$out/media_session.txt' && grep -q 'Audius' '$out/media_session.txt'"
adb shell am start -n $pkg/.ui.MainActivity --ez com.novasec.sonara.OPEN_PLAYER true >/dev/null 2>&1 ; sleep 4 ; shot 23-now-playing-online
dump
check "Now Playing shows where the stream comes from" "grep -q 'Streaming from Audius' '$out/ui.xml'"
ui_tap "Close player" ; sleep 2

ui_tap_exact "Free downloads" ; sleep 2
wait_rows 1 >/dev/null 2>&1
for _ in $(seq 1 40); do dump; grep -q 'CC ' "$out/ui.xml" && break; grep -q 'Try again' "$out/ui.xml" && break; sleep 1; done
shot 24-discover-archive
check "Creative Commons albums load with their licences" "grep -q 'Most downloaded netlabel albums' '$out/ui.xml' && grep -q 'CC ' '$out/ui.xml'"
ui_tap_below "Most downloaded netlabel albums" ; sleep 2
for _ in $(seq 1 40); do dump; grep -q 'Download all' "$out/ui.xml" && break; grep -q 'Try again\|no playable audio' "$out/ui.xml" && break; sleep 1; done
shot 25-archive-album
check "An archive album opens with its licence and tracks" "grep -q 'Licence:' '$out/ui.xml' && grep -q 'Download all' '$out/ui.xml'"
ui_tap_desc_prefix "Download " ; sleep 3 ; shot 26-download-started
note "waiting up to 120 s for the download"
dl=0
for _ in $(seq 1 60); do
  if adb shell ls /sdcard/Music/SONARA 2>/dev/null | grep -qi '\.\(mp3\|ogg\|flac\)'; then dl=1; break; fi
  sleep 2
done
adb shell ls -l /sdcard/Music/SONARA > "$out/downloads.txt" 2>&1 || true
check "The track downloads into Music/SONARA" "[ $dl = 1 ]"
note "waiting up to 60 s for Android's media store to list it"
for _ in $(seq 1 30); do
  adb shell content query --uri content://media/external/audio/media --projection _data > "$out/mediastore-dl.txt" 2>&1 || true
  grep -q '/Music/SONARA/' "$out/mediastore-dl.txt" && break
  sleep 2
done
adb logcat -d -s SonaraOnline:* DownloadManager:* MediaProvider:* > "$out/download-log.txt" 2>&1 || true
check "Android's media store lists the download" "grep -q '/Music/SONARA/' '$out/mediastore-dl.txt'"
ui_tap_exact "Play" ; sleep 12
session
check "An archive track streams" "grep -Eq 'state=PlaybackState \\{state=(PLAYING\\()?3' '$out/media_session.txt'"
adb shell input keyevent KEYCODE_BACK ; sleep 2
dump
grep -q 'Free downloads' "$out/ui.xml" || { ui_tap "Discover" ; sleep 2 ; }

ui_tap_exact "Radio" ; sleep 2
wait_rows 40 ; shot 27-discover-radio
check "Radio stations load" "grep -q 'Most played stations' '$out/ui.xml' && [ \$(grep -o 'More options' '$out/ui.xml' | wc -l) -ge 3 ]"
ui_tap_below "Most played stations" ; sleep 15
session
check "A radio station plays live" "grep -Eq 'state=PlaybackState \\{state=(PLAYING\\()?3' '$out/media_session.txt' && grep -q 'Live radio' '$out/media_session.txt'"
adb shell am start -n $pkg/.ui.MainActivity --ez com.novasec.sonara.OPEN_PLAYER true >/dev/null 2>&1 ; sleep 4 ; shot 28-now-playing-radio
dump
check "Now Playing shows a live station without a seek bar" "grep -q 'LIVE' '$out/ui.xml' && grep -q 'Live from Radio Browser' '$out/ui.xml'"
ui_tap "Close player" ; sleep 2
adb logcat -d -s SonaraOnline:* > "$out/online-log.txt" 2>&1 || true

# Milestone 5: automation (stop after this song, scheduled playback, shortcuts), more widgets, album editing
adb shell settings put system time_12_24 24
route() { adb shell am start -n $pkg/.ui.MainActivity --es com.novasec.sonara.ROUTE "$1" >/dev/null 2>&1; sleep 3; }
playing() { session; grep -Eq 'state=PlaybackState \{state=(PLAYING\()?3' "$out/media_session.txt"; }
paused_now() { session; grep -Eq 'state=PlaybackState \{state=(PAUSED\()?2' "$out/media_session.txt"; }

# Home screen shortcut action: Shuffle all
adb shell am start -a com.novasec.sonara.SHUFFLE_ALL -n $pkg/.ui.MainActivity >/dev/null 2>&1 ; sleep 6
session
check "The Shuffle all shortcut starts local music" "grep -Eq 'state=PlaybackState \\{state=(PLAYING\\()?3' '$out/media_session.txt' && ! grep -q 'Live radio' '$out/media_session.txt'"
adb shell dumpsys shortcut > "$out/shortcuts.txt" 2>&1 || true
check "Android lists SONARA's four shortcuts" "grep -q 'com.novasec.sonara.SHUFFLE_ALL' '$out/shortcuts.txt' && grep -q 'com.novasec.sonara.SEARCH' '$out/shortcuts.txt'"
ui_tap "Close player" >/dev/null 2>&1 ; sleep 1

# Automation screen, alarm permission, then a one-off wake-up time about 4 minutes from now
adb shell appops set $pkg SCHEDULE_EXACT_ALARM allow
route settings/automation ; shot 29-automation
dump
check "Automation screen opens" "grep -qi 'Wake up to music' '$out/ui.xml' && grep -q 'Scheduled playback' '$out/ui.xml'"
ui_tap_exact "Once" ; sleep 1
ui_scroll_tap "Shuffle all" ; sleep 1
adb shell input swipe 160 120 160 450 300 ; adb shell input swipe 160 120 160 450 300 ; sleep 1
# The time is typed into the hour box only (the next full hour, minutes stay at 00); the emulator's clock is
# then moved to just before it, the way a real wait would end.
now_s=$(adb shell date +%s | tr -d '\r')
target_s=$(( (now_s / 3600 + 1) * 3600 ))
tz=$(adb shell date +%z | tr -d '\r')
devtime() { # format epoch seconds $1 in the emulator's time zone with python format $2
  python3 -c 'import sys, datetime as d; z=sys.argv[3]; o=(1 if z[0]=="+" else -1)*(int(z[1:3])*60+int(z[3:5])); print(d.datetime.fromtimestamp(int(sys.argv[1]), d.timezone(d.timedelta(minutes=o))).strftime(sys.argv[2]))' "$1" "$2" "$tz"
}
target=$(devtime "$target_s" %H:%M)
note "setting the wake-up time to $target (device clock $(adb shell date +%H:%M:%S | tr -d '\r'))"
ui_tap_exact "Time" ; sleep 2
ui_tap "Type the time" ; sleep 2 ; shot 30-time-input
dump
f=$(python3 - "$out/ui.xml" <<'PY2'
import re, sys, xml.etree.ElementTree as ET
for n in ET.parse(sys.argv[1]).getroot().iter("node"):
    if "EditText" in (n.get("class") or ""):
        x1, y1, x2, y2 = map(int, re.findall(r"\d+", n.get("bounds")))
        print("%d %d" % ((x1 + x2) // 2, (y1 + y2) // 2)); break
PY2
)
if [ -n "$f" ]; then
  adb shell input tap $f ; sleep 1
  adb shell input keyevent KEYCODE_MOVE_END ; for _ in 1 2 3; do adb shell input keyevent KEYCODE_DEL; done
  adb shell input text "${target%%:*}" ; sleep 1
fi
shot 31-time-typed
ui_tap_exact "Set" ; sleep 3 ; shot 32-automation-set
dump ; cp "$out/ui.xml" "$out/ui-automation.xml"
check "The wake-up time is set and shown" "grep -q 'Next: .*$target' '$out/ui.xml'"
adb shell dumpsys alarm > "$out/alarm.txt" 2>&1 || true
check "Android holds SONARA's wake-up alarm" "grep -q 'com.novasec.sonara' '$out/alarm.txt' && grep -q 'automation.PLAY\\|ScheduledPlayReceiver' '$out/alarm.txt'"

# Stop after this song: the current 75-second song should end and playback should pause
# Make sure one of the short test songs is playing (a long downloaded song would outlast the wait)
for _ in 1 2 3 4 5 6 7 8; do
  session
  grep -m1 -o 'description=[^,]*' "$out/media_session.txt" | grep -Eq 'Sunrise Tone|Midday Hum|Edited Hum|Night Drive|Low Tide|Short Clip' && break
  adb shell input keyevent KEYCODE_MEDIA_NEXT ; sleep 3
done
note "song before stop after this song: $(grep -m1 -o 'description=[^,]*' "$out/media_session.txt")"
ui_scroll_tap "Stop after this song" ; sleep 1 ; shot 33-stop-after-song
adb shell input keyevent KEYCODE_HOME ; sleep 1
note "waiting up to 90 s for the song to end"
stopped=0
for _ in $(seq 1 45); do if paused_now; then stopped=1; break; fi; sleep 2; done
cp "$out/media_session.txt" "$out/media-session-stop-after-song.txt"
check "Stop after this song pauses when the song ends" "[ $stopped = 1 ]"

# Scheduled playback should start music again while the app sits in the background
adb shell settings put global auto_time 0
jump=$(( target_s - 60 ))
if ! adb shell cmd alarm set-time "${jump}000" >> "$log" 2>&1; then
  adb root >/dev/null 2>&1 ; sleep 3 ; adb wait-for-device
  adb shell date "$(devtime "$jump" %m%d%H%M%Y.%S)" >> "$log" 2>&1 || true
fi
note "moved the emulator clock to $(adb shell date +%H:%M:%S | tr -d '\r'); waiting up to 3 minutes for the wake-up time $target"
fired=0
for _ in $(seq 1 60); do
  if adb logcat -d -s SonaraAutomation:I | grep -q 'fired: started=true'; then fired=1; break; fi
  sleep 3
done
adb logcat -d -s SonaraAutomation:I > "$out/automation-log.txt" 2>&1 || true
check "Scheduled playback fires at the set time" "[ $fired = 1 ]"
sleep 4
check "Music is playing after the wake-up time" "playing"
shot 34-after-wake-up
route settings/automation
for _ in 1 2 3; do adb shell input swipe 160 150 160 450 300; done ; sleep 1 ; dump ; shot 34b-automation-after
check "A one-off wake-up turns itself off afterwards" "grep -q 'Start music at a set time' '$out/ui.xml'"

# Widgets: all seven are offered, previews draw, and one can be put on the home screen
route settings/widgets ; shot 35-widgets
dump
check "Widgets screen opens with live previews" "grep -q 'Player bar' '$out/ui.xml' && grep -q 'Add' '$out/ui.xml'"
adb shell dumpsys appwidget > "$out/appwidget-m5.txt" 2>&1 || true
check "Android lists all seven SONARA widgets" "for w in BarWidget SquareWidget CompactWidget MinimalWidget LargeWidget RecentWidget FavoritesWidget; do grep -q \"widget.\$w\" '$out/appwidget-m5.txt' || exit 1; done"
ui_scroll_tap "Large artwork" >/dev/null 2>&1 ; sleep 1
dump ; shot 35b-widgets-large
check "Widgets screen offers the large artwork widget" "grep -q 'Large artwork' '$out/ui.xml'"
xy=$(python3 - "$out/ui.xml" <<'PY2'
import re, sys, xml.etree.ElementTree as ET
nodes = []
for n in ET.parse(sys.argv[1]).getroot().iter("node"):
    x1, y1, x2, y2 = map(int, re.findall(r"\d+", n.get("bounds")))
    nodes.append(((n.get("text") or ""), x1, y1, x2, y2))
head = next((b for b in nodes if b[0].startswith("Large artwork")), None)
adds = [b for b in nodes if b[0] == "Add" and head and b[2] >= head[2]]
if adds:
    b = min(adds, key=lambda b: b[2]); print((b[1] + b[3]) // 2, (b[2] + b[4]) // 2)
PY2
)
if [ -n "$xy" ]; then adb shell input tap $xy; note "tapped Add for Large artwork at $xy"; fi
sleep 3 ; shot 36-pin-widget
ui_tap "Add to home screen" || true
sleep 4
adb shell dumpsys appwidget > "$out/appwidget-pinned.txt" 2>&1 || true
awk '/^ *Widgets:/{f=1} /^ *Hosts:/{f=0} f' "$out/appwidget-pinned.txt" > "$out/appwidget-instances.txt"
check "The large artwork widget lands on the home screen" "grep -q 'LargeWidget' '$out/appwidget-instances.txt'"
adb shell input keyevent KEYCODE_HOME ; sleep 3 ; shot 37-home-widget
for _ in 1 2 3 4 5 6; do   # the launcher can take a moment before its screen can be read
  dump ; grep -q 'content-desc="Next"' "$out/ui.xml" && break ; sleep 2
done
grep -o 'content-desc="[^"]*"' "$out/ui.xml" | sort -u > "$out/home-widget-descriptions.txt" || true
[ -s "$out/home-widget-descriptions.txt" ] || echo "(nothing readable on the home screen)" > "$out/home-widget-descriptions.txt"
if playing; then check "The new widget shows Pause while music plays" "grep -q 'content-desc=\"Pause\"' '$out/home-widget-descriptions.txt'"; fi
before=$(session; grep -m1 -o 'description=[^,]*' "$out/media_session.txt" || true)
if ui_tap "Next"; then sleep 4; fi
after=$(session; grep -m1 -o 'description=[^,]*' "$out/media_session.txt" || true)
note "widget next: $before -> $after"
check "The widget's Next button changes the song" "[ -n \"$after\" ] && [ \"$before\" != \"$after\" ]"

# Album editing: rename an album and give it a cover from the photo picker
ffmpeg -loglevel error -y -f lavfi -i color=c=0x7c4dff:s=600x600 -frames:v 1 "$out/test-cover.jpg"
adb shell mkdir -p /sdcard/Pictures
adb push "$out/test-cover.jpg" /sdcard/Pictures/sonara-test-cover.jpg >/dev/null
adb shell am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d file:///sdcard/Pictures/sonara-test-cover.jpg >/dev/null 2>&1 || true
adb shell content call --uri content://media --method scan_volume --arg external_primary >/dev/null 2>&1 || true
adb shell am start -n $pkg/.ui.MainActivity >/dev/null 2>&1 ; sleep 3
ui_tap "Library" ; sleep 2 ; ui_tap "Albums" ; sleep 2
ui_scroll_tap "Second Album" ; sleep 3
ui_tap "Edit album" ; sleep 3 ; shot 38-edit-album
dump
check "The album editor opens" "grep -q 'Edit album' '$out/ui.xml' && grep -q 'Second Album' '$out/ui.xml'"
ui_tap "Choose a picture" ; sleep 4 ; shot 39-photo-picker
ui_tap_desc_prefix "Photo" || ui_tap "sonara-test-cover" || true
sleep 4 ; shot 40-cover-chosen
dump
check "The chosen cover shows in the album editor" "grep -q 'New cover, 600 x 600' '$out/ui.xml'"
ui_tap_field "Second Album" ; sleep 1
adb shell input keyevent KEYCODE_MOVE_END
for _ in $(seq 1 14); do adb shell input keyevent KEYCODE_DEL; done
adb shell input text "Renamed%sAlbum" ; sleep 1
ui_scroll_tap "Save tags" ; sleep 3 ; shot 41-album-write-permission
ui_tap_exact "Allow" ; sleep 8 ; shot 42-album-saved
for _ in $(seq 1 15); do
  adb shell content query --uri content://media/external/audio/media --projection album:_display_name > "$out/mediastore-album.txt" 2>&1 || true
  grep -q 'album=Renamed Album' "$out/mediastore-album.txt" && break; sleep 2
done
check "Android's media store sees the new album name" "grep -q 'album=Renamed Album' '$out/mediastore-album.txt'"
adb pull "/sdcard/Music/SonaraTest/04 Low Tide.flac" "$out/low-tide.flac" >/dev/null 2>&1 || true
ffprobe -v error -show_streams "$out/low-tide.flac" > "$out/low-tide-streams.txt" 2>&1 || true
check "The new cover is saved inside the album's FLAC file" "grep -q 'codec_type=video' '$out/low-tide-streams.txt'"
adb shell input keyevent KEYCODE_BACK ; sleep 1

# Lyrics upgrade: SONARA hears lyrics from the song, times plain lyrics, and the tap-along editor.
# Two spoken test songs (espeak-ng voice, sentences at known times) are added only now, so earlier counts stay the same.
ui_tap_desc_exact() { # tap the first node whose content-desc is exactly $1
  dump
  local xy
  xy=$(python3 - "$out/ui.xml" "$1" <<'PY2'
import re, sys, xml.etree.ElementTree as ET
for n in ET.parse(sys.argv[1]).getroot().iter("node"):
    if (n.get("content-desc") or "") == sys.argv[2]:
        x1, y1, x2, y2 = map(int, re.findall(r"\d+", n.get("bounds")))
        print((x1 + x2) // 2, (y1 + y2) // 2); break
PY2
)
  if [ -n "$xy" ]; then adb shell input tap $xy; note "tapped button '$1' at $xy"; return 0; fi
  note "could not find button '$1'"; return 1
}
open_now_playing() { # tap the mini player's title area, left of its Pause or Play button
  dump
  local xy
  xy=$(python3 - "$out/ui.xml" <<'PY2'
import re, sys, xml.etree.ElementTree as ET
for n in ET.parse(sys.argv[1]).getroot().iter("node"):
    if (n.get("content-desc") or "") in ("Pause", "Play"):
        x1, y1, x2, y2 = map(int, re.findall(r"\d+", n.get("bounds"))); print(x1 // 2, (y1 + y2) // 2); break
PY2
)
  [ -n "$xy" ] && adb shell input tap $xy; sleep 3
}
show_lyrics() { dump; grep -q 'content-desc="Hide lyrics"' "$out/ui.xml" || ui_tap_desc_exact "Lyrics"; sleep 4; }
wait_auto() { # wait up to $2 seconds for SONARA to finish auto lyrics for song $1
  local i
  for i in $(seq 1 $(( $2 / 5 ))); do
    adb logcat -d -s SonaraAutoLyrics:* > "$out/auto-lyrics.txt" 2>/dev/null || true
    grep -q "finished $1: ok=" "$out/auto-lyrics.txt" && return 0
    sleep 5
  done
  return 1
}
play_song() { # play song $1 from the Songs list and open its lyrics on Now Playing; pause it unless $2 is "keep"
  adb shell am start -n $pkg/.ui.MainActivity >/dev/null 2>&1 ; sleep 2
  dump; grep -q 'content-desc="Close player"' "$out/ui.xml" && { ui_tap_desc_exact "Close player"; sleep 2; }
  ui_tap_exact "Library" ; sleep 2 ; ui_tap_exact "Songs" ; sleep 2
  ui_scroll_tap "$1" ; sleep 3
  [ "${2:-}" = keep ] || { adb shell input keyevent KEYCODE_MEDIA_PAUSE; sleep 1; }  # the spoken songs are short: don't let the next one start
  open_now_playing ; show_lyrics
}
adb shell mkdir -p /sdcard/Music/SonaraTest
for f in "$dir"/voice/*; do adb push "$f" /sdcard/Music/SonaraTest/ >/dev/null; done
adb shell content call --uri content://media --method scan_volume --arg external_primary >/dev/null 2>&1 || true
sleep 3
adb shell am start -n $pkg/.ui.MainActivity >/dev/null 2>&1 ; sleep 2
ui_tap "Library" ; sleep 2 ; ui_tap_desc_exact "Rescan library" ; sleep 6
adb logcat -d > "$out/logcat-before-lyrics.txt" ; adb logcat -c

# 1) No lyrics anywhere: SONARA listens to the song and writes the words down
play_song "Spoken Story" ; shot 43-lyrics-missing
dump
check "A song with no lyrics offers to make them from the song" "grep -q 'Make lyrics from the song' '$out/ui.xml'"
ui_tap_exact "Make lyrics from the song" ; sleep 2 ; shot 44-auto-lyrics-dialog
dump
check "The auto lyrics dialog lists the speech models" "grep -q 'Tiny, 32 MB' '$out/ui.xml' && grep -q 'Base, 60 MB' '$out/ui.xml'"
ui_tap "Tiny, 32 MB" ; sleep 1
ui_tap_exact "Download and start" ; sleep 15 ; shot 45-auto-lyrics-working
wait_auto "Spoken Story" 600 || note "auto lyrics did not finish in time"
sleep 3 ; shot 46-auto-lyrics-result ; dump
cp "$out/auto-lyrics.txt" "$out/auto-lyrics-hear.txt" 2>/dev/null || true
check "The speech model downloads and passes its checksum" "grep -q 'downloaded ggml-tiny-q5_1.bin' '$out/auto-lyrics.txt'"
check "SONARA finishes making lyrics from the song" "grep -q 'finished Spoken Story: ok=true' '$out/auto-lyrics.txt'"
heard=$(grep -o 'line \[.*' "$out/auto-lyrics-hear.txt" | tr 'A-Z' 'a-z' || true)
hits=0; for w in fox lazy dog shells shore music morning walk evening sky; do echo "$heard" | grep -q "$w" && hits=$((hits+1)); done
note "words heard out of 10 checked: $hits"
check "The lyrics SONARA heard match the spoken words (at least half of 10 key words)" "[ $hits -ge 5 ]"
check "Now Playing shows the heard lyrics with their source" "grep -q 'Heard by SONARA' '$out/ui.xml'"

# 2) Plain lyrics with no times: SONARA times them to the song
play_song "Spoken Lines" ; shot 47-plain-lyrics
dump
check "Plain lyrics offer Auto-sync and Tap along" "grep -q 'Auto-sync' '$out/ui.xml' && grep -q 'Tap along' '$out/ui.xml'"
ui_tap_exact "Auto-sync" ; sleep 2 ; shot 48-sync-dialog
ui_tap_exact "Start" ; sleep 10
wait_auto "Spoken Lines" 600 || note "auto-sync did not finish in time"
sleep 3 ; shot 49-synced-lyrics ; dump
cp "$out/auto-lyrics.txt" "$out/auto-lyrics-sync.txt" 2>/dev/null || true
check "SONARA times the plain lyrics to the song" "grep -q 'finished Spoken Lines: ok=true' '$out/auto-lyrics.txt'"
python3 - "$out/auto-lyrics-sync.txt" > "$out/sync-times.txt" <<'PY2' || true
import re, sys
want = {"Every river": 3.0, "Bright stars": 10.0, "Hold on": 17.0, "Tomorrow brings": 24.0}
got = {}
for line in open(sys.argv[1], errors="replace"):
    m = re.search(r"line \[(\d+):(\d+\.\d+)\] (.*)", line)
    if m:
        for k in want:
            if m.group(3).strip().startswith(k) and k not in got:
                got[k] = int(m.group(1)) * 60 + float(m.group(2))
ok = 0
for k, t in want.items():
    g = got.get(k); good = g is not None and abs(g - t) <= 1.5; ok += good
    print(f"{k}: expected {t:.1f} s, got {'none' if g is None else f'{g:.2f} s'} {'ok' if good else 'off'}")
print(f"OK {ok}")
PY2
cat "$out/sync-times.txt" >> "$log"
check "Auto-sync puts every line within 1.5 seconds of when it's sung" "grep -q '^OK 4' '$out/sync-times.txt'"
check "Now Playing shows the synced lyrics as timed by SONARA" "grep -q 'Timed by SONARA' '$out/ui.xml'"

# 3) Tap-along editor: retime the heard lyrics by hand and save them
play_song "Spoken Story" keep
ui_tap_desc_exact "Lyrics options" ; sleep 2 ; shot 50-lyrics-menu
ui_tap_exact "Edit lyrics" ; sleep 3 ; shot 51-lyrics-editor
dump
check "The lyrics editor opens with the words" "grep -q 'Timing' '$out/ui.xml' && grep -q 'Spoken Story' '$out/ui.xml' && grep -qi 'dog' '$out/ui.xml'"
ui_tap_exact "Timing" ; sleep 2
dump; if grep -q 'Play this song' "$out/ui.xml"; then ui_tap_exact "Play this song"; sleep 2; fi
ui_tap_exact "Clear all times" ; sleep 1
for _ in 1 2 3; do ui_tap_exact "Time this line" ; sleep 2; done
shot 52-tapping-along ; dump
check "Tapping along stamps the lines" "[ \$(grep -o '[0-9][0-9]:[0-9][0-9]\.[0-9][0-9]' '$out/ui.xml' | wc -l) -ge 3 ]"
ui_tap_exact "Save" ; sleep 3 ; shot 53-lyrics-saved
dump
check "Saved lyrics show as added by you" "grep -q 'Added by you' '$out/ui.xml'"
adb logcat -d > "$out/logcat-lyrics.txt"
check "No crash during the lyrics checks" "! grep -q 'FATAL EXCEPTION' '$out/logcat-lyrics.txt'"
adb shell input keyevent KEYCODE_BACK ; sleep 1

adb shell cmd statusbar expand-notifications; sleep 2; shot 07-notification
adb shell cmd statusbar collapse

ui_tap "Search" ; sleep 2 ; shot 08-search

# Glass look (Dec 15): on by default, and Settings can switch back to the solid look
ui_tap_exact "Settings" ; sleep 3 ; shot 60-settings-glass
ui_scroll_tap "Glass look" ; sleep 3 ; shot 61-glass-off
dump
check "Glass look switches off to the solid bar" "! grep -q 'glass_bars' '$out/ui.xml' && grep -q 'text=\"Home\"' '$out/ui.xml'"
ui_tap "Glass look" ; sleep 3
ui_tap_exact "Home" ; sleep 3 ; shot 62-glass-home
dump
check "Glass look switches back on" "grep -q 'glass_bars' '$out/ui.xml'"
ui_tap_exact "Library" ; sleep 3 ; shot 63-glass-library

adb logcat -d > "$out/logcat.txt"
check "No crash in the log" "! grep -q 'FATAL EXCEPTION' '$out/logcat.txt' '$out/logcat-before-lyrics.txt'"
grep -A20 'FATAL EXCEPTION' "$out/logcat.txt" >> "$log" || true
check "App still running at the end" "adb shell pidof $pkg >/dev/null"

{
  echo "### Emulator smoke test (Android 14): $pass passed, $fail failed"
  grep -E '^(PASS|FAIL)' "$log" | sed 's/^/- /'
} > "$out/summary.md"
cat "$out/summary.md"
exit 0
