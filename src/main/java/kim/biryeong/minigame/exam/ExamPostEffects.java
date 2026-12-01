package kim.biryeong.minigame.exam;

import eu.pb4.polymer.resourcepack.api.PolymerResourcePackUtils;
import java.util.HashMap;
import java.util.Map;
import kim.biryeong.minigame.magic.MagicalSchoolMagic;
import kim.biryeong.minigame.magic.spell.School;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import org.jetbrains.annotations.Nullable;

/** A short, private screen accent for confirmed boon events. */
final class ExamPostEffects {
    enum Look {
        FIRE("fire"), FROST("frost"), EARTH("earth"), STORM("storm"), VOID("void"), LIGHT("light"),
        FOCUS("focus"), GUARD("guard"), PHOENIX("phoenix");

        final Identifier id;

        Look(String path) {
            id = MagicalSchoolMagic.id("exam/" + path);
        }

        static Look forSchool(@Nullable School school) {
            if (school == null) {
                return FOCUS;
            }
            return switch (school) {
                case FIRE -> FIRE;
                case FROST -> FROST;
                case EARTH -> EARTH;
                case STORM -> STORM;
                case VOID -> VOID;
                case LIGHT -> LIGHT;
            };
        }
    }

    private static final int MIN_INTERVAL = 20;
    private final ExamRun run;
    private final Map<ServerPlayer, Pulse> pulses = new HashMap<>();

    ExamPostEffects(ExamRun run) {
        this.run = run;
    }

    void acquired(ServerPlayer player, Boon boon, boolean catchUp) {
        play(player, Look.forSchool(boon.school), 12, 2, catchUp);
    }

    void triggered(ServerPlayer player, Boon boon) {
        switch (boon) {
            case PHOENIX_FEATHER -> play(player, Look.PHOENIX, 16, 3, false);
            case BEDROCK, STEADY_FOOTING, OATH, JOINT_PRACTICE, SPARE_UNIFORM, WARM_LIGHT ->
                    play(player, Look.GUARD, 10, 1, false);
            default -> play(player, Look.forSchool(boon.school), 7, 0, false);
        }
    }

    private void play(ServerPlayer player, Look look, int duration, int priority, boolean catchUp) {
        ServerLevel level = player.level();
        if (!eligible(player, level, catchUp) || !PolymerResourcePackUtils.hasMainPack(player.connection)) {
            return;
        }
        Pulse previous = pulses.get(player);
        int now = run.now();
        if (previous != null && now - previous.started < MIN_INTERVAL && priority <= previous.priority) {
            return;
        }
        stop(player);
        if (player.addPostEffect(look.id)) {
            pulses.put(player, new Pulse(look.id, level, now, duration, priority, catchUp));
        }
    }

    void tick() {
        int now = run.now();
        var iterator = pulses.entrySet().iterator();
        while (iterator.hasNext()) {
            var entry = iterator.next();
            ServerPlayer player = entry.getKey();
            Pulse pulse = entry.getValue();
            boolean eligible = eligible(player, pulse.level, pulse.catchUp);
            if (!eligible || now - pulse.started >= pulse.duration) {
                remove(player, pulse);
            }
            if (!eligible || now - pulse.started >= MIN_INTERVAL) {
                iterator.remove();
            }
        }
    }

    void stop(ServerPlayer player) {
        Pulse pulse = pulses.remove(player);
        if (pulse != null) {
            remove(player, pulse);
        }
    }

    void clear() {
        pulses.forEach(ExamPostEffects::remove);
        pulses.clear();
    }

    private boolean eligible(ServerPlayer player, ServerLevel level, boolean catchUp) {
        if (player.hasDisconnected() || player.isRemoved() || player.level() != level || ExamScenes.watching(player)) {
            return false;
        }
        if (catchUp) {
            return run.isPending(player);
        }
        RunPlayer member = run.member(player);
        return member != null && member.alive() && level == run.level();
    }

    private static void remove(ServerPlayer player, Pulse pulse) {
        if (pulse.effect != null) {
            player.removePostEffect(pulse.effect);
            pulse.effect = null;
        }
    }

    private static final class Pulse {
        private @Nullable Identifier effect;
        private final ServerLevel level;
        private final int started;
        private final int duration;
        private final int priority;
        private final boolean catchUp;

        private Pulse(Identifier effect, ServerLevel level, int started, int duration, int priority, boolean catchUp) {
            this.effect = effect;
            this.level = level;
            this.started = started;
            this.duration = duration;
            this.priority = priority;
            this.catchUp = catchUp;
        }
    }
}
