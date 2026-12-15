# SONARA

*Your music. Your world. Your sound.*

SONARA is an Android music player for the songs saved on your phone. It is built offline first: no account and no tracking. Nothing leaves the device unless you turn something online on yourself: Discover (off by default) sends your searches and the stream or download requests to the service you are browsing, and online lyrics lookups send only a song's title, artist, album and length to LRCLIB and lyrics.ovh. Auto lyrics run entirely on the phone; the speech model is downloaded once from Hugging Face, only when you ask for it.

## Get the app

Every push to `main` builds a signed APK and publishes it to the **latest** pre-release of this repository. Download `sonara-<version>-build<N>.apk` from there and install it. Emulator screenshots from the automated smoke test are attached to the same release.

## What works today (milestones 1 to 5)

- **Library**: scans the phone's audio through Android's MediaStore (MP3, FLAC, WAV, AAC, M4A, OGG, OPUS and anything else Android can decode), with songs, albums, artists (featured artists split out), folders and genres. Sort by title, artist, album, length or date added. Rescans by itself when files change, skips short clips (adjustable), can hide folders, finds duplicates and albums without covers.
- **Player** (Media3 / ExoPlayer): queue with play next, add to queue, remove, drag to reorder and clear; shuffle that keeps "play next" honest and avoids the same artist twice in a row; repeat off / all / one; speed 0.5x to 2x; skip silence; sleep timer with presets, custom time, "end of song" and a fade-out; resumes the last queue and position.
- **System integration**: background playback in a media foreground service, lock-screen and notification controls, Bluetooth and wired headset buttons, audio focus (pauses for calls and other apps), pauses when headphones are unplugged and a Quick Settings tile.
- **Now Playing**: big artwork with colours taken from the cover, optional blurred background (Android 12+), swipe left/right to change track, swipe down to close, seek bar, favourite, queue, sleep timer, speed, add to playlist and song info.
- **Playlists**: create, rename, describe, delete, add songs, remove, reorder, import and export M3U. Smart lists: Favorites, Recently played, Most played, Recently added, Never played.
- **Search**: across songs, albums, artists, playlists and folders, with filters, recent searches and voice search.
- **Home**: greeting, quick actions, continue listening, recently played, a daily mix built from your own library, most played, recently added, favourites, albums, artists, genres and playlists.
- **Stats**: listening time, plays, streaks, a daily chart and top songs, artists, albums and genres for 7 days, 30 days, this year or all time.
- **Equalizer** (milestone 2): five-band curve mapped onto the phone's own equalizer, 12 presets (Flat, Bass boost, Treble boost, Vocal, Rock, Pop, Jazz, Classical, Hip-hop, Electronic, Acoustic, Night), saved custom curves, bass boost, surround (virtualizer) and loudness. Controls the phone doesn't support are marked "Not on this phone". Open it from Now Playing or Settings.
- **Lyrics** (milestone 2): synced lyrics scroll with the song and you can tap a line to jump there; plain lyrics scroll freely. Read from, in order: lyrics you added, an `.lrc` or `.txt` file next to the song, lyrics stored inside the file (MP3 USLT/SYLT/TXXX, FLAC, Ogg and Opus comments, M4A), then LRCLIB if you allow it (off by default, or search once from the lyrics panel). When nothing is found SONARA says so instead of showing anything made up.
- **Auto lyrics and timing** (lyrics upgrade): for songs with no lyrics anywhere, SONARA can listen to the song and write the words down, on the phone, with OpenAI's Whisper speech model through [whisper.cpp](https://github.com/ggml-org/whisper.cpp) (MIT). Pick Tiny (32 MB), Base (60 MB) or Small (190 MB) and the song's language or Detect automatically; the model downloads once, its SHA-256 is checked, and you can remove it in Settings. Before listening SONARA cuts the bass to focus on the voice, then drops silence, noise tags and repeated junk lines. Heard lyrics are marked "may have mistakes". It can also time plain lyrics you already have: it listens, matches the heard words to your lines and gives each line a time. Or time them yourself in the lyrics editor: play the song and press "Time this line" as each line starts, with nudges of 0.2 s and undo. You can also write or paste lyrics, edit any lyrics, and remove ones SONARA or the internet added. lyrics.ovh is a second free lookup when LRCLIB has nothing.
- **Home screen widgets** (milestones 2 and 5): seven of them. A 4x1 player bar, a 2x2 album art square, a 4x3 large artwork player with elapsed time and a progress line, a 2x1 compact player, a 2x1 buttons-only minimal player, a 4x2 recently played list (tap a song to play it) and a 1x1 favourites shortcut. They follow the player as it changes. Play resumes the last queue even when the app is closed. Settings > Widgets shows live previews and an Add button for each.
- **Crossfade and balance** (milestone 3): crossfade from 2 to 12 seconds with an equal-power curve, kept off between songs of the same album played in order unless you turn that off; left-right balance and mono audio. Settings > Playback.
- **Tag editing** (milestone 3): change title, artist, album, album artist, genre, year and track number on one song or several at once, written into the file itself (MP3, FLAC, Ogg, Opus, M4A, WAV and more) after Android asks your permission. Each file is edited as a copy first and only copied back when the edit worked. Long-press a song and pick "Edit tags".
- **SONARA Wrapped** (milestone 3): your year in story cards, built on the phone from SONARA's own play history: minutes, top songs, artists, albums and genres, your biggest month and busiest day, longest streak and the time of day you listen most. Share it as a picture. Open it from Stats.
- **Discover** (milestone 4, off until you turn it on in the Discover tab or Settings > Online): three legitimate, free sources, used through their public APIs.
  - *Stream*: trending tracks this week by genre, and search, from [Audius](https://audius.co). Tracks that an artist has gated or made unstreamable are left out instead of shown as playable. Where the artist allows downloads, a download button saves the file.
  - *Free downloads*: the most downloaded netlabel albums on the [Internet Archive](https://archive.org), Creative Commons licensed only, with the licence shown on every album and track. Play an album or download a track or the whole album.
  - *Radio*: live stations from [Radio Browser](https://www.radio-browser.info): most played, near you (your phone's region), by tag and by name. HLS and plain streams both play; live streams show LIVE instead of a seek bar.
  - Downloads go through Android's download manager into `Music/SONARA` and then show up in your library like any other song. Now Playing always says where a stream comes from and links to its page. Nothing is ever pulled from a source that hasn't offered it, and DRM is never touched.
- **Automation** (milestone 5, Settings > Automation, or from the sleep timer):
  - *Wake up to music*: start playing at a set time on the days you pick, or once. Play where you left off, shuffle everything, your favourites or a playlist, with an optional gentle start that rises to full volume over 30 seconds. Uses Android's alarm clock, so it fires on time and the phone shows it as your next alarm. Survives restarts and time zone changes. Android 12 and later asks you once to allow SONARA to set alarms.
  - *Stop playback*: sleep timer, stop after this song, or stop after the queue ends.
  - *Headphones and Bluetooth*: pause when they disconnect (on by default) and, if you want, start playing when they connect. Playing on connect works while SONARA is open or its notification is showing.
  - *Shortcuts*: long-press the app icon for Shuffle all, Favorites, Resume and Search, or put any of the first three on the home screen as its own button.
- **Album editing** (milestone 5): the pencil on an album page edits the album name, album artist, artist, genre and year of every song in it at once, and sets or removes the cover picture inside the files (MP3, FLAC, Ogg, Opus, M4A, WAV, AIFF, DSF). Albums without a cover in Settings > Library open straight into this editor.
- **Personalisation**: system / light / dark / AMOLED themes, 8 accent colours, artwork colours, compact lists, reduced motion.
- **Glass look** (Dec 15, on by default, Settings > Appearance > Glass look): a floating frosted-glass tab bar and mini player that blur the list scrolling underneath (real blur on Android 12 and newer, a soft tint on older phones), glass icon bubbles in Settings, stat tiles, empty screens and Now Playing, glass cards on Home and Stats, and a glass app icon. Switching it off brings back the previous solid look.

## Planned next

More online sources where a legitimate API exists, and whatever John picks next. See [docs/PROGRESS.md](docs/PROGRESS.md).

## Tech

Kotlin, Jetpack Compose (Material 3), Media3 (ExoPlayer + MediaSessionService), Room, DataStore. Minimum Android 7.0 (API 24), target Android 15 (API 35). Icons are [Ionicons](https://ionic.io/ionicons) (MIT) converted to vector drawables by `tools/ionicons_to_vector.py`. Auto lyrics use [whisper.cpp](https://github.com/ggml-org/whisper.cpp) v1.8.2 (MIT), fetched and checksum-checked by `scripts/get-whisper.sh` at build time and compiled with the NDK for all four Android CPU types. Tag writing uses [jaudiotagger](https://bitbucket.org/ijabz/jaudiotagger) (LGPL 2.1, used unmodified as a library).

## Building

CI does everything (`.github/workflows/android.yml`): unit tests, release APK, publish, then an Android 14 emulator smoke test that installs the APK, adds generated test tones, plays them through the UI and checks the media session, notification and media keys.

Locally: `./gradlew testReleaseUnitTest assembleRelease` with the Android SDK installed.

### Signing

Release builds are signed with the SONARA release key when these repository secrets exist:

- `SONARA_KEYSTORE_B64`: the release keystore, base64 encoded
- `SONARA_KEYSTORE_PASSWORD`: its password (alias `sonara`)

Without them, CI signs with the development key in `app/dev-signing/` so builds still install over each other. Switching from a dev-signed build to a release-signed build needs one uninstall, because Android only updates apps signed with the same key.
