package com.winlator.deck;

import android.app.ActivityManager;
import android.content.Context;

import com.winlator.core.Callback;
import com.winlator.core.FileUtils;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.io.IOException;
import java.util.Locale;

/**
 * Notes the game's memory in its log. A game that closes by itself leaves no message when it ran out of 32-bit
 * addresses or when Android ended it, and these numbers tell the two apart.
 */
class MemoryWatch extends Thread {
    private static final int INTERVAL = 10000;
    private final Context context;
    private final String program;
    private final Callback<String> log;

    MemoryWatch(Context context, String gamePath, Callback<String> log) {
        super("MemoryWatch");
        this.context = context.getApplicationContext();
        program = program(gamePath);
        this.log = log;
        setDaemon(true);
        setPriority(MIN_PRIORITY);
    }

    @Override
    public void run() {
        ActivityManager manager = (ActivityManager)context.getSystemService(Context.ACTIVITY_SERVICE);
        ActivityManager.MemoryInfo info = new ActivityManager.MemoryInfo();
        long start = System.currentTimeMillis();
        boolean seen = false;
        try {
            while (!isInterrupted()) {
                sleep(INTERVAL);
                File process = findGame(program);
                long seconds = (System.currentTimeMillis() - start) / 1000;
                manager.getMemoryInfo(info);
                String free = (info.availMem >> 20)+" MB free"+(info.lowMemory ? " (LOW)" : "");
                if (process != null) {
                    seen = true;
                    log.call("memory at "+seconds+" s: game "+residentMB(process)+" MB, addresses "+lowAddressesMB(process)+" of 4096 MB, tablet "+free);
                }
                else if (seen) {
                    log.call("memory at "+seconds+" s: the game's process has ended, tablet "+free);
                    seen = false;
                }
            }
        }
        catch (InterruptedException e) {}
    }

    static String program(String gamePath) {
        return FileUtils.getName(gamePath.replace('\\', '/')).toLowerCase(Locale.ENGLISH);
    }

    /** Several helpers carry the game's name on their command line; the game is the one using the memory. */
    static File findGame(String program) {
        File[] all = new File("/proc").listFiles((dir, name) -> Character.isDigit(name.charAt(0)));
        File best = null;
        long most = 0;
        if (all != null) for (File process : all) {
            String command = firstLine(new File(process, "cmdline")).toLowerCase(Locale.ENGLISH);
            if (!command.contains(program)) continue;
            long size = residentMB(process);
            if (size > most) {
                most = size;
                best = process;
            }
        }
        return best;
    }

    private static String firstLine(File file) {
        try (BufferedReader reader = new BufferedReader(new FileReader(file))) {
            String line = reader.readLine();
            return line != null ? line : "";
        }
        catch (IOException e) {
            return "";
        }
    }

    private static long residentMB(File process) {
        String[] parts = firstLine(new File(process, "statm")).split(" ");
        try {
            return parts.length > 1 ? Long.parseLong(parts[1]) >> 8 : 0;
        }
        catch (NumberFormatException e) {
            return 0;
        }
    }

    private static long lowAddressesMB(File process) {
        try (BufferedReader reader = new BufferedReader(new FileReader(new File(process, "maps")))) {
            return lowAddresses(reader.lines()::iterator) >> 20;
        }
        catch (IOException | RuntimeException e) {
            return -1;
        }
    }

    /** Bytes in use below 4 GB; ranges without any access are only reserved. */
    static long lowAddresses(Iterable<String> maps) {
        long total = 0;
        for (String line : maps) {
            int dash = line.indexOf('-'), space = line.indexOf(' ');
            if (dash < 1 || space < dash || line.startsWith("---", space + 1)) continue;
            long from = Long.parseLong(line.substring(0, dash), 16), to = Long.parseLong(line.substring(dash + 1, space), 16);
            if (to <= 0x100000000L) total += to - from;
        }
        return total;
    }
}
