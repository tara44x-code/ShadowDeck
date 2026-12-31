package com.winlator.deck;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Compares the places where Windows programs settle before and after a setup, and picks what looks like the game. */
public class GameFinder {
    private static final int DEEPEST = 6, MOST_FILES = 30000;
    private static final String NOT_A_GAME = ".*(unins|setup|install|redist|vcredist|vc_redist|dxsetup|dxwebsetup|dotnet|directx|crash|report|config|settings|updat|patch|register|activat|website|readme|manual|helper|service|server|editor|benchmark|quicksfv|physx|oalinst|touchup|cleanup|cefprocess|webhelper|subprocess|7z|winrar|dosbox_debug).*";

    /** Folders whose direct children are programs, and folders with links. */
    private final List<File> roots, links;
    private final HashSet<String> before = new HashSet<>();
    private final HashMap<String, Long> linksBefore = new HashMap<>();
    private int seen;

    public GameFinder(List<File> roots, List<File> links) {
        this.roots = roots;
        this.links = links;
        for (File root : roots) for (File child : list(root)) before.add(child.getPath());
        for (File link : findLinks()) linksBefore.put(link.getPath(), link.lastModified());
    }

    private static File[] list(File dir) {
        File[] files = dir.listFiles();
        return files != null ? files : new File[0];
    }

    private ArrayList<File> findLinks() {
        ArrayList<File> result = new ArrayList<>();
        for (File root : links) collect(root, ".lnk", 0, result);
        return result;
    }

    private void collect(File dir, String extension, int depth, ArrayList<File> result) {
        if (depth > DEEPEST || seen > MOST_FILES) return;
        for (File file : list(dir)) {
            seen++;
            if (file.isDirectory()) collect(file, extension, depth + 1, result);
            else if (file.getName().toLowerCase(Locale.ENGLISH).endsWith(extension)) result.add(file);
        }
    }

    /**
     * Best guess first, at most five. A setup that wrote into a folder which was there already, as a second part or
     * a repair does, is found through the folder the user named: extra.
     */
    public ArrayList<File> findNew(File extra) {
        seen = 0;
        ArrayList<File> programs = new ArrayList<>();
        for (File root : roots) for (File child : list(root)) {
            if (before.contains(child.getPath()) || roots.contains(child)) continue;
            if (child.isDirectory()) collect(child, ".exe", 1, programs);
            else if (child.getName().toLowerCase(Locale.ENGLISH).endsWith(".exe")) programs.add(child);
        }
        if (programs.isEmpty() && extra != null) collect(extra, ".exe", 1, programs);

        StringBuilder names = new StringBuilder();
        for (File link : findLinks()) {
            Long time = linksBefore.get(link.getPath());
            if (time == null || time != link.lastModified()) names.append(letters(link.getName().substring(0, link.getName().length() - 4))).append(' ');
        }

        final Map<File, Integer> points = new HashMap<>();
        long largest = 1;
        for (File program : programs) largest = Math.max(largest, program.length());
        ArrayList<File> result = new ArrayList<>();
        for (File program : programs) {
            String name = program.getName().substring(0, program.getName().length() - 4);
            if (name.toLowerCase(Locale.ENGLISH).matches(NOT_A_GAME)) continue;
            points.put(program, points(program, letters(name), names.toString(), largest));
            result.add(program);
        }
        Collections.sort(result, (a, b) -> points.get(b) - points.get(a));
        while (result.size() > 5) result.remove(result.size() - 1);
        return result;
    }

    private static int points(File program, String name, String linkNames, long largest) {
        int points = (int)(program.length() * 30 / largest);
        String folders = "";
        File folder = program.getParentFile();
        int depth = 0;
        for (File dir = folder; dir != null && depth < 4; dir = dir.getParentFile(), depth++) folders += letters(dir.getName())+" ";
        if (name.length() > 2 && folders.contains(name)) points += 25;
        if (name.length() > 2 && linkNames.contains(name)) points += 35;
        // The short name of a game is often made of the first letters of the long one.
        for (String part : folders.split(" ")) if (part.length() > 3 && name.startsWith(part.substring(0, 4))) { points += 12; break; }
        String path = program.getPath().toLowerCase(Locale.ENGLISH);
        if (path.matches(".*/(_?commonredist|redist|support|tools|extras?|directx|installers?|prereq[a-z]*|__installer)/.*")) points -= 60;
        if (path.contains("launcher")) points -= 15;
        return points;
    }

    private static String letters(String text) {
        return text.toLowerCase(Locale.ENGLISH).replaceAll("[^\\p{L}\\p{N}]+", "");
    }
}
