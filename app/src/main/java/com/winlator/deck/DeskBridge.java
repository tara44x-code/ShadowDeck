package com.winlator.deck;

import android.content.Context;

import com.winlator.container.Container;
import com.winlator.core.FileUtils;
import com.winlator.winhandler.WinHandler;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

/** Hands work to tools/desk inside Windows. Long or Arabic text goes through files: the bridge cannot carry it. */
class DeskBridge {
    static final String PROGRAM = "C:\\ShadowDeck\\desk.exe";
    private final WinHandler winHandler;
    private final File folder;

    DeskBridge(Container container, WinHandler winHandler) {
        this.winHandler = winHandler;
        folder = folder(container);
    }

    private static File folder(Container container) {
        return new File(container.getRootDir(), ".wine/drive_c/ShadowDeck");
    }

    /** Before Windows starts. False when this build carries no helper; the classic desktop is used then. */
    static boolean prepare(Context context, Container container) {
        File folder = folder(container), temp = new File(folder, "desk.tmp");
        folder.mkdirs();
        FileUtils.copy(context, "desk.exe", temp);
        return temp.length() > 0 && temp.renameTo(new File(folder, "desk.exe"));
    }

    boolean write(String name, String text) {
        File temp = new File(folder, name+".new");
        try (FileOutputStream out = new FileOutputStream(temp)) {
            out.write(text.getBytes(StandardCharsets.UTF_8));
        }
        catch (IOException e) {
            return false;
        }
        return temp.renameTo(new File(folder, name));
    }

    /** Null while it is not there. It is taken away, so that it answers only once. */
    String take(String name) {
        File file = new File(folder, name);
        if (!file.isFile()) return null;
        byte[] bytes = FileUtils.read(file);
        file.delete();
        return bytes != null ? new String(bytes, StandardCharsets.UTF_8) : "";
    }

    void call(String task) {
        winHandler.exec(PROGRAM, task);
    }
}
