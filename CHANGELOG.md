# Changelog

## [2.0.0] - 2026-08-02

### Fixed
- Null-safe directory scanning (`listFiles()` can be null)
- Console logging is now EDT-safe
- Schedule cancel restores the Start button even after the daily timer has taken over
- Replaced deprecated `new URL(String)` with `URI.create(...).toURL()`
- Removed unused `StreamAudioPlayer` dead code and unused imports
- HTTP stream playback no longer depends on rewindable InputStreams
- Pause/resume recreates the segment timer from remaining seconds

### Added
- Volume slider and `--volume` CLI flag
- Pause / resume (PCM), skip to next
- Status bar and per-segment countdown
- Fade-out on stop
- Weekdays-only schedule and `--weekdays`
- System tray minimize while schedule remains active
- Persist schedule time, volume, fade-out, and weekdays flag in `config.json`
- Auto-save configuration on exit
- Folder rescan button and duplicate-folder guard
- `--play` to start playback immediately from CLI
- `build.sh`, bilingual README, MIT `LICENSE`

## [1.0.0] - Initial

- Local and stream playback, daily schedule, CLI, config file
