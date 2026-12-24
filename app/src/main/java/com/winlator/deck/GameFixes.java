package com.winlator.deck;

import com.winlator.box64.Box64Preset;
import com.winlator.container.Shortcut;
import com.winlator.core.FileUtils;
import com.winlator.core.WineRegistryEditor;

import java.io.File;

/** Settings a particular game needs, applied until the player chooses otherwise. */
public abstract class GameFixes {
    /** Tomb Raider (2013) reads its renderer from here: 0 is DirectX 11, 9 is DirectX 9. */
    private static final String TOMB_RAIDER_KEY = "Software\\Crystal Dynamics\\Tomb Raider\\Graphics";

    public static boolean isTombRaider(String path) {
        return path != null && FileUtils.getName(path.replace('\\', '/')).equalsIgnoreCase("TombRaider.exe");
    }

    /** DirectX 9 takes much less of the 4 GB a 32-bit game can address, and leaves out TressFX and tessellation. */
    public static boolean usesDirectX9(Shortcut shortcut) {
        return isTombRaider(shortcut.path) && !shortcut.getExtra("tombRaiderDx").equals("11");
    }

    public static String box64Preset(Shortcut shortcut) {
        return shortcut.getExtra("box64Preset", isTombRaider(shortcut.path) ? Box64Preset.INTERMEDIATE : shortcut.container.getBox64Preset());
    }

    public static void apply(Shortcut shortcut) {
        if (!isTombRaider(shortcut.path)) return;
        try (WineRegistryEditor editor = new WineRegistryEditor(new File(shortcut.container.getRootDir(), ".wine/user.reg"))) {
            editor.setDwordValue(TOMB_RAIDER_KEY, "RenderAPI", usesDirectX9(shortcut) ? 9 : 0);
        }
    }
}
