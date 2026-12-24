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
}
