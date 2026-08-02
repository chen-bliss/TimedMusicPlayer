# Timed Music Player

A Java Swing timed music player for local folders and streams, with daily scheduling, **login autostart after reboot**, and a **resident system tray / menu bar icon**. Runs on Windows, macOS, and Linux.

[中文说明](README.md)

## Features

- Local audio: MP3, WAV, AIFF/AIF, AU, MIDI
- Stream URL playback with per-source duration
- Daily schedule, optional weekdays-only mode
- **Autostart on login** so schedules survive shutdown/reboot; missed alarms within 2 hours are caught up
- **Force stay awake**: optional after scheduling — blocks auto sleep/hibernate while allowing the display to turn off; restores power policy on exit
- **Tray / menu bar residency**: closing the window hides to tray (Windows notification area, macOS menu bar)
- Shuffle, skip, pause/resume (PCM), volume, fade-out, countdown
- Bilingual UI language selector (auto / Chinese / English) plus improved Chinese fonts, window centering, and control layout
- Config save/load and CLI flags

## Requirements

- JRE 11+
- Windows / macOS / Linux (graphical desktop recommended for tray)
- Bundled libs in `lib/`: JLayer, jaudiotagger, org.json

## Quick start

```bash
chmod +x build.sh
./build.sh
java -jar dist/TimedMusicPlayer.jar
```

Helpers in `dist/`: `run.sh`, `run.bat`, `run-mac.command`.

### macOS notes

1. Install a JRE 11+ (Temurin / Zulu, etc.)
2. Unzip the release and double-click `run-mac.command`, or run `java -jar TimedMusicPlayer.jar`
3. If Gatekeeper blocks the app, allow it under System Settings → Privacy & Security
4. The tray icon appears in the **menu bar** (top of the screen)
5. Autostart writes `~/Library/LaunchAgents/com.timedmusicplayer.app.plist`

## Autostart & missed schedule catch-up

| Platform | Mechanism |
|----------|-----------|
| Windows | Startup folder `TimedMusicPlayer.bat` |
| macOS | LaunchAgent `com.timedmusicplayer.app` |
| Linux | `~/.config/autostart/TimedMusicPlayer.desktop` |

Build the jar first (`./build.sh`), then enable **Autostart** in the UI and set a schedule time.

If the machine was off at the scheduled time and boots within **120 minutes** afterward (and weekday rules pass), playback starts once as a catch-up.

## CLI

| Option | Description |
|--------|-------------|
| `-f, --folder <path>` | Add music folder |
| `-s, --stream <url,duration>` | Add stream |
| `-t, --time <HH:mm>` | Daily schedule |
| `-d, --duration <seconds>` | Local total duration |
| `-v, --volume <0-100>` | Volume |
| `--shuffle` / `--weekdays` / `--play` | As named |
| `--autostart` | Login mode: tray + catch-up |
| `--minimized` | Start hidden in tray |
| `-h, --help` | Help |

## Force stay awake

| Platform | Behavior |
|----------|----------|
| Windows | Prevent sleep via execution state; temporarily set standby/hibernate to never; **monitor timeout unchanged**; restore on exit |
| macOS | `caffeinate -i` (idle sleep only; display may sleep) |
| Linux | `systemd-inhibit --what=sleep` (suspend blocked; screen blank allowed) |

Exiting the app, canceling the schedule, or unchecking the option restores the previous policy. Exit while a schedule is active shows a confirmation dialog.

## Changelog

### v2.3.0

- Added persisted bilingual UI language selection
- Fixed Chinese tray tofu/squares, initial window centering/clipping, and cramped playback controls

### v2.2.0

- Optional force stay awake after scheduling (display may still turn off)
- Exit confirmation for active schedules; restore power policy on quit

### v2.1.0

- Cross-platform login autostart
- Missed-schedule catch-up after reboot
- Branded window/tray icons and tray residency
- macOS launcher script and docs

### v2.0.0

- Audit cleanup; volume, pause, skip, fade-out, weekdays schedule

### v1.0

- Initial release

## License

[MIT License](LICENSE)
