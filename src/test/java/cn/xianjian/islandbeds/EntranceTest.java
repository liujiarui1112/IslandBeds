package cn.xianjian.islandbeds;

import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.Test;
import org.bukkit.Location;

final class EntranceTest {
    @Test void theQueueAndAllFourTeamsLeaveTheHostSidebarFree(){
        var slots=java.util.EnumSet.of(Ui.Panel.sidebar(null));
        assertEquals(org.bukkit.scoreboard.DisplaySlot.SIDEBAR_TEAM_WHITE,Ui.Panel.sidebar(null));
        for(Side color:Side.values()){
            var slot=Ui.Panel.sidebar(color);
            assertEquals("SIDEBAR_TEAM_"+color.color.toString().toUpperCase(java.util.Locale.ROOT),slot.name());
            assertTrue(slots.add(slot));
        }
        assertEquals(5,slots.size());
        assertFalse(slots.contains(org.bukkit.scoreboard.DisplaySlot.SIDEBAR));
    }
    @Test void twoLineTitle(){
        assertEquals("超级起床战争（测试中）\n欢迎体验",Entrance.TITLE.replaceAll("§.",""));
    }
    @Test void directionsAndBlockCenters(){
        for(int turn=-5;turn<=5;turn++){
            assertEquals(-90f,Entrance.cardinal(360*turn-71));
            assertEquals(-180f,Entrance.cardinal(360*turn+152));
        }
        var where=new Location(null,-.01,71.5,-13.999,61,15);
        var c=Entrance.centered(where);
        assertEquals(-.5,c.getX());assertEquals(-13.5,c.getZ());assertEquals(71.5,c.getY());assertEquals(61,c.getYaw());
        assertEquals(-.01,where.getX());
    }

}
