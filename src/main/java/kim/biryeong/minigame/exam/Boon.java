package kim.biryeong.minigame.exam;

import kim.biryeong.minigame.magic.spell.School;
import org.jspecify.annotations.Nullable;

/**
 * 각인: an in-run effect that changes how a school or every spell behaves. Taking one again raises its level
 * (each level adds the "per level" part of the description). Effects live in {@link Boons}.
 */
public enum Boon {
    EMBERS("잔불", School.FIRE, Rarity.COMMON, "점화된 적이 쓰러지면 반경 2.5에 4 피해", "+2 피해"),
    KINDLING("장전", School.FIRE, Rarity.RARE, "화염 피해 +25%, 화염 재사용 대기 +15%", "+15% 피해"),
    RIME("시린 손끝", School.FROST, Rarity.COMMON, "냉기가 걸린 적에게 주는 모든 피해 +15%", "+10%"),
    CRYSTAL("결정화", School.FROST, Rarity.RARE, "빙결된 적에게 주는 피해 +40%", "+20%"),
    AFTERSHOCK("여진", School.EARTH, Rarity.COMMON, "땅 피해가 1초 뒤 50% 위력으로 한 번 더 들어간다", "+25%"),
    FAULT("단층", School.EARTH, Rarity.RARE, "땅 주문에 맞은 적을 0.6초 속박 (같은 적은 3초에 한 번)", "+0.3초"),
    STATIC("정전기", School.STORM, Rarity.COMMON, "같은 적을 세 번 맞힐 때마다 가까운 다른 적에게 3 피해", "+2 피해"),
    OVERLOAD("과부하", School.STORM, Rarity.RARE, "번개 재사용 대기 -25%, 대신 최대 체력 -2", "-10% 대기"),
    UMBRAL_MARK("그림자 낙인", School.VOID, Rarity.COMMON, "공허 피해가 공허 표식을 3초 건다", "+1초"),
    EVENT_HORIZON("사건의 지평", School.VOID, Rarity.RARE, "공허 표식이 붙은 적에게 주는 피해 +20% 추가", "+10%"),
    WARM_LIGHT("따뜻한 빛", School.LIGHT, Rarity.COMMON, "회복량의 30%가 3초짜리 보호막으로 남는다", "+15%"),
    OATH("수호의 맹세", School.LIGHT, Rarity.RARE, "아군을 일으키면 둘 다 4초 동안 흡수 4", "+2 흡수"),
    PHOENIX_FEATHER("불사조의 깃", School.FIRE, Rarity.EPIC, "판에 한 번, 쓰러질 때 폭발(12)하며 바로 일어난다", "한 번 더"),
    FOCUS("집중", null, Rarity.COMMON, "모든 재사용 대기 -10%", "-5%"),
    SIPHON("흡혈 마법", null, Rarity.COMMON, "주는 주문 피해의 6%만큼 회복", "+3%"),
    CHEER("응원단장", null, Rarity.COMMON, "주는 회복 +25%", "+15%"),
    SCHOLAR("학구열", null, Rarity.RARE, "전공 적성 +10", "+10"),
    GLASS_CANNON("유리 대포", null, Rarity.EPIC, "모든 피해 +35%, 대신 최대 체력 -6", "+15% 피해"),

    LEAPING_EMBER("옮겨붙는 불씨", School.FIRE, Rarity.COMMON,
            "화염 주문으로 적을 쓰러뜨리면 4블록 안의 적 하나에 불이 옮습니다. 2초에 한 번.", "점화 %s초", 3, 4, 5),
    PREHEAT("예열", School.FIRE, Rarity.RARE,
            "다른 학파 주문을 두 번 발동하면 다음 화염 주문을 더 빨리 시전합니다.", "시전 시간 −%s%%", 25, 30, 35),
    SCALDING_MIST("끓는 안개", School.FIRE, Rarity.EPIC,
            "증기 폭발이 더 멀리 퍼져 적을 최대 넷 더 휩씁니다.", "반경 %s블록", 4, 4.5f, 5),
    FIRST_FROST("첫서리", School.FROST, Rarity.COMMON,
            "냉기와 빙결이 없는 적을 얼음 주문으로 맞히면 냉기를 한 겹 더 겁니다.", "%s초에 한 번", 4, 3, 2),
    SPREADING_RIME("서리 번짐", School.FROST, Rarity.RARE,
            "얼음 주문으로 적을 얼리면 4블록 안의 다른 적에게 냉기가 한 겹씩 번집니다. 4초에 한 번.", "최대 %s마리", 2, 3, 4),
    ICE_SPLINTERS("얼음 파편", School.FROST, Rarity.EPIC,
            "내가 얼린 적이 저절로 녹으면 3블록 안의 다른 적 최대 셋을 파편이 맞힙니다. 6초에 한 번.", "피해 %s", 4, 5, 6),
    STEADY_FOOTING("버팀돌", School.EARTH, Rarity.COMMON,
            "5블록 안의 적을 땅 주문으로 맞히면 4초 동안 타격으로 인한 시전 중단을 한 번 막습니다.", "%s초에 한 번", 12, 10, 8),
    SPLIT_GROUND("갈라진 바닥", School.EARTH, Rarity.RARE,
            "균열이 일어나면 3블록 안의 다른 적도 최대 셋 피해를 입습니다.", "피해 %s", 3, 4, 5),
    BEDROCK("반석", School.EARTH, Rarity.EPIC,
            "5블록 안의 적을 땅 주문으로 맞히면 발밑에 4초 동안 보호 구역이 생깁니다. 12초에 한 번.", "반경 3블록 · 받는 피해 −%s%%", 15, 20, 25),
    LIGHTNING_STEP("번개걸음", School.STORM, Rarity.COMMON,
            "번개 주문을 발동하면 2초 동안 발이 빨라집니다. 6초에 한 번.", "이동 속도 +%s%%", 10, 15, 20),
    STRIKING_BOLT("떨어지는 번개", School.STORM, Rarity.RARE,
            "공중 감전 0.7초 뒤 같은 자리에 벼락이 떨어집니다. 반경 2블록, 최대 셋. 5초에 한 번.", "피해 %s", 4, 6, 8),
    RELAY("릴레이", School.STORM, Rarity.EPIC,
            "서로 다른 번개 주문을 연달아 쓰면 먼저 쓴 주문의 남은 대기가 줄어듭니다. 8초에 한 번.", "%s초 단축", 1.5f, 2, 2.5f),
    DARK_KNOT("검은 매듭", School.VOID, Rarity.COMMON,
            "내가 공허 표식을 붙인 적에게 받는 피해가 줄어듭니다.", "받는 피해 −%s%%", 12, 16, 20),
    TRAILING_SHADOW("그림자 꼬리", School.VOID, Rarity.RARE,
            "내 표식이 붙은 적이 쓰러지면 5블록 안의 표식 없는 적에게 표식이 옮습니다. 3초에 한 번.", "표식 %s초", 3, 4, 5),
    EMPTY_CENTER("빈틈", School.VOID, Rarity.EPIC,
            "화염 소용돌이가 터지면 범위 안의 잡몹을 중심으로 끌어당깁니다. 6초에 한 번.", "최대 %s마리", 2, 3, 4),
    RETURNING_LIGHT("돌아오는 빛", School.LIGHT, Rarity.COMMON,
            "빛 주문으로 아군의 체력을 채우면 나도 그중 일부를 회복합니다. 3초에 한 번.", "회복량의 %s%%", 25, 35, 45),
    CLEAR_BREATH("맑은 숨", School.LIGHT, Rarity.RARE,
            "빛 주문으로 해로운 효과를 지우면 정화된 아군의 발이 15% 빨라집니다.", "%s초 지속", 2, 2.5f, 3),
    RADIANT_SPREAD("번지는 빛", School.LIGHT, Rarity.EPIC,
            "체력 40% 이하인 아군을 회복시키면 5블록 안에서 체력이 가장 낮은 다른 아군도 회복합니다.",
            "회복 %s · 6초에 한 번", 3, 4, 5),
    SPARE_UNIFORM("여벌 교복", null, Rarity.COMMON,
            "전투방이나 보스방에서 처음 받는 적의 피해가 줄어듭니다.", "피해 %s 감소", 2, 3, 4),
    JOINT_PRACTICE("공동 실습", null, Rarity.RARE,
            "동료가 건 상태이상으로 협공하면 둘 다 3초 동안 보호막을 얻습니다. 8초에 한 번.", "흡수 %s", 2, 3, 4);

    public enum Rarity {
        COMMON("일반", 0xC9D1D9), RARE("희귀", 0x6FB6FF), EPIC("영웅", 0xD08BFF);

        public final String title;
        public final int color;

        Rarity(String title, int color) {
            this.title = title;
            this.color = color;
        }
    }

    public final String title;
    public final @Nullable School school;
    public final Rarity rarity;
    public final String description;
    public final String perLevel;
    private final float[] ranks;

    Boon(String title, @Nullable School school, Rarity rarity, String description, String perLevel, float... ranks) {
        this.title = title;
        this.school = school;
        this.rarity = rarity;
        this.description = description;
        this.perLevel = perLevel;
        this.ranks = ranks;
    }

    boolean hasRankValues() {
        return ranks.length > 0;
    }

    boolean canUpgrade(int level) {
        return this == PHOENIX_FEATHER ? level < 1 : !hasRankValues() || level < ranks.length;
    }

    int offerWeight() {
        return hasRankValues() && rarity == Rarity.EPIC ? 1 : 2;
    }

    float power(int level) {
        return level <= 0 ? 0 : ranks[Math.min(level, ranks.length) - 1];
    }

    String rankLabel(int level) {
        float value = power(level);
        String number = value == (int) value ? Integer.toString((int) value) : Float.toString(value);
        return perLevel.formatted(number);
    }

    public int color() {
        return school != null ? school.color : 0xE8E2D0;
    }
}
