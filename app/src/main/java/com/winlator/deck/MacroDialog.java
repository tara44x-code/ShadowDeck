package com.winlator.deck;

import android.content.Context;
import android.text.InputFilter;
import android.text.InputType;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.winlator.R;
import com.winlator.core.AppUtils;
import com.winlator.inputcontrols.Binding;

import java.util.ArrayList;

/** Makes or changes one macro. */
class MacroDialog extends DeckDialog {
    private final Macro macro;
    private final boolean byHand;
    private final LinearLayout details, chosen, palette;
    private final TextView hint, chosenTitle;
    private int source;

    MacroDialog(Context context, Macro macro, boolean fresh, Runnable onSave, Runnable onRemove) {
        super(context, context.getString(fresh ? R.string.deck_macro_new : R.string.deck_macro_edit));
        this.macro = macro;
        byHand = !macro.recorded.isEmpty();

        EditText name = new EditText(context);
        name.setText(macro.name);
        name.setSingleLine(true);
        name.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        name.setFilters(new InputFilter[]{new InputFilter.LengthFilter(10)});
        name.setTextColor(DeckUi.TEXT);
        name.setTextSize(16);
        name.setContentDescription(context.getString(R.string.deck_macro_name));
        name.setBackground(DeckUi.box(context, DeckUi.SURFACE_HIGH, DeckUi.EDGE, 12, 1));
        name.setPadding(DeckUi.dp(context, 14), 0, DeckUi.dp(context, 14), 0);
        name.setMinHeight(DeckUi.dp(context, 46));
        section(R.string.deck_macro_name, 0, name);

        hint = DeckUi.text(context, "", 13, DeckUi.TEXT_DIM, false);
        details = DeckUi.column(context);
        chosen = DeckUi.column(context);
        palette = DeckUi.column(context);
        chosenTitle = DeckUi.text(context, "", 15, DeckUi.NEON, true);
        if (byHand) body.addView(DeckUi.text(context, MacroSection.summary(context, macro), 15, DeckUi.GOOD, true), DeckUi.fill(context, 16));
        else {
            section(R.string.deck_macro_kind, 0, DeckUi.chips(context, GyroSection.strings(context, R.string.deck_macro_while, R.string.deck_macro_rapid, R.string.deck_macro_combo, R.string.deck_macro_hold), (macro.mode + 1) % 4, (index) -> {
                // The one that came last is offered first.
                macro.mode = (index + 3) % 4;
                showDetails();
            }));
            body.addView(hint, DeckUi.fill(context, 6));
            body.addView(chosenTitle, DeckUi.fill(context, 18));
            body.addView(chosen, DeckUi.fill(context, 8));
            body.addView(DeckUi.chips(context, GyroSection.strings(context, R.string.deck_macro_pad, R.string.deck_macro_mouse, R.string.deck_macro_keyboard), 0, (index) -> {
                source = index;
                showPalette();
            }), DeckUi.fill(context, 12));
            body.addView(palette, DeckUi.fill(context, 8));
        }
        body.addView(details, DeckUi.fill(context, 0));
        section(R.string.deck_macro_size, 0, DeckUi.chips(context, GyroSection.strings(context, R.string.deck_size_small, R.string.deck_size_normal, R.string.deck_size_big), macro.size, (index) -> macro.size = index));

        TextView save = DeckUi.button(context, context.getString(R.string.deck_macro_save), true, () -> {
            if (macro.isEmpty()) {
                AppUtils.showToast(context, R.string.deck_macro_empty);
                return;
            }
            String text = name.getText().toString().trim();
            if (!text.isEmpty()) macro.name = text;
            dismiss();
            onSave.run();
        });
        View footer = fresh ? save : buttonRow(save, DeckUi.button(context, context.getString(R.string.deck_macro_remove), false, () -> {
            dismiss();
            onRemove.run();
        }));
        panel.addView(footer, DeckUi.fill(context, 12));
        showDetails();
        if (!byHand) showPalette();
    }

    private int nearest(int[] values, int value) {
        int best = 0;
        for (int i = 1; i < values.length; i++) if (Math.abs(values[i] - value) < Math.abs(values[best] - value)) best = i;
        return best;
    }

    private void showDetails() {
        details.removeAllViews();
        hint.setText(macro.mode == Macro.WHILE ? R.string.deck_macro_while_hint : macro.mode == Macro.RAPID ? R.string.deck_macro_rapid_hint : macro.mode == Macro.COMBO ? R.string.deck_macro_combo_hint : R.string.deck_macro_hold_hint);
        if (macro.mode == Macro.RAPID) {
            String[] names = new String[Macro.RATES.length];
            for (int i = 0; i < names.length; i++) names[i] = context.getString(R.string.deck_macro_per_second, Macro.RATES[i]);
            title(R.string.deck_macro_speed);
            details.addView(DeckUi.chips(context, names, nearest(Macro.RATES, macro.rate), (index) -> macro.rate = Macro.RATES[index]), DeckUi.fill(context, 8));
        }
        else if (macro.mode == Macro.COMBO) {
            if (!byHand) {
                String[] names = new String[Macro.GAPS.length];
                for (int i = 0; i < names.length; i++) names[i] = context.getString(R.string.deck_macro_ms, Macro.GAPS[i]);
                title(R.string.deck_macro_gap);
                details.addView(DeckUi.chips(context, names, nearest(Macro.GAPS, macro.gap), (index) -> macro.gap = Macro.GAPS[index]), DeckUi.fill(context, 8));
            }
            title(R.string.deck_macro_loop);
            details.addView(DeckUi.chips(context, GyroSection.strings(context, R.string.deck_no, R.string.deck_yes), macro.loop ? 1 : 0, (index) -> macro.loop = index == 1), DeckUi.fill(context, 8));
        }
        if (!byHand) showChosen();
    }

    private void title(int resId) {
        details.addView(DeckUi.text(context, context.getString(resId), 15, DeckUi.NEON, true), DeckUi.fill(context, 18));
    }

    private TextView chip(String label, boolean active, Runnable action) {
        TextView chip = DeckUi.text(context, label, 15, active ? 0xfff0e6ff : DeckUi.TEXT, false);
        chip.setGravity(android.view.Gravity.CENTER);
        chip.setMinHeight(DeckUi.dp(context, 42));
        chip.setMinWidth(DeckUi.dp(context, 48));
        chip.setPadding(DeckUi.dp(context, 12), 0, DeckUi.dp(context, 12), 0);
        chip.setBackground(DeckUi.pressable(context, DeckUi.box(context, active ? 0xff3a1c8c : DeckUi.SURFACE_HIGH, active ? DeckUi.NEON : DeckUi.EDGE, 10, 1), DeckUi.box(context, DeckUi.SURFACE_HIGH, DeckUi.NEON, 10, 2), 10));
        chip.setOnClickListener((v) -> action.run());
        return chip;
    }

    private void showChosen() {
        chosen.removeAllViews();
        chosenTitle.setText(macro.mode == Macro.COMBO ? R.string.deck_macro_order : R.string.deck_macro_together);
        if (macro.keys.isEmpty()) {
            chosen.addView(DeckUi.text(context, context.getString(R.string.deck_macro_choose), 14, DeckUi.TEXT_DIM, false));
            return;
        }
        FlowLayout flow = new FlowLayout(context, DeckUi.dp(context, 8));
        for (int i = 0; i < macro.keys.size(); i++) {
            final int index = i;
            TextView chip = chip((macro.mode == Macro.COMBO ? (i + 1)+". " : "")+MacroSection.label(macro.keys.get(i))+"  ✕", true, () -> {
                macro.keys.remove(index);
                showChosen();
            });
            chip.setTextDirection(View.TEXT_DIRECTION_LTR);
            flow.addView(chip, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }
        chosen.addView(flow, DeckUi.fill(context, 0));
    }

    private void showPalette() {
        palette.removeAllViews();
        ArrayList<Binding> offered = new ArrayList<>();
        for (Binding binding : source == 0 ? Binding.gamepadBindingValues() : source == 1 ? Binding.mouseBindingValues() : Binding.keyboardBindingValues()) {
            if (binding != Binding.NONE && !binding.isMouseMove() && binding != Binding.KEY_VOL_UP && binding != Binding.KEY_VOL_DOWN) offered.add(binding);
        }
        FlowLayout flow = new FlowLayout(context, DeckUi.dp(context, 8));
        for (Binding binding : offered) {
            TextView chip = chip(MacroSection.label(binding), false, () -> {
                // Together, a button can only be pressed once.
                if (macro.keys.size() >= Macro.MOST_KEYS || macro.mode != Macro.COMBO && macro.keys.contains(binding)) return;
                macro.keys.add(binding);
                showChosen();
            });
            chip.setTextDirection(View.TEXT_DIRECTION_LTR);
            flow.addView(chip, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }
        palette.addView(flow, DeckUi.fill(context, 0));
    }
}
