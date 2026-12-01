package kim.biryeong.minigame.exam;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.util.List;
import org.junit.jupiter.api.Test;

class ExamAdmissionsTest {
    private static final List<ExamAdmissions.Reward> HISTORY = List.of(
            ExamAdmissions.Reward.BOON, ExamAdmissions.Reward.SPELL, ExamAdmissions.Reward.BOON, ExamAdmissions.Reward.TRAINING,
            ExamAdmissions.Reward.BOON, ExamAdmissions.Reward.ELITE_BOON, ExamAdmissions.Reward.SPELL, ExamAdmissions.Reward.BOON);

    @Test
    void roundsUpSeventyFivePercentAndCapsTheRunTotal() {
        assertEquals(0, ExamAdmissions.sample(List.of(), 6).size());
        assertEquals(1, ExamAdmissions.sample(HISTORY.subList(0, 1), 6).size());
        assertEquals(3, ExamAdmissions.sample(HISTORY.subList(0, 4), 6).size());
        assertEquals(6, ExamAdmissions.sample(HISTORY, 6).size());
        assertEquals(2, ExamAdmissions.sample(HISTORY, 2).size());
        assertEquals(0, ExamAdmissions.sample(HISTORY, 0).size());
    }

    @Test
    void samplesTheWholeHistoryInOrderAndKeepsTheRewardTypes() {
        assertEquals(List.of(ExamAdmissions.Reward.BOON, ExamAdmissions.Reward.BOON, ExamAdmissions.Reward.TRAINING,
                ExamAdmissions.Reward.BOON, ExamAdmissions.Reward.SPELL, ExamAdmissions.Reward.BOON),
                ExamAdmissions.sample(HISTORY, 6));
        assertEquals(ExamAdmissions.Reward.ELITE_BOON, ExamAdmissions.Reward.forRoom(RoomType.ELITE));
        assertEquals(ExamAdmissions.Reward.SPELL, ExamAdmissions.Reward.forRoom(RoomType.LIBRARY));
        assertEquals(ExamAdmissions.Reward.TRAINING, ExamAdmissions.Reward.forRoom(RoomType.TRAINING));
        assertNull(ExamAdmissions.Reward.forRoom(RoomType.REST));
    }
}
