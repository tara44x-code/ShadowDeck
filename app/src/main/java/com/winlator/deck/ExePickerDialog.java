package com.winlator.deck;

import android.content.Context;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.winlator.R;
import com.winlator.core.AppUtils;
import com.winlator.core.Callback;
import com.winlator.core.FileUtils;
import com.winlator.core.StringUtils;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Locale;

/** Folder browser that only shows folders and Windows programs. */
public class ExePickerDialog extends DeckDialog {
    private final Callback<File> onPick;
    private final TextView pathView;
    private final LinearLayout list;
    private final String[] extensions;
    private File current;

    public ExePickerDialog(Context context, int titleResId, String[] extensions, File start, Callback<File> onPick) {
        super(context, context.getString(titleResId));
        this.onPick = onPick;
        this.extensions = extensions;

        LinearLayout roots = new LinearLayout(context);
        ArrayList<File> volumes = volumes(context);
        String[] labels = new String[volumes.size() + 1];
        labels[0] = context.getString(R.string.downloads);
        for (int i = 0; i < volumes.size(); i++) labels[i + 1] = i == 0 ? context.getString(R.string.internal_storage) : context.getString(R.string.deck_external_storage, volumes.get(i).getName());
        View chips = DeckUi.chips(context, labels, start.getPath().startsWith(AppUtils.DIRECTORY_DOWNLOADS) ? 0 : -1, (index) -> open(index == 0 ? new File(AppUtils.DIRECTORY_DOWNLOADS) : volumes.get(index - 1)));
        roots.addView(chips, DeckUi.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0));
        panel.addView(roots, 1);

        pathView = DeckUi.text(context, "", 13, DeckUi.TEXT_DIM, false);
        pathView.setTextDirection(View.TEXT_DIRECTION_LTR);
        panel.addView(pathView, 2, DeckUi.fill(context, 10));

        list = DeckUi.column(context);
        body.addView(list, DeckUi.fill(context, 6));
        open(start.isDirectory() ? start : new File(AppUtils.DIRECTORY_DOWNLOADS));
    }

    static ArrayList<File> volumes(Context context) {
        ArrayList<File> result = new ArrayList<>();
        result.add(new File(GameStore.STORAGE_ROOT));
        for (File dir : context.getExternalFilesDirs(null)) {
            if (dir == null) continue;
            String root = GameStore.volumeRoot(dir.getPath());
            if (root != null && !root.equals("/storage/emulated")) result.add(new File(root));
        }
        return result;
    }

    private boolean isRoot(File dir) {
        for (File volume : volumes(context)) if (volume.equals(dir)) return true;
        return false;
    }

    private boolean accepts(File file) {
        return Arrays.asList(extensions).contains(FileUtils.getExtension(file.getName()).toLowerCase(Locale.ENGLISH));
    }

    private void open(File dir) {
        current = dir;
        pathView.setText(dir.getPath());
        list.removeAllViews();
        scroll.scrollTo(0, 0);

        if (!isRoot(dir) && dir.getParentFile() != null) row("↑", context.getString(R.string.deck_parent_folder), "", () -> open(dir.getParentFile()));

        File[] files = dir.listFiles((file) -> !file.getName().startsWith(".") && (file.isDirectory() || accepts(file)));
        if (files == null || files.length == 0) {
            TextView empty = DeckUi.text(context, context.getString(files == null ? R.string.deck_folder_unreadable : R.string.deck_folder_empty), 15, DeckUi.TEXT_DIM, false);
            empty.setPadding(0, DeckUi.dp(context, 18), 0, DeckUi.dp(context, 18));
            list.addView(empty);
            return;
        }

        Arrays.sort(files, (a, b) -> {
            int value = Boolean.compare(b.isDirectory(), a.isDirectory());
            return value != 0 ? value : a.getName().compareToIgnoreCase(b.getName());
        });
        for (File file : files) {
            if (file.isDirectory()) {
                row("📁", file.getName(), "", () -> open(file));
            }
            else row("▶", file.getName(), StringUtils.formatBytes(file.length()), () -> {
                dismiss();
                onPick.call(file);
            });
        }
    }

    private void row(String symbol, String name, String detail, Runnable action) {
        LinearLayout row = new LinearLayout(context);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(DeckUi.dp(context, 50));
        int padding = DeckUi.dp(context, 10);
        row.setPadding(padding, 0, padding, 0);
        row.setFocusable(true);
        row.setBackground(DeckUi.pressable(context, DeckUi.box(context, 0, 0, 10, 0), DeckUi.box(context, DeckUi.SURFACE_HIGH, DeckUi.NEON, 10, 1.5f), 10));
        row.setOnClickListener((v) -> action.run());

        TextView icon = DeckUi.text(context, symbol, 16, DeckUi.NEON, false);
        icon.setGravity(Gravity.CENTER);
        TextView title = DeckUi.text(context, name, 16, DeckUi.TEXT, false);
        title.setMaxLines(2);
        title.setPadding(padding, 0, padding, 0);
        TextView size = DeckUi.text(context, detail, 13, DeckUi.TEXT_DIM, false);

        LinearLayout.LayoutParams iconParams = new LinearLayout.LayoutParams(DeckUi.dp(context, 32), ViewGroup.LayoutParams.WRAP_CONTENT);
        LinearLayout.LayoutParams titleParams = DeckUi.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
        if (DeckUi.isArabic(context)) {
            row.addView(size);
            row.addView(title, titleParams);
            row.addView(icon, iconParams);
        }
        else {
            row.addView(icon, iconParams);
            row.addView(title, titleParams);
            row.addView(size);
        }
        list.addView(row, DeckUi.fill(context, 2));
    }

    @Override
    public void onBackPressed() {
        if (current != null && !isRoot(current) && current.getParentFile() != null) open(current.getParentFile());
        else super.onBackPressed();
    }
}
