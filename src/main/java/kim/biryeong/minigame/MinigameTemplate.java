package kim.biryeong.minigame;

import kim.biryeong.minigame.compat.ApelItems;
import kim.biryeong.minigame.compat.AvatarRendererShutdown;
import kim.biryeong.minigame.exam.ExamGame;
import kim.biryeong.minigame.magic.MagicalSchoolMagic;
import kim.biryeong.minigame.pvp.PvpGame;
import net.fabricmc.api.ModInitializer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class MinigameTemplate implements ModInitializer {
    public static final String MOD_ID = "magicalschool";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    @Override
    public void onInitialize() {
        ApelItems.hideFromClients();
        AvatarRendererShutdown.register();
        MagicalSchoolMagic.initialize();
        PvpGame.register();
        ExamGame.register();
        CommandAliases.register();
        LOGGER.info("Minigame Template initialized");
    }
}
