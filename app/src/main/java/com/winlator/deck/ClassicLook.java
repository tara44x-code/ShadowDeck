package com.winlator.deck;

import com.winlator.container.Container;

import java.io.File;

/** Versions 1.10.0 to 1.10.2 had a desktop of their own. This takes what they left in an environment back out of it. */
public class ClassicLook {
    private static final String MARK = "deckLook", PLAIN = "LIGHT,IMAGE,#0277bd";
    private static final String[] FILES = {"desk.exe", "desk.tmp", "start.done", "run.txt", "run.done", "look.txt", "clip.in", "clip.out"};

    /** userWallpaper: the time of the user's own picture, 0 without one. */
    static String restore(String theme, boolean marked, long userWallpaper) {
        boolean removedWallpaper = theme.endsWith(",wallpaper-8") || theme.endsWith(",wallpaper-9");
        boolean black = marked && theme.equalsIgnoreCase("DARK,COLOR,#000000");
        if (removedWallpaper || black) return userWallpaper > 0 ? PLAIN+","+userWallpaper : PLAIN;
        return theme.startsWith("VIOLET,") ? "LIGHT"+theme.substring(6) : theme;
    }

    public static void restore(Container container, File userWallpaper) {
        String theme = container.getDesktopTheme();
        boolean marked = !container.getExtra(MARK).isEmpty();
        String restored = restore(theme, marked, userWallpaper.lastModified());
        if (!marked && restored.equals(theme)) return;
        container.setDesktopTheme(restored);
        container.putExtra(MARK, null);
        // Windows wrote the other colours into its registry itself, so they are set anew at the next start.
        container.putExtra("desktopTheme", null);
        container.saveData();
        File folder = new File(container.getRootDir(), ".wine/drive_c/ShadowDeck");
        for (String name : FILES) new File(folder, name).delete();
    }
}
