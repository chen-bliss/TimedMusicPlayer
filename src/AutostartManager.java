import java.io.BufferedWriter;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Locale;

/**
 * Cross-platform login/startup registration so scheduled playback survives reboot.
 * <ul>
 *   <li>Windows: Startup folder {@code .bat}</li>
 *   <li>macOS: LaunchAgent plist</li>
 *   <li>Linux: XDG {@code ~/.config/autostart/*.desktop}</li>
 * </ul>
 */
public final class AutostartManager {
    public static final String LAUNCH_AGENT_LABEL = "com.timedmusicplayer.app";
    private static final String WINDOWS_BAT = "TimedMusicPlayer.bat";
    private static final String LINUX_DESKTOP = "TimedMusicPlayer.desktop";
    private static final String MAC_PLIST = LAUNCH_AGENT_LABEL + ".plist";

    private AutostartManager() {
    }

    public static boolean isSupported() {
        return AppPaths.isWindows() || AppPaths.isMac() || AppPaths.isLinux();
    }

    public static String describeSupport() {
        if (!isSupported()) {
            return "当前系统暂不支持自动开机启动配置";
        }
        return "开机自启（" + AppPaths.getOsFamily() + "）";
    }

    public static boolean isEnabled() {
        try {
            if (AppPaths.isWindows()) {
                return Files.isRegularFile(windowsBatPath());
            }
            if (AppPaths.isMac()) {
                return Files.isRegularFile(macPlistPath());
            }
            if (AppPaths.isLinux()) {
                return Files.isRegularFile(linuxDesktopPath());
            }
        } catch (Exception ignored) {
        }
        return false;
    }

    public static void setEnabled(boolean enabled) throws IOException {
        if (!isSupported()) {
            throw new IOException("Unsupported OS for autostart: " + AppPaths.getOsFamily());
        }
        File jar = AppPaths.getJarFile();
        if (jar == null || !jar.isFile()) {
            throw new IOException("未找到 TimedMusicPlayer.jar，请先用 build.sh 打包后再启用开机自启");
        }
        if (enabled) {
            enable(jar);
        } else {
            disable();
        }
    }

    private static void enable(File jar) throws IOException {
        File appDir = jar.getParentFile();
        String java = AppPaths.getJavaExecutable();
        if (AppPaths.isWindows()) {
            writeWindowsBat(java, jar, appDir);
        } else if (AppPaths.isMac()) {
            writeMacPlist(java, jar, appDir);
            runQuiet("launchctl", "bootout", "gui/" + userId(), LAUNCH_AGENT_LABEL);
            int code = run("launchctl", "bootstrap", "gui/" + userId(), macPlistPath().toString());
            if (code != 0) {
                // Fallback for older macOS
                runQuiet("launchctl", "unload", macPlistPath().toString());
                run("launchctl", "load", macPlistPath().toString());
            }
        } else if (AppPaths.isLinux()) {
            writeLinuxDesktop(java, jar, appDir);
        }
    }

    private static void disable() throws IOException {
        if (AppPaths.isWindows()) {
            Files.deleteIfExists(windowsBatPath());
        } else if (AppPaths.isMac()) {
            runQuiet("launchctl", "bootout", "gui/" + userId(), LAUNCH_AGENT_LABEL);
            runQuiet("launchctl", "unload", macPlistPath().toString());
            Files.deleteIfExists(macPlistPath());
        } else if (AppPaths.isLinux()) {
            Files.deleteIfExists(linuxDesktopPath());
        }
    }

    private static void writeWindowsBat(String java, File jar, File appDir) throws IOException {
        Path bat = windowsBatPath();
        Files.createDirectories(bat.getParent());
        String content = "@echo off\r\n"
                + "cd /d \"" + appDir.getAbsolutePath() + "\"\r\n"
                + "start \"\" \"" + java + "\" -jar \"" + jar.getAbsolutePath() + "\" --autostart\r\n";
        Files.write(bat, content.getBytes(StandardCharsets.UTF_8));
    }

    private static void writeMacPlist(String java, File jar, File appDir) throws IOException {
        Path plist = macPlistPath();
        Files.createDirectories(plist.getParent());
        String xml = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n"
                + "<!DOCTYPE plist PUBLIC \"-//Apple//DTD PLIST 1.0//EN\" "
                + "\"http://www.apple.com/DTDs/PropertyList-1.0.dtd\">\n"
                + "<plist version=\"1.0\">\n"
                + "<dict>\n"
                + "  <key>Label</key>\n"
                + "  <string>" + LAUNCH_AGENT_LABEL + "</string>\n"
                + "  <key>ProgramArguments</key>\n"
                + "  <array>\n"
                + "    <string>" + escapeXml(java) + "</string>\n"
                + "    <string>-jar</string>\n"
                + "    <string>" + escapeXml(jar.getAbsolutePath()) + "</string>\n"
                + "    <string>--autostart</string>\n"
                + "  </array>\n"
                + "  <key>WorkingDirectory</key>\n"
                + "  <string>" + escapeXml(appDir.getAbsolutePath()) + "</string>\n"
                + "  <key>RunAtLoad</key>\n"
                + "  <true/>\n"
                + "  <key>ProcessType</key>\n"
                + "  <string>Interactive</string>\n"
                + "</dict>\n"
                + "</plist>\n";
        Files.write(plist, xml.getBytes(StandardCharsets.UTF_8));
    }

    private static void writeLinuxDesktop(String java, File jar, File appDir) throws IOException {
        Path desktop = linuxDesktopPath();
        Files.createDirectories(desktop.getParent());
        File icon = extractIconForDesktop(appDir);
        String exec = String.format(Locale.ROOT, "%s -jar %s --autostart",
                shellQuote(java), shellQuote(jar.getAbsolutePath()));
        StringBuilder sb = new StringBuilder();
        sb.append("[Desktop Entry]\n");
        sb.append("Type=Application\n");
        sb.append("Version=1.0\n");
        sb.append("Name=Timed Music Player\n");
        sb.append("Comment=Timed local and stream music player\n");
        sb.append("Exec=").append(exec).append('\n');
        sb.append("Path=").append(appDir.getAbsolutePath()).append('\n');
        sb.append("Terminal=false\n");
        sb.append("Categories=AudioVideo;Audio;Player;\n");
        sb.append("X-GNOME-Autostart-enabled=true\n");
        if (icon != null) {
            sb.append("Icon=").append(icon.getAbsolutePath()).append('\n');
        }
        try (BufferedWriter w = Files.newBufferedWriter(desktop, StandardCharsets.UTF_8)) {
            w.write(sb.toString());
        }
        desktop.toFile().setExecutable(true);
    }

    private static File extractIconForDesktop(File appDir) {
        File iconsDir = new File(appDir, "icons");
        File target = new File(iconsDir, "app-128.png");
        try {
            Files.createDirectories(iconsDir.toPath());
            try (InputStream in = AutostartManager.class.getResourceAsStream("/icons/app-128.png")) {
                if (in != null) {
                    Files.copy(in, target.toPath(), StandardCopyOption.REPLACE_EXISTING);
                    return target;
                }
            }
        } catch (Exception ignored) {
        }
        File bundled = new File(appDir, "src/resources/icons/app-128.png");
        return bundled.isFile() ? bundled : null;
    }

    private static Path windowsBatPath() {
        String appData = System.getenv("APPDATA");
        if (appData == null || appData.isEmpty()) {
            appData = System.getProperty("user.home") + "\\AppData\\Roaming";
        }
        return Path.of(appData, "Microsoft", "Windows", "Start Menu", "Programs", "Startup", WINDOWS_BAT);
    }

    private static Path macPlistPath() {
        return Path.of(System.getProperty("user.home"), "Library", "LaunchAgents", MAC_PLIST);
    }

    private static Path linuxDesktopPath() {
        return Path.of(System.getProperty("user.home"), ".config", "autostart", LINUX_DESKTOP);
    }

    private static String userId() {
        try {
            String uid = new String(Runtime.getRuntime().exec(new String[]{"id", "-u"})
                    .getInputStream().readAllBytes(), StandardCharsets.UTF_8).trim();
            if (!uid.isEmpty()) {
                return uid;
            }
        } catch (Exception ignored) {
        }
        return "501";
    }

    private static int run(String... command) {
        try {
            Process p = new ProcessBuilder(command)
                    .redirectErrorStream(true)
                    .start();
            p.getInputStream().readAllBytes();
            return p.waitFor();
        } catch (Exception e) {
            return -1;
        }
    }

    private static void runQuiet(String... command) {
        run(command);
    }

    private static String escapeXml(String value) {
        return value.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;");
    }

    private static String shellQuote(String value) {
        if (!value.contains(" ") && !value.contains("\"") && !value.contains("'")) {
            return value;
        }
        return "\"" + value.replace("\"", "\\\"") + "\"";
    }
}
