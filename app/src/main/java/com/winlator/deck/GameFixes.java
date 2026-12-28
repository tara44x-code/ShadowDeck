package com.winlator.deck;

import com.winlator.box64.Box64Preset;
import com.winlator.container.Shortcut;
import com.winlator.core.FileUtils;
import com.winlator.core.WineRegistryEditor;
import com.winlator.core.WineUtils;

import java.io.File;
import java.util.Locale;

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
