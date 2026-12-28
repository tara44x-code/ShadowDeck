package com.winlator.deck;

import android.content.Context;

import com.winlator.R;

/** Asked when leaving a game: freeze it or close it, and whether it has saved. */
public class LeaveDialog extends DeckDialog {
    public LeaveDialog(Context context, String name, long lastSave, Runnable freeze, Runnable close) {
        super(context, name);
        long minutes = (System.currentTimeMillis() - lastSave) / 60000;
        String saved = lastSave == 0 ? context.getString(R.string.deck_leave_not_saved)
            : minutes < 1 ? context.getString(R.string.deck_leave_saved_now) : context.getString(R.string.deck_leave_saved, (int)minutes);
        body.addView(DeckUi.text(context, saved, 15, lastSave == 0 ? DeckUi.DANGER : DeckUi.GOOD, true), DeckUi.fill(context, 6));
        body.addView(DeckUi.button(context, "❄  "+context.getString(R.string.deck_freeze), true, () -> {
            dismiss();
            freeze.run();
        }), DeckUi.fill(context, 14));
        body.addView(DeckUi.text(context, context.getString(R.string.deck_freeze_hint), 13, DeckUi.TEXT_DIM, false), DeckUi.fill(context, 6));
        body.addView(DeckUi.button(context, context.getString(R.string.deck_close_game), false, () -> {
            dismiss();
            close.run();
        }), DeckUi.fill(context, 14));
    }
}
