package com.winlator.deck;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

import java.util.List;

public class DeckTest {
    @Test
    public void resolutionFollowsPanelShape() {
        assertEquals("1152x720", GameStore.screenSize(2400, 1504, 720));
        assertEquals("1280x720", GameStore.screenSize(1920, 1080, 720));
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
