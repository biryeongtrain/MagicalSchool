package kim.biryeong.minigame.pvp;

import net.minecraft.world.scores.TeamColor;

/** The two sides. Red starts at the west end of the arena, blue at the east end. */
public enum PvpTeam {
    RED("red", "레드", 0xFF6B5E, TeamColor.RED),
    BLUE("blue", "블루", 0x6FA0FF, TeamColor.BLUE);

    public final String id;
    public final String title;
    public final int color;
    public final TeamColor teamColor;

    PvpTeam(String id, String title, int color, TeamColor teamColor) {
        this.id = id;
        this.title = title;
        this.color = color;
        this.teamColor = teamColor;
    }

    public PvpTeam other() {
        return this == RED ? BLUE : RED;
    }
}
