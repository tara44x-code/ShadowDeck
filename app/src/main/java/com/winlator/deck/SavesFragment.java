package com.winlator.deck;

import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.format.DateFormat;
import android.text.format.Formatter;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.ActionBar;
import androidx.fragment.app.Fragment;

import com.winlator.MainActivity;
import com.winlator.R;
import com.winlator.container.Container;
import com.winlator.container.ContainerManager;
import com.winlator.contentdialog.ContentDialog;
import com.winlator.core.AppUtils;

import java.io.File;
import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.Arrays;
import java.util.Date;
import java.util.HashMap;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Backups of the saves of all games. They lie in Download/ShadowDeck/Saves and survive removing the app. */
public class SavesFragment extends Fragment {
    private static final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler handler = new Handler(Looper.getMainLooper());
    private MainActivity activity;
    private LinearLayout column;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle state) {
        activity = (MainActivity)requireActivity();
        ScrollView scroll = new ScrollView(activity);
        scroll.setBackgroundColor(DeckUi.BACKGROUND);
        column = DeckUi.column(activity);
        int padding = DeckUi.dp(activity, 16);
        column.setPadding(padding, padding, padding, padding * 2);
        scroll.addView(column);
        return scroll;
    }

    @Override
    public void onResume() {
        super.onResume();
        ActionBar actionBar = activity.getSupportActionBar();
        if (actionBar != null) actionBar.setTitle(R.string.deck_saves);
        rebuild();
    }

    static File folder() {
        return new File(AppUtils.DIRECTORY_DOWNLOADS, "ShadowDeck/Saves");
    }

    private void rebuild() {
        if (!isAdded()) return;
        column.removeAllViews();
        column.addView(DeckUi.text(activity, activity.getString(R.string.deck_saves), 17, DeckUi.NEON, true), DeckUi.fill(activity, 0));
        column.addView(DeckUi.text(activity, activity.getString(R.string.deck_saves_hint), 14, DeckUi.TEXT_DIM, false), DeckUi.fill(activity, 2));
        column.addView(DeckUi.button(activity, activity.getString(R.string.deck_saves_now), true, this::backup), DeckUi.fill(activity, 14));

        File[] files = folder().listFiles((file) -> file.isFile() && file.getName().endsWith(".zip"));
        if (files == null || files.length == 0) {
            column.addView(DeckUi.text(activity, activity.getString(R.string.deck_saves_none), 14, DeckUi.TEXT_DIM, false), DeckUi.fill(activity, 18));
            return;
        }
        Arrays.sort(files, (a, b) -> Long.compare(b.lastModified(), a.lastModified()));
        for (File file : files) addCard(file);
    }

    private String title(File file) {
        Date date = new Date(file.lastModified());
        return DateFormat.getMediumDateFormat(activity).format(date)+"  "+DateFormat.getTimeFormat(activity).format(date);
    }

    private void addCard(File file) {
        LinearLayout card = DeckUi.column(activity);
        int padding = DeckUi.dp(activity, 14);
        card.setPadding(padding, padding, padding, padding);
        card.setBackground(DeckUi.box(activity, DeckUi.SURFACE, DeckUi.EDGE, 14, 1));
        card.addView(DeckUi.text(activity, title(file), 16, DeckUi.TEXT, true), DeckUi.fill(activity, 0));
        String detail = Formatter.formatShortFileSize(activity, file.length());
        if (file.getName().startsWith("before-restore")) detail += " · "+activity.getString(R.string.deck_saves_before);
        card.addView(DeckUi.text(activity, detail, 13, DeckUi.TEXT_DIM, false), DeckUi.fill(activity, 2));

        LinearLayout row = new LinearLayout(activity);
        View restore = DeckUi.button(activity, activity.getString(R.string.deck_saves_restore), true, () -> ContentDialog.confirm(activity, R.string.deck_saves_restore_ask, () -> restore(file)));
        View delete = DeckUi.button(activity, activity.getString(R.string.deck_saves_delete), false, () -> ContentDialog.confirm(activity, R.string.deck_saves_delete_ask, () -> {
            file.delete();
            rebuild();
        }));
        boolean arabic = DeckUi.isArabic(activity);
        LinearLayout.LayoutParams first = DeckUi.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1), second = DeckUi.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
        second.leftMargin = DeckUi.dp(activity, 8);
        row.addView(arabic ? delete : restore, first);
        row.addView(arabic ? restore : delete, second);
        card.addView(row, DeckUi.fill(activity, 10));
        column.addView(card, DeckUi.fill(activity, 12));
    }

    private static HashMap<Integer, File> drives(ContainerManager manager) {
        HashMap<Integer, File> drives = new HashMap<>();
        for (Container container : manager.getContainers()) drives.put(container.id, new File(container.getRootDir(), ".wine/drive_c"));
        return drives;
    }

    private static File newFile(String prefix) {
        return new File(folder(), prefix+"-"+new SimpleDateFormat("yyyy-MM-dd-HHmmss", Locale.ENGLISH).format(new Date())+".zip");
    }

    private void backup() {
        activity.preloaderDialog.show(R.string.deck_saves_working);
        HashMap<Integer, File> drives = drives(new ContainerManager(activity));
        executor.execute(() -> {
            String message;
            try {
                SaveBackup.Result result = SaveBackup.write(drives, newFile("saves"));
                message = result.files == 0 ? activity.getString(R.string.deck_saves_nothing) : activity.getString(R.string.deck_saves_done, result.files);
                if (result.skipped > 0) message += "\n"+activity.getString(R.string.deck_saves_skipped, result.skipped);
            }
            catch (IOException e) {
                message = activity.getString(R.string.deck_saves_failed);
            }
            finish(message);
        });
    }

    private void restore(File file) {
        ContainerManager manager = new ContainerManager(activity);
        GameStore.withContainer(activity, manager, (container) -> {
            if (container == null) {
                AppUtils.showToast(activity, R.string.deck_saves_failed);
                return;
            }
            activity.preloaderDialog.show(R.string.deck_saves_working);
            HashMap<Integer, File> drives = drives(manager);
            File fallback = new File(container.getRootDir(), ".wine/drive_c");
            executor.execute(() -> {
                String message;
                try {
                    // The way back, in case this was the wrong backup.
                    SaveBackup.write(drives, newFile("before-restore"));
                    message = activity.getString(R.string.deck_saves_restored, SaveBackup.restore(file, drives, fallback));
                }
                catch (IOException e) {
                    message = activity.getString(R.string.deck_saves_failed);
                }
                finish(message);
            });
        });
    }

    private void finish(String message) {
        handler.post(() -> {
            activity.preloaderDialog.close();
            if (!isAdded()) return;
            AppUtils.showToast(activity, message);
            rebuild();
        });
    }
}
