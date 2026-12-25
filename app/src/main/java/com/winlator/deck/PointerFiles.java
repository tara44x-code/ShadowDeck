package com.winlator.deck;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.DeflaterOutputStream;
import java.util.zip.InflaterInputStream;

/** Reads Windows pointers (.cur, .ani, .ico) and finds out from names or a pack's install.inf what each is for. */
public abstract class PointerFiles {
    private static final int WANTED_SIDE = 64, LARGEST_SIDE = 256;
    static final int MOST_PICTURES = 120;

    /** One picture. Either argb is there, or png still has to be decoded by whoever can. Hot spot -1: not known. */
    public static class Picture {
        public int width, height, hotX = -1, hotY = -1, delay = 100;
        public int[] argb;
        public byte[] png;
    }

    /** Empty when it is no pointer. */
    public static List<Picture> read(byte[] data) {
        ArrayList<Picture> pictures = new ArrayList<>();
        try {
            if (isPng(data, 0)) {
                Picture picture = new Picture();
                picture.png = data;
                pictures.add(picture);
            }
            else if (data.length > 12 && tag(data, 0).equals("RIFF") && tag(data, 8).equals("ACON")) readAnimation(data, pictures);
            else {
                Picture picture = readCursor(data);
                if (picture != null) pictures.add(picture);
            }
        }
        catch (RuntimeException e) {
            // Cut off or not what it says it is.
            pictures.clear();
        }
        return pictures;
    }

    private static boolean isPng(byte[] data, int at) {
        return data.length > at + 24 && data[at] == (byte)0x89 && data[at + 1] == 'P' && data[at + 2] == 'N' && data[at + 3] == 'G';
    }

    private static String tag(byte[] data, int at) {
        return new String(data, at, 4, StandardCharsets.ISO_8859_1);
    }

    private static Picture readCursor(byte[] data) {
        ByteBuffer in = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN);
        int type = in.getShort(2), count = in.getShort(4) & 0xffff;
        if (in.getShort(0) != 0 || type != 1 && type != 2) return null;
        int best = -1, bestScore = Integer.MIN_VALUE;
        for (int i = 0; i < count; i++) {
            int entry = 6 + i * 16, side = data[entry] & 0xff, size = in.getInt(entry + 8);
            if (side == 0) side = 256;
            // The smallest that is still sharp, and of equals the one with more colours.
            int score = (side >= WANTED_SIDE ? 100000 - side : side * 100) * 64 + Math.min(63, size / 1024);
            if (score > bestScore) {
                bestScore = score;
                best = entry;
            }
        }
        if (best < 0) return null;
        int offset = in.getInt(best + 12), size = in.getInt(best + 8);
        Picture picture;
        if (isPng(data, offset)) {
            picture = new Picture();
            picture.png = Arrays.copyOfRange(data, offset, Math.min(data.length, offset + size));
        }
        else picture = readBitmap(in, offset);
        if (picture != null && type == 2) {
            picture.hotX = in.getShort(best + 4) & 0xffff;
            picture.hotY = in.getShort(best + 6) & 0xffff;
        }
        return picture;
    }

    private static Picture readBitmap(ByteBuffer in, int at) {
        int header = in.getInt(at), width = in.getInt(at + 4), height = in.getInt(at + 8) / 2, bits = in.getShort(at + 14), used = in.getInt(at + 32);
        if (header < 40 || width < 1 || height < 1 || width > LARGEST_SIDE || height > LARGEST_SIDE || in.getInt(at + 16) != 0) return null;
        int colors = bits <= 8 ? (used > 0 && used <= 256 ? used : 1 << bits) : 0, palette = at + header, pixels = palette + colors * 4;
        int row = (width * bits + 31) / 32 * 4, maskRow = (width + 31) / 32 * 4, mask = pixels + row * height;
        Picture picture = new Picture();
        picture.width = width;
        picture.height = height;
        picture.argb = new int[width * height];
        boolean clear = true;
        for (int y = 0; y < height; y++) for (int x = 0; x < width; x++) {
            int line = pixels + (height - 1 - y) * row, color;
            if (bits == 32) color = in.getInt(line + x * 4);
            else if (bits == 24) color = 0xff000000 | (in.get(line + x * 3 + 2) & 0xff) << 16 | (in.get(line + x * 3 + 1) & 0xff) << 8 | in.get(line + x * 3) & 0xff;
            else if (bits == 8 || bits == 4 || bits == 1) {
                int index = (in.get(line + x * bits / 8) & 0xff) >> (8 - bits - x * bits % 8) & (1 << bits) - 1;
                color = index < colors ? 0xff000000 | in.getInt(palette + index * 4) : 0;
            }
            else return null;
            if (color >>> 24 != 0) clear = false;
            picture.argb[y * width + x] = color;
        }
        // The mask counts where the colours carry no transparency of their own.
        if (bits < 32 || clear) for (int y = 0; y < height; y++) for (int x = 0; x < width; x++) {
            int line = mask + (height - 1 - y) * maskRow;
            boolean hidden = line + x / 8 < in.limit() && (in.get(line + x / 8) >> (7 - x % 8) & 1) != 0;
            int color = picture.argb[y * width + x] & 0xffffff;
            // Hidden but coloured means "invert what lies below"; dark is the closest to that.
            picture.argb[y * width + x] = !hidden ? 0xff000000 | color : color != 0 ? 0xff000000 : 0;
        }
        return picture;
    }

    private static void readAnimation(byte[] data, List<Picture> pictures) {
        ByteBuffer in = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN);
        ArrayList<Picture> frames = new ArrayList<>();
        int[] rates = null, order = null;
        int rate = 6;
        for (int at = 12; at + 8 <= data.length;) {
            String name = tag(data, at);
            int size = in.getInt(at + 4), body = at + 8;
            if (size < 0) break;
            if (name.equals("anih")) rate = in.getInt(body + 28);
            else if (name.equals("rate") || name.equals("seq ")) {
                int[] values = new int[Math.min(size / 4, MOST_PICTURES)];
                for (int i = 0; i < values.length; i++) values[i] = in.getInt(body + i * 4);
                if (name.equals("rate")) rates = values;
                else order = values;
            }
            else if (name.equals("LIST") && tag(data, body).equals("fram")) {
                int end = Math.min(data.length, body + size);
                for (int icon = body + 4; icon + 8 <= end && frames.size() < MOST_PICTURES;) {
                    int length = in.getInt(icon + 4);
                    if (length < 0) break;
                    if (tag(data, icon).equals("icon")) frames.add(readCursor(Arrays.copyOfRange(data, icon + 8, Math.min(data.length, icon + 8 + length))));
                    icon += 8 + length + (length & 1);
                }
            }
            at = body + size + (size & 1);
        }
        int steps = order != null ? order.length : frames.size();
        for (int i = 0; i < steps; i++) {
            int index = order != null ? order[i] : i;
            Picture frame = index >= 0 && index < frames.size() ? frames.get(index) : null;
            if (frame == null) continue;
            Picture step = new Picture();
            step.width = frame.width;
            step.height = frame.height;
            step.argb = frame.argb;
            step.png = frame.png;
            step.hotX = frame.hotX;
            step.hotY = frame.hotY;
            // Sixtieths of a second.
            step.delay = Math.max(1, rates != null && i < rates.length ? rates[i] : rate) * 1000 / 60;
            pictures.add(step);
        }
    }

    // Shapes in the order of PointerShapes.OUTLINES.
    private static final int ARROW = 0, HAND = 1, BEAM = 2, BUSY = 3, WORKING = 4, WIDE = 5, TALL = 6, FALLING = 7, RISING = 8, MOVE = 9, CROSS = 10, NO = 11, HELP = 12;
    /** The order of a pointer scheme in the registry; -1 has no place here. */
    private static final int[] SCHEME = {ARROW, HELP, WORKING, BUSY, CROSS, BEAM, -1, NO, TALL, WIDE, FALLING, RISING, MOVE, -1, HAND};
    private static final String[] SCHEME_KEYS = {"pointer", "help", "work", "busy", "cross", "text", "handwrt", "unavailiable", "vert", "horz", "dgn1", "dgn2", "move", "alternate", "link"};

    /** What a file is for, going by its name, or -1. */
    static int shapeOf(String fileName) {
        String name = fileName.substring(Math.max(fileName.lastIndexOf('/'), fileName.lastIndexOf('\\')) + 1).replaceAll("\\.[^.]*$", "").toLowerCase(Locale.ENGLISH);
        List<String> words = Arrays.asList(name.split("[^\\p{L}]+"));
        String joined = String.join("", words);
        if (has(joined, "handwrit", "nwpen", "alternate", "uparrow", "person", "location") || words.contains("pen") || words.contains("up") || words.contains("pin")) return -1;
        if (has(joined, "help", "question", "مساعدة")) return HELP;
        if (has(joined, "nwse", "topleft", "bottomright") || has(joined, "diag", "dgn") && name.contains("1")) return FALLING;
        if (has(joined, "nesw", "topright", "bottomleft") || has(joined, "diag", "dgn") && name.contains("2")) return RISING;
        if (has(joined, "horz", "horiz", "sizewe", "leftright") || words.contains("ew") || words.contains("we")) return WIDE;
        if (has(joined, "vert", "sizens", "updown") || words.contains("ns")) return TALL;
        if (has(joined, "unavail", "notallowed", "forbidden", "blocked") || words.contains("no")) return NO;
        if (has(joined, "sizeall", "move", "fleur")) return MOVE;
        if (has(joined, "appstarting", "work", "background", "progress")) return WORKING;
        if (has(joined, "busy", "wait", "loading", "hourglass", "انتظار")) return BUSY;
        if (has(joined, "cross", "precision")) return CROSS;
        if (has(joined, "ibeam", "text", "beam", "كتابة") || words.contains("نص")) return BEAM;
        if (has(joined, "link", "hand") || words.contains("يد") || words.contains("رابط")) return HAND;
        if (has(joined, "arrow", "normal", "pointer", "default", "cursor", "select", "سهم", "مؤشر")) return ARROW;
        return -1;
    }

    private static boolean has(String name, String... parts) {
        for (String part : parts) if (name.contains(part)) return true;
        return false;
    }

    /** File name (lower case) to shape from a pack's .inf. */
    static HashMap<String, Integer> readInf(byte[] data) {
        String text = data.length > 1 && data[0] == (byte)0xff && data[1] == (byte)0xfe ? new String(data, StandardCharsets.UTF_16LE) : new String(data, StandardCharsets.ISO_8859_1);
        if (data.length > 2 && data[0] == (byte)0xef && data[1] == (byte)0xbb) text = new String(data, StandardCharsets.UTF_8);
        HashMap<String, Integer> shapes = new HashMap<>();
        Matcher named = Pattern.compile("(?im)^\\s*(\\w+)\\s*=\\s*\"?([^\"\\r\\n,]+\\.(?:cur|ani))\"?\\s*$").matcher(text);
        while (named.find()) {
            String key = named.group(1).toLowerCase(Locale.ENGLISH);
            for (int i = 0; i < SCHEME.length; i++) if (SCHEME[i] >= 0 && (key.equals(SCHEME_KEYS[i]) || SCHEME[i] == NO && key.startsWith("unavail"))) shapes.put(baseName(named.group(2)), SCHEME[i]);
        }
        if (!shapes.isEmpty()) return shapes;
        // Without names of their own the files stand in one line, in the order of the scheme.
        for (String line : text.split("[\\r\\n]+")) {
            if (!line.toLowerCase(Locale.ENGLISH).contains("schemes")) continue;
            Matcher file = Pattern.compile("(?i)([^\\\\/,\"%]+\\.(?:cur|ani))|,(?=,|\")").matcher(line);
            int index = 0;
            while (file.find() && index < SCHEME.length) {
                if (file.group(1) != null) {
                    if (SCHEME[index] >= 0) shapes.put(baseName(file.group(1)), SCHEME[index]);
                    index++;
                }
            }
        }
        return shapes;
    }

    static String baseName(String path) {
        return path.substring(Math.max(path.lastIndexOf('/'), path.lastIndexOf('\\')) + 1).trim().toLowerCase(Locale.ENGLISH);
    }

    /** All pictures must have their pixels by now. */
    static void write(List<Picture> pictures, OutputStream target) throws IOException {
        try (DataOutputStream out = new DataOutputStream(new DeflaterOutputStream(target))) {
            out.writeInt(pictures.size());
            for (Picture picture : pictures) {
                out.writeInt(picture.width);
                out.writeInt(picture.height);
                out.writeInt(picture.hotX);
                out.writeInt(picture.hotY);
                out.writeInt(picture.delay);
                ByteBuffer pixels = ByteBuffer.allocate(picture.argb.length * 4);
                pixels.asIntBuffer().put(picture.argb);
                out.write(pixels.array());
            }
        }
    }

    static List<Picture> load(InputStream source) throws IOException {
        ArrayList<Picture> pictures = new ArrayList<>();
        try (DataInputStream in = new DataInputStream(new InflaterInputStream(source))) {
            int count = in.readInt();
            if (count < 1 || count > MOST_PICTURES) throw new IOException("Damaged");
            for (int i = 0; i < count; i++) {
                Picture picture = new Picture();
                picture.width = in.readInt();
                picture.height = in.readInt();
                picture.hotX = in.readInt();
                picture.hotY = in.readInt();
                picture.delay = in.readInt();
                if (picture.width < 1 || picture.height < 1 || picture.width > LARGEST_SIDE || picture.height > LARGEST_SIDE) throw new IOException("Damaged");
                byte[] pixels = new byte[picture.width * picture.height * 4];
                in.readFully(pixels);
                picture.argb = new int[picture.width * picture.height];
                ByteBuffer.wrap(pixels).asIntBuffer().get(picture.argb);
                pictures.add(picture);
            }
        }
        return pictures;
    }
}
