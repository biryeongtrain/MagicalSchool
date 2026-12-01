package kim.biryeong.minigame.exam;

/**
 * Numbers of the exam prototype in one place. All of them are starting points for playtests (design doc,
 * appendix A), not tuned values.
 */
public final class ExamRules {
    static final int SCALING_BASELINE = 20;
    public static final int ENEMY_DAMAGE_WINDOW_TICKS = 6;
    public static final float ENEMY_DAMAGE_WINDOW_FRACTION = .55f;
    public static final int MAJOR_APTITUDE = 40;
    public static final int MINOR_APTITUDE = 20;
    public static final int TRAINING_APTITUDE = 15;
    public static final int SCHOLAR_APTITUDE = 10;

    /** The briefing scene (about 12 s, see ExamScenes) plays inside this. */
    public static final int BRIEFING_TICKS = 20 * 14;
    public static final int PICK_TICKS = 20 * 20;
    public static final int VOTE_TICKS = 20 * 12;
    public static final int INTERMISSION_TICKS = 20 * 10;
    public static final int RESULTS_TICKS = 20 * 25;
    /** Rooms in each act before its boss (the doors only ever show the next one). */
    public static final int ROOMS_PER_ACT = 8;
    /** The bell ends runs that have not cleared all three acts. */
    public static final int TIME_LIMIT_TICKS = 20 * 60 * 48;
    public static final int TARGET_TICKS = 20 * 60 * 40;

    static String actName(int act) {
        return switch (act) {
            case 0 -> "금서 서고";
            case 1 -> "천문탑";
            case 2 -> "서리 정원";
            default -> throw new IllegalArgumentException("Unknown act " + act);
        };
    }

    public static final int DOWN_TICKS = 20 * 20;
    public static final int REVIVE_TICKS = 60;
    /** A squad of one has nobody to revive them: they get back up alone after this, for one ward. */
    public static final int SOLO_RISE_TICKS = 100;
    /** Untouchable for this long after getting up. */
    public static final int RISE_GRACE_TICKS = 40;
    public static final int REVIVE_TICKS_LIGHT = 30;
    public static final double REVIVE_RANGE = 2.2;
    public static final float REVIVE_HEALTH = 0.4f;

    /** Everyone in the school is ready: the exam leaves after this. */
    public static final int READY_ALL_TICKS = 20 * 10;

    private ExamRules() {
    }

    /** Shared ward: everyone's life. */
    public static int startWard(int players) {
        return players + 5;
    }

    /**
     * Resistance amplifier for players in tiny squads (-1 for none): a squad of one has nobody to share the foes' attention or
     * revive them, so it takes 40% less damage; a pair takes 20% less.
     */
    public static int smallSquadResistance(int squadSize) {
        return squadSize <= 1 ? 1 : squadSize == 2 ? 0 : -1;
    }

    private static double partyProgress(int players) {
        double progress = (Math.max(1, players) - 1d) / (SCALING_BASELINE - 1);
        // Continue past the original raid size with diminishing growth in damage and simultaneous enemies.
        return progress <= 1 ? progress : 1 + Math.log(progress);
    }

    static int packPopulation(int players) {
        if (players <= SCALING_BASELINE) {
            return Math.max(1, players);
        }
        return 1 + (int) (partyProgress(players) * (SCALING_BASELINE - 1));
    }

    /** Individual foe health, relative to the old solo baseline for the floor. */
    public static float foeHealth(int squadSize, int act) {
        float solo = .52f * (act == 0 ? 1.5f : 2.1f);
        return solo * (1 + .42f * (float) Math.sqrt(partyProgress(squadSize)));
    }

    public static float foeAttack(int players) {
        return 1 + .24f * (float) partyProgress(players);
    }

    public static float bossAttack(int players) {
        return 1 + .18f * (float) partyProgress(players);
    }

    /** Short fights gain extra packs less often than combat and elite rooms. */
    public static int waveCount(int squadSize, boolean shortFight) {
        int extraPlayers = Math.max(1, squadSize) - 1;
        return shortFight ? 1 + extraPlayers / 9 : 2 + extraPlayers / 6;
    }

    /** Foes in one wave of a squad room. */
    public static int waveSize(int squadSize, int act, boolean shortFight) {
        float base = (4 + packPopulation(squadSize) / 2) * (act == 0 ? 1 : 1.25f);
        return Math.max(3, Math.round(shortFight ? base * 0.7f : base));
    }

    /** Effective health of an act boss for {@code players} (it takes proportionally more damage per hit). */
    public static float bossHealth(int players, int act) {
        return (float) (650 * Math.pow(Math.max(1, players), .84) * (1 + .4 * act));
    }

    /** "1 : 23" style clock. */
    public static String clock(int ticks) {
        int seconds = Math.max(0, (ticks + 19) / 20);
        return seconds / 60 + ":" + String.format("%02d", seconds % 60);
    }

    /** The grade on the results screen, from the ward left and whether the exam was passed. */
    public static String grade(boolean passed, int wardLeft, int wardStart, int ticks) {
        if (!passed) {
            return wardLeft <= 0 ? "F" : "D";
        }
        float ratio = wardStart <= 0 ? 0 : wardLeft / (float) wardStart;
        boolean fast = ticks <= TARGET_TICKS;
        if (ratio >= 0.8f && fast) {
            return "A+";
        }
        if (ratio >= 0.6f) {
            return "A";
        }
        if (ratio >= 0.35f) {
            return "B";
        }
        return "C";
    }
}
