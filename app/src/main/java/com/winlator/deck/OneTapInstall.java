package com.winlator.deck;

import android.graphics.Bitmap;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.winlator.R;
import com.winlator.XServerDisplayActivity;
import com.winlator.container.Container;
import com.winlator.container.Drive;
import com.winlator.container.Shortcut;
import com.winlator.contentdialog.ContentDialog;
import com.winlator.core.AppUtils;
import com.winlator.core.FileUtils;
import com.winlator.win32.PEParser;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Picks a setup, runs it on the open desktop, then finds what it installed and puts that into the library. */
class OneTapInstall {
    interface Host {
        void onChanged();
        void onGameAdded();
    }

    /** Some setups hand over to another process and end at once. */
    private static final int TOO_SOON = 20000;
    private static final int POLL = 2000;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final XServerDisplayActivity activity;
    private final Container container;
    private final DeskBridge bridge;
    private final Host host;
    private final LinearLayout card;
    private final TextView state;
    private GameFinder finder;
    private File setup;
    private long started;
    private boolean searching;

    OneTapInstall(XServerDisplayActivity activity, Container container, DeskBridge bridge, Host host) {
        this.activity = activity;
        this.container = container;
        this.bridge = bridge;
        this.host = host;

        card = new LinearLayout(activity);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setClickable(true);
        int padding = DeckUi.dp(activity, 10);
        card.setPadding(padding, padding, padding, padding);
        card.setBackground(DeckUi.box(activity, 0xf20e0b26, 0xff7a53d6, 18, 1));
        state = DeckUi.text(activity, "", 14, DeckUi.TEXT, true);
        state.setMaxLines(3);
        View done = DeckUi.button(activity, activity.getString(R.string.deck_desk_install_done), true, () -> search(false));
        View cancel = DeckUi.button(activity, "✕", false, this::forget);
        cancel.setContentDescription(activity.getString(R.string.deck_close));
        LinearLayout.LayoutParams params = DeckUi.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
        params.leftMargin = params.rightMargin = padding;
        LinearLayout.LayoutParams gap = DeckUi.lp(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0);
        gap.leftMargin = gap.rightMargin = DeckUi.dp(activity, 6);
        if (DeckUi.isArabic(activity)) {
            card.addView(cancel);
            card.addView(done, gap);
            card.addView(state, params);
        }
        else {
            card.addView(state, params);
            card.addView(done, gap);
            card.addView(cancel);
        }
    }

    View card() {
        return card;
    }

    boolean isBusy() {
        return finder != null;
    }

    void stop() {
        handler.removeCallbacksAndMessages(null);
        executor.shutdown();
    }

    void choose() {
        String last = activity.getSharedPreferences("library", 0).getString("last_setup", AppUtils.DIRECTORY_DOWNLOADS);
        new ExePickerDialog(activity, R.string.deck_desk_choose_setup, new String[]{"exe", "msi"}, new File(last), (file) -> {
            File parent = file.getParentFile();
            if (parent != null && parent.getParentFile() != null) activity.getSharedPreferences("library", 0).edit().putString("last_setup", parent.getParentFile().getPath()).apply();
            run(file);
        }).show();
    }

    private void run(File file) {
        String path = GameStore.toDOSPath(container, file);
        if (path == null) {
            AppUtils.showToast(activity, R.string.deck_add_failed);
            return;
        }
        // A letter that was given just now is not known to Windows yet.
        for (Drive drive : container.drivesIterator()) {
            File link = new File(container.getRootDir(), ".wine/dosdevices/"+drive.letter.toLowerCase(Locale.ENGLISH)+":");
            if (path.startsWith(drive.letter+":") && !link.exists()) FileUtils.symlink(drive.path, link.getPath());
        }
        setup = file;
        executor.execute(() -> {
            GameFinder snapshot = new GameFinder(programFolders(), linkFolders());
            handler.post(() -> {
                finder = snapshot;
                bridge.take("run.done");
                if (!bridge.write("run.txt", path+"\n\n")) {
                    forget();
                    AppUtils.showToast(activity, R.string.deck_desk_install_failed);
                    return;
                }
                bridge.call("/run");
                started = android.os.SystemClock.elapsedRealtime();
                state.setText(activity.getString(R.string.deck_desk_installing, file.getName()));
                handler.removeCallbacksAndMessages(null);
                handler.postDelayed(this::poll, POLL);
                host.onChanged();
            });
        });
    }

    private void poll() {
        if (finder == null) return;
        String answer = bridge.take("run.done");
        if (answer == null) {
            handler.postDelayed(this::poll, POLL);
            return;
        }
        if (answer.equals("failed")) {
            forget();
            AppUtils.showToast(activity, R.string.deck_desk_install_failed);
            return;
        }
        search(android.os.SystemClock.elapsedRealtime() - started < TOO_SOON);
    }

    private void forget() {
        finder = null;
        searching = false;
        handler.removeCallbacksAndMessages(null);
        host.onChanged();
    }

    /** Quietly: when nothing is found the card stays, and its button ends the wait. */
    private void search(boolean quietly) {
        if (finder == null || searching) return;
        searching = true;
        final GameFinder current = finder;
        executor.execute(() -> {
            ArrayList<File> found = current.findNew(null);
            handler.post(() -> {
                searching = false;
                if (current != finder || activity.isFinishing()) return;
                if (found.isEmpty() && quietly) return;
                forget();
                show(found);
            });
        });
    }

    private void show(ArrayList<File> found) {
        DeckDialog dialog = new DeckDialog(activity, activity.getString(found.isEmpty() ? R.string.deck_desk_found_none : R.string.deck_desk_found));
        dialog.body.addView(DeckUi.text(activity, activity.getString(found.isEmpty() ? R.string.deck_desk_found_none_hint : R.string.deck_desk_found_hint), 14, DeckUi.TEXT_DIM, false), DeckUi.fill(activity, 4));
        for (File file : found) dialog.body.addView(row(file, () -> {
            dialog.dismiss();
            name(file);
        }), DeckUi.fill(activity, 8));
        dialog.panel.addView(dialog.buttonRow(
            DeckUi.button(activity, activity.getString(R.string.deck_desk_choose_myself), found.isEmpty(), () -> {
                dialog.dismiss();
                File start = new File(container.getRootDir(), ".wine/drive_c/Program Files (x86)");
                new ExePickerDialog(activity, R.string.deck_add_game, new String[]{"exe", "bat"}, found.isEmpty() ? start : found.get(0).getParentFile(), this::name).show();
            }),
            DeckUi.button(activity, activity.getString(R.string.deck_desk_not_game), false, dialog::dismiss)), DeckUi.fill(activity, 16));
        dialog.show();
    }

    private View row(File file, Runnable action) {
        LinearLayout row = new LinearLayout(activity);
        row.setGravity(Gravity.CENTER_VERTICAL);
        int padding = DeckUi.dp(activity, 10);
        row.setPadding(padding, padding, padding, padding);
        row.setBackground(DeckUi.pressable(activity, DeckUi.box(activity, DeckUi.SURFACE_HIGH, DeckUi.EDGE, 14, 1), DeckUi.box(activity, DeckUi.SURFACE_HIGH, DeckUi.NEON, 14, 2), 14));
        row.setOnClickListener((v) -> action.run());
        ImageView icon = new ImageView(activity);
        icon.setImageResource(R.drawable.taskmgr_process);
        LinearLayout texts = DeckUi.column(activity);
        TextView name = DeckUi.text(activity, file.getName(), 16, DeckUi.TEXT, true);
        name.setTextDirection(View.TEXT_DIRECTION_LTR);
        TextView folder = DeckUi.text(activity, file.getParentFile() != null ? file.getParentFile().getName() : "", 13, DeckUi.TEXT_DIM, false);
        folder.setTextDirection(View.TEXT_DIRECTION_LTR);
        texts.addView(name);
        texts.addView(folder);
        LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(DeckUi.dp(activity, 40), DeckUi.dp(activity, 40));
        LinearLayout.LayoutParams params = DeckUi.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
        params.leftMargin = params.rightMargin = padding;
        boolean arabic = DeckUi.isArabic(activity);
        if (!arabic) row.addView(icon, size);
        row.addView(texts, params);
        if (arabic) row.addView(icon, size);
        executor.execute(() -> {
            try {
                Bitmap bitmap = PEParser.extractIcon(file);
                if (bitmap != null) handler.post(() -> icon.setImageBitmap(bitmap));
            }
            catch (Exception e) {}
        });
        return row;
    }

    private void name(File file) {
        ContentDialog.prompt(activity, R.string.deck_game_name, GameStore.guessName(file), (name) -> executor.execute(() -> {
            File entry = GameStore.addGame(activity, container, file, name);
            handler.post(() -> {
                if (activity.isFinishing()) return;
                AppUtils.showToast(activity, entry != null ? R.string.deck_desk_added : R.string.deck_add_failed);
                if (entry == null) return;
                host.onGameAdded();
                CoverFinder.auto(activity, new Shortcut(container, entry), host::onGameAdded, null);
            });
        }));
    }

    private ArrayList<File> programFolders() {
        File drive = new File(container.getRootDir(), ".wine/drive_c"), user = container.getUserDir();
        LinkedHashSet<File> roots = new LinkedHashSet<>();
        for (String name : new String[]{"", "Program Files", "Program Files (x86)", "Games", "GOG Games"}) roots.add(name.isEmpty() ? drive : new File(drive, name));
        for (String name : new String[]{"AppData/Local", "AppData/Local/Programs", "AppData/Roaming", "Documents", "Desktop"}) roots.add(new File(user, name));
        ArrayList<File> volumes = new ArrayList<>(ExePickerDialog.volumes(activity));
        volumes.add(new File(AppUtils.DIRECTORY_DOWNLOADS));
        for (Drive other : container.drivesIterator()) volumes.add(new File(other.path));
        for (File volume : volumes) {
            roots.add(volume);
            for (String name : new String[]{"Games", "games", "Program Files", "Program Files (x86)", "GOG Games"}) if (new File(volume, name).isDirectory()) roots.add(new File(volume, name));
        }
        if (setup.getParentFile() != null) roots.add(setup.getParentFile());
        return new ArrayList<>(roots);
    }

    private ArrayList<File> linkFolders() {
        File drive = new File(container.getRootDir(), ".wine/drive_c"), user = container.getUserDir();
        return new ArrayList<>(Arrays.asList(new File(user, "Desktop"), new File(drive, "users/Public/Desktop"),
            new File(user, "AppData/Roaming/Microsoft/Windows/Start Menu"), new File(drive, "ProgramData/Microsoft/Windows/Start Menu")));
    }
}
