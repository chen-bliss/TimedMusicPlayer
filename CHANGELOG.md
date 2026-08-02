# Changelog

## [2.3.0] - 2026-08-02

### Added
- Bilingual UI language selector (`auto` / Chinese / English), persisted as `uiLanguage` in `config.json`

### Fixed
- Use CJK-capable UI fonts for Swing defaults and AWT tray menus to avoid tofu/square Chinese text
- Center the main window after sizing and use a larger default layout to avoid clipping
- Reworked playback controls into multi-row scrollable controls so all buttons fit at the default size

## [2.2.0] - 2026-08-02

### Added
- After setting a schedule, prompt to enable **force stay awake** (prevent auto sleep/hibernate)
- Screen/display may still turn off normally while stay-awake is active
- Exit confirmation when a schedule is still active
- On exit (or cancel schedule / uncheck), restore previous power policy
  - Windows: `SetThreadExecutionState` + restore `powercfg` standby/hibernate timeouts
  - macOS: `caffeinate -i`
  - Linux: `systemd-inhibit --what=sleep`
- Persist `preventSleep` in `config.json` and restore on autostart

## [2.1.0] - 2026-08-02

### Added
- Cross-platform login autostart (Windows Startup folder, macOS LaunchAgent, Linux XDG autostart)
- Missed daily schedule catch-up within 120 minutes after reboot
- Branded multi-resolution app icons and tray / menu-bar icons
- Tray stays resident when the window is closed; richer tray menu
- `--autostart` / `--minimized` CLI flags
- macOS `run-mac.command` helper
- Config file resolved next to the JAR for reliable autostart

### Fixed
- Schedule restoration no longer depends on keeping the process alive across reboot (requires autostart enabled)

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
