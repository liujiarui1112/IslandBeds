package cn.xianjian.islandbeds;

import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static cn.xianjian.islandbeds.MemoryRound.Phase.*;
import org.junit.jupiter.api.Test;

class MemoryTest {
    @Test void exchangeAndSelectionAreDifferentInventories(){
        assertEquals(3,SpiritGames.GEM);assertEquals(4,SpiritGames.PLAYER);assertEquals(12,SpiritGames.TEAM);
        assertEquals(27,SpiritGames.Page.EXCHANGE.size);
        assertEquals(45,SpiritGames.Page.PLAYERS.size);
        assertEquals(54,SpiritGames.Page.PUZZLE.size);
        assertEquals(List.of(11,13,15),List.of(SpiritGames.ROSTER_BUTTON,SpiritGames.TEAM_BUTTON,SpiritGames.GEM_BUTTON));
        assertTrue(SpiritGames.BACK_BUTTON>=36&&SpiritGames.BACK_BUTTON<45);
    }
    @Test void aDelayedClickNeverShiftsToTheNextTeammate(){
        var view=new SpiritGames.RevivalChoices();
        UUID a=UUID.randomUUID(),b=UUID.randomUUID(),c=UUID.randomUUID(),d=UUID.randomUUID();
        assertEquals(20,view.slotFor(a));assertEquals(21,view.slotFor(b));
        assertEquals(22,view.slotFor(c));
        // Another player rescued A. Only B and C remain in the list when it redraws.
        assertEquals(21,view.slotFor(b));assertEquals(22,view.slotFor(c));
        assertEquals(23,view.slotFor(d));
        assertEquals(a,view.targetAt(20));
        assertEquals(d,view.targetAt(23));
        assertNull(view.targetAt(19));assertNull(view.targetAt(24));
        assertEquals(20,view.slotFor(a));
        assertEquals(20,new SpiritGames.RevivalChoices().slotFor(b));
    }
    @Test void observationCopyTimeoutAndReward(){
        var p=new MemoryRound();
        assertEquals(EXPIRED,p.phase(0));
        var rng=new Random(42);
        p.begin(534,rng);
        assertEquals(OBSERVE,p.phase(633));
        assertFalse(p.edit(633,0,0));assertEquals(COPY,p.phase(634));
        assertEquals(COPY,p.phase(1033));assertEquals(EXPIRED,p.phase(1034));
        assertFalse(p.edit(1034,0,0));
        p.begin(1044,rng);
        for(int i=0;i<16;i++)assertTrue(p.edit(1144+i,i,p.target[i]));
        assertTrue(p.solved());assertEquals(COMPLETE,p.phase(1200));
        assertFalse(p.edit(1200,0,-1));assertEquals(16,p.spent());
        assertArrayEquals(new int[4],p.stock);
    }
    @Test void randomColoursConservedAfterReplacementAndUndo(){
        var p=new MemoryRound();
        var rng=new Random(77);
        var variety=new HashSet<String>();
        for(int t=0;t<1000;t++){
            var previous=p.target.clone();p.begin(0,rng);
            assertFalse(Arrays.equals(previous,p.target));
            variety.add(Arrays.toString(p.target));
            int[] start=p.stock.clone();
            assertEquals(16,Arrays.stream(start).sum());
            for(int x:start)assertTrue(x>0);
            for(int i=0;i<80;i++){
                p.edit(100+i,rng.nextInt(16),rng.nextInt(5)-1);
                int[] seen=p.stock.clone();
                for(int v:p.tiles)if(v>=0)seen[v]++;
                assertArrayEquals(start,seen);
                for(int x:p.stock)assertTrue(x>=0);
            }
            for(int i=0;i<16;i++)p.edit(193,i,-1);
            assertArrayEquals(start,p.stock);assertEquals(0,p.spent());
            for(int i=0;i<16;i++)assertTrue(p.edit(499,i,p.target[i]));
            assertTrue(p.solved());
        }
        assertTrue(variety.size()>995);
    }
}
