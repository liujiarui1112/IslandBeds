package cn.xianjian.islandbeds;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

final class KillLootTest {
    @Test void guaranteedFirstUnitAndSmallRemainders() {
        int[][] rows={{0,0,0},{1,1,0},{2,1,0},{3,1,1},{4,2,1},{5,2,1},{6,2,1},
                      {7,3,1},{8,3,2},{9,4,2},{10,4,2},{11,4,2},{12,5,2}};
        for(int[] row:rows)assertEquals(new KillLoot.Split(row[1],row[2]),KillLoot.split(row[0]),"n="+row[0]);
    }

    @Test void awardAndVaultRoundFromTheOriginalAmount() {
        assertEquals(new KillLoot.Split(26,13),KillLoot.split(64));
        assertEquals(new KillLoot.Split(51,26),KillLoot.split(128));
        assertEquals(new KillLoot.Split(77,38),KillLoot.split(192));
        assertEquals(new KillLoot.Split(160,80),KillLoot.split(401));
        assertEquals(new KillLoot.Split(922,461),KillLoot.split(2304));
        assertEquals(new KillLoot.Split(858993459,429496729),KillLoot.split(Integer.MAX_VALUE));
    }

    @Test void everyInventoryAmountConservesResourcesAndFavoursKiller() {
        // 36 storage slots, offhand and cursor, including a completely full inventory.
        for(int n=1;n<=38*64;n++) {
            var parts=KillLoot.split(n);
            assertEquals(Math.max(1,Math.round(n*0.4)),parts.killer());
            assertEquals(Math.round(n*0.2),parts.vault());
            assertTrue(parts.killer()>=parts.vault());
            assertTrue(parts.killer()+parts.vault()<=n);
        }
        assertThrows(IllegalArgumentException.class,()->KillLoot.split(-1));
    }
}
