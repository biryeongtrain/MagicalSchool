package kim.biryeong.minigame.exam;

import eu.pb4.polymer.resourcepack.api.PolymerResourcePackUtils;
import java.util.List;
import java.util.UUID;
import kim.biryeong.minigame.mixin.MannequinAccessor;
import kim.biryeong.minigame.magic.ui.HudScreens;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.decoration.Mannequin;
import net.minecraft.world.item.component.ResolvableProfile;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The student council president, the hub's main NPC: a mannequin wearing the "andlist" skin (shipped with the mod and
 * signed, see {@link ExamScenes}; a Mojang lookup by UUID only if that failed), standing in front of the exam gate. She
 * explains the entrance exam, gives boss advice, sets your major and minor and passes on rumors. Crouch next to her
 * to talk and choose a topic from the conversation panel.
 */
final class HubNpc {
    static final String NAME = "학생회장 앤드리스트";
    /** Mojang profile of the "andlist" skin (slim, school uniform). */
    static final UUID SKIN = UUID.fromString("a6476ab8-e7d3-4ac8-8d65-ce03f6d5e6e2");
    static final double TALK_RANGE = 3.2;

    private static final String[] RUMORS = {
            "아르덴은 예전에 사서로 일하던 골렘이야! 서고를 옮긴 뒤로는 시험관을 맡고 있어. 그렇다고 방심하면 안 돼!",
            "서고에 거북이가 왜 있냐고…? 생물학 동아리 애들이 애완 거북이한테 마법진을 먹였는데, 그 뒤로 마법을 쓰더라! 그래서 신입생 시험에 데려오자고 했어. 내 생각이었어!",
            "주문을 그렇게 자주 이어 쓰진 말아 줘… 그거 치우기 엄청 힘들단 말이야…",
            "학장님이 왜 중간 시험에 나오시냐고…? 원래는 최종 시험에 나오고 싶으셨는데 회의 때문에 일찍 가셔야 한대…",
    };
    private static final List<String> EXPLAIN = List.of(
            "한 번에 여러 명이 같이 들어갈 수 있어!",
            "서로 주문을 맞춰 쓰면 더 강해! 예를 들어 동료가 얼린 적에게 불을 쓰면 더 큰 피해를 줄 수 있어!",
            "시험에서 얻은 주문과 각인은 가지고 나올 수 없어!");
    private static final String BOSS_TIP = "보스를 얼리거나 묶어 봐! 제어 게이지가 가득 차면 잠깐 움직이지 못할 거야.";

    private final Vec3 at;
    private final float yaw;
    private @Nullable Mannequin entity;
    private int rumor;

    HubNpc(Vec3 at, float yaw) {
        this.at = at;
        this.yaw = yaw;
    }

    @Nullable Mannequin entity() {
        return entity;
    }

    boolean is(net.minecraft.world.entity.Entity other) {
        return entity != null && other == entity;
    }

    void spawn(ServerLevel level, @Nullable String team) {
        discard();
        Mannequin mannequin = Mannequin.create(EntityTypes.MANNEQUIN, level);
        var accessor = (MannequinAccessor) mannequin;
        accessor.magicalschool$setImmovable(true);
        ResolvableProfile shipped = ExamScenes.profile();
        accessor.magicalschool$setProfile(shipped != null ? shipped : ResolvableProfile.createUnresolved(SKIN));
        accessor.magicalschool$setHideDescription(true);
        var knockback = mannequin.getAttribute(Attributes.KNOCKBACK_RESISTANCE);
        if (knockback != null) {
            knockback.setBaseValue(1);
        }
        mannequin.setSilent(true);
        mannequin.setCustomName(Component.literal(NAME).withColor(0xF4D58D));
        mannequin.setCustomNameVisible(true);
        mannequin.snapTo(at.x, at.y, at.z, yaw, 0);
        mannequin.setYHeadRot(yaw);
        level.addFreshEntity(mannequin);
        if (team != null) {
            var scoreboard = level.getServer().getScoreboard();
            var playerTeam = scoreboard.getPlayerTeam(team);
            if (playerTeam != null) {
                scoreboard.addPlayerToTeam(mannequin.getScoreboardName(), playerTeam);
            }
        }
        entity = mannequin;
    }

    /** Turns her head to the nearest player and keeps her in place. */
    void tick(List<ServerPlayer> players) {
        Mannequin mannequin = entity;
        if (mannequin == null || mannequin.isRemoved()) {
            return;
        }
        if (mannequin.position().distanceToSqr(at) > 0.25) {
            mannequin.teleportTo(at.x, at.y, at.z);
        }
        ServerPlayer nearest = null;
        double best = 64;
        for (ServerPlayer player : players) {
            double d = player.distanceToSqr(mannequin);
            if (d < best) {
                best = d;
                nearest = player;
            }
        }
        float target = yaw;
        if (nearest != null) {
            Vec3 to = nearest.position().subtract(mannequin.position());
            target = (float) Math.toDegrees(Math.atan2(-to.x, to.z));
        }
        float head = mannequin.getYHeadRot();
        float next = head + net.minecraft.util.Mth.wrapDegrees(target - head) * 0.3f;
        mannequin.setYHeadRot(next);
        mannequin.setYRot(yaw + net.minecraft.util.Mth.clamp(net.minecraft.util.Mth.wrapDegrees(next - yaw), -35, 35));
    }

    boolean near(ServerPlayer player) {
        return entity != null && !entity.isRemoved() && player.level() == entity.level()
                && player.distanceToSqr(entity) <= TALK_RANGE * TALK_RANGE;
    }

    void discard() {
        if (entity != null && !entity.isRemoved()) {
            entity.discard();
        }
        entity = null;
    }

    // ---- the conversation ----------------------------------------------------------------------------------------

    /** Show the greeting and topics together so the first choice is available immediately. */
    void talk(ServerPlayer player) {
        if (!near(player) || ExamScenes.watching(player) || HudScreens.active(player)) {
            return;
        }
        String greeting = ExamGame.hasMajor(player)
                ? "안녕! 다시 봐서 반갑네, " + player.getScoreboardName() + "!"
                : "안녕! 난 앤드리스트야!";
        if (HudScreens.style() == null || !PolymerResourcePackUtils.hasMainPack(player.connection)) {
            ExamScenes.chat(player, List.of(ExamScenes.Line.her(greeting)));
            chatHelp(player);
            return;
        }
        HudScreens.open(player, new TalkScreen(player, this, greeting, List.of(
                new TalkScreen.Choice("입학 시험이 뭐야?", s -> s.say(EXPLAIN)),
                new TalkScreen.Choice("보스는 어떻게 상대해?", s -> s.say(List.of(BOSS_TIP))),
                new TalkScreen.Choice("전공 정하기", s -> ExamGame.chooseMajor(player)),
                new TalkScreen.Choice("요즘 소문 있어?", s -> s.say(List.of(RUMORS[rumor++ % RUMORS.length]))),
                new TalkScreen.Choice("고마워, 다음에 봐", TalkScreen::close))));
    }

    /** Without the pack: how to do in chat what the menu does. */
    private void chatHelp(ServerPlayer player) {
        player.sendSystemMessage(Component.literal("[" + NAME + "] ").withColor(0xF4D58D)
                .append(Component.literal("전공 지정 · /시험 전공 <분파> [부전공]\n화염 fire / 얼음 frost / 땅 earth / 번개 storm / 공허 void / 빛 light")
                        .withColor(0xF2EBDD)));
    }
}
