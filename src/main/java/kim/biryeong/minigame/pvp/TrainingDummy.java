package kim.biryeong.minigame.pvp;

import eu.pb4.polymer.virtualentity.api.ElementHolder;
import eu.pb4.polymer.virtualentity.api.attachment.EntityAttachment;
import eu.pb4.polymer.virtualentity.api.elements.TextDisplayElement;
import java.util.ArrayList;
import java.util.List;
import kim.biryeong.minigame.magic.status.StatusState;
import kim.biryeong.minigame.magic.status.Statuses;
import kim.biryeong.minigame.mixin.MannequinAccessor;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Brightness;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.decoration.Mannequin;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.DyedItemColor;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

/**
 * A training dummy in the lobby: a mannequin with a target for a head that never dies and never moves for long,
 * with a panel above it that shows the last hit, the biggest hit, the burst's total, hits and DPS, and the spell
 * statuses on it. Every hit also pops a damage number. Health is so large and refilled after every hit that each
 * hit counts in full; armour gives no protection, so the numbers are what an unarmoured player would take.
 */
public final class TrainingDummy {
    static final String TAG = "magicalschool_lobby_dummy";
    static final double MAX_HEALTH = 1000;
    private static final int GOLD = 0xF4D58D, IVORY = 0xF2EBDD, MUTED = 0xA7AFB8, DIM = 0x6E7782;

    private final PvpLobbyMap.Dummy spot;
    private final DamageMeter meter = new DamageMeter();
    private @Nullable Mannequin entity;
    private @Nullable ElementHolder panelHolder;
    private @Nullable TextDisplayElement panel;
    private @Nullable Component shown;
    private int lastColor = IVORY;
    private @Nullable String lastAttacker;
    private int lastHitAt = Integer.MIN_VALUE / 2;

    public TrainingDummy(PvpLobbyMap.Dummy spot) {
        this.spot = spot;
    }

    public PvpLobbyMap.Dummy spot() {
        return spot;
    }

    public DamageMeter meter() {
        return meter;
    }

    public @Nullable Mannequin entity() {
        return entity;
    }

    public boolean is(Entity other) {
        return entity != null && other == entity;
    }

    public void spawn(ServerLevel level) {
        discard();
        Mannequin mannequin = Mannequin.create(EntityTypes.MANNEQUIN, level);
        var accessor = (MannequinAccessor) mannequin;
        accessor.magicalschool$setImmovable(true);
        accessor.magicalschool$setHideDescription(true);
        mannequin.getAttribute(Attributes.MAX_HEALTH).setBaseValue(MAX_HEALTH);
        var knockback = mannequin.getAttribute(Attributes.KNOCKBACK_RESISTANCE);
        if (knockback != null) {
            knockback.setBaseValue(1);
        }
        mannequin.setHealth((float) MAX_HEALTH);
        mannequin.setSilent(true);
        mannequin.addTag(TAG);
        mannequin.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.TARGET));
        mannequin.setItemSlot(EquipmentSlot.CHEST, cloth(Items.LEATHER_CHESTPLATE, 0x8C2F2B));
        mannequin.setItemSlot(EquipmentSlot.LEGS, cloth(Items.LEATHER_LEGGINGS, 0x4A3328));
        mannequin.setItemSlot(EquipmentSlot.FEET, cloth(Items.LEATHER_BOOTS, 0x2E2320));
        place(mannequin);
        level.addFreshEntity(mannequin);
        entity = mannequin;

        ElementHolder holder = new ElementHolder();
        TextDisplayElement text = new TextDisplayElement(Component.empty());
        text.setBillboardMode(Display.BillboardConstraints.CENTER);
        text.setBackground(0xA0101418);
        text.setLineWidth(240);
        text.setShadow(true);
        text.setBrightness(Brightness.FULL_BRIGHT);
        text.setTranslation(new Vector3f(0, 2.35f, 0));
        text.setScale(new Vector3f(0.8f));
        text.setViewRange(0.5f);
        holder.addElement(text);
        EntityAttachment.ofTicking(holder, mannequin);
        panelHolder = holder;
        panel = text;
        shown = null;
        meter.reset();
        refresh(level.getServer().getTickCount());
    }

    /** Leather with its armour taken away: the dummy should take the full damage of every hit. */
    private static ItemStack cloth(Item item, int rgb) {
        ItemStack stack = new ItemStack(item);
        stack.set(DataComponents.DYED_COLOR, new DyedItemColor(rgb));
        stack.set(DataComponents.ATTRIBUTE_MODIFIERS, ItemAttributeModifiers.EMPTY);
        return stack;
    }

    private void place(Mannequin mannequin) {
        Vec3 at = spot.pos();
        mannequin.snapTo(at.x, at.y, at.z, spot.yaw(), 0);
        mannequin.setYHeadRot(spot.yaw());
        mannequin.setYBodyRot(spot.yaw());
        mannequin.setDeltaMovement(Vec3.ZERO);
        mannequin.resetFallDistance();
    }

    public void tick(ServerLevel level, int now) {
        if (entity == null || entity.isRemoved() || !entity.isAlive() || entity.level() != level) {
            spawn(level);
            return;
        }
        Mannequin mannequin = entity;
        if (mannequin.getHealth() < mannequin.getMaxHealth()) {
            mannequin.setHealth(mannequin.getMaxHealth());
        }
        // Pulls and blasts may move it; put it back once it has settled, at once if it went far.
        double away = mannequin.position().distanceToSqr(spot.pos());
        if (away > 16 || away > 0.01 && now - lastHitAt > 30 && mannequin.onGround()) {
            mannequin.teleportTo(spot.pos().x, spot.pos().y, spot.pos().z);
            place(mannequin);
        }
        if (mannequin.isOnFire() && now - lastHitAt > 60) {
            mannequin.clearFire();
        }
        if (now % 4 == 0) {
            refresh(now);
        }
    }

    /** AFTER_DAMAGE for the dummy. */
    public void hit(ServerLevel level, DamageSource source, float taken, int now) {
        if (entity == null || taken <= 0) {
            return;
        }
        entity.setHealth(entity.getMaxHealth());
        meter.hit(taken, now);
        lastHitAt = now;
        lastColor = color(source);
        lastAttacker = source.getEntity() instanceof ServerPlayer player ? player.getScoreboardName() : null;
        // Beside the body at chest height, on the attacker's right, so the number never hides behind the panel.
        Vec3 chest = entity.position().add(0, 1.15, 0);
        Vec3 side = new Vec3(0.75, 0, 0);
        if (source.getEntity() != null) {
            Vec3 look = chest.subtract(source.getEntity().position());
            Vec3 flat = new Vec3(look.x, 0, look.z);
            if (flat.lengthSqr() > 1.0e-4) {
                flat = flat.normalize();
                side = new Vec3(-flat.z, 0, flat.x).scale(0.75);
            }
        }
        DamagePopup.show(level, chest.add(side), taken, lastColor, taken >= 12);
        refresh(now);
    }

    /** ALLOW_DEATH for the dummy: never dies. */
    public void refuseDeath() {
        if (entity != null) {
            entity.setHealth(entity.getMaxHealth());
        }
    }

    static int color(DamageSource source) {
        if (source.is(DamageTypeTags.IS_FIRE)) {
            return 0xFF9A4A;
        }
        if (source.is(DamageTypeTags.IS_FREEZING)) {
            return 0x8FE6FF;
        }
        if (source.is(DamageTypeTags.WITCH_RESISTANT_TO)) {
            return 0xFFE7A8;
        }
        return 0xF2EBDD;
    }

    private void refresh(int now) {
        if (panel == null || entity == null) {
            return;
        }
        MutableComponent text = Component.literal(spot.name()).withStyle(style -> style.withColor(GOLD).withBold(true));
        if (meter.empty()) {
            text.append(Component.literal("\n공격해서 피해량을 재 보세요").withColor(MUTED));
        } else {
            boolean finished = meter.finished(now);
            int main = finished ? DIM : IVORY;
            text.append(Component.literal("\n마지막 ").withColor(MUTED))
                    .append(Component.literal(DamageMeter.format(meter.last())).withColor(finished ? DIM : lastColor))
                    .append(Component.literal("   최대 ").withColor(MUTED))
                    .append(Component.literal(DamageMeter.format(meter.best())).withColor(main));
            text.append(Component.literal("\n합계 ").withColor(MUTED))
                    .append(Component.literal(DamageMeter.format(meter.total())).withColor(main))
                    .append(Component.literal("  ·  " + meter.hits() + "타  ·  ").withColor(MUTED))
                    .append(Component.literal("DPS " + DamageMeter.format(meter.dps())).withColor(finished ? DIM : GOLD));
            if (finished) {
                text.append(Component.literal("\n다음 공격부터 새로 잽니다").withColor(DIM));
            } else if (lastAttacker != null) {
                text.append(Component.literal("\n" + lastAttacker + " · " + DamageMeter.format(meter.seconds()) + "초").withColor(DIM));
            }
        }
        String statuses = statuses(entity);
        if (!statuses.isEmpty()) {
            text.append(Component.literal("\n" + statuses).withColor(0x9FD8FF));
        }
        if (!text.equals(shown)) {
            shown = text;
            panel.setText(text);
        }
    }

    public static String statuses(net.minecraft.world.entity.LivingEntity entity) {
        List<String> parts = new ArrayList<>();
        StatusState state = Statuses.peek(entity);
        if (state != null) {
            if (state.frozen()) {
                parts.add("빙결");
            } else if (state.chillStacks() > 0) {
                parts.add("냉기 " + state.chillStacks());
            }
            if (state.rooted()) {
                parts.add("속박");
            }
            if (state.silenced()) {
                parts.add("침묵");
            }
            if (state.marked()) {
                parts.add("공허 표식");
            }
            if (state.frostbiteDamage() > 0) {
                parts.add("동상");
            }
        }
        if (entity.isOnFire()) {
            parts.add("화상");
        }
        return String.join(" · ", parts);
    }

    public void discard() {
        if (panelHolder != null) {
            panelHolder.destroy();
            panelHolder = null;
            panel = null;
        }
        if (entity != null) {
            Statuses.clear(entity);
            entity.discard();
            entity = null;
        }
    }
}
