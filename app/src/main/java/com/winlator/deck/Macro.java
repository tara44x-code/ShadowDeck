package com.winlator.deck;

import com.winlator.inputcontrols.Binding;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** One button on the screen that presses others. Belongs to a game. */
public class Macro {
    /** Repeats while held; plays a row of buttons; stays pressed until tapped again; pressed as long as the finger is. */
    public static final int RAPID = 0, COMBO = 1, HOLD = 2, WHILE = 3;
    public static final int[] RATES = {5, 8, 10, 15}, GAPS = {60, 100, 150, 250};
    public static final float[] SIZES = {0.8f, 1.05f, 1.4f};
    static final int MOST_KEYS = 24, MOST_STEPS = 600;

    /** Something that happens at a time after the start. */
    public static class Step {
        public final Binding binding;
        public final float value;
        public final int time;

        /** value: 0 lets go, 1 presses, sticks have everything between -1 and 1. */
        public Step(Binding binding, float value, int time) {
            this.binding = binding;
            this.value = value;
            this.time = time;
        }
    }

    public String name = "";
    public int mode = RAPID, rate = 10, gap = 100, size = 1;
    public boolean loop;
    /** Middle of the button as parts of the screen; negative before it has been placed. */
    public float x = -1, y = -1;
    public final ArrayList<Binding> keys = new ArrayList<>();
    /** Only for combos played by hand. */
    public final ArrayList<Step> recorded = new ArrayList<>();

    public boolean isEmpty() {
        return keys.isEmpty() && recorded.isEmpty();
    }

    public static boolean isStick(Binding binding) {
        return binding.name().contains("_THUMB_");
    }

    /** What pressing this binding means: sticks need a direction. */
    public static float pressed(Binding binding) {
        if (!isStick(binding)) return 1;
        return binding.name().endsWith("_UP") || binding.name().endsWith("_LEFT") ? -1 : 1;
    }

    /** The combo as presses and releases in order. */
    public List<Step> steps() {
        if (!recorded.isEmpty()) return recorded;
        ArrayList<Step> steps = new ArrayList<>();
        int held = Math.max(34, Math.min(90, gap * 6 / 10));
        for (int i = 0; i < keys.size(); i++) {
            Binding key = keys.get(i);
            steps.add(new Step(key, pressed(key), i * gap));
            steps.add(new Step(key, 0, i * gap + held));
        }
        return steps;
    }

    public int presses() {
        int count = 0;
        for (Step step : recorded) if (step.value != 0 && !isStick(step.binding)) count++;
        return count;
    }

    public int length() {
        List<Step> steps = steps();
        return steps.isEmpty() ? 0 : steps.get(steps.size() - 1).time;
    }

    // ---- kept in the game's entry

    public static ArrayList<Macro> read(String text) {
        ArrayList<Macro> macros = new ArrayList<>();
        if (text == null || text.isEmpty()) return macros;
        try {
            JSONArray all = new JSONArray(text);
            for (int i = 0; i < all.length(); i++) {
                Macro macro = read(all.getJSONObject(i));
                if (!macro.isEmpty()) macros.add(macro);
            }
        }
        catch (JSONException e) {}
        return macros;
    }

    private static int within(int value, int most) {
        return Math.max(0, Math.min(most, value));
    }

    private static Macro read(JSONObject from) {
        Macro macro = new Macro();
        macro.name = from.optString("name");
        macro.mode = within(from.optInt("mode"), WHILE);
        macro.rate = Math.max(1, within(from.optInt("rate", 10), 30));
        macro.gap = Math.max(40, within(from.optInt("gap", 100), 2000));
        macro.size = within(from.optInt("size", 1), SIZES.length - 1);
        macro.loop = from.optBoolean("loop");
        macro.x = (float)from.optDouble("x", -1);
        macro.y = (float)from.optDouble("y", -1);
        for (String name : from.optString("keys").split(" ")) {
            Binding binding = binding(name);
            if (binding != Binding.NONE && macro.keys.size() < MOST_KEYS) macro.keys.add(binding);
        }
        int before = 0;
        for (String part : from.optString("steps").split(" ")) {
            String[] fields = part.split(",");
            Binding binding = binding(fields[0]);
            if (fields.length != 3 || binding == Binding.NONE || macro.recorded.size() >= MOST_STEPS) continue;
            try {
                before += Math.max(0, Integer.parseInt(fields[2]));
                macro.recorded.add(new Step(binding, Math.max(-1, Math.min(1, Integer.parseInt(fields[1]) / 100f)), before));
            }
            catch (NumberFormatException e) {}
        }
        return macro;
    }

    private static Binding binding(String name) {
        try {
            return Binding.valueOf(name);
        }
        catch (IllegalArgumentException e) {
            return Binding.NONE;
        }
    }

    /** One line, null when there is nothing to keep. */
    public static String write(List<Macro> macros) {
        JSONArray all = new JSONArray();
        try {
            for (Macro macro : macros) {
                JSONObject to = new JSONObject();
                to.put("name", macro.name.replaceAll("\\s+", " ").trim());
                to.put("mode", macro.mode);
                to.put("rate", macro.rate);
                to.put("gap", macro.gap);
                to.put("size", macro.size);
                to.put("loop", macro.loop);
                to.put("x", (double)macro.x);
                to.put("y", (double)macro.y);
                StringBuilder keys = new StringBuilder(), steps = new StringBuilder();
                for (Binding key : macro.keys) keys.append(keys.length() > 0 ? " " : "").append(key.name());
                int before = 0;
                for (Step step : macro.recorded) {
                    steps.append(steps.length() > 0 ? " " : "").append(step.binding.name()).append(String.format(Locale.ENGLISH, ",%d,%d", Math.round(step.value * 100), step.time - before));
                    before = step.time;
                }
                to.put("keys", keys.toString());
                if (steps.length() > 0) to.put("steps", steps.toString());
                all.put(to);
            }
        }
        catch (JSONException e) {
            return null;
        }
        return all.length() > 0 ? all.toString() : null;
    }

    // ---- playing it by hand

    /** Listens to what the player presses. */
    public static class Recorder {
        private final ArrayList<Step> steps = new ArrayList<>();
        private final java.util.HashMap<Binding, Float> now = new java.util.HashMap<>();
        private long start = -1;

        public void hear(Binding binding, boolean down, float offset, long time) {
            if (binding == Binding.NONE || binding.isMouseMove() || steps.size() >= MOST_STEPS) return;
            float value = down ? 1 : 0;
            if (isStick(binding)) {
                // Both directions of an axis report the same value.
                String name = binding.name();
                binding = name.endsWith("_DOWN") ? Binding.valueOf(name.replace("_DOWN", "_UP")) : name.endsWith("_RIGHT") ? Binding.valueOf(name.replace("_RIGHT", "_LEFT")) : binding;
                value = down ? Math.max(-1, Math.min(1, offset)) : 0;
                if (Math.abs(value) < 0.1f) value = 0;
            }
            Float before = now.get(binding);
            float old = before != null ? before : 0;
            if (value == old || isStick(binding) && value != 0 && old != 0 && Math.abs(value - old) < 0.12f) return;
            now.put(binding, value);
            if (start < 0) start = time;
            steps.add(new Step(binding, value, (int)(time - start)));
        }

        /** Everything heard, with all buttons let go at the end. */
        public ArrayList<Step> finish(long time) {
            int end = steps.isEmpty() ? 0 : (int)Math.min(time - start, steps.get(steps.size() - 1).time + 200);
            for (java.util.Map.Entry<Binding, Float> entry : now.entrySet()) if (entry.getValue() != 0) steps.add(new Step(entry.getKey(), 0, end));
            now.clear();
            return steps;
        }
    }
}
