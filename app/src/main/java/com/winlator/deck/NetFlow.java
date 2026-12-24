package com.winlator.deck;

import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.TreeSet;

/**
 * Many .NET trainers are packed by tools that chop their code into pieces and jump back and forth between them with
 * values still on the stack. .NET runs that; Mono reads code from top to bottom, does not know those values yet when it
 * meets such a piece, and refuses the whole program before it can show a window. This puts the pieces back into an
 * order in which every one comes after a piece that leads to it. Nothing the program does is changed or removed.
 */
public class NetFlow {
    private static final int RVA_ALIGN = 4;
    private final byte[] file;
    private final ByteBuffer data;
    private final int[][] sections;
    private int changedMethods = 0;

    /** The program with its code in order, or null when there is nothing to do or the file is not understood. */
    public static byte[] straighten(byte[] file) {
        try {
            return new NetFlow(file).run();
        }
        catch (RuntimeException e) {
            return null;
        }
    }

    static int countChanges(byte[] file) {
        NetFlow flow = new NetFlow(file);
        flow.run();
        return flow.changedMethods;
    }

    private NetFlow(byte[] file) {
        this.file = file;
        data = ByteBuffer.wrap(file).order(ByteOrder.LITTLE_ENDIAN);
        int pe = data.getInt(0x3c), count = u16(pe + 6), table = pe + 24 + u16(pe + 20);
        if (data.getInt(pe) != 0x4550) throw new IllegalArgumentException();
        sections = new int[count][];
        for (int i = 0; i < count; i++) {
            int at = table + i * 40;
            sections[i] = new int[]{data.getInt(at + 12), Math.max(data.getInt(at + 8), data.getInt(at + 16)), data.getInt(at + 20), data.getInt(at + 16)};
        }
    }

    private int u8(int at) {
        return file[at] & 0xff;
    }

    private int u16(int at) {
        return data.getShort(at) & 0xffff;
    }

    private int offset(int rva) {
        for (int[] s : sections) if (rva >= s[0] && rva < s[0] + s[1]) return rva - s[0] + s[2];
        throw new IllegalArgumentException();
    }

    // ---- file

    private byte[] run() {
        int pe = data.getInt(0x3c), optional = pe + 24;
        boolean wide = u16(optional) == 0x20b;
        int directories = optional + (wide ? 112 : 96), clr = data.getInt(directories + 14 * 8);
        if (clr == 0) return null;
        int[] methods = methodRows(offset(data.getInt(offset(clr) + 8)));

        // The new code goes behind the last section, which moves to the end of the file for that. Many programs have
        // no room left in their header for one more section.
        int sectionAlign = data.getInt(optional + 32), fileAlign = data.getInt(optional + 36), last = 0;
        for (int i = 1; i < sections.length; i++) if (sections[i][0] > sections[last][0]) last = i;
        int kept = align(sections[last][1], RVA_ALIGN), newRva = sections[last][0] + kept, header = pe + 24 + u16(pe + 20) + last * 40;

        ByteArrayOutputStream code = new ByteArrayOutputStream();
        HashMap<Integer, Integer> moved = new HashMap<>();
        HashSet<Integer> untouched = new HashSet<>();
        for (int row : methods) {
            int rva = data.getInt(row);
            if (rva == 0 || moved.containsKey(rva) || !untouched.add(rva)) continue;
            byte[] body;
            try {
                body = new Method(offset(rva)).rebuild();
            }
            catch (RuntimeException e) {
                body = null;
            }
            if (body == null) continue;
            while (code.size() % RVA_ALIGN != 0) code.write(0);
            moved.put(rva, newRva + code.size());
            code.write(body, 0, body.length);
        }
        changedMethods = moved.size();
        if (moved.isEmpty()) return null;

        int newRaw = align(file.length, fileAlign), total = kept + code.size(), rawSize = align(total, fileAlign);
        ByteBuffer out = ByteBuffer.wrap(Arrays.copyOf(file, newRaw + rawSize)).order(ByteOrder.LITTLE_ENDIAN);
        System.arraycopy(file, sections[last][2], out.array(), newRaw, Math.min(sections[last][3], kept));
        System.arraycopy(code.toByteArray(), 0, out.array(), newRaw + kept, code.size());
        for (int row : methods) {
            Integer to = moved.get(data.getInt(row));
            if (to != null) out.putInt(row, to);
        }
        out.putInt(header + 8, total);
        out.putInt(header + 16, rawSize);
        out.putInt(header + 20, newRaw);
        // Readable code that stays loaded: the last section is often marked as only needed at the start.
        out.putInt(header + 36, (data.getInt(header + 36) | 0x60000020) & ~0x02000000);
        out.putInt(optional + 56, align(sections[last][0] + total, sectionAlign));
        out.putInt(optional + 64, 0);
        // A signature over the old contents.
        out.putLong(directories + 4 * 8, 0);
        return out.array();
    }

    private static int align(int value, int to) {
        return (value + to - 1) / to * to;
    }

    /** File offsets of all MethodDef rows; each starts with the address of the method's body. */
    private int[] methodRows(int metadata) {
        int at = metadata + 16 + data.getInt(metadata + 12), streams = u16(at + 2), tables = -1;
        at += 4;
        for (int i = 0; i < streams; i++) {
            StringBuilder name = new StringBuilder();
            for (int p = at + 8; file[p] != 0; p++) name.append((char)file[p]);
            if (name.toString().equals("#~") || name.toString().equals("#-")) tables = metadata + data.getInt(at);
            at += 8 + (name.length() / 4 + 1) * 4;
        }
        int heaps = u8(tables + 6), string = (heaps & 1) != 0 ? 4 : 2, guid = (heaps & 2) != 0 ? 4 : 2, blob = (heaps & 4) != 0 ? 4 : 2;
        long valid = data.getLong(tables + 8);
        int[] rows = new int[64];
        at = tables + 24;
        for (int i = 0; i < 64; i++) if ((valid >> i & 1) != 0) {
            rows[i] = data.getInt(at);
            at += 4;
        }
        if ((heaps & 0x40) != 0) at += 4;
        int typeDefOrRef = Math.max(rows[2], Math.max(rows[1], rows[0x1b])) >= 1 << 14 ? 4 : 2;
        int scope = Math.max(Math.max(rows[0], rows[0x1a]), Math.max(rows[0x23], rows[1])) >= 1 << 14 ? 4 : 2;
        int field = index(rows[4]), method = index(rows[6]);
        at += rows[0] * (2 + string + guid * 3) + rows[1] * (scope + string * 2) + rows[2] * (4 + string * 2 + typeDefOrRef + field + method)
            + rows[3] * field + rows[4] * (2 + string + blob) + rows[5] * method;
        int size = 8 + string + blob + index(rows[8]);
        int[] result = new int[rows[6]];
        for (int i = 0; i < result.length; i++) result[i] = at + i * size;
        return result;
    }

    private static int index(int rows) {
        return rows > 0xffff ? 4 : 2;
    }

    // ---- one method

    private static class Block {
        int start, end;
        /** Where the last instruction begins when it is a jump that gets written anew, otherwise the end. */
        int copyEnd;
        /** Block that follows without a jump, or that an unconditional jump leads to. */
        int next = -1;
        /** Long form of the closing instruction: 0 when there is none to write. */
        int jump;
        int[] targets = {};
        Region region;
        int placedAt = -1;
    }

    /** A protected range or a handler: its blocks have to stay together. */
    private static class Region {
        int start, end;
        Region parent;
        final List<Region> handlers = new ArrayList<>();
        boolean placed;
        int from = Integer.MAX_VALUE, to = -1;

        Region(int start, int end) {
            this.start = start;
            this.end = end;
        }

        boolean contains(Region other) {
            return start <= other.start && end >= other.end;
        }

        boolean holds(Region other) {
            for (; other != null; other = other.parent) if (other == this) return true;
            return false;
        }
    }

    private class Method {
        final int code, size, maxStack, locals, flags;
        final List<int[]> clauses = new ArrayList<>();
        final List<Region> regions = new ArrayList<>();
        final List<Block> order = new ArrayList<>();
        HashMap<Integer, Block> blocks;

        Method(int at) {
            if ((u8(at) & 3) == 2) {
                code = at + 1;
                size = u8(at) >> 2;
                maxStack = 8;
                locals = 0;
                flags = 0;
            }
            else {
                flags = u16(at) & 0xfff;
                maxStack = u16(at + 2);
                size = data.getInt(at + 4);
                locals = data.getInt(at + 8);
                code = at + (u16(at) >> 12) * 4;
                if ((flags & 8) != 0) readClauses((code + size + 3) & ~3);
            }
        }

        private void readClauses(int at) {
            int kind = u8(at);
            if ((kind & 0x3f) != 1 || (kind & 0x80) != 0) throw new IllegalArgumentException();
            boolean fat = (kind & 0x40) != 0;
            int length = fat ? data.getInt(at) >>> 8 : u8(at + 1);
            for (int i = 0; i < (length - 4) / (fat ? 24 : 12); i++) {
                int p = at + 4 + i * (fat ? 24 : 12);
                int[] c = fat ? new int[]{data.getInt(p), data.getInt(p + 4), data.getInt(p + 8), data.getInt(p + 12), data.getInt(p + 16), data.getInt(p + 20)}
                    : new int[]{u16(p), u16(p + 2), u8(p + 4), u16(p + 5), u8(p + 7), data.getInt(p + 8)};
                // Filters come in two linked parts. They are rare, and such a method is left alone.
                if (c[0] == 1) throw new IllegalArgumentException();
                clauses.add(c);
            }
        }

        /** Null when every piece can already be read from top to bottom. */
        byte[] rebuild() {
            if (size == 0) return null;
            TreeSet<Integer> leaders = new TreeSet<>();
            leaders.add(0);
            List<int[]> jumps = new ArrayList<>();
            boolean[] begins = new boolean[size + 1];
            begins[size] = true;
            for (int at = 0; at < size; ) {
                begins[at] = true;
                int op = u8(code + at), length = length(at);
                boolean ends = op == 0x2a || op == 0x7a || op == 0xdc || op == 0x27 || op == 0xfe && (u8(code + at + 1) == 0x1a || u8(code + at + 1) == 0x11);
                int[] targets = targets(at, length);
                if (targets != null || ends) {
                    jumps.add(new int[]{at, at + length});
                    leaders.add(at + length);
                    if (targets != null) for (int target : targets) leaders.add(target);
                }
                at += length;
            }
            for (int[] c : clauses) Collections.addAll(leaders, c[1], c[1] + c[2], c[3], c[3] + c[4]);
            for (int leader : leaders) if (leader < 0 || leader > size || !begins[leader]) throw new IllegalArgumentException();
            leaders.remove(size);

            buildRegions();
            buildBlocks(leaders, jumps);
            if (readable(leaders)) return null;
            Region root = regions.get(0);
            place(root, blocks.get(0), new ArrayDeque<>());
            return write();
        }

        private int length(int at) {
            int op = u8(code + at);
            if (op == 0xfe) {
                int second = u8(code + at + 1);
                if (second == 0x06 || second == 0x07 || second == 0x15 || second == 0x16 || second == 0x1c) return 6;
                if (second >= 0x09 && second <= 0x0e) return 4;
                return second == 0x12 || second == 0x19 ? 3 : 2;
            }
            if (op >= 0x0e && op <= 0x13 || op == 0x1f || op >= 0x2b && op <= 0x37 || op == 0xde) return 2;
            if (op == 0x21 || op == 0x23) return 9;
            if (op == 0x45) return 5 + data.getInt(code + at + 1) * 4;
            if (op == 0x20 || op == 0x22 || op >= 0x27 && op <= 0x29 || op >= 0x38 && op <= 0x44 || op >= 0x6f && op <= 0x75 || op == 0x79 || op >= 0x7b && op <= 0x81
                || op == 0x8c || op == 0x8d || op == 0x8f || op >= 0xa3 && op <= 0xa5 || op == 0xc2 || op == 0xc6 || op == 0xd0 || op == 0xdd) return 5;
            return 1;
        }

        private int[] targets(int at, int length) {
            int op = u8(code + at), next = at + length;
            if (op >= 0x2b && op <= 0x37 || op == 0xde) return new int[]{next + file[code + at + 1]};
            if (op >= 0x38 && op <= 0x44 || op == 0xdd) return new int[]{next + data.getInt(code + at + 1)};
            if (op != 0x45) return null;
            int[] result = new int[data.getInt(code + at + 1)];
            for (int i = 0; i < result.length; i++) result[i] = next + data.getInt(code + at + 5 + i * 4);
            return result;
        }

        private Region region(int start, int end) {
            for (Region r : regions) if (r.start == start && r.end == end && r != regions.get(0)) return r;
            Region r = new Region(start, end);
            regions.add(r);
            return r;
        }

        private void buildRegions() {
            regions.add(new Region(0, size));
            for (int[] c : clauses) {
                Region guarded = region(c[1], c[1] + c[2]), handler = region(c[3], c[3] + c[4]);
                if (!guarded.handlers.contains(handler)) guarded.handlers.add(handler);
            }
            for (int i = 1; i < regions.size(); i++) {
                Region r = regions.get(i), best = regions.get(0);
                for (int j = 1; j < regions.size(); j++) {
                    Region other = regions.get(j);
                    if (other != r && other.contains(r) && best.contains(other)) best = other;
                    if (other.start < r.end && r.start < other.end && !other.contains(r) && !r.contains(other)) throw new IllegalArgumentException();
                }
                r.parent = best;
            }
        }

        private void buildBlocks(TreeSet<Integer> leaders, List<int[]> jumps) {
            blocks = new HashMap<>();
            HashMap<Integer, Integer> closing = new HashMap<>();
            for (int[] jump : jumps) closing.put(jump[1], jump[0]);
            for (int start : leaders) {
                Block block = new Block();
                Integer next = leaders.higher(start), last;
                block.start = start;
                block.end = next != null ? next : size;
                block.copyEnd = block.end;
                block.region = regions.get(0);
                for (Region r : regions) if (r.start <= start && r.end >= block.end && block.region.contains(r)) block.region = r;
                last = closing.get(block.end);
                boolean falls = true;
                if (last != null && last >= start) {
                    int op = u8(code + last);
                    int[] targets = targets(last, block.end - last);
                    if (targets == null) falls = false;
                    else {
                        block.copyEnd = last;
                        if (op == 0x2b || op == 0x38) {
                            block.next = targets[0];
                            falls = false;
                        }
                        else {
                            block.targets = targets;
                            block.jump = op == 0x45 ? op : op == 0xde || op == 0xdd ? 0xdd : op < 0x38 ? op + 0x0d : op;
                            falls = block.jump != 0xdd;
                        }
                    }
                }
                if (falls) {
                    if (block.end >= size) throw new IllegalArgumentException();
                    block.next = block.end;
                }
                blocks.put(start, block);
            }
        }

        /** Follows the code the way Mono reads it: a piece nothing above leads to is taken to start with an empty stack. */
        private boolean readable(TreeSet<Integer> leaders) {
            HashSet<Integer> known = new HashSet<>();
            known.add(0);
            for (int[] c : clauses) Collections.addAll(known, c[1], c[3]);
            boolean dead = false;
            for (int start : leaders) {
                if (!known.contains(start)) {
                    dead = true;
                    continue;
                }
                Block block = blocks.get(start);
                if (block.next >= 0) known.add(block.next);
                for (int target : block.targets) known.add(target);
            }
            return !dead;
        }

        /**
         * Puts down everything in this region that can be reached from the given block. Whatever lies outside is handed
         * back to the region around it.
         */
        private void place(Region region, Block entry, ArrayDeque<Block> outside) {
            ArrayDeque<Block> waiting = new ArrayDeque<>();
            region.placed = true;
            region.from = Math.min(region.from, order.size());
            waiting.push(entry);
            while (!waiting.isEmpty()) {
                Block block = waiting.pop();
                if (block.placedAt >= 0) continue;
                if (!region.holds(block.region)) {
                    outside.addLast(block);
                    continue;
                }
                if (block.region != region) {
                    Region child = block.region;
                    while (child.parent != region) child = child.parent;
                    // Protected code can only be entered at its beginning, and only once be put down.
                    if (child.placed || child.start != block.start) throw new IllegalArgumentException();
                    ArrayDeque<Block> found = new ArrayDeque<>();
                    placeWithHandlers(child, found);
                    while (!found.isEmpty()) waiting.push(found.pollLast());
                    continue;
                }
                block.placedAt = order.size();
                order.add(block);
                for (int i = block.targets.length - 1; i >= 0; i--) waiting.push(blocks.get(block.targets[i]));
                if (block.next >= 0) waiting.push(blocks.get(block.next));
            }
            region.to = order.size();
        }

        private void placeWithHandlers(Region region, ArrayDeque<Block> found) {
            place(region, blocks.get(region.start), found);
            for (Region handler : region.handlers) if (!handler.placed) placeWithHandlers(handler, found);
        }

        private byte[] write() {
            int[] at = new int[order.size() + 1];
            boolean[] joins = new boolean[order.size()];
            int length = 0;
            for (int i = 0; i < order.size(); i++) {
                Block block = order.get(i);
                at[i] = length;
                length += block.copyEnd - block.start;
                if (block.jump == 0x45) length += 5 + block.targets.length * 4;
                else if (block.jump != 0) length += 5;
                joins[i] = block.next < 0 || i + 1 < order.size() && order.get(i + 1).start == block.next;
                if (!joins[i]) length += 5;
            }
            at[order.size()] = length;
            int codeEnd = 12 + length, total = clauses.isEmpty() ? codeEnd : ((codeEnd + 3) & ~3) + 4 + clauses.size() * 24;
            ByteBuffer out = ByteBuffer.allocate(total).order(ByteOrder.LITTLE_ENDIAN);
            // Protectors often leave a stack size behind that no longer fits; a larger one does no harm.
            out.putShort((short)(0x3003 | (flags & 0x10) | (clauses.isEmpty() ? 0 : 8))).putShort((short)Math.min(0xffff, Math.max(maxStack, 48))).putInt(length).putInt(locals);
            for (int i = 0; i < order.size(); i++) {
                Block block = order.get(i);
                out.put(file, code + block.start, block.copyEnd - block.start);
                if (block.jump == 0x45) {
                    out.put((byte)0x45).putInt(block.targets.length);
                    int next = out.position() + block.targets.length * 4 - 12;
                    for (int target : block.targets) out.putInt(at[blocks.get(target).placedAt] - next);
                }
                else if (block.jump != 0) jump(out, block.jump, at[blocks.get(block.targets[0]).placedAt]);
                if (!joins[i]) jump(out, 0x38, at[blocks.get(block.next).placedAt]);
            }
            if (!clauses.isEmpty()) {
                out.position((codeEnd + 3) & ~3);
                out.putInt(0x41 | (4 + clauses.size() * 24) << 8);
                for (int[] c : clauses) {
                    Region guarded = region(c[1], c[1] + c[2]), handler = region(c[3], c[3] + c[4]);
                    if (!guarded.placed || !handler.placed) throw new IllegalArgumentException();
                    out.putInt(c[0]).putInt(at[guarded.from]).putInt(at[guarded.to] - at[guarded.from]).putInt(at[handler.from]).putInt(at[handler.to] - at[handler.from]).putInt(c[5]);
                }
            }
            return out.array();
        }

        private void jump(ByteBuffer out, int op, int target) {
            out.put((byte)op);
            int next = out.position() + 4 - 12;
            out.putInt(target - next);
        }
    }
}
