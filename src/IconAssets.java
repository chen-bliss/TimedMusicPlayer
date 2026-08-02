import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.Image;
import java.awt.RenderingHints;
import java.awt.geom.Ellipse2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import javax.imageio.ImageIO;

/**
 * Loads branded icons from classpath resources, with a painted fallback.
 */
public final class IconAssets {
    private IconAssets() {
    }

    public static List<Image> getAppIcons() {
        List<Image> icons = new ArrayList<>();
        for (int size : new int[]{16, 32, 48, 64, 128, 256}) {
            BufferedImage img = load("/icons/app-" + size + ".png");
            if (img != null) {
                icons.add(img);
            }
        }
        if (icons.isEmpty()) {
            icons.add(paintAppIcon(64));
            icons.add(paintAppIcon(128));
        }
        return icons;
    }

    public static Image getTrayIconImage() {
        String os = System.getProperty("os.name", "").toLowerCase();
        boolean preferMono = os.contains("mac") || os.contains("darwin");
        int size = preferMono ? 32 : 24;
        BufferedImage img;
        if (preferMono) {
            img = load("/icons/tray-" + size + ".png");
            if (img == null) {
                img = load("/icons/tray-32.png");
            }
        } else {
            img = load("/icons/tray-color-" + size + ".png");
            if (img == null) {
                img = load("/icons/tray-color-32.png");
            }
            if (img == null) {
                img = load("/icons/app-32.png");
            }
        }
        if (img == null) {
            return preferMono ? paintTrayMono(32) : paintAppIcon(32);
        }
        return img;
    }

    public static BufferedImage load(String classpath) {
        try (InputStream in = IconAssets.class.getResourceAsStream(classpath)) {
            if (in == null) {
                return null;
            }
            return ImageIO.read(in);
        } catch (Exception e) {
            return null;
        }
    }

    /** Fallback: teal-to-navy rounded tile with note + clock. */
    public static BufferedImage paintAppIcon(int size) {
        BufferedImage img = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        float arc = size * 0.22f;
        for (int y = 0; y < size; y++) {
            float t = y / (float) (size - 1);
            int r = (int) (42 + (16 - 42) * t);
            int gr = (int) (157 + (43 - 157) * t);
            int b = (int) (143 + (75 - 143) * t);
            g.setColor(new Color(r, gr, b));
            g.drawLine(0, y, size, y);
        }
        // clip to rounded rect via clearing corners roughly
        g.setClip(new RoundRectangle2D.Float(0, 0, size, size, arc, arc));
        // redraw gradient inside clip
        for (int y = 0; y < size; y++) {
            float t = y / (float) (size - 1);
            int r = (int) (42 + (16 - 42) * t);
            int gr = (int) (157 + (43 - 157) * t);
            int b = (int) (143 + (75 - 143) * t);
            g.setColor(new Color(r, gr, b));
            g.drawLine(0, y, size, y);
        }
        g.setColor(Color.WHITE);
        int noteX = size / 3;
        int noteY = size / 3;
        int head = Math.max(4, size / 6);
        g.fillOval(noteX - head / 4, noteY + head, head, head * 3 / 4);
        g.fillRoundRect(noteX + head - Math.max(2, size / 16), noteY, Math.max(2, size / 12), head + head / 2, 2, 2);
        int cx = size * 2 / 3;
        int cy = size * 2 / 3;
        int cr = size / 5;
        g.setColor(new Color(42, 157, 143));
        g.fill(new Ellipse2D.Float(cx - cr, cy - cr, cr * 2f, cr * 2f));
        g.setColor(Color.WHITE);
        g.fill(new Ellipse2D.Float(cx - cr + 2, cy - cr + 2, cr * 2f - 4, cr * 2f - 4));
        g.setColor(new Color(27, 58, 75));
        g.drawLine(cx, cy, cx, cy - cr / 2);
        g.drawLine(cx, cy, cx + cr / 2, cy);
        g.dispose();
        return img;
    }

    public static BufferedImage paintTrayMono(int size) {
        BufferedImage img = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setColor(Color.WHITE);
        int head = Math.max(3, size / 4);
        int x = size / 4;
        int y = size / 5;
        g.fillOval(x, y + head, head, head * 3 / 4);
        g.fillRect(x + head - 1, y, Math.max(2, size / 10), head + head / 2);
        int cx = size * 2 / 3;
        int cy = size * 2 / 3;
        int cr = Math.max(3, size / 5);
        g.drawOval(cx - cr, cy - cr, cr * 2, cr * 2);
        g.drawLine(cx, cy, cx, cy - cr / 2);
        g.drawLine(cx, cy, cx + cr / 3, cy);
        g.dispose();
        return img;
    }
}
