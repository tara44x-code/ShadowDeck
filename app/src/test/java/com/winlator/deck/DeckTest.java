package com.winlator.deck;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.winlator.xserver.extensions.PresentExtension;

import org.junit.Test;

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
}
