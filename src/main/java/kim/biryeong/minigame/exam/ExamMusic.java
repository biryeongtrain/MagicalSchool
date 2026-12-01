package kim.biryeong.minigame.exam;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import kim.biryeong.minigame.MinigameTemplate;
import kim.biryeong.minigame.magic.BgmTrack;
import kim.biryeong.minigamelib.MinigameLib;
import kim.biryeong.minigamelib.Playback;
import kim.biryeong.minigamelib.music.MusicPacks;
import net.minecraft.network.protocol.game.ClientboundStopSoundPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import org.jetbrains.annotations.Nullable;

/** Each listener gets their own loop so new arrivals do not restart the group's music. */
final class ExamMusic {
    private static final float VOLUME = 0.65f;
    private final Map<ServerPlayer, Playing> listeners = new HashMap<>();

    static @Nullable BgmTrack track(ExamRun.Phase phase, int act) {
        return switch (phase) {
            case BRIEFING -> BgmTrack.SNAP;
            case ROOMS, BOSS, INTERMISSION -> switch (act) {
                case 0 -> BgmTrack.MAGICAL_GIRL;
                case 1 -> BgmTrack.DRAGON_FLAME;
                default -> BgmTrack.CHECKMATE;
            };
            default -> null;
        };
    }

    void sync(ServerPlayer player, @Nullable BgmTrack track, int now) {
        Playing playing = listeners.get(player);
        if (playing != null && playing.track() == track && !playing.playback().done() && MusicPacks.ready(player)) {
            return;
        }
        stop(player);
        // Retry quickly when a pack arrives late or a cinematic temporarily owns the music channel.
        if (track == null || now % 10 != 0 || !MusicPacks.ready(player)) {
            return;
        }
        boolean scene = ExamScenes.watching(player);
        if (scene && track != BgmTrack.SNAP) {
            return;
        }
        double seconds = track.seconds();
        if (seconds <= 0) {
            return;
        }
        try {
            var music = MinigameLib.get(player.level().getServer()).music();
            player.connection.send(new ClientboundStopSoundPacket(null, SoundSource.MUSIC));
            Playback playback = music.playSound(track.sound(), seconds, VOLUME, List.of(player), scene);
            listeners.put(player, new Playing(track, playback));
        } catch (IllegalArgumentException | IllegalStateException e) {
            MinigameTemplate.LOGGER.debug("Exam BGM delayed for {}: {}", player.getScoreboardName(), e.getMessage());
        }
    }

    void stop(ServerPlayer player) {
        Playing playing = listeners.remove(player);
        if (playing != null) {
            playing.playback().stop();
        }
    }

    void clear() {
        listeners.values().forEach(playing -> playing.playback().stop());
        listeners.clear();
    }

    private record Playing(BgmTrack track, Playback playback) {}
}
