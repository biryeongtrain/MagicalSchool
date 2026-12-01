package kim.biryeong.minigame.magic;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.nio.file.Files;
import java.nio.file.Path;
import kim.biryeong.minigamelib.music.OggVorbis;
import org.junit.jupiter.api.Test;

/** The pack's only custom sound is the match music; spells use vanilla sounds. */
class MusicAssetsTest {
    private static final Path ASSETS = Path.of("src", "main", "resources", "assets", "magicalschool");

    @Test
    void gameMusicIsStreamedAndBundled() throws Exception {
        JsonObject sounds = JsonParser.parseString(Files.readString(ASSETS.resolve("sounds.json"))).getAsJsonObject();
        assertEquals(4, sounds.size());
        assertTrack(sounds, "snap", 230.63);
        assertTrack(sounds, "magical_girl", 176.55);
        assertTrack(sounds, "dragon_flame", 198.67);
        assertTrack(sounds, "checkmate", 187.11);
    }

    private static void assertTrack(JsonObject sounds, String id, double expectedSeconds) throws Exception {
        JsonObject sound = sounds.getAsJsonObject("bgm." + id).getAsJsonArray("sounds").get(0).getAsJsonObject();
        assertTrue(sound.get("stream").getAsBoolean(), "long tracks must stream");
        String name = sound.get("name").getAsString();
        assertEquals("magicalschool:bgm/" + id, name);
        double seconds = OggVorbis.duration(ASSETS.resolve("sounds").resolve(name.substring(name.indexOf(':') + 1) + ".ogg"));
        assertEquals(expectedSeconds, seconds, 0.05);
    }
}
