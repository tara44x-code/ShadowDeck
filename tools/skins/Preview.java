import com.winlator.deck.SkinPainter;
import java.awt.*;
import java.awt.geom.*;
import java.awt.image.BufferedImage;
import java.io.File;
import javax.imageio.ImageIO;

/** Draws a sheet of all button styles: javac -d /tmp/sk app/src/main/java/com/winlator/deck/SkinPainter.java tools/skins/Preview.java && java -cp /tmp/sk Preview out.png */
public class Preview {
    static Graphics2D g;
    static void put(int skin, int shape, int cx, int cy, int w, int h, boolean pressed, int seed, String text) {
        SkinPainter p = new SkinPainter(skin, shape, w, h, pressed, seed);
        BufferedImage image = new BufferedImage(p.width, p.height, BufferedImage.TYPE_INT_ARGB);
        image.setRGB(0, 0, p.width, p.height, p.paint(), 0, p.width);
        g.drawImage(image, cx - p.width / 2, cy - p.height / 2, null);
        if (text == null) return;
        g.setFont(new Font("SansSerif", Font.BOLD, 40));
        FontMetrics m = g.getFontMetrics();
        g.setColor(Color.WHITE);
        g.drawString(text, cx - m.stringWidth(text) / 2, cy + (m.getAscent() - m.getDescent()) / 2);
    }
    public static void main(String[] args) throws Exception {
        int s = 24;
        BufferedImage sheet = new BufferedImage(1900, 1800, BufferedImage.TYPE_INT_RGB);
        g = sheet.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setPaint(new GradientPaint(0, 0, new Color(40, 46, 60), 1900, 1800, new Color(92, 84, 70)));
        g.fillRect(0, 0, 1900, 1800);
        long start = System.nanoTime();
        for (int k = 1; k <= 4; k++) {
            int y = 225 + (k - 1) * 450;
            put(k, SkinPainter.D_PAD, 215, y, s * 14, s * 14, false, 1, null);
            put(k, SkinPainter.STICK, 580, y, s * 12, s * 12, false, 2, null);
            put(k, SkinPainter.THUMB, 580, y, s * 7, s * 7, false, 3, null);
            put(k, SkinPainter.CIRCLE, 850, y - 100, s * 6, s * 6, false, 1, "A");
            put(k, SkinPainter.CIRCLE, 850, y + 100, s * 6, s * 6, true, 2, "B");
            put(k, SkinPainter.PLATE, 1090, y - 120, s * 8, s * 4, false, 1, "L1");
            put(k, SkinPainter.PLATE, 1090, y + 10, s * 8, s * 4, true, 2, "R1");
            put(k, SkinPainter.PLATE, 1090, y + 130, s * 5, s * 5, false, 3, "E");
            put(k, SkinPainter.PLATE, 1560, y - 130, s * 20, s * 4, false, 1, "1   2   3   4   5");
            put(k, SkinPainter.PAD, 1400, y + 60, s * 9, s * 9, false, 1, null);
            put(k, SkinPainter.CIRCLE, 1700, y + 60, s * 6, s * 6, false, 3, "X");
        }
        System.out.println((System.nanoTime() - start) / 1000000 + " ms");
        ImageIO.write(sheet, "png", new File(args[0]));
    }
}
