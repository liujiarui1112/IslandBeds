package cn.xianjian.islandbeds;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

final class TeamVaultTest {
    @Test void storageExcludesExactlyTheTopRow(){
        assertEquals(54,TeamVault.SIZE);
        assertEquals(45,TeamVault.CAPACITY);
        for(int slot=-1;slot<90;slot++)assertEquals(slot>=0&&slot<9,TeamVault.header(slot));
    }
    @Test void absentPagesStayBlankAndNeverWrap(){
        for(int total:new int[]{1,2,3,45,46,91,250})for(int i=0;i<total;i++){
            assertEquals(i==0?-1:i-1,TeamVault.destination(i,0,total));
            for(int slot=1;slot<8;slot++)assertEquals(-1,TeamVault.destination(i,slot,total));
            assertEquals(i+1==total?-1:i+1,TeamVault.destination(i,8,total));
        }
    }
}
