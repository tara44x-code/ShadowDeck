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
import java.nio.file.Files;
import java.util.Locale;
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

    /** 64-bit program. */
    public static boolean isWide(File file) {
        try (RandomAccessFile in = new RandomAccessFile(file, "r")) {
            in.seek(0x3c);
            long pe = Integer.reverseBytes(in.readInt()) & 0xffffffffL;
            in.seek(pe + 24);
            return Short.reverseBytes(in.readShort()) == 0x20b;
        }
        catch (IOException e) {
            return false;
        }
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

    /** Null when this build carries no helper. */
    private static String helper(Context context, Container container) {
        File dir = syncDir(container);
        File program = new File(dir, "sdsync.exe");
        dir.mkdirs();
        // Replaced by rename: a copy left running by an earlier session must not lose its pages.
        File temp = new File(dir, "sdsync.tmp");
        FileUtils.copy(context, "sdsync.exe", temp);
        if (temp.length() == 0 || !temp.renameTo(program)) return null;
        return "C:\\ShadowDeck\\sdsync.exe";
    }

    /**
     * Box64 keeps running its old translation of code that another process patches. The helper makes it look again,
     * see tools/sdsync. It notes down the code first, then starts the trainer, then puts the game back in front.
     */
    public static boolean startWithTrainer(Context context, Shortcut shortcut, String trainerPath, WinHandler winHandler) {
        File log = new File(syncDir(shortcut.container), "sdsync.exe.log");
        String program = helper(context, shortcut.container);
        String folder = trainerPath.substring(0, trainerPath.lastIndexOf('\\'));
        String start = readableCopy(shortcut, trainerPath);
        // The folder it lies in comes second: a copy still has to find what belongs to it.
        if (program == null || !FileUtils.writeString(new File(log.getParentFile(), "trainer.txt"), start+"\n"+(folder.endsWith(":") ? folder+"\\" : folder))) return false;
        winHandler.exec(program, "\""+FileUtils.getName(shortcut.path)+"\"");
        return true;
    }

    /** Mono cannot read protected .NET trainers as they are, see NetFlow. The original file stays untouched. */
    private static String readableCopy(Shortcut shortcut, String trainerPath) {
        File trainer = file(shortcut);
        if (trainer == null || trainer.length() > 64 << 20 || !isDotNet(trainer)) return trainerPath;
        File copy = new File(syncDir(shortcut.container), "net/"+trainer.getName());
        try {
            byte[] changed = NetFlow.straighten(Files.readAllBytes(trainer.toPath()));
            if (changed == null) return trainerPath;
            FileUtils.delete(copy.getParentFile());
            copy.getParentFile().mkdirs();
            Files.write(copy.toPath(), changed);
            // Libraries and settings of its own lie beside it. A game's folder holds far more than that.
            File[] parts = trainer.getParentFile().listFiles((dir, name) -> name.toLowerCase(Locale.ENGLISH).endsWith(".dll") || name.equalsIgnoreCase(trainer.getName()+".config"));
            if (parts != null && parts.length <= 8) for (File part : parts) if (part.length() < 32 << 20) Files.copy(part.toPath(), new File(copy.getParentFile(), part.getName()).toPath());
            return "C:\\ShadowDeck\\net\\"+trainer.getName();
        }
        catch (IOException e) {
            return trainerPath;
        }
    }

    /** Why the trainer cannot be seen, or null when it is fine or still starting. */
    static String describeTrouble(Context context, Container container) {
        String trouble = null;
        for (String line : syncLog(container)) {
            if (line.startsWith("trainer started")) trouble = null;
            else if (line.startsWith("error trainer closed")) trouble = context.getString(R.string.deck_trainer_closed);
            else if (line.startsWith("error trainer did not start")) trouble = context.getString(R.string.deck_trainer_no_start);
            else if (line.startsWith("error game")) trouble = context.getString(R.string.deck_trainer_no_game);
        }
        return trouble;
    }

    /** A full screen game minimises itself when it loses the focus, and only a real restore brings it back. */
    public static void bringToFront(Context context, Container container, String programName, WinHandler winHandler) {
        String program = helper(context, container);
        if (program != null) winHandler.exec(program, "/front \""+programName+"\"");
        else winHandler.bringToFront(programName);
    }

    public static void bringToFront(Context context, Container container, String className, long handle, WinHandler winHandler) {
        String program = handle != 0 && container != null ? helper(context, container) : null;
        if (program != null) winHandler.exec(program, "/window 0x"+Long.toHexString(handle));
        else winHandler.bringToFront(className, handle);
    }

    public static void clearLog(Container container) {
        new File(syncDir(container), "sdsync.exe.log").delete();
    }

    public static int countStarts(List<String> log) {
        int count = 0;
        for (String line : log) if (line.startsWith("trainer started")) count++;
        return count;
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

    static int countAnswers(List<String> log) {
        int count = 0;
        for (String line : log) if (line.startsWith("refreshed") || line.startsWith("key ")) count++;
        return count;
    }

    /** What became of the last trainer key: its name first, then "+" when the game got the change, "-" when nothing changed. */
    static String[] lastKey(List<String> log) {
        for (int i = log.size() - 1; i >= 0; i--) {
            String line = log.get(i);
            int at = line.lastIndexOf(", key ");
            if (line.startsWith("refreshed") && at > 0) {
                String name = line.substring(at + 6).split(" ")[0];
                boolean delivered = line.contains("written by the game") || !line.contains(", 0 ok");
                return new String[]{name, delivered ? "+" : "!"};
            }
            if (line.startsWith("key ") && line.contains(": ")) return new String[]{line.substring(4, line.indexOf(": ")), "-"};
        }
        return null;
    }

    /** One line for the player, or null when no key was pressed yet. */
    static String describeLastKey(Context context, Container container) {
        String[] last = lastKey(syncLog(container));
        if (last == null || last[0].equals("-")) return null;
        return context.getString(last[1].equals("+") ? R.string.deck_trainer_key_arrived : last[1].equals("!") ? R.string.deck_trainer_key_lost : R.string.deck_trainer_key_nothing, last[0]);
    }

    /** Kept even when the error log is off, so that a trainer problem can always be looked into. */
    public static void saveReport(Shortcut shortcut) {
        if (shortcut == null) return;
        ArrayList<String> lines = syncLog(shortcut.container);
        if (lines.isEmpty()) return;
        lines.add(0, shortcut.name+" | "+shortcut.path);
        lines.add(1, "Trainer: "+shortcut.getExtra("trainerPath")+" | Box64: "+GameFixes.box64Preset(shortcut));
        File file = new File(GameStore.userDir("Logs"), shortcut.name+".trainer.txt");
        file.getParentFile().mkdirs();
        FileUtils.writeString(file, String.join("\n", lines)+"\n");
    }

    /** Null when nothing is chosen. The file itself may have been deleted since. */
    public static File file(Shortcut shortcut) {
        String path = shortcut.getExtra("trainerPath");
        return !path.isEmpty() ? new File(WineUtils.dosToUnixPath(path, shortcut.container)) : null;
    }
}
