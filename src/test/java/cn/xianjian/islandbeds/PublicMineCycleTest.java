package cn.xianjian.islandbeds;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

final class PublicMineCycleTest {
    private static final long ONE=Rules.UNIT;
    @Test void allSiteCountsConserveTheMapBudgetAtEachTier(){
        for(int sites=1;sites<=9;sites++)for(int quota:List.of(2,4)){
            var c=new PublicMineCycle(sites,quota,new Random(24601));
            int[] periods=quota==2?new int[]{1120,800,560}:new int[]{600,480,240};
            long speed=quota==2?ONE/2:3*ONE/2;
            for(int period:periods){
                int total=0, ticks=(int)(period*ONE/speed);
                for(int t=1;t<=ticks;t++){
                    c.tick(period,speed,i->64);
                    for(int i=0;i<sites;i++){
                        int drop=c.due(i);
                        if(sites>=quota)assertTrue(drop==0||drop==1);
                        total+=drop;
                    }
                    int expected=quota%sites==0?(t*(quota/sites)/ticks)*sites:(t==ticks?quota:0);
                    assertEquals(expected,total);
                }
                assertEquals(quota,total);
            }
        }
    }
    @Test void threeSitesChooseDistinctPairsAndUseEveryPair(){
        var c=new PublicMineCycle(3,2,new Random(389));
        int[] pairs=new int[3];
        for(int wave=0;wave<12000;wave++){
            c.tick(1,ONE,i->4);
            int sum=0;
            for(int i=0;i<3;i++){
                int n=c.due(i);if(n==0)pairs[i]++;
                assertTrue(n==0||n==1);sum+=n;
            }
            assertEquals(2,sum);
        }
        for(int count:pairs)assertTrue(count>3750&&count<4250,Arrays.toString(pairs));
    }
    @Test void cappedSitesCannotStealAFreeSlotOrStackTwoDrops(){
        var c=new PublicMineCycle(3,2,new Random(1));
        for(int open=0;open<=2;open++){
            int available=open;
            c.tick(1,ONE,i->i<available?4:0);
            for(int i=0;i<3;i++)assertEquals(i<open?1:0,c.due(i));
        }
        var normal=new PublicMineCycle(4,4,new Random(1));
        int[] stored=new int[4];
        for(int i=0;i<40;i++){
            normal.tick(1,ONE,x->12-stored[x]);
            for(int j=0;j<stored.length;j++)stored[j]+=normal.due(j);
        }
        assertArrayEquals(new int[]{12,12,12,12},stored);
        stored[2]=0;
        normal.tick(1,ONE,x->12-stored[x]);
        for(int j=0;j<stored.length;j++)stored[j]+=normal.due(j);
        assertArrayEquals(new int[]{12,12,1,12},stored);
    }
    @Test void singleEmeraldClockCountsDownAndPreservesFractionOnUpgrade(){
        var c=new PublicMineCycle(1,2,new Random(1));
        for(int i=0;i<560;i++){
            c.tick(1120,ONE/2,n->4);assertEquals(0,c.due(0));
        }
        assertEquals(28,c.seconds());
        for(int i=0;i<399;i++){
            c.tick(800,ONE/2,n->4);assertEquals(0,c.due(0));
        }
        assertEquals(1,c.seconds());
        c.tick(800,ONE/2,n->4);assertEquals(1,c.due(0));assertEquals(40,c.seconds());
    }
    private static YamlConfiguration read(String path)throws Exception{
        var c=new YamlConfiguration();
        try(var in=PublicMineCycleTest.class.getResourceAsStream(path)){
            c.load(new InputStreamReader(Objects.requireNonNull(in),StandardCharsets.UTF_8));
        }
        return c;
    }
    @Test void legacyAndFreshInstallsHaveTheSameFiveTiers()throws Exception{
        var c=read("/config.yml");
        var fresh=new Rules(c);
        c.set("config-version",null);
        c.set("base.assistant.interval-seconds",30);
        c.set("base.assistant.percent",60);
        c.set("resources.forge-emerald-seconds",List.of(60,30));
        c.set("resources.forge-diamond-seconds",List.of(60,45,30));
        c.set("resources.forge-factors",List.of(1.0,1.5,2.0,2.0,3.0));
        c.set("resources.limits.diamond",8);
        c.set("resources.emerald-rate",null);
        c.set("resources.emerald-multiplier",1.0);
        var old=new Rules(c);
        assertEquals(200,old.base.storeEvery);
        assertEquals(75,old.base.percent);
        assertEquals(fresh.base.storeEvery,old.base.storeEvery);
        assertEquals(fresh.base.percent,old.base.percent);
        assertArrayEquals(fresh.forgeDiamond,old.forgeDiamond);
        assertArrayEquals(fresh.forgeEmerald,old.forgeEmerald);
        assertArrayEquals(new int[]{1200,600,450},old.forgeEmerald);
        assertArrayEquals(fresh.speeds,old.speeds);
        assertEquals(12,old.diamondCap);
        assertEquals(4,old.forgeDiamondCap);
        assertEquals(4,old.emeraldCap);
        assertEquals(4*old.speeds[0],old.speeds[5]);
        assertEquals(List.of(4,8,12,16,20),read("/shop.yml").getIntegerList("upgrades.forge"));
        c.set("config-version",3);
        var custom=new Rules(c);
        assertEquals(600,custom.base.storeEvery);
        assertEquals(60,custom.base.percent);
        assertEquals(8,custom.diamondCap);
    }
}
