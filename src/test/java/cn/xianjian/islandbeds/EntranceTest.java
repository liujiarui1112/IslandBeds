package cn.xianjian.islandbeds;

import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.Test;
import org.bukkit.Location;

final class EntranceTest {
    @Test void compactBoardReservesTwoVisibleExitRows(){
        String[] body=new String[13];
        for(int i=0;i<body.length;i++)body[i]="row "+i;
        var live=Ui.roundLines(false,body);
        assertEquals(15,live.length);
        assertEquals("row 12",live[12]);
        assertEquals("/bw lobby",live[13].replaceAll("§.",""));
        assertEquals("返回大厅即退赛",live[14].replaceAll("§.",""));
        assertThrows(IllegalArgumentException.class,()->Ui.roundLines(false,new String[14]));
    }
    @Test void endingStillShowsHowToReturnWithoutCallingItForfeit(){
        var rows=Ui.roundLines(true,"本局已结束");
        assertEquals(3,rows.length);
        assertEquals("/bw lobby",rows[1].replaceAll("§.",""));
        assertEquals("返回大厅",rows[2].replaceAll("§.",""));
    }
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
