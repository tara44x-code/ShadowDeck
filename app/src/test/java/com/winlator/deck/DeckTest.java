package com.winlator.deck;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import com.winlator.xserver.extensions.PresentExtension;

import org.junit.Test;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

public class DeckTest {
    @Test
    public void resolutionFollowsPanelShape() {
        assertEquals("1152x720", GameStore.screenSize(2400, 1504, 720));
        assertEquals("1280x720", GameStore.screenSize(1920, 1080, 720));
    }

    @Test
    public void versions() throws Exception {
        assertTrue(Updater.compare("1.1.0", "1.0.0-beta1") > 0);
        assertTrue(Updater.compare("1.1.0", "1.1.0-beta2") > 0);
        assertTrue(Updater.compare("1.10.0", "1.9.9") > 0);
        assertEquals(0, Updater.compare("1.1", "1.1.0"));
        assertTrue(Updater.compare("nonsense", "1.0.0") < 0);

        String asset = "{\"name\":\"ShadowDeck.apk\",\"size\":5,\"digest\":\"sha256:AB\",\"browser_download_url\":\"https://github.com/tara44x-code/ShadowDeck/releases/download/v1.2.0/ShadowDeck.apk\"}";
        String good = "{\"tag_name\":\"v1.2.0\",\"body\":null,\"assets\":["+asset+"]}";
        String foreign = "{\"tag_name\":\"v9.0.0\",\"assets\":["+asset.replace("tara44x-code", "someone")+"]}";
        String noDigest = "{\"tag_name\":\"v8.0.0\",\"assets\":["+asset.replace("sha256:AB", "")+"]}";
        Updater.Release release = Updater.newest("["+foreign+","+noDigest+","+good+"]", "1.1.0");
        assertEquals("1.2.0", release.version);
        assertEquals("ab", release.sha256);
        assertEquals("", release.notes);
        assertNull(Updater.newest("["+good+"]", "1.2.0"));
    }

    @Test
    public void suggestedLimitHolds() {
        assertEquals(60, PerfMeter.analyze(Collections.nCopies(60, 59.4f)).suggestedLimit);
        ArrayList<Float> swinging = new ArrayList<>();
        for (int i = 0; i < 60; i++) swinging.add(i % 3 == 0 ? 41f : 58f);
        assertEquals(40, PerfMeter.analyze(swinging).suggestedLimit);
        assertEquals(0, PerfMeter.analyze(Collections.nCopies(60, 22f)).suggestedLimit);
    }

    @Test
    public void trainerSyncStatus() {
        assertEquals(-1, TrainerStore.countPatches(Collections.emptyList()));
        assertEquals(-1, TrainerStore.countPatches(Collections.singletonList("error game x.exe not found")));
        assertEquals(1, TrainerStore.countPatches(Arrays.asList("watching 1 region(s), 52 KB of game.exe", "scan takes 30 ms", "refreshed 1 page(s), first 0, 4 threads")));
    }

    @Test
    public void gameAddressSpace() {
        assertEquals(0x3000, MemoryWatch.lowAddresses(Arrays.asList(
            "00400000-00402000 r-xp 00000000 00:00 0 game", "10000000-20000000 ---p 00000000 00:00 0", "7bbd0000-7bbd1000 rw-p 00000000 00:00 0", "7f00000000-7f00100000 rw-p 00000000 00:00 0")));
        assertEquals(1, TrainerStore.countStarts(Arrays.asList("watching 1 region(s)", "trainer started")));
    }

    @Test
    public void buttonPictures() {
        for (int skin = SkinPainter.FIRE; skin <= SkinPainter.SHADOW; skin++) for (int shape = SkinPainter.CIRCLE; shape <= SkinPainter.PAD; shape++) {
            SkinPainter job = new SkinPainter(skin, shape, 96, 96, false, 1);
            int[] pixels = job.paint();
            assertEquals(job.width * job.height, pixels.length);
            assertEquals("corner is clear", 0, pixels[0] >>> 24);
            int solid = 0;
            for (int pixel : pixels) if (pixel >>> 24 > 120) solid++;
            assertTrue("skin "+skin+" shape "+shape+" has "+solid, solid > 3000);
        }
    }

    @Test
    public void trainerAnswers() {
        assertEquals(null, TrainerStore.lastKey(Arrays.asList("watching 1 region(s)", "trainer started")));
        String patched = "refreshed 2 page(s), 2 ok, first 0000000000402000, 4 threads, written by the game, key Num1 706 ms ago";
        assertEquals("Num1+", String.join("", TrainerStore.lastKey(Arrays.asList("trainer started", patched))));
        assertEquals("Num2-", String.join("", TrainerStore.lastKey(Arrays.asList(patched, "key Num2: the game's code did not change"))));
        assertEquals("F3!", String.join("", TrainerStore.lastKey(Arrays.asList("refreshed 1 page(s), 0 ok, first 0, 4 threads, the game did not write, key F3 700 ms ago"))));
    }

    @Test
    public void movingButtons() {
        for (int skin = SkinPainter.FIRE; skin <= SkinPainter.SHADOW; skin++) {
            SkinPainter job = new SkinPainter(skin, SkinPainter.CIRCLE, 96, 96, false, 1);
            int[] first = job.paintFrame(0, 24), next = job.paintFrame(1, 24), again = job.paintFrame(24, 24);
            assertEquals(SkinPainter.frameSize(job.width) * SkinPainter.frameSize(job.height), first.length);
            int moved = 0, jump = 0;
            for (int i = 0; i < first.length; i++) {
                if (first[i] != next[i]) moved++;
                if (Math.abs((first[i] >>> 24) - (again[i] >>> 24)) > 8) jump++;
            }
            assertTrue("skin "+skin+" moves", moved > 200);
            assertTrue("skin "+skin+" loops without a jump, "+jump, jump < 12);
        }
    }

    @Test
    public void tombRaiderIsRecognised() {
        assertTrue(GameFixes.isTombRaider("D:\\Games\\Tomb Raider\\TombRaider.exe"));
        assertTrue(!GameFixes.isTombRaider("D:\\Games\\Darksiders2.exe"));
    }

    @Test
    public void directXNamesAreFound() {
        java.util.TreeSet<Integer> found = new java.util.TreeSet<>();
        byte[] plain = "xx D3D11.dll d3dx9_43.dll d3dcompiler_47.dll d3d9on12".getBytes();
        DirectX.searchNames(plain, plain.length, found);
        assertEquals("[11]", found.toString());
        byte[] wide = "  d3d12.dll d3d9.dll".getBytes(java.nio.charset.StandardCharsets.UTF_16LE);
        DirectX.searchNames(wide, wide.length, found);
        assertEquals("[9, 11, 12]", found.toString());
    }

    @Test
    public void directXIsAskedForPerEngine() throws Exception {
        java.io.File dir = java.nio.file.Files.createTempDirectory("dx").toFile();
        java.io.File unity = new java.io.File(dir, "Unity/Game.exe"), unreal = new java.io.File(dir, "Unreal/Game/Binaries/Win64/Game-Win64-Shipping.exe"), other = new java.io.File(dir, "Other/Game.exe");
        new java.io.File(unity.getParentFile(), "Game_Data").mkdirs();
        unreal.getParentFile().mkdirs();
        other.getParentFile().mkdirs();
        assertEquals(" -force-d3d11", DirectX.arguments(unity, 11));
        assertEquals(" -dx12", DirectX.arguments(unreal, 12));
        assertEquals("", DirectX.arguments(other, 11));
        assertEquals("d3d12,d3d12core=d", DirectX.hidden(other, 11));
        assertEquals("", DirectX.hidden(other, 12));

        java.io.File ini = new java.io.File(other.getParentFile(), "re2_config.ini");
        java.nio.file.Files.write(ini.toPath(), "[Render]\r\nCapability=DirectX12\r\nTargetPlatform=DirectX12\r\nHDRMode=false\r\n".getBytes());
        DirectX.setResidentEvilConfig(other.getParentFile(), 11);
        assertEquals("[Render]\r\nCapability=DirectX11\r\nTargetPlatform=DirectX11\r\nHDRMode=false\r\n", new String(java.nio.file.Files.readAllBytes(ini.toPath())));
    }

    @Test
    public void netFlowLeavesOtherFilesAlone() {
        assertEquals(null, NetFlow.straighten(new byte[0]));
        assertEquals(null, NetFlow.straighten(new byte[4096]));
    }

    @Test
    public void limiterPacing() {
        long frame = 25;
        long last = 0;
        // Twice as fast as allowed: buffers come back exactly one frame apart.
        for (int i = 1; i <= 10; i++) assertEquals(1000 + (i - 1) * frame, last = PresentExtension.nextPacedTime(last, 1000 + (i - 1) * 12, frame));
        // Slower than the limit: no waiting.
        assertEquals(5000, PresentExtension.nextPacedTime(last, 5000, frame));
    }

    @Test
    public void gyroMapping() {
        // Device turned a quarter: its own x axis now points along the screen's vertical.
        assertArrayEquals(new float[]{-2, 1}, GyroController.toScreen(1, 2, 1), 0);
        assertArrayEquals(new float[]{2, -1}, GyroController.toScreen(1, 2, 3), 0);
        assertEquals(0, GyroController.toStick(0, 10), 0);
        assertTrue(GyroController.toStick(0.05f, 5) > 0.2f);
        assertEquals(-1, GyroController.toStick(-50, 5), 0.0001f);
        assertEquals(0, GyroController.applyDeadZone(0.019f, 1), 0);
    }

    @Test
    public void volumeRoot() {
        assertEquals("/storage/1A2B-3C4D", GameStore.volumeRoot("/storage/1A2B-3C4D/Games/x.exe"));
        assertEquals(null, GameStore.volumeRoot("/data/local/x.exe"));
    }

    @Test
    public void namesAreSafeForFiles() {
        assertEquals("Prince of Persia 2008", GameStore.cleanName("Prince of Persia: 2008\n"));
        assertEquals("Game", GameStore.cleanName("???"));
    }

    @Test
    public void coverSearch() throws Exception {
        assertEquals("Darksiders II", CoverFinder.simplify("Darksiders_II™ (GOG) [v1.2]"));
        List<CoverFinder.Result> results = CoverFinder.parse("{\"items\":[{\"id\":388410,\"name\":\"Darksiders II Deathinitive Edition\",\"tiny_image\":\"https://x/a.jpg\"},{\"id\":417380,\"name\":\"Darksiders II Soundtrack\"}]}");
        assertEquals(1, results.size());
        assertEquals("388410", results.get(0).id);
        assertEquals(LibraryFragment.normalize("Darksiders II: Deathinitive Edition"), LibraryFragment.normalize("Darksiders II Deathinitive Edition®"));
    }

    @Test
    public void standardPointersAreRecognised() {
        assertEquals(PointerShapes.COUNT, PointerShapes.OUTLINES.length);
        for (int i = 0; i < PointerShapes.COUNT; i++) {
            int[] spot = PointerShapes.SPOTS[i], rows = PointerShapes.OUTLINES[i].clone();
            assertEquals(i, PointerShapes.recognise(rows, spot[0], spot[1]));
            // Some of the soft edge may have been cut differently.
            rows[7] ^= 1 << 4;
            rows[12] ^= 1 << 9;
            assertEquals(i, PointerShapes.recognise(rows, spot[0], spot[1]));
            assertEquals(-1, PointerShapes.recognise(rows, 3, 17));
        }
        int[] block = new int[20];
        Arrays.fill(block, 0xfffff);
        assertEquals(-1, PointerShapes.recognise(block, 0, 0));
        assertEquals(-1, PointerShapes.recognise(new int[20], 0, 0));
    }

    @Test
    public void frameEffectsHaveNoSeam() {
        for (int effect = FramePainter.SMOKE; effect <= FramePainter.ICE; effect++) {
            FramePainter painter = new FramePainter(effect, 110, 165, 9, 10, 0.6f);
            int[] first = painter.paint(0, 60), second = painter.paint(1, 60), last = painter.paint(59, 60);
            assertTrue(difference(first, painter.paint(60, 60)) < 0.2);
            assertTrue(difference(last, first) < difference(first, second) * 2 + 1);
            assertTrue(difference(painter.paint(30, 60), first) > 0);
            // The picture itself stays free.
            assertEquals(0, first[first.length / 2 + painter.width / 2]);
        }
    }

    private static double difference(int[] a, int[] b) {
        long sum = 0;
        for (int i = 0; i < a.length; i++) sum += Math.abs((a[i] >>> 24) - (b[i] >>> 24));
        return (double)sum / a.length;
    }

    private static void write(java.io.File file, String text) throws Exception {
        file.getParentFile().mkdirs();
        java.nio.file.Files.write(file.toPath(), text.getBytes("UTF-8"));
    }

    private static String read(java.io.File file) throws Exception {
        return new String(java.nio.file.Files.readAllBytes(file.toPath()), "UTF-8");
    }

    @Test
    public void savesComeBack() throws Exception {
        java.io.File root = java.nio.file.Files.createTempDirectory("saves").toFile(), one = new java.io.File(root, "1"), two = new java.io.File(root, "2");
        write(new java.io.File(one, "users/xuser/Documents/My Games/\u0644\u0639\u0628\u0629/slot 1.sav"), "level 7");
        write(new java.io.File(one, "users/xuser/AppData/Local/Game/Saved/a.sav"), "a");
        write(new java.io.File(one, "users/xuser/AppData/Local/Temp/b.sav"), "b");
        write(new java.io.File(one, "users/xuser/AppData/Roaming/Microsoft/c.sav"), "c");
        write(new java.io.File(one, "windows/d.sav"), "d");
        write(new java.io.File(two, "ProgramData/Emu/save.bin"), "two");
        java.nio.file.Files.createSymbolicLink(new java.io.File(one, "users/xuser/Documents/link").toPath(), root.toPath());
        java.util.HashMap<Integer, java.io.File> drives = new java.util.HashMap<>();
        drives.put(1, one);
        drives.put(2, two);
        java.io.File zip = new java.io.File(root, "out/saves.zip");
        assertEquals(3, SaveBackup.write(drives, zip).files);

        write(new java.io.File(one, "users/xuser/Documents/My Games/\u0644\u0639\u0628\u0629/slot 1.sav"), "broken");
        new java.io.File(one, "users/xuser/AppData/Local/Game/Saved/a.sav").delete();
        write(new java.io.File(one, "users/xuser/Documents/new.sav"), "new");
        // Environment 2 was deleted since: its saves go to the first one.
        drives.remove(2);
        assertEquals(3, SaveBackup.restore(zip, drives, one));
        assertEquals("level 7", read(new java.io.File(one, "users/xuser/Documents/My Games/\u0644\u0639\u0628\u0629/slot 1.sav")));
        assertEquals("a", read(new java.io.File(one, "users/xuser/AppData/Local/Game/Saved/a.sav")));
        assertEquals("new", read(new java.io.File(one, "users/xuser/Documents/new.sav")));
        assertEquals("two", read(new java.io.File(one, "ProgramData/Emu/save.bin")));

        java.util.HashMap<Integer, java.io.File> empty = new java.util.HashMap<>();
        java.io.File nothing = new java.io.File(root, "out/none.zip");
        assertEquals(0, SaveBackup.write(empty, nothing).files);
        assertTrue(!nothing.exists() && !new java.io.File(nothing.getPath()+".part").exists());

        java.io.File evil = new java.io.File(root, "evil.zip");
        try (java.util.zip.ZipOutputStream out = new java.util.zip.ZipOutputStream(new java.io.FileOutputStream(evil))) {
            for (String name : new String[]{"1/users/xuser/Documents/../../../../x", "../x", "1/windows/x", "x/users/xuser/Documents/x"}) {
                out.putNextEntry(new java.util.zip.ZipEntry(name));
                out.write(1);
            }
        }
        assertEquals(0, SaveBackup.restore(evil, drives, one));
    }

    private static java.nio.ByteBuffer little(int size) {
        return java.nio.ByteBuffer.allocate(size).order(java.nio.ByteOrder.LITTLE_ENDIAN);
    }

    /** side x side pixels, the first row in color, the rest hidden. */
    private static byte[] cursor(int side, int bits, int color, int hotX, int hotY) {
        int row = (side * bits + 31) / 32 * 4, maskRow = (side + 31) / 32 * 4, palette = bits == 1 ? 8 : 0, size = 40 + palette + (row + maskRow) * side;
        java.nio.ByteBuffer out = little(22 + size);
        out.putShort((short)0).putShort((short)2).putShort((short)1);
        out.put((byte)side).put((byte)side).put((byte)0).put((byte)0).putShort((short)hotX).putShort((short)hotY).putInt(size).putInt(22);
        out.putInt(40).putInt(side).putInt(side * 2).putShort((short)1).putShort((short)bits).position(22 + 40);
        if (bits == 1) out.putInt(0).putInt(color & 0xffffff);
        for (int y = side - 1; y >= 0; y--) for (int x = 0; x < row; x += 4) out.putInt(y > 0 ? 0 : bits == 32 ? color : -1);
        for (int y = side - 1; y >= 0; y--) for (int x = 0; x < maskRow; x += 4) out.putInt(y > 0 ? -1 : 0);
        return out.array();
    }

    @Test
    public void windowsPointersAreRead() throws Exception {
        for (int bits : new int[]{1, 32}) {
            List<PointerFiles.Picture> pictures = PointerFiles.read(cursor(32, bits, 0xffff8000, 5, 7));
            assertEquals(1, pictures.size());
            PointerFiles.Picture picture = pictures.get(0);
            assertEquals(32, picture.width);
            assertEquals(5, picture.hotX);
            assertEquals(7, picture.hotY);
            assertEquals(0xffff8000, picture.argb[31]);
            assertEquals(0, picture.argb[32] >>> 24);

            java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
            PointerFiles.write(pictures, out);
            PointerFiles.Picture back = PointerFiles.load(new java.io.ByteArrayInputStream(out.toByteArray())).get(0);
            assertArrayEquals(picture.argb, back.argb);
            assertEquals(7, back.hotY);
        }
        assertTrue(PointerFiles.read(new byte[]{0, 0, 2, 0, 1, 0, 1}).isEmpty());
        assertTrue(PointerFiles.read("hello, this is no pointer".getBytes("UTF-8")).isEmpty());

        byte[] red = cursor(32, 32, 0xffff0000, 1, 2), blue = cursor(32, 32, 0xff0000ff, 1, 2);
        java.nio.ByteBuffer ani = little(12 + 44 + 20 + 12 + 2 * 8 + red.length + blue.length);
        ani.put("RIFF".getBytes()).putInt(ani.capacity() - 8).put("ACON".getBytes());
        ani.put("anih".getBytes()).putInt(36).putInt(36).putInt(2).putInt(3).putInt(0).putInt(0).putInt(0).putInt(0).putInt(6).putInt(1);
        ani.put("seq ".getBytes()).putInt(12).putInt(0).putInt(1).putInt(0);
        ani.put("LIST".getBytes()).putInt(4 + 16 + red.length + blue.length).put("fram".getBytes());
        ani.put("icon".getBytes()).putInt(red.length).put(red).put("icon".getBytes()).putInt(blue.length).put(blue);
        List<PointerFiles.Picture> steps = PointerFiles.read(ani.array());
        assertEquals(3, steps.size());
        assertEquals(0xffff0000, steps.get(0).argb[0]);
        assertEquals(0xff0000ff, steps.get(1).argb[0]);
        assertEquals(0xffff0000, steps.get(2).argb[0]);
        assertEquals(100, steps.get(1).delay);
    }

    @Test
    public void pointerNames() throws Exception {
        String[] names = {"aero_arrow.cur", "aero_link.cur", "Text Select.ani", "aero_busy.ani", "Working in Background.ani", "Horizontal Resize.cur", "aero_ns.cur", "Diagonal Resize 1.cur", "aero_nesw.cur", "Move.cur", "Precision Select.cur", "Unavailable.cur", "Help Select.cur", "pack/Normal.cur", "Handwriting.cur", "Alternate Select.cur", "size_ew.cur"};
        int[] shapes = {0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 0, -1, -1, 5};
        for (int i = 0; i < names.length; i++) assertEquals(names[i], shapes[i], PointerFiles.shapeOf(names[i]));
        java.util.HashMap<String, Integer> named = PointerFiles.readInf("[Strings]\r\npointer = \"A one.cur\"\r\nlink=\"b.ani\"\r\nunavailiable = \"c.cur\"\r\ndgn2=\"d.cur\"\r\n".getBytes("UTF-8"));
        assertEquals(Integer.valueOf(0), named.get("a one.cur"));
        assertEquals(Integer.valueOf(1), named.get("b.ani"));
        assertEquals(Integer.valueOf(11), named.get("c.cur"));
        assertEquals(Integer.valueOf(8), named.get("d.cur"));
        java.util.HashMap<String, Integer> line = PointerFiles.readInf("HKCU,\"Control Panel\\Cursors\\Schemes\",\"X\",,\"%10%\\Cursors\\1.cur,%10%\\Cursors\\2.cur,%10%\\Cursors\\3.ani,%10%\\Cursors\\4.ani\"".getBytes("UTF-8"));
        assertEquals(Integer.valueOf(0), line.get("1.cur"));
        assertEquals(Integer.valueOf(12), line.get("2.cur"));
        assertEquals(Integer.valueOf(4), line.get("3.ani"));
        assertEquals(Integer.valueOf(3), line.get("4.ani"));
    }

    @Test
    public void wineserverRangeMovesAndComesBack() throws Exception {
        java.io.File file = java.io.File.createTempFile("wineserver", "");
        byte[] data = new byte[200];
        byte[] code = {0x48, (byte)0xbe, 0, 0, 0, 0, 0, 0x10, 0, 0, 0x48, (byte)0xbf, 0, 0, 0, 0, 0, 0x60, 0, 0};
        System.arraycopy(code, 0, data, 77, code.length);
        java.nio.file.Files.write(file.toPath(), data);
        assertTrue(AddressFix.apply(file, true));
        byte[] moved = java.nio.file.Files.readAllBytes(file.toPath());
        // Below what an Android process can reach.
        assertEquals(0x1000000000L, java.nio.ByteBuffer.wrap(moved).order(java.nio.ByteOrder.LITTLE_ENDIAN).getLong(77 + 12));
        assertTrue(AddressFix.apply(file, true));
        assertTrue(AddressFix.apply(file, false));
        assertArrayEquals(data, java.nio.file.Files.readAllBytes(file.toPath()));
        java.nio.file.Files.write(file.toPath(), new byte[200]);
        assertTrue(!AddressFix.apply(file, true));
        assertArrayEquals(new byte[200], java.nio.file.Files.readAllBytes(file.toPath()));
    }

    @Test
    public void everyFrameEffectMoves() {
        for (int effect = FramePainter.SMOKE; effect < FramePainter.COUNT; effect++) {
            FramePainter painter = new FramePainter(effect, 120, 180, 12, 13, 0.8f);
            int[] first = painter.paint(0, 60), later = painter.paint(20, 60);
            int seen = 0, moved = 0;
            for (int i = 0; i < first.length; i++) {
                if (first[i] >>> 24 > 40) seen++;
                if (first[i] != later[i]) moved++;
            }
            assertTrue("effect "+effect+" seen "+seen+" moved "+moved, seen > 500 && moved > 500);
        }
        assertEquals(FramePainter.COUNT, CoverEffect.ORDER.length);
    }

    @Test
    public void wavesMeetAtTheirEnds() {
        for (int i = 0; i < WavePainter.WAVES.length; i++) {
            assertEquals(WavePainter.crest(i, 0), WavePainter.crest(i, 1), 0.0001f);
            for (float t = 0; t < 200; t += 7) assertTrue(WavePainter.slide(i, t) >= 0 && WavePainter.slide(i, t) <= 1);
        }
    }

    @Test
    public void wineShaderLibrariesAreFound() throws Exception {
        java.io.File windows = java.nio.file.Files.createTempDirectory("windows").toFile();
        byte[] wine = new byte[256], microsoft = new byte[256];
        wine[0] = microsoft[0] = 'M';
        wine[1] = microsoft[1] = 'Z';
        System.arraycopy("Wine builtin DLL".getBytes(), 0, wine, 0x40, 16);
        for (String folder : new String[]{"system32", "syswow64"}) {
            new java.io.File(windows, folder).mkdirs();
            for (String name : ShaderLibraries.overrides("").split("=")[0].split(",")) java.nio.file.Files.write(new java.io.File(windows, folder+"/"+name+".dll").toPath(), microsoft);
        }
        assertEquals("", ShaderLibraries.damaged(windows));
        java.nio.file.Files.write(new java.io.File(windows, "syswow64/d3dcompiler_43.dll").toPath(), wine);
        assertTrue(new java.io.File(windows, "system32/d3dx9_43.dll").delete());
        assertEquals("syswow64/d3dcompiler_43 system32/d3dx9_43", ShaderLibraries.damaged(windows));
        assertTrue(ShaderLibraries.overrides("mscoree=d").startsWith("mscoree=d;d3dcompiler_33,"));
    }

    private static final String EFFECTS = "TRAIL_ON := false ; true\nTRAIL_ONLY_ARROW := true\nTRAIL_SPACING := 20\nTRAIL_MAX := 9\nFX := A_ScriptDir \"\\pics\\\"\n" +
        "; OLD := Seq(\"old\", 5)\nA := Seq(\"bat\", 12)\nB := Seq(\"ember\", 10)\nC := Seq(\"burst\", 16)\n~LButton:: Click3(C, 32)\n" +
        "        k := Mod(nTrail, 3)\n        frames := (k = 0 || k = 2) ? A : B\n        vy := (frames = A) ? -Random(10, 20) / 10 : Random(4, 14) / 10\n" +
        "        PlayFx(frames, 38, x + 8 + Random(-5, 5), y + 12 + Random(-5, 5), Random(-14, 14) / 10, vy, false)\n";

    @Test
    public void mouseEffectScriptIsReadAndPlayed() {
        assertEquals(null, MouseEffects.read("MsgBox \"hello\""));
        MouseEffects.Pack pack = MouseEffects.read(EFFECTS);
        assertEquals(3, pack.sequences.size());
        assertEquals("bat01.png bat12.png", pack.sequences.get(0).file(0)+" "+pack.sequences.get(0).file(11));
        assertEquals("[0, 1, 0]", java.util.Arrays.toString(pack.trail));
        assertEquals("pics 20 9 38 8 12 false", pack.folder+" "+pack.spacing+" "+pack.most+" "+pack.trailTime+" "+pack.offsetX+" "+pack.offsetY+" "+pack.trailOn);
        assertEquals(2, pack.click[MouseEffects.LEFT]);
        assertEquals(-1, pack.click[MouseEffects.RIGHT]);
        assertEquals(-1f, pack.sequences.get(0).slowest, 0);
        assertEquals(1.4f, pack.sequences.get(1).fastest, 0);

        java.util.LinkedHashSet<String> files = new java.util.LinkedHashSet<>(java.util.Collections.singleton("P/Effects/a.ahk"));
        for (MouseEffects.Sequence sequence : pack.sequences) for (int i = 0; i < sequence.count; i++) files.add("P/Effects/Pics/"+sequence.file(i));
        assertEquals(38, OwnEffects.find(pack, "P/Effects/a.ahk", files).size());
        files.remove("P/Effects/Pics/burst16.png");
        assertEquals(null, OwnEffects.find(pack, "P/Effects/a.ahk", files));

        int[] seen = new int[1];
        MouseEffects.Painter count = (sequence, frame, x, y) -> seen[0]++;
        MouseEffects effects = new MouseEffects(pack, true, true, false, 1, 1);
        for (int i = 0; i <= 60; i++) effects.move(i * 10, 50, true, i);
        assertTrue(effects.paint(60, count));
        assertEquals(9, seen[0]);
        effects.click(MouseEffects.LEFT, 5, 5, 60);
        seen[0] = 0;
        effects.paint(61, count);
        assertEquals(10, seen[0]);
        assertTrue(!effects.paint(2000, count));
        // Other pointers leave no trail, and a jump draws no line.
        for (int i = 0; i < 20; i++) effects.move(600 + i * 10, 50, false, 2000);
        effects.move(10, 900, true, 2001);
        assertTrue(!effects.paint(2001, count));
    }

    /** Runs jobs in the order of their time. */
    private static class PretendedClock implements MacroRunner.Clock {
        final java.util.ArrayList<Object[]> jobs = new java.util.ArrayList<>();
        long now;

        @Override
        public void later(Runnable job, long delay) {
            jobs.add(new Object[]{now + delay, job});
        }

        @Override
        public void cancel(Runnable job) {
            jobs.removeIf((entry) -> entry[1] == job);
        }

        void until(long time) {
            while (true) {
                Object[] first = null;
                for (Object[] job : jobs) if ((long)job[0] <= time && (first == null || (long)job[0] < (long)first[0])) first = job;
                if (first == null) break;
                jobs.remove(first);
                now = (long)first[0];
                ((Runnable)first[1]).run();
            }
            now = time;
        }
    }

    @Test
    public void macrosPressAndAlwaysLetGo() {
        PretendedClock clock = new PretendedClock();
        StringBuilder log = new StringBuilder();
        MacroRunner.Target target = (binding, down, value) -> log.append(clock.now).append(binding.toString().replace("BUTTON ", "")).append(down ? "+" : "-").append(' ');
        com.winlator.inputcontrols.Binding x = com.winlator.inputcontrols.Binding.GAMEPAD_BUTTON_X, y = com.winlator.inputcontrols.Binding.GAMEPAD_BUTTON_Y;

        Macro macro = new Macro();
        macro.keys.add(x);
        MacroRunner runner = new MacroRunner(macro, clock, target);
        runner.press();
        clock.until(120);
        runner.release();
        clock.until(1000);
        assertEquals("0X+ 50X- 100X+ 150X- ", log.toString());
        assertTrue(!runner.isRunning());

        log.setLength(0);
        macro.mode = Macro.COMBO;
        macro.keys.add(y);
        runner.press();
        runner.release();
        clock.until(3000);
        assertEquals("1000X+ 1060X- 1100Y+ 1160Y- ", log.toString());

        log.setLength(0);
        macro.mode = Macro.HOLD;
        runner.press();
        runner.release();
        clock.until(4000);
        assertTrue(runner.isRunning());
        runner.press();
        assertEquals("3000X+ 3000Y+ 4000X- 4000Y- ", log.toString());

        log.setLength(0);
        macro.mode = Macro.RAPID;
        runner.press();
        runner.stop();
        clock.until(5000);
        assertEquals("4000X+ 4000Y+ 4000X- 4000Y- ", log.toString());
    }

    @Test
    public void combosAreRecordedByHand() {
        com.winlator.inputcontrols.Binding a = com.winlator.inputcontrols.Binding.GAMEPAD_BUTTON_A, down = com.winlator.inputcontrols.Binding.GAMEPAD_LEFT_THUMB_DOWN, up = com.winlator.inputcontrols.Binding.GAMEPAD_LEFT_THUMB_UP;
        Macro.Recorder recorder = new Macro.Recorder();
        recorder.hear(up, false, 0, 500);
        recorder.hear(down, true, 0.8f, 1000);
        recorder.hear(up, true, 0.8f, 1000);
        recorder.hear(down, true, 0.85f, 1010);
        recorder.hear(a, true, 0, 1100);
        recorder.hear(a, false, 0, 1180);
        Macro macro = new Macro();
        macro.recorded.addAll(recorder.finish(9000));
        assertEquals(4, macro.recorded.size());
        assertEquals(1, macro.presses());
        assertEquals(380, macro.length());
        assertEquals(0.8f, macro.recorded.get(0).value, 0);
        assertEquals(up, macro.recorded.get(3).binding);
        assertEquals(0, macro.recorded.get(3).value, 0);
        assertEquals(-1, Macro.pressed(up), 0);
    }

    private static void put(File file, String text, long time) throws Exception {
        file.getParentFile().mkdirs();
        java.nio.file.Files.write(file.toPath(), text.getBytes());
        file.setLastModified(time);
    }

    private static String get(File file) throws Exception {
        return new String(java.nio.file.Files.readAllBytes(file.toPath()));
    }

    @Test
    public void placesHoldOneGameOnlyAndComeBack() throws Exception {
        File root = java.nio.file.Files.createTempDirectory("keeper").toFile();
        File drive = new File(root, "drive_c"), game = new File(root, "Game"), store = new File(root, "store");
        File save = new File(drive, "users/xuser/Documents/Mine/slot 1.sav"), other = new File(drive, "users/xuser/Documents/Other/slot.sav");
        File beside = new File(game, "data/progress.bin"), program = new File(game, "engine.dll"), still = new File(game, "level.bin"), settings = new File(drive, "users/xuser/Documents/Mine/config.ini");
        File steam = new File(drive, "users/Public/Documents/Steam/EMU/339340/remote/save0");
        long t = 1700000000000L;
        put(save, "one", t); put(other, "other", t); put(program, "p", t); put(still, "l", t); put(beside, "b1", t);

        SaveKeeper keeper = new SaveKeeper(drive, game, store);
        keeper.start();
        put(settings, "volume=3", t + 1000); put(program, "p2", t + 1000);
        keeper.look();
        assertEquals(0, keeper.getLastSave());
        // Settings alone are no progress.
        try {
            keeper.save(1, null, t);
            fail();
        }
        catch (SaveKeeper.NoSaves e) {}
        assertFalse(SaveKeeper.slot(store, 1).exists());

        put(save, "two", t + 3000); put(beside, "b2", t + 3000);
        keeper.save(1, new byte[]{1, 2, 3}, t + 3000);
        assertEquals(t + 3000, keeper.getLastSave());
        assertArrayEquals(new byte[]{1, 2, 3}, SaveKeeper.picture(SaveKeeper.slot(store, 1)));
        // The point one comes back to, not the time the place was filled.
        put(save, "two", t + 3000);
        keeper.save(3, null, t + 900000);
        assertTrue(Math.abs(SaveKeeper.progressTime(SaveKeeper.slot(store, 3)) - (t + 3000)) <= 2000);
        try (java.util.zip.ZipFile zip = new java.util.zip.ZipFile(SaveKeeper.slot(store, 1))) {
            assertNotNull(zip.getEntry("users/xuser/Documents/Mine/slot 1.sav"));
            assertNotNull(zip.getEntry("game/data/progress.bin"));
            assertNull(zip.getEntry("users/xuser/Documents/Other/slot.sav"));
            assertNull(zip.getEntry("game/level.bin"));
            assertNull(zip.getEntry("game/engine.dll"));
        }

        // Another day: nothing new was written, the old progress is still known, also by the Steam number.
        put(new File(game, "steam_appid.txt"), "339340\n", t); put(steam, "s", t);
        keeper = new SaveKeeper(drive, game, store);
        keeper.start();
        keeper.save(5, null, t + 90000);
        assertEquals(0, keeper.getLastSave());
        try (java.util.zip.ZipFile zip = new java.util.zip.ZipFile(SaveKeeper.slot(store, 5))) {
            assertNotNull(zip.getEntry("game/data/progress.bin"));
            assertNotNull(zip.getEntry("users/Public/Documents/Steam/EMU/339340/remote/save0"));
        }

        put(save, "ruined", t + 95000); put(other, "other later", t + 95000);
        assertEquals(3, new SaveKeeper(drive, game, store).restore(SaveKeeper.slot(store, 1)));
        assertEquals("two", get(save));
        assertEquals("b2", get(beside));
        assertEquals("other later", get(other));
        assertEquals("s", get(steam));
        // The way back.
        new SaveKeeper(drive, game, store).restore(SaveKeeper.before(store));
        assertEquals("ruined", get(save));
        for (File file : store.listFiles()) assertFalse(file.getName(), file.getName().endsWith(".part") || file.getName().equals("new.zip"));
    }

    @Test
    public void automaticBackupsMoveIntoThePlaces() throws Exception {
        File store = java.nio.file.Files.createTempDirectory("keeper").toFile();
        put(new File(store, "2026-12-28-120000.zip"), "old", 1); put(new File(store, "2026-12-28-130000.zip"), "new", 1);
        SaveKeeper.adopt(store);
        assertEquals("new", get(SaveKeeper.slot(store, 1)));
        assertEquals("old", get(SaveKeeper.slot(store, 2)));
        put(new File(store, "2026-12-28-140000.zip"), "later", 1);
        SaveKeeper.adopt(store);
        assertEquals("new", get(SaveKeeper.slot(store, 1)));
    }

    @Test
    public void displaySettingsAreChangedInPlace() {
        String text = "[CPU]\r\nJobThread=8\r\n[DISPLAY]\r\nResolution=640x480\r\nRefreshRate=59.94Hz\r\nFullScreen=OFF\r\nVSYNC=ON\r\n[GRAPHICS]\r\nResolution=9\r\n";
        String done = "[CPU]\r\nJobThread=8\r\n[DISPLAY]\r\nResolution=1920x1080\r\nRefreshRate=60.00Hz\r\nFullScreen=ON\r\nVSYNC=ON\r\n[GRAPHICS]\r\nResolution=9\r\n";
        assertEquals(done, GameFixes.displaySettings(text, 1920, 1080));
        assertEquals(done, GameFixes.displaySettings(done, 1920, 1080));
        assertEquals("[DISPLAY]\r\nResolution=1280x720\r\nRefreshRate=60.00Hz\r\nFullScreen=ON\r\n", GameFixes.displaySettings("", 1280, 720));
        String added = GameFixes.displaySettings("[DISPLAY]\r\nVSYNC=ON\r\n", 1280, 720);
        for (String line : new String[]{"[DISPLAY]", "Resolution=1280x720", "RefreshRate=60.00Hz", "FullScreen=ON", "VSYNC=ON"}) assertTrue(added, java.util.Arrays.asList(added.split("\r\n")).contains(line));
        assertNull(GameFixes.displaySettings("[\0D\0", 1280, 720));
        assertEquals("1920x1080", GameFixes.wideSize("1720x1080"));
        assertEquals("1280x720", GameFixes.wideSize("1152x720"));
        assertEquals("960x540", GameFixes.wideSize("864x540"));
    }

    @Test
    public void damagedOrForeignArchivesRestoreNothingOutside() throws Exception {
        File root = java.nio.file.Files.createTempDirectory("keeper").toFile(), store = new File(root, "store"), zip = new File(store, "2024-01-01-000000.zip");
        store.mkdirs();
        try (java.util.zip.ZipOutputStream out = new java.util.zip.ZipOutputStream(new java.io.FileOutputStream(zip))) {
            for (String name : new String[]{"../evil.sav", "game/../../evil.sav", "windows/system32/x.dll", "game/engine.dll", "game/start.bat"}) {
                out.putNextEntry(new java.util.zip.ZipEntry(name));
                out.write(1);
            }
        }
        try {
            new SaveKeeper(new File(root, "c"), new File(root, "g"), store).restore(zip);
            fail();
        }
        catch (java.io.IOException e) {}
        assertEquals(1, root.listFiles().length);
    }

    private static void program(File root, String path, int size) throws Exception {
        File file = new File(root, path);
        file.getParentFile().mkdirs();
        java.nio.file.Files.write(file.toPath(), new byte[size]);
    }

    @Test
    public void setupsAreFollowedToTheGame() throws Exception {
        File drive = java.nio.file.Files.createTempDirectory("drive").toFile(), programs = new File(drive, "Program Files (x86)"), desktop = new File(drive, "users/xuser/Desktop"), games = new File(drive, "Games");
        program(drive, "Program Files (x86)/Old Game/old.exe", 9000);
        program(drive, "windows/notepad.exe", 9000);
        program(drive, "Games/Kept/kept.exe", 9000);
        desktop.mkdirs();
        GameFinder finder = new GameFinder(Arrays.asList(drive, programs, games), Arrays.asList(desktop));
        assertTrue(finder.findNew(null).isEmpty());
        program(drive, "Program Files (x86)/Castle Story/unins000.exe", 9000);
        program(drive, "Program Files (x86)/Castle Story/_CommonRedist/vcredist_x86.exe", 20000);
        program(drive, "Program Files (x86)/Castle Story/tools/viewer.exe", 6000);
        program(drive, "Program Files (x86)/Castle Story/bin/CastleStory.exe", 3000);
        program(drive, "Program Files (x86)/Castle Story/movies.exe", 5000);
        List<File> found = finder.findNew(null);
        assertEquals("CastleStory.exe", found.get(0).getName());
        for (File file : found) assertFalse(file.getName(), file.getName().matches("unins000.exe|vcredist_x86.exe|old.exe|notepad.exe|kept.exe"));

        // A game whose program has nothing in common with its folder is told by the link on the desktop.
        finder = new GameFinder(Arrays.asList(drive, programs, games), Arrays.asList(desktop));
        program(drive, "Games/Night Road/NR7.exe", 2000);
        program(drive, "Games/Night Road/movie.exe", 3000);
        program(desktop, "NR7.lnk", 10);
        assertEquals("NR7.exe", finder.findNew(null).get(0).getName());
        assertEquals("NR7.exe", finder.findNew(null).get(0).getName());

        // Into a folder that was there already.
        finder = new GameFinder(Arrays.asList(drive, programs, games), Arrays.asList(desktop));
        assertTrue(finder.findNew(null).isEmpty());
        assertEquals("kept.exe", finder.findNew(new File(games, "Kept")).get(0).getName());
        // The folder of games itself is new.
        finder = new GameFinder(Arrays.asList(drive, new File(drive, "New")), Arrays.asList(desktop));
        program(drive, "New/One/one.exe", 100);
        assertEquals(1, finder.findNew(null).size());
    }

    private static DesktopShell.Program window(int width, int height, boolean surface, boolean bare, boolean iconic) {
        DesktopShell.Program program = new DesktopShell.Program();
        program.width = width;
        program.height = height;
        program.surface = surface;
        program.bare = bare;
        program.iconic = iconic;
        return program;
    }

    @Test
    public void theDesktopStepsAsideForGames() {
        DesktopShell.Program small = window(400, 300, false, false, false), file = window(1152, 720, false, false, false), game = window(1152, 720, true, true, false);
        assertEquals(DesktopShell.Cover.NONE, DesktopShell.coverOf(new ArrayList<>(), 1152, 720));
        assertEquals(DesktopShell.Cover.WINDOWS, DesktopShell.coverOf(new ArrayList<>(Arrays.asList(small)), 1152, 720));
        assertEquals(DesktopShell.Cover.FILLED, DesktopShell.coverOf(new ArrayList<>(Arrays.asList(small, file)), 1152, 720));
        assertEquals(DesktopShell.Cover.GAME, DesktopShell.coverOf(new ArrayList<>(Arrays.asList(small, game)), 1152, 720));
        // A message in front of a running game does not bring the desktop back over it.
        assertEquals(DesktopShell.Cover.GAME, DesktopShell.coverOf(new ArrayList<>(Arrays.asList(game, small)), 1152, 720));
        assertEquals(DesktopShell.Cover.GAME, DesktopShell.coverOf(new ArrayList<>(Arrays.asList(window(1000, 600, true, false, false))), 1152, 720));
        assertEquals(DesktopShell.Cover.WINDOWS, DesktopShell.coverOf(new ArrayList<>(Arrays.asList(window(320, 240, true, false, false))), 1152, 720));
        assertEquals(DesktopShell.Cover.GAME, DesktopShell.coverOf(new ArrayList<>(Arrays.asList(window(1152, 720, false, true, false))), 1152, 720));
        assertEquals(DesktopShell.Cover.NONE, DesktopShell.coverOf(new ArrayList<>(Arrays.asList(window(1152, 720, true, true, true))), 1152, 720));
    }

    @Test
    public void theOldBarStaysAway() {
        assertTrue(DesktopShell.isLeftover("explorer.exe", false, 166, 45, 0, 720));
        assertTrue(DesktopShell.isLeftover("explorer.exe", false, 1152, 48, 672, 720));
        assertTrue(DesktopShell.isLeftover("wfm.exe", false, 160, 31, 689, 720));
        // With larger letters in Windows, and wherever it was put.
        assertTrue(DesktopShell.isLeftover("explorer.exe", false, 1152, 72, 648, 720));
        assertTrue(DesktopShell.isLeftover("wfm.exe", true, 240, 46, 600, 720));
        assertFalse(DesktopShell.isLeftover("wfm.exe", true, 800, 600, 40, 720));
        assertFalse(DesktopShell.isLeftover("explorer.exe", false, 500, 400, 100, 720));
        assertFalse(DesktopShell.isLeftover("wfm.exe", false, 800, 600, 40, 720));
        assertFalse(DesktopShell.isLeftover("setup.exe", false, 180, 30, 300, 720));
        assertFalse(DesktopShell.isLeftover("setup.exe", false, 160, 24, 0, 24));
    }

    @Test
    public void windowsOwnProgramsAreNotOffered() {
        for (String name : new String[]{"explorer.exe", "WinHandler.exe", "desk.exe", "services.exe", "winedevice.exe", ""}) assertTrue(name, StuckDialog.isSystem(name));
        for (String name : new String[]{"setup.exe", "steam.exe", "desktop.exe", "wfm.exe"}) assertFalse(name, StuckDialog.isSystem(name));
    }
}
