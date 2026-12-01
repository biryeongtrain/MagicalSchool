package kim.biryeong.minigame.exam;

import eu.pb4.polymer.core.api.entity.PolymerEntity;
import eu.pb4.polymer.core.api.entity.PolymerEntityUtils;
import eu.pb4.polymer.virtualentity.api.ElementHolder;
import eu.pb4.polymer.virtualentity.api.elements.InteractionElement;
import java.util.HashSet;
import java.util.Set;
import java.util.function.Consumer;
import kr.toxicity.model.api.BetterModel;
import kr.toxicity.model.api.animation.AnimationIterator;
import kr.toxicity.model.api.animation.AnimationModifier;
import kr.toxicity.model.api.mod.platform.ModAdapter;
import kr.toxicity.model.api.mod.platform.ModLocation;
import kr.toxicity.model.api.tracker.DummyTracker;
import kr.toxicity.model.api.tracker.EntityTracker;
import kr.toxicity.model.api.tracker.ModelRotation;
import kr.toxicity.model.api.tracker.ModelScaler;
import org.jspecify.annotations.Nullable;
import kim.biryeong.minigame.magic.MagicalSchoolMagic;
import kim.biryeong.minigame.mixin.SpellcasterIllagerAccessor;
import kim.biryeong.minigamelib.cinematic.CameraViews;
import net.fabricmc.fabric.api.networking.v1.context.PacketContext;
import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.protocol.Packet;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityAttachment;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.control.MoveControl;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.ai.navigation.GroundPathNavigation;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.entity.animal.golem.IronGolem;
import net.minecraft.world.entity.animal.turtle.Turtle;
import net.minecraft.world.entity.monster.Witch;
import net.minecraft.world.entity.monster.cubemob.SulfurCube;
import net.minecraft.world.entity.monster.illager.Evoker;
import net.minecraft.world.entity.monster.illager.Illusioner;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/** Run-owned mobs with vanilla client models and compatible tracked data. */
final class ExamEntities {
    static final EntityType<LibraryCube> SULFUR_CUBE = register("exam_sulfur_cube",
            EntityType.Builder.of(LibraryCube::new, MobCategory.MONSTER).sized(0.49f, 0.49f).eyeHeight(0.175f),
            SulfurCube.createSulfurCubeAttributes().add(Attributes.ATTACK_DAMAGE));
    static final EntityType<InkTurtle> INK_TURTLE = register("exam_ink_turtle",
            EntityType.Builder.of(InkTurtle::new, MobCategory.MONSTER).sized(1.2f, 0.4f),
            Turtle.createAttributes().add(Attributes.ATTACK_DAMAGE).add(Attributes.MOVEMENT_SPEED, 0.23));
    static final EntityType<Penguin> PENGUIN = register("exam_penguin",
            EntityType.Builder.of(Penguin::new, MobCategory.MONSTER).sized(.76f, 1.1f).eyeHeight(.92f)
                    // BetterModel mounts its displays on the client-side turtle and offsets them using the server's mount point.
                    .passengerAttachments(EntityTypes.TURTLE.getDimensions().attachments().get(EntityAttachment.PASSENGER, 0, 0)),
            Turtle.createAttributes().add(Attributes.MOVEMENT_SPEED, .24));
    static final EntityType<GradingGolem> GRADING_GOLEM = register("exam_grading_golem",
            EntityType.Builder.of(GradingGolem::new, MobCategory.MISC).sized(1.4f, 2.7f), IronGolem.createAttributes());
    static final EntityType<SealStone> SEAL_STONE = register("exam_seal_stone",
            EntityType.Builder.of(SealStone::new, MobCategory.MISC).sized(1.4f, 2.7f), IronGolem.createAttributes());
    static final EntityType<ExamWitch> WITCH = register("exam_witch",
            EntityType.Builder.of(ExamWitch::new, MobCategory.MONSTER).sized(0.6f, 1.95f), Witch.createAttributes());
    static final EntityType<ExamIllusioner> ILLUSIONER = register("exam_illusioner",
            EntityType.Builder.of(ExamIllusioner::new, MobCategory.MONSTER).sized(0.6f, 1.95f), Illusioner.createAttributes());
    static final EntityType<Iceologer> ICEOLOGER = register("exam_iceologer",
            EntityType.Builder.of(Iceologer::new, MobCategory.MONSTER).sized(0.6f, 1.95f).eyeHeight(1.74f),
            PathfinderMob.createMobAttributes().add(Attributes.MOVEMENT_SPEED, .5));
    static final EntityType<Headmaster> HEADMASTER = register("exam_headmaster",
            EntityType.Builder.of(Headmaster::new, MobCategory.MONSTER).sized(0.6f, 1.95f), Evoker.createAttributes());
    static final EntityType<Andlist> ANDLIST = register("exam_andlist",
            EntityType.Builder.of(Andlist::new, MobCategory.MONSTER).sized(0.6f, 1.95f), Evoker.createAttributes());

    private ExamEntities() {
    }

    static void register() {
        PolymerEntityUtils.registerType(SULFUR_CUBE, INK_TURTLE, PENGUIN, GRADING_GOLEM, SEAL_STONE, WITCH, ILLUSIONER,
                ICEOLOGER, HEADMASTER, ANDLIST);
    }

    private static <T extends Mob & PolymerEntity> EntityType<T> register(String name, EntityType.Builder<T> builder,
                                                                           AttributeSupplier.Builder attributes) {
        var key = ResourceKey.create(Registries.ENTITY_TYPE, MagicalSchoolMagic.id(name));
        var type = Registry.register(BuiltInRegistries.ENTITY_TYPE, key,
                builder.clientTrackingRange(10).noSave().noSummon().noLootTable().build(key));
        FabricDefaultAttributeRegistry.register(type, attributes);
        return type;
    }

    /** The client witch model needs no extra tracked state for an empty-handed caster. */
    static final class ExamWitch extends PathfinderMob implements PolymerEntity {
        ExamWitch(EntityType<? extends PathfinderMob> type, Level level) {
            super(type, level);
        }

        @Override
        public EntityType<?> getPolymerEntityType(PacketContext context) {
            return EntityTypes.WITCH;
        }

        @Override
        protected void registerGoals() {
            goalSelector.addGoal(0, new FloatGoal(this));
        }
    }

    static final class ExamIllusioner extends Illusioner implements PolymerEntity {
        ExamIllusioner(EntityType<? extends Illusioner> type, Level level) {
            super(type, level);
        }

        @Override
        public EntityType<?> getPolymerEntityType(PacketContext context) {
            return EntityTypes.ILLUSIONER;
        }

        @Override
        protected void registerGoals() {
            goalSelector.addGoal(0, new FloatGoal(this));
        }

        void clearVanillaEquipment() {
            setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
            setCanPickUpLoot(false);
        }

        void castPose(int ticks) {
            spellCastingTickCount = ticks;
            setIsCastingSpell(ticks > 0 ? IllagerSpell.BLINDNESS : IllagerSpell.NONE);
        }
    }

    static final class Iceologer extends PathfinderMob implements PolymerEntity {
        private final boolean hasRig;
        private final Set<ServerPlayer> viewers = new HashSet<>();
        private @Nullable ElementHolder hitbox;
        private @Nullable DummyTracker model;
        private @Nullable String spellMotion;
        private @Nullable Vec3 modelPosition;
        private volatile float modelYaw;
        private boolean walking;
        private boolean casting;

        Iceologer(EntityType<? extends PathfinderMob> type, Level level) {
            super(type, level);
            setSilent(true);
            hasRig = BetterModel.modelOrNull(FrostModels.ICEOLOGER) != null;
        }

        @Override
        protected void registerGoals() {
            goalSelector.addGoal(0, new FloatGoal(this));
        }

        @Override
        public EntityType<?> getPolymerEntityType(PacketContext context) {
            return hasRig ? EntityTypes.INTERACTION : EntityTypes.ILLUSIONER;
        }

        @Override
        public void onEntityPacketSent(Consumer<Packet<?>> consumer, Packet<?> packet) {
            if (!hasRig) {
                consumer.accept(packet);
            }
        }

        @Override
        public boolean canSynchronizeToPolymerClient(ServerPlayer player) {
            return !hasRig;
        }

        void attachModel() {
            var renderer = BetterModel.modelOrNull(FrostModels.ICEOLOGER);
            if (!hasRig || renderer == null) {
                return;
            }
            // The virtual interaction redirects vanilla hits to this mob without spawning a client-side body.
            hitbox = new ElementHolder();
            var interaction = InteractionElement.redirect(this);
            interaction.setSize(getBbWidth(), getBbHeight());
            hitbox.addElement(interaction);
            eu.pb4.polymer.virtualentity.api.attachment.EntityAttachment.ofTicking(hitbox, this);
            model = renderer.create(ModLocation.of(this));
            model.scaler(ModelScaler.value(getScale()));
            modelYaw = yBodyRot;
            model.rotation(() -> new ModelRotation(0, modelYaw));
            model.displays().forEach(display -> display.moveDuration(2));
            model.animate("idle", AnimationModifier.builder().type(AnimationIterator.Type.LOOP).build());
        }

        void trackModel() {
            if (model == null) {
                return;
            }
            modelYaw = casting ? getYHeadRot() : yBodyRot;
            Vec3 at = position();
            if (!at.equals(modelPosition)) {
                model.location(ModLocation.of(level(), at));
                modelPosition = at;
            }
            boolean moving = !getNavigation().isDone() && !casting;
            if (moving != walking) {
                walking = moving;
                if (moving) {
                    model.animate("walk", AnimationModifier.builder().priority(1).type(AnimationIterator.Type.LOOP).build());
                } else {
                    model.stopAnimation("walk");
                }
            }
            var observers = PlayerLookup.tracking(this);
            viewers.removeIf(player -> {
                if (observers.contains(player) && !player.hasDisconnected() && AndlistModel.hasPack(player)) {
                    return false;
                }
                model.remove(ModAdapter.adapt(player));
                return true;
            });
            for (ServerPlayer player : observers) {
                if (!player.hasDisconnected() && AndlistModel.hasPack(player) && viewers.add(player)) {
                    model.spawn(ModAdapter.adapt(player));
                }
            }
        }

        void castPose(int ticks) {
            casting = ticks > 0;
        }

        void windup(String animation, float speed) {
            if (model != null) {
                interrupt();
                if (model.animate(animation, AnimationModifier.builder().priority(5).speed(speed).build())) {
                    spellMotion = animation;
                }
            }
        }

        void interrupt() {
            if (model != null && spellMotion != null) {
                model.stopAnimation(spellMotion);
                spellMotion = null;
            }
        }

        void detachModel() {
            if (hitbox != null) {
                hitbox.destroy();
                hitbox = null;
            }
            if (model != null) {
                model.close();
                model = null;
                spellMotion = null;
                modelPosition = null;
                walking = false;
                viewers.clear();
            }
        }
    }

    static final class Headmaster extends Evoker implements PolymerEntity {
        Headmaster(EntityType<? extends Evoker> type, Level level) {
            super(type, level);
        }

        @Override
        public EntityType<?> getPolymerEntityType(PacketContext context) {
            return EntityTypes.EVOKER;
        }

        @Override
        protected void registerGoals() {
        }

        void castPose(boolean casting) {
            spellCastingTickCount = casting ? 1 : 0;
            setIsCastingSpell(casting ? IllagerSpell.SUMMON_VEX : IllagerSpell.NONE);
        }
    }

    static final class Andlist extends Evoker implements PolymerEntity {
        @org.jspecify.annotations.Nullable AndlistFight fight;
        private boolean passedHalfHealth;

        Andlist(EntityType<? extends Evoker> type, Level level) {
            super(type, level);
            setSilent(true);
        }

        @Override
        public EntityType<?> getPolymerEntityType(PacketContext context) {
            return EntityTypes.EVOKER;
        }

        @Override
        public void modifyRawTrackedData(java.util.List<net.minecraft.network.syncher.SynchedEntityData.DataValue<?>> data,
                                         ServerPlayer player, boolean initial) {
            if (AndlistModel.ready() && AndlistModel.hasPack(player)) {
                byte flags = getEntityData().get(DATA_SHARED_FLAGS_ID);
                var casting = SpellcasterIllagerAccessor.magicalschool$castingData();
                data.removeIf(value -> value.id() == DATA_SHARED_FLAGS_ID.id() || value.id() == casting.id());
                data.add(net.minecraft.network.syncher.SynchedEntityData.DataValue.create(DATA_SHARED_FLAGS_ID, (byte) (flags | 0x20)));
                // The rig and the frost circle supply this cue on the resource-pack client.
                data.add(net.minecraft.network.syncher.SynchedEntityData.DataValue.create(casting, (byte) 0));
            }
        }

        @Override
        public boolean broadcastToPlayer(ServerPlayer player) {
            // CameraViews refreshes real entities from their raw metadata, outside Polymer's per-viewer rewrite.
            return super.broadcastToPlayer(player) && !(AndlistModel.ready() && AndlistModel.hasPack(player)
                    && CameraViews.get(player) != null);
        }

        @Override
        protected void registerGoals() {
        }

        @Override
        public boolean isPushable() {
            return false;
        }

        @Override
        public void push(double x, double y, double z) {
        }

        @Override
        public void setHealth(float health) {
            // Clamp post-mitigation damage in the common vanilla, melee and spell damage path.
            super.setHealth(fight != null && !passedHalfHealth ? Math.max(getMaxHealth() / 2, health) : health);
        }

        void passHalfHealth() {
            passedHalfHealth = true;
        }

        void castPose(boolean casting) {
            spellCastingTickCount = casting ? 1 : 0;
            setIsCastingSpell(casting ? IllagerSpell.SUMMON_VEX : IllagerSpell.NONE);
        }
    }

    static final class LibraryCube extends SulfurCube implements PolymerEntity {
        LibraryCube(EntityType<? extends SulfurCube> type, Level level) {
            super(type, level);
            setAgeLocked(true);
        }

        @Override
        public EntityType<?> getPolymerEntityType(PacketContext context) {
            return EntityTypes.SULFUR_CUBE;
        }

        @Override
        protected void addBehaviourGoals() {
            goalSelector.addGoal(2, new CubeMobAttackGoal(this));
        }

        @Override
        protected boolean canDealDamage() {
            return getTarget() != null;
        }

        @Override
        protected int getSplitCount() {
            // A room counts each spawn once, so dying cubes cannot leave untracked offspring.
            return 0;
        }

        @Override
        protected InteractionResult mobInteract(Player player, InteractionHand hand) {
            return InteractionResult.PASS;
        }
    }

    static final class InkTurtle extends Turtle implements PolymerEntity {
        InkTurtle(EntityType<? extends Turtle> type, Level level) {
            super(type, level);
            moveControl = new MoveControl<>(this);
        }

        @Override
        public EntityType<?> getPolymerEntityType(PacketContext context) {
            return EntityTypes.TURTLE;
        }

        @Override
        protected void registerGoals() {
            goalSelector.addGoal(0, new FloatGoal(this));
            goalSelector.addGoal(1, new MeleeAttackGoal(this, 1, true));
        }

        @Override
        protected PathNavigation createNavigation(Level level) {
            return new GroundPathNavigation(this, level);
        }

        @Override
        public InteractionResult mobInteract(Player player, InteractionHand hand) {
            return InteractionResult.PASS;
        }
    }

    static final class Penguin extends Turtle implements PolymerEntity {
        private @Nullable EntityTracker model;

        Penguin(EntityType<? extends Turtle> type, Level level) {
            super(type, level);
            moveControl = new MoveControl<>(this);
            setSilent(true);
        }

        @Override
        public EntityType<?> getPolymerEntityType(PacketContext context) {
            return EntityTypes.TURTLE;
        }

        @Override
        protected void registerGoals() {
            goalSelector.addGoal(0, new FloatGoal(this));
        }

        @Override
        protected PathNavigation createNavigation(Level level) {
            return new GroundPathNavigation(this, level);
        }

        @Override
        public InteractionResult mobInteract(Player player, InteractionHand hand) {
            return InteractionResult.PASS;
        }

        void attachModel() {
            model = FrostModels.attachMob(FrostModels.PENGUIN, this);
        }

        void windup() {
            if (model != null) {
                model.animate("cast", AnimationModifier.builder().priority(5).build());
            }
        }

        void interrupt() {
            if (model != null) {
                model.stopAnimation("cast");
            }
        }

        void detachModel() {
            if (model != null) {
                model.close();
                model = null;
            }
        }
    }

    static final class GradingGolem extends IronGolem implements PolymerEntity {
        GradingGolem(EntityType<? extends IronGolem> type, Level level) {
            super(type, level);
        }

        @Override
        public EntityType<?> getPolymerEntityType(PacketContext context) {
            return EntityTypes.IRON_GOLEM;
        }

        @Override
        protected void registerGoals() {
            // The encounter owns target selection and clears it while the boss is charging or disabled.
            goalSelector.addGoal(1, new MeleeAttackGoal(this, 1, true));
        }

        @Override
        protected InteractionResult mobInteract(Player player, InteractionHand hand) {
            return InteractionResult.PASS;
        }
    }

    /** Invisible hitbox with the same dimensions and tracked data on both sides. */
    static final class SealStone extends IronGolem implements PolymerEntity {
        SealStone(EntityType<? extends IronGolem> type, Level level) {
            super(type, level);
            setInvisible(true);
            setNoAi(true);
            setNoGravity(true);
            setSilent(true);
        }

        @Override
        public EntityType<?> getPolymerEntityType(PacketContext context) {
            return EntityTypes.IRON_GOLEM;
        }

        @Override
        protected void registerGoals() {
        }

        @Override
        public boolean isPushable() {
            return false;
        }

        @Override
        public void push(double x, double y, double z) {
        }

        @Override
        protected InteractionResult mobInteract(Player player, InteractionHand hand) {
            return InteractionResult.PASS;
        }
    }
}
