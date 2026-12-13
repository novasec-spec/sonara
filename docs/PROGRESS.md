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

## Later milestones
- Equalizer, bass boost, virtualizer, presets (android.media.audiofx on the player's audio session)
- Lyrics: embedded and `.lrc` files, then LRCLIB; clearly say when none exist
- Widgets, SONARA Wrapped, crossfade, tag editing, balance
- Online discovery and downloads only through legitimate, authorised APIs

## Known gaps
- Not yet tested on a physical phone.
- Build 5 (2026-12-13): 10 of 10 emulator smoke checks pass: install, launch, library scan, playback via the media session, notification, Next and Pause keys, Now Playing and queue open, no crash.
- The development sandbox cannot reach Google's Maven, so every build runs on GitHub Actions.
