# Timed Music Player

A Java Swing timed music player for local folders and audio streams. Schedule daily playback, shuffle tracks, control volume, and launch multiple instances from the command line.

[中文说明](README.md)

## Features

- Local audio: MP3, WAV, AIFF/AIF, AU, MIDI
- Stream URL playback with per-source duration
- Daily schedule, optional weekdays-only mode
- Shuffle, skip, pause/resume (PCM / Clip backend)
- Volume slider (Java Sound Clip backend)
- Fade-out on stop
- Now-playing status and segment countdown
- System tray: hide the window while a schedule keeps running
- Config save/load (including schedule and volume)
- CLI flags for scripting and automation

## Requirements

- JRE 11+
- Windows / Linux / macOS
- Bundled libraries in `lib/`:
  - JLayer (`jl1.0.1.jar`) for MP3
  - jaudiotagger for track length
  - org.json for configuration

## Quick start

### Build from source

```bash
chmod +x build.sh
./build.sh
java -jar dist/TimedMusicPlayer.jar
```

Use `run.sh` (Linux/macOS) or `run.bat` (Windows) from the `dist/` folder after building.

### GUI

1. **Local music**: add folders; delete or rescan as needed.
2. **Streams**: enter a URL and duration in seconds (`0` means default 60s).
3. **Playback**:
   - Set local total duration, shuffle, volume, fade-out, weekdays-only schedule
   - Play / pause / next / stop
   - Schedule and cancel schedule
   - Save settings (also auto-saved on exit)

### Command line

```bash
java -jar TimedMusicPlayer.jar [options]
```

| Option | Description |
|--------|-------------|
| `-f, --folder <path>` | Add a music folder |
| `-s, --stream <url,duration>` | Add stream URL and duration (seconds) |
| `-t, --time <HH:mm>` | Daily schedule (24-hour) |
| `-d, --duration <seconds>` | Total local music duration |
| `-v, --volume <0-100>` | Volume percent |
| `--shuffle` | Enable shuffle |
| `--weekdays` | Fire schedule on weekdays only |
| `--play` | Start playback immediately |
| `-h, --help` | Show help |

Example:

```bash
java -jar TimedMusicPlayer.jar -f "/home/user/Music" -t "08:30" -d 3600 -v 70 --shuffle --weekdays
```

## Configuration

`config.json` next to the working directory stores:

- Music folders and stream list
- Shuffle, duration, volume, fade-out, weekdays-only
- Schedule time (restored on next launch)

## Playback logic

1. **Local**: play sequentially or shuffled until the configured total duration; truncate the last track and switch to streams when time is up.
2. **Streams**: play after the local segment; duration `0` uses a 60-second timer.
3. **Schedule**: triggers at the set time; with weekdays-only, weekends are skipped. Stop does not cancel the schedule—use Cancel Schedule. With a system tray, closing the window can hide to tray while the schedule continues.

## Notes

- MP3 uses JLayer; pause and volume are limited compared with PCM formats.
- Streams must be directly reachable audio URLs.
- Very large folders may scan slowly.
- System tray requires a graphical desktop environment.

## Changelog

### v2.0.0

- Code audit cleanup: remove unused `StreamAudioPlayer`, fix null `listFiles`, EDT-safe logging, schedule cancel button state, deprecated URL usage
- Add volume, pause/resume, skip, countdown/status bar
- Add fade-out, weekdays-only schedule, system tray, persisted schedule/volume
- Add `build.sh` and bilingual READMEs
- CLI: `--volume`, `--weekdays`, `--play`

### v1.0

- Initial release: local/stream playback, scheduling, CLI, config file

## License

[MIT License](LICENSE)
