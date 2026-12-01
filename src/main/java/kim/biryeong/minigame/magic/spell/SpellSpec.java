package kim.biryeong.minigame.magic.spell;

/**
 * The numbers of every spell, without any game objects, so the catalogue can be checked by unit tests.
 * {@link Spells} turns each entry into a registered sigil skill with its effect.
 *
 * <p>The schools differ by how they cast: fire is slow (26 ticks or more) and hits hard, storm is quick
 * (16 ticks or less) and hits many targets lightly. Values are a starting point before playtests.
 * {@code tools/vfx/gen_sprites.py} keeps a copy of the ids, schools, names and tiers.
 */
public enum SpellSpec {
    IGNIS("ignis", "이그니스", School.FIRE, 1, 26, 0, 80, 1.5f, "화염구를 쏘아 닿는 곳에서 폭발시킨다."),
    FLAMMA("flamma", "플람마", School.FIRE, 2, 36, 0, 120, 1.7f, "빠른 화염창 한 자루. 맞은 적을 불태운다."),
    PHOENIX("phoenix", "포이닉스", School.FIRE, 3, 48, 0, 200, 2.1f, "불사조가 날아가 크게 폭발하며 적을 밀어낸다."),
    SOL("sol", "솔", School.FIRE, 4, 70, 0, 400, 2.6f, "작은 태양을 떨어뜨린다. 직격은 치명적이다."),

    GLACIES("glacies", "글라시에스", School.FROST, 1, 20, 0, 60, 1.35f, "얼음창 세 발. 맞을 때마다 냉기가 쌓인다."),
    FRIGOR("frigor", "프리고르", School.FROST, 2, 22, 0, 140, 1.5f, "적을 쫓는 서리 구체. 동상과 냉기 2중첩."),
    NIVIS("nivis", "니비스", School.FROST, 3, 30, 0, 240, 1.9f, "조준한 땅에 5초 동안 눈보라를 일으킨다."),
    HIEMS("hiems", "히엠스", School.FROST, 4, 40, 0, 440, 2.3f, "주변을 3초 동안 얼리고, 풀릴 때 산산조각 낸다."),

    TERRA("terra", "테라", School.EARTH, 1, 24, 0, 100, 1.9f, "앞으로 12블록 땅을 갈라 가시를 솟게 한다."),
    SAXUM("saxum", "사숨", School.EARTH, 2, 30, 0, 160, 2.1f, "바라보는 땅에 바위 셋을 떨어뜨린다."),
    MONS("mons", "몬스", School.EARTH, 3, 34, 0, 240, 2.4f, "발밑에서 바깥으로 퍼지는 대지의 고리."),
    TERRA_MOTUS("terra_motus", "테라 모투스", School.EARTH, 4, 44, 0, 480, 2.8f, "앞쪽 넓은 땅을 2초 동안 흔들고 터뜨린다."),

    SCINTILLA("scintilla", "스킨틸라", School.STORM, 1, 6, 0, 30, 1.1f, "앞쪽 가까운 적 둘에게 전격을 튀긴다."),
    FULGUR("fulgur", "풀구르", School.STORM, 2, 14, 0, 50, 1.25f, "조준한 적에게 번개가 꽂히고 주변으로 옮겨 붙는다."),
    TONITRUS("tonitrus", "토니트루스", School.STORM, 3, 12, 0, 180, 1.5f, "조준한 곳에 3초 동안 낙뢰가 쏟아진다."),
    VOLTURNA("volturna", "볼투르나", School.STORM, 4, 16, 0, 280, 1.8f, "앞으로 나아가며 주변을 지지는 뇌운구."),

    UMBRA("umbra", "움브라", School.VOID, 1, 8, 0, 120, 1.2f, "바라보는 방향으로 최대 7블록 순간이동한다."),
    NOX("nox", "녹스", School.VOID, 2, 34, 0, 160, 1.7f, "느린 공허 구체가 멈춘 자리에서 적을 끌어당기다 붕괴한다."),
    VINCULUM("vinculum", "비쿨룸", School.VOID, 3, 24, 0, 240, 1.9f, "공허 사슬로 적을 끌어와 묶는다."),
    ABYSSUS("abyssus", "아비수스", School.VOID, 4, 40, 0, 480, 2.4f, "심연을 열어 적을 띄우고 침묵시킨 뒤 붕괴시킨다."),

    SANATIO("sanatio", "사나티오", School.LIGHT, 1, 16, 0, 100, 1.2f, "조준한 아군을, 없으면 자신을 치유한다."),
    AEGIS("aegis", "아에기스", School.LIGHT, 2, 20, 0, 280, 1.6f, "자신과 주변 아군에게 보호막을 씌운다."),
    SANCTUARIUM("sanctuarium", "상투아리움", School.LIGHT, 3, 26, 0, 400, 2.0f, "발밑에 성역을 펼쳐 아군을 치유하고 정화한다."),
    LUX("lux", "룩스", School.LIGHT, 4, 30, 20, 140, 2.2f, "빛줄기를 1초 동안 유지한다. 적은 태우고 아군은 치유한다."),

    CINERES("cineres", "키네레스", School.FIRE, 2, 32, 0, 140, 1.7f, true,
            "8블록 앞까지 불길을 깐다. 밟은 적 최대 넷에게 불이 붙는다."),
    FORNAX("fornax", "포르낙스", School.FIRE, 3, 45, 0, 220, 2.1f, true,
            "적에게 화인을 새긴다. 1초 뒤 폭발해 주변 적도 불태운다."),
    GELU("gelu", "겔루", School.FROST, 2, 22, 0, 120, 1.5f, true,
            "부채꼴로 얼음 파편을 뿌린다. 맞은 적에게 냉기 2중첩."),
    SPECULUM("speculum", "스페쿨룸", School.FROST, 3, 32, 0, 230, 1.9f, true,
            "한 적의 냉기를 주변 적에게도 건다. 냉기가 없으면 그 적에게 2중첩."),
    VALLUM("vallum", "발룸", School.EARTH, 2, 28, 0, 160, 2.1f, true,
            "돌 방책을 세운다. 통과한 적에게 피해를 주고 잠시 발을 묶는다."),
    PRAESIDIUM("praesidium", "프라이시디움", School.EARTH, 3, 36, 0, 260, 2.4f, true,
            "5초 동안 돌 결계를 펼친다. 들어선 아군 최대 넷에게 보호막을 씌운다."),
    ARCUS("arcus", "아르쿠스", School.STORM, 2, 10, 0, 70, 1.25f, true,
            "전격이 일직선으로 뻗는다. 벽 앞까지 적을 최대 넷 꿰뚫는다."),
    FULMEN("fulmen", "풀멘", School.STORM, 3, 16, 0, 185, 1.5f, true,
            "발이 묶이거나 뜬 적부터 노린다. 잠시 뒤 발밑에 번개가 친다."),
    LACUNA("lacuna", "라쿠나", School.VOID, 2, 20, 0, 125, 1.7f, true,
            "조준한 적과 그 옆의 적 하나에게 3초간 공허 표식을 건다."),
    SILENTIUM("silentium", "실렌티움", School.VOID, 3, 30, 0, 210, 1.9f, true,
            "적에게 피해를 주고 시전을 끊는다. 보스는 피해만 입는다."),
    LUMEN("lumen", "루멘", School.LIGHT, 2, 18, 0, 120, 1.6f, true,
            "조준한 아군을 정화하고 치유한다. 대상이 없으면 자신에게 쓴다."),
    LUCERNA("lucerna", "루케르나", School.LIGHT, 3, 26, 0, 260, 2.0f, true,
            "빛길을 열어 자신과 길 위의 아군을 치유하고 보호막을 씌운다.");

    public final String path;
    public final String title;
    public final School school;
    public final int tier;
    /** Ticks the circle takes to form; the spell leaves it on the last of these ticks. */
    public final int castTicks;
    /** Ticks the caster keeps casting after the release, 0 for fire-and-forget spells. */
    public final int channelTicks;
    public final int cooldownTicks;
    /** Diameter of the circle in blocks. */
    public final float circleSize;
    public final String description;
    public final boolean examAndPractice;

    SpellSpec(String path, String title, School school, int tier, int castTicks, int channelTicks, int cooldownTicks,
              float circleSize, String description) {
        this(path, title, school, tier, castTicks, channelTicks, cooldownTicks, circleSize, false, description);
    }

    SpellSpec(String path, String title, School school, int tier, int castTicks, int channelTicks, int cooldownTicks,
              float circleSize, boolean examAndPractice, String description) {
        this.path = path;
        this.title = title;
        this.school = school;
        this.tier = tier;
        this.castTicks = castTicks;
        this.channelTicks = channelTicks;
        this.cooldownTicks = cooldownTicks;
        this.circleSize = circleSize;
        this.description = description;
        this.examAndPractice = examAndPractice;
    }

    /** Aptitude this spell takes from its school when equipped. */
    public int cost() {
        return School.cost(tier);
    }

    /** Extra rings around the circle: none below tier 3, one at tier 3, two at tier 4. */
    public int halos() {
        return Math.max(0, tier - 2);
    }

    public static SpellSpec byPath(String path) {
        for (SpellSpec spec : values()) {
            if (spec.path.equals(path)) {
                return spec;
            }
        }
        return null;
    }
}
