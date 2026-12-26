package com.winlator.deck;

import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;

/**
 * Many games build their shaders at start with Microsoft's compiler (d3dcompiler, d3dx9). Wine's own copies refuse part
 * of them, and the game stops with "Shader compile failed". The app carries Microsoft's files; this makes sure that they
 * are really the ones in the Windows folder, whatever an installer or an update of Windows' files did to them.
 */
public abstract class ShaderLibraries {
    private static final String WINE_MARK = "Wine ";
    private static final int FIRST = 33, LAST = 43;

    /** True for a file that is there and was not made by Wine. */
    static boolean isMicrosoft(File file) {
        try (RandomAccessFile in = new RandomAccessFile(file, "r")) {
            byte[] head = new byte[0x40 + WINE_MARK.length()];
            in.readFully(head);
            // Wine writes "Wine builtin DLL" or "Wine placeholder DLL" right behind the DOS header.
            return head[0] == 'M' && head[1] == 'Z' && !new String(head, 0x40, WINE_MARK.length(), StandardCharsets.US_ASCII).equals(WINE_MARK);
        }
        catch (IOException e) {
            return false;
        }
    }

    /** Names of the files that are missing or Wine's own, empty when all is well. */
    public static String damaged(File windowsDir) {
        StringBuilder result = new StringBuilder();
        for (String folder : new String[]{"syswow64", "system32"}) for (String name : names()) {
            if (!isMicrosoft(new File(windowsDir, folder+"/"+name+".dll"))) result.append(result.length() > 0 ? " " : "").append(folder).append('/').append(name);
        }
        return result.toString();
    }

    private static String[] names() {
        String[] names = new String[(LAST - FIRST + 1) * 2 + 1];
        int count = 0;
        for (int i = FIRST; i <= LAST; i++) {
            names[count++] = "d3dcompiler_"+i;
            names[count++] = "d3dx9_"+i;
        }
        names[count] = "d3dcompiler_47";
        return names;
    }

    /** For WINEDLLOVERRIDES: Microsoft's first, also when the registry has lost the setting. */
    public static String overrides(String before) {
        String wanted = String.join(",", names())+"=n,b";
        return before == null || before.isEmpty() ? wanted : before+";"+wanted;
    }
}
