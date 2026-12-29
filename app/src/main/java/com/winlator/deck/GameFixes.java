package com.winlator.deck;

import com.winlator.box64.Box64Preset;
import com.winlator.container.Shortcut;
import com.winlator.core.FileUtils;
import com.winlator.core.WineRegistryEditor;
import com.winlator.core.WineUtils;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Settings a particular game needs, applied until the player chooses otherwise. */
public abstract class GameFixes {
    /** Tomb Raider (2013) reads its renderer from here: 0 is DirectX 11, 9 is DirectX 9. */
    private static final String TOMB_RAIDER_KEY = "Software\\Crystal Dynamics\\Tomb Raider\\Graphics";

    public static boolean isTombRaider(String path) {
        return path != null && FileUtils.getName(path.replace('\\', '/')).equalsIgnoreCase("TombRaider.exe");
    }

    /** DirectX 9 takes much less of the 4 GB a 32-bit game can address, and leaves out TressFX and tessellation. */
    public static boolean usesDirectX9(Shortcut shortcut) {
        return isTombRaider(shortcut.path) && DirectX.getChoice(shortcut) != 11;
    }

    /** These two only draw 16:9, with bars above and below on any other shape. */
    private static boolean isWideOnly(String path) {
        String name = path != null ? FileUtils.getName(path.replace('\\', '/')).toLowerCase(Locale.ROOT) : "";
        return name.equals("re0hd.exe") || name.equals("bhd.exe");
    }

    /** 0 keeps the proportions, 1 stretches, 2 gives the game a 16:9 screen and stretches that. */
    public static int shape(Shortcut shortcut) {
        String choice = shortcut.getExtra("stretch");
        // Plain stretching leaves the bars in these games, so it means the same there.
        if (isWideOnly(shortcut.path)) return choice.equals("0") ? 0 : 2;
        return choice.equals("2") ? 2 : choice.equals("1") ? 1 : 0;
    }

    /** The same height at 16:9. */
    static String wideSize(String size) {
        String[] parts = size.split("x");
        if (parts.length != 2) return size;
        int height = Integer.parseInt(parts[1]);
        return Math.round(height * 16 / 9f / 2) * 2+"x"+height;
    }

    public static String screenSize(Shortcut shortcut) {
        String size = shortcut.getExtra("screenSize", shortcut.container.getScreenSize());
        return shape(shortcut) == 2 && size.matches("\\d+x\\d+") ? wideSize(size) : size;
    }

    /** The program whose small window is shown over the whole screen until it takes the screen itself. */
    public static String filledProgram(Shortcut shortcut) {
        return isWideOnly(shortcut.path) ? FileUtils.getName(shortcut.path.replace('\\', '/')).toLowerCase(Locale.ROOT) : null;
    }

    /** They open as a window of 640x480 unless their own settings file says otherwise. Returns what was done, for the log. */
    public static String fillScreen(Shortcut shortcut, int width, int height) {
        if (!isWideOnly(shortcut.path)) return null;
        boolean zero = filledProgram(shortcut).startsWith("re0");
        File folder = new File(shortcut.container.getRootDir(), ".wine/drive_c/users/xuser/AppData/Local/CAPCOM");
        String own = zero ? "RESIDENT EVIL 0 HD REMASTER" : "Resident Evil - biohazard@HD REMASTER", done = "";
        File[] files = folder.listFiles((file) -> file.isDirectory() && file.getName().toUpperCase(Locale.ROOT).contains("HD REMASTER") && zero == file.getName().contains(" 0 "));
        if (files == null || files.length == 0) files = new File[]{new File(folder, own)};
        for (File file : files) {
            File config = new File(file, "config.ini");
            String before = config.isFile() ? new String(FileUtils.read(config), StandardCharsets.ISO_8859_1) : "";
            String after = displaySettings(before, width, height);
            if (after == null) done += file.getName()+": not understood; ";
            else if (after.equals(before)) done += file.getName()+": already set; ";
            else done += file.getName()+(before.isEmpty() ? ": created " : ": changed ")+((file.isDirectory() || file.mkdirs()) && FileUtils.write(config, after.getBytes(StandardCharsets.ISO_8859_1)))+"; ";
        }
        return done;
    }

    /** Null when the text is not in the expected form. */
    static String displaySettings(String text, int width, int height) {
        String[][] wanted = {{"Resolution", width+"x"+height}, {"RefreshRate", "60.00Hz"}, {"FullScreen", "ON"}};
        if (text.indexOf('\0') >= 0) return null;
        String end = text.contains("\r\n") || text.isEmpty() ? "\r\n" : "\n";
        Matcher section = Pattern.compile("(?im)^\\[DISPLAY\\][ \\t]*$").matcher(text);
        if (!section.find()) {
            StringBuilder added = new StringBuilder(text.isEmpty() || text.endsWith("\n") ? text : text+end).append("[DISPLAY]").append(end);
            for (String[] pair : wanted) added.append(pair[0]).append('=').append(pair[1]).append(end);
            return added.toString();
        }
        int from = section.end(), to = text.indexOf("\n[", from);
        String head = text.substring(0, from), part = text.substring(from, to < 0 ? text.length() : to), tail = to < 0 ? "" : text.substring(to);
        for (String[] pair : wanted) {
            Matcher line = Pattern.compile("(?im)^("+pair[0]+"[ \\t]*=)[^\\r\\n]*").matcher(part);
            part = line.find() ? line.replaceFirst("$1"+pair[1]) : end+pair[0]+"="+pair[1]+part;
        }
        return head+part+tail;
    }

    public static String box64Preset(Shortcut shortcut) {
        return shortcut.getExtra("box64Preset", automaticPreset(shortcut));
    }

    /** The environment's own choice, or a calmer one for games known to need it and after an error. */
    private static String automaticPreset(Shortcut shortcut) {
        String preset = shortcut.container.getBox64Preset();
        if (isTombRaider(shortcut.path) || shortcut.getExtra("videos").equals("1")) preset = calmer(preset, Box64Preset.INTERMEDIATE);
        return calmer(preset, shortcut.getExtra("box64Auto", preset));
    }

    private static int calmness(String preset) {
        switch (preset) {
            case Box64Preset.PERFORMANCE: return 0;
            case Box64Preset.INTERMEDIATE: return 1;
            case Box64Preset.CONSERVATIVE: return 2;
            case Box64Preset.STABILITY: return 3;
            // The player's own set stays as it is.
            default: return 9;
        }
    }

    static String calmer(String a, String b) {
        return calmness(a) >= calmness(b) ? a : b;
    }

    /** Microsoft's decoder for these videos builds its code while running, which the fast mode sometimes gets wrong. */
    public static void lookForVideos(Shortcut shortcut) {
        if (!shortcut.getExtra("videos").isEmpty() || shortcut.isLinkPath()) return;
        File folder = GameSession.gameFolder(new File(WineUtils.dosToUnixPath(shortcut.path, shortcut.container)));
        shortcut.putExtra("videos", folder != null && hasVideos(folder, 0, new int[1]) ? "1" : "0");
        shortcut.saveData();
    }

    static boolean hasVideos(File folder, int depth, int[] seen) {
        File[] files = depth > 5 || seen[0] > 20000 ? null : folder.listFiles();
        if (files == null) return false;
        seen[0] += files.length;
        for (File file : files) if (file.getName().toLowerCase(Locale.ROOT).endsWith(".wmv")) return true;
        for (File file : files) if (file.getName().lastIndexOf('.') < 1 && file.isDirectory() && hasVideos(file, depth + 1, seen)) return true;
        return false;
    }

    /** One step calmer for the next time, unless the player chose the mode. */
    static void onCrash(Shortcut shortcut) {
        String now = box64Preset(shortcut), next = now.equals(Box64Preset.PERFORMANCE) ? Box64Preset.INTERMEDIATE : Box64Preset.STABILITY;
        boolean automatic = shortcut.getExtra("box64Preset").isEmpty() && calmness(now) < 3;
        if (automatic) shortcut.putExtra("box64Auto", next);
        shortcut.putExtra("crashNote", automatic ? "auto" : "manual");
        shortcut.saveData();
    }

    public static void apply(Shortcut shortcut) {
        if (!isTombRaider(shortcut.path)) return;
        try (WineRegistryEditor editor = new WineRegistryEditor(new File(shortcut.container.getRootDir(), ".wine/user.reg"))) {
            editor.setDwordValue(TOMB_RAIDER_KEY, "RenderAPI", usesDirectX9(shortcut) ? 9 : 0);
        }
    }
}
