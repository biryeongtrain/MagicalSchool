package kim.biryeong.minigame.magic;

import eu.pb4.polymer.resourcepack.api.PolymerResourcePackUtils;
import kim.biryeong.minigame.MinigameTemplate;
import kim.biryeong.minigame.magic.fx.FxRuntime;
import kim.biryeong.minigame.magic.fx.Sprite;
import kim.biryeong.minigame.magic.hud.SpellHud;
import kim.biryeong.minigame.compat.gcb.GcbSkillKeys;
import kim.biryeong.minigame.magic.input.Aptitude;
import kim.biryeong.minigame.magic.input.Loadout;
import kim.biryeong.minigame.magic.status.Statuses;
import kim.biryeong.minigame.magic.input.SkillInput;
import kim.biryeong.minigame.magic.spell.SpellInput;
import net.fabricmc.loader.api.FabricLoader;
import kim.biryeong.minigame.magic.spell.Spells;
import kim.biryeong.minigame.magic.ui.HudScreens;
import kim.biryeong.minigame.magic.ui.HudStyle;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.resources.Identifier;

/** Entry point of the spell prototype: sigil skills, their effects and the four skill keys that cast them. */
public final class MagicalSchoolMagic {
    /** Namespace of skills and resource pack assets. Independent of the mod id, which the template lets you rename. */
    public static final String NAMESPACE = "magicalschool";

    private MagicalSchoolMagic() {
    }

    public static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath(NAMESPACE, path);
    }

    public static void initialize() {
        // Skills must be registered while registries are still open, i.e. during mod initialization.
        int spells = Spells.all().size();
        int sprites = Sprite.all().size();

        // The circles and effects are font glyphs in the resource pack; without the pack only particles show.
        PolymerResourcePackUtils.addModAssets(MinigameTemplate.MOD_ID);
        PolymerResourcePackUtils.markAsRequired();

        ServerTickEvents.END_SERVER_TICK.register(_ -> FxRuntime.tick());
        ServerLifecycleEvents.SERVER_STOPPING.register(_ -> FxRuntime.clear());
        Loadout.register();
        Aptitude.register();
        Statuses.register();
        SpellInput.register();
        SkillInput.register();
        if (FabricLoader.getInstance().isModLoaded("gcb-server")) {
            GcbSkillKeys.register();
        }
        SpellHud.register();
        HudScreens.init(HudStyle.of(NAMESPACE, id("ui_body")), id("hud_screen"), "book_cursor");
        MinigameTemplate.LOGGER.info("Magic prototype ready: {} spells, {} effect sprites", spells, sprites);
    }
}
