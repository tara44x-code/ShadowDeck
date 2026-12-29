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
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.zip.Deflater;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

/**
 * Five places per game that the player fills by hand. Each holds the files in which this one game keeps its progress,
 * and a picture of the moment. Other games share the same Windows folders, so nothing else may be put back with them.
 */
public class SaveKeeper {
    public static final int SLOTS = 5;
    public static final String PICTURE = "picture.jpg";
    private static final String BEFORE = "before-restore.zip", KNOWN = "files.txt", GAME = "game/";
    private static final long LARGEST_FILE = 64L * 1024 * 1024;
    private static final int GAME_ENTRIES = 3000, GAME_DEPTH = 3;
    private final File drive, gameFolder, store;
    private final TreeSet<String> written = new TreeSet<>();
    private Map<String, long[]> last;
    private long lastSave;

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

    /** Looks for what the game wrote since the last call. */
    public void look() {
        Map<String, long[]> now = scan();
        boolean more = false;
        for (Map.Entry<String, long[]> entry : now.entrySet()) {
            String name = entry.getKey();
            if (last == null || Arrays.equals(entry.getValue(), last.get(name))) continue;
            more |= written.add(name);
            if (!isSettings(name)) lastSave = Math.max(lastSave, entry.getValue()[0]);
        }
        last = now;
        if (more) remember();
    }

    /** When the game last wrote something that looks like a save. Zero when it did not since the start. */
    public long getLastSave() {
        return lastSave;
    }

    /** What was written on other days belongs to the game as well. */
    private TreeSet<String> remembered() {
        TreeSet<String> names = new TreeSet<>();
        try {
            for (String name : Files.readAllLines(new File(store, KNOWN).toPath())) if (isValid(name)) names.add(name);
        }
        catch (IOException | RuntimeException e) {}
        for (int i = 1; i <= SLOTS; i++) names.addAll(names(slot(store, i)));
        return names;
    }

    private void remember() {
        TreeSet<String> names = remembered();
        names.addAll(written);
        try {
            if (store.isDirectory() || store.mkdirs()) Files.write(new File(store, KNOWN).toPath(), names);
        }
        catch (IOException e) {}
    }

    /** Everything known to be this game's progress: what it wrote, and folders that carry its name or Steam number. */
    private TreeSet<String> own() {
        TreeSet<String> names = remembered();
        names.addAll(written);
        HashSet<String> marks = new HashSet<>();
        if (gameFolder != null) {
            String folder = plain(gameFolder.getName());
            if (folder.length() >= 6) marks.add(folder);
            try {
                String number = new String(Files.readAllBytes(new File(gameFolder, "steam_appid.txt").toPath()), "UTF-8").trim();
                if (number.matches("\\d{3,9}")) marks.add(number);
            }
            catch (IOException e) {}
        }
        if (!marks.isEmpty()) for (String name : scan().keySet()) {
            String[] parts = name.split("/");
            for (int i = 0; i < parts.length - 1; i++) if (marks.contains(plain(parts[i])) && !name.startsWith(GAME)) names.add(name);
        }
        return names;
    }

    private static String plain(String name) {
        return name.toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]", "");
    }

    private static boolean isSettings(String path) {
        String name = path.substring(path.lastIndexOf('/') + 1).toLowerCase(Locale.ROOT);
        if (name.endsWith(".ini") || name.endsWith(".cfg") || name.endsWith(".txt") || name.endsWith(".conf")) return true;
        for (String word : new String[]{"config", "setting", "option", "graphics", "achieve", "stats", "cache"}) if (name.contains(word)) return true;
        return false;
    }

    private Map<String, long[]> scan() {
        TreeMap<String, long[]> found = new TreeMap<>();
        for (String place : SaveBackup.PLACES) scan(new File(drive, place), place, found);
        if (gameFolder != null) scanGame(gameFolder, "game", 0, new int[1], found);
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

    /** Some games save beside their own files. What does not change while playing is never taken from there. */
    private static void scanGame(File folder, String name, int depth, int[] seen, Map<String, long[]> found) {
        File[] files = depth > GAME_DEPTH || seen[0] > GAME_ENTRIES ? null : folder.listFiles();
        if (files == null) return;
        seen[0] += files.length;
        for (File file : files) {
            String path = name+"/"+file.getName();
            // Names with an ending are files. Asking for each would be slow in a large game folder.
            if (file.getName().lastIndexOf('.') < 1 && file.isDirectory()) scanGame(file, path, depth + 1, seen, found);
            else if (isGameFile(path) && file.isFile() && file.length() <= LARGEST_FILE) found.put(path, new long[]{file.lastModified(), file.length()});
        }
    }

    /** Never a program: the backups lie where other apps can write. The path starts with "game/". */
    static boolean isGameFile(String path) {
        String file = path.substring(path.lastIndexOf('/') + 1).toLowerCase(Locale.ROOT);
        return !SaveBackup.isSkipped(file) && !file.matches(".*\\.(bat|cmd|com|scr|sys|asi|ocx|ps1|vbs|js|reg|inf|part|restore|flt|drv)");
    }

    private File locate(String name) {
        return name.startsWith(GAME) ? gameFolder != null ? new File(gameFolder, name.substring(GAME.length())) : null : new File(drive, name);
    }

    public static File slot(File store, int number) {
        return new File(store, "slot-"+number+".zip");
    }

    /** Fills one place. What it held stays until the new one is complete and was read back. */
    public void save(int number, byte[] picture, long time) throws IOException {
        for (int attempt = 0; ; attempt++) {
            look();
            TreeSet<String> names = own();
            Map<String, long[]> before = stamps(names);
            boolean progress = false;
            for (String name : before.keySet()) progress |= !isSettings(name);
            if (!progress) throw new NoSaves();
            File fresh = new File(store, "new.zip");
            write(names, picture, fresh);
            // The game may have been writing in the same moment.
            if (!same(before, stamps(names)) && attempt < 4) continue;
            check(fresh, before.size());
            fresh.setLastModified(time);
            if (!fresh.renameTo(slot(store, number))) throw new IOException("Rename failed");
            return;
        }
    }

    /** The game has no progress on disk yet. */
    public static class NoSaves extends IOException {}

    private Map<String, long[]> stamps(TreeSet<String> names) {
        TreeMap<String, long[]> stamps = new TreeMap<>();
        for (String name : names) {
            File file = locate(name);
            if (file != null && file.isFile()) stamps.put(name, new long[]{file.lastModified(), file.length()});
        }
        return stamps;
    }

    private static boolean same(Map<String, long[]> a, Map<String, long[]> b) {
        if (!a.keySet().equals(b.keySet())) return false;
        for (String name : a.keySet()) if (!Arrays.equals(a.get(name), b.get(name))) return false;
        return true;
    }

    /** Reads everything back: a damaged entry fails here and not on the day it is needed. */
    private static void check(File zip, int files) throws IOException {
        int count = 0;
        byte[] buffer = new byte[1 << 16];
        try (ZipFile archive = new ZipFile(zip)) {
            for (ZipEntry entry : Collections.list(archive.entries())) {
                try (InputStream in = archive.getInputStream(entry)) {
                    while (in.read(buffer) > 0);
                }
                if (!entry.getName().equals(PICTURE)) count++;
            }
        }
        if (count != files) throw new IOException("Incomplete");
    }

    /** When the game itself wrote what this place holds: the point one comes back to. Zero when unknown. */
    public static long progressTime(File zip) {
        long time = 0;
        try (ZipFile archive = new ZipFile(zip)) {
            for (ZipEntry entry : Collections.list(archive.entries())) if (isValid(entry.getName()) && !isSettings(entry.getName())) time = Math.max(time, entry.getTime());
        }
        catch (IOException e) {}
        return time;
    }

    /** What version 1.9.0 kept by itself moves into the empty places, newest first. */
    public static void adopt(File store) {
        for (int i = 1; i <= SLOTS; i++) if (slot(store, i).isFile()) return;
        List<File> old = list(store);
        for (int i = 0; i < old.size() && i < SLOTS; i++) old.get(i).renameTo(slot(store, i + 1));
    }

    private int write(TreeSet<String> names, byte[] picture, File zip) throws IOException {
        if (!store.isDirectory() && !store.mkdirs()) throw new IOException("No folder");
        File part = new File(zip.getPath()+".part");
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
                        for (int read; (read = in.read(buffer)) > 0; ) out.write(buffer, 0, read);
                    }
                    out.closeEntry();
                    count++;
                }
                if (count == 0 && picture == null) out.putNextEntry(new ZipEntry("empty"));
            }
            if (count == 0) return 0;
            if (!part.renameTo(zip)) throw new IOException("Rename failed");
            return count;
        }
        finally {
            part.delete();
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
        return name.startsWith(GAME) ? isGameFile(name) : SaveBackup.isPlace(name);
    }

    /** Newest first. */
    static List<File> list(File store) {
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
        current.addAll(own());
        File undo = new File(store, "undo.zip");
        int saved = write(current, null, undo);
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
        if (saved > 0) undo.renameTo(new File(store, BEFORE));
        return count;
    }
}
