package kim.biryeong.minigame.magic.spell;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import java.util.Arrays;
import java.util.Map;
import java.util.stream.Stream;
import com.mojang.brigadier.arguments.StringArgumentType;
import java.util.EnumMap;
import kim.biryeong.minigame.magic.book.SpellBook;
import kim.biryeong.minigame.magic.input.Aptitude;
import kim.biryeong.minigame.magic.status.Statuses;
import kim.biryeong.minigame.magic.input.Budget;
import kim.biryeong.minigame.magic.input.Loadout;
import net.minecraft.commands.arguments.EntityArgument;
import kim.biryeong.minigame.magic.input.SkillKey;
import kim.biryeong.minigame.magic.input.SkillInput;
import kim.biryeong.minigame.magic.input.Staff;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.network.chat.MutableComponent;
import kim.biryeong.minigame.magic.MagicalSchoolMagic;
import kim.biryeong.minigame.magic.fx.FxRuntime;
import kim.biryeong.minigame.magic.hud.SpellHud;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Prediction;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.monster.zombie.Husk;
import net.minecraft.world.phys.Vec3;
import org.zuttomae.sigil.api.skill.SkillResponse;

/**
 * Casting a spell, and the prototype's commands.
 *
 * <p>Keys are routed by {@link SkillInput}: with the staff in the main hand, left click, right click, Q
 * and F cast the spells of the player's {@link Loadout}. {@code /magic staff} hands out the staff,
 * {@code /magic loadout} shows or changes which spell sits on which key, and {@code /magic dummies}
 * puts something in front of you to shoot at.
 */
public final class SpellInput {
    /** Skills are granted under this source when they are first cast, and can be revoked by it. */
    public static final Identifier STAFF_SOURCE = MagicalSchoolMagic.id("staff");
    private static final String DUMMY_TAG = "magicalschool_dummy";

    private SpellInput() {
    }

    public static void register() {
        // Getting hit breaks a cast. The skill decides whether that is allowed.
        ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, baseDamage, damageTaken, blocked) -> {
            if (!blocked && damageTaken > 0 && SpellHooks.anyInterrupts(entity, source, damageTaken)) {
                entity.getSkillManager().interruptCasting();
            }
        });

        CommandRegistrationCallback.EVENT.register((dispatcher, registries, environment) -> dispatcher.register(
                Commands.literal("magic")
                        // Everyone: the spell book and the loadout. Operators: everything that changes the world or the rules.
                        .then(Commands.literal("book").executes(context -> {
                            SpellBook.show(context.getSource().getPlayerOrException(), false);
                            return 1;
                        }).then(Commands.literal("classic").executes(context -> {
                            SpellBook.show(context.getSource().getPlayerOrException(), true);
                            return 1;
                        })))
                        .then(Commands.literal("staff").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
                                .executes(SpellInput::giveStaff))
                        // Older name of the same command, kept for muscle memory.
                        .then(Commands.literal("wands").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
                                .executes(SpellInput::giveStaff))
                        .then(Commands.literal("aptitude").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
                                .executes(context -> showAptitude(context, context.getSource().getPlayerOrException()))
                                .then(Commands.argument("player", EntityArgument.player())
                                        .executes(context -> showAptitude(context, EntityArgument.getPlayer(context, "player")))
                                        .then(Commands.argument("school", StringArgumentType.word())
                                                .suggests((context, builder) -> SharedSuggestionProvider.suggest(
                                                        Stream.concat(Stream.of("all"), Arrays.stream(School.values()).map(school -> school.id)), builder))
                                                .then(Commands.argument("value", IntegerArgumentType.integer(School.MIN_APTITUDE, School.MAX_APTITUDE))
                                                        .executes(SpellInput::setAptitude)))))
                        .then(Commands.literal("loadout")
                                .executes(SpellInput::showLoadout)
                                .then(Commands.literal("reset").executes(SpellInput::resetLoadout))
                                .then(Commands.argument("key", StringArgumentType.word())
                                        .suggests((context, builder) -> SharedSuggestionProvider.suggest(
                                                Arrays.stream(SkillKey.values()).map(key -> key.id), builder))
                                        .then(Commands.argument("spell", StringArgumentType.word())
                                                .suggests((context, builder) -> SharedSuggestionProvider.suggest(
                                                        Stream.concat(Stream.of("none"), Spells.all().stream()
                                                                .map(spell -> spell.id().getPath())), builder))
                                                .executes(SpellInput::setLoadout))))
                        .then(Commands.literal("dummies").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
                                .executes(context -> spawnDummies(context, 5))
                                .then(Commands.argument("count", IntegerArgumentType.integer(1, 12))
                                        .executes(context -> spawnDummies(context, IntegerArgumentType.getInteger(context, "count")))))
                        .then(Commands.literal("clear").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
                                .executes(SpellInput::clear))));
    }

    /**
     * One press of a skill key that holds {@code spell}. While a cast is running, sneaking and pressing
     * any skill key backs out of it (until the cast commits); other presses are ignored.
     */
    public static void cast(ServerPlayer player, Spell spell) {
        var skills = player.getSkillManager();
        if (skills.isCasting()) {
            if (player.isShiftKeyDown() && !skills.cancelCasting()) {
                if (SpellHud.isShown(player)) {
                    SpellHud.cannotCancel(player);
                } else {
                    player.sendOverlayMessage(plain("이미 발동 직전이라 취소할 수 없습니다", 0xFF7070));
                }
            }
            return;
        }
        if (spell.spec().examAndPractice) {
            String reason = ExamSpells.castBlock(player, spell);
            if (reason != null) {
                player.sendOverlayMessage(plain(reason, 0xFF7070));
                return;
            }
        }
        player.getSkillContainer().addTransientSkill(spell.skill(), STAFF_SOURCE);
        int cooldown = player.getSkillCooldownManager().getCooldown(spell.skill());
        if (cooldown > 0) {
            if (SpellHud.isShown(player)) {
                SpellHud.denied(player, spell);
            } else {
                player.sendOverlayMessage(spell.title().append(plain(String.format("  재사용까지 %.1f초", cooldown / 20f), 0xAAAAAA)));
            }
            return;
        }
        if (skills.castSkill(spell.skill()) instanceof SkillResponse.Failure) {
            // sigil's own reasons are translation keys the vanilla client cannot resolve.
            var status = Statuses.peek(player);
            String reason = status == null || !status.blocksCasting() ? "지금은 시전할 수 없습니다"
                    : status.silenced() ? "침묵: 시전할 수 없습니다" : status.frozen() ? "빙결: 시전할 수 없습니다" : "속박: 시전할 수 없습니다";
            player.sendOverlayMessage(plain(reason, 0xFF7070));
        }
    }

    private static int giveStaff(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        ServerPlayer player = context.getSource().getPlayerOrException();
        player.getInventory().placeItemBackInInventory(Staff.create(), Prediction.SERVER_ONLY);
        context.getSource().sendSuccess(() -> Component.literal("마법학교 지팡이를 지급했습니다. 손에 들고 좌클릭·우클릭·Q·F로 시전합니다."), false);
        return 1;
    }

    private static int showLoadout(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        ServerPlayer player = context.getSource().getPlayerOrException();
        Map<SkillKey, Spell> loadout = Loadout.all(player);
        MutableComponent text = Component.literal("스킬 배치").withStyle(style -> style.withBold(true));
        for (SkillKey key : SkillKey.values()) {
            Spell spell = loadout.get(key);
            text.append(Component.literal("\n " + key.label + "  ").withColor(0xF4D58D).withStyle(style -> style.withBold(false)))
                    .append(spell == null ? plain("(비어 있음)", 0x777777) : spell.title());
        }
        text.append(plain("\n 분파 적성 사용량", 0xBBBBBB));
        for (School school : School.values()) {
            text.append(plain("\n  " + school.title + " ", school.color))
                    .append(plain(Loadout.used(loadout, school) + "/" + Aptitude.get(player, school), 0xDDDDDD));
        }
        text.append(plain("\n /마법책  또는  /로드아웃 <primary|secondary|q|f> <스킬|none>", 0x666666));
        context.getSource().sendSuccess(() -> text, false);
        return loadout.size();
    }

    private static int setLoadout(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        ServerPlayer player = context.getSource().getPlayerOrException();
        SkillKey key = SkillKey.byId(StringArgumentType.getString(context, "key"));
        if (key == null) {
            context.getSource().sendFailure(Component.literal("키는 primary, secondary, q, f 중 하나입니다."));
            return 0;
        }
        String id = StringArgumentType.getString(context, "spell");
        Spell spell = id.equals("none") ? null : Spells.byId(id);
        if (spell == null && !id.equals("none")) {
            context.getSource().sendFailure(Component.literal("모르는 스킬입니다: " + id));
            return 0;
        }
        if (player.getSkillManager().isCasting()) {
            context.getSource().sendFailure(Component.literal("시전 중에는 배치를 바꿀 수 없습니다."));
            return 0;
        }
        String locked = Loadout.lockReason(player);
        if (locked != null) {
            context.getSource().sendFailure(Component.literal(locked));
            return 0;
        }
        var result = Loadout.set(player, key, spell);
        if (result instanceof Loadout.Result.OverBudget(Budget.Over over)) {
            context.getSource().sendFailure(Component.literal(overBudget(over)));
            return 0;
        }
        if (result instanceof Loadout.Result.Unavailable(String reason)) {
            context.getSource().sendFailure(Component.literal(reason));
            return 0;
        }
        return showLoadout(context);
    }

    /** "화염 적성 초과: 사용 60/50" */
    public static String overBudget(Budget.Over over) {
        return over.school().title + " 적성 초과: 사용 " + over.used() + "/" + over.cap();
    }

    private static int showAptitude(CommandContext<CommandSourceStack> context, ServerPlayer player) {
        Map<SkillKey, Spell> loadout = Loadout.all(player);
        MutableComponent text = Component.literal(player.getScoreboardName() + "의 적성").withStyle(style -> style.withBold(true));
        for (School school : School.values()) {
            text.append(plain("\n " + school.title + "  ", school.color))
                    .append(plain(Aptitude.get(player, school) + "", 0xFFFFFF))
                    .append(plain("  (사용 " + Loadout.used(loadout, school) + ")  " + school.role, 0x888888));
        }
        context.getSource().sendSuccess(() -> text, false);
        return 1;
    }

    private static int setAptitude(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        ServerPlayer player = EntityArgument.getPlayer(context, "player");
        String id = StringArgumentType.getString(context, "school");
        int value = IntegerArgumentType.getInteger(context, "value");
        if (id.equals("all")) {
            Map<School, Integer> values = new EnumMap<>(School.class);
            for (School school : School.values()) {
                values.put(school, value);
            }
            Aptitude.setAll(player, values);
        } else {
            School school = School.byId(id);
            if (school == null) {
                context.getSource().sendFailure(Component.literal("분파는 all, fire, frost, earth, storm, void, light 중 하나입니다."));
                return 0;
            }
            Aptitude.set(player, school, value);
        }
        SpellBook.refresh(player);
        return showAptitude(context, player);
    }

    private static int resetLoadout(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        ServerPlayer player = context.getSource().getPlayerOrException();
        String locked = Loadout.lockReason(player);
        if (locked != null) {
            context.getSource().sendFailure(Component.literal(locked));
            return 0;
        }
        Loadout.reset(player);
        return showLoadout(context);
    }

    /** Husks that stand still but still have physics, in an arc in front of the player. */
    private static int spawnDummies(CommandContext<CommandSourceStack> context, int count) throws CommandSyntaxException {
        ServerPlayer player = context.getSource().getPlayerOrException();
        ServerLevel level = context.getSource().getLevel();
        Vec3 forward = Vec3.directionFromRotation(0, player.getYRot());
        Vec3 side = new Vec3(-forward.z, 0, forward.x);
        for (int i = 0; i < count; i++) {
            double across = (i - (count - 1) / 2.0) * 2.2;
            Vec3 at = player.position().add(forward.scale(10 + Math.abs(across) * 0.3)).add(side.scale(across));
            Husk husk = EntityTypes.HUSK.create(level, EntitySpawnReason.COMMAND);
            if (husk == null) {
                continue;
            }
            husk.snapTo(at.x, at.y, at.z, player.getYRot() + 180, 0);
            husk.removeFreeWill();
            husk.setPersistenceRequired();
            husk.setSilent(true);
            husk.addTag(DUMMY_TAG);
            level.addFreshEntity(husk);
        }
        context.getSource().sendSuccess(() -> Component.literal("허수아비 " + count + "마리를 세웠습니다."), false);
        return count;
    }

    private static int clear(CommandContext<CommandSourceStack> context) {
        int removed = 0;
        for (ServerLevel level : context.getSource().getServer().getAllLevels()) {
            for (var entity : level.getAllEntities()) {
                if (entity.entityTags().contains(DUMMY_TAG)) {
                    entity.discard();
                    removed++;
                }
            }
        }
        FxRuntime.clear();
        int count = removed;
        context.getSource().sendSuccess(() -> Component.literal("허수아비 " + count + "마리와 남은 효과를 지웠습니다."), false);
        return removed;
    }

    private static MutableComponent plain(String text, int rgb) {
        return Component.literal(text).setStyle(Style.EMPTY.withColor(rgb).withItalic(false).withBold(false));
    }
}
