package kim.biryeong.minigame.magic.spell;

import kim.biryeong.minigame.magic.fx.SpellElement;

/**
 * A school of magic. Players have an aptitude per school, and the spells they equip from a school may
 * cost at most that aptitude together. Pure data, so the rules can be tested without a server.
 */
public enum School {
    FIRE("fire", "화염", 0xFF8A3D, "강한 한 방, 느린 시전"),
    FROST("frost", "얼음", 0x7FE0FF, "둔화·빙결·지속 피해"),
    EARTH("earth", "땅", 0xE0A860, "범위 피해, 조준 없는 지면 공격"),
    STORM("storm", "번개", 0xA9B8FF, "여러 대상, 빠른 시전, 약한 피해"),
    VOID("void", "공허", 0xC77DFF, "끌어당김·속박·침묵"),
    LIGHT("light", "빛", 0xFFE08A, "회복·보호막·정화");

    /** Aptitude a spell of tier 1..4 costs. */
    public static final int[] TIER_COST = {10, 20, 35, 50};
    public static final int MIN_APTITUDE = 0;
    public static final int MAX_APTITUDE = 100;
    public static final int DEFAULT_APTITUDE = 50;

    public final String id;
    public final String title;
    /** Text colour for the school's name. */
    public final int color;
    public final String role;

    School(String id, String title, int color, String role) {
        this.id = id;
        this.title = title;
        this.color = color;
        this.role = role;
    }

    public static int cost(int tier) {
        return TIER_COST[tier - 1];
    }

    public SpellElement element() {
        return switch (this) {
            case FIRE -> SpellElement.FIRE;
            case FROST -> SpellElement.FROST;
            case EARTH -> SpellElement.EARTH;
            case STORM -> SpellElement.STORM;
            case VOID -> SpellElement.VOID;
            case LIGHT -> SpellElement.LIGHT;
        };
    }

    public static School byId(String id) {
        for (School school : values()) {
            if (school.id.equals(id)) {
                return school;
            }
        }
        return null;
    }
}
