package com.winlator.deck;

import android.content.Context;
import android.graphics.Bitmap;
import android.text.InputType;
import android.view.Gravity;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.winlator.R;
import com.winlator.container.Shortcut;
import com.winlator.core.AppUtils;

/** Search results with thumbnails: tap one and it becomes the permanent cover. */
public class CoverDialog extends DeckDialog {
    private final Shortcut shortcut;
    private final Runnable onChange;
    private final EditText query;
    private final TextView status;
    private final LinearLayout results;

    public CoverDialog(Context context, Shortcut shortcut, Runnable onChange) {
        super(context, context.getString(R.string.deck_cover_search_title));
        this.shortcut = shortcut;
        this.onChange = onChange;

        query = new EditText(context);
        query.setText(shortcut.name);
        query.setTextColor(DeckUi.TEXT);
        query.setTextSize(16);
        query.setSingleLine(true);
        query.setInputType(InputType.TYPE_CLASS_TEXT);
        query.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        query.setBackground(DeckUi.box(context, DeckUi.SURFACE_HIGH, DeckUi.EDGE, 12, 1));
        int padding = DeckUi.dp(context, 12);
        query.setPadding(padding, padding, padding, padding);
        query.setOnEditorActionListener((v, action, event) -> {
            search();
            return true;
        });
        LinearLayout row = new LinearLayout(context);
        row.addView(query, DeckUi.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        LinearLayout.LayoutParams buttonParams = DeckUi.lp(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT, 0);
        buttonParams.leftMargin = DeckUi.dp(context, 8);
        row.addView(DeckUi.button(context, context.getString(R.string.deck_search), true, this::search), buttonParams);
        panel.addView(row, 1);

        status = DeckUi.text(context, "", 14, DeckUi.TEXT_DIM, false);
        body.addView(status, DeckUi.fill(context, 12));
        results = DeckUi.column(context);
        body.addView(results, DeckUi.fill(context, 4));
        search();
    }

    private void search() {
        String text = query.getText().toString().trim();
        if (text.isEmpty()) return;
        status.setText(R.string.deck_searching);
        results.removeAllViews();
        CoverFinder.search(text, (items) -> {
            if (!isShowing()) return;
            results.removeAllViews();
            if (items == null) status.setText(R.string.deck_cover_network_error);
            else if (items.isEmpty()) status.setText(R.string.deck_cover_none);
            else {
                status.setText(R.string.deck_cover_pick);
                for (CoverFinder.Result item : items) addResult(item);
            }
        });
    }

    private void addResult(CoverFinder.Result item) {
        LinearLayout row = new LinearLayout(context);
        row.setGravity(Gravity.CENTER_VERTICAL);
        int padding = DeckUi.dp(context, 8);
        row.setPadding(padding, padding, padding, padding);
        row.setFocusable(true);
        row.setBackground(DeckUi.pressable(context, DeckUi.box(context, DeckUi.SURFACE_HIGH, DeckUi.EDGE, 12, 1), DeckUi.box(context, DeckUi.SURFACE_HIGH, DeckUi.NEON, 12, 2), 12));

        ImageView image = new ImageView(context);
        image.setScaleType(ImageView.ScaleType.CENTER_CROP);
        row.addView(image, new LinearLayout.LayoutParams(DeckUi.dp(context, 138), DeckUi.dp(context, 52)));
        TextView name = DeckUi.text(context, item.name, 15, DeckUi.TEXT, false);
        name.setPadding(DeckUi.dp(context, 12), 0, DeckUi.dp(context, 12), 0);
        row.addView(name, DeckUi.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        CoverFinder.loadThumbnail(item, (bitmap) -> {
            if (bitmap != null) image.setImageBitmap(bitmap);
        });

        row.setOnClickListener((v) -> {
            status.setText(R.string.deck_cover_downloading);
            CoverFinder.loadCover(item, (bitmap) -> save(bitmap));
        });
        results.addView(row, DeckUi.fill(context, 8));
    }

    private void save(Bitmap bitmap) {
        if (bitmap != null && GameStore.saveBitmap(bitmap, GameStore.coverFile(context, shortcut), Bitmap.CompressFormat.JPEG)) {
            onChange.run();
            if (isShowing()) dismiss();
        }
        else if (isShowing()) status.setText(R.string.deck_cover_network_error);
        else AppUtils.showToast(context, R.string.deck_cover_network_error);
    }
}
