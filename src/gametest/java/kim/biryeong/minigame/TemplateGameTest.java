package kim.biryeong.minigame;

import eu.pb4.polymer.rsm.api.RegistrySyncUtils;
import kim.biryeong.minigame.compat.ApelItems;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;

public final class TemplateGameTest {
    @GameTest
    public void templateAndLibrariesLoadOnDedicatedServer(GameTestHelper context) {
        for (String id : new String[]{MinigameTemplate.MOD_ID, "polymer-core", "sgui", "bil", "apel", "minigamelib",
                "gcb-server", "fabric-permissions-api-v0", "sigil"}) {
            if (!FabricLoader.getInstance().isModLoaded(id)) {
                context.fail(Component.literal("Required mod was not loaded: " + id));
                return;
            }
        }
        context.succeed();
    }

    /**
     * avatar-renderer's non-daemon pool keeps a dedicated server's JVM alive after /stop; the shutdown hook must
     * still find it (a library update could rename the field). Only looked up here, not shut down: other tests
     * keep running in this JVM.
     */
    @GameTest
    public void avatarRendererPoolIsReachableForShutdown(GameTestHelper context) {
        var executor = kim.biryeong.minigame.compat.AvatarRendererShutdown.executor();
        if (executor == null || executor.isShutdown()) {
            context.fail(Component.literal("avatar-renderer thread pool not found or already stopped"));
            return;
        }
        context.succeed();
    }

    /** A plain item from another mod makes Fabric refuse clients that have no Fabric API. */
    @GameTest
    public void apelItemsAreNotSyncedToClients(GameTestHelper context) {
        int apelItems = 0;
        for (var entry : BuiltInRegistries.ITEM.entrySet()) {
            var id = entry.getKey().identifier();
            if (!id.getNamespace().equals(ApelItems.NAMESPACE)) {
                continue;
            }
            apelItems++;
            if (!RegistrySyncUtils.isServerEntry(BuiltInRegistries.ITEM, entry.getValue())) {
                context.fail(Component.literal("Item is synced to clients: " + id));
                return;
            }
        }
        if (apelItems == 0) {
            context.fail(Component.literal("apel registered no items; this test no longer checks anything"));
            return;
        }
        context.succeed();
    }
}
