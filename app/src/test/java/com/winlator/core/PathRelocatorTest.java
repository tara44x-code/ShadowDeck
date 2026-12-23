package com.winlator.core;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;

public class PathRelocatorTest {
    private static String run(String input, int chunk) throws Exception {
        byte[] data = input.getBytes(StandardCharsets.ISO_8859_1);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (PathRelocator relocator = new PathRelocator(out)) {
            for (int i = 0; i < data.length; i += chunk) relocator.write(data, i, Math.min(chunk, data.length - i));
        }
        return new String(out.toByteArray(), StandardCharsets.ISO_8859_1);
    }

    @Test
    public void replacesAcrossEveryChunkBoundary() throws Exception {
        String input = "x/data/data/com.winlator/files\0/com.winlatox//com.winlator/com.winlator";
        String expected = "x/data/data/com.shadowdk/files\0/com.winlatox//com.shadowdk/com.winlator";
        for (int chunk = 1; chunk <= input.length(); chunk++) assertEquals(expected, run(input, chunk));
    }

    @Test
    public void keepsLength() {
        assertEquals("/com.winlator/".length(), PathRelocator.relocate("/com.winlator/").length());
    }
}
