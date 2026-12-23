package com.winlator.deck;

import android.content.Context;
import android.widget.LinearLayout;

import com.winlator.R;

/** The same gyro controls before the game starts and while it runs. */
public abstract class GyroSection {
    public static LinearLayout build(Context context, GyroSettings settings, Runnable onChange) {
        LinearLayout column = DeckUi.column(context);
        if (!GyroController.isAvailable(context)) {
            column.addView(DeckUi.text(context, context.getString(R.string.deck_gyro_missing), 14, DeckUi.TEXT_DIM, false));
            return column;
        }

        LinearLayout details = DeckUi.column(context);
        Runnable save = () -> {
            settings.save();
            details.setVisibility(settings.mode == GyroSettings.OFF ? android.view.View.GONE : android.view.View.VISIBLE);
            onChange.run();
        };

        String[] modes = strings(context, R.string.deck_off, R.string.deck_gyro_aim, R.string.deck_gyro_always, R.string.deck_gyro_toggle);
        column.addView(DeckUi.chips(context, modes, settings.mode, (index) -> {
            settings.mode = index;
            save.run();
        }), DeckUi.fill(context, 0));
        column.addView(details, DeckUi.fill(context, 0));

        label(details, R.string.deck_gyro_button);
        details.addView(DeckUi.chips(context, new String[]{"L2", "R2", "L1", "R1"}, settings.aimButton, (index) -> {
            settings.aimButton = index;
            save.run();
        }), DeckUi.fill(context, 6));

        label(details, R.string.deck_gyro_target);
        details.addView(DeckUi.chips(context, strings(context, R.string.deck_gyro_stick, R.string.deck_gyro_mouse), settings.target, (index) -> {
            settings.target = index;
            save.run();
        }), DeckUi.fill(context, 6));

        details.addView(DeckUi.stepper(context, context.getString(R.string.deck_gyro_sens_x), settings.sensitivityX, 1, 10, (value) -> {
            settings.sensitivityX = value;
            save.run();
        }), DeckUi.fill(context, 12));
        details.addView(DeckUi.stepper(context, context.getString(R.string.deck_gyro_sens_y), settings.sensitivityY, 1, 10, (value) -> {
            settings.sensitivityY = value;
            save.run();
        }), DeckUi.fill(context, 6));
        details.addView(DeckUi.stepper(context, context.getString(R.string.deck_gyro_smooth), settings.smoothing, 0, 3, (value) -> {
            settings.smoothing = value;
            save.run();
        }), DeckUi.fill(context, 6));
        details.addView(DeckUi.stepper(context, context.getString(R.string.deck_gyro_dead), settings.deadZone, 0, 3, (value) -> {
            settings.deadZone = value;
            save.run();
        }), DeckUi.fill(context, 6));

        label(details, R.string.deck_gyro_invert_x);
        details.addView(DeckUi.chips(context, strings(context, R.string.deck_no, R.string.deck_yes), settings.invertX ? 1 : 0, (index) -> {
            settings.invertX = index == 1;
            save.run();
        }), DeckUi.fill(context, 6));
        label(details, R.string.deck_gyro_invert_y);
        details.addView(DeckUi.chips(context, strings(context, R.string.deck_no, R.string.deck_yes), settings.invertY ? 1 : 0, (index) -> {
            settings.invertY = index == 1;
            save.run();
        }), DeckUi.fill(context, 6));

        details.setVisibility(settings.mode == GyroSettings.OFF ? android.view.View.GONE : android.view.View.VISIBLE);
        return column;
    }

    private static void label(LinearLayout column, int resId) {
        Context context = column.getContext();
        column.addView(DeckUi.text(context, context.getString(resId), 14, DeckUi.TEXT, false), DeckUi.fill(context, 12));
    }

    static String[] strings(Context context, int... ids) {
        String[] result = new String[ids.length];
        for (int i = 0; i < ids.length; i++) result[i] = context.getString(ids[i]);
        return result;
    }
}
