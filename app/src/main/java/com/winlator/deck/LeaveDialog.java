package com.winlator.deck;

import android.app.Activity;
import android.widget.FrameLayout;
import android.widget.TextView;

import com.winlator.R;
import com.winlator.contentdialog.ContentDialog;
import com.winlator.core.AppUtils;
import com.winlator.widget.XServerView;

import java.io.File;
import java.io.IOException;

/** Inside a game: fill one of the five places, and when leaving also freeze or close the game. */
public class LeaveDialog extends DeckDialog {
    /** From this age on the player is told how far back a place would lead. */
    private static final int OLD = 5;
    private final Activity activity;
    private final GameSession session;
    private final XServerView view;
    private final File store;
    private final TextView state;
    private final FrameLayout slots;
    private boolean busy;

    /** Without freeze and close it only saves. */
    public LeaveDialog(Activity activity, String name, GameSession session, XServerView view, Runnable freeze, Runnable close) {
        super(activity, name);
        this.activity = activity;
        this.session = session;
        this.view = view;
        store = GameStore.savesFolder(name);
        state = DeckUi.text(activity, activity.getString(R.string.deck_slots_looking), 15, DeckUi.TEXT_DIM, true);
        body.addView(state, DeckUi.fill(activity, 6));
        slots = new FrameLayout(activity);
        if (GameStore.hasPlaces(activity)) {
            section(R.string.deck_slots_save, R.string.deck_slots_save_hint, slots);
            showSlots();
        }

        if (freeze != null) {
            body.addView(DeckUi.button(activity, "❄  "+activity.getString(R.string.deck_freeze), false, () -> {
                if (busy) return;
                dismiss();
                freeze.run();
            }), DeckUi.fill(activity, 16));
            body.addView(DeckUi.text(activity, activity.getString(R.string.deck_freeze_hint), 13, DeckUi.TEXT_DIM, false), DeckUi.fill(activity, 6));
        }
        if (close != null) body.addView(DeckUi.button(activity, activity.getString(R.string.deck_close_game), true, () -> {
            if (busy) return;
            dismiss();
            close.run();
        }), DeckUi.fill(activity, 14));
        showState();
    }

    private void showState() {
        new Thread(() -> {
            long lastSave = session.findLastSave(), minutes = Math.max(0, System.currentTimeMillis() - lastSave) / 60000;
            activity.runOnUiThread(() -> {
                state.setText(lastSave == 0 ? activity.getString(R.string.deck_leave_not_saved)
                    : minutes < 1 ? activity.getString(R.string.deck_leave_saved_now) : activity.getString(R.string.deck_leave_saved, (int)minutes));
                state.setTextColor(lastSave == 0 ? DeckUi.DANGER : DeckUi.GOOD);
            });
        }).start();
    }

    private void showSlots() {
        slots.removeAllViews();
        slots.addView(SlotRow.build(activity, store, false, (number, file) -> {
            if (busy) return;
            ask(number, file.isFile());
        }));
    }

    /** The picture shows this moment, but the game goes on from its own last save. Said before, not found out later. */
    private void ask(int number, boolean full) {
        busy = true;
        new Thread(() -> {
            long lastSave = session.findLastSave(), minutes = Math.max(0, System.currentTimeMillis() - lastSave) / 60000;
            activity.runOnUiThread(() -> {
                busy = false;
                if (!isShowing()) return;
                String warning = lastSave == 0 ? activity.getString(R.string.deck_slot_never_ask) : minutes >= OLD ? activity.getString(R.string.deck_slot_old_ask, (int)minutes) : "";
                if (full) warning += (warning.isEmpty() ? "" : "\n\n")+activity.getString(R.string.deck_slot_replace);
                if (warning.isEmpty()) save(number);
                else ContentDialog.confirm(activity, warning, () -> save(number));
            });
        }).start();
    }

    private void save(int number) {
        if (busy) return;
        busy = true;
        state.setText(R.string.deck_slot_saving);
        state.setTextColor(DeckUi.TEXT);
        GameSession.grab(view, (picture) -> new Thread(() -> {
            int result = R.string.deck_slot_saved;
            try {
                if (session.findLastSave() == 0) result = R.string.deck_slot_saved_old;
                session.save(number, picture);
            }
            catch (SaveKeeper.NoSaves e) {
                result = R.string.deck_slot_nothing;
            }
            catch (IOException | RuntimeException e) {
                result = R.string.deck_slot_failed;
            }
            int message = result;
            activity.runOnUiThread(() -> {
                busy = false;
                AppUtils.showToast(activity, message);
                if (!isShowing()) return;
                showSlots();
                showState();
            });
        }).start());
    }
}
