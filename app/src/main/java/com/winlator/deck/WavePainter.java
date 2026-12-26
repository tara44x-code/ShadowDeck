package com.winlator.deck;

/**
 * Paints one wave of the background: a bright crest with a veil of colour below it. It repeats sideways, so two copies
 * next to each other can slide for ever. Plain Java: tools/skins/WavePreview draws it too.
 */
public class WavePainter {
    /** Width of one repeat and height of the picture, as parts of the screen. */
    static final float WIDE = 1.5f, TALL = 0.5f;
    /** Place of the crest from the top of the picture. */
    static final float CREST = 0.34f;
    /** From the farthest to the nearest: middle of the crest on the screen, height of the wave, strength of crest and veil, crest colour. */
    static final float[][] WAVES = {
        {0.075f, 0.070f, 0.34f, 0.20f, 0.30f, 0.26f, 0.95f},
        {0.720f, 0.110f, 0.26f, 0.26f, 0.38f, 0.16f, 0.92f},
        {0.815f, 0.085f, 0.80f, 0.55f, 0.43f, 0.14f, 1.00f},
        {0.935f, 0.050f, 1.00f, 0.80f, 0.50f, 0.11f, 1.00f},
    };

    static float crest(int wave, float u) {
        double turn = u * Math.PI * 2;
        return (float)(Math.sin(turn + wave * 1.9) * 0.72 + Math.sin(turn * 2 + wave * 2.7 + 0.6) * 0.28);
    }

    /** ARGB of the wave; screenHeight in the same pixels as width and height. */
    public static int[] paint(int wave, int width, int height, int screenHeight) {
        float[] look = WAVES[wave];
        int[] pixels = new int[width * height];
        float glow = screenHeight * 0.0065f, soft = screenHeight * 0.040f, veil = height * 0.34f;
        for (int x = 0; x < width; x++) {
            float u = (float)x / width;
            float top = height * CREST - crest(wave, u) * look[1] * screenHeight;
            float slope = (crest(wave, u + 0.002f) - crest(wave, u - 0.002f)) / (0.004f * width) * look[1] * screenHeight;
            float thin = 1 / (float)Math.sqrt(1 + slope * slope);
            // The light sits on some parts of the crest only.
            float shine = 0.35f + 0.65f * (float)Math.pow(0.5 + 0.5 * Math.sin(u * Math.PI * 2 + wave * 2.3 + 1.1), 1.6);
            for (int y = 0; y < height; y++) {
                float d = (y + 0.5f - top) * thin, line, haze, body = 0;
                if (d < 0) {
                    line = (float)Math.exp(d / (glow * 0.35f));
                    haze = (float)Math.exp(d / soft * 1.6f) * 0.30f;
                }
                else {
                    line = (float)Math.exp(-d / glow);
                    haze = (float)Math.exp(-d / soft) * 0.62f;
                    body = Math.min(1, d / glow) * (float)Math.exp(-d / veil * 1.5f);
                }
                float end = Math.min(1, (height - 1 - y) / (height * 0.25f)) * Math.min(1, y / (height * 0.06f));
                float light = (line * 0.85f + haze) * look[2] * shine, cover = Math.min(1, light + body * look[3]) * end;
                if (cover <= 0.002f) continue;
                float share = light / Math.max(0.001f, light + body * look[3]), white = line * line * look[2] * shine * 0.42f;
                // Noise of one step keeps the dark slopes free of bands.
                int h = x * 374761393 + y * 668265263;
                h = (h ^ (h >>> 13)) * 1274126177;
                float dither = ((h >>> 16 & 0xff) / 255f - 0.5f);
                float r = mix(0.115f, look[4] + white, share), g = mix(0.040f, look[5] + white, share), b = mix(0.36f, look[6], share);
                pixels[y * width + x] = level(cover * 255 + dither) << 24 | level(r * 255 + dither) << 16 | level(g * 255 + dither) << 8 | level(b * 255 + dither);
            }
        }
        return pixels;
    }

    private static float mix(float from, float to, float t) {
        return from + (to - from) * t;
    }

    private static int level(float v) {
        return v < 0 ? 0 : v > 255 ? 255 : (int)(v + 0.5f);
    }

    /** Where the wave is after so many seconds: sideways 0..1 of a repeat, and up or down as a part of the screen height. */
    static float slide(int wave, float seconds) {
        float at = seconds * (wave % 2 == 0 ? 1 : -1) / (52 - wave * 8);
        return at - (float)Math.floor(at);
    }

    static float lift(int wave, float seconds) {
        return (float)Math.sin(seconds * (0.35f + 0.07f * wave) + wave * 1.7f) * 0.012f;
    }
}
