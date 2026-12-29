package cn.xianjian.islandbeds;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

final class KillLootTest {
    @Test void guaranteedFirstUnitAndSmallRemainders() {
        int[][] rows={{0,0,0},{1,1,0},{2,1,0},{3,2,1},{4,2,1},{5,3,1},{6,3,1},
                      {7,4,1},{8,4,2},{9,5,2},{10,5,2},{11,6,2},{12,6,2}};
        for(int[] row:rows)assertEquals(new KillLoot.Split(row[1],row[2]),KillLoot.split(row[0]),"n="+row[0]);
    }

    @Test void awardAndVaultRoundFromTheOriginalAmount() {
        assertEquals(new KillLoot.Split(32,13),KillLoot.split(64));
        assertEquals(new KillLoot.Split(64,26),KillLoot.split(128));
        assertEquals(new KillLoot.Split(96,38),KillLoot.split(192));
        assertEquals(new KillLoot.Split(201,80),KillLoot.split(401));
        assertEquals(new KillLoot.Split(1152,461),KillLoot.split(2304));
        assertEquals(new KillLoot.Split(1073741824,429496729),KillLoot.split(Integer.MAX_VALUE));
    }

    @Test void onlyRemainderIsLostEvenIfBothRoundedSharesGoUp() {
        for(int tens=0;tens<=243;tens++){
            int n=10*tens;
            var even=KillLoot.split(n);
            assertEquals(3*tens,n-even.killer()-even.vault());
            var odd=KillLoot.split(n+3);
            assertEquals(3*tens,n+3-odd.killer()-odd.vault());
        }
    }

    @Test void everyInventoryAmountConservesResourcesAndFavoursKiller() {
        // 36 storage slots, offhand and cursor, including a completely full inventory.
        for(int n=1;n<=38*64;n++) {
            var parts=KillLoot.split(n);
            assertEquals(Math.round(n*0.5),parts.killer());
            assertEquals(Math.round(n*0.2),parts.vault());
            assertTrue(parts.killer()>=parts.vault());
            assertTrue(parts.killer()+parts.vault()<=n);
        }
        assertThrows(IllegalArgumentException.class,()->KillLoot.split(-1));
    }
}
