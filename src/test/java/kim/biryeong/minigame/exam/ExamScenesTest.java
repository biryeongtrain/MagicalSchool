package kim.biryeong.minigame.exam;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import kim.biryeong.minigamelib.cinematic.CinematicData;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

class ExamScenesTest {
    @Test
    void theBriefingFitsTheBriefingPhase() {
        int end = ExamScenes.estimate(ExamScenes.BRIEFING_START, ExamScenes.briefingLines(), ExamScenes.BRIEFING_HOLD);
        assertTrue(end + 10 <= ExamRules.BRIEFING_TICKS, "the briefing scene ends at about " + end + " ticks");
    }

    @Test
    void theBriefingCameraMovesInOneContinuousShot() {
        var dimension = ResourceKey.create(Registries.DIMENSION, Identifier.withDefaultNamespace("overworld"));
        var briefing = ExamScenes.briefing(dimension, Vec3.ZERO, ExamScenes.briefingLines());
        assertEquals(1, briefing.scene().cameras().size());
        assertTrue(briefing.scene().duration() + 10 <= ExamRules.BRIEFING_TICKS);

        var frames = briefing.cameras().get(briefing.scene().cameras().getFirst().track()).keyframes();
        Vec3 face = new Vec3(0, 1.55, 0);
        var last = frames.getLast();
        Vec3 previous = new Vec3(frames.getFirst().x(), frames.getFirst().y(), frames.getFirst().z());
        double firstStep = 0;
        double fastestStep = 0;
        double finalStep = 0;
        for (int tick = 1; tick <= last.tick(); tick++) {
            var frame = CinematicData.sample(frames, tick);
            var position = new Vec3(frame.x(), frame.y(), frame.z());
            double step = position.distanceTo(previous);
            assertTrue(step < 0.10 && position.z < previous.z, "camera jump or stall at tick " + tick);
            assertTrue(face.subtract(position).normalize().dot(Vec3.directionFromRotation(frame.pitch(), frame.yaw())) > 0.9999,
                    "camera drifted away from Andlist at tick " + tick);
            if (tick == 1) {
                firstStep = step;
            }
            fastestStep = Math.max(fastestStep, step);
            finalStep = step;
            previous = position;
        }
        assertTrue(firstStep < fastestStep / 10 && finalStep < fastestStep / 10);
        assertEquals(last, CinematicData.sample(frames, last.tick() + 10));
    }

    @Test
    void bossIntrosAreShortAndGiveAdvice() {
        var dimension = ResourceKey.create(Registries.DIMENSION, Identifier.withDefaultNamespace("overworld"));
        for (int act = 0; act < RunMap.ACTS; act++) {
            List<ExamScenes.Line> lines = ExamScenes.bossLines(act);
            assertFalse(lines.isEmpty());
            var scene = ExamScenes.bossIntro(act, dimension, Vec3.ZERO, new Vec3(0, 0, 20), lines).scene();
            var fade = scene.cues().stream().filter(cue -> cue.type() == CinematicData.CueType.MARKER
                    && ExamScenes.BOSS_RETURN_FADE.equals(cue.id())).findFirst().orElseThrow();
            assertTrue(fade.tick() >= scene.dialogues().getLast().end(), "fade starts before the boss advice ends");
            assertEquals(ExamScenes.BOSS_FADE_TO_BLACK + 1, scene.duration() - fade.tick());
            int duration = scene.duration() + ExamScenes.BOSS_RETURN_HOLD + ExamScenes.BOSS_FADE_FROM_BLACK;
            assertTrue(duration <= 20 * 11, "act " + act + " intro takes " + duration + " ticks");
            for (ExamScenes.Line line : lines) {
                assertFalse(line.waits(), "a boss intro has many viewers: no line may wait for input");
            }
        }
        assertEquals(1, ExamScenes.bossLines(0).size());
        String ardenHint = ExamScenes.bossLines(0).getFirst().text();
        assertTrue(ardenHint.contains("보호마법") && ardenHint.contains("찾아봐"));
    }

    @Test
    void theCeremonyFlowsFromTheSkyToThePresident() {
        List<ExamScenes.Line> lines = ExamScenes.ceremonyLines();
        for (ExamScenes.Line line : lines) {
            assertFalse(line.waits(), "everyone watches the ceremony together: no line may wait for input");
        }
        // The narration has to be over before the hall shot starts, and every shot needs room to move.
        int narration = ExamScenes.estimate(ExamScenes.CEREMONY_NARRATION_START, List.of(ExamScenes.CEREMONY_NARRATION),
                ExamScenes.CEREMONY_NARRATION_HOLD);
        assertTrue(narration <= ExamScenes.CEREMONY_HALL + 6, "the narration runs into the hall shot: " + narration);
        assertTrue(ExamScenes.CEREMONY_HALL + 48 < ExamScenes.CEREMONY_HER);
        int previous = ExamScenes.CEREMONY_HER;
        for (int i = 1; i < lines.size(); i++) {
            int start = ExamScenes.lineStart(ExamScenes.CEREMONY_HER, lines, i, ExamScenes.CEREMONY_HOLD);
            assertTrue(start - previous >= 40, "line " + i + " starts " + (start - previous) + " ticks after the one before");
            previous = start;
        }
        int length = ExamScenes.ceremonyLength(lines);
        assertTrue(length - previous >= 40 && length <= 20 * 45, "the ceremony lasts " + length + " ticks");
    }

    @Test
    void victoryLineCompletesAutomaticallyBeforeResults() {
        var lines = ExamScenes.victoryLines();
        assertEquals(1, lines.size());
        assertFalse(lines.getFirst().waits());
        assertTrue(ExamScenes.estimate(ExamScenes.VICTORY_START, lines, ExamScenes.VICTORY_HOLD)
                < ExamScenes.VICTORY_TICKS);
    }

    @Test
    void chatDropsMiniMessageTags() {
        assertEquals("친구가 얼린 적을 불로 치면 증기 폭발이야", ExamScenes.plain("친구가 얼린 적을 불로 치면 <b>증기 폭발</b>이야"));
        assertEquals(Boss.ARDEN, ExamScenes.plain("<#ff6a5a>" + Boss.ARDEN + "</#ff6a5a>"));
    }
}
