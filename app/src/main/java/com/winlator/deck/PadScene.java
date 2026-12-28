package com.winlator.deck;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;

/**
 * A small comedy around the controller, over and over: a shadow imp jumps on it until the skeleton that clings to it
 * falls, a zombie laughs its jaw off, and the skeleton comes back with a bang. All three are drawn here.
 * Everything is measured on the controller's picture, 579 wide and 389 high.
 */
class PadScene {
    static final float WIDE = 579, HIGH = 389, ABOVE = 132, BELOW = 44, SIDE = 62, LOOP = 14;
    private static final float[] STOMPS = {3.1f, 4.0f, 4.9f};
    private static final float FALL = 4.9f, BACK = 8.6f;
    private static final int BONE = 0xffece6ff, BONE_EDGE = 0xff3a2c66, IMP = 0xff3a1780, IMP_EDGE = 0xffb488ff, EYE = 0xff7dfff0, SKIN = 0xff86c48a, SKIN_EDGE = 0xff1d3b34, CLOTH = 0xff4a5a8c, DARK = 0xff0a0618;
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final RectF box = new RectF();
    private Canvas canvas;

    PadScene() {
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeCap(Paint.Cap.ROUND);
        line.setStrokeJoin(Paint.Join.ROUND);
    }

    private static float sin(float value) {
        return (float)Math.sin(value);
    }

    /** From 0 to 1 between two moments, softly. */
    private static float ease(float time, float from, float to) {
        float x = Math.max(0, Math.min(1, (time - from) / (to - from)));
        return x * x * (3 - 2 * x);
    }

    private static float mix(float a, float b, float x) {
        return a + (b - a) * x;
    }

    /** How far the controller is knocked down at this moment. */
    static float jolt(float time) {
        float sum = 0;
        for (float at : STOMPS) sum += ring(time - at) * 13;
        return sum + ring(time - BACK) * 16;
    }

    /** How far it tips, in degrees. */
    static float tilt(float time) {
        return ring(time - STOMPS[0]) * -2 + ring(time - STOMPS[1]) * 3 + ring(time - STOMPS[2]) * -3 + ring(time - BACK) * 3;
    }

    private static float ring(float since) {
        return since < 0 || since > 0.9f ? 0 : (float)Math.exp(-since * 5) * (float)Math.cos(since * 17);
    }

    /** What is behind the controller. */
    void drawBehind(Canvas canvas, float time) {
        this.canvas = canvas;
        zombie(time);
        if (time > 9.5f && time < 12.4f) imp(time);
    }

    /** What is in front of it. */
    void drawBefore(Canvas canvas, float time) {
        this.canvas = canvas;
        zombieHands(time);
        skeleton(time);
        if (time <= 9.5f || time >= 12.4f) imp(time);
        marks(time);
    }

    // --- brushes ------------------------------------------------------------------------------

    private void ball(float x, float y, float rx, float ry, int color, int edge, float width) {
        box.set(x - rx, y - ry, x + rx, y + ry);
        fill.setColor(color);
        canvas.drawOval(box, fill);
        if (width == 0) return;
        line.setColor(edge);
        line.setStrokeWidth(width);
        canvas.drawOval(box, line);
    }

    private void limb(float x1, float y1, float bendX, float bendY, float x2, float y2, float width, int color, int edge) {
        path.reset();
        path.moveTo(x1, y1);
        path.quadTo(bendX, bendY, x2, y2);
        line.setColor(edge);
        line.setStrokeWidth(width + 5);
        canvas.drawPath(path, line);
        line.setColor(color);
        line.setStrokeWidth(width);
        canvas.drawPath(path, line);
    }

    private void shape(int color, int edge, float width, float... points) {
        path.reset();
        path.moveTo(points[0], points[1]);
        for (int i = 2; i < points.length; i += 4) path.quadTo(points[i], points[i + 1], points[i + 2], points[i + 3]);
        path.close();
        fill.setColor(color);
        canvas.drawPath(path, fill);
        if (width == 0) return;
        line.setColor(edge);
        line.setStrokeWidth(width);
        canvas.drawPath(path, line);
    }

    private void stroke(float x1, float y1, float x2, float y2, float width, int color) {
        line.setColor(color);
        line.setStrokeWidth(width);
        canvas.drawLine(x1, y1, x2, y2, line);
    }

    // --- the skeleton -------------------------------------------------------------------------

    private void skeleton(float time) {
        float holdX = 290, holdY = 268, away = 0, headAway = 0;
        // It falls; its head notices a little later.
        if (time > FALL && time < BACK) {
            float since = time - FALL, late = Math.max(0, since - 0.75f);
            away = since * since * 520;
            headAway = late * late * 620;
            if (time > BACK - 0.45f) {
                float up = (BACK - time) / 0.45f;
                away = headAway = up * up * 330;
            }
            if (away > 400 && headAway > 400) return;
        }
        float swing = sin(time * 2.6f) * 7 + ring(time - BACK) * 16;
        for (float at : STOMPS) if (time > at && time < FALL + 0.01f) swing += sin((time - at) * 9) * 16 * (float)Math.exp(-(time - at) * 2);
        boolean oneHand = time > STOMPS[1] && time < FALL, loose = time >= FALL && time < BACK - 0.1f;
        boolean scared = time > STOMPS[0] && time < BACK, laughs = time > 9.9f && time < 12.6f;
        float shake = laughs ? Math.abs(sin(time * 15)) * 3 : 0;

        canvas.save();
        canvas.translate(holdX, holdY + away);
        canvas.rotate(swing + (loose ? away * 0.06f : 0));
        canvas.scale(1.14f, 1.14f);
        float chest = 58 + shake, hips = 88 + shake;
        // Legs
        float kick = sin(time * (scared ? 15 : 3.4f)) * (scared ? 14 : 6);
        limb(-6, hips, -16 - kick * 0.4f, hips + 18, -11 + kick, hips + 34, 6, BONE, BONE_EDGE);
        limb(6, hips, 16 - kick * 0.4f, hips + 18, 11 - kick, hips + 34, 6, BONE, BONE_EDGE);
        ball(-13 + kick, hips + 36, 8, 5, BONE, BONE_EDGE, 2.5f);
        ball(13 - kick, hips + 36, 8, 5, BONE, BONE_EDGE, 2.5f);
        // Spine, ribs, hips
        limb(0, chest - 14, 0, chest + 10, 0, hips, 5, BONE, BONE_EDGE);
        for (int i = 0; i < 3; i++) limb(-15 + i * 2.5f, chest - 10 + i * 9, 0, chest - 4 + i * 9, 15 - i * 2.5f, chest - 10 + i * 9, 4, BONE, BONE_EDGE);
        ball(0, hips, 11, 6, BONE, BONE_EDGE, 2.5f);
        // Arms: up to the edge, one flailing, or both
        float wave = sin(time * 19) * 12;
        if (loose) {
            limb(-14, chest - 12, -34, chest - 24, -40 + wave, chest - 46, 5.5f, BONE, BONE_EDGE);
            limb(14, chest - 12, 34, chest - 24, 40 + wave, chest - 46, 5.5f, BONE, BONE_EDGE);
        }
        else {
            limb(-14, chest - 12, -34, 26, -27, 4, 5.5f, BONE, BONE_EDGE);
            hand(-27, 0);
            if (oneHand) limb(14, chest - 12, 34, chest - 4, 42, chest - 26 + wave, 5.5f, BONE, BONE_EDGE);
            else {
                limb(14, chest - 12, 34, 26, 27, 4, 5.5f, BONE, BONE_EDGE);
                hand(27, 0);
            }
        }
        if (!loose) skull(0, 27 + shake, time, scared, laughs);
        canvas.restore();
        if (loose) {
            canvas.save();
            canvas.translate(holdX, holdY + headAway);
            canvas.rotate(headAway * 0.25f);
            canvas.scale(1.14f, 1.14f);
            skull(0, 27, time, true, false);
            canvas.restore();
        }
    }

    private void hand(float x, float y) {
        ball(x, y, 8, 6, BONE, BONE_EDGE, 2.5f);
        for (int i = -1; i <= 1; i++) stroke(x + i * 4.5f, y - 1, x + i * 4.5f, y + 4, 1.6f, BONE_EDGE);
    }

    private void skull(float x, float y, float time, boolean scared, boolean laughs) {
        float open = scared ? 7 : laughs ? 3 + Math.abs(sin(time * 15)) * 5 : 1.5f;
        // Jaw first: the skull lies over it
        box.set(x - 11, y + 8, x + 11, y + 18 + open);
        fill.setColor(BONE);
        canvas.drawRoundRect(box, 6, 6, fill);
        line.setColor(BONE_EDGE);
        line.setStrokeWidth(2.5f);
        canvas.drawRoundRect(box, 6, 6, line);
        ball(x, y, 21, 18, BONE, BONE_EDGE, 2.8f);
        fill.setColor(DARK);
        box.set(x - 8, y + 11, x + 8, y + 12 + open);
        canvas.drawRoundRect(box, 3, 3, fill);
        for (int i = -1; i <= 1; i++) stroke(x + i * 4.5f, y + 10, x + i * 4.5f, y + 13, 1.6f, BONE_EDGE);
        float eye = scared ? 7.5f : 6, lookX = scared ? 0 : sin(time * 0.9f) * 2, lookY = time < STOMPS[0] ? -2.5f : 1;
        for (int side = -1; side <= 1; side += 2) {
            if (laughs) {
                line.setColor(BONE_EDGE);
                line.setStrokeWidth(3);
                path.reset();
                path.moveTo(x + side * 8 - 5, y + 2);
                path.quadTo(x + side * 8, y - 6, x + side * 8 + 5, y + 2);
                canvas.drawPath(path, line);
            }
            else {
                ball(x + side * 8, y, eye, eye + 0.5f, DARK, 0, 0);
                ball(x + side * 8 + lookX, y + lookY, scared ? 2 : 2.8f, scared ? 2 : 2.8f, 0xffffd45a, 0, 0);
            }
        }
        shape(DARK, 0, 0, x, y + 5, x + 1.5f, y + 7, x + 2.5f, y + 9.5f, x, y + 8.5f, x - 2.5f, y + 9.5f, x - 1.5f, y + 7, x, y + 5);
    }

    // --- the imp ------------------------------------------------------------------------------

    private void imp(float time) {
        float x = 290, y = 12, lean = 0, squash = 1, run = 0;
        boolean laughs = false, scared = false, hangs = false;
        if (time < 2.4f) {
            // Along the top: over the shoulder first, then down to the middle.
            float way = ease(time, 0.2f, 2.4f);
            x = mix(425, 290, way);
            y = mix(2, 12, ease(time, 0.7f, 1.3f));
            run = time < 0.2f ? 0 : time * 17;
            lean = -7 * (1 - ease(time, 2.0f, 2.4f)) * ease(time, 0.1f, 0.4f);
        }
        else if (time < 5.2f) {
            for (float at : STOMPS) {
                float since = time - (at - 0.55f);
                if (since > 0 && since < 0.55f) y -= sin(since / 0.55f * (float)Math.PI) * 44;
                float landed = time - at;
                if (landed >= 0 && landed < 0.25f) squash = 1 - 0.32f * (1 - landed / 0.25f);
                float bend = at - 0.55f - time;
                if (bend > 0 && bend < 0.18f) squash = 1 - 0.2f * (1 - bend / 0.18f);
            }
        }
        else if (time < BACK) laughs = true;
        else if (time < 9.5f) {
            // Knocked off its feet
            scared = true;
            lean = sin((time - BACK) * 20) * 16 + ease(time, 9.1f, 9.5f) * 40;
            x = mix(290, 372, ease(time, 8.9f, 9.5f));
            y -= sin(Math.min(1, (time - BACK) / 0.9f) * (float)Math.PI) * 24;
        }
        else if (time < 12.4f) {
            // Behind the controller, out of sight, and up again at the shoulder
            scared = time < 10.2f;
            hangs = time > 10.6f;
            float drop = Math.min(time - 9.5f, 0.8f);
            x = 425;
            y = time < 10.4f ? 12 + drop * drop * 360 : mix(110, 22, ease(time, 11, 12.4f));
            if (time < 10.4f) x = mix(372, 425, drop);
            lean = time < 10.4f ? 40 + drop * 160 : sin(time * 5) * 4;
        }
        else {
            x = 425;
            y = mix(22, 2, ease(time, 12.4f, 12.9f));
            // Shakes the dust off
            lean = sin((time - 12.9f) * 24) * 7 * ease(time, 12.9f, 13) * (1 - ease(time, 13.3f, 13.6f));
        }

        float shake = laughs ? Math.abs(sin(time * 14)) * 4 : 0, step = run == 0 ? 0 : sin(run) * 9;
        canvas.save();
        canvas.translate(x, y);
        canvas.rotate(lean);
        canvas.scale((2 - squash) * 1.28f, squash * 1.28f);
        if (run > 0) canvas.translate(0, -Math.abs(sin(run)) * 5);
        // Tail
        path.reset();
        path.moveTo(12, -18);
        path.cubicTo(34, -10, 34 + sin(time * 5) * 5, -34, 46 + sin(time * 5) * 6, -34 + sin(time * 4) * 5);
        line.setColor(IMP_EDGE);
        line.setStrokeWidth(8);
        canvas.drawPath(path, line);
        line.setColor(IMP);
        line.setStrokeWidth(4.5f);
        canvas.drawPath(path, line);
        // Feet
        ball(-9 + step, -4 - Math.max(0, step) * 0.5f, 9, 5.5f, IMP, IMP_EDGE, 2.5f);
        ball(9 - step, -4 - Math.max(0, -step) * 0.5f, 9, 5.5f, IMP, IMP_EDGE, 2.5f);
        // Horns
        float top = -58 + shake;
        shape(0xffffb347, 0xff5a2a10, 2, -19, top + 8, -30, top - 4, -27, top - 20, -18, top - 12, -8, top + 2, -14, top + 6, -19, top + 8);
        shape(0xffffb347, 0xff5a2a10, 2, 19, top + 8, 30, top - 4, 27, top - 20, 18, top - 12, 8, top + 2, 14, top + 6, 19, top + 8);
        // Body: one round drop
        shape(IMP, IMP_EDGE, 3, 0, top - 3, 27, top - 2, 28, -28, 28, -5, 0, -5, -28, -5, -28, -28, -27, top - 2, 0, top - 3);
        ball(0, -18, 15, 11, 0xff53289f, 0, 0);
        // Arms
        if (hangs || scared) {
            float up = scared ? sin(time * 26) * 8 : 0;
            limb(-23, -32, -36, -42, -28 + up, -62, 6, IMP, IMP_EDGE);
            limb(23, -32, 36, -42, 28 + up, -62, 6, IMP, IMP_EDGE);
        }
        else if (laughs) {
            limb(-24, -30, -32, -20, -12, -20 + shake, 6, IMP, IMP_EDGE);
            // Points down at the one it threw off
            limb(24, -30, 38, -26, 36, -6 + shake, 6, IMP, IMP_EDGE);
        }
        else {
            limb(-24, -30, -36, -28 - step, -34, -16 + step, 6, IMP, IMP_EDGE);
            limb(24, -30, 36, -28 + step, 34, -16 - step, 6, IMP, IMP_EDGE);
        }
        // Face
        float face = top + 19;
        for (int side = -1; side <= 1; side += 2) {
            float eyeX = side * 10 - (run > 0 ? 4 : 0);
            if (laughs) {
                path.reset();
                path.moveTo(eyeX - 6, face + 3);
                path.quadTo(eyeX, face - 7, eyeX + 6, face + 3);
                line.setColor(EYE);
                line.setStrokeWidth(3.2f);
                canvas.drawPath(path, line);
            }
            else {
                ball(eyeX, face, scared ? 8 : 6.5f, scared ? 8.5f : 7, EYE, 0, 0);
                ball(eyeX - (run > 0 ? 2 : 0), face + (scared ? 0 : 2), scared ? 2 : 3, scared ? 2 : 3.4f, DARK, 0, 0);
                // A mean brow
                if (!scared) stroke(eyeX - 7 * side, face - 5, eyeX + 6 * side, face - 10, 4, IMP_EDGE);
            }
        }
        if (laughs || scared) {
            ball(0, face + 14, laughs ? 9 : 5, laughs ? 4 + shake : 6, DARK, 0, 0);
            if (laughs) shape(0xffffffff, 0, 0, -6, face + 11.5f, -5, face + 12, -4, face + 11.5f, -4, face + 13, -5, face + 15.5f, -6, face + 13, -6, face + 11.5f);
        }
        else {
            path.reset();
            path.moveTo(-8, face + 11);
            path.quadTo(0, face + 17, 8, face + 10);
            line.setColor(EYE);
            line.setStrokeWidth(2.6f);
            canvas.drawPath(path, line);
        }
        canvas.restore();
    }

    // --- the zombie ---------------------------------------------------------------------------

    /** 0 is hidden behind the left grip, 1 is out. */
    private static float peek(float time) {
        return ease(time, 5.3f, 6.1f) * (1 - ease(time, 8.7f, 9.1f));
    }

    private void zombie(float time) {
        float out = peek(time);
        if (out <= 0) return;
        float laugh = Math.abs(sin(time * 12)) * (1 - ease(time, 6.8f, 6.9f));
        // The jaw drops off, hangs in the air a moment and is put back.
        float lost = time < 6.9f || time > 8.2f ? 0 : time < 7.4f ? (time - 6.9f) * (time - 6.9f) * 200 : 50 * (1 - ease(time, 7.8f, 8.2f));
        canvas.save();
        canvas.translate(mix(80, -8, out), 158);
        canvas.rotate(-16 * out);
        canvas.scale(1.36f, 1.36f);
        // Shoulders and shirt
        shape(CLOTH, SKIN_EDGE, 3, 40, 28, 5, 18, -14, 40, -22, 70, 0, 84, 30, 90, 50, 70, 46, 40, 40, 28);
        // Jaw
        float jaw = 20 + laugh * 7 + lost;
        shape(SKIN, SKIN_EDGE, 3, -18, jaw - 6, -20, jaw + 14, 2, jaw + 15, 22, jaw + 14, 20, jaw - 6, 0, jaw - 1, -18, jaw - 6);
        for (int i = -1; i <= 1; i++) stroke(i * 8, jaw - 4, i * 8, jaw + 1, 4, 0xfff3efce);
        // Head
        shape(SKIN, SKIN_EDGE, 3, 0, -34, 27, -33, 26, -4, 26, 14, 18, 17, 0, 21, -18, 17, -26, 14, -26, -4, -27, -33, 0, -34);
        if (lost == 0) ball(0, 16 + laugh * 2, 11, 2 + laugh * 5, DARK, 0, 0);
        else ball(0, 15, 13, 3, 0xff6b2336, 0, 0);
        // Tufts of hair and a stitched cut
        for (int i = -2; i <= 2; i++) stroke(i * 6, -32, i * 7 + sin(time * 3 + i) * 1.5f, -43 + Math.abs(i) * 2, 4, 0xff2c4f3c);
        stroke(9, -22, 20, -13, 2.4f, 0xff7a3350);
        for (int i = 0; i < 3; i++) stroke(10 + i * 4, -17 + i * 3, 13 + i * 4, -23 + i * 3, 2, 0xff7a3350);
        // Eyes: one is too large
        boolean stunned = lost > 0;
        ball(-10, -8, 9.5f, 9.5f, 0xfffff8dc, SKIN_EDGE, 2);
        ball(10, -6, 6.5f, 6.5f, 0xfffff8dc, SKIN_EDGE, 2);
        ball(-10 + (stunned ? 0 : 3), -8 + (stunned ? 4 : 0), 3, 3, 0xffb3243b, 0, 0);
        ball(10 + (stunned ? 0 : 2), -6 + (stunned ? 3 : 0), 2.4f, 2.4f, 0xffb3243b, 0, 0);
        canvas.restore();
    }

    /** Its fingers lie over the edge of the grip, so they are drawn after the controller. */
    private void zombieHands(float time) {
        float out = peek(time);
        if (out < 0.3f) return;
        for (int hand = 0; hand < 2; hand++) {
            float x = 19 - hand * 11, y = 226 + hand * 44;
            for (int i = 0; i < 3; i++) limb(x - 6, y + i * 9, x + 4, y + i * 9 - 2, x + 9, y + i * 9 + 1, 6, SKIN, SKIN_EDGE);
        }
    }

    // --- little marks -------------------------------------------------------------------------

    private void marks(float time) {
        for (float at : STOMPS) burst(290, 14, time - at, 46);
        burst(290, 274, time - BACK, 58);
        // The head has not noticed yet
        float since = time - FALL;
        if (since > 0.2f && since < 0.75f) {
            line.setColor(0xffffd45a);
            line.setStrokeWidth(4);
            path.reset();
            path.moveTo(322, 280);
            path.cubicTo(322, 268, 340, 268, 338, 281);
            path.quadTo(336, 288, 331, 291);
            canvas.drawPath(path, line);
            ball(331, 299, 2.6f, 2.6f, 0xffffd45a, 0, 0);
        }
    }

    private void burst(float x, float y, float since, float size) {
        if (since < 0 || since > 0.35f) return;
        float far = since / 0.35f;
        for (int i = 0; i < 6; i++) {
            float way = (float)Math.PI * (i < 3 ? 0.02f + i * 0.13f : 0.72f + (i - 3) * 0.13f);
            float dx = (float)Math.cos(way), dy = -sin(way) * 0.7f, from = size * (0.55f + far * 0.5f), to = from + size * 0.35f * (1 - far);
            stroke(x + dx * from, y + dy * from, x + dx * to, y + dy * to, 4 * (1 - far) + 1, 0xffd9c2ff);
        }
    }
}
