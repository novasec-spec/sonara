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

## Later milestones
- SONARA Wrapped, crossfade, tag editing, balance
- Online discovery and downloads only through legitimate, authorised APIs

## Known gaps
- Not yet tested on a physical phone.
- Build 5 (2026-12-13): 10 of 10 emulator smoke checks pass: install, launch, library scan, playback via the media session, notification, Next and Pause keys, Now Playing and queue open, no crash.
- Build 8 (2026-12-13): 16 of 16 emulator smoke checks pass, adding lyrics from inside the song file, the equalizer turning on with Rock while music keeps playing, the band sliders, and both widgets registered with Android.
- The development sandbox cannot reach Google's Maven, so every build runs on GitHub Actions.
