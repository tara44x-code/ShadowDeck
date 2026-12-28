package com.winlator.deck;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Outline;
import android.text.format.DateFormat;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.widget.HorizontalScrollView;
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
import java.util.ArrayList;
import java.util.Date;
import java.util.List;

/** Asks how to begin: go on where the game was frozen, go back to one of the last saves, or simply start. */
class PlayDialog extends DeckDialog {
    interface Start {
        /** Starts the game, after closing it first when it is still frozen. */
        void run();
    }

    private final MainActivity activity;
    private final Shortcut game;
    private final Start start;

    static boolean isNeeded(MainActivity activity, Shortcut game) {
        if (FrozenGame.is(game) || FrozenGame.isLost(activity, game) || !game.getExtra("crashNote").isEmpty()) return true;
        File store = GameStore.savesFolder(game.name);
        return !game.getExtra("askStart").equals("0") && (!SaveKeeper.list(store).isEmpty() || SaveKeeper.before(store) != null);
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
                ImageView image = picture();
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

        List<File> saves = new ArrayList<>(SaveKeeper.list(GameStore.savesFolder(game.name)));
        File before = SaveKeeper.before(GameStore.savesFolder(game.name));
        if (before != null) saves.add(before);
        if (!saves.isEmpty()) section(R.string.deck_kept_saves, R.string.deck_kept_saves_hint, saves(saves, before));
    }

    private void note(int text) {
        TextView view = DeckUi.text(activity, activity.getString(text), 14, DeckUi.TEXT, false);
        int padding = DeckUi.dp(activity, 12);
        view.setPadding(padding, padding, padding, padding);
        view.setBackground(DeckUi.box(activity, DeckUi.SURFACE_HIGH, DeckUi.NEON, 12, 1));
        body.addView(view, DeckUi.fill(activity, 10));
    }

    private ImageView picture() {
        ImageView image = new ImageView(activity);
        image.setScaleType(ImageView.ScaleType.CENTER_CROP);
        image.setBackground(DeckUi.box(activity, 0xff05030f, DeckUi.EDGE, 12, 1));
        float radius = DeckUi.dp(activity, 12);
        image.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), radius);
            }
        });
        image.setClipToOutline(true);
        return image;
    }

    private void goOn() {
        dismiss();
        FrozenGame.resume(activity);
    }

    private View saves(List<File> files, File before) {
        HorizontalScrollView scroll = new HorizontalScrollView(activity);
        scroll.setHorizontalScrollBarEnabled(false);
        LinearLayout row = new LinearLayout(activity);
        ArrayList<ImageView> images = new ArrayList<>();
        for (int i = 0; i < files.size(); i++) {
            File file = files.get(i);
            LinearLayout card = DeckUi.column(activity);
            int padding = DeckUi.dp(activity, 8);
            card.setPadding(padding, padding, padding, padding);
            card.setBackground(DeckUi.pressable(activity, DeckUi.box(activity, DeckUi.SURFACE_HIGH, DeckUi.EDGE, 14, 1), DeckUi.box(activity, DeckUi.SURFACE_HIGH, DeckUi.NEON, 14, 2), 14));
            card.setFocusable(true);
            ImageView image = picture();
            images.add(image);
            card.addView(image, new LinearLayout.LayoutParams(DeckUi.dp(activity, 176), DeckUi.dp(activity, 110)));
            Date date = new Date(file.lastModified());
            TextView day = DeckUi.text(activity, file.equals(before) ? activity.getString(R.string.deck_saves_before) : DateFormat.getMediumDateFormat(activity).format(date), 13, DeckUi.TEXT, true);
            TextView time = DeckUi.text(activity, DateFormat.getTimeFormat(activity).format(date), 13, DeckUi.TEXT_DIM, false);
            day.setGravity(Gravity.CENTER);
            time.setGravity(Gravity.CENTER);
            card.addView(day, DeckUi.fill(activity, 6));
            card.addView(time, DeckUi.fill(activity, 0));
            card.setContentDescription(activity.getString(R.string.deck_kept_save, i + 1));
            card.setOnClickListener((v) -> ContentDialog.confirm(activity, R.string.deck_kept_ask, () -> restore(file)));
            LinearLayout.LayoutParams params = DeckUi.lp(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0);
            if (i > 0) params.leftMargin = DeckUi.dp(activity, 10);
            row.addView(card, params);
        }
        scroll.addView(row);
        new Thread(() -> {
            for (int i = 0; i < files.size(); i++) {
                byte[] bytes = SaveKeeper.picture(files.get(i));
                Bitmap bitmap = bytes != null ? BitmapFactory.decodeByteArray(bytes, 0, bytes.length) : null;
                ImageView image = images.get(i);
                activity.runOnUiThread(() -> {
                    if (bitmap != null) image.setImageBitmap(bitmap);
                    else {
                        image.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
                        image.setImageResource(R.drawable.deck_mark);
                    }
                });
            }
        }).start();
        return scroll;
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
