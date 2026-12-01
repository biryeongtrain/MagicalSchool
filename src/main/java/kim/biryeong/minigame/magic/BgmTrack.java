package kim.biryeong.minigame.magic;

import java.io.IOException;
import java.io.InputStream;
import kim.biryeong.minigame.MinigameTemplate;
import kim.biryeong.minigamelib.music.OggVorbis;
import net.minecraft.resources.Identifier;

public enum BgmTrack {
    SNAP("snap"),
    MAGICAL_GIRL("magical_girl"),
    DRAGON_FLAME("dragon_flame"),
    CHECKMATE("checkmate");

    private final Identifier sound;
    private final String file;
    private double seconds = -1;

    BgmTrack(String name) {
        sound = MagicalSchoolMagic.id("bgm." + name);
        file = "/assets/" + sound.getNamespace() + "/sounds/bgm/" + name + ".ogg";
    }

    public Identifier sound() {
        return sound;
    }

    public synchronized double seconds() {
        if (seconds < 0) {
            try (InputStream in = BgmTrack.class.getResourceAsStream(file)) {
                if (in == null) {
                    throw new IOException("missing " + file);
                }
                seconds = OggVorbis.duration(in);
            } catch (IOException e) {
                MinigameTemplate.LOGGER.error("Cannot read BGM {}", file, e);
                seconds = 0;
            }
        }
        return seconds;
    }
}
