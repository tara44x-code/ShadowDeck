import com.winlator.deck.FramePainter;
import java.awt.*;
import java.awt.geom.*;
import java.awt.image.BufferedImage;
import java.io.*;
import javax.imageio.ImageIO;

/** Films the three frame effects side by side as raw RGB: java -cp /tmp/sk FramePreview 60 out.rgb */
public class FramePreview {
    public static void main(String[] args) throws Exception {
        int count = Integer.parseInt(args[0]), w = 440, h = 660, margin = 40;
        float dp = 2.5f;
        BufferedImage[] covers = new BufferedImage[3];
        Color[][] tint = {{new Color(20, 40, 60), new Color(90, 60, 40)}, {new Color(70, 20, 30), new Color(20, 20, 50)}, {new Color(40, 60, 90), new Color(130, 120, 110)}};
        FramePainter[] painters = new FramePainter[3];
        for (int k = 0; k < 3; k++) painters[k] = new FramePainter(k + 1, w / 2, h / 2, 15 * dp / 2, margin / 2, dp / 2);
        BufferedImage sheet = new BufferedImage(1620, 780, BufferedImage.TYPE_3BYTE_BGR);
        DataOutputStream out = new DataOutputStream(new BufferedOutputStream(new FileOutputStream(args[1]), 1 << 20));
        long spent = 0;
        for (int f = 0; f < count; f++) {
            Graphics2D g = sheet.createGraphics();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g.setColor(new Color(7, 10, 8));
            g.fillRect(0, 0, 1620, 780);
            for (int k = 0; k < 3; k++) {
                int x = 50 + k * 540, y = 60;
                g.setPaint(new GradientPaint(x, y, tint[k][0], x + w, y + h, tint[k][1]));
                g.fill(new RoundRectangle2D.Float(x, y, w, h, 75, 75));
                g.setColor(new Color(new int[]{0x4cff5e, 0xffa53a, 0xcfeaff}[k]));
                g.setStroke(new BasicStroke(2 * dp));
                g.draw(new RoundRectangle2D.Float(x, y, w, h, 75, 75));
                long start = System.nanoTime();
                int[] pixels = painters[k].paint(f, count);
                spent += System.nanoTime() - start;
                BufferedImage image = new BufferedImage(painters[k].width, painters[k].height, BufferedImage.TYPE_INT_ARGB);
                image.setRGB(0, 0, image.getWidth(), image.getHeight(), pixels, 0, image.getWidth());
                g.drawImage(image, x - margin, y - margin, w + margin * 2, h + margin * 2, null);
            }
            byte[] raw = ((java.awt.image.DataBufferByte)sheet.getRaster().getDataBuffer()).getData();
            out.write(raw);
        }
        out.close();
        System.out.println(spent / 1000000 / count / 3f + " ms per picture");
    }
}
