package cn.xianjian.islandbeds;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static org.bukkit.GameMode.*;
import static cn.xianjian.islandbeds.Match.Phase.*;

final class ModeTest {
    @Test void survivalCorrectionOnlyWithinAnActiveSession(){
        assertNull(Match.expectedMode(WAITING,false,false));
        assertNull(Match.expectedMode(CLOSED,false,false));
        assertEquals(SURVIVAL,Match.expectedMode(RUNNING,false,false));
        assertEquals(SURVIVAL,Match.expectedMode(FINISHED,false,false));
    }
    @Test void respawnAndGhostActivitiesUseTheirDesignatedModes(){
        assertEquals(SPECTATOR,Match.expectedMode(RUNNING,false,true));
        assertEquals(ADVENTURE,Match.expectedMode(RUNNING,true,false));
        assertEquals(SPECTATOR,Match.expectedMode(FINISHED,true,false));
        assertEquals(SPECTATOR,Match.expectedMode(FINISHED,false,true));
    }
}
