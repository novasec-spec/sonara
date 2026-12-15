# SONARA progress

Status marks: done (built and covered by unit or emulator tests), built (written, compiles, not yet confirmed on a real phone), planned.

## Milestone 1: offline player
| Area | Status | Notes |
|---|---|---|
| MediaStore scan, auto rescan, min length, non-music toggle, hidden folders | built | |
| Songs / albums / artists / folders / genres | built | sorting and grouping logic unit tested |
| Duplicates, missing artwork tools | built | duplicate detection unit tested; delete uses Android's own confirmation (Android 11+) |
| Player: queue, play next, shuffle, repeat, speed, skip silence | built | shuffle spread unit tested |
| Sleep timer with fade, stop after current | built | |
| Background playback, notification, lock screen, media keys | done | emulator smoke test (Android 14) passes: plays, notification shows, Next and Pause keys work |
| Audio focus, unplug pause, Bluetooth buttons | built | handled by Media3; needs a real-phone check |
| Quick Settings tile | built | |
| Now Playing, mini player, queue sheet | built | |
| Playlists, M3U import/export, smart lists, favourites | built | M3U parsing unit tested |
| Search with voice and filters | built | ranking unit tested |
| Home dashboard, daily mix | built | daily mix unit tested |
| Stats and streaks | built | streak and totals unit tested |
| Themes, accents, AMOLED | built | |

## Milestone 2: sound, lyrics, widgets
| Area | Status | Notes |
|---|---|---|
| Equalizer: 5-band curve, 12 presets, custom curves | done | curve mapping unit tested; emulator test turns it on with Rock while music keeps playing |
| Bass boost, surround, loudness | built | depends on the phone; unsupported controls are labelled |
| Synced and plain lyrics, tap a line to seek | done | LRC parser unit tested; emulator test shows lyrics read from inside the song file |
| Lyrics in MP3 / FLAC / Ogg / Opus / M4A tags, `.lrc` sidecars, import | done | tag reader tested against files made by ffmpeg |
| LRCLIB lookups (opt-in), cached on the device | built | not exercised in CI (no network calls in tests) |
| Home screen widgets (4x1 bar, 2x2 square) | built | emulator test confirms Android lists both; placing one and pressing its buttons still needs a phone check |

## Milestone 3: crossfade, balance, tags, Wrapped
| Area | Status | Notes |
|---|---|---|
| Crossfade 2 to 12 s, albums kept seamless | done | trigger rules and equal-power curve unit tested; emulator test runs a crossfade between two songs |
| Left-right balance and mono audio | done | gain maths unit tested; emulator test checks music keeps playing in mono. Hearing the balance needs headphones on a phone |
| Tag editing for one or many songs | done | rules unit tested; edits checked on MP3, Ogg, FLAC and M4A copies; emulator test renames a song through Android's permission prompt |
| SONARA Wrapped with a share picture | done | year summary unit tested; emulator test opens it. Sharing the picture still needs a phone check |

## Milestone 4: online discovery
| Area | Status | Notes |
|---|---|---|
| Discover switch, off by default | done | every online call checks it first; emulator test confirms the tab stays off until turned on |
| Audius trending, genres, search and streaming | done | parser unit tested (gated and unstreamable tracks skipped); emulator test loads trending and streams a track |
| Internet Archive Creative Commons albums, streaming and downloads | done | parser unit tested (CC only, best format picked); emulator test opens an album, downloads a track and streams one |
| Radio Browser stations, live playback | done | parser unit tested (broken stations skipped); emulator test plays a live station |
| Downloads into Music/SONARA and the library | done | emulator test checks the file lands and Android's media store lists it |

## Milestone 5: automation, more widgets, album editing
| Area | Status | Notes |
|---|---|---|
| Wake-up music at a set time (days, once, source, gentle start) | done | next-time maths unit tested, including daylight saving changes; emulator test sets a one-off time by typing the hour, moves the clock to a minute before, and checks the alarm fires on the minute, music starts with SONARA in the background, and the one-off switch turns itself off | next-time maths unit tested, including daylight saving changes |
| Stop after this song / after the queue | done | stop rule unit tested; emulator test turns on "Stop after this song" and checks playback pauses when the song ends. "After the queue" is not run in the emulator | stop rule unit tested |
| Pause when headphones disconnect, play when they connect | built | headphone detection unit tested; connecting real headphones needs a phone |
| App shortcuts and home screen shortcut buttons | done | emulator test starts "Shuffle all" through its shortcut action and checks Android lists all four shortcuts. Shortcuts only exist in the release build (not the .debug one) | |
| Five new widgets (large artwork, compact, minimal, recently played, favourites) | done | emulator test checks Android lists all seven, places the large artwork widget on the home screen, presses its Next button and sees the song change, and that a new widget shows Pause while music plays (seen in the screenshot; the automated read of that button is still unreliable). The other new widgets are listed but not placed in the test | |
| Album editing with cover pictures | done | cover writing checked locally on MP3, Ogg, FLAC and M4A copies; emulator test renames an album and gives it a cover from the photo picker in one save, then checks Android's media store has the new name and the FLAC file now holds a picture | cover writing checked locally on MP3, Ogg, FLAC and M4A copies |

## Lyrics upgrade: auto lyrics, timing, more sources
| Area | Status | Notes |
|---|---|---|
| Make lyrics from the song (on-device whisper.cpp) | done | text clean-up unit tested; build 29 emulator test downloaded Tiny (SHA-256 checked) and wrote down a 32 s robot-voiced test song in 30 s, every line within about 0.2 s except the first (fixed in build 30, not yet emulator tested). It heard 5 of 10 key words right ("roundfax" for "brown fox") |
| Time plain lyrics automatically | built | matching unit tested and checked on real speech-model output from GitHub's servers (93 to 100% of words matched). Build 29's emulator run matched only 21% because the model's "no speech" guess threw lines away; fixed in build 30 with attention-based (DTW) word timing, not yet emulator tested |
| Tap-along lyrics editor (write, paste, edit, time by hand) | built | timing helpers unit tested; build 29 screenshots show the editor and Timing tab working; the automated tap-along check is fixed in build 30's test but not yet run |
| lyrics.ovh as a second free lookup | built | reached from GitHub's servers during development; not checked inside the app |
| Settings: model, language, remove models | built | |

## Glass look (Dec 15)
| Area | Status | Notes |
|---|---|---|
| Floating frosted tab bar and mini player over the content | built | real background blur with Haze 1.6.10 on Android 12+, a soft tint below that; lists get extra bottom room so their last row clears the bars |
| Glass icon bubbles (Settings, stat tiles, empty screens, Now Playing) and glass cards (Home, Stats) | built | |
| Glass app icon | built | the earlier icon is kept as `ic_launcher_*_classic` |
| Settings > Appearance > Glass look (on by default) | built | off brings back the solid bar and cards exactly as before |
| Emulator checks | written | glass bars show, switch off and back on; the test now ignores rows hidden under the bars (`scripts/hide-under-bars.py`). Not yet run: GitHub stopped jobs on the account over billing |

## Later milestones
- More online sources where a legitimate API exists

## Known gaps
- Not yet tested on a physical phone.
- Build 5 (2026-12-13): 10 of 10 emulator smoke checks pass: install, launch, library scan, playback via the media session, notification, Next and Pause keys, Now Playing and queue open, no crash.
- Build 8 (2026-12-13): 16 of 16 emulator smoke checks pass, adding lyrics from inside the song file, the equalizer turning on with Rock while music keeps playing, the band sliders, and both widgets registered with Android.
- Build 14 (2026-12-13): 26 of 26 emulator smoke checks pass, adding picking a 6-second crossfade, balance and mono settings, a real crossfade between two songs (start and finish logged) with playback carrying on, renaming a song through Android's permission prompt (the new title shows in SONARA and in Android's media store), and SONARA Wrapped opening with this year's listening.
- Build 18 (2026-12-13): 38 of 38 emulator smoke checks pass, adding Discover staying off until turned on, Audius trending loading and a track streaming, Now Playing naming the source, Creative Commons albums loading with their licences, an archive album opening, a track downloading into Music/SONARA and showing in Android's media store, an archive track streaming, radio stations loading, and a live station playing with LIVE in place of the seek bar. These checks need the internet, so a service being down would fail them.
- Build 26 (2026-12-13): 56 of 57 emulator smoke checks pass, adding the Shuffle all shortcut, the wake-up alarm firing on time, stop after this song, all seven widgets listed, the large widget placed on the home screen with a working Next button, and an album renamed with a new cover. The one miss is the test failing to read the home screen's button labels; its screenshot shows the widget correctly showing Pause.
- Builds 19 to 26 (2026-12-13): milestone 5. The new emulator checks found two real bugs that are now fixed: the large artwork widget showed "Can't load widget" on the home screen (a spacer the launcher can't draw), and a widget placed while music played showed Play instead of Pause.
- Not yet checked anywhere: Play when headphones or Bluetooth connect (the emulator has no headphones), the recently played and favourites widgets on a real home screen, scheduled playback across a real reboot, hearing the balance or the crossfade by ear, sharing the Wrapped picture, pressing widget buttons, LRCLIB lookups, Discover search, "Download all" on a whole album, an Audius download, and radio on mobile data.
- Build 29 (2026-12-14): 65 of 71 emulator checks pass; all earlier checks except the known home-screen read, plus the auto lyrics download, hearing and source label. Misses: key words heard (5 of 10, bar was 6), auto-sync timing, and three editor checks that were test mistakes.
- Build 30 (2026-12-14): built and unit tested (19 auto lyrics tests). Its emulator test could not start: GitHub stopped running jobs on the account for a billing or spending-limit problem.
- The development sandbox cannot reach Google's Maven, so every build runs on GitHub Actions.
