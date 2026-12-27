package cn.xianjian.islandbeds;

import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class DuelTest {
    record Cell(int x,int z){}
    @Test void centreAndDiametersAreExact(){
        Set<Cell> ring=new HashSet<>();
        DuelArena.tiles((x,z)->assertTrue(ring.add(new Cell(x,z))));
        assertEquals(948,ring.size());
        for(var cell:ring){
            assertTrue(ring.contains(new Cell(-1-cell.x,cell.z)));
            assertTrue(ring.contains(new Cell(cell.z,cell.x)));
            double r=Math.hypot(cell.x+.5,cell.z+.5);
            assertTrue(r>=10&&r<20);
        }
        for(int x=-23;x<=23;x++){
            boolean bank=x>=-20&&x< -10||x>=10&&x<20;
            assertEquals(bank,DuelArena.tile(x,0));assertEquals(bank,DuelArena.tile(0,x));
        }
        assertFalse(DuelArena.tile(Integer.MAX_VALUE,0));
    }
    @Test void aSingleUnbrokenRingWithSafeStarts(){
        var todo=new ArrayDeque<Cell>();var seen=new HashSet<Cell>();
        todo.add(new Cell(15,0));
        while(!todo.isEmpty()){
            var cell=todo.removeFirst();
            if(!DuelArena.tile(cell.x,cell.z)||!seen.add(cell))continue;
            for(int dir:new int[]{1,-1}){
                todo.add(new Cell(cell.x+dir,cell.z));todo.add(new Cell(cell.x,cell.z+dir));
            }
        }
        assertEquals(948,seen.size());assertTrue(seen.contains(new Cell(-15,0)));
        assertEquals(15.0,DuelArena.START);
        for(int x:new int[]{-15,15})for(int dx=-3;dx<=2;dx++)for(int dz=-3;dz<=2;dz++)
            assertTrue(seen.contains(new Cell(x+dx,dz)));
    }
    @Test void alwaysAboveConstructionAndQueue(){
        assertEquals(128,DuelArena.height(100,110));
        assertEquals(168,DuelArena.height(115,156));
        assertEquals(3*20,DuelArena.COUNTDOWN);assertEquals(20*20,DuelArena.INVITE);
    }
}
