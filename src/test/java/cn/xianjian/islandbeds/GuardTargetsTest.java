package cn.xianjian.islandbeds;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

final class GuardTargetsTest {
    @Test void zoneStatsUseTheConfiguredBaseExactlyOnce(){
        assertEquals(90,GuardZone.HOME.seconds);
        assertEquals(60,GuardZone.PUBLIC.seconds);
        assertEquals(30,GuardZone.ENEMY.seconds);
        assertEquals(.935,GuardZone.HOME.damage(.85),1e-12);
        assertEquals(.85,GuardZone.PUBLIC.damage(.85),1e-12);
        assertEquals(.765,GuardZone.ENEMY.damage(.85),1e-12);
        assertEquals(.55,GuardZone.HOME.damage(.5),1e-12);
        assertEquals(.45,GuardZone.ENEMY.damage(.5),1e-12);
        assertTrue(GuardZone.HOME.describe(.85).endsWith("93.5%"));
        assertTrue(GuardZone.PUBLIC.describe(.85).endsWith("85%"));
        assertTrue(GuardZone.ENEMY.describe(.85).endsWith("76.5%"));
    }
    @Test void withoutRivalsKeepsOriginalNearestPlayerAndRetaliation(){
        var scan=new GuardTargets<String>();
        assertNull(scan.preferred());
        scan.player("outside",18*18);
        assertNull(scan.preferred());
        scan.player("far",17*17);
        scan.player("nearest",9*9);
        scan.player("last",12*12);
        assertEquals("nearest",scan.preferred());
        assertTrue(scan.allows("far",true));
        assertFalse(scan.allows("ally",false));
        assertFalse(scan.allows("unregistered",false));
    }
    @Test void closeEnemyPlayerWinsEvenAgainstAnAdjacentGolem(){
        var scan=new GuardTargets<String>();
        scan.golem("golem",1);
        scan.player("edge",64);
        assertEquals("edge",scan.preferred());
        assertFalse(scan.allows("golem",false));
        scan.player("nearer",5);
        assertEquals("nearer",scan.preferred());
        assertTrue(scan.allows("nearer",true));
        assertFalse(scan.allows("edge",true));
    }
    @Test void onlyTheNearestGolemWinsAgainstMoreDistantPlayers(){
        var scan=new GuardTargets<String>();
        scan.player("outside",Math.nextUp(64.0));
        scan.golem("far",16*16);
        scan.golem("nearer",8*8);
        scan.golem("last",10*10);
        assertEquals("nearer",scan.preferred());
        assertFalse(scan.allows("outside",true));
        assertTrue(scan.allows("nearer",false));
        assertFalse(scan.allows("far",false));
    }
    @Test void opposingGolemsFightEvenWithoutPlayersAndRespectTheRangeLimit(){
        var scan=new GuardTargets<String>();
        scan.golem("outside",18*18);
        assertNull(scan.preferred());
        scan.golem("inside",Math.nextDown(18.0*18));
        assertEquals("inside",scan.preferred());
        assertTrue(scan.allows("inside",false));
    }
}
