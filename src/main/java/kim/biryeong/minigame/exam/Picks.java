package kim.biryeong.minigame.exam;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.random.RandomGenerator;
import kim.biryeong.minigame.magic.spell.School;
import kim.biryeong.minigame.magic.spell.Spell;
import kim.biryeong.minigame.magic.spell.Spells;

/**
 * Builds the three-way choices (design doc 5.5, cut down): pure functions of the player's build and a random
 * source, so they can be unit tested.
 */
public final class Picks {
    private Picks() {
    }

    /**
     * Three different boons. At least one is of a school the player has equipped (when one exists), at least one
     * is outside it; {@code rareOnly} (elite rooms) leaves out common ones. Boons offered twice in a row
     * ({@code lastOffered}) are skipped when enough others remain. The final slot can favor an upgrade.
     */
    public static List<Boon> boons(RandomGenerator random, Set<School> equipped, Map<Boon, Integer> owned,
                                   Set<Boon> lastOffered, boolean rareOnly) {
        List<Boon> inside = new ArrayList<>();
        List<Boon> outside = new ArrayList<>();
        for (Boon boon : Boon.values()) {
            if (rareOnly && boon.rarity == Boon.Rarity.COMMON) {
                continue;
            }
            if (!boon.canUpgrade(owned.getOrDefault(boon, 0))) {
                continue;
            }
            if (boon.school != null && equipped.contains(boon.school)) {
                inside.add(boon);
            } else {
                outside.add(boon);
            }
        }
        List<Boon> out = new ArrayList<>();
        take(random, inside, out, lastOffered);
        take(random, outside, out, lastOffered);
        List<Boon> rest = new ArrayList<>(inside);
        rest.addAll(outside);
        if (out.size() == 2) {
            List<Boon> upgrades = rest.stream().filter(owned::containsKey).filter(boon -> !out.contains(boon)).toList();
            if (!upgrades.isEmpty() && random.nextDouble() < 0.4) {
                take(random, upgrades, out, lastOffered);
            }
        }
        while (out.size() < 3 && !rest.isEmpty()) {
            take(random, rest, out, lastOffered);
            rest.removeAll(out);
        }
        return out;
    }

    private static void take(RandomGenerator random, List<Boon> from, List<Boon> out, Set<Boon> lastOffered) {
        List<Boon> fresh = new ArrayList<>();
        for (Boon boon : from) {
            if (!out.contains(boon) && !lastOffered.contains(boon)) {
                fresh.add(boon);
            }
        }
        if (fresh.isEmpty()) {
            for (Boon boon : from) {
                if (!out.contains(boon)) {
                    fresh.add(boon);
                }
            }
        }
        if (!fresh.isEmpty()) {
            int roll = random.nextInt(fresh.stream().mapToInt(Boon::offerWeight).sum());
            for (Boon boon : fresh) {
                roll -= boon.offerWeight();
                if (roll < 0) {
                    out.add(boon);
                    return;
                }
            }
        }
    }

    /**
     * Up to three spells the player does not own yet: one that fits the current aptitude, one that needs more,
     * one of any school. Lower tiers are likelier.
     */
    public static List<Spell> spells(RandomGenerator random, Set<Spell> owned, Map<School, Integer> aptitude) {
        List<Spell> fits = new ArrayList<>();
        List<Spell> stretch = new ArrayList<>();
        for (Spell spell : Spells.all()) {
            if (owned.contains(spell)) {
                continue;
            }
            if (spell.cost() <= aptitude.getOrDefault(spell.school(), 0)) {
                fits.add(spell);
            } else {
                stretch.add(spell);
            }
        }
        List<Spell> out = new ArrayList<>();
        weighted(random, fits, out);
        weighted(random, stretch, out);
        List<Spell> any = new ArrayList<>(fits);
        any.addAll(stretch);
        while (out.size() < 3) {
            any.removeAll(out);
            if (any.isEmpty()) {
                break;
            }
            weighted(random, any, out);
        }
        return out;
    }

    private static void weighted(RandomGenerator random, List<Spell> from, List<Spell> out) {
        double total = 0;
        for (Spell spell : from) {
            if (!out.contains(spell)) {
                total += weight(spell);
            }
        }
        if (total <= 0) {
            return;
        }
        double r = random.nextDouble() * total;
        for (Spell spell : from) {
            if (out.contains(spell)) {
                continue;
            }
            r -= weight(spell);
            if (r <= 0) {
                out.add(spell);
                return;
            }
        }
    }

    private static double weight(Spell spell) {
        return switch (spell.tier()) {
            case 1 -> 4;
            case 2 -> 3;
            case 3 -> 1.5;
            default -> 0.8;
        };
    }

    /** Three schools to train: the major, the minor and one other, in random order. */
    public static List<School> training(RandomGenerator random, School major, School minor) {
        List<School> others = new ArrayList<>();
        for (School school : School.values()) {
            if (school != major && school != minor) {
                others.add(school);
            }
        }
        List<School> out = new ArrayList<>(List.of(major, minor, others.get(random.nextInt(others.size()))));
        java.util.Collections.shuffle(out, new java.util.Random(random.nextLong()));
        return out;
    }

    /** The run aptitude a player starts with. */
    public static Map<School, Integer> startAptitude(School major, School minor) {
        Map<School, Integer> out = new EnumMap<>(School.class);
        for (School school : School.values()) {
            out.put(school, 0);
        }
        out.put(major, ExamRules.MAJOR_APTITUDE);
        out.put(minor, ExamRules.MINOR_APTITUDE);
        return out;
    }
}
