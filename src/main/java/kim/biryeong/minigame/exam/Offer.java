package kim.biryeong.minigame.exam;

import java.util.List;
import java.util.function.IntConsumer;
import org.jspecify.annotations.Nullable;

/**
 * A choice waiting for one player: a major, a boon, a spell or a school to train. Shown as cards in
 * {@link CardScreen}; without the resource pack, as chat lines answered with {@code /시험 고르기 <번호>}.
 * {@link #choose} runs once; -1 means "skip" or the time ran out.
 */
public final class Offer {
    public enum Kind {
        MAJOR("전공을 고르세요", "이번 시험의 주 분파. 적성 40으로 시작합니다"),
        MINOR("부전공을 고르세요", "두 번째 분파. 적성 20으로 시작합니다"),
        BOON("각인을 고르세요", "같은 각인을 다시 고르면 한 단계 오릅니다"),
        SPELL("서고: 새 주문", "얻은 주문은 마법서에서 장착할 수 있습니다"),
        TRAINING("적성 수련", "고른 분파의 적성이 15 오릅니다");

        public final String title;
        public final String subtitle;

        Kind(String title, String subtitle) {
            this.title = title;
            this.subtitle = subtitle;
        }
    }

    /** One card: {@code icon} is a HUD model name (an emblem or a school sigil). */
    public record Card(String title, String tag, String description, String extra, int color, String icon, int tagColor) {
    }

    record Selection(Kind kind, List<Card> cards, IntConsumer apply) {}

    record Progress(int step, int total) {
        String label() {
            return "합류 준비 " + step + "/" + total;
        }
    }

    public final Kind kind;
    public final List<Card> cards;
    public final int deadline;
    public final boolean skippable;
    final @Nullable Progress progress;
    private @Nullable IntConsumer choose;

    Offer(Kind kind, List<Card> cards, int deadline, boolean skippable, IntConsumer choose) {
        this(kind, cards, deadline, skippable, null, choose);
    }

    Offer(Kind kind, List<Card> cards, int deadline, boolean skippable, @Nullable Progress progress, IntConsumer choose) {
        this.kind = kind;
        this.cards = List.copyOf(cards);
        this.deadline = deadline;
        this.skippable = skippable;
        this.progress = progress;
        this.choose = choose;
    }

    public boolean open() {
        return choose != null;
    }

    /** Takes card {@code index} (-1: none). Ignored after the first call. */
    public void choose(int index) {
        IntConsumer action = choose;
        if (action != null) {
            choose = null;
            action.accept(index >= 0 && index < cards.size() ? index : -1);
        }
    }
}
