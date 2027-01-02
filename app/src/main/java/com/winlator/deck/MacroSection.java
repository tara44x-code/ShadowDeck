package com.winlator.deck;

import android.content.Context;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.winlator.R;
import com.winlator.container.Shortcut;
import com.winlator.inputcontrols.Binding;

import java.util.ArrayList;
import java.util.Locale;

/** The macros of a game: the same list before it starts and while it runs. */
public abstract class MacroSection {
    private static final int MOST = 12;

    /** Only while the game runs. */
    public interface Live {
        void record();
        void arrange();
    }

    public static ArrayList<Macro> load(Shortcut shortcut) {
        return Macro.read(shortcut.getExtra("macros"));
    }

    public static void save(Shortcut shortcut, ArrayList<Macro> macros) {
        shortcut.putExtra("macros", Macro.write(macros));
        shortcut.saveData();
    }

    public static View build(Context context, Shortcut shortcut, Live live, Runnable onChange) {
        LinearLayout column = DeckUi.column(context);
        fill(column, shortcut, live, onChange);
        return column;
    }

    private static void fill(LinearLayout column, Shortcut shortcut, Live live, Runnable onChange) {
        Context context = column.getContext();
        column.removeAllViews();
        ArrayList<Macro> macros = load(shortcut);
        Runnable again = () -> {
            fill(column, shortcut, live, onChange);
            onChange.run();
        };
        for (int i = 0; i < macros.size(); i++) {
            final int index = i;
            TextView row = DeckUi.button(context, macros.get(i).name+"  ·  "+describe(context, macros.get(i)), false, () -> edit(context, shortcut, index, null, again));
            row.setGravity(DeckUi.startGravity(context) | Gravity.CENTER_VERTICAL);
            row.setMaxLines(1);
            row.setEllipsize(android.text.TextUtils.TruncateAt.END);
            column.addView(row, DeckUi.fill(context, i == 0 ? 0 : 6));
        }
        if (macros.size() < MOST) {
            column.addView(DeckUi.button(context, context.getString(R.string.deck_macro_new), false, () -> edit(context, shortcut, -1, null, again)), DeckUi.fill(context, macros.isEmpty() ? 0 : 10));
            if (live != null) column.addView(DeckUi.button(context, context.getString(R.string.deck_macro_record), true, live::record), DeckUi.fill(context, 8));
        }
        if (live != null && !macros.isEmpty()) column.addView(DeckUi.button(context, context.getString(R.string.deck_macro_arrange), false, live::arrange), DeckUi.fill(context, 8));
    }

    static String describe(Context context, Macro macro) {
        if (macro.mode == Macro.RAPID) return context.getString(R.string.deck_macro_rapid)+" "+keys(macro, "+");
        if (macro.mode == Macro.WHILE) return context.getString(R.string.deck_macro_while)+" "+keys(macro, "+");
        if (macro.mode == Macro.HOLD) return context.getString(R.string.deck_macro_hold)+" "+keys(macro, "+");
        if (!macro.recorded.isEmpty()) return summary(context, macro);
        return context.getString(R.string.deck_macro_combo)+" "+keys(macro, " ");
    }

    static String summary(Context context, Macro macro) {
        return context.getString(R.string.deck_macro_recorded, macro.presses(), String.format(Locale.ENGLISH, "%.1f", macro.length() / 1000f));
    }

    private static String keys(Macro macro, String between) {
        StringBuilder text = new StringBuilder("\u2066");
        for (Binding key : macro.keys) text.append(text.length() > 1 ? between : "").append(label(key));
        return text.append('\u2069').toString();
    }

    /** As short as it can be on a button. */
    static String label(Binding binding) {
        String name = binding.toString();
        if (binding.isMouse()) return "🖱 "+name.replace(" BUTTON", "");
        if (binding.isKeyboard()) return name;
        String[] arrows = {"UP", "RIGHT", "DOWN", "LEFT"}, signs = {"↑", "→", "↓", "←"};
        name = name.replace("BUTTON ", "").replace("LEFT THUMB ", "LS ").replace("RIGHT THUMB ", "RS ").replace("DPAD ", "✚");
        for (int i = 0; i < 4; i++) if (name.endsWith(arrows[i])) name = name.substring(0, name.length() - arrows[i].length())+signs[i];
        return name;
    }

    /** index: -1 for a new one. steps: what was just played by hand, or null. */
    static void edit(Context context, Shortcut shortcut, int index, ArrayList<Macro.Step> steps, Runnable onChange) {
        ArrayList<Macro> macros = load(shortcut);
        Macro macro = index >= 0 && index < macros.size() ? macros.get(index) : new Macro();
        boolean fresh = !macros.contains(macro);
        if (fresh) {
            macro.name = "M"+(macros.size() + 1);
            macro.mode = Macro.WHILE;
            // Beside each other in the free upper part of the screen.
            macro.x = 0.32f + 0.09f * (macros.size() % 5);
            macro.y = 0.26f + 0.17f * (macros.size() / 5 % 2);
            if (steps != null) {
                macro.mode = Macro.COMBO;
                macro.recorded.addAll(steps);
            }
        }
        new MacroDialog(context, macro, fresh, () -> {
            if (fresh) macros.add(macro);
            save(shortcut, macros);
            onChange.run();
        }, () -> {
            macros.remove(macro);
            save(shortcut, macros);
            onChange.run();
        }).show();
    }
}
