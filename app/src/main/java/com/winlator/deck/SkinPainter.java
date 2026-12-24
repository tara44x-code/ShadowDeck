package com.winlator.deck;

/**
 * Paints the fire, ice and plasma buttons pixel by pixel from distance fields, so every size stays sharp and no
 * artwork has to be shipped. Plain Java on purpose: the same code draws the previews on a computer.
 */
public class SkinPainter {
    public static final int CLASSIC = 0, FIRE = 1, ICE = 2, FIRE_ICE = 3, SHADOW = 4;
    public static final int CIRCLE = 0, PLATE = 1, D_PAD = 2, STICK = 3, THUMB = 4, PAD = 5;

    public final int width, height, pad;
    private final int skin, shape, seed;
    private final boolean pressed;
    private final float halfWidth, halfHeight, unit;
    private final float[] color = new float[3];
    /** Position in the endless loop, 0..1. */
    private float phase;

    public SkinPainter(int skin, int shape, int elementWidth, int elementHeight, boolean pressed, int seed) {
        this.skin = skin;
        this.shape = shape;
        this.pressed = pressed;
        this.seed = seed;
        halfWidth = elementWidth * 0.5f;
        halfHeight = elementHeight * 0.5f;
        float reference = Math.min(halfWidth, halfHeight);
        // Big controls get proportionally thinner edges.
        unit = Math.max(1.2f, shape == D_PAD ? reference * 0.035f : shape == STICK || shape == PAD ? reference * 0.045f : reference * 0.075f);
        pad = (int)Math.ceil(unit * 9);
        width = elementWidth + pad * 2;
        height = elementHeight + pad * 2;
    }

    /** Distance to the edge in units of the line width, negative inside. */
    private float distance(float x, float y) {
        float ax = Math.abs(x), ay = Math.abs(y), d;
        switch (shape) {
            case PLATE:
            case PAD: {
                float cut = Math.min(halfWidth, halfHeight) * (shape == PAD ? 0.26f : 0.56f);
                d = Math.max(Math.max(ax - halfWidth, ay - halfHeight), (ax + ay - (halfWidth + halfHeight - cut)) * 0.7071f);
                break;
            }
            case D_PAD: {
                // One arm, folded onto all four directions; its inner end is a point.
                float along = Math.max(ax, ay), across = Math.min(ax, ay), s = halfWidth / 7f;
                d = Math.max(Math.max(across - s * 2, along - s * 7), (across + along - s * 8.1f) * 0.7071f);
                d = Math.max(d, (across - along + s * 1.15f) * 0.7071f);
                break;
            }
            default:
                d = (float)Math.sqrt(x * x + y * y) - Math.min(halfWidth, halfHeight);
        }
        return d / unit;
    }

    private float hash(int x, int y) {
        int h = x * 374761393 + y * 668265263 + seed * 1274126177;
        h = (h ^ (h >>> 13)) * 1274126177;
        return ((h ^ (h >>> 16)) & 0xffff) / 65535f;
    }

    private float noise(float x, float y) {
        int ix = (int)Math.floor(x), iy = (int)Math.floor(y);
        float fx = x - ix, fy = y - iy;
        fx = fx * fx * (3 - 2 * fx);
        fy = fy * fy * (3 - 2 * fy);
        float a = hash(ix, iy), b = hash(ix + 1, iy), c = hash(ix, iy + 1), e = hash(ix + 1, iy + 1);
        return a + (b - a) * fx + (c - a) * fy + (a - b - c + e) * fx * fy;
    }

    private float fbm(float x, float y) {
        return noise(x, y) * 0.53f + noise(x * 2.1f + 7, y * 2.1f + 3) * 0.29f + noise(x * 4.3f + 1, y * 4.3f + 9) * 0.18f;
    }

    /** Noise that repeats every period cells of y, so scrolling through one period makes an endless loop. */
    private float loop(float x, float y, int period) {
        int ix = (int)Math.floor(x), iy = (int)Math.floor(y);
        float fx = x - ix, fy = y - iy;
        fx = fx * fx * (3 - 2 * fx);
        fy = fy * fy * (3 - 2 * fy);
        int top = Math.floorMod(iy, period), low = Math.floorMod(iy + 1, period);
        float a = hash(ix, top), b = hash(ix + 1, top), c = hash(ix, low), e = hash(ix + 1, low);
        return a + (b - a) * fx + (c - a) * fy + (a - b - c + e) * fx * fy;
    }

    private float fbmLoop(float x, float y, int period) {
        return loop(x, y, period) * 0.53f + loop(x * 2 + 7, y * 2, period * 2) * 0.29f + loop(x * 4 + 1, y * 4, period * 4) * 0.18f;
    }

    /** Distance to the nearest crystal border, with the crystal's own random value and centre in shade. */
    private float crystal(float x, float y, float[] shade) {
        int ix = (int)Math.floor(x), iy = (int)Math.floor(y);
        float first = 9, second = 9;
        for (int j = iy - 1; j <= iy + 1; j++) for (int i = ix - 1; i <= ix + 1; i++) {
            float dx = i + hash(i, j + 91) - x, dy = j + hash(i + 57, j) - y, d = dx * dx + dy * dy;
            if (d < first) {
                second = first;
                first = d;
                shade[0] = hash(i + 13, j + 29);
                shade[1] = i + hash(i, j + 91);
                shade[2] = j + hash(i + 57, j);
            }
            else if (d < second) second = d;
        }
        return (float)(Math.sqrt(second) - Math.sqrt(first));
    }

    private static float clamp(float v) {
        return v < 0 ? 0 : v > 1 ? 1 : v;
    }

    private static float step(float from, float to, float v) {
        float t = clamp((v - from) / (to - from));
        return t * t * (3 - 2 * t);
    }

    private static final float[][] FLAME = {{0.30f, 0.01f, 0f}, {0.85f, 0.10f, 0f}, {1f, 0.42f, 0.02f}, {1f, 0.76f, 0.18f}, {1f, 0.97f, 0.78f}};
    private static final float[][] FROST = {{0f, 0.10f, 0.42f}, {0.02f, 0.36f, 0.95f}, {0.16f, 0.70f, 1f}, {0.62f, 0.92f, 1f}, {0.97f, 1f, 1f}};
    private static final float[][] TOXIC = {{0f, 0.16f, 0.05f}, {0.02f, 0.50f, 0.12f}, {0.20f, 0.95f, 0.30f}, {0.62f, 1f, 0.62f}, {0.95f, 1f, 0.94f}};

    /** Heat 0..1 to colour; warm mixes from ice to fire. */
    private void ramp(float heat, float warm, float[] out) {
        float at = clamp(heat) * 4;
        int i = Math.min(3, (int)at);
        float t = at - i;
        for (int c = 0; c < 3; c++) {
            float hot = FLAME[i][c] + (FLAME[i + 1][c] - FLAME[i][c]) * t;
            float cold = FROST[i][c] + (FROST[i + 1][c] - FROST[i][c]) * t;
            float green = TOXIC[i][c] + (TOXIC[i + 1][c] - TOXIC[i][c]) * t;
            out[c] = skin == SHADOW ? green : cold + (hot - cold) * warm;
        }
    }

    /** Flames stand on everything that faces up, sway as they climb and break into tips; embers cling to the rest. */
    private float flame(float x, float y, float d) {
        float px = x / unit, py = y / unit, best = 0;
        float bend = fbmLoop(px * 0.16f + 3, py * 0.22f + phase * 2, 2) - 0.5f, ripple = fbmLoop(px * 0.5f, py * 0.42f + phase * 4, 4) - 0.5f;
        float foot = px + bend * 5.5f + ripple * 2.2f, tongue = loop(foot * 0.36f, 0.7f + phase * 3, 3), small = loop(foot * 0.95f, 0.1f + phase * 5, 5);
        float reach = 1.7f + 9.4f * tongue * tongue + 2.6f * small * small;
        if (d > -0.8f) for (float t = 0; t < reach; t += 0.3f) {
            float rise = t / reach;
            float under = distance(x + (bend * 5f + ripple * 2.4f) * rise * unit, y + t * unit);
            float f = clamp(0.55f - under - rise * 0.35f) * (1 - rise);
            if (f > best) best = f;
        }
        float rough = fbmLoop(px * 0.55f + 9, py * 0.30f + phase * 3, 3);
        float body = best > 0 ? clamp(best * 1.45f - (0.62f - rough) * (1.1f - best) * 1.1f) : 0;
        float cling = clamp(1 - Math.abs(d + 0.2f) / (0.55f + 2.1f * rough * rough)) * (0.35f + 0.60f * rough);
        return Math.max(body, cling);
    }

    /**
     * Snow lies on top, crystals break out of the edge and icicles hang below.
     * light[0] is the brightness of what was hit.
     */
    private float frost(float x, float y, float d, float[] light) {
        float px = x / unit, py = y / unit, cover = 0;
        float down = distance(x, y + unit * 0.5f) - distance(x, y - unit * 0.5f);
        float grain = fbm(px * 0.9f, py * 0.9f);
        light[0] = 0.5f;

        float thickness = 0.45f + 0.55f * grain + 1.9f * clamp(-down) * noise(px * 0.34f + 4, 2.2f);
        float snow = clamp((thickness - Math.abs(d - 0.25f * clamp(-down))) * 1.3f);
        if (snow > 0) {
            cover = snow * (0.50f + 0.45f * grain);
            light[0] = 0.62f + 0.42f * grain + 0.20f * clamp(-down);
        }

        float gap = crystal(px * 0.40f + 3, py * 0.40f, cell3);
        float size = distance((cell3[1] - 3) / 0.40f * unit, cell3[2] / 0.40f * unit) < 1.15f ? cell3[0] * cell3[0] * 4f : 0;
        if (d > -1.1f && d < size - 0.35f) {
            float shard = clamp((size - d) * 1.2f) * step(0f, 0.10f, gap);
            float facet = 0.42f + 0.38f * hash((int)(cell3[0] * 9973), 3) + 0.22f * step(0.16f, 0.04f, gap);
            if (shard * 0.86f > cover) {
                cover = shard * 0.86f;
                light[0] = facet;
            }
        }

        if (d > -0.9f) {
            float cell = 1.9f;
            int column = (int)Math.floor(px / cell);
            for (int i = column - 1; i <= column + 1; i++) {
                float centre = (i + 0.2f + 0.6f * hash(i, 5)) * cell, length = 0.8f + 7f * hash(i, 8) * hash(i, 9);
                float root = distance(centre * unit, y);
                // Only where the edge above really faces down.
                if (root > length || root < -0.9f || root - distance(centre * unit, y - unit) < 0.55f) continue;
                float half = (0.45f + 0.10f * length) * (float)Math.pow(1 - Math.max(0, root) / length, 0.8), off = (px - centre) / Math.max(0.05f, half);
                float solid = clamp((half - Math.abs(px - centre)) * unit * 0.8f + 0.3f);
                if (solid * 0.94f > cover) {
                    cover = solid * 0.94f;
                    light[0] = 0.98f - 0.52f * Math.abs(off + 0.35f) - 0.10f * root / length;
                }
            }
        }
        return cover;
    }

    private final float[] cell3 = new float[3];

    /** The finished button for people who prefer it still. */
    public int[] paint() {
        return paint(true);
    }

    /** Everything that does not move. */
    public int[] paintBase() {
        return paint(false);
    }

    /** How warm the spot is: fire and ice share one button along its diagonal. */
    private float warmth(float x, float y) {
        return skin == FIRE ? 1 : skin == ICE ? 0 : step(-0.42f, 0.42f, (x / halfWidth + y / halfHeight * 0.55f) * 0.62f + (fbm(x / unit * 0.2f, y / unit * 0.2f) - 0.5f) * 0.7f);
    }

    public static int frameSize(int size) {
        return (size + 1) / 2;
    }

    /** The moving part alone at half the size: flames of either kind, sparks, plasma. The last frame leads into the first. */
    public int[] paintFrame(int index, int count) {
        int w = frameSize(width), h = frameSize(height);
        int[] pixels = new int[w * h];
        float[] pixel = new float[4], sparks = new float[SPARKS * 4];
        phase = (float)index / count;
        float glow = 0.13f + 0.07f * (float)Math.sin(phase * Math.PI * 2);
        for (int i = 0; i < SPARKS; i++) placeSpark(i, sparks);
        for (int row = 0; row < h; row++) for (int col = 0; col < w; col++) {
            float x = col * 2 + 1 - width * 0.5f, y = row * 2 + 1 - height * 0.5f, d = distance(x, y);
            if (d < -4 || d > 14) continue;
            float overflow = Math.max(Math.abs(x) - halfWidth, Math.abs(y) - halfHeight), fade = clamp((pad - overflow) / (unit * 1.6f));
            float warm = skin == SHADOW ? 0 : warmth(x, y);
            pixel[0] = pixel[1] = pixel[2] = pixel[3] = 0;
            ramp(0.42f, warm, color);
            add(pixel, color, glow * (float)Math.exp(-Math.abs(d) * 0.5f));
            if (skin == SHADOW) plasma(pixel, x / unit, y / unit, d);
            else {
                float heat = flame(x, y, d);
                // Cold fire stays lower and thinner, so that the ice below keeps showing.
                float cover = step(0.04f, 0.42f, heat) * (0.70f + 0.30f * warm) * fade;
                ramp((skin == FIRE ? 0.14f : 0.18f) + heat * (0.62f + 0.12f * warm), warm, color);
                over(pixel, color, cover);
            }
            for (int i = 0; i < SPARKS; i++) {
                float dx = (x - sparks[i * 4]) / unit, dy = (y - sparks[i * 4 + 1]) / unit, size = sparks[i * 4 + 2], near = dx * dx + dy * dy;
                if (near > size * size * 9) continue;
                float bright = sparks[i * 4 + 3] * (float)Math.exp(-near / (size * size) * 1.4f) * fade;
                ramp(0.95f, warm, color);
                over(pixel, color, bright);
            }
            pixels[row * w + col] = pack(pixel);
        }
        return pixels;
    }

    private static final int SPARKS = 7;

    /** x, y, size and brightness of one spark that leaves the upper edge once per loop. */
    private void placeSpark(int i, float[] out) {
        float life = (phase + hash(i, 201)) % 1f;
        float x = (hash(i, 202) - 0.5f) * 1.7f * halfWidth, y = -halfHeight - unit;
        while (y < halfHeight && distance(x, y) > 0) y += unit * 0.5f;
        out[i * 4] = x + (float)Math.sin((life + hash(i, 203)) * Math.PI * 2) * unit * 1.1f;
        out[i * 4 + 1] = y - life * unit * (6 + 4 * hash(i, 204));
        out[i * 4 + 2] = 0.38f + 0.26f * hash(i, 205);
        out[i * 4 + 3] = clamp(life * 8) * (1 - life) * 0.95f;
    }

    /** Thin arcs running along the edge. */
    private void plasma(float[] pixel, float px, float py, float d) {
        float field = fbmLoop(px * 0.33f, py * 0.33f + phase * 2, 2), wave = Math.abs(d - 0.4f + (field - 0.5f) * 8.5f);
        float arc = clamp(1 - wave * 1.7f) * step(4.6f, 1.2f, Math.abs(d)) * step(0.36f, 0.62f, loop(px * 0.21f + 40, py * 0.21f + phase * 3, 3));
        ramp(0.55f + arc * 0.45f, 0, color);
        over(pixel, color, arc);
    }

    private static int pack(float[] pixel) {
        float alpha = clamp(pixel[3]), scale = alpha > 0 ? 255 / alpha : 0;
        return (int)(alpha * 255 + 0.5f) << 24 | level(pixel[0] * scale) << 16 | level(pixel[1] * scale) << 8 | level(pixel[2] * scale);
    }

    private int[] paint(boolean moving) {
        int[] pixels = new int[width * height];
        float[] shade = new float[1], ring = new float[3], pixel = new float[4];
        float centreX = width * 0.5f, centreY = height * 0.5f;
        for (int row = 0; row < height; row++) for (int col = 0; col < width; col++) {
            float x = col + 0.5f - centreX, y = row + 0.5f - centreY;
            float d = distance(x, y), px = x / unit, py = y / unit;
            float warm = warmth(x, y);
            pixel[0] = pixel[1] = pixel[2] = pixel[3] = 0;

            // Glass body, a little lighter at the top.
            float inside = clamp(0.5f - d * unit);
            if (inside > 0) {
                float light = clamp(0.5f - y / (halfHeight * 2));
                float base = 0.022f + 0.05f * light * light;
                float grain = ((shape == THUMB || shape == PAD) ? (((int)Math.floor((px + py) * 1.1f) + (int)Math.floor((px - py) * 1.1f)) & 1) * 0.022f : 0) + 0.02f * noise(px * 1.3f, py * 1.3f);
                float halo = (float)Math.exp(d * 0.42f);
                ramp(0.42f, warm, color);
                float glow = halo * 0.30f;
                float a = inside * (shape == STICK ? 0.52f : 0.80f);
                if (pressed) {
                    float core = 0.36f + 0.30f * fbm(px * 0.28f, py * 0.28f) + halo * 0.35f;
                    ramp(core, warm, color);
                    glow = 0.92f;
                    a = inside * 0.93f;
                }
                pixel[0] = (base + grain + color[0] * glow) * a;
                pixel[1] = (base * 1.05f + grain + color[1] * glow) * a;
                pixel[2] = (base * 1.25f + grain + color[2] * glow) * a;
                pixel[3] = a;
            }

            // Soft light around the edge.
            float spill = (float)Math.exp(-Math.max(0, d) * 0.62f) * (pressed ? 0.85f : 0.55f);
            if (d > 0 && spill > 0.004f) {
                ramp(0.40f, warm, color);
                float fade = clamp((pad - Math.max(Math.abs(x) - halfWidth, Math.abs(y) - halfHeight)) / (unit * 2));
                add(pixel, color, spill * fade * (1 - pixel[3]));
            }

            // Two bevelled rings: a strong one on the edge and a fine one inside it.
            float outer = clamp((0.95f - Math.abs(d + 0.55f)) * unit * 0.9f), inner = clamp((0.34f - Math.abs(d + 2.75f)) * unit + 0.35f);
            float shine = 0.52f + 0.30f * clamp(0.5f - (x / halfWidth + y / halfHeight) * 0.5f) + 0.26f * (1 - Math.abs(d + 0.55f));
            ramp(shine + (pressed ? 0.18f : 0), warm, ring);
            float line = Math.max(outer, inner * 0.62f);
            over(pixel, ring, line);

            // The element itself, growing out of the edge.
            if (d > -4 && d < 9) {
                if (moving && warm > 0.01f && skin != ICE && skin != SHADOW) {
                    float heat = flame(x, y, d) * step(0f, 0.55f, warm);
                    float cover = step(0.04f, 0.42f, heat);
                    ramp(0.14f + heat * 0.74f, 1, color);
                    over(pixel, color, cover);
                }
                if (warm < 0.99f && skin != FIRE && skin != SHADOW) {
                    float ice = frost(x, y, d, shade) * step(0f, 0.55f, 1 - warm);
                    if (ice > 0) {
                        ramp(shade[0], 0, color);
                        float cover = ice;
                        over(pixel, color, cover);
                    }
                }
                if (moving && skin == SHADOW) plasma(pixel, px, py, d);
            }
            pixels[row * width + col] = pack(pixel);
        }
        return pixels;
    }

    private static int level(float v) {
        return v < 0 ? 0 : v > 255 ? 255 : (int)v;
    }

    private static void add(float[] pixel, float[] color, float cover) {
        for (int i = 0; i < 3; i++) pixel[i] += color[i] * cover;
        pixel[3] += cover;
    }

    private static void over(float[] pixel, float[] color, float cover) {
        for (int i = 0; i < 4; i++) pixel[i] *= 1 - cover;
        add(pixel, color, cover);
    }
}
