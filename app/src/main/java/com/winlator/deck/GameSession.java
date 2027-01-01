package com.winlator.deck;

import android.content.Context;
import android.graphics.Bitmap;
import android.os.Handler;
import android.os.Looper;
import android.os.Process;
import android.view.PixelCopy;

import com.winlator.container.Shortcut;
import com.winlator.core.AppUtils;
import com.winlator.core.Callback;
import com.winlator.core.WineUtils;
import com.winlator.widget.XServerView;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.util.Locale;

/** Runs beside one game: knows which files are its saves, and notices when the game ended by an error. */
public class GameSession extends Thread implements Callback<String> {
    private static final int INTERVAL = 4000, SHORTEST_GAME = 60000, WIDTH = 480;
    private final Shortcut shortcut;
    private final XServerView view;
    private final SaveKeeper keeper;
    private final Object lock = new Object();
    private volatile boolean paused, ended;
    private boolean crashNoted;
    private long gameSeen;
    private volatile long fault;

    public GameSession(Shortcut shortcut, XServerView view) {
        super("GameSession");
        this.shortcut = shortcut;
        this.view = view;
        keeper = keeper(shortcut);
        setDaemon(true);
    }

    static SaveKeeper keeper(Shortcut shortcut) {
        File exe = shortcut.isLinkPath() ? null : new File(WineUtils.dosToUnixPath(shortcut.path, shortcut.container));
        File folder = exe != null ? gameFolder(exe) : null;
        // A game lying loose among the downloads has no folder of its own.
        if (folder != null && (folder.getPath().equals(AppUtils.DIRECTORY_DOWNLOADS) || folder.getPath().split("/").length < 5)) folder = null;
        return new SaveKeeper(new File(shortcut.container.getRootDir(), ".wine/drive_c"), folder, GameStore.savesFolder(shortcut.name));
    }

    /** Many games keep the program some folders below their own. */
    static File gameFolder(File exe) {
        File folder = exe.getParentFile();
        while (folder != null && folder.getParentFile() != null && folder.getName().toLowerCase(Locale.ROOT).matches("bin.*|win32|win64|x64|x86|retail|system")) folder = folder.getParentFile();
        return folder;
    }

    @Override
    public void run() {
        Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND);
        try {
            synchronized (lock) {
                keeper.start();
            }
            while (!ended) {
                sleep(INTERVAL);
                if (!paused && !ended) watch();
            }
        }
        catch (InterruptedException e) {}
    }

    private synchronized void watch() {
        if (fault == 0 && gameSeen > 0) return;
        boolean runs = MemoryWatch.findGame(MemoryWatch.program(shortcut.path)) != null;
        if (runs && gameSeen == 0) gameSeen = System.currentTimeMillis();
        if (!runs) noteCrash();
    }

    /** Wine writes this line for any program, so the game itself must be gone too. */
    @Override
    public void call(String text) {
        if (text.startsWith("wine: Unhandled")) fault = System.currentTimeMillis();
    }

    public boolean hasFault() {
        return fault != 0;
    }

    private void noteCrash() {
        long now = System.currentTimeMillis();
        if (crashNoted || fault == 0 || gameSeen == 0 || fault - gameSeen < SHORTEST_GAME || now - fault > 60000) return;
        crashNoted = true;
        GameFixes.onCrash(shortcut);
    }

    /** Zero when the game saved nothing since it started. Reads the save folders, so not for the main thread. */
    public long findLastSave() {
        synchronized (lock) {
            keeper.look();
            return keeper.getLastSave();
        }
    }

    /** Fills one of the five places with the saves as they are now. */
    public void save(int number, byte[] picture) throws IOException {
        synchronized (lock) {
            keeper.save(number, picture, System.currentTimeMillis());
        }
    }

    public void setPaused(boolean paused) {
        this.paused = paused;
    }

    public void finish() {
        ended = true;
        watch();
        interrupt();
        synchronized (lock) {
            keeper.look();
        }
    }

    /** A small picture of the game, taken by the graphics chip without slowing the game. Null when there is none. */
    public static void grab(XServerView view, Callback<byte[]> callback) {
        int width = view.getWidth(), height = view.getHeight();
        if (width < 1 || height < 1 || !view.getHolder().getSurface().isValid()) {
            callback.call(null);
            return;
        }
        Bitmap bitmap = Bitmap.createBitmap(WIDTH, Math.max(1, WIDTH * height / width), Bitmap.Config.ARGB_8888);
        try {
            PixelCopy.request(view, bitmap, (status) -> {
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                if (status == PixelCopy.SUCCESS) bitmap.compress(Bitmap.CompressFormat.JPEG, 85, out);
                bitmap.recycle();
                callback.call(status == PixelCopy.SUCCESS ? out.toByteArray() : null);
            }, new Handler(Looper.getMainLooper()));
        }
        catch (IllegalArgumentException e) {
            // The surface went away in between.
            callback.call(null);
        }
    }
}
