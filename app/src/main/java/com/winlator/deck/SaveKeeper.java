package com.winlator.deck;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.zip.CRC32;
import java.util.zip.Deflater;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

/**
 * Watches which files one game writes while it runs and keeps the last few states of exactly those, each with a
 * picture of the moment. Other games share the same Windows folders, so nothing else may be put back with them.
 */
public class SaveKeeper {
    public static final int KEPT = 5;
    public static final String PICTURE = "picture.jpg";
    private static final String BEFORE = "before-restore.zip", GAME = "game/";
    private static final long LARGEST_FILE = 64L * 1024 * 1024;
    private static final int GAME_ENTRIES = 3000, GAME_DEPTH = 3, NOISY = 5;
    private final File drive, gameFolder, store;
    private final TreeSet<String> written = new TreeSet<>();
    private final HashMap<String, Integer> inARow = new HashMap<>();
    private Map<String, long[]> last;

    /** The drive is the environment's drive_c, the store is this game's own folder for its backups. */
    public SaveKeeper(File drive, File gameFolder, File store) {
        this.drive = drive;
        this.gameFolder = gameFolder;
        this.store = store;
    }

    /** Remembers how everything looks before the game writes anything. */
    public void start() {
        last = scan();
    }

    /** True when something that looks like a save was written since the last call. */
    public boolean poll() {
        Map<String, long[]> now = scan();
        boolean saved = false;
        for (Map.Entry<String, long[]> entry : now.entrySet()) {
            String name = entry.getKey();
            if (Arrays.equals(entry.getValue(), last.get(name))) {
                inARow.remove(name);
                continue;
            }
            written.add(name);
            int count = inARow.merge(name, 1, Integer::sum);
            // What changes all the time is a journal, not a save.
            if (count < NOISY && !isSettings(name)) saved = true;
        }
        last = now;
        return saved;
    }

    private static boolean isSettings(String path) {
        String name = path.substring(path.lastIndexOf('/') + 1).toLowerCase(Locale.ROOT);
        if (name.endsWith(".ini") || name.endsWith(".cfg") || name.endsWith(".txt") || name.endsWith(".conf")) return true;
        for (String word : new String[]{"config", "setting", "option", "graphics"}) if (name.contains(word)) return true;
        return false;
    }

    private Map<String, long[]> scan() {
        TreeMap<String, long[]> found = new TreeMap<>();
        for (String place : SaveBackup.PLACES) scan(new File(drive, place), place, found);
        if (gameFolder != null) scanGame(gameFolder, "game", false, 0, new int[1], found);
        return found;
    }

    private static void scan(File folder, String name, Map<String, long[]> found) {
        File[] files = folder.listFiles();
        if (files == null) return;
        for (File file : files) {
            String lower = file.getName().toLowerCase(Locale.ROOT);
            if (Files.isSymbolicLink(file.toPath())) continue;
            if (file.isDirectory()) {
                if (!SaveBackup.SKIPPED_FOLDERS.contains(lower)) scan(file, name+"/"+file.getName(), found);
            }
            else if (!SaveBackup.isSkipped(lower) && file.length() <= LARGEST_FILE) found.put(name+"/"+file.getName(), new long[]{file.lastModified(), file.length()});
        }
    }

    /** Older games save beside their own files. Only what calls itself a save is taken from there. */
    private static void scanGame(File folder, String name, boolean inSaves, int depth, int[] seen, Map<String, long[]> found) {
        File[] files = depth > GAME_DEPTH || seen[0] > GAME_ENTRIES ? null : folder.listFiles();
        if (files == null) return;
        seen[0] += files.length;
        for (File file : files) {
            String path = name+"/"+file.getName();
            boolean saves = inSaves || isSaveFolder(file.getName());
            // Names with an ending are files. Asking for each would be slow in a large game folder.
            if (file.getName().lastIndexOf('.') < 1 && file.isDirectory()) scanGame(file, path, saves, depth + 1, seen, found);
            else if (isGameSave(path) && file.isFile() && file.length() <= LARGEST_FILE) found.put(path, new long[]{file.lastModified(), file.length()});
        }
    }

    private static boolean isSaveFolder(String name) {
        String lower = name.toLowerCase(Locale.ROOT);
        return lower.startsWith("save") || lower.endsWith("saves") || lower.contains("savegame") || lower.contains("savedata") || lower.contains("saved");
    }

    /** The path starts with "game/". */
    static boolean isGameSave(String path) {
        String[] parts = path.split("/");
        String file = parts[parts.length - 1].toLowerCase(Locale.ROOT);
        if (parts.length < 2 || SaveBackup.isSkipped(file)) return false;
        for (int i = 1; i < parts.length - 1; i++) if (isSaveFolder(parts[i])) return true;
        return file.endsWith(".sav") || file.endsWith(".save") || file.endsWith(".sl2");
    }

    private File locate(String name) {
        return name.startsWith(GAME) ? gameFolder != null ? new File(gameFolder, name.substring(GAME.length())) : null : new File(drive, name);
    }

    public boolean hasWritten() {
        return !written.isEmpty();
    }

    /** One more state. Null when nothing was written, or when it is the same as the newest one. */
    public File pack(byte[] picture, long time) throws IOException {
        TreeSet<String> names = new TreeSet<>(written);
        List<File> before = list(store);
        // What the game wrote on other days belongs to its saves as well.
        if (!before.isEmpty()) names.addAll(names(before.get(0)));
        if (written.isEmpty()) return null;
        File zip = new File(store, new SimpleDateFormat("yyyy-MM-dd-HHmmss", Locale.ENGLISH).format(new Date(time))+".zip");
        String sum = write(names, picture, zip, before.isEmpty() ? null : comment(before.get(0)));
        if (sum == null) return null;
        zip.setLastModified(time);
        List<File> all = list(store);
        for (int i = KEPT; i < all.size(); i++) all.get(i).delete();
        return zip;
    }

    private String write(TreeSet<String> names, byte[] picture, File zip, String same) throws IOException {
        if (!store.isDirectory() && !store.mkdirs()) throw new IOException("No folder");
        File part = new File(zip.getPath()+".part");
        CRC32 sum = new CRC32();
        int count = 0;
        try {
            try (ZipOutputStream out = new ZipOutputStream(new BufferedOutputStream(new FileOutputStream(part), 1 << 16))) {
                out.setLevel(Deflater.BEST_SPEED);
                if (picture != null) {
                    out.putNextEntry(new ZipEntry(PICTURE));
                    out.write(picture);
                    out.closeEntry();
                }
                byte[] buffer = new byte[1 << 16];
                for (String name : names) {
                    File file = locate(name);
                    if (file == null || !file.isFile()) continue;
                    ZipEntry entry = new ZipEntry(name);
                    entry.setTime(file.lastModified());
                    try (InputStream in = new FileInputStream(file)) {
                        out.putNextEntry(entry);
                        sum.update(name.getBytes("UTF-8"));
                        for (int read; (read = in.read(buffer)) > 0; ) {
                            out.write(buffer, 0, read);
                            sum.update(buffer, 0, read);
                        }
                    }
                    out.closeEntry();
                    count++;
                }
                if (count == 0 && picture == null) out.putNextEntry(new ZipEntry("empty"));
                out.setComment(Long.toHexString(sum.getValue()));
            }
            String result = Long.toHexString(sum.getValue());
            if (count == 0 || result.equals(same)) return null;
            if (!part.renameTo(zip)) throw new IOException("Rename failed");
            return result;
        }
        finally {
            part.delete();
        }
    }

    private static String comment(File zip) {
        try (ZipFile archive = new ZipFile(zip)) {
            return archive.getComment();
        }
        catch (IOException e) {
            return null;
        }
    }

    private static List<String> names(File zip) {
        ArrayList<String> names = new ArrayList<>();
        try (ZipFile archive = new ZipFile(zip)) {
            for (ZipEntry entry : Collections.list(archive.entries())) if (isValid(entry.getName())) names.add(entry.getName());
        }
        catch (IOException e) {}
        return names;
    }

    private static boolean isValid(String name) {
        if (name.contains("../") || name.contains("\\") || name.endsWith("/")) return false;
        return name.startsWith(GAME) ? isGameSave(name) : SaveBackup.isPlace(name);
    }

    /** Newest first. */
    public static List<File> list(File store) {
        File[] files = store.listFiles((file) -> file.getName().matches("\\d{4}-\\d\\d-\\d\\d-\\d{6}\\.zip"));
        if (files == null) return new ArrayList<>();
        Arrays.sort(files, (a, b) -> b.getName().compareTo(a.getName()));
        return new ArrayList<>(Arrays.asList(files));
    }

    /** How the saves were before the last restoring, or null. */
    public static File before(File store) {
        File file = new File(store, BEFORE);
        return file.isFile() ? file : null;
    }

    public static byte[] picture(File zip) {
        try (ZipFile archive = new ZipFile(zip)) {
            ZipEntry entry = archive.getEntry(PICTURE);
            if (entry == null) return null;
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            try (InputStream in = archive.getInputStream(entry)) {
                byte[] buffer = new byte[1 << 14];
                for (int read; (read = in.read(buffer)) > 0 && out.size() < 4 << 20; ) out.write(buffer, 0, read);
            }
            return out.toByteArray();
        }
        catch (IOException e) {
            return null;
        }
    }

    /** Puts one state back. What it replaces is kept, so that a wrong choice can be undone. */
    public int restore(File zip) throws IOException {
        List<String> names = names(zip);
        if (names.isEmpty()) throw new IOException("Nothing to restore");
        TreeSet<String> current = new TreeSet<>(names);
        List<File> all = list(store);
        if (!all.isEmpty()) current.addAll(names(all.get(0)));
        File undo = new File(store, "undo.zip");
        String saved = write(current, null, undo, null);
        int count = 0;
        try (ZipFile archive = new ZipFile(zip)) {
            for (String name : names) {
                File file = locate(name), root = name.startsWith(GAME) ? gameFolder : drive;
                if (file == null || !file.getCanonicalPath().startsWith(root.getCanonicalPath()+File.separator)) continue;
                File folder = file.getParentFile(), part = new File(folder, file.getName()+".restore");
                if (!folder.isDirectory() && !folder.mkdirs()) throw new IOException("No folder: "+folder);
                ZipEntry entry = archive.getEntry(name);
                try {
                    try (InputStream in = new BufferedInputStream(archive.getInputStream(entry)); OutputStream out = new FileOutputStream(part)) {
                        byte[] buffer = new byte[1 << 16];
                        for (int read; (read = in.read(buffer)) > 0; ) out.write(buffer, 0, read);
                    }
                    if (!part.renameTo(file)) throw new IOException("Not replaced: "+file);
                }
                finally {
                    part.delete();
                }
                if (entry.getTime() > 0) file.setLastModified(entry.getTime());
                count++;
            }
        }
        if (saved != null) undo.renameTo(new File(store, BEFORE));
        return count;
    }
}
