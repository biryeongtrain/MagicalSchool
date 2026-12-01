package kim.biryeong.minigame.exam;

import com.google.gson.JsonParser;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.function.Consumer;
import javax.imageio.ImageIO;
import kim.biryeong.minigame.MinigameTemplate;
import kim.biryeong.minigame.magic.ui.HudCanvas;
import kim.biryeong.minigamelib.MinigameLib;
import kim.biryeong.minigamelib.Playback;
import kim.biryeong.minigamelib.cinematic.CinematicBuilder;
import kim.biryeong.minigamelib.cinematic.CinematicData.ResolvedScene;
import kim.biryeong.minigamelib.cinematic.CinematicListener;
import kim.biryeong.minigamelib.cinematic.Skins;
import kim.biryeong.minigamelib.cinematic.dialogue.DialogueAssets;
import kim.biryeong.minigamelib.cinematic.dialogue.DialogueStyle;
import kim.biryeong.minigamelib.cinematic.dialogue.DialogueStyle.TextFormat;
import kim.biryeong.minigamelib.cinematic.dialogue.SkinBustRenderer;
import kim.biryeong.minigamelib.shaderfx.api.ShaderEffects;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundBundlePacket;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitlesAnimationPacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.component.ResolvableProfile;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The exam's spoken scenes, played with minigame-lib's cinematic dialogue: the opening ceremony, the briefing in
 * the atrium and the president's advice when a boss walks in. The camera leaves the player for the
 * scene and the dialogue box shows her portrait; players without the resource pack (they would not see the box) get
 * the same lines in chat instead, and so do GameTest players.
 *
 * <p>The "andlist" skin is shipped in the mod and registered before the resource pack is built: portrait
 * {@value #SKIN}, mannequin texture {@code skin:andlist}, and a signed profile so the school's mannequin needs no
 * Mojang lookup.
 */
public final class ExamScenes {
    static final String SKIN = "andlist";
    static final String TALK_PORTRAIT = "magicalschool.andlist.front";
    static final String SPEAKER = "앤드리스트";
    static final String NARRATOR = "아스트랄 마법학교";
    static final int GOLD = 0xF4D58D;
    private static @Nullable ResolvableProfile profile;

    private ExamScenes() {
    }

    /** Before the pack is built: the skin, its signed profile and the president's dialogue style. */
    static void register() {
        try (var png = ExamScenes.class.getResourceAsStream("/magicalschool/skins/andlist.png");
             var json = ExamScenes.class.getResourceAsStream("/magicalschool/skins/andlist_profile.json")) {
            if (png == null || json == null) {
                throw new IllegalStateException("missing /magicalschool/skins/andlist.*");
            }
            var skin = ImageIO.read(png);
            boolean slim = SkinBustRenderer.isSlim(skin);
            Skins.register(SKIN, skin, slim);
            var front = new SkinBustRenderer.Options(0, 0, 8, 2, 0xFFE9A15A);
            DialogueAssets.registerPortraitImage(TALK_PORTRAIT, SkinBustRenderer.render(skin, slim, front));
            var textures = JsonParser.parseReader(new InputStreamReader(json, StandardCharsets.UTF_8)).getAsJsonObject()
                    .getAsJsonArray("properties").get(0).getAsJsonObject();
            profile = ResolvableProfile.createResolved(Skins.signed(SKIN, textures.get("value").getAsString(),
                    textures.get("signature").getAsString()));
        } catch (Exception e) {
            MinigameTemplate.LOGGER.error("Cannot load the andlist skin; the president falls back to a Mojang lookup", e);
        }
        DialogueStyle.forSpeaker(SPEAKER, DialogueStyle.of().nameColor(GOLD).lineColor(0x8A6E3A).highlightColor(0xFFF1C2)
                .textColor(0xF4F1EC).name(TextFormat.of().bold(true)));
        DialogueStyle.forSpeaker(NARRATOR, DialogueStyle.of().nameColor(0xA9B8D8).lineColor(0x4D5F8F).highlightColor(0xDDE4F5)
                .textColor(0xDDE4F5).text(TextFormat.of().italic(true)));
        DialogueStyle.forSpeaker("학장 아르카누스", DialogueStyle.of().nameColor(0xD08BFF).lineColor(0x5A3A7A));
    }

    /** The president's skin as a mannequin profile, or null when it could not be loaded. */
    static @Nullable ResolvableProfile profile() {
        return profile;
    }

    // ---- playing ------------------------------------------------------------------------------------------------

    /** One line of a scene, kept so the same words can go to chat. {@code wait}: the viewer jumps or clicks to go on. */
    record Line(String speaker, @Nullable String portrait, String text, boolean waits) {
        static Line her(String text) {
            return new Line(SPEAKER, SKIN, text, true);
        }
    }

    static boolean canWatch(ServerPlayer player) {
        return !player.hasDisconnected()
                && eu.pb4.polymer.resourcepack.api.PolymerResourcePackUtils.hasMainPack(player.connection)
                && !watching(player);
    }

    static boolean watching(ServerPlayer player) {
        var server = player.level().getServer();
        return server != null && MinigameLib.get(server).cinematics().watching(player);
    }

    static void stop(ServerPlayer player) {
        if (watching(player)) {
            MinigameLib.get(player.level().getServer()).cinematics().stop(player);
        }
    }

    /**
     * Plays {@code scene} to the viewers who can see it and sends {@code lines} as chat to the rest. {@code done}
     * runs on the server thread for every viewer when the scene completed or chat was used; not when it was cut short.
     */
    static void play(Collection<ServerPlayer> players, ResolvedScene scene, List<Line> lines, Consumer<ServerPlayer> done) {
        play(players, scene, lines, done, CinematicListener.NONE);
    }

    static @Nullable Playback play(Collection<ServerPlayer> players, ResolvedScene scene, List<Line> lines,
                                   Consumer<ServerPlayer> done, CinematicListener listener) {
        return play(players, scene, lines, done, listener, null);
    }

    static @Nullable Playback play(Collection<ServerPlayer> players, ResolvedScene scene, List<Line> lines,
                                   Consumer<ServerPlayer> done, CinematicListener listener,
                                   @Nullable Consumer<ServerPlayer> failed) {
        List<ServerPlayer> watch = new ArrayList<>();
        for (ServerPlayer player : players) {
            if (canWatch(player)) {
                watch.add(player);
            } else if (!player.hasDisconnected()) {
                chat(player, lines);
                done.accept(player);
            }
        }
        if (watch.isEmpty()) {
            return null;
        }
        for (ServerPlayer player : watch) {
            // A camera session drops ordinary DisplayHud packets, removals included, so the HUD has to go first or
            // it stays frozen over the whole scene. The HUD owners skip drawing while the player is watching.
            HudCanvas.clear(player, "");
        }
        var server = watch.getFirst().level().getServer();
        Playback playback;
        try {
            playback = MinigameLib.get(server).cinematics().play(scene, watch, listener);
        } catch (RuntimeException e) {
            MinigameTemplate.LOGGER.error("Cannot play the scene {}; sending it as chat", scene.scene().id(), e);
            for (ServerPlayer player : watch) {
                chat(player, lines);
                done.accept(player);
            }
            return null;
        }
        playback.completion().thenAccept(result -> server.execute(() -> {
            if (result.status() == Playback.Status.COMPLETED) {
                for (ServerPlayer player : watch) {
                    if (!player.hasDisconnected()) {
                        done.accept(player);
                    }
                }
            } else if (result.status() == Playback.Status.FAILED && failed != null) {
                MinigameTemplate.LOGGER.warn("Scene {} failed: {}", scene.scene().id(), result.detail());
                for (ServerPlayer player : watch) {
                    if (!player.hasDisconnected() && !watching(player)) {
                        failed.accept(player);
                    }
                }
            }
        }));
        return playback;
    }

    static void chat(ServerPlayer player, List<Line> lines) {
        for (Line line : lines) {
            player.sendSystemMessage(Component.empty()
                    .append(Component.literal(plain(line.speaker()) + "  ").withColor(GOLD))
                    .append(Component.literal(plain(line.text())).withColor(0xF2EBDD)));
        }
    }

    /** The words without MiniMessage tags, for chat. */
    static String plain(String text) {
        return text.replaceAll("</?[a-z#0-9_:]+>", "");
    }

    // ---- the exam's lines -------------------------------------------------------------------------------------

    static List<Line> briefingLines() {
        return List.of(
                timed("갈림길에선 문 앞 금색 발판에 서서 다음 방을 골라 줘. 표가 더 많은 쪽으로 다 같이 갈 거야!"),
                timed("동료가 쓰러지면 20초 안에 곁에서 웅크려서 일으켜 줘! 못 일어나면 그 방에선 잠시 영혼이 되고 공용 결계도 한 칸 줄어. 결계가 다 닳으면 탈락이야!"));
    }

    static List<Line> bossLines(int act) {
        return switch (act) {
            case 0 -> List.of(timed("원래는 말해 주면 안 되는데… 아르덴의 보호마법을 받쳐 주는 게 이 방 어딘가에 있을 거야. 그걸 먼저 찾아봐!"));
            case 1 -> List.of(timed("학장님 체력이 절반이 되면 보호마법을 펼치실 거야. 바닥에 새겨진 마법진에 한 명씩 올라가서 버티면 풀려!"));
            default -> List.of(timed("안녕! 이게 마지막 시험인데 학장님이 회의때매 금방 가버리셔서 말야…  이번엔 힌트같은거 안줄태니 어떻게 이길지 잘 생각해서 싸워봐!"));
        };
    }

    static List<Line> victoryLines() {
        return List.of(timed("해냈네! 이제 너희도 우리 학교 학생이야. 축하해!"));
    }

    /** The opening ceremony's narration over the castle. */
    static final Line CEREMONY_NARRATION = new Line(NARRATOR, null,
            "별이 유난히 빛나는 밤, 아스트랄 마법학교의 입학식이 열립니다. 당신은 입학 시험을 치르러 왔습니다.", false);

    /** The president greets the examinees in the great hall; timed, since everyone watches together. */
    static List<Line> ceremonyLines() {
        return List.of(
                timed("어서 와! 난 이 학교 학생회장 앤드리스트야. 입학 시험 보러 온 거지?"),
                timed("내 뒤에 있는 문 너머가 시험장이야!"),
                timed("출발 전까지는 자유롭게 둘러봐도 돼!"),
                timed("그럼 시험 잘 쳐! 응원할게!"));
    }

    static Line timed(String text) {
        return new Line(SPEAKER, SKIN, text, false);
    }

    // ---- scenes -------------------------------------------------------------------------------------------------

    private static final int BRIEFING_MOVE_TICKS = 240;
    private static final int CAMERA_KEY_INTERVAL = 4;

    private record CameraPose(Vec3 position, Vec3 aim, float fov) {
        void key(CinematicBuilder.KeyBuilder<?> track, int tick) {
            track.key(tick, position, yaw(position, aim), pitch(position, aim)).fov(fov);
        }
    }

    /** Append an eased cubic move to the same shot. Short linear intervals preserve its continuous motion. */
    private static void cameraMove(CinematicBuilder.KeyBuilder<?> track, int startTick, int endTick,
                                   CameraPose start, Vec3 guideIn, Vec3 guideOut, CameraPose end) {
        int firstTick = startTick == 0 ? 0 : startTick + CAMERA_KEY_INTERVAL;
        for (int tick = firstTick; tick < endTick; tick += CAMERA_KEY_INTERVAL) {
            double time = (double) (tick - startTick) / (endTick - startTick);
            double progress = time * time * (3 - 2 * time);
            Vec3 entry = start.position().lerp(guideIn, progress);
            Vec3 middle = guideIn.lerp(guideOut, progress);
            Vec3 exit = guideOut.lerp(end.position(), progress);
            Vec3 position = entry.lerp(middle, progress).lerp(middle.lerp(exit, progress), progress);
            new CameraPose(position, start.aim().lerp(end.aim(), progress),
                    start.fov() + (end.fov() - start.fov()) * (float) progress).key(track, tick);
        }
        end.key(track, endTick);
    }

    /** The briefing in the atrium: the president (a mannequin) in front of the start circle, seen from the approach. */
    static ResolvedScene briefing(ResourceKey<Level> dimension, Vec3 stand, List<Line> lines) {
        Vec3 face = stand.add(0, 1.55, 0);
        Vec3 start = stand.add(1.5, 4.2, 9.5);
        Vec3 descend = stand.add(0.9, 2.1, 4.2);
        Vec3 approach = stand.add(0.6, 1.75, 2.6);
        Vec3 end = stand.add(0.1, 1.8, 2.3);
        CinematicBuilder builder = CinematicBuilder.scene("magicalschool.exam.briefing").name("입학 시험 안내")
                .dimension(dimension)
                .shot(0, track -> cameraMove(track, 0, BRIEFING_MOVE_TICKS,
                        new CameraPose(start, face, 60), descend, approach, new CameraPose(end, face, 42)))
                .mannequin(SKIN, SKIN, a -> a.skin(SKIN).key(0, stand.x, stand.y, stand.z, 0, 0)
                        .key(120, stand.x, stand.y, stand.z, 8, -2).smooth().key(260, stand.x, stand.y, stand.z, -10, 2).smooth())
                .letterbox();
        dialogue(builder, BRIEFING_START, lines, BRIEFING_HOLD);
        return builder.build();
    }

    static final int CEREMONY_NARRATION_START = 24, CEREMONY_NARRATION_HOLD = 48, CEREMONY_HOLD = 34;
    static final int CEREMONY_HALL = Math.max(104,
            estimate(CEREMONY_NARRATION_START, List.of(CEREMONY_NARRATION), CEREMONY_NARRATION_HOLD));
    static final int CEREMONY_HER = CEREMONY_HALL + 92;

    /** When line {@code index} of {@code lines} starts, for lines placed from {@code start} with {@code hold}. */
    static int lineStart(int start, List<Line> lines, int index, int hold) {
        return estimate(start, lines.subList(0, index), hold);
    }

    /** How long the ceremony lasts. */
    static int ceremonyLength(List<Line> lines) {
        return estimate(CEREMONY_HER, lines, CEREMONY_HOLD) + 12;
    }

    /**
     * The opening ceremony descends past the school name, flies through the hall door and approaches the president
     * above the aisle. Her farewell follows a low arc around the dais that brings the examinees into view.
     */
    static ResolvedScene ceremony(ResourceKey<Level> dimension, HubMap map, List<Line> lines) {
        Vec3 npc = map.npc();
        Vec3 face = npc.add(0, 1.52, 0);
        Vec3 title = map.title();
        Vec3 front = Vec3.directionFromRotation(0, map.npcYaw());
        Vec3 side = new Vec3(-front.z, 0, front.x);
        Vec3 crowd = npc.add(front.scale(7)).add(0, 1.3, 0);
        CameraPose sky = new CameraPose(ceremonyOpening(map), title, 64);
        CameraPose hall = new CameraPose(npc.add(0, 3.8, 16), face, 54);
        CameraPose close = new CameraPose(face.add(front.scale(2.2)).add(side.scale(0.75)).add(0, 0.08, 0), face, 46);
        CameraPose farewell = new CameraPose(npc.subtract(front.scale(2.6)).add(side.scale(3.7)).add(0, 3.5, 0), crowd, 57);
        int farewellStart = lineStart(CEREMONY_HER, lines, 3, CEREMONY_HOLD) - 8;
        int end = ceremonyLength(lines);
        CinematicBuilder builder = CinematicBuilder.scene("magicalschool.exam.ceremony").name("입학 시험 개회")
                .dimension(dimension)
                .shot(0, track -> {
                    // Descend before the south doorway, then follow the center of the aisle above the audience.
                    cameraMove(track, 0, CEREMONY_HER, sky, title.add(0, 17.5, 22), npc.add(0, 2.1, 42.5), hall);
                    cameraMove(track, CEREMONY_HER, farewellStart, hall, npc.add(0.25, 4.15, 10.5),
                            npc.add(-1.2, 2.8, 4.3), close);
                    cameraMove(track, farewellStart, end - 10, close, close.position().add(side.scale(3.6)).add(0, 1.2, 0),
                            farewell.position().add(front.scale(2.2)).add(side.scale(0.5)), farewell);
                })
                .letterbox()
                .transition(0, "minigamelib:transition-noise", 40, 0x000000)
                .duration(end);
        builder.dialogue(CEREMONY_NARRATION_START, d -> d.gap(6).hold(CEREMONY_NARRATION_HOLD)
                .say(CEREMONY_NARRATION.speaker(), null, CEREMONY_NARRATION.text()).speed(SPEED));
        dialogue(builder, CEREMONY_HER, lines, CEREMONY_HOLD);
        return builder.build();
    }

    static Vec3 ceremonyOpening(HubMap map) {
        return map.title().add(0, 26, 64);
    }

    /** A boss walks in: the camera from behind the squads onto the boss, then the president's advice. */
    static ResolvedScene bossIntro(int act, ResourceKey<Level> dimension, Vec3 boss, Vec3 crowd, List<Line> lines) {
        Vec3 target = boss.add(0, act == 2 ? 1.45 : act == 0 ? 3.8 : 3.4, 0);
        Vec3 front = crowd.subtract(boss).multiply(1, 0, 1).normalize();
        Vec3 side = new Vec3(front.z, 0, -front.x);
        Vec3 back = crowd.add(0, 3.2, 0).add(front.scale(4));
        Vec3 in = boss.add(front.scale(act == 2 ? 5 : act == 0 ? 11 : 9))
                .add(side.scale(act == 2 ? 1.2 : 2.5)).add(0, act == 0 ? 3.0 : act == 1 ? 2.2 : 1.75, 0);
        int fadeAt = estimate(BOSS_DIALOGUE_START, lines, BOSS_HOLD);
        CinematicBuilder builder = CinematicBuilder.scene("magicalschool.exam.boss" + act).name((act + 1) + "막 보스")
                .dimension(dimension)
                .shot(0, track -> cameraMove(track, 0, 90, new CameraPose(back, target, 62),
                        back.lerp(in, 0.34), back.lerp(in, 0.68).add(side.scale(0.75)).add(0, 0.35, 0),
                        new CameraPose(in, target, 48)))
                .letterbox()
                .transition(0, "minigamelib:transition-hbars", 14, 0x000000)
                .marker(fadeAt, BOSS_RETURN_FADE)
                .duration(fadeAt + BOSS_FADE_TO_BLACK + 1);
        dialogue(builder, BOSS_DIALOGUE_START, lines, BOSS_HOLD);
        return builder.build();
    }

    static final String BOSS_RETURN_FADE = "boss_return_fade";
    static final int BOSS_FADE_TO_BLACK = 6, BOSS_RETURN_HOLD = 2, BOSS_FADE_FROM_BLACK = 7;

    static void fade(ServerPlayer player, int fadeIn, int hold, int fadeOut) {
        player.connection.send(new ClientboundBundlePacket(List.of(
                new ClientboundSetTitlesAnimationPacket(fadeIn, hold, fadeOut),
                new ClientboundSetTitleTextPacket(ShaderEffects.effectComponent(ShaderEffects.FADE.location(), 0)))));
    }

    static final String VICTORY_JUMP = "andlist_celebrate";
    static final int VICTORY_START = 10, VICTORY_HOLD = 36, VICTORY_TICKS = 92;

    static ResolvedScene victory(ServerLevel level, Vec3 stand, Vec3 front, List<Line> lines) {
        Vec3 side = new Vec3(-front.z, 0, front.x);
        Vec3 target = stand.add(0, 1.45, 0);
        Vec3 far = stand.add(front.scale(3.35)).add(side.scale(.60)).add(0, 1.62, 0);
        Vec3 near = stand.add(front.scale(2.95)).add(side.scale(-.35)).add(0, 1.52, 0);
        var builder = CinematicBuilder.scene("magicalschool.exam.victory").name("합격 축하")
                .dimension(level.dimension())
                .shot(0, k -> k.key(0, far, yaw(far, target), pitch(far, target)).fov(59)
                        .key(VICTORY_TICKS, near, yaw(near, target), pitch(near, target)).fov(56).smooth())
                .letterbox()
                .marker(8, VICTORY_JUMP)
                .duration(VICTORY_TICKS);
        dialogue(builder, VICTORY_START, lines, VICTORY_HOLD);
        return builder.build();
    }

    static final int SPEED = 26;
    static final int BRIEFING_START = 14, BRIEFING_HOLD = 26, BOSS_DIALOGUE_START = 16, BOSS_HOLD = 30;

    /** About when timed {@code lines} starting at {@code start} end (minigame-lib's rule: 8 + typing + hold, then the gap). */
    static int estimate(int start, List<Line> lines, int hold) {
        int end = start;
        for (Line line : lines) {
            end += 8 + (int) Math.ceil(plain(line.text()).length() * 20.0 / SPEED) + (line.waits() ? 1 : hold) + 6;
        }
        return end;
    }

    /** Adds the lines from {@code start}; timed lines hold {@code hold} ticks. */
    private static void dialogue(CinematicBuilder builder, int start, List<Line> lines, int hold) {
        builder.dialogue(start, d -> {
            d.gap(6);
            if (hold > 0) {
                d.hold(hold);
            }
            for (Line line : lines) {
                d.say(line.speaker(), line.portrait(), line.text()).speed(SPEED);
                if (line.waits()) {
                    d.waitForInput();
                }
            }
        });
    }

    private static float yaw(Vec3 from, Vec3 to) {
        Vec3 d = to.subtract(from);
        return (float) Math.toDegrees(Math.atan2(-d.x, d.z));
    }

    private static float pitch(Vec3 from, Vec3 to) {
        Vec3 d = to.subtract(from);
        return (float) -Math.toDegrees(Math.atan2(d.y, Math.hypot(d.x, d.z)));
    }
}
