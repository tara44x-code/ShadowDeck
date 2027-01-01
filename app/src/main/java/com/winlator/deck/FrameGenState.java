package com.winlator.deck;

import com.winlator.core.FileUtils;

import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.channels.FileChannel;

/** What the layer inside the game reports: a few numbers in shared memory. See native/framegen/layer/report.hpp. */
public class FrameGenState {
    public static final int WAITING = 0, WORKING = 1, FAILED = 2, PREPARING = 3;
    private static final int MAGIC = 0x31474653, SIZE = 24;
    /** Without a new generated frame for this long, the game is back to real ones only. */
    private static final long STILL = 1000000000L;
    private final File folder;
    private final ByteBuffer shared;
    private long lastGenerated, lastChange;
    private boolean moved;

    /** Starts from nothing. */
    public FrameGenState(File folder) throws IOException {
        this.folder = folder;
        folder.mkdirs();
        reasonFile(folder).delete();
        try (RandomAccessFile file = new RandomAccessFile(stateFile(folder), "rw")) {
            file.setLength(0);
            file.setLength(SIZE);
            shared = file.getChannel().map(FileChannel.MapMode.READ_WRITE, 0, SIZE).order(ByteOrder.LITTLE_ENDIAN);
        }
    }

    static File stateFile(File folder) {
        return new File(folder, "state");
    }

    static File reasonFile(File folder) {
        return new File(folder, "reason");
    }

    public int state() {
        return shared.getInt(0) == MAGIC ? shared.getInt(4) : WAITING;
    }

    /** From here on the layer takes part in what the game draws. */
    public boolean hasBegun() {
        return state() == WORKING || state() == PREPARING || realFrames() > 0;
    }

    public long realFrames() {
        return shared.getLong(8);
    }

    public long generatedFrames() {
        return shared.getLong(16);
    }

    /** Goes by the frames themselves, so that everything else counts normally when the layer has given up. */
    public synchronized boolean isActive(long now) {
        long generated = generatedFrames();
        if (generated != lastGenerated) {
            lastGenerated = generated;
            lastChange = now;
            moved = true;
        }
        return moved && now - lastChange < STILL;
    }

    /** The same for a game that is over, from what is left in the file. */
    static boolean hadBegun(File folder) {
        byte[] data = stateFile(folder).isFile() ? FileUtils.read(stateFile(folder)) : null;
        if (data == null || data.length < SIZE) return false;
        ByteBuffer left = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN);
        int state = left.getInt(4);
        return left.getInt(0) == MAGIC && state != FAILED && (state != WAITING || left.getLong(8) > 0);
    }

    /** Empty when nothing went wrong. */
    public String reason() {
        return reason(folder);
    }

    static String reason(File folder) {
        File file = reasonFile(folder);
        return file.isFile() ? FileUtils.readString(file).trim() : "";
    }
}
