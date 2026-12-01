package kim.biryeong.minigame.exam;

/** What waits behind a door. Shown on the door labels and the room banner. */
public enum RoomType {
    COMBAT("전투", "적 무리 2파 · 보상: 각인", 0xFF8A65, true),
    ELITE("정예", "정예 1 + 호위 · 보상: 희귀 각인", 0xE05A5A, true),
    TREASURE("보물", "전투 없음 · 보상: 각인", 0xF4D58D, false),
    LIBRARY("서고", "짧은 전투 · 보상: 새 주문", 0x7FB2E5, true),
    TRAINING("적성 수련", "짧은 전투 · 보상: 분파 적성 +15", 0x8EE29A, true),
    REST("휴식", "전투 없음 · 회복, 영혼 부활, 결계 +3", 0xC9A0FF, false),
    BOSS("보스방", "보스전", 0xFFD36B, true);

    public final String title;
    public final String hint;
    public final int color;
    public final boolean fight;

    RoomType(String title, String hint, int color, boolean fight) {
        this.title = title;
        this.hint = hint;
        this.color = color;
        this.fight = fight;
    }

    /** Fights in these rooms are one short wave instead of two. */
    public boolean shortFight() {
        return this == LIBRARY || this == TRAINING;
    }
}
