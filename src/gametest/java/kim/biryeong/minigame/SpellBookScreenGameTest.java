package kim.biryeong.minigame;

import java.util.List;
import java.util.Map;
import kim.biryeong.minigame.magic.book.SpellBook;
import kim.biryeong.minigame.magic.book.SpellBookScreen;
import kim.biryeong.minigame.magic.input.Aptitude;
import kim.biryeong.minigame.magic.input.Loadout;
import kim.biryeong.minigame.magic.input.SkillInput;
import kim.biryeong.minigame.magic.input.SkillKey;
import kim.biryeong.minigame.magic.input.Staff;
import kim.biryeong.minigame.magic.spell.School;
import kim.biryeong.minigame.magic.spell.Spells;
import kim.biryeong.minigame.magic.ui.HudScreens;
import kim.biryeong.minigamelib.displayhud.DisplayHud;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.ai.attributes.Attributes;

/**
 * The full-screen spell book on a mock-connected player: its clickable regions drive the same loadout rule as
 * the chest book, it stays within the node budget, it owns the skill keys while open and leaves nothing behind.
 * Clicks go through {@link HudScreens#qaClick}, the same action a pointer click runs.
 */
public final class SpellBookScreenGameTest {
    private static final String PREFIX = "magicalschool_book_";

    private static ServerPlayer player(GameTestHelper helper) {
        ServerPlayer player = helper.makeMockServerPlayerInLevel();
        Loadout.reset(player);
        Aptitude.setAll(player, Map.of());
        player.setItemInHand(InteractionHand.MAIN_HAND, Staff.create());
        return player;
    }

    private static long nodes(ServerPlayer player) {
        return DisplayHud.getHuds(player).keySet().stream().filter(id -> id.startsWith(PREFIX)).count();
    }

    private static SpellBookScreen open(GameTestHelper helper, ServerPlayer player) {
        SpellBookScreen screen = new SpellBookScreen(player);
        helper.assertTrue(HudScreens.open(player, screen), "the spell book did not open");
        return screen;
    }

    private static void click(GameTestHelper helper, ServerPlayer player, String target) {
        helper.assertTrue(HudScreens.qaClick(player, target), "no target " + target + " in " + HudScreens.qaTargets(player));
    }

    private static void done(GameTestHelper helper, ServerPlayer player) {
        HudScreens.close(player);
        player.getSkillManager().terminateCasting();
        helper.getLevel().getServer().getPlayerList().remove(player);
        helper.succeed();
    }

    @GameTest
    public void theScreenDrawsEverySchoolSpellAndKeyWithinTheNodeBudget(GameTestHelper helper) {
        ServerPlayer player = player(helper);
        open(helper, player);
        List<String> targets = HudScreens.qaTargets(player);
        for (School school : School.values()) {
            helper.assertTrue(targets.contains("tab_" + school.id), "missing tab " + school.id);
        }
        for (SkillKey key : SkillKey.values()) {
            helper.assertTrue(targets.contains("slot_" + key.id), "missing key slot " + key.id);
        }
        var storm = Spells.bySchool(School.STORM);
        // The default loadout starts on left click's school (storm).
        for (var spell : storm.stream().filter(spell -> !spell.spec().examAndPractice).toList()) {
            helper.assertTrue(targets.contains("card_" + spell.spec().path), "missing card " + spell.name());
        }
        long count = nodes(player);
        helper.assertTrue(count > 60 && count <= 120, "spell book uses " + count + " display nodes (budget 120)");
        helper.assertTrue(player.getAttribute(Attributes.MOVEMENT_SPEED).getModifier(
                kim.biryeong.minigame.magic.MagicalSchoolMagic.id("hud_screen")) != null, "the player is not held still");
        click(helper, player, "turn_page");
        for (var spell : storm.stream().filter(spell -> spell.spec().examAndPractice).toList()) {
            click(helper, player, "card_" + spell.spec().path);
            helper.assertTrue(((SpellBookScreen) HudScreens.current(player)).selected() == null,
                    "a practice spell was selected in an ordinary world");
        }
        helper.assertTrue(!HudScreens.qaTargets(player).contains("card_scintilla"), "the old cards stayed on page two");
        click(helper, player, "tab_earth");
        helper.assertTrue(HudScreens.qaTargets(player).contains("card_terra")
                && !HudScreens.qaTargets(player).contains("card_vallum"), "changing schools did not reset the page");
        done(helper, player);
    }

    @GameTest
    public void clicksEquipMoveAndEmptyThroughTheAptitudeRule(GameTestHelper helper) {
        ServerPlayer player = player(helper);
        SpellBookScreen screen = open(helper, player);
        click(helper, player, "tab_earth");
        helper.assertTrue(screen.school() == School.EARTH, "the earth tab did not open earth");
        // Terra (10) on Q.
        click(helper, player, "card_terra");
        helper.assertTrue(screen.selected() == Spells.TERRA, "the card did not pick terra");
        click(helper, player, "slot_q");
        helper.assertTrue(Loadout.get(player, SkillKey.DROP) == Spells.TERRA, "Q did not get terra");
        helper.assertTrue(screen.selected() == null, "the pick stays after equipping");
        // Terra Motus (50) on left click: earth 60 > 50, refused, the pick stays for another key.
        click(helper, player, "card_terra_motus");
        click(helper, player, "slot_primary");
        helper.assertTrue(Loadout.get(player, SkillKey.PRIMARY) == Spells.FULGUR, "an over-budget spell was equipped");
        helper.assertTrue(screen.selected() == Spells.TERRA_MOTUS, "a refused equip dropped the pick");
        // In place of Terra on Q it fits (50 of 50).
        click(helper, player, "slot_q");
        helper.assertTrue(Loadout.get(player, SkillKey.DROP) == Spells.TERRA_MOTUS, "terra motus did not replace terra");
        // A key with a spell and nothing picked picks that spell up; another key then takes it and the two
        // keys swap, as with /magic loadout.
        click(helper, player, "slot_q");
        helper.assertTrue(screen.selected() == Spells.TERRA_MOTUS, "clicking a full key did not pick its spell");
        click(helper, player, "slot_f");
        helper.assertTrue(Loadout.get(player, SkillKey.SWAP) == Spells.TERRA_MOTUS && Loadout.get(player, SkillKey.DROP) == Spells.NOX,
                "Q and F did not swap");
        // The cross empties a key.
        click(helper, player, "slot_f_clear");
        helper.assertTrue(Loadout.get(player, SkillKey.SWAP) == null, "the cross did not empty F");
        // Below a spell's cost the card refuses to be picked, also after an outside change.
        Aptitude.set(player, School.EARTH, 30);
        SpellBook.refresh(player);
        click(helper, player, "card_terra_motus");
        helper.assertTrue(screen.selected() == null, "a spell above the aptitude was picked");
        done(helper, player);
    }

    @GameTest
    public void theWheelTurnsSchoolsAndBackUndoesThePickThenCloses(GameTestHelper helper) {
        ServerPlayer player = player(helper);
        SpellBookScreen screen = open(helper, player);
        int held = player.getInventory().getSelectedSlot();
        HudScreens.hotbar(player, (held + 1) % 9);
        helper.assertTrue(screen.school() == School.VOID, "the wheel did not turn storm to void");
        HudScreens.hotbar(player, (held + 8) % 9);
        helper.assertTrue(screen.school() == School.STORM, "the wheel did not turn back");
        click(helper, player, "card_scintilla");
        helper.assertTrue(HudScreens.click(player, true) && screen.selected() == null, "right click did not drop the pick");
        // Clicks within three ticks are one click arriving as several packets.
        helper.runAfterDelay(4, () -> {
            HudScreens.click(player, true);
            helper.assertFalse(HudScreens.active(player), "right click without a pick did not close");
            helper.assertTrue(nodes(player) == 0, "closing left " + nodes(player) + " nodes");
            helper.assertTrue(player.getAttribute(Attributes.MOVEMENT_SPEED).getModifier(
                    kim.biryeong.minigame.magic.MagicalSchoolMagic.id("hud_screen")) == null, "closing kept the player still");
            done(helper, player);
        });
    }

    @GameTest
    public void skillKeysDoNotCastWhileTheBookIsOpen(GameTestHelper helper) {
        ServerPlayer player = player(helper);
        open(helper, player);
        for (SkillKey key : SkillKey.values()) {
            SkillInput.vanilla(player, key);
        }
        helper.assertFalse(player.getSkillManager().isCasting(), "a skill key cast through the open book");
        HudScreens.close(player);
        // After the key-hold window, so the next packet is a new press.
        helper.runAfterDelay(10, () -> {
            helper.assertTrue(SkillInput.vanilla(player, SkillKey.DROP) && player.getSkillManager().isCasting(),
                    "keys did not cast again after closing");
            done(helper, player);
        });
    }
}
