package kim.biryeong.minigame.magic.input;

import java.util.EnumMap;
import java.util.Map;
import java.util.Optional;
import java.util.function.ToIntFunction;
import kim.biryeong.minigame.magic.spell.School;
import kim.biryeong.minigame.magic.spell.SpellSpec;

/**
 * The aptitude rule: the spells equipped from one school may together cost at most the player's
 * aptitude for that school. Any number of them, as long as the sum fits. Pure, so it is unit tested.
 */
public final class Budget {
    private Budget() {
    }

    /** A school whose equipped spells cost more than its aptitude. */
    public record Over(School school, int used, int cap) {
    }

    public static int used(Map<SkillKey, SpellSpec> loadout, School school) {
        int sum = 0;
        for (SpellSpec spec : loadout.values()) {
            if (spec.school == school) {
                sum += spec.cost();
            }
        }
        return sum;
    }

    /** The first school (in {@link School} order) that is over its aptitude, if any. */
    public static Optional<Over> check(Map<SkillKey, SpellSpec> loadout, ToIntFunction<School> aptitude) {
        for (School school : School.values()) {
            int used = used(loadout, school);
            int cap = aptitude.applyAsInt(school);
            if (used > cap) {
                return Optional.of(new Over(school, used, cap));
            }
        }
        return Optional.empty();
    }

    /**
     * The loadout with spells removed until every school fits: within a school the most expensive spell
     * goes first, and between equally expensive ones the one on the rightmost key.
     */
    public static Map<SkillKey, SpellSpec> trim(Map<SkillKey, SpellSpec> loadout, ToIntFunction<School> aptitude) {
        Map<SkillKey, SpellSpec> out = new EnumMap<>(SkillKey.class);
        out.putAll(loadout);
        for (School school : School.values()) {
            int cap = aptitude.applyAsInt(school);
            while (used(out, school) > cap) {
                SkillKey drop = null;
                for (var entry : out.entrySet()) {
                    if (entry.getValue().school != school) {
                        continue;
                    }
                    if (drop == null || entry.getValue().cost() > out.get(drop).cost()
                            || entry.getValue().cost() == out.get(drop).cost() && entry.getKey().ordinal() > drop.ordinal()) {
                        drop = entry.getKey();
                    }
                }
                out.remove(drop);
            }
        }
        return out;
    }
}
