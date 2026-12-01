package kim.biryeong.minigame.magic.hud;

import eu.pb4.polymer.resourcepack.api.PolymerResourcePackUtils;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import kim.biryeong.minigame.magic.MagicalSchoolMagic;
import kim.biryeong.minigame.magic.input.SkillKey;
import kim.biryeong.minigame.magic.spell.Spell;
import kim.biryeong.minigamelib.cinematic.CameraViews;
import kim.biryeong.minigamelib.displayhud.DisplayHud;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;

/**
 * The spell HUD: a skill bar with cooldowns and a cast bar, drawn with minigame-lib's DisplayHud.
 *
 * <p>Spells report what happens through the static methods below; the HUD draws once per tick, after
 * every skill has ticked. Only players are shown a HUD, and only once their client has the resource
 * pack, because the screen placement is done by the pack's shaders.
 */
public final class SpellHud {
    private static final String PREFIX = MagicalSchoolMagic.NAMESPACE + ":hud/";
    private static final Map<UUID, Session> SESSIONS = new HashMap<>();

    public enum Outcome { COMPLETED, INTERRUPTED, CANCELLED, ABANDONED }

    private SpellHud() {
    }

    public static void register() {
        ServerTickEvents.END_SERVER_TICK.register(SpellHud::tick);
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> SESSIONS.remove(handler.getPlayer().getUUID()));
        ServerLifecycleEvents.SERVER_STOPPING.register(_ -> SESSIONS.clear());
    }

    public static void castStarted(LivingEntity caster, Spell spell, int castTicks) {
        Session session = session(caster);
        if (session != null) {
            session.cast.start(spell, castTicks);
        }
    }

    public static void castProgress(LivingEntity caster, Spell spell, int elapsed) {
        Session session = session(caster);
        if (session != null) {
            session.cast.progress(spell, elapsed);
        }
    }

    public static void released(LivingEntity caster, Spell spell) {
        Session session = session(caster);
        if (session != null) {
            session.cast.release(spell);
        }
    }

    public static void castEnded(LivingEntity caster, Spell spell, Outcome outcome) {
        Session session = session(caster);
        if (session == null) {
            return;
        }
        session.cast.end(spell, switch (outcome) {
            case COMPLETED, ABANDONED -> CastBar.Result.COMPLETED;
            case INTERRUPTED -> CastBar.Result.INTERRUPTED;
            case CANCELLED -> CastBar.Result.CANCELLED;
        });
    }

    public static void cooldownStarted(LivingEntity caster, Spell spell, int ticks) {
        Session session = session(caster);
        if (session != null) {
            session.skills.cooldownStarted(spell, ticks);
        }
    }

    /** The player tried to cast a spell that is still recharging. */
    public static void denied(ServerPlayer player, Spell spell) {
        Session session = session(player);
        if (session != null) {
            session.skills.deny(spell);
        }
    }

    /** The player pressed a skill key that has no spell on it. */
    public static void emptyKey(ServerPlayer player, SkillKey key) {
        Session session = session(player);
        if (session != null) {
            session.skills.denyEmpty(key);
        }
    }

    /** The player tried to back out of a cast that is already committed. */
    public static void cannotCancel(ServerPlayer player) {
        Session session = session(player);
        if (session != null) {
            session.cast.refuse();
        }
    }

    /** True when the player sees this HUD, so callers can skip their text fallback. */
    public static boolean isShown(ServerPlayer player) {
        return session(player) != null;
    }

    private static Session session(LivingEntity entity) {
        if (!(entity instanceof ServerPlayer player) || player.hasDisconnected() || CameraViews.get(player) != null) {
            // Camera views drop HUD spawn packets. Recreate removed sprites once gameplay resumes.
            return null;
        }
        Session session = SESSIONS.get(player.getUUID());
        if (session != null && session.isBroken()) {
            SESSIONS.remove(player.getUUID());
            session.remove();
            session = null;
        }
        if (session == null && PolymerResourcePackUtils.hasMainPack(player.connection)) {
            session = new Session(player);
            SESSIONS.put(player.getUUID(), session);
        }
        return session;
    }

    private static void tick(MinecraftServer server) {
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            Session session = session(player);
            if (session != null) {
                session.render(player);
            }
        }
    }

    private static final class Session {
        final SkillBar skills = new SkillBar();
        final CastBar cast = new CastBar();
        final List<HudSprite> sprites = new ArrayList<>();

        Session(ServerPlayer player) {
            // Spawn order is draw order on the client: plates first, numbers last.
            sprites.addAll(skills.sprites());
            sprites.addAll(cast.sprites());
            for (int i = 0; i < sprites.size(); i++) {
                String id = PREFIX + i;
                DisplayHud.removeHud(player, id);
                sprites.get(i).spawn(player, id);
            }
        }

        boolean isBroken() {
            for (HudSprite sprite : sprites) {
                if (sprite.isRemoved()) {
                    return true;
                }
            }
            return false;
        }

        void render(ServerPlayer player) {
            skills.render(player, cast.active());
            cast.render();
            for (HudSprite sprite : sprites) {
                sprite.flush();
            }
        }

        void remove() {
            for (HudSprite sprite : sprites) {
                sprite.remove();
            }
        }
    }
}
