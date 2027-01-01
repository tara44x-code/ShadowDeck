package com.winlator.deck;

import android.content.Context;
import android.os.Build;

import com.winlator.container.Container;
import com.winlator.container.Shortcut;
import com.winlator.core.AppUtils;
import com.winlator.core.Callback;
import com.winlator.core.EnvVars;
import com.winlator.core.GPUHelper;

import java.io.BufferedWriter;
import java.io.File;
import java.io.FileWriter;
import java.io.IOException;

/** Writes one readable log per run to Download/ShadowDeck/Logs. */
public class SessionLog implements Callback<String> {
    private static final int MAX_LINES = 40000;
    private BufferedWriter writer;
    private int lines = 0;
    private final Container container;
    private MemoryWatch memoryWatch;

    public static File fileFor(Shortcut shortcut) {
        return new File(GameStore.userDir("Logs"), shortcut.name+".log.txt");
    }

    public SessionLog(Context context, Shortcut shortcut) {
        container = shortcut.container;
        File file = fileFor(shortcut);
        file.getParentFile().mkdirs();
        try {
            writer = new BufferedWriter(new FileWriter(file));
            line("ShadowDeck "+AppUtils.getVersionCode(context));
            line("Device: "+Build.MANUFACTURER+" "+Build.MODEL+", Android "+Build.VERSION.RELEASE);
            line("Adreno: "+GPUHelper.getAdrenoModelId(context));
            line("Game: "+shortcut.name+" | "+shortcut.path);
            for (String key : new String[]{"screenSize", "dxwrapper", "dxwrapperConfig", "graphicsDriver", "graphicsDriverConfig", "box64Preset", "wincomponents", "envVars", "execArgs", "directx", "controlsProfile", FrameGen.KEY, FrameGen.NOTE}) {
                line(key+": "+shortcut.getExtra(key, "(default)"));
            }
            if (GameFixes.isTombRaider(shortcut.path)) {
                line("Tomb Raider: DirectX "+(GameFixes.usesDirectX9(shortcut) ? 9 : 11)+", Box64 "+GameFixes.box64Preset(shortcut));
            }
            line("Default driver: "+shortcut.container.getGraphicsDriver());
            line("----");
            writer.flush();
            memoryWatch = new MemoryWatch(context, shortcut.path, this);
            memoryWatch.start();
        }
        catch (IOException e) {
            writer = null;
        }
    }

    public void applyEnvVars(EnvVars envVars) {
        envVars.put("WINEDEBUG", "fixme-all,err+all,+loaddll");
        // Names the real exception when a .NET trainer dies before showing a window.
        envVars.put("WINE_MONO_TRACE", "E:all");
        envVars.put("DXVK_LOG_LEVEL", "info");
        envVars.put("DXVK_LOG_PATH", "none");
    }

    private void line(String text) throws IOException {
        writer.write(text);
        writer.newLine();
    }

    @Override
    public synchronized void call(String text) {
        if (writer == null || lines > MAX_LINES) return;
        try {
            line(lines++ == MAX_LINES ? "(log truncated)" : text);
            // The app process is killed on exit, so nothing may stay in the buffer for long.
            if (lines % 20 == 0 || text.contains("err:") || text.startsWith("memory ")) writer.flush();
        }
        catch (IOException e) {
            writer = null;
        }
    }

    public synchronized void close() {
        if (memoryWatch != null) memoryWatch.interrupt();
        if (writer == null) return;
        try {
            for (String text : TrainerStore.syncLog(container)) line("trainer sync: "+text);
            writer.close();
        }
        catch (IOException e) {}
        writer = null;
    }
}
