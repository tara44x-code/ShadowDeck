package com.winlator.deck;

/**
 * Paints what lives on the frame of the selected game: smoke running around it, flames or frost. Everything is
 * worked out along the frame (s, once around) and across it (d, outwards), and every noise repeats both around the
 * frame and in time, so neither the picture nor the loop has a seam. Plain Java: tools/skins/FramePreview draws it too.
 */
public class FramePainter {
    public static final int NONE = 0, SMOKE = 1, FIRE = 2, ICE = 3;
    private static final int FLAKES = 46, SPARKS = 16;

    public final int width, height, margin;
    private final int effect;
    /** Pixels per dp in the picture. */
    private final float unit;
    private final float halfWidth, halfHeight, radius, perimeter;
    private final int steps;
    /** Per point of the frame: heights of the strands and how strong they are there. */
    private final float[] first, second, third, power, slopeFirst, slopeSecond, slopeThird;
    private final float[] along, across;
    private final float[] pixel = new float[4];
    private float phase;

    /** Card size and margin in pixels of the wanted picture. */
    public FramePainter(int effect, int cardWidth, int cardHeight, float radius, int margin, float unit) {
        this.effect = effect;
        this.margin = margin;
        this.unit = unit;
        this.radius = radius;
        width = cardWidth + margin * 2;
        height = cardHeight + margin * 2;
        halfWidth = cardWidth * 0.5f;
        halfHeight = cardHeight * 0.5f;
        perimeter = 4 * (halfWidth + halfHeight - 2 * radius) + (float)(2 * Math.PI) * radius;
        steps = Math.max(64, (int)(perimeter * 1.5f));
        first = new float[steps];
        second = new float[steps];
        third = new float[steps];
        power = new float[steps];
        slopeFirst = new float[steps];
        slopeSecond = new float[steps];
        slopeThird = new float[steps];
        along = new float[width * height];
        across = new float[width * height];
        float[] place = new float[2];
        for (int row = 0; row < height; row++) for (int col = 0; col < width; col++) {
            locate(col + 0.5f - width * 0.5f, row + 0.5f - height * 0.5f, place);
            along[row * width + col] = place[0];
            across[row * width + col] = place[1];
        }
    }

    /** Clockwise from the lower left corner: s in 0..1, d in pixels, negative inside. */
    private void locate(float x, float y, float[] out) {
        float straightX = halfWidth - radius, straightY = halfHeight - radius, arc = (float)Math.PI * 0.5f * radius;
        float left = 2 * straightY, top = 2 * straightX, s, d;
        boolean corner = Math.abs(x) > straightX && Math.abs(y) > straightY;
        if (corner) {
            float dx = Math.abs(x) - straightX, dy = Math.abs(y) - straightY;
            d = (float)Math.sqrt(dx * dx + dy * dy) - radius;
            float turn = (float)Math.atan2(dy, dx) * radius;
            if (x < 0 && y < 0) s = left + turn;
            else if (x > 0 && y < 0) s = left + arc + top + (arc - turn);
            else if (x > 0) s = left * 2 + arc * 2 + top + turn;
            else s = left * 2 + arc * 3 + top * 2 + (arc - turn);
        }
        else {
            float toX = Math.abs(x) - halfWidth, toY = Math.abs(y) - halfHeight;
            d = Math.max(toX, toY);
            if (toX > toY) s = x < 0 ? straightY - y : left + arc * 2 + top + (y + straightY);
            else s = y < 0 ? left + arc + (x + straightX) : left * 2 + arc * 3 + top + (straightX - x);
        }
        out[0] = (s / perimeter) % 1f;
        out[1] = d;
    }

    /** The point on the frame at s, moved outwards by d; x and y from the middle. */
    private void point(float s, float d, float[] out) {
        float straightX = halfWidth - radius, straightY = halfHeight - radius, arc = (float)Math.PI * 0.5f * radius;
        float left = 2 * straightY, top = 2 * straightX, at = (s - (float)Math.floor(s)) * perimeter;
        float[] lengths = {left, arc, top, arc, left, arc, top, arc};
        int part = 0;
        while (part < 7 && at > lengths[part]) at -= lengths[part++];
        float reach = radius + d, turn = at / Math.max(0.01f, radius), sin = (float)Math.sin(turn), cos = (float)Math.cos(turn);
        switch (part) {
            case 0: out[0] = -halfWidth - d; out[1] = straightY - at; break;
            case 1: out[0] = -straightX - cos * reach; out[1] = -straightY - sin * reach; break;
            case 2: out[0] = at - straightX; out[1] = -halfHeight - d; break;
            case 3: out[0] = straightX + sin * reach; out[1] = -straightY - cos * reach; break;
            case 4: out[0] = halfWidth + d; out[1] = at - straightY; break;
            case 5: out[0] = straightX + cos * reach; out[1] = straightY + sin * reach; break;
            case 6: out[0] = straightX - at; out[1] = halfHeight + d; break;
            default: out[0] = -straightX - sin * reach; out[1] = straightY + cos * reach;
        }
    }

    private static float hash(int x, int y) {
        int h = x * 374761393 + y * 668265263 + 1274126177;
        h = (h ^ (h >>> 13)) * 1274126177;
        return ((h ^ (h >>> 16)) & 0xffff) / 65535f;
    }

    /** Smooth noise 0..1 that repeats after periodX and periodY cells. */
    static float noise(float x, float y, int periodX, int periodY, int salt) {
        int ix = (int)Math.floor(x), iy = (int)Math.floor(y);
        float fx = x - ix, fy = y - iy;
        fx = fx * fx * (3 - 2 * fx);
        fy = fy * fy * (3 - 2 * fy);
        int left = Math.floorMod(ix, periodX) + salt * 1009, right = Math.floorMod(ix + 1, periodX) + salt * 1009;
        int top = Math.floorMod(iy, periodY), low = Math.floorMod(iy + 1, periodY);
        float a = hash(left, top), b = hash(right, top), c = hash(left, low), e = hash(right, low);
        return a + (b - a) * fx + (c - a) * fy + (a - b - c + e) * fx * fy;
    }

    private static float clamp(float v) {
        return v < 0 ? 0 : v > 1 ? 1 : v;
    }

    private static float step(float from, float to, float v) {
        float t = clamp((v - from) / (to - from));
        return t * t * (3 - 2 * t);
    }

    /** Points of noise per dp of frame, always a whole number once around. */
    private int cells(float every) {
        return Math.max(4, Math.round(perimeter / unit / every));
    }

    private void prepare() {
        int wide = cells(30), middle = cells(13), fine = cells(6);
        for (int i = 0; i < steps; i++) {
            float s = (float)i / steps;
            if (effect == SMOKE) {
                // Age of the smoke here: the source runs once around the frame per loop.
                float age = phase - s;
                age -= (float)Math.floor(age);
                float grow = (float)Math.pow(age, 0.75) * unit;
                float a = noise(s * wide, age * 2, wide, 8, 1) - 0.5f, b = noise(s * middle, age * 3, middle, 8, 2) - 0.5f, c = noise(s * fine, age * 4, fine, 8, 3) - 0.5f;
                float d = noise(s * middle, age * 2.4f, middle, 8, 4) - 0.5f, e = noise(s * wide, age * 1.5f, wide, 8, 5) - 0.5f;
                first[i] = grow * (3f + a * 21 + b * 13 + c * 5);
                second[i] = grow * (5f + e * 24 + d * 14 - c * 5);
                third[i] = grow * (-1f + d * 22 - a * 14 + c * 4);
                power[i] = step(0, 0.035f, age) * (float)Math.pow(1 - age, 0.95) * (1 - step(0.86f, 1f, age));
            }
            else if (effect == FIRE) {
                float lift = lift(s);
                float a = noise(s * wide, phase * 3, wide, 3, 1), b = noise(s * middle, phase * 5, middle, 5, 2), c = noise(s * fine, phase * 8, fine, 8, 3);
                float ridge = 1 - Math.abs(2 * b - 1), tongue = ridge * ridge * ridge * step(0.25f, 0.8f, a);
                first[i] = unit * (0.6f + tongue * (4.5f + 9.5f * lift) + (c - 0.5f) * 2.6f);
                float a2 = noise(s * wide, phase * 3, wide, 3, 4), b2 = noise(s * middle, phase * 4, middle, 4, 5);
                float ridge2 = 1 - Math.abs(2 * b2 - 1);
                second[i] = -unit * (ridge2 * ridge2 * ridge2 * step(0.2f, 0.8f, a2) * (3f + 5f * lift(s + 0.5f)) - (c - 0.5f) * 1.6f);
                power[i] = 0.55f + 0.45f * noise(s * wide, phase * 2, wide, 2, 6);
            }
            else {
                float a = noise(s * wide, phase, wide, 1, 1) - 0.5f;
                float still = noise(s * middle, 0.5f, middle, 1, 2), jag = noise(s * fine, 0.5f, fine, 1, 3) - 0.5f, breathe = noise(s * middle, phase * 2, middle, 2, 4) - 0.5f;
                float ridge = 1 - Math.abs(2 * still - 1);
                first[i] = unit * (a * 3 + ridge * ridge * 4.6f - 1.2f + jag * 2.2f + breathe * 1.5f);
                float still2 = noise(s * middle, 0.5f, middle, 1, 5), ridge2 = 1 - Math.abs(2 * still2 - 1);
                second[i] = -unit * (ridge2 * ridge2 * 4.2f - 0.8f + jag * 1.8f - breathe * 1.6f);
                float glint = s - phase;
                glint -= (float)Math.floor(glint);
                glint = Math.min(glint, 1 - glint);
                power[i] = 0.62f + 0.18f * noise(s * wide, phase * 2, wide, 2, 6) + 0.5f * (float)Math.exp(-glint * glint * 900);
            }
        }
        slopes(first, slopeFirst);
        slopes(second, slopeSecond);
        slopes(third, slopeThird);
    }

    /** Flames climb: tall on the upper edge, short below. */
    private float lift(float s) {
        float[] spot = new float[2];
        point(s, 0, spot);
        return step(halfHeight, -halfHeight, spot[1]);
    }

    /** Keeps steep strands as thin as flat ones. */
    private void slopes(float[] strand, float[] out) {
        for (int i = 0; i < steps; i++) {
            float rise = (strand[(i + 1) % steps] - strand[(i + steps - 1) % steps]) * 0.5f * steps / perimeter;
            out[i] = 1 / (float)Math.sqrt(1 + rise * rise);
        }
    }

    /** Between two points of the frame, so that steep strands stay smooth. */
    private static float between(float[] values, float at) {
        int i = (int)at;
        float next = values[i + 1 < values.length ? i + 1 : 0];
        return values[i] + (next - values[i]) * (at - i);
    }

    private float strand(float[] heights, float[] slopes, float at, float d, float thickness) {
        float away = (d - between(heights, at)) * between(slopes, at) / (thickness * unit);
        return away > 3 || away < -3 ? 0 : (float)Math.exp(-away * away);
    }

    /** One picture of the loop as ARGB. The last leads into the first. */
    public int[] paint(int index, int count) {
        phase = (float)index / count;
        prepare();
        int[] pixels = new int[width * height];
        float reachOut = margin, reachIn = -15 * unit;
        for (int i = 0; i < pixels.length; i++) {
            float d = across[i];
            if (d < reachIn || d > reachOut) continue;
            float s = along[i], x = i % width - width * 0.5f, y = i / width - height * 0.5f;
            float edge = Math.min(Math.min(i % width, width - 1 - i % width), Math.min(i / width, height - 1 - i / width));
            float fade = clamp(edge / (unit * 4)) * step(reachIn, reachIn + 5 * unit, d);
            pixel[0] = pixel[1] = pixel[2] = pixel[3] = 0;
            if (effect == SMOKE) smoke(s, d, x, y);
            else if (effect == FIRE) fire(s, d);
            else ice(s, d, y);
            float alpha = clamp(pixel[3]) * fade;
            if (alpha < 0.004f) continue;
            float scale = 255 / Math.max(0.001f, pixel[3]);
            pixels[i] = (int)(alpha * 255 + 0.5f) << 24 | level(pixel[0] * scale) << 16 | level(pixel[1] * scale) << 8 | level(pixel[2] * scale);
        }
        if (effect == ICE) flakes(pixels);
        else if (effect == FIRE) sparks(pixels);
        return pixels;
    }

    private static int level(float v) {
        return v < 0 ? 0 : v > 255 ? 255 : (int)v;
    }

    /** Light on light: colours add up, cover saturates. */
    private void add(float r, float g, float b, float cover) {
        float room = cover * (1 - pixel[3] * 0.45f);
        pixel[0] += r * room;
        pixel[1] += g * room;
        pixel[2] += b * room;
        pixel[3] += room;
    }

    private float index(float s) {
        float at = s * steps;
        return at < 0 || at >= steps ? 0 : at;
    }

    private void smoke(float s, float d, float x, float y) {
        float age = phase - s;
        age -= (float)Math.floor(age);
        // Old smoke curls: the strands are bent sideways by slow noise that comes back after one loop.
        float px = x / unit, py = y / unit;
        float curl = noise(px * 0.085f, py * 0.085f + phase * 2, 512, 2, 7) - 0.5f, swirl = noise(px * 0.19f + 40, py * 0.19f + phase * 4, 512, 4, 8) - 0.5f;
        float bent = s + (curl * 26 + swirl * 11) * unit / perimeter * (float)Math.sqrt(age) * Math.min(1, Math.abs(d) / (4 * unit));
        float at = index(bent - (float)Math.floor(bent));
        float strong = between(power, at);
        if (strong < 0.004f) return;
        float a = between(first, at), b = between(second, at), c = between(third, at), soft = 0.55f + 1.5f * age;
        float lines = strand(first, slopeFirst, at, d, soft) + strand(second, slopeSecond, at, d, soft) * 0.75f + strand(third, slopeThird, at, d, soft) * 0.6f;
        // Thin veil between the strands.
        float low = Math.min(a, Math.min(b, c)), high = Math.max(a, Math.max(b, c)), size = Math.max(unit, high - low);
        float veil = step(low - unit, low + size * 0.3f, d) * step(high + unit, high - size * 0.3f, d) * (0.20f + 0.32f * (swirl + 0.5f));
        float head = (float)Math.exp(-age * 16);
        add(0.16f, 0.92f, 0.32f, strong * (lines * 0.72f + veil * 1.25f));
        add(0.75f, 1f, 0.80f, strong * head * 0.75f * (float)Math.exp(-Math.abs(d) / (1.6f * unit)));
        add(0.10f, 0.75f, 0.24f, strong * 0.20f * (float)Math.exp(-Math.abs(d) / (6 * unit)));
    }

    private void fire(float s, float d) {
        float at = index(s);
        float out = between(first, at), in = between(second, at), strong = between(power, at);
        float lines = strand(first, slopeFirst, at, d, 0.85f) + strand(second, slopeSecond, at, d, 0.75f) * 0.85f;
        // Body of the flame, hottest at the frame.
        float body = 0, reach = d > 0 ? out : in;
        if (reach != 0 && d / reach > 0 && d / reach < 1) body = 1 - d / reach * 0.8f;
        float glow = (float)Math.exp(-Math.abs(d) / (6.5f * unit));
        add(1f, 0.33f, 0.03f, glow * 0.34f * strong);
        add(1f, 0.40f, 0.05f, body * 0.52f * strong);
        add(1f, 0.62f, 0.18f, lines * 0.80f * strong);
    }

    private void ice(float s, float d, float y) {
        float at = index(s);
        float strong = between(power, at), cold = clamp(y / (halfHeight * 2) + 0.5f);
        float r = 0.93f - 0.42f * cold, g = 0.98f - 0.17f * cold;
        float lines = strand(first, slopeFirst, at, d, 0.95f) + strand(second, slopeSecond, at, d, 0.95f);
        float a = between(first, at), b = between(second, at), low = Math.min(a, b), high = Math.max(a, b);
        float crust = d > low && d < high ? 0.36f : 0;
        add(0.45f, 0.75f, 1f, (float)Math.exp(-Math.abs(d) / (5.5f * unit)) * 0.26f * strong);
        add(r, g, 1f, (lines * 0.78f + crust) * strong);
    }

    /** Frost crumbs that come loose, glitter and fade, each on its own schedule. */
    private void flakes(int[] pixels) {
        float[] spot = new float[2];
        for (int i = 0; i < FLAKES; i++) {
            float life = phase + hash(i, 71);
            life -= (float)Math.floor(life);
            float away = (1 + life * (7 + 9 * hash(i, 72))) * unit, slide = (hash(i, 73) - 0.5f) * 22 * unit * life / perimeter;
            point(hash(i, 74) + slide, hash(i, 75) < 0.75f ? away : -away * 0.6f, spot);
            float twinkle = 0.6f + 0.4f * (float)Math.sin((life * 4 + hash(i, 76)) * Math.PI * 2);
            dot(pixels, spot[0], spot[1] + life * life * 3 * unit, (0.55f + 0.55f * hash(i, 77)) * unit, clamp(life * 7) * (1 - life) * twinkle, 0xe4f5ff);
        }
    }

    /** Embers rise from the frame. */
    private void sparks(int[] pixels) {
        float[] spot = new float[2];
        for (int i = 0; i < SPARKS; i++) {
            float life = phase + hash(i, 81);
            life -= (float)Math.floor(life);
            point(hash(i, 82), (1 + 5 * life) * unit * (hash(i, 83) < 0.6f ? 1 : -1.2f), spot);
            float x = spot[0] + (float)Math.sin((life * 1.5f + hash(i, 84)) * Math.PI * 2) * 2.5f * unit, y = spot[1] - life * (10 + 12 * hash(i, 85)) * unit;
            float bright = clamp(life * 8) * (1 - life);
            // A short streak instead of a dot: embers are quick.
            for (int k = 0; k < 4; k++) dot(pixels, x + k * 0.25f * unit * (hash(i, 86) - 0.5f) * 3, y + k * 0.5f * unit, 0.62f * unit, bright * (1 - k * 0.22f), k == 0 ? 0xffe0a0 : 0xff9a38);
        }
    }

    private void dot(int[] pixels, float x, float y, float size, float bright, int color) {
        x += width * 0.5f;
        y += height * 0.5f;
        int reach = (int)Math.ceil(size * 2.2f);
        for (int row = (int)y - reach; row <= (int)y + reach; row++) for (int col = (int)x - reach; col <= (int)x + reach; col++) {
            if (row < 0 || col < 0 || row >= height || col >= width) continue;
            float dx = (col + 0.5f - x) / size, dy = (row + 0.5f - y) / size, cover = bright * (float)Math.exp(-(dx * dx + dy * dy));
            if (cover < 0.01f) continue;
            int old = pixels[row * width + col];
            float under = (old >>> 24) / 255f * (1 - cover), total = under + cover;
            int mixed = 0;
            for (int shift = 0; shift <= 16; shift += 8) mixed |= level(((old >> shift & 255) * under + (color >> shift & 255) * cover) / total) << shift;
            pixels[row * width + col] = level(total * 255) << 24 | mixed;
        }
    }
}
