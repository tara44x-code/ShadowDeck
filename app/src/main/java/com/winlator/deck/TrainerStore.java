package com.winlator.deck;

import android.content.Context;

import com.winlator.R;
import com.winlator.container.Container;
import com.winlator.container.Shortcut;
import com.winlator.core.AppUtils;
import com.winlator.core.FileUtils;
import com.winlator.core.WineUtils;
import com.winlator.winhandler.WinHandler;

import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.util.ArrayList;
import java.util.List;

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
            if (isDotNet(file) && !hasDotNet(shortcut.container)) AppUtils.showToast(context, R.string.deck_trainer_needs_net);
            onChosen.run();
        }).show();
    }

    /** True when the program's header points at .NET code. */
    static boolean isDotNet(File file) {
        try (RandomAccessFile in = new RandomAccessFile(file, "r")) {
            in.seek(0x3c);
            long pe = Integer.reverseBytes(in.readInt()) & 0xffffffffL;
            in.seek(pe);
            if (in.readInt() != 0x50450000) return false;
            in.seek(pe + 24);
            boolean wide = Short.reverseBytes(in.readShort()) == 0x20b;
            // Data directory 14 is the CLR header.
            in.seek(pe + 24 + (wide ? 112 : 96) + 14 * 8);
            return in.readInt() != 0;
        }
        catch (IOException e) {
            return false;
        }
    }

    private static boolean hasDotNet(Container container) {
        return new File(container.getRootDir(), ".wine/drive_c/windows/mono/mono-2.0/bin").isDirectory();
    }

    private static File syncDir(Container container) {
        return new File(container.getRootDir(), ".wine/drive_c/ShadowDeck");
    }

    /**
     * Box64 keeps running its old translation of code that another process patches. The helper makes it look again,
     * see tools/sdsync. It has to be there before the trainer, to know what the code looked like.
     */
    public static boolean startSync(Context context, Shortcut shortcut, WinHandler winHandler) {
        File dir = syncDir(shortcut.container);
        File program = new File(dir, "sdsync.exe");
        dir.mkdirs();
        new File(dir, "sdsync.exe.log").delete();
        // Replaced by rename: a copy left running by an earlier session must not lose its pages.
        File temp = new File(dir, "sdsync.tmp");
        FileUtils.copy(context, "sdsync.exe", temp);
        if (temp.length() == 0 || !temp.renameTo(program)) return false;
        winHandler.exec("C:\\ShadowDeck\\sdsync.exe", "\""+FileUtils.getName(shortcut.path)+"\"");
        return true;
    }

    public static ArrayList<String> syncLog(Container container) {
        File file = new File(syncDir(container), "sdsync.exe.log");
        return file.isFile() ? FileUtils.readLines(file) : new ArrayList<>();
    }

    /** Patched pages Box64 was told about, or -1 when the helper is not watching. */
    static int countPatches(List<String> log) {
        int count = -1;
        for (String line : log) {
            if (line.startsWith("watching")) count = 0;
            else if (line.startsWith("refreshed") && count >= 0) count++;
        }
        return count;
    }

    /** Null when nothing is chosen. The file itself may have been deleted since. */
    public static File file(Shortcut shortcut) {
        String path = shortcut.getExtra("trainerPath");
        return !path.isEmpty() ? new File(WineUtils.dosToUnixPath(path, shortcut.container)) : null;
    }
}
