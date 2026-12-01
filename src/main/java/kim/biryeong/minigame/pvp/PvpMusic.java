package kim.biryeong.minigame.pvp;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;
import kim.biryeong.minigame.MinigameTemplate;
import kim.biryeong.minigame.magic.BgmTrack;
import kim.biryeong.minigamelib.MinigameLib;
import kim.biryeong.minigamelib.Playback;
import net.minecraft.network.protocol.game.ClientboundStopSoundPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;

/**
 * Match background music: one looping track per member, played through minigame-lib's music service.
 *
 * <p>The track ships in this mod's resource pack ({@code assets/magicalschool/sounds/bgm/magical_girl.ogg},
 * event {@code bgm.magical_girl}, {@code "stream": true}). minigame-lib plays it once for its exact length and
 * skips players whose pack is not loaded yet; on completion we start it again while the player is still in a
 * match, so a late pack still gets music from the next loop. Each member has their own loop, so joining mid
 * match does not restart anyone else's music. Server thread only.
 */
public final class PvpMusic {
    public static final Identifier TRACK = BgmTrack.MAGICAL_GIRL.sound();
    static final float VOLUME = 0.7f;

    private static final Map<UUID, Playback> PLAYING = new HashMap<>();

    private PvpMusic() {
    }

    /** Length of the bundled track in seconds, read once from the Ogg stream. */
    public static double seconds() {
        return BgmTrack.MAGICAL_GIRL.seconds();
    }

    /** Starts (or restarts) the loop for {@code player} while {@code wanted} holds. */
    static void start(ServerPlayer player, Predicate<ServerPlayer> wanted) {
        stop(player);
        double length = seconds();
        if (length <= 0) {
            return;
        }
        MinecraftServer server = player.level().getServer();
        // A vanilla game track playing over the BGM would clash; the client waits minutes before picking another.
        player.connection.send(new ClientboundStopSoundPacket(null, SoundSource.MUSIC));
        Playback playback;
        try {
            playback = MinigameLib.get(server).music().playSound(TRACK, length, VOLUME, List.of(player), false);
        } catch (IllegalArgumentException | IllegalStateException e) {
            // Not registered with the music service yet, or a cinematic owns their music: no BGM this time.
            MinigameTemplate.LOGGER.debug("PvP music skipped for {}: {}", player.getScoreboardName(), e.getMessage());
            return;
        }
        UUID id = player.getUUID();
        PLAYING.put(id, playback);
        playback.completion().thenAccept(result -> server.execute(() -> {
            if (PLAYING.get(id) != playback) {
                return;
            }
            PLAYING.remove(id);
            if (result.status() == Playback.Status.COMPLETED && !player.hasDisconnected() && wanted.test(player)) {
                start(player, wanted);
            }
        }));
    }

    static void stop(ServerPlayer player) {
        Playback playback = PLAYING.remove(player.getUUID());
        if (playback != null) {
            playback.stop();
        }
    }

    static boolean playing(ServerPlayer player) {
        Playback playback = PLAYING.get(player.getUUID());
        return playback != null && !playback.done();
    }
}
