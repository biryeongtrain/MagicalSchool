package kim.biryeong.minigame.pvp;

import eu.pb4.polymer.virtualentity.api.ElementHolder;
import eu.pb4.polymer.virtualentity.api.attachment.ChunkAttachment;
import eu.pb4.polymer.virtualentity.api.elements.TextDisplayElement;
import java.util.ArrayList;
import java.util.List;
import kim.biryeong.minigame.magic.fx.Frame;
import kim.biryeong.minigame.magic.fx.SpriteLayer;
import kim.biryeong.minigame.magic.fx.SpriteScene;
import kim.biryeong.minigame.magic.spell.School;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Brightness;
import net.minecraft.world.entity.Display;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

/**
 * What the lobby shows besides blocks: floating labels over the title, the portal (with the live match status),
 * the shrines, the altar, the range and the rules board, and slowly turning magic circles made of the spell
 * sprites: one filling the portal arch, one on the plaza floor with a halo over the monument, one on the altar
 * and an emblem over each shrine. The sprite scenes are restarted if something clears all effects.
 */
final class LobbyDecor {
    static final int GOLD = 0xF4D58D, IVORY = 0xF2EBDD, MUTED = 0xA7AFB8;
    private static final int STEP = 4;

    private final ServerLevel level;
    private final PvpLobbyMap map;
    private final List<ElementHolder> holders = new ArrayList<>();
    private final ElementHolder statusHolder;
    private final TextDisplayElement status;
    private @Nullable Component shownStatus;
    private final List<Ambience> scenes = new ArrayList<>();

    LobbyDecor(ServerLevel level, PvpLobbyMap map) {
        this.level = level;
        this.map = map;
        ElementHolder title = holder(map.title().add(0, 0.6, 0));
        add(title, Component.literal("별빛 테라스").withStyle(s -> s.withColor(GOLD).withBold(true)), 2.8f, 0.4f, 0);
        add(title, Component.literal("마법 대전 대기실").withColor(IVORY), 1.3f, -0.15f, 0);

        statusHolder = holder(map.portalLabel());
        add(statusHolder, Component.literal("⚔  마법 대전  ⚔").withStyle(s -> s.withColor(GOLD).withBold(true)), 2.4f, 0.5f, 0);
        status = add(statusHolder, Component.literal("포털에 들어가면 경기에 참가합니다").withColor(IVORY), 1.0f, -0.35f, 0x80101418);

        for (PvpLobbyMap.Shrine shrine : map.shrines()) {
            ElementHolder holder = holder(shrine.pos().add(0, 0.2, 0));
            add(holder, Component.literal(shrine.school().title).withStyle(s -> s.withColor(shrine.school().color).withBold(true)), 1.3f, 0.25f, 0);
            add(holder, Component.literal(shrine.school().role).withColor(MUTED), 0.6f, 0, 0);
        }
        ElementHolder book = holder(map.bookLabel());
        add(book, Component.literal("마법서 제단").withStyle(s -> s.withColor(GOLD).withBold(true)), 1.4f, 0.25f, 0);
        add(book, Component.literal("제단에 올라 웅크리면(Shift) 주문 배치를 바꿉니다").withColor(IVORY), 0.65f, 0, 0x80101418);

        ElementHolder range = holder(map.rangeLabel());
        add(range, Component.literal("훈련장").withStyle(s -> s.withColor(GOLD).withBold(true)), 1.6f, 0.4f, 0);
        add(range, Component.literal("허수아비를 공격하면 피해량과 DPS가 머리 위에 나옵니다\n"
                + "벽 뒤 허수아비로 광역 주문이 엄폐물을 넘는지 확인해 보세요").withColor(IVORY), 0.65f, 0, 0x80101418);

        ElementHolder rules = holder(map.rules().add(0, 0.2, 0));
        add(rules, Component.empty()
                .append(Component.literal("대기실 안내\n").withStyle(s -> s.withColor(GOLD).withBold(true)))
                .append(Component.literal("모두 무적이며 서로 공격할 수 없습니다\n"
                        + "지팡이로 주문을 마음껏 시험해 보세요\n"
                        + "9번 칸 마법서나 서쪽 제단에서 배치를 바꿉니다\n"
                        + "북쪽 포털로 들어가면 경기에 참가합니다\n"
                        + "/참가: 경기 참가  ·  /나가기: 원래 있던 곳으로").withColor(IVORY)), 0.75f, 0, 0xB0101418);
        startScenes();
    }

    private ElementHolder holder(Vec3 at) {
        ElementHolder holder = new ElementHolder();
        holders.add(holder);
        ChunkAttachment.of(holder, level, at);
        return holder;
    }

    private static TextDisplayElement add(ElementHolder holder, Component text, float scale, float up, int background) {
        TextDisplayElement display = new TextDisplayElement(text);
        display.setBillboardMode(Display.BillboardConstraints.CENTER);
        display.setBackground(background);
        display.setShadow(background == 0);
        display.setBrightness(Brightness.FULL_BRIGHT);
        display.setLineWidth(400);
        display.setScale(new Vector3f(scale));
        display.setTranslation(new Vector3f(0, up, 0));
        holder.addElement(display);
        return display;
    }

    /** The second line over the portal: what the match is doing right now. */
    void status(Component text) {
        if (!text.equals(shownStatus)) {
            shownStatus = text;
            status.setText(text);
            statusHolder.tick();
        }
    }

    void tick(int now) {
        if (now % 40 == 0 && scenes.stream().anyMatch(SpriteScene::isDiscarded)) {
            for (Ambience scene : scenes) {
                scene.discard();
            }
            scenes.clear();
            startScenes();
        }
    }

    private void startScenes() {
        var portal = map.portal();
        Vec3 gate = new Vec3((portal.minX + portal.maxX) / 2, (portal.minY + portal.maxY) / 2, portal.maxZ - 0.5);
        Frame south = Frame.facing(new Vec3(0, 0, 1));
        Frame up = Frame.facing(new Vec3(0, 1, 0));
        scenes.add(new Ambience(level, gate)
                .plane("circle_void_outer", 0xFFFFFF, gate, south, 5.6f, 0.02f, 0.9f)
                .plane("circle_void_inner", 0xFFFFFF, gate.add(0, 0, 0.05), south, 3.9f, -0.035f, 0.95f)
                .plane("swirl", 0xD6B3FF, gate.add(0, 0, 0.1), south, 3.0f, 0.07f, 0.8f));

        Vec3 floor = new Vec3(map.circle().x, Math.floor(map.circle().y) + 0.04, map.circle().z);
        scenes.add(new Ambience(level, floor)
                .plane("circle_light_outer", 0xFFFFFF, floor, up, 15f, 0.004f, 0.55f)
                .plane("halo_nodes8", 0xFFE7A8, floor.add(0, 8.4, 0), up, 5f, -0.02f, 0.9f)
                .camera("glow", 0xC9A8FF, floor.add(0, 8.4, 0), 2.4f, 0.12f, 0.8f));

        Vec3 altar = new Vec3((map.book().minX + map.book().maxX) / 2, map.book().minY + 0.55, (map.book().minZ + map.book().maxZ) / 2);
        Ambience hall = new Ambience(level, altar)
                .plane("halo_nodes5", 0xFFE08A, altar, up, 3.4f, 0.015f, 0.85f);
        for (PvpLobbyMap.Shrine shrine : map.shrines()) {
            hall.camera(emblem(shrine.school()), 0xFFFFFF, shrine.pos().add(0, 1.4, 0), 0.95f, 0.08f, 1f);
        }
        scenes.add(hall);
        for (Ambience scene : scenes) {
            scene.start();
        }
    }

    private static String emblem(School school) {
        return switch (school) {
            case FIRE -> "emblem_sol";
            case FROST -> "emblem_hiems";
            case EARTH -> "emblem_terra_motus";
            case STORM -> "emblem_volturna";
            case VOID -> "emblem_abyssus";
            case LIGHT -> "emblem_lux";
        };
    }

    void destroy() {
        for (ElementHolder holder : holders) {
            holder.destroy();
        }
        holders.clear();
        for (Ambience scene : scenes) {
            scene.discard();
        }
        scenes.clear();
    }

    /** Sprites that turn (planes) or bob (camera sprites) for as long as the lobby is open. */
    private static final class Ambience extends SpriteScene {
        private record Part(SpriteLayer layer, Vec3 at, @Nullable Frame frame, float size, float speed, float alpha) {
        }

        private final List<Part> parts = new ArrayList<>();

        Ambience(ServerLevel level, Vec3 origin) {
            super(level, origin);
        }

        Ambience plane(String sprite, int rgb, Vec3 at, Frame frame, float diameter, float speed, float alpha) {
            parts.add(new Part(plane(sprite, rgb, STEP), at, frame, diameter, speed, alpha));
            return this;
        }

        Ambience camera(String sprite, int rgb, Vec3 at, float size, float bob, float alpha) {
            parts.add(new Part(camera(sprite, rgb, STEP), at, null, size, bob, alpha));
            return this;
        }

        @Override
        protected boolean update() {
            if (age % STEP != 0) {
                return true;
            }
            for (int i = 0; i < parts.size(); i++) {
                Part part = parts.get(i);
                // Fade in over the first second instead of popping in.
                float alpha = part.alpha() * Math.min(1, age / 20f + 0.15f);
                if (part.frame() != null) {
                    part.layer().pose(offset(part.at()), part.frame().orientation(), part.speed() * age, part.size(),
                            part.size(), alpha);
                } else {
                    double bob = Math.sin((age + i * 17) * 0.08) * part.speed();
                    part.layer().pose(offset(part.at().add(0, bob, 0)), 0, part.size(), 0, alpha);
                }
            }
            return true;
        }
    }
}
