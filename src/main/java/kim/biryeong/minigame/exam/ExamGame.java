package kim.biryeong.minigame.exam;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.serialization.Codec;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.random.RandomGenerator;
import kim.biryeong.minigame.MinigameTemplate;
import kim.biryeong.minigame.instance.InstanceManager;
import kim.biryeong.minigame.instance.ReturnPoint;
import kim.biryeong.minigame.magic.MagicalSchoolMagic;
import kim.biryeong.minigame.magic.input.Aptitude;
import kim.biryeong.minigame.magic.input.Loadout;
import kim.biryeong.minigame.magic.spell.School;
import kim.biryeong.minigame.magic.spell.Targeting;
import kim.biryeong.minigame.magic.ui.HudScreens;
import kim.biryeong.minigame.pvp.PvpGame;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

/**
 * The magic school and its entrance exam: the coordinator. Owns the hub (one level, open from the first login to
 * server stop), the exam session, the exam runs (one at a time, plus one closing), the players' return records and
 * their choices waiting to be made ({@link Offer}). Routes damage and death events to the hub or the run of the
 * entity. Players arrive in the hub when they log in.
 *
 * <p>An operator opens the exam ({@code /시험 시작}): everyone in the school watches the opening ceremony, which ends
 * with them in front of the student council president. From then on they are free; walking into the exam gate marks
 * a player ready. When everyone in the school is ready the exam leaves after {@link ExamRules#READY_ALL_TICKS}
 * (unless {@code -Dmagicalschool.exam.autoStart=false}); the operator can send the ready players
 * ({@code /시험 출발}) or everyone ({@code /시험 출발 전원}) at any time. While a run accepts players, the gate puts
 * a latecomer straight into it.
 *
 * <pre>
 * /학교, /exam hub         go to the hub
 * /시험                    status; /시험 참가 ready (or join the running exam), /시험 취소 not ready
 * /시험 나가기             from the exam back to the hub; /시험 귀환 straight home
 * /시험 고르기 &lt;n&gt;        take card n of the waiting choice (without the resource pack); /시험 보상 shows it again
 * /시험 전공 &lt;분파&gt; [부]   set major and minor
 * /시험 시작               (op) open the exam: the opening ceremony, then the gate takes ready players
 * /시험 출발 [전원]        (op) leave now with the ready players [with everyone in the school]
 * /시험 닫기               (op) close the exam without leaving
 * </pre>
 */
public final class ExamGame {
    public static final String GAME = "exam";
    private static final InstanceManager HUB_MANAGER = new InstanceManager(MagicalSchoolMagic.NAMESPACE, "school", 1);
    private static final InstanceManager RUN_MANAGER = new InstanceManager(MagicalSchoolMagic.NAMESPACE, GAME, 2);
    private static final ReturnPoint RETURNS = ReturnPoint.of(MagicalSchoolMagic.id("school_return"),
            key -> HUB_MANAGER.isGameLevel(key) || RUN_MANAGER.isGameLevel(key));

    private static final class Stored {
        static final AttachmentType<String> MAJOR = AttachmentRegistry.create(MagicalSchoolMagic.id("exam_major"),
                builder -> builder.persistent(Codec.STRING).copyOnDeath());
        static final AttachmentType<String> MINOR = AttachmentRegistry.create(MagicalSchoolMagic.id("exam_minor"),
                builder -> builder.persistent(Codec.STRING).copyOnDeath());
        static final AttachmentType<Integer> CREDITS = AttachmentRegistry.create(MagicalSchoolMagic.id("exam_credits"),
                builder -> builder.persistent(Codec.INT).copyOnDeath());
    }

    private static @Nullable SchoolHub hub;
    private static @Nullable ExamRun run;
    private static final List<ExamRun> CLOSING = new ArrayList<>();
    private static final Set<ServerPlayer> READY = new LinkedHashSet<>();
    /** The exam is open: the ceremony has played and the gate takes ready players. */
    private static boolean open;
    private static int allReadyAt = -1;
    private static boolean autoStart = !"false".equalsIgnoreCase(System.getProperty("magicalschool.exam.autoStart"));
    private static final Map<UUID, Offer> OFFERS = new HashMap<>();
    /** Operators testing the exam who cannot be hurt in it ({@code /exam god}). */
    private static final Set<UUID> GODS = new java.util.HashSet<>();
    private static final Deque<ServerPlayer> ARRIVALS = new ArrayDeque<>();
    private record HubArrival(int deadline, boolean welcome) {}
    private static final Map<ServerPlayer, HubArrival> TO_HUB = new LinkedHashMap<>();
    private static final int HUB_WAIT_TICKS = 20 * 30;
    private static boolean stopping;
    private static boolean autoHub = System.getProperty("fabric-api.gametest") == null
            && !"false".equalsIgnoreCase(System.getProperty("magicalschool.autoLobby"));
    private static RandomGenerator random = RandomGenerator.of("L64X128MixRandom");

    private ExamGame() {
    }

    // ---- queries --------------------------------------------------------------------------------------------------

    public static ReturnPoint returns() {
        return RETURNS;
    }

    public static @Nullable SchoolHub hub() {
        return hub;
    }

    public static @Nullable ExamRun run() {
        return run;
    }

    public static InstanceManager runManager() {
        return RUN_MANAGER;
    }

    public static InstanceManager hubManager() {
        return HUB_MANAGER;
    }

    static boolean godMode(ServerPlayer player) {
        return GODS.contains(player.getUUID());
    }

    /** True when the operator has opened the exam and the gate takes ready players. */
    public static boolean isOpen() {
        return open;
    }

    public static boolean isReady(ServerPlayer player) {
        return READY.contains(player);
    }

    public static int readyCount() {
        return READY.size();
    }

    public static void setAutoHub(boolean enabled) {
        autoHub = enabled;
        if (!enabled) {
            TO_HUB.clear();
        }
    }

    /** Whether the exam leaves by itself once everyone in the school is ready (tests turn it off). */
    public static void setAutoStart(boolean enabled) {
        autoStart = enabled;
        allReadyAt = -1;
    }

    /** Seeds the run randomness (tests). */
    public static void seed(long seed) {
        random = new java.util.Random(seed);
    }

    /** The run whose level the entity is in, while it runs. */
    public static @Nullable ExamRun runOf(Entity entity) {
        ExamRun current = run;
        return current != null && !current.closed() && current.phase() != ExamRun.Phase.PREPARING && entity.level() == current.level()
                ? current : null;
    }

    public static @Nullable RunPlayer member(ServerPlayer player) {
        ExamRun current = run;
        return current != null ? current.member(player) : null;
    }

    private static @Nullable SchoolHub hubOf(Entity entity) {
        SchoolHub current = hub;
        return current != null && current.ready() && entity.level() == current.level() ? current : null;
    }

    public static boolean inSchoolPractice(ServerPlayer player) {
        SchoolHub current = hubOf(player);
        return current != null && current.isMember(player);
    }

    public static boolean isPracticeDummy(Entity target) {
        SchoolHub current = hubOf(target);
        return current != null && current.allowDamage(target);
    }

    /** True if the player is in a PvP level or the exam (so leaving the hub is not "going home"). */
    static boolean elsewhereInGame(ServerPlayer player) {
        var key = player.level().dimension();
        return RUN_MANAGER.isGameLevel(key) || PvpGame.manager().isGameLevel(key) || PvpGame.lobbyManager().isGameLevel(key);
    }

    // ---- preferences -------------------------------------------------------------------------------------------

    public static boolean hasMajor(ServerPlayer player) {
        return School.byId(String.valueOf(player.getAttached(Stored.MAJOR))) != null;
    }

    public static School major(ServerPlayer player) {
        School stored = School.byId(String.valueOf(player.getAttached(Stored.MAJOR)));
        if (stored != null) {
            return stored;
        }
        School best = School.FIRE;
        for (School school : School.values()) {
            if (Aptitude.stored(player, school) > Aptitude.stored(player, best)) {
                best = school;
            }
        }
        return best;
    }

    public static School minor(ServerPlayer player, School major) {
        School stored = School.byId(String.valueOf(player.getAttached(Stored.MINOR)));
        if (stored != null && stored != major) {
            return stored;
        }
        return major == School.FROST ? School.LIGHT : School.FROST;
    }

    public static void setMajor(ServerPlayer player, School major, @Nullable School minor) {
        player.setAttached(Stored.MAJOR, major.id);
        if (minor != null && minor != major) {
            player.setAttached(Stored.MINOR, minor.id);
        } else if (minor(player, major) == major) {
            player.removeAttached(Stored.MINOR);
        }
    }

    public static int credits(ServerPlayer player) {
        Integer value = player.getAttached(Stored.CREDITS);
        return value == null ? 0 : value;
    }

    static void addCredits(ServerPlayer player, int amount) {
        player.setAttached(Stored.CREDITS, credits(player) + Math.max(0, amount));
    }

    /** Opens the major cards, then the minor cards. */
    static void chooseMajor(ServerPlayer player) {
        if (run != null && run.isPending(player)) {
            player.sendOverlayMessage(Component.literal("시험 합류 준비가 끝나면 전공을 정할 수 있어요.").withColor(0xFFB86B));
            return;
        }
        List<Offer.Card> cards = new ArrayList<>();
        School[] schools = School.values();
        for (School school : schools) {
            cards.add(new Offer.Card(school.title, "전공", school.role, school == major(player) ? "지금 전공" : "적성 40으로 시작",
                    school.color, "book_sigil_" + school.id, school.color));
        }
        int now = player.level().getServer().getTickCount();
        offer(player, new Offer(Offer.Kind.MAJOR, cards, now + 20 * 60, true, index -> {
            if (index < 0) {
                return;
            }
            School major = schools[index];
            List<School> minors = new ArrayList<>();
            List<Offer.Card> next = new ArrayList<>();
            for (School school : schools) {
                if (school != major) {
                    minors.add(school);
                    next.add(new Offer.Card(school.title, "부전공", school.role, "적성 20으로 시작", school.color,
                            "book_sigil_" + school.id, school.color));
                }
            }
            offer(player, new Offer(Offer.Kind.MINOR, next,
                    player.level().getServer().getTickCount() + 20 * 60, true, pick -> {
                setMajor(player, major, pick >= 0 ? minors.get(pick) : null);
                School minor = minor(player, major);
                player.sendSystemMessage(Component.literal("전공 " + major.title + " · 부전공 " + minor.title + "(으)로 정했습니다.")
                        .withColor(major.color));
            }));
        }));
    }

    // ---- offers ------------------------------------------------------------------------------------------------

    public static @Nullable Offer offer(ServerPlayer player) {
        Offer offer = OFFERS.get(player.getUUID());
        return offer != null && offer.open() ? offer : null;
    }

    /** Puts a choice in front of the player: the card screen with the pack, chat lines without. */
    static void offer(ServerPlayer player, Offer offer) {
        Offer old = OFFERS.put(player.getUUID(), offer);
        if (old != null && old != offer) {
            old.choose(-1);
        }
        if (offer.cards.isEmpty()) {
            offer.choose(-1);
            return;
        }
        if (!showOffer(player, offer)) {
            String heading = offer.progress == null ? offer.kind.title : offer.progress.label() + " · " + offer.kind.title;
            MutableComponent text = Component.literal("[" + heading + "] ").withColor(0xF4D58D);
            for (int i = 0; i < offer.cards.size(); i++) {
                Offer.Card card = offer.cards.get(i);
                int n = i + 1;
                text.append(Component.literal("\n " + n + ". " + card.title() + " (" + card.tag() + ") ").withColor(card.color())
                        .withStyle(s -> s.withClickEvent(new ClickEvent.RunCommand("/시험 고르기 " + n))));
                text.append(Component.literal(card.description()).withColor(0xA7AFB8));
                if (offer.kind == Offer.Kind.BOON) {
                    text.append(Component.literal(" · " + card.extra()).withColor(0xA7AFB8));
                }
            }
            text.append(Component.literal("\n /시험 고르기 <번호>" + (offer.skippable ? " · /시험 고르기 0 = 건너뛰기" : "")).withColor(0x6E7782));
            player.sendSystemMessage(text);
        }
    }

    private static boolean showOffer(ServerPlayer player, Offer offer) {
        if (HudScreens.style() == null
                || !eu.pb4.polymer.resourcepack.api.PolymerResourcePackUtils.hasMainPack(player.connection)) {
            return false;
        }
        return CardScreen.show(player, offer);
    }

    static void clearOffer(ServerPlayer player) {
        Offer offer = OFFERS.remove(player.getUUID());
        if (offer != null) {
            offer.choose(-1);
        }
    }

    /** {@code /시험 고르기 n}: card n (1-based), 0 skips. */
    public static int pick(ServerPlayer player, int number) {
        Offer offer = offer(player);
        if (offer == null) {
            player.sendSystemMessage(Component.literal("고를 것이 없습니다.").withColor(0xA7AFB8));
            return 0;
        }
        if (number == 0 && !offer.skippable || number > offer.cards.size()) {
            player.sendSystemMessage(Component.literal("1~" + offer.cards.size() + " 중에서 고르세요.").withColor(0xFF7A6E));
            return 0;
        }
        if (HudScreens.current(player) instanceof CardScreen cards && cards.presents(offer)) {
            HudScreens.close(player);
        }
        offer.choose(number - 1);
        return 1;
    }

    private static void tickOffers(MinecraftServer server) {
        int now = server.getTickCount();
        OFFERS.entrySet().removeIf(entry -> {
            Offer offer = entry.getValue();
            if (!offer.open()) {
                return true;
            }
            if (now >= offer.deadline) {
                offer.choose(-1);
                return true;
            }
            return false;
        });
    }

    // ---- registration ------------------------------------------------------------------------------------------

    public static void register() {
        ExamEntities.register();
        AndlistFight.register();
        java.util.Objects.requireNonNull(Stored.MAJOR);
        java.util.Objects.requireNonNull(Stored.MINOR);
        java.util.Objects.requireNonNull(Stored.CREDITS);
        ExamHooks.register();
        ExamScenes.register();
        Aptitude.addOverride(player -> {
            RunPlayer member = member(player);
            return member != null ? member.aptitude() : null;
        });
        Loadout.addAccess((player, spell) -> {
            RunPlayer member = member(player);
            return member == null || member.owned().contains(spell) ? null : "이번 시험에서 아직 얻지 못한 주문입니다";
        });
        Loadout.addLock(player -> {
            RunPlayer member = member(player);
            return member != null && !member.alive() ? "쓰러진 동안에는 배치를 바꿀 수 없습니다" : null;
        });
        ServerLifecycleEvents.SERVER_STARTED.register(server -> {
            stopping = false;
            ExamMaps.load(server);
        });
        ServerLifecycleEvents.SERVER_STOPPING.register(ExamGame::stopping);
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
            HUB_MANAGER.forget();
            RUN_MANAGER.forget();
            hub = null;
            run = null;
            CLOSING.clear();
            READY.clear();
            open = false;
            allReadyAt = -1;
            OFFERS.clear();
            ARRIVALS.clear();
            TO_HUB.clear();
            ExamMaps.unload();
        });
        ServerTickEvents.END_SERVER_TICK.register(ExamGame::tick);
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> ARRIVALS.add(handler.getPlayer()));
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
            ServerPlayer player = handler.getPlayer();
            READY.remove(player);
            if (run != null) {
                run.leave(player);
            }
            clearOffer(player);
            TO_HUB.remove(player);
        });

        ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> {
            SchoolHub here = hubOf(entity);
            if (here != null) {
                return here.allowDamage(entity);
            }
            ExamRun current = runOf(entity);
            return current == null || current.allowDamage(entity, source);
        });
        ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, base, taken, blocked) -> {
            SchoolHub here = hubOf(entity);
            if (here != null) {
                here.damaged(entity, source, taken);
            }
        });
        ServerLivingEntityEvents.ALLOW_DEATH.register((entity, source, amount) -> {
            SchoolHub here = hubOf(entity);
            if (here != null) {
                return here.allowDeath(entity);
            }
            ExamRun current = runOf(entity);
            if (current != null && current.isEnemy(entity) && !Targeting.isSecondaryDamage(entity)) {
                current.boons().markedDeath(entity);
            }
            return current == null || current.allowDeath(entity);
        });
        ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
            ExamRun current = runOf(entity);
            if (current != null && current.isEnemy(entity) && !Targeting.isSecondaryDamage(entity)) {
                embers(current, entity);
            }
        });
        PlayerBlockBreakEvents.BEFORE.register((level, player, pos, state, entity) -> !inOurLevel(player));
        UseBlockCallback.EVENT.register((player, level, hand, hit) -> inOurLevel(player) ? InteractionResult.FAIL : InteractionResult.PASS);
        UseEntityCallback.EVENT.register((player, level, hand, entity, hit) -> {
            SchoolHub here = hubOf(player);
            if (here != null && here.npc().is(entity) && player instanceof ServerPlayer serverPlayer && !HudScreens.active(serverPlayer)) {
                here.npc().talk(serverPlayer);
                return InteractionResult.SUCCESS;
            }
            return InteractionResult.PASS;
        });
        CommandRegistrationCallback.EVENT.register((dispatcher, registries, environment) -> {
            dispatcher.register(Commands.literal("exam").executes(ExamGame::status)
                    .then(Commands.literal("hub").executes(c -> toHubCommand(c.getSource().getPlayerOrException())))
                    .then(Commands.literal("join").executes(c -> enterGate(c.getSource().getPlayerOrException())))
                    .then(Commands.literal("cancel").executes(c -> cancel(c.getSource().getPlayerOrException())))
                    .then(Commands.literal("leave").executes(c -> leave(c.getSource().getPlayerOrException())))
                    .then(Commands.literal("quit").executes(c -> quit(c.getSource().getPlayerOrException())))
                    .then(Commands.literal("pick").then(Commands.argument("number", IntegerArgumentType.integer(0, 9))
                            .executes(c -> pick(c.getSource().getPlayerOrException(), IntegerArgumentType.getInteger(c, "number")))))
                    .then(Commands.literal("reward").executes(c -> reopen(c.getSource().getPlayerOrException())))
                    .then(Commands.literal("major").then(Commands.argument("major", StringArgumentType.word()).suggests(ExamGame::schools)
                            .executes(c -> major(c, false))
                            .then(Commands.argument("minor", StringArgumentType.word()).suggests(ExamGame::schools).executes(c -> major(c, true)))))
                    .then(Commands.literal("start").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS)).executes(c -> openCommand(c.getSource())))
                    .then(Commands.literal("open").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS)).executes(c -> openCommand(c.getSource())))
                    .then(Commands.literal("go").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS)).executes(c -> departCommand(c.getSource(), false))
                            .then(Commands.literal("all").executes(c -> departCommand(c.getSource(), true))))
                    .then(Commands.literal("close").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS)).executes(c -> closeCommand(c.getSource())))
                    .then(Commands.literal("ward").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
                            .then(Commands.argument("value", IntegerArgumentType.integer(0, 99)).executes(c -> {
                                ExamRun current = run;
                                if (current == null) {
                                    return 0;
                                }
                                current.setWard(IntegerArgumentType.getInteger(c, "value"));
                                return 1;
                            })))
                    .then(Commands.literal("god").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS)).executes(c -> {
                        ServerPlayer player = c.getSource().getPlayerOrException();
                        boolean on = GODS.add(player.getUUID()) || !GODS.remove(player.getUUID());
                        c.getSource().sendSuccess(() -> Component.literal("시험 QA 무적: " + (on ? "켬" : "끔")), false);
                        return 1;
                    }))
                    .then(Commands.literal("skip").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS)).executes(c -> {
                        ExamRun current = run;
                        return current != null && current.skip() ? 1 : 0;
                    })));
            dispatcher.register(Commands.literal("시험").executes(ExamGame::status)
                    .then(Commands.literal("참가").executes(c -> enterGate(c.getSource().getPlayerOrException())))
                    .then(Commands.literal("취소").executes(c -> cancel(c.getSource().getPlayerOrException())))
                    .then(Commands.literal("나가기").executes(c -> leave(c.getSource().getPlayerOrException())))
                    .then(Commands.literal("귀환").executes(c -> quit(c.getSource().getPlayerOrException())))
                    .then(Commands.literal("고르기").then(Commands.argument("number", IntegerArgumentType.integer(0, 9))
                            .executes(c -> pick(c.getSource().getPlayerOrException(), IntegerArgumentType.getInteger(c, "number")))))
                    .then(Commands.literal("보상").executes(c -> reopen(c.getSource().getPlayerOrException())))
                    .then(Commands.literal("전공").then(Commands.argument("major", StringArgumentType.word()).suggests(ExamGame::schools)
                            .executes(c -> major(c, false))
                            .then(Commands.argument("minor", StringArgumentType.word()).suggests(ExamGame::schools).executes(c -> major(c, true)))))
                    .then(Commands.literal("시작").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS)).executes(c -> openCommand(c.getSource())))
                    .then(Commands.literal("출발").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS)).executes(c -> departCommand(c.getSource(), false))
                            .then(Commands.literal("전원").executes(c -> departCommand(c.getSource(), true))))
                    .then(Commands.literal("닫기").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS)).executes(c -> closeCommand(c.getSource()))));
            dispatcher.register(Commands.literal("학교").executes(c -> toHubCommand(c.getSource().getPlayerOrException())));
        });
    }

    private static java.util.concurrent.CompletableFuture<com.mojang.brigadier.suggestion.Suggestions> schools(
            CommandContext<CommandSourceStack> context, com.mojang.brigadier.suggestion.SuggestionsBuilder builder) {
        List<String> ids = new ArrayList<>();
        for (School school : School.values()) {
            ids.add(school.id);
            ids.add(school.title);
        }
        return SharedSuggestionProvider.suggest(ids, builder);
    }

    private static @Nullable School school(String text) {
        for (School school : School.values()) {
            if (school.id.equalsIgnoreCase(text) || school.title.equals(text)) {
                return school;
            }
        }
        return null;
    }

    private static int major(CommandContext<CommandSourceStack> context, boolean withMinor) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayer player = context.getSource().getPlayerOrException();
        School major = school(StringArgumentType.getString(context, "major"));
        School minor = withMinor ? school(StringArgumentType.getString(context, "minor")) : null;
        if (major == null || withMinor && (minor == null || minor == major)) {
            context.getSource().sendFailure(Component.literal("분파: fire frost earth storm void light (화염 얼음 땅 번개 공허 빛), 부전공은 전공과 달라야 합니다"));
            return 0;
        }
        setMajor(player, major, minor);
        player.sendSystemMessage(Component.literal("전공 " + major.title + " · 부전공 " + minor(player, major).title).withColor(major.color));
        return 1;
    }

    private static boolean inOurLevel(Player player) {
        return HUB_MANAGER.isGameLevel(player.level().dimension()) || RUN_MANAGER.isGameLevel(player.level().dimension());
    }

    private static void embers(ExamRun current, LivingEntity entity) {
        LivingEntity by = kim.biryeong.minigame.magic.status.Statuses.applier(entity,
                kim.biryeong.minigame.magic.status.Statuses.Applied.IGNITE);
        if (!(by instanceof ServerPlayer player)) {
            return;
        }
        RunPlayer member = current.member(player);
        if (member == null || member.level(Boon.EMBERS) <= 0) {
            return;
        }
        current.postEffects().triggered(player, Boon.EMBERS);
        float damage = 4 + 2 * (member.level(Boon.EMBERS) - 1);
        var at = entity.position();
        kim.biryeong.minigame.magic.spell.Burst.spawn(current.level(), at.add(0, 0.5, 0), kim.biryeong.minigame.magic.fx.SpellElement.FIRE,
                2.5f, kim.biryeong.minigame.magic.fx.Frame.facing(new net.minecraft.world.phys.Vec3(0, 1, 0)));
        for (LivingEntity near : current.enemiesNear(at, 2.5)) {
            kim.biryeong.minigame.magic.spell.Targeting.damage(current.level(), player, near, damage, true, null);
        }
    }

    // ---- moving players ----------------------------------------------------------------------------------------

    /** Sends the player to the hub (opening it if needed). */
    public static int toHubCommand(ServerPlayer player) {
        RunPlayer member = member(player);
        if (member != null) {
            return leave(player);
        }
        if (hub != null && hub.isMember(player)) {
            player.sendSystemMessage(Component.literal("이미 마법학교에 있습니다.").withColor(0xA7AFB8));
            return 0;
        }
        return toHub(player, true) ? 1 : 0;
    }

    static boolean toHub(ServerPlayer player, boolean welcome) {
        if (stopping || player.hasDisconnected()) {
            return false;
        }
        if (welcome && hub == null) {
            String refused = ExamMaps.hubNotReady();
            if (refused != null) {
                player.sendSystemMessage(Component.literal(refused).withColor(0xFF7A6E));
                return false;
            }
        }
        SchoolHub target = openHub(player.level().getServer());
        if (target == null) {
            return false;
        }
        if (!target.ready()) {
            if (!welcome) {
                return false;
            }
            target.queue(player);
            return true;
        }
        return target.enter(player, welcome);
    }

    private static @Nullable SchoolHub openHub(MinecraftServer server) {
        if (hub == null) {
            HubMap map = ExamMaps.hub();
            if (map == null) {
                return null;
            }
            hub = SchoolHub.open(server, HUB_MANAGER, map).orElse(null);
        }
        return hub != null && !hub.closed() ? hub : null;
    }

    /** Walking into the gate or {@code /시험 참가}: into the running exam, else ready (once the exam is open). */
    public static int enterGate(ServerPlayer player) {
        if (member(player) != null || run != null && run.isPending(player)) {
            player.sendSystemMessage(Component.literal("이미 시험 중입니다.").withColor(0xA7AFB8));
            return 0;
        }
        String refused = ExamMaps.runNotReady();
        if (refused != null) {
            player.sendSystemMessage(Component.literal(refused).withColor(0xFF7A6E));
            return 0;
        }
        if (hub == null || !hub.isMember(player)) {
            if (!toHub(player, true)) {
                return 0;
            }
        }
        ExamRun current = run;
        if (current != null && current.accepting()) {
            move(player, current);
            return 1;
        }
        if (!open) {
            player.sendSystemMessage(Component.literal(current != null
                    ? "이번 시험은 이미 마감됐습니다."
                    : "아직 시험이 열리지 않았습니다.").withColor(0xA7AFB8));
            return 0;
        }
        if (READY.add(player)) {
            ExamRun.sound(player, net.minecraft.sounds.SoundEvents.BEACON_ACTIVATE, 0.6f, 1.4f);
        }
        return 1;
    }

    public static int cancel(ServerPlayer player) {
        if (READY.remove(player) || run != null && run.cancelJoin(player)) {
            player.sendSystemMessage(Component.literal("준비를 취소했습니다.").withColor(0xA7AFB8));
            return 1;
        }
        player.sendSystemMessage(Component.literal("준비 상태가 아닙니다.").withColor(0xA7AFB8));
        return 0;
    }

    private static void move(ServerPlayer player, ExamRun target) {
        READY.remove(player);
        TO_HUB.remove(player);
        RETURNS.save(player);
        target.queue(player);
    }

    /** From the exam back to the hub. */
    public static int leave(ServerPlayer player) {
        ExamRun current = run;
        if (current != null && current.cancelJoin(player)) {
            return 1;
        }
        if (current != null && current.member(player) != null) {
            current.leave(player);
            if (left(player)) {
                player.sendSystemMessage(Component.literal("시험장에서 나와 마법학교로 돌아왔습니다.").withColor(0xA7AFB8));
            }
            return 1;
        }
        player.sendSystemMessage(Component.literal("시험 중이 아닙니다. 원래 위치로는 /시험 귀환").withColor(0xA7AFB8));
        return 0;
    }

    /** Straight home from the hub or the exam. */
    public static int quit(ServerPlayer player) {
        ExamRun current = run;
        if (current != null) {
            current.leave(player);
        }
        READY.remove(player);
        TO_HUB.remove(player);
        clearOffer(player);
        if (hub != null) {
            hub.forget(player);
        }
        if (RETURNS.has(player) && RETURNS.restore(player)) {
            player.sendSystemMessage(Component.literal("원래 위치로 돌아왔습니다.").withColor(0xA7AFB8));
            return 1;
        }
        player.sendSystemMessage(Component.literal("돌아갈 기록이 없습니다.").withColor(0xA7AFB8));
        return 0;
    }

    /** Returns a player to the school when their run lets them go. */
    static boolean left(ServerPlayer player) {
        clearOffer(player);
        if (player.hasDisconnected()) {
            return false;
        }
        if (stopping) {
            RETURNS.restore(player);
            return false;
        }
        if (!toHub(player, false)) {
            TO_HUB.put(player, new HubArrival(0, false));
            return false;
        }
        TO_HUB.remove(player);
        return true;
    }

    static void sendHome(ServerPlayer player) {
        player.setCamera(player);
        if (RETURNS.has(player)) {
            RETURNS.restore(player);
            return;
        }
        var overworld = player.level().getServer().overworld();
        var spawn = overworld.getRespawnData().pos();
        player.teleportTo(overworld, spawn.getX() + 0.5, spawn.getY(), spawn.getZ() + 0.5, Set.of(), 0, 0, true);
        var mode = player.gameMode.getGameModeForPlayer();
        if (mode == net.minecraft.world.level.GameType.SPECTATOR || mode == net.minecraft.world.level.GameType.ADVENTURE) {
            player.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
        }
    }

    private static int reopen(ServerPlayer player) {
        Offer offer = offer(player);
        if (offer == null) {
            player.sendSystemMessage(Component.literal("고를 것이 없습니다.").withColor(0xA7AFB8));
            return 0;
        }
        offer(player, offer);
        return 1;
    }

    // ---- the session -----------------------------------------------------------------------------------------------

    /**
     * Opens the exam: everyone in the school watches the opening ceremony (and ends up in front of the president),
     * then the gate takes ready players. Fails while a run is going or the school is not open.
     */
    public static boolean open(MinecraftServer server) {
        if (open || run != null && !run.closed() || stopping) {
            return false;
        }
        SchoolHub here = openHub(server);
        if (here == null || !here.ready()) {
            return false;
        }
        open = true;
        READY.clear();
        allReadyAt = -1;
        here.ceremony();
        MinigameTemplate.LOGGER.info("Entrance exam opened for {} players", here.memberCount());
        return true;
    }

    /** Closes the open exam without leaving; nobody stays ready. */
    public static boolean close() {
        if (!open) {
            return false;
        }
        open = false;
        allReadyAt = -1;
        for (ServerPlayer player : READY) {
            player.sendSystemMessage(Component.literal("입학 시험이 닫혀 준비가 취소되었습니다.").withColor(0xA7AFB8));
        }
        READY.clear();
        if (hub != null) {
            hub.sessionClosed();
        }
        return true;
    }

    /** Leaves now: with the ready players, or with everyone in the school. */
    public static boolean depart(MinecraftServer server, boolean everyone) {
        if (everyone && hub != null && hub.ready()) {
            READY.addAll(hub.members());
        }
        return !READY.isEmpty() && startRun(server);
    }

    /** Leaves now with the ready players (tests). */
    public static boolean startNow(MinecraftServer server) {
        return depart(server, false);
    }

    private static int openCommand(CommandSourceStack source) {
        if (open) {
            source.sendFailure(Component.literal("입학 시험이 이미 열려 있습니다. 준비한 사람으로 출발: /시험 출발, 모두 출발: /시험 출발 전원"));
            return 0;
        }
        if (run != null && !run.closed()) {
            source.sendFailure(Component.literal("시험이 진행 중입니다. 끝난 뒤에 다시 여세요."));
            return 0;
        }
        String refused = ExamMaps.runNotReady();
        if (refused == null) {
            refused = ExamMaps.hubNotReady();
        }
        if (refused != null) {
            source.sendFailure(Component.literal(refused));
            return 0;
        }
        if (!open(source.getServer())) {
            source.sendFailure(Component.literal("마법학교가 아직 준비되지 않았습니다. 잠시 후 다시 시도하세요."));
            return 0;
        }
        source.sendSuccess(() -> Component.literal("입학 시험을 열었습니다. 개회식 뒤 시험의 문으로 들어간 사람이 준비 인원이 됩니다. "
                + (autoStart ? "모두 준비되면 " + ExamRules.READY_ALL_TICKS / 20 + "초 뒤 출발합니다." : "출발: /시험 출발 [전원]"))
                .withColor(0xF4D58D), true);
        return 1;
    }

    private static int departCommand(CommandSourceStack source, boolean everyone) {
        if (run != null && !run.closed()) {
            source.sendFailure(Component.literal("시험이 이미 진행 중입니다."));
            return 0;
        }
        if (!everyone && READY.isEmpty()) {
            source.sendFailure(Component.literal("준비한 사람이 없습니다. 모두 보내려면 /시험 출발 전원"));
            return 0;
        }
        int count = everyone && hub != null ? hub.memberCount() : READY.size();
        if (!depart(source.getServer(), everyone)) {
            source.sendFailure(Component.literal(everyone ? "학교에 아무도 없습니다." : "출발하지 못했습니다. 이전 시험장을 정리하는 중일 수 있습니다."));
            return 0;
        }
        source.sendSuccess(() -> Component.literal("입학 시험 출발: " + count + "명").withColor(0xF4D58D), true);
        return 1;
    }

    private static int closeCommand(CommandSourceStack source) {
        if (!close()) {
            source.sendFailure(Component.literal("열린 입학 시험이 없습니다."));
            return 0;
        }
        source.sendSuccess(() -> Component.literal("입학 시험을 닫았습니다.").withColor(0xA7AFB8), true);
        return 1;
    }

    /** Current exam status for the hub HUD and status command. */
    public static String status() {
        ExamRun current = run;
        if (current != null && !current.closed()) {
            String phase = switch (current.phase()) {
                case PREPARING -> "시험장 준비 중";
                case BRIEFING -> "출발 준비";
                case ROOMS -> (current.act() + 1) + "막 진행 중";
                case BOSS -> (current.act() + 1) + "막 보스전";
                case INTERMISSION -> "막간";
                case RESULTS -> "결과 발표";
                case CLOSED -> "정리 중";
            };
            return phase + " · " + current.playerCount() + "명 · 결계 " + current.ward();
        }
        if (!open) {
            return "시험 대기";
        }
        int members = hub != null ? hub.memberCount() : 0;
        if (allReadyAt >= 0 && hub != null) {
            int left = Math.max(0, allReadyAt + ExamRules.READY_ALL_TICKS - hub.level().getServer().getTickCount());
            return "모두 준비 완료 · " + (left + 19) / 20 + "초 뒤 출발";
        }
        if (members > 0 && READY.size() >= members) {
            return "모두 준비 완료 · 관리자 출발 대기";
        }
        return "준비 " + READY.size() + "/" + members + "명";
    }

    private static boolean startRun(MinecraftServer server) {
        if (run != null && !run.closed()) {
            return false;
        }
        RunMap map = ExamMaps.run();
        if (map == null) {
            return false;
        }
        var opened = ExamRun.open(server, RUN_MANAGER, map, random);
        if (opened.isEmpty()) {
            for (ServerPlayer player : READY) {
                player.sendSystemMessage(Component.literal("이전 시험장을 정리하는 중입니다. 잠시 후 다시 출발합니다.").withColor(0xFFB86B));
            }
            allReadyAt = server.getTickCount();
            return false;
        }
        run = opened.get();
        List<ServerPlayer> players = new ArrayList<>(READY);
        READY.clear();
        open = false;
        allReadyAt = -1;
        for (ServerPlayer player : players) {
            if (!player.hasDisconnected()) {
                ExamScenes.stop(player);
                move(player, run);
            }
        }
        if (hub != null) {
            hub.sessionClosed();
        }
        MinigameTemplate.LOGGER.info("Exam run {} opening for {} players", run.instance().id(), players.size());
        return true;
    }

    // ---- tick ------------------------------------------------------------------------------------------------------

    private static void tick(MinecraftServer server) {
        if (stopping) {
            return;
        }
        tickOffers(server);
        if (hub != null) {
            hub.tick();
            if (hub.closed() && HUB_MANAGER.close(hub.instance())) {
                hub = null;
            }
        }
        ExamRun current = run;
        if (current != null) {
            current.tick();
            if (current.closed()) {
                CLOSING.add(current);
                run = null;
            }
        }
        for (ExamRun closing : List.copyOf(CLOSING)) {
            for (ServerPlayer player : List.copyOf(closing.level().players())) {
                HubArrival arrival = TO_HUB.get(player);
                if (arrival == null || arrival.welcome()) {
                    left(player);
                }
            }
            if (RUN_MANAGER.close(closing.instance())) {
                CLOSING.remove(closing);
            }
        }
        READY.removeIf(player -> player.hasDisconnected() || hub == null || !hub.isMember(player));
        tickSession(server);
        arrivals(server);
    }

    /** Everyone in the school ready: count down and leave. Someone stepping back or arriving restarts the count. */
    private static void tickSession(MinecraftServer server) {
        if (!open || hub == null || !hub.ready()) {
            allReadyAt = -1;
            return;
        }
        int members = hub.memberCount();
        boolean all = autoStart && members > 0 && READY.size() >= members && (run == null || run.closed());
        if (!all) {
            allReadyAt = -1;
            return;
        }
        int now = server.getTickCount();
        if (allReadyAt < 0) {
            allReadyAt = now;
            for (ServerPlayer player : hub.members()) {
                ExamRun.sound(player, net.minecraft.sounds.SoundEvents.BELL_BLOCK, 0.8f, 1.2f);
            }
        } else if (now - allReadyAt >= ExamRules.READY_ALL_TICKS) {
            startRun(server);
        }
    }

    private static void arrivals(MinecraftServer server) {
        while (!ARRIVALS.isEmpty()) {
            ServerPlayer player = ARRIVALS.poll();
            if (player.hasDisconnected()) {
                continue;
            }
            Level level = player.level();
            boolean ours = HUB_MANAGER.isGameLevel(level.dimension()) || RUN_MANAGER.isGameLevel(level.dimension());
            boolean member = hub != null && hub.isMember(player) || run != null && run.member(player) != null;
            if (ours && !member) {
                // Logged in inside a level of ours they are no longer part of (the server restarted, the run ended).
                sendHome(player);
            }
            if (autoHub && !member && !elsewhereInGame(player)) {
                sendToHubSoon(player);
            }
        }
        if (TO_HUB.isEmpty()) {
            return;
        }
        int now = server.getTickCount();
        for (var entry : List.copyOf(TO_HUB.entrySet())) {
            ServerPlayer player = entry.getKey();
            if (player.hasDisconnected() || hub != null && hub.isMember(player)) {
                TO_HUB.remove(player);
                continue;
            }
            HubArrival arrival = entry.getValue();
            if (!arrival.welcome()) {
                if (toHub(player, false)) {
                    TO_HUB.remove(player);
                }
            } else if (ExamMaps.hub() != null) {
                TO_HUB.remove(player);
                toHub(player, true);
            } else if (ExamMaps.hubFailed() || now >= arrival.deadline()) {
                TO_HUB.remove(player);
                MinigameTemplate.LOGGER.warn("Could not send {} to the hub: {}", player.getScoreboardName(), ExamMaps.hubNotReady());
            }
        }
    }

    /** Sends the player to the hub on the next tick, as a login would (tests). */
    public static void sendToHubSoon(ServerPlayer player) {
        TO_HUB.putIfAbsent(player, new HubArrival(player.level().getServer().getTickCount() + HUB_WAIT_TICKS, true));
    }

    private static void stopping(MinecraftServer server) {
        stopping = true;
        if (run != null) {
            run.close();
        }
        if (hub != null) {
            hub.stop();
        }
        TO_HUB.forEach((player, arrival) -> {
            if (!arrival.welcome()) {
                RETURNS.restore(player);
            }
        });
    }

    private static int status(CommandContext<CommandSourceStack> context) {
        context.getSource().sendSuccess(() -> Component.literal("[입학 시험] " + status()).withColor(0xF4D58D), false);
        ServerPlayer player = context.getSource().getPlayer();
        if (player != null) {
            School major = major(player);
            context.getSource().sendSuccess(() -> Component.literal("전공 " + major.title + " · 부전공 " + minor(player, major).title
                    + " · 누적 점수 " + credits(player)).withColor(0xA7AFB8), false);
        }
        return 1;
    }
}
