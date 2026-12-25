package com.winlator.deck;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;

/**
 * Trainers that load a library into the game take the address of LoadLibrary from their own process, because Windows
 * keeps kernel32 at one address for everybody. Wine does the same, but gives out addresses from 0x600000000000 up,
 * and Android's processes end at 0x8000000000: every process then puts its libraries wherever there is room, and the
 * trainer sends the game into the middle of something else. This moves Wine's range to 64..128 GB, which is free in
 * every process. It is two numbers in init_memory() of wineserver (server/mapping.c).
 */
public abstract class AddressFix {
    /** mov rsi, size; mov rdi, base */
    private static final byte[] ORIGINAL = {0x48, (byte)0xbe, 0, 0, 0, 0, 0, 0x10, 0, 0, 0x48, (byte)0xbf, 0, 0, 0, 0, 0, 0x60, 0, 0};
    private static final byte[] REACHABLE = {0x48, (byte)0xbe, 0, 0, 0, 0, 0x10, 0, 0, 0, 0x48, (byte)0xbf, 0, 0, 0, 0, 0x10, 0, 0, 0};

    /**
     * Call while no Windows program runs. Returns whether the file now is as wanted; a wineserver that does not hold
     * these numbers exactly once is left alone.
     */
    public static boolean apply(File wineserver, boolean reachable) {
        byte[] wanted = reachable ? REACHABLE : ORIGINAL, other = reachable ? ORIGINAL : REACHABLE;
        File temp = new File(wineserver.getPath()+".tmp");
        try {
            byte[] data = read(wineserver);
            int place = find(data, other, 0);
            if (place < 0) return find(data, wanted, 0) >= 0;
            if (find(data, other, place + 1) >= 0 || find(data, wanted, 0) >= 0) return false;
            System.arraycopy(wanted, 0, data, place, wanted.length);
            try (FileOutputStream out = new FileOutputStream(temp)) {
                out.write(data);
                out.getFD().sync();
            }
            return temp.length() == data.length && temp.setReadable(true, false) && temp.setExecutable(true, false) && temp.renameTo(wineserver);
        }
        catch (IOException e) {
            return false;
        }
        finally {
            temp.delete();
        }
    }

    private static byte[] read(File file) throws IOException {
        byte[] data = new byte[(int)file.length()];
        try (InputStream in = new FileInputStream(file)) {
            int done = 0, count;
            while (done < data.length && (count = in.read(data, done, data.length - done)) > 0) done += count;
            if (done < data.length) throw new IOException("Cut off");
        }
        return data;
    }

    private static int find(byte[] data, byte[] pattern, int from) {
        search:
        for (int i = from; i <= data.length - pattern.length; i++) {
            for (int k = 0; k < pattern.length; k++) if (data[i + k] != pattern[k]) continue search;
            return i;
        }
        return -1;
    }

    /** For the tests: wineserver on|off */
    public static void main(String[] args) {
        System.exit(apply(new File(args[0]), args[1].equals("on")) ? 0 : 1);
    }
}
