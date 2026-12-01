package kim.biryeong.minigame;

import java.util.List;
import kim.biryeong.minigame.magic.input.Loadout;
import kim.biryeong.minigame.magic.input.SkillKey;
import kim.biryeong.minigame.magic.spell.Spells;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;

/**
 * The short Korean commands: every alias is registered, and the redirecting ones take the full command's
 * arguments. The PvP shortcuts are only checked for being there; running them would move players into the shared
 * lobby that {@code PvpGameTest} uses.
 */
public final class CommandAliasesGameTest {
    @GameTest
    public void aliasesExistAndTakeTheFullCommandsArguments(GameTestHelper helper) {
        ServerPlayer player = helper.makeMockServerPlayerInLevel();
        Loadout.reset(player);
        var dispatcher = helper.getLevel().getServer().getCommands().getDispatcher();
        for (List<String> alias : CommandAliases.REDIRECTS) {
            helper.assertTrue(dispatcher.getRoot().getChild(alias.getFirst()) != null, "/" + alias.getFirst() + " is missing");
        }
        for (String alias : CommandAliases.SHORTCUTS) {
            helper.assertTrue(dispatcher.getRoot().getChild(alias) != null, "/" + alias + " is missing");
        }
        try {
            CommandAliases.run(player, "로드아웃 q scintilla");
            helper.assertTrue(Loadout.get(player, SkillKey.DROP) == Spells.SCINTILLA,
                    "/로드아웃 q scintilla put " + Loadout.get(player, SkillKey.DROP) + " on Q");
            CommandAliases.run(player, "배치 lmb none");
            helper.assertTrue(Loadout.get(player, SkillKey.PRIMARY) == null, "/배치 lmb none left the left click on");
            CommandAliases.run(player, "배치 reset");
            helper.assertTrue(Loadout.all(player).equals(Loadout.defaults()), "/배치 reset did not reset");
            // Without arguments an alias runs the command itself.
            CommandAliases.run(player, "로드아웃");
            CommandAliases.run(player, "대전 status");
        } catch (Exception e) {
            throw helper.assertionException(net.minecraft.network.chat.Component.literal("an alias failed: " + e.getMessage()));
        }
        helper.assertTrue(!dispatcher.parse("마법책", player.createCommandSourceStack()).getReader().canRead(), "/마법책 does not parse");
        helper.getLevel().getServer().getPlayerList().remove(player);
        helper.succeed();
    }
}
