package com.winlator.deck;

import android.app.Activity;
import android.content.Context;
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

import com.winlator.R;

import java.io.File;
import java.util.ArrayList;
import java.util.Date;

/** The five places of one game side by side, each with its picture and time, the empty ones too. */
class SlotRow {
    interface Chosen {
        /** Zero is the state before the last restoring. */
        void run(int number, File file);
    }

    static View build(Activity activity, File store, boolean withUndo, Chosen chosen) {
        SaveKeeper.adopt(store);
        HorizontalScrollView scroll = new HorizontalScrollView(activity);
        scroll.setHorizontalScrollBarEnabled(false);
        LinearLayout row = new LinearLayout(activity);
        ArrayList<File> files = new ArrayList<>();
        ArrayList<ImageView> images = new ArrayList<>();
        ArrayList<TextView> times = new ArrayList<>();
        File before = withUndo ? SaveKeeper.before(store) : null;
        for (int number = 1; number <= SaveKeeper.SLOTS; number++) {
            int slot = number;
            File file = SaveKeeper.slot(store, number);
            add(activity, row, files, images, times, file, activity.getString(R.string.deck_slot, number), () -> chosen.run(slot, file));
        }
        if (before != null) add(activity, row, files, images, times, before, activity.getString(R.string.deck_saves_before), () -> chosen.run(0, before));
        scroll.addView(row);

        new Thread(() -> {
            for (int i = 0; i < files.size(); i++) {
                byte[] bytes = files.get(i).isFile() ? SaveKeeper.picture(files.get(i)) : null;
                Bitmap bitmap = bytes != null ? BitmapFactory.decodeByteArray(bytes, 0, bytes.length) : null;
                ImageView image = images.get(i);
                TextView time = times.get(i);
                long progress = files.get(i).isFile() ? SaveKeeper.progressTime(files.get(i)) : 0;
                if (progress > 0) activity.runOnUiThread(() -> time.setText(activity.getString(R.string.deck_slot_back_to, format(activity, progress))));
                if (bitmap != null) activity.runOnUiThread(() -> {
                    image.setScaleType(ImageView.ScaleType.CENTER_CROP);
                    image.setAlpha(1f);
                    image.setImageBitmap(bitmap);
                });
            }
        }).start();
        return scroll;
    }

    private static void add(Activity activity, LinearLayout row, ArrayList<File> files, ArrayList<ImageView> images, ArrayList<TextView> times, File file, String title, Runnable action) {
        boolean full = file.isFile();
        LinearLayout card = DeckUi.column(activity);
        int padding = DeckUi.dp(activity, 8);
        card.setPadding(padding, padding, padding, padding);
        card.setBackground(DeckUi.pressable(activity, DeckUi.box(activity, DeckUi.SURFACE_HIGH, DeckUi.EDGE, 14, 1), DeckUi.box(activity, DeckUi.SURFACE_HIGH, DeckUi.NEON, 14, 2), 14));
        card.setFocusable(true);
        ImageView image = picture(activity);
        image.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        image.setImageResource(R.drawable.deck_mark);
        image.setAlpha(full ? 1f : 0.25f);
        files.add(file);
        images.add(image);
        card.addView(image, new LinearLayout.LayoutParams(DeckUi.dp(activity, 160), DeckUi.dp(activity, 100)));
        TextView name = DeckUi.text(activity, title, 14, DeckUi.TEXT, true);
        TextView time = DeckUi.text(activity, full ? format(activity, file.lastModified()) : activity.getString(R.string.deck_slot_empty), 12, DeckUi.TEXT_DIM, false);
        name.setGravity(Gravity.CENTER);
        time.setGravity(Gravity.CENTER);
        time.setMinLines(2);
        times.add(time);
        card.addView(name, DeckUi.fill(activity, 6));
        card.addView(time, DeckUi.fill(activity, 0));
        card.setContentDescription(title);
        card.setOnClickListener((v) -> action.run());
        LinearLayout.LayoutParams params = DeckUi.lp(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0);
        if (row.getChildCount() > 0) params.setMarginStart(DeckUi.dp(activity, 10));
        row.addView(card, params);
    }

    private static String format(Context context, long time) {
        Date date = new Date(time);
        return DateFormat.getMediumDateFormat(context).format(date)+"  "+DateFormat.getTimeFormat(context).format(date);
    }

    static ImageView picture(Context context) {
        ImageView image = new ImageView(context);
        image.setScaleType(ImageView.ScaleType.CENTER_CROP);
        image.setBackground(DeckUi.box(context, 0xff05030f, DeckUi.EDGE, 12, 1));
        float radius = DeckUi.dp(context, 12);
        image.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), radius);
            }
        });
        image.setClipToOutline(true);
        return image;
    }
}
