package kim.biryeong.minigame.instance;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import org.jspecify.annotations.Nullable;

/**
 * Where a player came from before entering a temporary game level: dimension, position, view, game mode and the
 * whole inventory (the game replaces it with its own kit). Stored as a persistent player attachment, so a player
 * whose game level vanished in a crash or restart is still sent home with their items on the next login.
 *
 * <p>One attachment per game ({@link #of}): a key must not change between versions, or older records are
 * orphaned. A record is written once and never overwritten while it exists, so re-entering a game keeps the
 * true origin; it is removed only after a successful trip home.
 */
public final class ReturnPoint {
    public record Slot(int index, ItemStack stack) {
        static final Codec<Slot> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.INT.fieldOf("slot").forGetter(Slot::index),
                ItemStack.CODEC.fieldOf("item").forGetter(Slot::stack)).apply(i, Slot::new));
    }

    public record Record(String dimension, double x, double y, double z, float yaw, float pitch, String gameMode,
                         List<Slot> items) {
        static final Codec<Record> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.STRING.fieldOf("dimension").forGetter(Record::dimension),
                Codec.DOUBLE.fieldOf("x").forGetter(Record::x),
                Codec.DOUBLE.fieldOf("y").forGetter(Record::y),
                Codec.DOUBLE.fieldOf("z").forGetter(Record::z),
                Codec.FLOAT.fieldOf("yaw").forGetter(Record::yaw),
                Codec.FLOAT.fieldOf("pitch").forGetter(Record::pitch),
                Codec.STRING.fieldOf("game_mode").forGetter(Record::gameMode),
                Slot.CODEC.listOf().fieldOf("items").forGetter(Record::items)).apply(i, Record::new));
    }

    private final AttachmentType<Record> type;
    /** Levels that are game levels: a record pointing at one is replaced by the overworld spawn. */
    private final Predicate<ResourceKey<Level>> gameLevel;

    private ReturnPoint(AttachmentType<Record> type, Predicate<ResourceKey<Level>> gameLevel) {
        this.type = type;
        this.gameLevel = gameLevel;
    }

    /** Call during mod initialization. */
    public static ReturnPoint of(Identifier key, Predicate<ResourceKey<Level>> gameLevel) {
        return new ReturnPoint(AttachmentRegistry.create(key, builder -> builder.persistent(Record.CODEC).copyOnDeath()),
                gameLevel);
    }

    public AttachmentType<Record> attachment() {
        return type;
    }

    public boolean has(ServerPlayer player) {
        return player.hasAttached(type);
    }

    public @Nullable Record get(ServerPlayer player) {
        return player.getAttached(type);
    }

    /** Records where the player is now and what they carry, unless a record already exists. */
    public void save(ServerPlayer player) {
        if (has(player)) {
            return;
        }
        Inventory inventory = player.getInventory();
        List<Slot> items = new ArrayList<>();
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            ItemStack stack = inventory.getItem(i);
            if (!stack.isEmpty()) {
                items.add(new Slot(i, stack.copy()));
            }
        }
        ResourceKey<Level> dimension = player.level().dimension();
        boolean inGame = gameLevel.test(dimension);
        ServerLevel overworld = player.level().getServer().overworld();
        BlockPos spawn = overworld.getRespawnData().pos();
        player.setAttached(type, inGame
                ? new Record(Level.OVERWORLD.identifier().toString(), spawn.getX() + 0.5, spawn.getY(), spawn.getZ() + 0.5, 0, 0,
                        GameType.SURVIVAL.getName(), items)
                : new Record(dimension.identifier().toString(), player.getX(), player.getY(), player.getZ(),
                        player.getYRot(), player.getXRot(), player.gameMode.getGameModeForPlayer().getName(), items));
    }

    /**
     * Sends the player home and gives their items back. The record stays when the player is offline or the
     * teleport fails, so it can be retried.
     * @return true when the player is home and the record is gone (also when there was no record)
     */
    public boolean restore(ServerPlayer player) {
        Record record = get(player);
        if (record == null) {
            return true;
        }
        if (player.hasDisconnected()) {
            return false;
        }
        var server = player.level().getServer();
        ServerLevel target = null;
        Identifier id = Identifier.tryParse(record.dimension());
        if (id != null) {
            ResourceKey<Level> key = ResourceKey.create(Registries.DIMENSION, id);
            target = gameLevel.test(key) ? null : server.getLevel(key);
        }
        double x = record.x(), y = record.y(), z = record.z();
        float yaw = record.yaw(), pitch = record.pitch();
        if (target == null || !Double.isFinite(x + y + z)) {
            target = server.overworld();
            BlockPos spawn = target.getRespawnData().pos();
            x = spawn.getX() + 0.5;
            y = spawn.getY();
            z = spawn.getZ() + 0.5;
            yaw = 0;
            pitch = 0;
        }
        player.stopRiding();
        player.closeContainer();
        player.setCamera(player);
        player.setDeltaMovement(net.minecraft.world.phys.Vec3.ZERO);
        player.resetFallDistance();
        if (!player.teleportTo(target, x, y, z, Set.of(), yaw, pitch, true)) {
            return false;
        }
        Inventory inventory = player.getInventory();
        inventory.clearContent();
        for (Slot slot : record.items()) {
            if (slot.index() >= 0 && slot.index() < inventory.getContainerSize()) {
                inventory.setItem(slot.index(), slot.stack().copy());
            }
        }
        player.inventoryMenu.broadcastFullState();
        GameType mode = GameType.byName(record.gameMode(), GameType.SURVIVAL);
        player.setGameMode(mode);
        player.removeAttached(type);
        return true;
    }
}
