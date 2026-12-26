package com.winlator.deck;

import java.awt.*;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;
import java.io.File;
import javax.imageio.ImageIO;

/** One picture of the background: java -cp /tmp/sk com.winlator.deck.WavePreview 800 1280 12 out.png */
public class WavePreview {
    public static void main(String[] args) throws Exception {
        int width = Integer.parseInt(args[0]), height = Integer.parseInt(args[1]);
        float seconds = Float.parseFloat(args[2]), scale = 0.4f;
        BufferedImage out = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = out.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g.setPaint(new GradientPaint(0, 0, new Color(0x080420), width * .2f, height * .6f, new Color(0x030210)));
        g.fillRect(0, 0, width, height);
        int wide = (int)(Math.max(width, height * 0.6f) * WavePainter.WIDE * scale), screen = (int)(height * scale), tall = (int)(screen * WavePainter.TALL);
        for (int i = 0; i < WavePainter.WAVES.length; i++) {
            BufferedImage wave = new BufferedImage(wide, tall, BufferedImage.TYPE_INT_ARGB);
            wave.setRGB(0, 0, wide, tall, WavePainter.paint(i, wide, tall, screen), 0, wide);
            float w = wide / scale, h = height * WavePainter.TALL, top = (WavePainter.WAVES[i][0] + WavePainter.lift(i, seconds)) * height - h * WavePainter.CREST;
            for (float left = (WavePainter.slide(i, seconds) - 1) * w; left < width; left += w) {
                AffineTransform at = AffineTransform.getTranslateInstance(left, top);
                at.scale(w / wide, h / tall);
                g.drawImage(wave, at, null);
            }
        }
        ImageIO.write(out, "png", new File(args[3]));
    }
}
