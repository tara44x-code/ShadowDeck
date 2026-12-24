package com.winlator.deck;

import com.winlator.container.Shortcut;
import com.winlator.core.EnvVars;
import com.winlator.core.FileUtils;
import com.winlator.core.WineUtils;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.TreeSet;

/**
 * Which DirectX a game runs on. The choice belongs to the game: it can only be asked for a version it was built with.
 * Known engines take a start option or a line in their settings file. For the rest the newer versions are hidden, so
 * that the game falls back by itself.
 */
public abstract class DirectX {
    public static final int[] VERSIONS = {9, 11, 12};
    private static final String[] D3D10 = {"d3d10", "d3d10_1", "d3d10core"}, D3D11 = {"d3d11"}, D3D12 = {"d3d12", "d3d12core"};

    /** What the player picked, 0 for automatic. */
    public static int getChoice(Shortcut shortcut) {
        String value = shortcut.getExtra("directx");
        // Kept from version 1.4, which only knew this choice for Tomb Raider.
        if (value.isEmpty() && GameFixes.isTombRaider(shortcut.path) && shortcut.getExtra("tombRaiderDx").equals("11")) return 11;
        for (int version : VERSIONS) if (value.equals(String.valueOf(version))) return version;
        return 0;
    }

    public static void setChoice(Shortcut shortcut, int version) {
        shortcut.putExtra("directx", version == 0 ? null : String.valueOf(version));
        shortcut.putExtra("tombRaiderDx", null);
        shortcut.saveData();
    }

    private static File gameFile(Shortcut shortcut) {
        return new File(WineUtils.dosToUnixPath(shortcut.path, shortcut.container));
    }

    // ---- what the game can do

    /** Versions named inside the game, empty when nothing was found. Reads the whole program, so not for the main thread. */
    public static TreeSet<Integer> supported(Shortcut shortcut) {
        return supported(gameFile(shortcut));
    }

    static TreeSet<Integer> supported(File game) {
        TreeSet<Integer> found = new TreeSet<>();
        search(game, found);
        if (!found.isEmpty()) return found;
        // Small starters keep the engine in a library beside them.
        for (File file : libraries(game)) {
            String name = file.getName().toLowerCase(Locale.ENGLISH);
            if (!name.matches("(d3d|dxgi|dxcompiler|nv|gfsdk|amd|ati|sl\\.|steam|eos|galaxy|msvc|vcruntime|api-ms|physx|bink|fmod|dbghelp).*")) search(file, found);
        }
        return found;
    }

    private static List<File> libraries(File game) {
        ArrayList<File> result = new ArrayList<>();
        File[] all = game.getParentFile() != null ? game.getParentFile().listFiles((dir, name) -> name.toLowerCase(Locale.ENGLISH).endsWith(".dll")) : null;
        if (all != null) for (File file : all) if (result.size() < 80) result.add(file);
        return result;
    }

    private static void search(File file, TreeSet<Integer> found) {
        byte[] buffer = new byte[1 << 20];
        int kept = 0;
        try (InputStream in = new FileInputStream(file)) {
            for (int read; (read = in.read(buffer, kept, buffer.length - kept)) > 0; ) {
                int length = kept + read;
                searchNames(buffer, length, found);
                if (found.size() == VERSIONS.length) return;
                kept = Math.min(length, 24);
                System.arraycopy(buffer, length - kept, buffer, 0, kept);
            }
        }
        catch (IOException e) {}
    }

    /** "d3d9.dll" and so on, in one or two bytes per letter. */
    static void searchNames(byte[] data, int length, TreeSet<Integer> found) {
        for (int i = 0; i + 8 <= length; i++) {
            if (data[i] != 'd' && data[i] != 'D') continue;
            for (int step = 1; step <= 2; step++) {
                if (letter(data, i + step, length) != '3' || letter(data, i + step * 2, length) != 'd') continue;
                StringBuilder name = new StringBuilder();
                for (int p = i + step * 3; name.length() < 6; p += step) name.append((char)letter(data, p, length));
                String text = name.toString();
                if (text.startsWith("9.dll")) found.add(9);
                else if (text.equals("11.dll")) found.add(11);
                else if (text.equals("12.dll")) found.add(12);
            }
        }
    }

    private static int letter(byte[] data, int at, int length) {
        return at < length ? Character.toLowerCase(data[at] & 0xff) : 0;
    }

    /** Libraries the program cannot start without, in small letters. */
    static List<String> imports(File file) {
        ArrayList<String> names = new ArrayList<>();
        try (RandomAccessFile in = new RandomAccessFile(file, "r")) {
            int pe = le32(in, 0x3c);
            if (le32(in, pe) != 0x4550) return names;
            int sections = le32(in, pe + 4) >>> 16, optional = pe + 24, table = optional + (le32(in, pe + 20) & 0xffff);
            int entry = le32(in, optional + ((le32(in, optional) & 0xffff) == 0x20b ? 112 : 96) + 8);
            for (int at = offset(in, table, sections, entry); entry != 0 && names.size() < 400; at += 20) {
                int name = le32(in, at + 12);
                if (name == 0) break;
                in.seek(offset(in, table, sections, name));
                StringBuilder text = new StringBuilder();
                for (int c; (c = in.read()) > 0 && text.length() < 100; ) text.append((char)c);
                names.add(text.toString().toLowerCase(Locale.ENGLISH));
            }
        }
        catch (IOException e) {}
        return names;
    }

    private static int le32(RandomAccessFile in, int at) throws IOException {
        in.seek(at & 0xffffffffL);
        return Integer.reverseBytes(in.readInt());
    }

    private static int offset(RandomAccessFile in, int table, int sections, int rva) throws IOException {
        for (int i = 0; i < sections; i++) {
            int start = le32(in, table + i * 40 + 12), size = Math.max(le32(in, table + i * 40 + 8), le32(in, table + i * 40 + 16));
            if (rva >= start && rva < start + size) return rva - start + le32(in, table + i * 40 + 20);
        }
        throw new IOException();
    }

    // ---- asking for it

    /** Start options for the game's engine, with a leading space, or nothing. */
    public static String arguments(Shortcut shortcut) {
        int version = getChoice(shortcut);
        return version == 0 || shortcut.isLinkPath() ? "" : arguments(gameFile(shortcut), version);
    }

    static String arguments(File game, int version) {
        File dir = game.getParentFile();
        if (dir == null) return "";
        String name = FileUtils.getBasename(game.getName());
        if (new File(dir, "UnityPlayer.dll").isFile() || new File(dir, name+"_Data").isDirectory()) return " -force-d3d"+version;
        String path = game.getPath().replace('\\', '/').toLowerCase(Locale.ENGLISH);
        if (path.contains("/binaries/win") || new File(dir, "Engine/Binaries").isDirectory()) return " -dx"+version;
        return "";
    }

    public static void apply(Shortcut shortcut, EnvVars envVars) {
        int version = getChoice(shortcut);
        // Tomb Raider keeps its choice in the registry, see GameFixes.
        if (version == 0 || shortcut.isLinkPath() || GameFixes.isTombRaider(shortcut.path)) return;
        File game = gameFile(shortcut);
        if (new File(game.getParentFile(), "re_chunk_000.pak").isFile() && version >= 11) setResidentEvilConfig(game.getParentFile(), version);

        String hidden = hidden(game, version);
        if (!hidden.isEmpty()) {
            String before = envVars.get("WINEDLLOVERRIDES");
            envVars.put("WINEDLLOVERRIDES", before.isEmpty() ? hidden : before+";"+hidden);
        }
        if (version == 12 && !envVars.get("VKD3D_FEATURE_LEVEL").startsWith("12")) envVars.put("VKD3D_FEATURE_LEVEL", "12_1");
    }

    /** Everything newer than the wanted version, unless a part of the game cannot be loaded without it. */
    static String hidden(File game, int version) {
        ArrayList<String> names = new ArrayList<>();
        if (version == 9) for (String[] group : new String[][]{D3D10, D3D11}) names.addAll(java.util.Arrays.asList(group));
        if (version <= 11) names.addAll(java.util.Arrays.asList(D3D12));
        if (names.isEmpty()) return "";
        ArrayList<File> files = new ArrayList<>(libraries(game));
        files.add(game);
        for (File file : files) for (String needed : imports(file)) names.remove(needed.replace(".dll", ""));
        return names.isEmpty() ? "" : String.join(",", names)+"=d";
    }

    /** The engine of the newer Resident Evil and Devil May Cry games writes its choice into a text file beside the game. */
    static void setResidentEvilConfig(File dir, int version) {
        File[] files = dir.listFiles((parent, name) -> name.toLowerCase(Locale.ENGLISH).endsWith("config.ini"));
        if (files != null) for (File file : files) {
            try {
                String text = new String(Files.readAllBytes(file.toPath()), StandardCharsets.ISO_8859_1);
                String changed = text.replaceAll("(?m)^(Capability|TargetPlatform)=DirectX1[12]", "$1=DirectX"+version);
                if (!changed.equals(text)) Files.write(file.toPath(), changed.getBytes(StandardCharsets.ISO_8859_1));
            }
            catch (IOException e) {}
        }
    }
}
