package kim.biryeong.minigame.exam;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import kim.biryeong.minigame.magic.spell.School;
import kim.biryeong.minigame.magic.spell.Spell;
import kim.biryeong.minigame.magic.spell.Spells;
import net.minecraft.server.level.ServerPlayer;
import org.jspecify.annotations.Nullable;

/**
 * One player's state inside a run: their run build (aptitude, spells found, boons), whether they are down or a
 * ghost, and what they contributed. The build is gone when the run ends; the player's own aptitude and loadout are
 * put back from {@link #savedLoadout}.
 */
public final class RunPlayer {
    public enum Life { ALIVE, DOWNED, GHOST }

    /** Contribution categories on the results screen (design doc 7.4). */
    public enum Stat {
        DAMAGE("피해", "수석 화력"), CONTROL("제어", "제어의 달인"), SUPPORT("회복·보호", "보건위원"),
        REVIVE("부활", "응급구조대"), COMBO("협공", "협공 파트너");

        public final String title;
        public final String award;

        Stat(String title, String award) {
            this.title = title;
            this.award = award;
        }
    }

    public ServerPlayer player;
    public final UUID id;
    public final School major;
    public final School minor;
    final Map<School, Integer> aptitude;
    final Set<Spell> owned = new LinkedHashSet<>();
    final Map<Boon, Integer> boons = new EnumMap<>(Boon.class);
    final ExamBoons.PlayerState boonState = new ExamBoons.PlayerState();
    final Map<Stat, Float> stats = new EnumMap<>(Stat.class);
    Set<Boon> lastOffered = EnumSet.noneOf(Boon.class);
    @Nullable List<String> savedLoadout;
    List<String> runLoadout;
    final List<Spell> catchUpSpells = new ArrayList<>();
    int departedEncounter = -1;
    float departedHealth;
    @Nullable Squad squad;
    int spawnSlot;
    Life life = Life.ALIVE;
    int downUntil;
    /** Down with nobody to help: gets up alone when {@link #downUntil} comes. */
    boolean selfRise;
    /** No damage until this tick: a moment to get away after standing up. */
    int graceUntil;
    private final float[] recentEnemyDamage = new float[ExamRules.ENEMY_DAMAGE_WINDOW_TICKS];
    private int lastEnemyDamageTick = -1;
    int reviveProgress;
    @Nullable UUID reviver;
    boolean phoenixUsed;
    /** Reactions this player set off, by name (for the build nickname). */
    final Map<String, Integer> reactions = new java.util.HashMap<>();
    int joinedAt = -1;

    RunPlayer(ServerPlayer player, School major, School minor) {
        this.player = player;
        this.id = player.getUUID();
        this.major = major;
        this.minor = minor;
        this.aptitude = Picks.startAptitude(major, minor);
        Spell first = Spells.bySchool(major).getFirst();
        Spell second = Spells.bySchool(minor).getFirst();
        owned.add(first);
        owned.add(second);
        runLoadout = List.of(first.id().toString(), second.id().toString(), "", "");
    }

    float enemyDamageRoom(int now) {
        int expired = Math.clamp(now - lastEnemyDamageTick, 0, recentEnemyDamage.length);
        for (int i = 0; i < expired; i++) {
            recentEnemyDamage[(now - i) % recentEnemyDamage.length] = 0;
        }
        lastEnemyDamageTick = now;
        float limit = player.getMaxHealth() * ExamRules.ENEMY_DAMAGE_WINDOW_FRACTION;
        float used = 0;
        for (float damage : recentEnemyDamage) {
            used += damage;
        }
        return Math.max(0, limit - used);
    }

    float takeEnemyDamage(int now, float damage) {
        float accepted = Math.min(damage, enemyDamageRoom(now));
        recentEnemyDamage[now % recentEnemyDamage.length] += accepted;
        return accepted;
    }

    public Map<School, Integer> aptitude() {
        return aptitude;
    }

    public Set<Spell> owned() {
        return owned;
    }

    public Map<Boon, Integer> boons() {
        return boons;
    }

    public int level(Boon boon) {
        return boons.getOrDefault(boon, 0);
    }

    public boolean alive() {
        return life == Life.ALIVE;
    }

    public Life life() {
        return life;
    }

    public @Nullable Squad squad() {
        return squad;
    }

    public float stat(Stat stat) {
        return stats.getOrDefault(stat, 0f);
    }

    void add(Stat stat, float amount) {
        if (amount > 0) {
            stats.merge(stat, amount, Float::sum);
        }
    }

    void addAptitude(School school, int amount) {
        aptitude.merge(school, amount, (a, b) -> Math.min(School.MAX_APTITUDE, a + b));
    }

    /** A nickname from the build (design doc 5.7), for the results screen. */
    String nickname() {
        int fire = level(Boon.KINDLING) + level(Boon.EMBERS), frost = level(Boon.RIME) + level(Boon.CRYSTAL);
        if (reactions.getOrDefault("증기 폭발", 0) >= 2) {
            return "증기 포병";
        }
        if (frost >= 2) {
            return "빙결 사냥꾼";
        }
        if (stat(Stat.REVIVE) >= 2 || stat(Stat.SUPPORT) >= 40) {
            return "빛의 수호자";
        }
        if (level(Boon.STATIC) + level(Boon.OVERLOAD) >= 2) {
            return "번개 산탄";
        }
        if (level(Boon.UMBRAL_MARK) + level(Boon.EVENT_HORIZON) >= 2) {
            return "중력 지휘관";
        }
        if (level(Boon.GLASS_CANNON) > 0) {
            return "유리 대포";
        }
        if (fire >= 2) {
            return "화염 장전수";
        }
        return major.title + " 전공 수험생";
    }
}
