package com.winlator.deck;

import android.content.Context;
import android.os.Build;

import com.winlator.R;
import com.winlator.container.GraphicsDrivers;
import com.winlator.container.Shortcut;
import com.winlator.core.FileUtils;
import com.winlator.core.GPUHelper;
import com.winlator.xserver.XServer;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** One generated frame between every two real ones, switched on per game. Off means: nothing of it is anywhere near the game. */
public abstract class FrameGen {
    public static final String KEY = "frameGen", NOTE = "frameGenNote", TRIAL = "frameGenTrial";
    private static final String LIBRARY = "libbloodframe.so";

    /** The engine is built for Android 11. Older systems never see anything of it. */
    public static boolean isOffered() {
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.R;
    }

    public static boolean isOn(Shortcut shortcut) {
        return shortcut.getExtra(KEY).equals("2");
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

    static boolean isOnTrial(Shortcut shortcut) {
        return shortcut.getExtra(TRIAL).equals("1");
    }

    /** @return null when the game starts without it; why is then in the log */
    public static FrameGenerator prepare(Context context, Shortcut shortcut, XServer xServer) {
        if (!isOn(shortcut) || !isOffered()) return null;
        // Set when the engine starts and taken away a minute later: if it is still there, the app or the tablet went down with it.
        if (isOnTrial(shortcut)) {
            giveUp(shortcut, context.getString(R.string.deck_framegen_ended_badly));
            return null;
        }
        int obstacle = obstacle(context, shortcut);
        if (obstacle != 0) {
            note(shortcut, context.getString(obstacle));
            return null;
        }
        // The file may have been damaged since it was chosen.
        LosslessFile.Content content = LosslessFile.look(LosslessFile.file(context));
        if (content.check != LosslessFile.Check.OK) {
            note(shortcut, context.getString(explain(content.check)));
            return null;
        }
        shortcut.putExtra(NOTE, null);
        shortcut.saveData();
        return new FrameGenerator(xServer, LIBRARY, LosslessFile.file(context).getPath(), model(content), () -> beginTrial(shortcut));
    }

    /** The light model 3.1 from ready-made shaders is the first choice. Translated ones drew doubled pictures on Adreno 830, so then rather model 4. */
    static int model(LosslessFile.Content content) {
        return !content.ready && content.model4 ? FrameGenerator.MODEL_LSFG4 : FrameGenerator.MODEL_LSFG3;
    }

    public static boolean usesHeavyModel(LosslessFile.Content content) {
        return model(content) == FrameGenerator.MODEL_LSFG4;
    }

    private static void beginTrial(Shortcut shortcut) {
        if (isOnTrial(shortcut)) return;
        shortcut.putExtra(TRIAL, "1");
        shortcut.saveData();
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
