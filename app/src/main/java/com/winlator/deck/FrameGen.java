package com.winlator.deck;

import android.content.Context;

import com.winlator.R;
import com.winlator.container.GraphicsDrivers;
import com.winlator.container.Shortcut;
import com.winlator.core.EnvVars;
import com.winlator.core.FileUtils;
import com.winlator.core.GPUHelper;

import java.io.File;
import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** One generated frame between every two real ones, switched on per game. Off means: nothing of it is anywhere near the game. */
public abstract class FrameGen {
    public static final String KEY = "frameGen", NOTE = "frameGenNote", TRIAL = "frameGenTrial";
    private static final String LIBRARY = "libshadowdeck_framegen.so", MANIFEST = "manifest.json";

    public static boolean isOn(Shortcut shortcut) {
        return shortcut.getExtra(KEY).equals("2");
    }

    private static File folder(Context context, String name) {
        return new File(context.getFilesDir(), "framegen/"+name);
    }

    /** @return 0 when this game can have it, otherwise the text that says why not */
    public static int obstacle(Context context, Shortcut shortcut) {
        String driver = GraphicsDrivers.parseIdentifiers(shortcut.getExtra("graphicsDriver", shortcut.container.getGraphicsDriver()))[0];
        return obstacle(GPUHelper.getAdrenoModelId(context), driver, LosslessFile.isReady(context));
    }

    static int obstacle(int adreno, String driver, boolean hasFile) {
        if (adreno < 700) return R.string.deck_framegen_no_gpu;
        if (!GraphicsDrivers.TURNIP.equals(driver)) return R.string.deck_framegen_no_driver;
        return hasFile ? 0 : R.string.deck_framegen_no_file;
    }

    /** What the last start left behind: a marker that nobody took away means that the tablet or the app went down with it. */
    public static boolean endedBadly(Context context, Shortcut shortcut) {
        return isOnTrial(shortcut) && FrameGenState.hadBegun(folder(context, "run"));
    }

    static boolean isOnTrial(Shortcut shortcut) {
        return shortcut.getExtra(TRIAL).equals("1");
    }

    /** @return null when the game starts without it; why is then in the log */
    public static FrameGenState prepare(Context context, Shortcut shortcut, EnvVars envVars) {
        if (!isOn(shortcut)) return null;
        if (endedBadly(context, shortcut)) {
            giveUp(shortcut, context.getString(R.string.deck_framegen_ended_badly));
            return null;
        }
        int obstacle = obstacle(context, shortcut);
        if (obstacle != 0) {
            note(shortcut, context.getString(obstacle));
            return null;
        }
        // The file may have changed since it was chosen.
        LosslessFile.Check check = LosslessFile.check(LosslessFile.file(context));
        if (check != LosslessFile.Check.OK) {
            note(shortcut, context.getString(explain(check)));
            return null;
        }

        File layer = folder(context, "layer"), run = folder(context, "run");
        try {
            layer.mkdirs();
            for (String name : new String[]{LIBRARY, MANIFEST}) {
                File file = new File(layer, name);
                byte[] data = FileUtils.read(context, "framegen/"+name);
                if (data == null) throw new IOException(name+" is not in the app");
                if ((file.length() != data.length || !java.util.Arrays.equals(FileUtils.read(file), data)) && !FileUtils.write(file, data)) throw new IOException(name+" could not be written");
            }
            FrameGenState state = new FrameGenState(run);
            envVars.put("VK_ADD_IMPLICIT_LAYER_PATH", layer.getPath());
            envVars.put("SHADOWDECK_FG", "1");
            envVars.put("SHADOWDECK_FG_DLL", LosslessFile.file(context).getPath());
            envVars.put("SHADOWDECK_FG_DIR", run.getPath());
            shortcut.putExtra(NOTE, null);
            shortcut.putExtra(TRIAL, "1");
            shortcut.saveData();
            return state;
        }
        catch (IOException | RuntimeException e) {
            note(shortcut, String.valueOf(e.getMessage()));
            return null;
        }
    }

    public static int explain(LosslessFile.Check check) {
        switch (check) {
            case OK: return R.string.deck_lossless_ready;
            case NOT_A_LIBRARY: return R.string.deck_lossless_not_library;
            case NOT_LOSSLESS: return R.string.deck_lossless_not_lossless;
            case OTHER_VERSION: return R.string.deck_lossless_other_version;
            default: return R.string.deck_lossless_unreadable;
        }
    }

    /** The game went through its start, or was left on purpose. */
    public static void endTrial(Shortcut shortcut) {
        if (shortcut.getExtra(TRIAL).isEmpty()) return;
        shortcut.putExtra(TRIAL, null);
        shortcut.saveData();
    }

    /** Off from the next start on, until the player switches it on again. */
    public static void giveUp(Shortcut shortcut, String reason) {
        shortcut.putExtra(KEY, null);
        shortcut.putExtra(TRIAL, null);
        note(shortcut, reason);
    }

    /** Kept with the game for its settings page, and always written down, even when the error log is off. */
    public static void note(Shortcut shortcut, String reason) {
        shortcut.putExtra(NOTE, reason.replaceAll("\\s+", " "));
        shortcut.saveData();
        File file = logFile(shortcut);
        file.getParentFile().mkdirs();
        String line = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.ENGLISH).format(new Date())+"  "+reason+"\n";
        String before = file.isFile() && file.length() < 100000 ? FileUtils.readString(file) : "";
        FileUtils.writeString(file, before+line);
    }

    public static File logFile(Shortcut shortcut) {
        return new File(GameStore.userDir("Logs"), shortcut.name+".framegen.txt");
    }
}
