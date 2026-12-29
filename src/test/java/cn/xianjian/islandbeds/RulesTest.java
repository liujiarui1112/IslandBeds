package cn.xianjian.islandbeds;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import java.io.*;
import java.util.*;
import java.util.stream.*;
import org.bukkit.configuration.file.YamlConfiguration;

final class RulesTest {
    private Rules defaults() throws Exception {
        YamlConfiguration c=new YamlConfiguration();
        try(var in=getClass().getResourceAsStream("/config.yml")){
            c.load(new InputStreamReader(Objects.requireNonNull(in),java.nio.charset.StandardCharsets.UTF_8));
        }
        return new Rules(c);
    }
    @Test void countdownOnlyShortensAndConsentIsForTwoToFour() throws Exception {
        var r=defaults();
        for(int n=0;n<=16;n++){
            int limit=n<4?-1:n<8?1200:n<16?600:200;
            assertEquals(n>=2&&n<=4,Rules.manual(n));
            assertEquals(limit,r.countdown(n,-1));
            for(int remaining=0;remaining<=1200;remaining++)
                assertEquals(n<4?-1:Math.min(remaining,limit),r.countdown(n,remaining));
        }
        assertEquals(142,r.countdown(4,142));
        assertEquals(-1,r.countdown(3,142));
        assertEquals(1200,r.countdown(4,-1));
    }
    @Test void everySizeFromTwoToSixteenIsBalanced() {
        Random random=new Random(4433);
        for(int n=2;n<=16;n++) for(int trial=0;trial<1000;trial++) {
            var ids=IntStream.range(0,n).boxed().toList();
            var draw=Rules.distribute(ids,random);
            assertEquals(new HashSet<>(ids),draw.keySet());
            int[] counts=new int[4];
            draw.values().forEach(i->counts[i]++);
            Arrays.sort(counts);
            assertTrue(counts[3]<=4&&counts[3]-counts[0]<=1);
            assertEquals(Math.min(n,4),Arrays.stream(counts).filter(c->c>0).count());
            if(n==2) assertArrayEquals(new int[]{0,0,1,1},counts);
            if(n==3) assertArrayEquals(new int[]{0,1,1,1},counts);
            if(n==4) assertArrayEquals(new int[]{1,1,1,1},counts);
            if(n==16) assertArrayEquals(new int[]{4,4,4,4},counts);
        }
    }
    @Test void invalidRostersAreRejected(){
        for(int n:List.of(0,1,17,20))assertThrows(IllegalArgumentException.class,()->Rules.distribute(IntStream.range(0,n).boxed().toList(),new Random()));
        assertThrows(IllegalArgumentException.class,()->Rules.distribute(List.of(1,1),new Random()));
        assertThrows(IllegalArgumentException.class,()->Rules.distribute(List.of(1,1,2,3),new Random()));
    }
    @Test void lastFieldedTeamWinsWithoutWaitingForMemoryGames(){
        for(var side:Side.values()){
            for(int players=1;players<=4;players++){
                int[] scores=new int[4];scores[side.ordinal()]=players;
                assertEquals(new Rules.Outcome(true,side),Rules.outcome(scores,false));
                for(int i=0;i<4;i++)if(i!=side.ordinal()){
                    scores[i]=1;
                    assertFalse(Rules.outcome(scores,false).finished());
                    scores[i]=0;
                }
            }
        }
        assertEquals(new Rules.Outcome(true,null),Rules.outcome(new int[4],false));
    }
    @Test void timeLimitRequiresUniqueLeadAndDoesNotEndEarly(){
        for(int r=0;r<=4;r++)for(int b=0;b<=4;b++)for(int g=0;g<=4;g++)for(int y=0;y<=4;y++){
            int[] scores={r,b,g,y};
            int best=Arrays.stream(scores).max().orElseThrow();
            boolean tied=Arrays.stream(scores).filter(n->n==best).count()!=1;
            var result=Rules.outcome(scores,true);
            assertTrue(result.finished());
            if(tied)assertNull(result.winner());
            else assertEquals(best,scores[result.winner().ordinal()]);
            assertEquals(Arrays.stream(scores).filter(n->n>0).count()<=1,Rules.outcome(scores,false).finished());
        }
    }
    private int simulate(int period,long speed,int ticks) {
        var c=new Rules.Clock(); int n=0;
        for(int t=1;t<=ticks;t++){
            n+=c.tick(period,speed);
            assertEquals((int)(t*speed/(period*Rules.UNIT)),n);
            assertTrue(c.remaining(period,speed)>0);
        }
        return n;
    }
    @Test void exactRates()throws Exception{
        var r=defaults();
        assertEquals(1.5,r.multiplier);
        assertEquals(.5,r.emeraldMultiplier);
        assertEquals(180,simulate(r.iron,r.speeds[0],1200));
        assertEquals(18,simulate(r.gold,r.speeds[0],1200));
        for(int i=0;i<3;i++){
            int d=new int[]{20,16,8}[i]*20, e=new int[]{112,80,56}[i]*20;
            assertEquals(1,simulate(r.diamond[i],r.speeds[0],d));
            assertEquals(0,simulate(r.diamond[i],r.speeds[0],d-1));
            assertEquals(1,simulate(r.emerald[i],r.emeraldSpeed,e));
            assertEquals(0,simulate(r.emerald[i],r.emeraldSpeed,e-1));
        }
        for(int i=0;i<3;i++){
            int t=new int[]{120,60,45}[i]*20;
            assertEquals(0,simulate(r.forgeEmerald[i],r.emeraldSpeed,t-1));
            assertEquals(1,simulate(r.forgeEmerald[i],r.emeraldSpeed,t));
        }
        for(long speed:r.speeds)for(int t:List.of(r.iron,r.gold))simulate(t,speed,48000);
        for(int t:r.diamond)simulate(t,r.speeds[0],48000);
        for(int[] rates:List.of(r.emerald,r.forgeEmerald))for(int t:rates)simulate(t,r.emeraldSpeed,48000);
    }
    @Test void legacyEmeraldRateHalvesOnceAndExplicitRateWins()throws Exception{
        YamlConfiguration bundled=new YamlConfiguration();
        try(var in=getClass().getResourceAsStream("/config.yml")){
            bundled.load(new InputStreamReader(Objects.requireNonNull(in),java.nio.charset.StandardCharsets.UTF_8));
        }
        var cfg=new YamlConfiguration();
        cfg.setDefaults(bundled);
        cfg.set("resources.emerald-multiplier",1.0);
        String original=cfg.saveToString();
        for(int i=0;i<3;i++)assertEquals(.5,new Rules(cfg).emeraldMultiplier);
        assertEquals(original,cfg.saveToString());
        cfg.set("resources.emerald-multiplier",1.5);
        assertEquals(.75,new Rules(cfg).emeraldMultiplier);
        cfg.set("resources.emerald-rate",1.0);
        assertEquals(1.0,new Rules(cfg).emeraldMultiplier);
        cfg.set("resources.emerald-rate",0.0);
        assertThrows(IllegalArgumentException.class,()->new Rules(cfg));
    }
    @Test void emeraldTierChangeRetainsElapsedFraction()throws Exception{
        var r=defaults();var c=new Rules.Clock();
        for(int t=0;t<1120;t++)assertEquals(0,c.tick(r.emerald[0],r.emeraldSpeed));
        assertEquals(1120,c.remaining(r.emerald[0],r.emeraldSpeed));
        for(int t=0;t<799;t++)assertEquals(0,c.tick(r.emerald[1],r.emeraldSpeed));
        assertEquals(1,c.tick(r.emerald[1],r.emeraldSpeed));
        assertEquals(1600,c.remaining(r.emerald[1],r.emeraldSpeed));
    }
    @Test void forgeDiamondIntervalsAreFinalAndIndependentOfPublicRates()throws Exception{
        var r=defaults();
        assertArrayEquals(new int[]{1200,900,600,300},r.forgeDiamond);assertEquals(4,r.forgeDiamondCap);
        assertEquals(12,r.diamondCap);
        assertEquals(720,simulate(r.iron,r.speeds[5],1200));
        assertEquals(72,simulate(r.gold,r.speeds[5],1200));
        for(int n:r.forgeDiamond){
            assertEquals(0,simulate(n,Rules.UNIT,n-1));
            assertEquals(1,simulate(n,Rules.UNIT,n));
        }
        assertEquals(.60,r.fireballPush);assertEquals(1.71,2.85*r.fireballBreak,.000001);
    }
    @Test void upgradeDoesNotIntroduceABurst(){
        var c=new Rules.Clock();
        for(int i=0;i<599;i++)assertEquals(0,c.tick(600,Rules.UNIT));
        assertEquals(1,c.tick(240,Rules.UNIT));assertEquals(0,c.tick(240,Rules.UNIT));
    }
    @Test void requestedRotationOnly()throws Exception{
        var r=defaults();assertEquals(2,Rules.MIN);assertEquals(16,Rules.CAP);
        var expected=List.of("mortuus","wrapped-up","santa-s-rush","treenan","planet-98","temple","artemis",
            "carapace","snowkeep","daolong","enchanted","gingerbread","tigris","graveship","springtide","ashore",
            "orientwood","relic","aquarium","usagi","pumpkin-bay","katsu","horizon","invasion","obelisk");
        assertEquals(expected,r.rotation);
        assertEquals(List.of("亡灵斗兽场","缤纷礼盒","圣诞雪橇","古树参天","98 号荒星","翠檐古刹","月神白殿","碧海归墟",
            "雪覆石堡","盘龙古寨","魔菇仙境","糖霜姜饼屋","瑞虎贺岁","亡魂之舟","春意满园","灯塔引归帆","东风夜放花千树",
            "失落古城","珊瑚鱼影","玉兔迎春","黑帆入港","决胜东瀛","天际悬城","星际入侵","雪域方尖碑"),
            expected.stream().map(k->Field.CATALOGUE.get(k).name()).toList());
        for(var f:Field.CATALOGUE.values())assertEquals(f.id(),Field.resolve(f.name()));
        assertEquals("planet-98",Field.resolve("98-号荒星"));
        assertEquals("planet-98",Field.resolve("98号荒星"));
    }
    @Test void upgradeRespectsCustomRotationsAndExpandsOldDefault(){
        assertEquals(Rules.MAPS,Rules.rotationOf(List.of("jurassic","ashore","invasion","dreamgrove-v2","eastwood","build-site")));
        assertEquals(Rules.MAPS,Rules.rotationOf(List.of("build-site")));
        assertEquals(List.of("invasion","ashore"),Rules.rotationOf(List.of("invasion","eastwood","ashore","ashore")));
        assertEquals(List.of("carapace","pumpkin-bay"),Rules.rotationOf(List.of("碧海归墟","Pumpkin Bay")));
        assertThrows(IllegalArgumentException.class,()->Rules.rotationOf(List.of("typo")));
        assertThrows(IllegalArgumentException.class,()->Rules.rotationOf(List.of()));
    }
    @Test void quickBridgeSettingsAreSeparateFromEconomy()throws Exception{
        var r=defaults();
        assertFalse(r.bridgeDefault);
        assertEquals(6,r.bridgeExtra+1);
        YamlConfiguration cfg=new YamlConfiguration();
        try(var in=getClass().getResourceAsStream("/config.yml")){
            cfg.load(new InputStreamReader(Objects.requireNonNull(in),java.nio.charset.StandardCharsets.UTF_8));
        }
        cfg.set("quick-bridge.default-enabled",true);
        cfg.set("quick-bridge.extra-blocks",4);
        Rules shorter=new Rules(cfg);
        assertEquals(5,shorter.bridgeExtra+1);
        assertTrue(shorter.bridgeDefault);
        assertArrayEquals(r.speeds,shorter.speeds);
        assertEquals(r.emeraldSpeed,shorter.emeraldSpeed);
        for(int n:List.of(0,-1,17)){
            cfg.set("quick-bridge.extra-blocks",n);
            assertThrows(IllegalArgumentException.class,()->new Rules(cfg));
        }
    }
}
