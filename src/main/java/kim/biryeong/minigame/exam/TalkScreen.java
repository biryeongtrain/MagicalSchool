package kim.biryeong.minigame.exam;

import eu.pb4.polymer.resourcepack.api.PolymerResourcePackUtils;
import java.util.List;
import java.util.function.Consumer;
import kim.biryeong.minigame.magic.ui.Box;
import kim.biryeong.minigame.magic.ui.HudCanvas;
import kim.biryeong.minigame.magic.ui.HudCanvas.Align;
import kim.biryeong.minigame.magic.ui.HudScreen;
import kim.biryeong.minigame.magic.ui.HudScreens;
import kim.biryeong.minigame.magic.ui.UiFont;
import kim.biryeong.minigamelib.cinematic.dialogue.DialogueAssets;
import net.minecraft.core.Holder;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;

/**
 * The president's greeting, her replies and the topics share one screen. Click a topic or press its number;
 * right click closes the conversation.
 */
final class TalkScreen extends HudScreen {
    private static final int GOLD = 0xF4D58D, IVORY = 0xF2EBDD, MUTED = 0xA7AFB8;
    private static final float TOPIC_LEFT = 774, TOPIC_WIDTH = 778, ROW = 54;

    record Choice(String label, Consumer<TalkScreen> action) {
    }

    private final HubNpc npc;
    private final List<Choice> choices;
    private List<String> lines;

    TalkScreen(ServerPlayer player, HubNpc npc, String greeting, List<Choice> choices) {
        super(player, "magicalschool_talk");
        this.npc = npc;
        this.choices = List.copyOf(choices);
        this.lines = List.of(greeting);
    }

    @Override
    protected boolean stillValid() {
        return npc.near(player) && !ExamScenes.watching(player)
                && PolymerResourcePackUtils.hasMainPack(player.connection);
    }

    @Override
    protected void draw(Frame f) {
        HudCanvas c = f.canvas;
        Box panel = new Box(960, 590, 1312, 630);
        c.rect("panel", panel.x(), panel.y(), panel.width(), panel.height(), 104, 0x1B1713);
        c.frame("panel_edge", panel, 2, 106, 0x68583C);
        DialogueAssets.portrait(ExamScenes.TALK_PORTRAIT)
                .ifPresent(portrait -> c.dialogueSprite("portrait", portrait, 535, 849, 538, 123));
        c.rect("divider", 751, 590, 2, 540, 109, 0x504232);
        c.label("speaker", HubNpc.NAME, UiFont.TITLE, TOPIC_LEFT + 12, 353, 0.96f, GOLD, Align.LEFT, 130);
        int row = 0;
        for (String line : lines) {
            for (String wrapped : UiFont.BODY.wrap(line, 1.08f, TOPIC_WIDTH - 24, 3)) {
                c.label("reply" + row, wrapped, UiFont.BODY, TOPIC_LEFT + 12, 412 + row * 30,
                        1.08f, IVORY, Align.LEFT, 130);
                row++;
            }
        }
        for (int i = 0; i < choices.size(); i++) {
            String key = "choice" + i;
            Choice choice = choices.get(i);
            Box b = new Box(TOPIC_LEFT + TOPIC_WIDTH / 2, 593 + i * ROW, TOPIC_WIDTH, 46);
            boolean hot = f.focused(key);
            c.image(key, hot ? "book_button_hover" : "book_button_normal", b.x(), b.y(), b.width(), b.height(), 108, GOLD);
            c.label(key + "_label", (i + 1) + ".  " + choice.label(), UiFont.BODY, b.x() - b.width() / 2 + 28, b.y(), 1,
                    hot ? IVORY : GOLD, Align.LEFT, 130);
            f.target(key, b, screen -> pick(choice));
        }
        c.label("hint", "좌클릭·숫자키 고르기  ·  우클릭 닫기", UiFont.SMALL, TOPIC_LEFT + 12, 863, MUTED, Align.LEFT);
    }

    private void pick(Choice choice) {
        click();
        choice.action().accept(this);
    }

    @Override
    protected void onHotbar(int slot) {
        if (slot < choices.size()) {
            pick(choices.get(slot));
        }
    }

    void close() {
        HudScreens.close(player);
    }

    void say(List<String> reply) {
        lines = List.copyOf(reply);
    }

    private void click() {
        player.connection.send(new ClientboundSoundPacket(Holder.direct(SoundEvents.UI_BUTTON_CLICK.value()), SoundSource.MASTER,
                player.getX(), player.getEyeY(), player.getZ(), 0.4f, 1.5f, player.getRandom().nextLong()));
    }

}
