package kim.biryeong.minigame;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.tree.CommandNode;
import java.util.List;
import kim.biryeong.minigame.pvp.PvpGame;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.server.level.ServerPlayer;

/**
 * Short Korean commands for what players type most. Each alias either redirects to the full command, so it takes
 * the same arguments and suggestions ({@code /로드아웃 q scintilla} is {@code /magic loadout q scintilla}), or does
 * the step that fits where the player is ({@code /대기실}, {@code /참가}). The full commands stay unchanged.
 *
 * <pre>
 * /마법책              /magic book
 * /로드아웃, /배치     /magic loadout [reset | &lt;key&gt; &lt;spell&gt;]
 * /대전                /pvp [status | join | play | ...]
 * /대기실              /pvp join, or /pvp lobby while in a match
 * /참가                /pvp play in the lobby, otherwise /pvp join
 * /나가기              /pvp leave (match → lobby → home)
 * /귀환                /pvp quit (straight home)
 * </pre>
 *
 * Register after the commands they point to, so the target nodes exist.
 */
public final class CommandAliases {
    /** Alias → path of the full command it redirects to. */
    public static final List<List<String>> REDIRECTS = List.of(
            List.of("마법책", "magic", "book"),
            List.of("로드아웃", "magic", "loadout"),
            List.of("배치", "magic", "loadout"),
            List.of("대전", "pvp"));
    public static final List<String> SHORTCUTS = List.of("대기실", "참가", "나가기", "귀환");

    private CommandAliases() {
    }

    public static void register() {
        CommandRegistrationCallback.EVENT.register((dispatcher, registries, environment) -> {
            for (List<String> alias : REDIRECTS) {
                redirect(dispatcher, alias.getFirst(), alias.subList(1, alias.size()));
            }
            dispatcher.register(Commands.literal("대기실").executes(context -> {
                ServerPlayer player = context.getSource().getPlayerOrException();
                var match = PvpGame.match();
                return match != null && match.isMember(player) ? PvpGame.backToLobby(player) : PvpGame.join(player);
            }));
            dispatcher.register(Commands.literal("참가").executes(context -> {
                ServerPlayer player = context.getSource().getPlayerOrException();
                var lobby = PvpGame.lobby();
                return lobby != null && lobby.isMember(player) ? PvpGame.play(player) : PvpGame.join(player);
            }));
            dispatcher.register(Commands.literal("나가기")
                    .executes(context -> PvpGame.leave(context.getSource().getPlayerOrException())));
            dispatcher.register(Commands.literal("귀환")
                    .executes(context -> PvpGame.quit(context.getSource().getPlayerOrException())));
        });
    }

    /**
     * {@code /alias ...} parses like {@code /target ...}: the alias runs the target's own command when given no
     * arguments and hands the rest of the input to the target's children.
     */
    private static void redirect(CommandDispatcher<CommandSourceStack> dispatcher, String alias, List<String> path) {
        CommandNode<CommandSourceStack> target = dispatcher.findNode(path);
        if (target == null) {
            MinigameTemplate.LOGGER.error("Command alias /{} points at /{}, which does not exist", alias, String.join(" ", path));
            return;
        }
        var node = Commands.literal(alias).requires(target.getRequirement());
        if (target.getCommand() != null) {
            node.executes(target.getCommand());
        }
        dispatcher.register(node.redirect(target));
    }

    /** For tests: runs {@code command} (without the slash) as {@code player}. */
    public static void run(ServerPlayer player, String command) throws CommandSyntaxException {
        var server = player.level().getServer();
        server.getCommands().getDispatcher().execute(command, player.createCommandSourceStack());
    }
}
