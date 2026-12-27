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
    @Test void legalTeamSizesAndNoEmptyTeams() {
        Random random=new Random(4433);
        for(int n=4;n<=16;n++) for(int trial=0;trial<1000;trial++) {
            var ids=IntStream.range(0,n).boxed().toList();
            var draw=Rules.distribute(ids,random);
            assertEquals(new HashSet<>(ids),draw.keySet());
            int[] counts=new int[4];
            draw.values().forEach(i->counts[i]++);
            Arrays.sort(counts);
            assertTrue(counts[0]>=1&&counts[3]<=4&&counts[3]-counts[0]<=1);
            if(n==4) assertArrayEquals(new int[]{1,1,1,1},counts);
            if(n==16) assertArrayEquals(new int[]{4,4,4,4},counts);
        }
    }
    @Test void invalidRostersAreRejected(){
        for(int n:List.of(0,1,2,3,17,20))assertThrows(IllegalArgumentException.class,()->Rules.distribute(IntStream.range(0,n).boxed().toList(),new Random()));
        assertThrows(IllegalArgumentException.class,()->Rules.distribute(List.of(1,1,2,3),new Random()));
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
        assertEquals(1.0,r.emeraldMultiplier);
        assertEquals(180,simulate(r.iron,r.speeds[0],1200));
        assertEquals(18,simulate(r.gold,r.speeds[0],1200));
        for(int i=0;i<3;i++){
            int d=new int[]{20,16,8}[i]*20, e=new int[]{56,40,28}[i]*20;
            assertEquals(1,simulate(r.diamond[i],r.speeds[0],d));
            assertEquals(0,simulate(r.diamond[i],r.speeds[0],d-1));
            assertEquals(1,simulate(r.emerald[i],r.emeraldSpeed,e));
            assertEquals(0,simulate(r.emerald[i],r.emeraldSpeed,e-1));
        }
        assertEquals(1,simulate(r.forgeEmerald[0],r.emeraldSpeed,1200));
        assertEquals(2,simulate(r.forgeEmerald[1],r.emeraldSpeed,1200));
        for(long speed:r.speeds)for(int t:List.of(r.iron,r.gold))simulate(t,speed,48000);
        for(int t:r.diamond)simulate(t,r.speeds[0],48000);
        for(int[] rates:List.of(r.emerald,r.forgeEmerald))for(int t:rates)simulate(t,r.emeraldSpeed,48000);
    }
    @Test void forgeDiamondIntervalsAreFinalAndIndependentOfPublicRates()throws Exception{
        var r=defaults();
        assertArrayEquals(new int[]{1200,900,600},r.forgeDiamond);assertEquals(4,r.forgeDiamondCap);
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
        var r=defaults();assertEquals(4,Rules.MIN);assertEquals(16,Rules.CAP);
        assertEquals(List.of("jurassic","ashore","invasion","dreamgrove-v2","eastwood","build-site"),r.rotation);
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
