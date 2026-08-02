import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Prevents automatic system sleep / suspend while allowing the display to turn off.
 * <ul>
 *   <li>Windows: {@code SetThreadExecutionState(ES_SYSTEM_REQUIRED)} + optional powercfg
 *       standby/hibernate timeout snapshot &amp; restore (monitor timeout untouched)</li>
 *   <li>macOS: {@code caffeinate -i} (idle sleep only, not {@code -d} display)</li>
 *   <li>Linux: {@code systemd-inhibit --what=sleep}</li>
 * </ul>
 */
public final class SystemKeepAwake {
    private static final int ES_CONTINUOUS = 0x80000000;
    private static final int ES_SYSTEM_REQUIRED = 0x00000001;

    private static final AtomicBoolean active = new AtomicBoolean(false);
    private static Process helperProcess;
    private static WindowsPowerSnapshot windowsSnapshot;
    private static volatile String lastError = "";

    private SystemKeepAwake() {
    }

    public static boolean isActive() {
        return active.get();
    }

    public static String getLastError() {
        return lastError;
    }

    public static synchronized boolean enable(String reason) {
        if (active.get()) {
            return true;
        }
        lastError = "";
        try {
            if (AppPaths.isWindows()) {
                enableWindows(reason);
            } else if (AppPaths.isMac()) {
                enableMac(reason);
            } else if (AppPaths.isLinux()) {
                enableLinux(reason);
            } else {
                lastError = "当前系统暂不支持强制不关机: " + AppPaths.getOsFamily();
                return false;
            }
            active.set(true);
            return true;
        } catch (Exception e) {
            lastError = e.getMessage() == null ? e.toString() : e.getMessage();
            disableQuietly();
            return false;
        }
    }

    public static synchronized void disable() {
        if (!active.get() && helperProcess == null && windowsSnapshot == null) {
            // Still clear Windows execution state just in case
            if (AppPaths.isWindows()) {
                clearWindowsExecutionState();
            }
            return;
        }
        try {
            if (AppPaths.isWindows()) {
                disableWindows();
            } else {
                stopHelperProcess();
            }
        } finally {
            active.set(false);
            windowsSnapshot = null;
        }
    }

    public static void disableQuietly() {
        try {
            disable();
        } catch (Exception ignored) {
        }
    }

    private static void enableWindows(String reason) throws Exception {
        windowsSnapshot = WindowsPowerSnapshot.capture();
        windowsSnapshot.applyNeverSleepKeepMonitor();
        if (!setWindowsExecutionState(ES_CONTINUOUS | ES_SYSTEM_REQUIRED)) {
            throw new IllegalStateException("SetThreadExecutionState 调用失败");
        }
    }

    private static void disableWindows() {
        clearWindowsExecutionState();
        if (windowsSnapshot != null) {
            try {
                windowsSnapshot.restore();
            } catch (Exception e) {
                lastError = "恢复电源选项失败: " + e.getMessage();
            }
        }
    }

    private static void clearWindowsExecutionState() {
        setWindowsExecutionState(ES_CONTINUOUS);
    }

    private static boolean setWindowsExecutionState(int flags) {
        // Avoid JNA dependency: call via PowerShell P/Invoke
        String ps = "Add-Type -Namespace Win32 -Name Native -MemberDefinition '"
                + "[DllImport(\"kernel32.dll\")] public static extern uint SetThreadExecutionState(uint esFlags);"
                + "'; "
                + "[Win32.Native]::SetThreadExecutionState(" + (flags & 0xFFFFFFFFL) + ") | Out-Null";
        return runSuccess("powershell.exe", "-NoProfile", "-NonInteractive", "-Command", ps);
    }

    private static void enableMac(String reason) throws Exception {
        // -i: prevent idle sleep; do NOT pass -d so the display may sleep/turn off
        ProcessBuilder pb = new ProcessBuilder(
                "caffeinate", "-i", "-w", String.valueOf(ProcessHandle.current().pid()));
        pb.redirectErrorStream(true);
        helperProcess = pb.start();
        if (!helperProcess.isAlive()) {
            throw new IllegalStateException("无法启动 caffeinate");
        }
    }

    private static void enableLinux(String reason) throws Exception {
        String why = reason == null || reason.isEmpty() ? "Timed Music Player schedule" : reason;
        StringBuilder errors = new StringBuilder();

        // 1) systemd-inhibit: block sleep/suspend only (display blanking allowed)
        if (tryStartHelper(errors,
                "systemd-inhibit",
                "--what=sleep",
                "--who=TimedMusicPlayer",
                "--why=" + why,
                "--mode=block",
                "sleep", "infinity")) {
            return;
        }

        // 2) GNOME session inhibit (suspend only; screen may still blank)
        if (commandExists("gnome-session-inhibit") && tryStartHelper(errors,
                "gnome-session-inhibit",
                "--inhibit", "suspend",
                "--reason", why,
                "sleep", "infinity")) {
            return;
        }

        throw new IllegalStateException(
                "无法启用强制不关机（需要图形桌面会话中的 systemd-inhibit 或 gnome-session-inhibit）。 "
                        + errors.toString().trim());
    }

    private static boolean tryStartHelper(StringBuilder errors, String... command) {
        try {
            ProcessBuilder pb = new ProcessBuilder(command);
            pb.redirectErrorStream(true);
            Process p = pb.start();
            Thread.sleep(200);
            if (p.isAlive()) {
                helperProcess = p;
                return true;
            }
            String err = new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8).trim();
            errors.append('[').append(command[0]).append("] ").append(err).append(' ');
            p.destroyForcibly();
        } catch (Exception e) {
            errors.append('[').append(command[0]).append("] ").append(e.getMessage()).append(' ');
        }
        return false;
    }

    private static boolean commandExists(String name) {
        try {
            Process p = new ProcessBuilder("sh", "-c", "command -v " + name)
                    .redirectErrorStream(true)
                    .start();
            String out = new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8).trim();
            return p.waitFor() == 0 && !out.isEmpty();
        } catch (Exception e) {
            return false;
        }
    }

    private static void stopHelperProcess() {
        if (helperProcess != null) {
            helperProcess.destroy();
            try {
                helperProcess.destroyForcibly();
            } catch (Exception ignored) {
            }
            helperProcess = null;
        }
    }

    private static boolean runSuccess(String... command) {
        try {
            Process p = new ProcessBuilder(command).redirectErrorStream(true).start();
            p.getInputStream().readAllBytes();
            return p.waitFor() == 0;
        } catch (Exception e) {
            lastError = e.getMessage();
            return false;
        }
    }

    /**
     * Snapshot of AC/DC sleep-related timeouts. Monitor timeouts are never modified.
     */
    private static final class WindowsPowerSnapshot {
        private Integer standbyAc;
        private Integer standbyDc;
        private Integer hibernateAc;
        private Integer hibernateDc;

        static WindowsPowerSnapshot capture() {
            WindowsPowerSnapshot snap = new WindowsPowerSnapshot();
            snap.standbyAc = queryMinutes("SCHEME_CURRENT", "SUB_SLEEP", "STANDBYIDLE", true);
            snap.standbyDc = queryMinutes("SCHEME_CURRENT", "SUB_SLEEP", "STANDBYIDLE", false);
            snap.hibernateAc = queryMinutes("SCHEME_CURRENT", "SUB_SLEEP", "HIBERNATEIDLE", true);
            snap.hibernateDc = queryMinutes("SCHEME_CURRENT", "SUB_SLEEP", "HIBERNATEIDLE", false);
            return snap;
        }

        void applyNeverSleepKeepMonitor() {
            // 0 = never for sleep/hibernate; do not touch monitor-timeout-*
            runPowercfgChange("-standby-timeout-ac", "0");
            runPowercfgChange("-standby-timeout-dc", "0");
            runPowercfgChange("-hibernate-timeout-ac", "0");
            runPowercfgChange("-hibernate-timeout-dc", "0");
        }

        void restore() {
            if (standbyAc != null) {
                runPowercfgChange("-standby-timeout-ac", String.valueOf(standbyAc));
            }
            if (standbyDc != null) {
                runPowercfgChange("-standby-timeout-dc", String.valueOf(standbyDc));
            }
            if (hibernateAc != null) {
                runPowercfgChange("-hibernate-timeout-ac", String.valueOf(hibernateAc));
            }
            if (hibernateDc != null) {
                runPowercfgChange("-hibernate-timeout-dc", String.valueOf(hibernateDc));
            }
        }

        private static void runPowercfgChange(String key, String minutes) {
            runSuccess("powercfg", "/change", key, minutes);
        }

        private static Integer queryMinutes(String scheme, String sub, String setting, boolean ac) {
            try {
                Process p = new ProcessBuilder("powercfg", "/query", scheme, sub, setting)
                        .redirectErrorStream(true)
                        .start();
                Charset cs = Charset.defaultCharset();
                StringBuilder out = new StringBuilder();
                try (BufferedReader br = new BufferedReader(new InputStreamReader(p.getInputStream(), cs))) {
                    String line;
                    while ((line = br.readLine()) != null) {
                        out.append(line).append('\n');
                    }
                }
                p.waitFor();
                return parseSettingIndexMinutes(out.toString(), ac);
            } catch (Exception e) {
                return null;
            }
        }

        private static Integer parseSettingIndexMinutes(String text, boolean ac) {
            // Matches both English and localized labels; values are hex seconds in older Windows,
            // or sometimes listed as "0x00000000". powercfg /change uses minutes.
            String marker = ac ? "AC" : "DC";
            Pattern hex = Pattern.compile(
                    "(?i)" + marker + "[^\\n]*Setting Index\\s*:\\s*0x([0-9a-fA-F]+)");
            Matcher m = hex.matcher(text);
            List<Integer> found = new ArrayList<>();
            while (m.find()) {
                try {
                    long seconds = Long.parseLong(m.group(1), 16);
                    found.add((int) Math.max(0, seconds / 60));
                } catch (Exception ignored) {
                }
            }
            if (!found.isEmpty()) {
                return found.get(found.size() - 1);
            }
            // Fallback: decimal minutes lines
            Pattern dec = Pattern.compile("(?i)" + marker + "[^\\n]*:\\s*(\\d+)");
            Matcher m2 = dec.matcher(text);
            while (m2.find()) {
                try {
                    return Integer.parseInt(m2.group(1));
                } catch (Exception ignored) {
                }
            }
            return null;
        }
    }
}
