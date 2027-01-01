package com.winlator.deck;

import android.content.Context;
import android.net.Uri;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.RandomAccessFile;
import java.util.HashSet;
import java.util.Set;

/**
 * The player's own Lossless.dll, which holds the shaders for frame generation. It is never part of the app and never
 * downloaded: the player picks it from the device, and a copy stays in the app's private folder.
 */
public abstract class LosslessFile {
    public enum Check {OK, UNREADABLE, NOT_A_LIBRARY, NOT_LOSSLESS, OTHER_VERSION}
    private static final long LARGEST = 256L << 20;
    private static final int RESOURCES = 2, RAW_DATA = 10;
    /** Numbers as in native/bloodframe/src/extract/extract.cpp: both sizes of model 3.1, its ready-made shaders in two precisions, and model 4. */
    private static final int FIRST = 255, LAST = 302, HALF = 49, FULL = 98, FIRST4 = 401, LAST4 = 432;
    private static final int COMPILED = 0x43425844, READY = 0x07230203;

    public static class Content {
        public Check check = Check.UNREADABLE;
        /** Has the shaders in the form Vulkan takes, so that nothing needs translating. */
        public boolean ready;
        /** Has model 4, as Lossless Scaling 3.3 and newer do. */
        public boolean model4;
    }

    public static File file(Context context) {
        return new File(context.getFilesDir(), "framegen/Lossless.dll");
    }

    public static boolean isReady(Context context) {
        return file(context).isFile();
    }

    /** Copies first and looks then, so that what was looked at is what gets used. What was there before stays unless the new file is good. */
    public static Check take(Context context, Uri uri) {
        File file = file(context), temp = new File(file.getPath()+".new");
        file.getParentFile().mkdirs();
        try (InputStream in = context.getContentResolver().openInputStream(uri); OutputStream out = new FileOutputStream(temp)) {
            if (in == null) return Check.UNREADABLE;
            byte[] buffer = new byte[65536];
            long total = 0;
            for (int count; (count = in.read(buffer)) > 0; out.write(buffer, 0, count)) {
                // Before the whole card is copied: a library starts with these two letters.
                if (total == 0 && (buffer[0] != 'M' || (count > 1 && buffer[1] != 'Z'))) return refuse(temp, Check.NOT_A_LIBRARY);
                if ((total += count) > LARGEST) return refuse(temp, Check.NOT_LOSSLESS);
            }
        }
        catch (IOException | RuntimeException e) {
            return refuse(temp, Check.UNREADABLE);
        }
        Check check = check(temp);
        if (check != Check.OK) return refuse(temp, check);
        return temp.renameTo(file) ? Check.OK : refuse(temp, Check.UNREADABLE);
    }

    private static Check refuse(File temp, Check check) {
        temp.delete();
        return check;
    }

    public static boolean delete(Context context) {
        File file = file(context);
        return !file.exists() || file.delete();
    }

    public static Check check(File file) {
        return look(file).check;
    }

    /** Reads the library's own table of contents, nothing in it is ever run. */
    public static Content look(File file) {
        Content content = new Content();
        try (RandomAccessFile in = new RandomAccessFile(file, "r")) {
            content.check = new Reader(in).check(content);
        }
        catch (IOException e) {
            // Ends before what its own headers promise, or cannot be read at all.
            content.check = file.length() > 0 && file.canRead() ? Check.NOT_A_LIBRARY : Check.UNREADABLE;
        }
        return content;
    }

    private static class Reader {
        private final RandomAccessFile in;
        private long resources, sectionAddress, sectionSize, sectionStart;

        Reader(RandomAccessFile in) {
            this.in = in;
        }

        private int u8(long at) throws IOException {
            in.seek(at);
            return in.readUnsignedByte();
        }

        private int u16(long at) throws IOException {
            in.seek(at);
            return Short.reverseBytes(in.readShort()) & 0xffff;
        }

        private long u32(long at) throws IOException {
            in.seek(at);
            return Integer.reverseBytes(in.readInt()) & 0xffffffffL;
        }

        Check check(Content content) throws IOException {
            if (u8(0) != 'M' || u8(1) != 'Z') return Check.NOT_A_LIBRARY;
            long header = u32(60);
            if (u32(header) != 0x4550) return Check.NOT_A_LIBRARY;
            int sections = u16(header + 6), optionalSize = u16(header + 20), flags = u16(header + 22), magic = u16(header + 24);
            boolean library = (flags & 0x2000) != 0;
            if (!library || (magic != 0x20b && magic != 0x10b)) return Check.NOT_A_LIBRARY;
            long directories = header + 24 + (magic == 0x20b ? 112 : 96);
            if (u32(directories - 4) <= RESOURCES) return Check.NOT_LOSSLESS;
            long address = u32(directories + RESOURCES * 8);
            if (address == 0) return Check.NOT_LOSSLESS;

            long table = header + 24 + optionalSize;
            for (int i = 0; i < sections && sectionSize == 0; i++) {
                long start = u32(table + i * 40 + 12), size = u32(table + i * 40 + 16);
                if (address < start || address >= start + size) continue;
                sectionAddress = start;
                sectionSize = size;
                sectionStart = u32(table + i * 40 + 20);
            }
            if (sectionSize == 0) return Check.NOT_LOSSLESS;
            resources = sectionStart + address - sectionAddress;
            long raw = child(resources, RAW_DATA);
            if (raw < 0) return Check.NOT_LOSSLESS;

            Set<Integer> compiled = new HashSet<>(), ready = new HashSet<>();
            int named = u16(raw + 12), numbered = u16(raw + 14);
            for (int i = named; i < named + numbered; i++) {
                int number = (int)u32(raw + 16 + i * 8L);
                int kind = kind(u32(raw + 20 + i * 8L));
                if (kind == COMPILED) compiled.add(number);
                else if (kind == READY) ready.add(number);
            }
            if (compiled.size() < 10) return Check.NOT_LOSSLESS;
            content.model4 = hasAll(compiled, FIRST4, LAST4);
            content.ready = hasAll(ready, FIRST + HALF, LAST + HALF) || hasAll(ready, FIRST + FULL, LAST + FULL);
            return hasAll(compiled, FIRST, LAST) || content.model4 ? Check.OK : Check.OTHER_VERSION;
        }

        private boolean hasAll(Set<Integer> numbers, int from, int to) {
            for (int number = from; number <= to; number++) if (!numbers.contains(number)) return false;
            return true;
        }

        /** @return where the folder with this number is, or -1 */
        private long child(long folder, int number) throws IOException {
            int named = u16(folder + 12), numbered = u16(folder + 14);
            for (int i = named; i < named + numbered; i++) {
                long offset = u32(folder + 20 + i * 8L);
                if (u32(folder + 16 + i * 8L) == number && (offset & 0x80000000L) != 0) return resources + (offset & 0x7fffffff);
            }
            return -1;
        }

        /** @return the first four letters, 0 when there is nothing of use */
        private int kind(long offset) throws IOException {
            if ((offset & 0x80000000L) == 0) return 0;
            // One folder per language; the first will do.
            long languages = resources + (offset & 0x7fffffff);
            if (u16(languages + 12) + u16(languages + 14) == 0) return 0;
            long entry = u32(languages + 20);
            if ((entry & 0x80000000L) != 0) return 0;
            long address = u32(resources + entry), size = u32(resources + entry + 4);
            if (size < 32 || address < sectionAddress || address + size > sectionAddress + sectionSize) return 0;
            long data = sectionStart + address - sectionAddress;
            return data + size <= in.length() ? (int)u32(data) : 0;
        }
    }
}
