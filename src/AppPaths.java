import java.io.File;
import java.net.URI;
import java.nio.file.Path;
import java.nio.file.Paths;

/**
 * Resolves install directory, Java executable, and jar path for autostart entries.
 */
public final class AppPaths {
    private AppPaths() {
    }

    public static File getAppDirectory() {
        try {
            URI uri = AppPaths.class.getProtectionDomain().getCodeSource().getLocation().toURI();
            File location = new File(uri);
            if (location.isFile()) {
                // Running from JAR
                return location.getParentFile();
            }
            // Running from classes directory (IDE / javac -d out)
            File candidate = location.getParentFile();
            if (candidate != null && new File(candidate, "lib").isDirectory()) {
                return candidate;
            }
            return new File(System.getProperty("user.dir"));
        } catch (Exception e) {
            return new File(System.getProperty("user.dir"));
        }
    }

    public static File getJarFile() {
        try {
            URI uri = AppPaths.class.getProtectionDomain().getCodeSource().getLocation().toURI();
            File location = new File(uri);
            if (location.isFile() && location.getName().toLowerCase().endsWith(".jar")) {
                return location;
            }
        } catch (Exception ignored) {
        }
        File distJar = new File(getAppDirectory(), "TimedMusicPlayer.jar");
        if (distJar.isFile()) {
            return distJar;
        }
        return null;
    }

    public static String getJavaExecutable() {
        String home = System.getProperty("java.home");
        boolean windows = isWindows();
        Path bin = Paths.get(home, "bin", windows ? "javaw.exe" : "java");
        if (bin.toFile().isFile()) {
            return bin.toString();
        }
        Path alt = Paths.get(home, "bin", windows ? "java.exe" : "java");
        if (alt.toFile().isFile()) {
            return alt.toString();
        }
        return windows ? "javaw" : "java";
    }

    public static boolean isWindows() {
        return System.getProperty("os.name", "").toLowerCase().contains("win");
    }

    public static boolean isMac() {
        String os = System.getProperty("os.name", "").toLowerCase();
        return os.contains("mac") || os.contains("darwin");
    }

    public static boolean isLinux() {
        String os = System.getProperty("os.name", "").toLowerCase();
        return os.contains("nux") || os.contains("nix") || os.contains("aix");
    }

    public static String getOsFamily() {
        if (isWindows()) {
            return "Windows";
        }
        if (isMac()) {
            return "macOS";
        }
        if (isLinux()) {
            return "Linux";
        }
        return System.getProperty("os.name", "Unknown");
    }
}
