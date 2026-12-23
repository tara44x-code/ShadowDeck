package com.winlator.deck;

import android.content.Context;

import com.winlator.R;
import com.winlator.container.Shortcut;
import com.winlator.core.AppUtils;
import com.winlator.core.WineUtils;

import java.io.File;

/** Remembers which trainer belongs to which game. */
public abstract class TrainerStore {
    public static void choose(Context context, Shortcut shortcut, Runnable onChosen) {
        File start = new File(AppUtils.DIRECTORY_DOWNLOADS);
        File current = file(shortcut);
        if (current != null && current.getParentFile() != null && current.getParentFile().isDirectory()) start = current.getParentFile();

        new ExePickerDialog(context, R.string.deck_trainer_pick, new String[]{"exe"}, start, (file) -> {
            String path = GameStore.toDOSPath(shortcut.container, file);
            if (path == null) {
                AppUtils.showToast(context, R.string.deck_add_failed);
                return;
            }
            shortcut.putExtra("trainerPath", path);
            shortcut.saveData();
            onChosen.run();
        }).show();
    }

    /** Null when nothing is chosen. The file itself may have been deleted since. */
    public static File file(Shortcut shortcut) {
        String path = shortcut.getExtra("trainerPath");
        return !path.isEmpty() ? new File(WineUtils.dosToUnixPath(path, shortcut.container)) : null;
    }
}
