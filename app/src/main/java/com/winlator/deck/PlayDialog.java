package com.winlator.deck;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.view.Gravity;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.winlator.MainActivity;
import com.winlator.R;
import com.winlator.container.Shortcut;
import com.winlator.contentdialog.ContentDialog;
import com.winlator.core.AppUtils;

import java.io.File;
import java.io.IOException;

/** Asks how to begin: go on where the game was frozen, go back to one of the five places, or simply start. */
public class PlayDialog extends DeckDialog {
    interface Start {
        /** Starts the game, after closing it first when it is still frozen. */
        void run();
    }

    private final MainActivity activity;
    private final Shortcut game;
    private final Start start;

    static boolean isNeeded(MainActivity activity, Shortcut game) {
        if (FrozenGame.is(game) || FrozenGame.isLost(activity, game) || !game.getExtra("crashNote").isEmpty()) return true;
        return GameStore.hasPlaces(activity) && !game.getExtra("askStart").equals("0");
    }

    /** A game chosen on the Windows desktop, after the app has started anew for it. */
    public static void start(MainActivity activity, android.content.Intent intent) {
        String path = intent.getStringExtra("shortcut_path");
        com.winlator.container.Container container = path != null && intent.getBooleanExtra("from_desktop", false) ? new com.winlator.container.ContainerManager(activity).getContainerById(intent.getIntExtra("container_id", 0)) : null;
        Shortcut game = container != null ? new Shortcut(container, new java.io.File(path)) : null;
        if (game != null && isNeeded(activity, game)) new PlayDialog(activity, game, () -> activity.startActivity(intent)).show();
        else activity.startActivity(intent);
    }

    PlayDialog(MainActivity activity, Shortcut game, Start start) {
        super(activity, game.name);
        this.activity = activity;
        this.game = game;
        this.start = start;
        boolean frozen = FrozenGame.is(game), lost = FrozenGame.isLost(activity, game);

        if (lost) {
            note(R.string.deck_frozen_lost);
            FrozenGame.forget(activity);
        }
        String crash = game.getExtra("crashNote");
        if (!crash.isEmpty()) {
            note(crash.equals("auto") ? R.string.deck_crash_auto : R.string.deck_crash_manual);
            game.putExtra("crashNote", null);
            game.saveData();
        }

        if (frozen) {
            Bitmap moment = BitmapFactory.decodeFile(FrozenGame.picture(activity).getPath());
            if (moment != null) {
                ImageView image = SlotRow.picture(activity);
                image.setImageBitmap(moment);
                image.setOnClickListener((v) -> goOn());
                image.setContentDescription(activity.getString(R.string.deck_continue_moment));
                LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(DeckUi.dp(activity, 288), DeckUi.dp(activity, 180));
                params.gravity = Gravity.CENTER_HORIZONTAL;
                params.topMargin = DeckUi.dp(activity, 12);
                body.addView(image, params);
            }
            body.addView(DeckUi.button(activity, "▶  "+activity.getString(R.string.deck_continue_moment), true, this::goOn), DeckUi.fill(activity, 12));
        }
        body.addView(DeckUi.button(activity, activity.getString(frozen ? R.string.deck_start_over : R.string.deck_start_normal), !frozen, () -> {
            dismiss();
            start.run();
        }), DeckUi.fill(activity, 12));

        if (GameStore.hasPlaces(activity)) section(R.string.deck_kept_saves, R.string.deck_kept_saves_hint, SlotRow.build(activity, GameStore.savesFolder(game.name), true, (number, file) -> {
            if (file.isFile()) ContentDialog.confirm(activity, R.string.deck_kept_ask, () -> restore(file));
            else AppUtils.showToast(activity, R.string.deck_slot_how);
        }));
    }

    private void note(int text) {
        TextView view = DeckUi.text(activity, activity.getString(text), 14, DeckUi.TEXT, false);
        int padding = DeckUi.dp(activity, 12);
        view.setPadding(padding, padding, padding, padding);
        view.setBackground(DeckUi.box(activity, DeckUi.SURFACE_HIGH, DeckUi.NEON, 12, 1));
        body.addView(view, DeckUi.fill(activity, 10));
    }

    private void goOn() {
        dismiss();
        FrozenGame.resume(activity);
    }

    private void restore(File file) {
        boolean frozen = FrozenGame.is(game);
        // Another frozen game may hold the same files open.
        if (!frozen && FrozenGame.blocks(activity)) return;
        dismiss();
        activity.preloaderDialog.show(R.string.deck_saves_working);
        // A game still in memory would write its old state over the restored one.
        if (frozen) FrozenGame.stop();
        new Thread(() -> {
            int count = 0;
            try {
                count = GameSession.keeper(game).restore(file);
            }
            catch (IOException e) {}
            boolean done = count > 0;
            activity.runOnUiThread(() -> {
                activity.preloaderDialog.close();
                AppUtils.showToast(activity, done ? R.string.deck_kept_done : R.string.deck_saves_failed);
                if (done) start.run();
                else if (frozen) FrozenGame.finish(activity, null);
            });
        }).start();
    }
}
