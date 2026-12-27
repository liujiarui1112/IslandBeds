package cn.xianjian.islandbeds;

import static org.junit.jupiter.api.Assertions.*;
import static cn.xianjian.islandbeds.BaseRound.Kind.*;
import static cn.xianjian.islandbeds.BaseRound.Prize;
import java.util.*;
import org.junit.jupiter.api.Test;

final class MissionTest {
    private static final UUID FIRST=new UUID(1,1), SECOND=new UUID(2,2);
    private static BaseRound select(BaseRound.Kind k,int seed){
        var rng=new Random(seed);
        for(int i=0;i<200;i++){
            var r=new BaseRound(0,0,rng);
            if(r.choose(k,0,FIRST))return r;
        }
        throw new AssertionError("no offer");
    }
    @Test void onlyOneClaimantPerTeamPerRoundAcrossEveryTask(){
        for(var k:BaseRound.Kind.values()){
            var r=select(k,17);
            assertEquals(FIRST,r.owner());
            assertFalse(r.choose(k,0,SECOND));
            assertFalse(r.ownedBy(SECOND));
            assertTrue(r.choose(k,1799,FIRST));
            assertFalse(r.choose(k,1800,FIRST));
            var next=new BaseRound(1800,0,new Random(43));
            assertNull(next.owner());
            assertFalse(next.choose(next.offers.getFirst(),1800,null));
            assertTrue(next.choose(next.offers.getFirst(),1800,SECOND));
            assertTrue(next.ownedBy(SECOND));
        }
    }
    @Test void relinquishingEveryKindDiscardsOnlyTheAttempt(){
        for(var k:BaseRound.Kind.values()){
            var r=select(k,42);
            switch(k){
                case SORT -> assertTrue(r.sort(0,r.cargo(0),50));
                case ORE -> {for(int i=0;r.progress==0;i++)assertTrue(r.dig(i,50));}
                case MOLE -> assertTrue(r.whack(r.mole(),7));
                case ANGLING -> assertTrue(r.catchFish(50));
                default -> assertTrue(r.collect(k,0,50));
            }
            assertEquals(1,r.progress);
            assertFalse(r.release(SECOND,60));
            assertTrue(r.release(FIRST,61));
            assertEquals(0,r.progress);assertNull(r.owner());assertSame(k,r.selected);
            assertFalse(r.collect(k,0,63));assertFalse(r.catchFish(63));
            assertFalse(r.dig(4,63));assertFalse(r.changeMole(63));
            assertFalse(r.sort(0,1,63));assertEquals(-1,r.mole());assertNull(r.settle(63));
            for(int i=0;i<25;i++)assertFalse(r.marked(i));
            for(var job:r.offers)if(job!=k)assertFalse(r.choose(job,70,SECOND));
            assertTrue(r.choose(k,88,SECOND));assertTrue(r.ownedBy(SECOND));
            assertFalse(r.release(FIRST,90));
            assertEquals(1800,r.end);assertEquals(0,r.progress);
            if(k==MOLE)assertTrue(r.mole()>=0);
            if(k==SORT)for(int i=0;i<16;i++)assertTrue(r.cargo(i)>=0);
            if(k==PATROL){
                for(int i=0;i<5;i++)assertTrue(r.collect(k,i,95+i));
                assertSame(Prize.IRON,r.settle(130));assertFalse(r.release(SECOND,131));
                assertNull(r.settle(139));
            }
        }
    }
    @Test void handBackDistanceIsFromTheOriginalIslandEdgeAndRadial(){
        var terrain=new CenterZone("unit");
        for(int x=-2;x<=3;x++)terrain.sample(x,62,0,true);
        terrain.sample(2,63,0,true);
        var base=new Field.Base(Side.R,new Field.Point(0,63,0),null,null,null,null,null,null,null);
        var map=new Field("unit","unit",120,125,8,100,List.of(base),List.of(),List.of());
        var homes=new HomeIslands(map,terrain);
        assertTrue(homes.nearIsland(Side.R,3,0));
        assertTrue(homes.nearIsland(Side.R,12,0));
        assertFalse(homes.nearIsland(Side.R,13,0));
        assertTrue(homes.nearIsland(Side.R,-11,0));
        assertFalse(homes.nearIsland(Side.R,-12,0));
        assertTrue(homes.nearIsland(Side.R,10,7));
        assertFalse(homes.nearIsland(Side.R,9,8));
        assertFalse(homes.nearIsland(Side.R,3,10));
        terrain.sample(4,62,0,true);
        assertFalse(homes.nearIsland(Side.R,13,0));
        assertFalse(homes.nearIsland(Side.R,155,0));
    }
    @Test void uniqueChoicesTwoSoulWinsAndFixedRoundClock(){
        var rng=new Random(1648);
        int epic=0,normal=0;
        for(int i=0;i<10000;i++){
            var r=new BaseRound(i,0,rng);
            assertEquals(3,new HashSet<>(r.offers).size());
            for(var k:r.offers){
                if(k==SOUL)epic++;if(k==MOLE||k==SORT||k==PATROL)normal++;
            }
            assertFalse(new BaseRound(i,2,rng).offers.contains(SOUL));
            assertTrue(r.open(i));assertTrue(r.open(r.end-1));assertFalse(r.open(r.end));
            assertEquals(0,r.end%1800);
        }
        assertEquals(.05,epic/30000d,.006);assertEquals(.65,normal/30000d,.016);
    }
    @Test void sortingBelongsToOneTeamAndASecondClickCannotRedeemItTwice(){
        var r=select(SORT,8);
        assertTrue(r.choose(SORT,1,FIRST));
        assertFalse(r.choose(ORE,2,FIRST));
        assertFalse(r.sort(-1,0,1));assertFalse(r.sort(0,-1,1));
        for(int i=0;i<16;i++){
            int kind=r.cargo(i);
            assertFalse(r.sort(i,(kind+1)%5,100));
            assertTrue(r.sort(i,kind,100));assertFalse(r.sort(i,kind,100));
            assertTrue(r.choose(SORT,101,FIRST));assertEquals(i+1,r.progress);
        }
        assertEquals(Prize.STOCK,r.settle(1799));assertNull(r.settle(1799));
        assertFalse(r.choose(SORT,1799,FIRST));
    }
    @Test void oreHasExactlyTwoDifferentDiamondsAndLiveHints(){
        for(int seed=0;seed<64;seed++){
            var reveal=select(ORE,seed);
            var gems=new ArrayList<Integer>();
            for(int i=0;i<25;i++){
                assertTrue(reveal.dig(i,1));assertFalse(reveal.dig(i,1));
                if(reveal.clue(i)==0)gems.add(i);
            }
            assertEquals(2,gems.size());int a=gems.get(0),b=gems.get(1);
            var r=select(ORE,seed);
            for(int i=0;i<25;i++)if(!gems.contains(i)){
                assertEquals(-1,r.clue(i));assertTrue(r.dig(i,99));
                assertEquals(Math.min(dist(i,a),dist(i,b)),r.clue(i));
            }
            assertTrue(r.dig(a,111));assertNull(r.settle(111));
            for(int i=0;i<25;i++)if(!gems.contains(i))assertEquals(dist(i,b),r.clue(i));
            assertTrue(r.dig(b,115));assertEquals(Prize.DIAMOND,r.settle(115));assertNull(r.settle(116));
        }
    }
    private int dist(int a,int b){return Math.abs(a/5-b/5)+Math.abs(a%5-b%5);}
    @Test void moleMovesEveryFortyTicksAndSameHitCannotScoreTwice(){
        var r=select(MOLE,44);
        int last=r.mole();
        assertFalse(r.changeMole(39));assertFalse(r.whack(last,40));
        int t=40;
        for(int i=0;i<12;i++,t+=10){
            assertTrue(r.changeMole(t));assertNotEquals(last,r.mole());
            last=r.mole();assertTrue(r.whack(last,t));assertFalse(r.whack(last,t));
            assertFalse(r.changeMole(t+9));
        }
        assertFalse(r.changeMole(t));assertEquals(Prize.SILVERFISH,r.settle(t));
    }
    @Test void eachTargetScoresOnceAndAllOutdoorPrizesSettleOnce(){
        for(var k:List.of(AIR,PATROL,SOUL)){
            var r=select(k,82);
            assertFalse(r.collect(k,k==AIR?8:5,1));assertFalse(r.collect(k,0,r.end));
            for(int i=0;i<5;i++){
                int slot=k==AIR?7-i:i;
                assertNull(r.settle(i));assertTrue(r.collect(k,slot,i));assertFalse(r.collect(k,slot,i));
            }
            assertFalse(r.collect(k,0,10));assertEquals(k.reward,r.settle(10));assertNull(r.settle(10));
        }
    }
    @Test void threeCatchesBiteWindowTimeoutAndFourValidPrizes(){
        var outcomes=new HashSet<Prize>();
        for(int i=0;i<100;i++){
            var r=select(ANGLING,i);var line=new BaseRound.Line(100,new Random(i));
            assertFalse(line.bite(line.ready-1));assertTrue(line.bite(line.ready));
            assertTrue(line.bite(line.expires-1));assertFalse(line.bite(line.expires));
            assertTrue(r.catchFish(1));assertTrue(r.catchFish(2));assertNull(r.settle(2));
            assertFalse(r.catchFish(r.end));assertTrue(r.catchFish(4));assertFalse(r.catchFish(5));
            outcomes.add(r.settle(15));assertNull(r.settle(15));
        }
        assertEquals(Set.of(Prize.GOLD,Prize.DIAMOND,Prize.FIRE,Prize.EGG),outcomes);
    }
}
