package com.winlator.core;

import java.io.FilterOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;

/**
 * The bundled binaries (glibc, Wine, Box64, Mesa) have Winlator's private directory compiled in.
 * ShadowDeck lives under its own application id of exactly the same length, so the prefix can be
 * swapped in place while extracting, without moving a single byte of the ELF files.
 */
public class PathRelocator extends FilterOutputStream {
    private static final byte[] FROM = "/com.winlator/".getBytes(StandardCharsets.US_ASCII);
    private static final byte[] TO = "/com.shadowdk/".getBytes(StandardCharsets.US_ASCII);
    private int matched = 0;

    public PathRelocator(OutputStream out) {
        super(out);
    }

    public static String relocate(String path) {
        return path.replace("/com.winlator/", "/com.shadowdk/");
    }

    @Override
    public void write(int b) throws IOException {
        write(new byte[]{(byte)b}, 0, 1);
    }

    @Override
    public void write(byte[] data, int offset, int length) throws IOException {
        int end = offset + length;
        int start = offset;

        for (int i = offset; i < end; i++) {
            byte value = data[i];
            if (value == FROM[matched]) {
                if (matched == 0) {
                    if (i > start) out.write(data, start, i - start);
                    start = i;
                }
                if (++matched == FROM.length) {
                    out.write(TO, 0, TO.length);
                    matched = 0;
                    start = i + 1;
                }
            }
            else if (matched > 0) {
                // '/' only occurs at both ends of the pattern, so a failed match can only restart here.
                out.write(FROM, 0, matched);
                matched = 0;
                start = i;
                if (value == FROM[0]) matched = 1;
            }
        }

        if (matched == 0 && end > start) out.write(data, start, end - start);
    }

    @Override
    public void flush() throws IOException {
        out.flush();
    }

    @Override
    public void close() throws IOException {
        if (matched > 0) {
            out.write(FROM, 0, matched);
            matched = 0;
        }
        super.close();
    }
}
