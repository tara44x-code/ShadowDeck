package com.winlator.deck;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Random;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Pictures that follow the mouse and burst out of clicks. Pointer packs bring them as an AutoHotkey script beside a folder
 * of pictures. The script is never run: its settings and its table of pictures are read, and the same movement is done here.
 * Plain Java, so that it can be tested without a device.
 */
public class MouseEffects {
    static final int LEFT = 0, MIDDLE = 1, RIGHT = 2;
    private static final int MOST_FRAMES = 60, MOST_SEQUENCES = 16, LONGEST_JUMP = 400;

    /** One moving picture, stored as name01.png, name02.png and so on. */
    static class Sequence {
        final String variable, name;
        final int count;
        /** Way down per step in pixels; negative rises. */
        float slowest = 0.4f, fastest = 1.4f;

        Sequence(String variable, String name, int count) {
            this.variable = variable;
            this.name = name;
            this.count = count;
        }

        String file(int index) {
            return name+(index < 9 ? "0" : "")+(index + 1)+".png";
        }
    }

    /** What the script says. */
    static class Pack {
        final ArrayList<Sequence> sequences = new ArrayList<>();
        /** Which sequence every next picture of the trail belongs to. */
        int[] trail = {};
        final int[] click = {-1, -1, -1}, clickTime = {32, 32, 35};
        boolean trailOn = true, onlyArrow = true;
        int spacing = 14, most = 45, trailTime = 38, offsetX = 8, offsetY = 12;
        String folder = "fx";
    }

    interface Painter {
        void paint(int sequence, int frame, float centerX, float centerY);
    }

    private static class Particle {
        int sequence, count, time;
        long start;
        float x, y, stepX, stepY;
        boolean trail;
    }

    private static int number(String text, String name, int fallback, int least, int most) {
        Matcher matcher = Pattern.compile("(?m)^\\s*"+name+"\\s*:=\\s*(\\d{1,4})").matcher(text);
        return matcher.find() ? Math.max(least, Math.min(most, Integer.parseInt(matcher.group(1)))) : fallback;
    }

    private static boolean flag(String text, String name, boolean fallback) {
        Matcher matcher = Pattern.compile("(?mi)^\\s*"+name+"\\s*:=\\s*(true|false|1|0)\\b").matcher(text);
        return matcher.find() ? matcher.group(1).equalsIgnoreCase("true") || matcher.group(1).equals("1") : fallback;
    }

    /** Null when this is not a script of that kind. */
    static Pack read(String script) {
        // Comments may show other settings.
        String text = script.replaceAll("(?m)(^|\\s);.*$", "$1");
        Pack pack = new Pack();
        HashMap<String, Integer> names = new HashMap<>();
        Matcher matcher = Pattern.compile("(?m)^\\s*(\\w+)\\s*:=\\s*Seq\\(\\s*\"([A-Za-z0-9_-]{1,40})\"\\s*,\\s*(\\d{1,2})\\s*\\)").matcher(text);
        while (matcher.find() && pack.sequences.size() < MOST_SEQUENCES) {
            int count = Integer.parseInt(matcher.group(3));
            if (count < 1 || count > MOST_FRAMES || names.containsKey(matcher.group(1))) continue;
            names.put(matcher.group(1), pack.sequences.size());
            pack.sequences.add(new Sequence(matcher.group(1), matcher.group(2), count));
        }
        if (pack.sequences.isEmpty()) return null;

        pack.trailOn = flag(text, "TRAIL_ON", true);
        pack.onlyArrow = flag(text, "TRAIL_ONLY_ARROW", true);
        pack.spacing = number(text, "TRAIL_SPACING", pack.spacing, 4, 200);
        pack.most = number(text, "TRAIL_MAX", pack.most, 1, 120);
        matcher = Pattern.compile("A_ScriptDir\\s*\"\\\\?([^\"\\\\]+)\\\\?\"").matcher(text);
        if (matcher.find()) pack.folder = matcher.group(1);

        matcher = Pattern.compile("(?m)^\\s*[~*$]*([LMR])Button::\\s*\\w+\\(\\s*(\\w+)\\s*,\\s*(\\d{1,3})").matcher(text);
        while (matcher.find()) {
            Integer sequence = names.get(matcher.group(2));
            int button = "LMR".indexOf(matcher.group(1));
            if (sequence == null) continue;
            pack.click[button] = sequence;
            pack.clickTime[button] = Math.max(10, Integer.parseInt(matcher.group(3)));
        }
        readTrail(text, pack, names);
        return pack;
    }

    private static void readTrail(String text, Pack pack, HashMap<String, Integer> names) {
        Matcher order = Pattern.compile("(?m)^\\s*frames\\s*:=\\s*(.+)$").matcher(text), turns = Pattern.compile("Mod\\(\\s*\\w+\\s*,\\s*(\\d{1,2})\\s*\\)").matcher(text);
        if (order.find()) {
            String line = order.group(1);
            Matcher last = Pattern.compile("(\\w+)\\s*$").matcher(line);
            int count = turns.find() ? Math.max(1, Integer.parseInt(turns.group(1))) : 1, rest = last.find() && names.containsKey(last.group(1)) ? names.get(last.group(1)) : -1;
            int[] trail = new int[count];
            java.util.Arrays.fill(trail, rest);
            Matcher choice = Pattern.compile("\\(([^()]*)\\)\\s*\\?\\s*(\\w+)").matcher(line);
            while (choice.find()) {
                Integer sequence = names.get(choice.group(2));
                Matcher turn = Pattern.compile("=\\s*(\\d{1,2})").matcher(choice.group(1));
                while (turn.find()) if (sequence != null && Integer.parseInt(turn.group(1)) < count) trail[Integer.parseInt(turn.group(1))] = sequence;
            }
            boolean whole = true;
            for (int sequence : trail) whole &= sequence >= 0;
            if (whole) pack.trail = trail;
        }
        if (pack.trail.length == 0) {
            // Another way of writing it: everything that no click uses, in turn.
            ArrayList<Integer> free = new ArrayList<>();
            for (int i = 0; i < pack.sequences.size(); i++) if (i != pack.click[LEFT] && i != pack.click[MIDDLE] && i != pack.click[RIGHT]) free.add(i);
            pack.trail = new int[free.size()];
            for (int i = 0; i < pack.trail.length; i++) pack.trail[i] = free.get(i);
        }

        Matcher speed = Pattern.compile("(?m)^\\s*vy\\s*:=\\s*(.+)$").matcher(text);
        if (speed.find()) {
            String random = "(-?)\\s*Random\\(\\s*(-?\\d{1,3})\\s*,\\s*(-?\\d{1,3})\\s*\\)\\s*/\\s*(\\d{1,3})";
            Matcher rest = Pattern.compile(random+"\\s*$").matcher(speed.group(1));
            if (rest.find()) for (Sequence sequence : pack.sequences) setSpeed(sequence, rest, 1);
            Matcher one = Pattern.compile("=\\s*(\\w+)\\s*\\)\\s*\\?\\s*"+random).matcher(speed.group(1));
            while (one.find()) if (names.containsKey(one.group(1))) setSpeed(pack.sequences.get(names.get(one.group(1))), one, 2);
        }
        Matcher start = Pattern.compile("PlayFx\\(\\s*frames\\s*,\\s*(\\d{1,3})\\s*,\\s*x\\s*\\+\\s*(\\d{1,3})[^,]*(?:\\([^)]*\\))?\\s*,\\s*y\\s*\\+\\s*(\\d{1,3})").matcher(text);
        if (start.find()) {
            pack.trailTime = Math.max(10, Integer.parseInt(start.group(1)));
            pack.offsetX = Integer.parseInt(start.group(2));
            pack.offsetY = Integer.parseInt(start.group(3));
        }
    }

    private static void setSpeed(Sequence sequence, Matcher from, int group) {
        float sign = from.group(group).equals("-") ? -1 : 1, part = Math.max(1, Integer.parseInt(from.group(group + 3)));
        sequence.slowest = sign * Integer.parseInt(from.group(group + 1)) / part;
        sequence.fastest = sign * Integer.parseInt(from.group(group + 2)) / part;
    }

    // ---- the movement

    private final Pack pack;
    private final ArrayList<Particle> particles = new ArrayList<>();
    private final Random random = new Random(7);
    private final boolean trail, clicks, everyPointer;
    private final float scale, spacing;
    private float lastX, lastY, way;
    private boolean started;
    private int next, trailing;

    MouseEffects(Pack pack, boolean trail, boolean clicks, boolean everyPointer, float density, float scale) {
        this.pack = pack;
        this.trail = trail && pack.trail.length > 0;
        this.clicks = clicks;
        this.everyPointer = everyPointer;
        this.scale = scale;
        spacing = Math.max(2, pack.spacing * scale / density);
    }

    private float between(float from, float to) {
        return from + (to - from) * random.nextFloat();
    }

    synchronized void move(float x, float y, boolean arrow, long now) {
        float dx = x - lastX, dy = y - lastY, far = (float)Math.sqrt(dx * dx + dy * dy);
        if (started && far < 1) return;
        lastX = x;
        lastY = y;
        if (!started || far > LONGEST_JUMP || !trail || !arrow && !everyPointer) {
            started = true;
            way = 0;
            return;
        }
        removeFinished(now);
        way = Math.min(way + far, spacing * 4);
        for (int i = 0; i < 3 && way >= spacing; i++) {
            way -= spacing;
            if (trailing >= pack.most) break;
            Particle particle = add(pack.trail[++next % pack.trail.length], pack.trailTime, x + (pack.offsetX + between(-5, 5)) * scale, y + (pack.offsetY + between(-5, 5)) * scale, now);
            Sequence sequence = pack.sequences.get(particle.sequence);
            particle.stepX = between(-1.4f, 1.4f) * scale;
            particle.stepY = between(sequence.slowest, sequence.fastest) * scale;
            particle.trail = true;
            trailing++;
        }
    }

    synchronized void click(int button, float x, float y, long now) {
        if (!clicks || pack.click[button] < 0) return;
        removeFinished(now);
        if (particles.size() < pack.most + 12) add(pack.click[button], pack.clickTime[button], x, y, now);
    }

    private Particle add(int sequence, int time, float x, float y, long now) {
        Particle particle = new Particle();
        particle.sequence = sequence;
        particle.count = pack.sequences.get(sequence).count;
        particle.time = time;
        particle.start = now;
        particle.x = x;
        particle.y = y;
        particles.add(particle);
        return particle;
    }

    private void removeFinished(long now) {
        for (Iterator<Particle> all = particles.iterator(); all.hasNext(); ) {
            Particle particle = all.next();
            if (now - particle.start < (long)particle.count * particle.time) continue;
            if (particle.trail) trailing--;
            all.remove();
        }
    }

    /** The pointer went away, and everything with it. */
    synchronized void clear() {
        particles.clear();
        trailing = 0;
        started = false;
    }

    /** False when nothing is left to be seen. */
    synchronized boolean paint(long now, Painter painter) {
        removeFinished(now);
        for (Particle particle : particles) {
            int frame = (int)Math.max(0, (now - particle.start) / particle.time);
            painter.paint(particle.sequence, Math.min(frame, particle.count - 1), particle.x + particle.stepX * (frame + 1), particle.y + particle.stepY * (frame + 1));
        }
        return !particles.isEmpty();
    }

    float getScale() {
        return scale;
    }

    List<Sequence> getSequences() {
        return pack.sequences;
    }
}
