import java.awt.Font;
import java.awt.GraphicsEnvironment;
import java.awt.Toolkit;
import java.util.Enumeration;
import javax.swing.UIManager;
import javax.swing.plaf.FontUIResource;

/**
 * Picks a CJK-capable UI font so AWT tray menus and Swing controls render correctly.
 */
public final class UiFonts {
    private static Font uiFont;
    private static Font monoFont;

    private UiFonts() {
    }

    public static synchronized Font ui() {
        if (uiFont == null) {
            uiFont = findUiFont(13);
        }
        return uiFont;
    }

    public static synchronized Font ui(float size) {
        return ui().deriveFont(size);
    }

    public static synchronized Font mono() {
        if (monoFont == null) {
            monoFont = findMonoFont(12);
        }
        return monoFont;
    }

    public static void applySwingDefaults() {
        Font font = ui();
        FontUIResource res = new FontUIResource(font);
        Enumeration<Object> keys = UIManager.getDefaults().keys();
        while (keys.hasMoreElements()) {
            Object key = keys.nextElement();
            Object value = UIManager.get(key);
            if (value instanceof FontUIResource) {
                UIManager.put(key, res);
            }
        }
    }

    private static Font findUiFont(int size) {
        String sample = "显示窗口中文English";
        // Prefer the Windows desktop UI font (fixes AWT tray menu tofu squares)
        try {
            Object desktopFont = Toolkit.getDefaultToolkit().getDesktopProperty("win.defaultGUI.font");
            if (desktopFont instanceof Font) {
                Font derived = ((Font) desktopFont).deriveFont(Font.PLAIN, (float) size);
                if (derived.canDisplayUpTo(sample) == -1) {
                    return derived;
                }
            }
        } catch (Exception ignored) {
        }
        String[] candidates = {
                "Microsoft YaHei UI",
                "Microsoft YaHei",
                "PingFang SC",
                "Hiragino Sans GB",
                "Noto Sans CJK SC",
                "Noto Sans SC",
                "Source Han Sans SC",
                "WenQuanYi Micro Hei",
                "WenQuanYi Zen Hei",
                "SimHei",
                "SimSun",
                "Dialog"
        };
        return firstDisplaying(candidates, size, sample);
    }

    private static Font findMonoFont(int size) {
        String[] candidates = {
                "Sarasa Mono SC",
                "Noto Sans Mono CJK SC",
                "Microsoft YaHei UI",
                "Consolas",
                "Menlo",
                "Monospaced"
        };
        return firstDisplaying(candidates, size, "显示ABC123");
    }

    private static Font firstDisplaying(String[] candidates, int size, String sample) {
        String[] available = GraphicsEnvironment.getLocalGraphicsEnvironment().getAvailableFontFamilyNames();
        for (String name : candidates) {
            if (!"Dialog".equals(name) && !"Monospaced".equals(name) && !containsIgnoreCase(available, name)) {
                continue;
            }
            Font font = new Font(name, Font.PLAIN, size);
            if (font.canDisplayUpTo(sample) == -1) {
                return font;
            }
        }
        return new Font(Font.DIALOG, Font.PLAIN, size);
    }

    private static boolean containsIgnoreCase(String[] names, String target) {
        for (String n : names) {
            if (n.equalsIgnoreCase(target)) {
                return true;
            }
        }
        return false;
    }
}
