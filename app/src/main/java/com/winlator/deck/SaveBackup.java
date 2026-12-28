package com.winlator.deck;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

/**
 * Packs what games keep in the Windows user folders into one zip and puts it back. Games never have to be named:
 * everything there is taken except what Windows itself or a cache leaves behind.
 */
public abstract class SaveBackup {
    static final String[] PLACES = {"users/xuser/Documents", "users/xuser/Saved Games", "users/xuser/AppData/Roaming", "users/xuser/AppData/Local", "users/xuser/AppData/LocalLow", "users/Public/Documents", "ProgramData", "Program Files (x86)/Steam/userdata", "Program Files/Steam/userdata"};
    static final HashSet<String> SKIPPED_FOLDERS = new HashSet<>(Arrays.asList(
        "temp", "tmp", "microsoft", "wine", "cache", "caches", "shadercache", "shader cache", "shaders", "d3dscache", "dxvk", "gpucache", "code cache", "package cache", "inetcache", "inetcookies", "crashdumps", "crashes", "crash reports", "logs"));
    private static final String[] SKIPPED_FILES = {".dxvk-cache", ".log", ".dmp", ".mdmp", ".tmp", ".exe", ".dll", ".msi", ".lnk"};
    static final long LARGEST_FILE = 256L * 1024 * 1024;

    public static class Result {
        /** Skipped files were huge or could not be read. */
        public int files, skipped;
        public long bytes;
    }

    /** drives maps an environment's number to its drive_c. The zip appears only when it is complete. */
    public static Result write(Map<Integer, File> drives, File zip) throws IOException {
        Result result = new Result();
        File part = new File(zip.getPath()+".part"), folder = zip.getParentFile();
        if (!folder.isDirectory() && !folder.mkdirs()) throw new IOException("No folder");
        boolean finished = false;
        try {
            try (ZipOutputStream out = new ZipOutputStream(new BufferedOutputStream(new FileOutputStream(part), 1 << 16))) {
                for (Map.Entry<Integer, File> drive : new TreeMap<>(drives).entrySet()) for (String place : PLACES) {
                    File start = new File(drive.getValue(), place);
                    if (start.isDirectory()) add(start, drive.getKey()+"/"+place, out, result);
                }
                // An empty archive is not valid everywhere.
                if (result.files == 0) out.putNextEntry(new ZipEntry("empty"));
            }
            finished = result.files > 0 && part.renameTo(zip);
            if (result.files > 0 && !finished) throw new IOException("Rename failed");
        }
        finally {
            if (!finished) part.delete();
        }
        return result;
    }

    private static void add(File folder, String name, ZipOutputStream out, Result result) throws IOException {
        File[] files = folder.listFiles();
        if (files == null) return;
        Arrays.sort(files);
        for (File file : files) {
            String lower = file.getName().toLowerCase(Locale.ROOT);
            // Links lead out of the user folders.
            if (Files.isSymbolicLink(file.toPath())) continue;
            if (file.isDirectory()) {
                if (!SKIPPED_FOLDERS.contains(lower)) add(file, name+"/"+file.getName(), out, result);
                continue;
            }
            if (!file.isFile() || isSkipped(lower)) continue;
            if (file.length() > LARGEST_FILE) {
                result.skipped++;
                continue;
            }
            InputStream in;
            try {
                in = new FileInputStream(file);
            }
            catch (IOException e) {
                result.skipped++;
                continue;
            }
            try (InputStream open = in) {
                ZipEntry entry = new ZipEntry(name+"/"+file.getName());
                entry.setTime(file.lastModified());
                out.putNextEntry(entry);
                result.bytes += copy(open, out);
            }
            out.closeEntry();
            result.files++;
        }
    }

    static boolean isSkipped(String name) {
        for (String end : SKIPPED_FILES) if (name.endsWith(end)) return true;
        return false;
    }

    /** Puts every file back. Saves of an environment that is gone go to the fallback. Files the zip lacks stay. */
    public static int restore(File zip, Map<Integer, File> drives, File fallback) throws IOException {
        int count = 0;
        try (ZipFile archive = new ZipFile(zip)) {
            for (ZipEntry entry : java.util.Collections.list(archive.entries())) {
                String name = entry.getName();
                int slash = name.indexOf('/');
                if (entry.isDirectory() || slash < 1 || !name.substring(0, slash).matches("\\d{1,6}")) continue;
                String inside = name.substring(slash + 1);
                if (!isPlace(inside)) continue;
                File drive = drives.get(Integer.parseInt(name.substring(0, slash)));
                if (drive == null) drive = fallback;
                File file = new File(drive, inside);
                // Nothing may be written outside of the environment, whatever the archive says.
                if (!file.getCanonicalPath().startsWith(drive.getCanonicalPath()+File.separator)) continue;
                File folder = file.getParentFile();
                if (!folder.isDirectory() && !folder.mkdirs()) throw new IOException("No folder: "+folder);
                File part = new File(folder, file.getName()+".restore");
                try {
                    try (InputStream in = new BufferedInputStream(archive.getInputStream(entry)); OutputStream out = new FileOutputStream(part)) {
                        copy(in, out);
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
        return count;
    }

    static boolean isPlace(String path) {
        if (path.contains("../") || path.contains("\\")) return false;
        for (String place : PLACES) if (path.startsWith(place+"/")) return true;
        return false;
    }

    private static long copy(InputStream in, OutputStream out) throws IOException {
        byte[] buffer = new byte[1 << 16];
        long total = 0;
        for (int count; (count = in.read(buffer)) > 0; total += count) out.write(buffer, 0, count);
        return total;
    }
}
