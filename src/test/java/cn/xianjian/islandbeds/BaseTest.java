package cn.xianjian.islandbeds;

import static org.junit.jupiter.api.Assertions.*;
import static cn.xianjian.islandbeds.BedState.Result.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

final class BaseTest {
    static YamlConfiguration read(String path)throws IOException,org.bukkit.configuration.InvalidConfigurationException{
        var c=new YamlConfiguration();
        try(var in=BaseTest.class.getResourceAsStream(path)){
            c.load(new InputStreamReader(Objects.requireNonNull(in),StandardCharsets.UTF_8));
        }
        return c;
    }
    @Test void shieldExpiresAtTick600WithoutExtending() {
        var b=new BedState(3,600);
        assertFalse(b.repair());
        assertEquals(DAMAGED,b.strike(1));
        assertEquals(2,b.hearts());
        for(int tick=1;tick<601;tick++)assertEquals(PROTECTED,b.strike(tick));
        assertEquals(DAMAGED,b.strike(601));
        assertEquals(PROTECTED,b.strike(1200));
        assertEquals(BROKEN,b.strike(1201));
        assertFalse(b.standing());
        assertEquals(GONE,b.strike(1202));
        assertTrue(b.canRepair());
    }
    @Test void oneRepairIsSharedAndDoesNotResetProtection(){
        var b=new BedState(3,600);
        assertFalse(b.canRepair());
        b.strike(10);assertTrue(b.repair());
        assertTrue(b.repaired());assertEquals(3,b.hearts());
        assertEquals(110,b.remaining(500));
        b.strike(610);assertFalse(b.repair());assertEquals(2,b.hearts());
        b.remove();assertEquals(0,b.hearts());assertFalse(b.canRepair());
    }
    @Test void removalOverridesProtectionAndNoRepairAfterElimination(){
        var b=new BedState(3,600);
        b.strike(20);assertTrue(b.canRepair());
        b.remove();assertFalse(b.repair());assertEquals(0,b.remaining(21));
        assertEquals(GONE,b.strike(24));
    }
    @Test void currentAndLegacyConfigBothUseTwentySeconds()throws Exception{
        for(var c:List.of(read("/config.yml"),new YamlConfiguration())){
            var r=new BaseSettings(c);
            assertEquals(3,r.hearts);assertEquals(600,r.shield);assertEquals(400,r.repair);
            assertEquals(60,r.channel);assertEquals(100,r.combat);assertEquals(1200,r.cooldown);
            assertEquals(600,r.storeEvery);assertEquals(60,r.percent);
            assertEquals(20,r.removeEvery);assertEquals(40,r.repairEvery);
            assertEquals(1200,r.enemyAge);
            assertFalse(r.removable(400,1599));assertTrue(r.removable(400,1600));
            assertEquals(6,r.bedMargin);assertEquals(40,r.enemyMargin);
        }
        var shop=read("/shop.yml");
        assertEquals(8,shop.getInt("facilities.assistant"));
        assertEquals(12,shop.getInt("facilities.bridge"));
        assertEquals(12,shop.getInt("facilities.recall"));
        var c=read("/config.yml");
        c.set("bed.repair-seconds",0);assertThrows(IllegalArgumentException.class,()->new BaseSettings(c));
    }
    private static Field[] arenas()throws Exception{
        try(var reader=new InputStreamReader(Objects.requireNonNull(BaseTest.class.getResourceAsStream("/maps/arenas.json")),StandardCharsets.UTF_8)){
            return new com.google.gson.Gson().fromJson(reader,Field[].class);
        }
    }
    @Test void repairsEqualSixStepsFromEitherHalfOnEveryMap()throws Exception{
        var r=new BaseSettings(read("/config.yml"));
        record Cell(int x,int y,int z){}
        int beds=0;
        for(var map:arenas())for(var base:map.bases()){
            var a=base.foot();var b=base.head();
            assertEquals(1,Math.abs(a.x()-b.x())+Math.abs(a.z()-b.z()));
            assertEquals(a.y(),b.y());
            int y=(int)Math.floor(a.y());
            // Independently flood-fill one face-adjacent step per round. No diagonal shortcuts.
            Set<Cell> reached=new HashSet<>(List.of(new Cell(a.x(),y,a.z()),new Cell(b.x(),y,b.z())));
            for(int n=0;n<6;n++)for(var q:List.copyOf(reached))for(int step:new int[]{-1,1}){
                reached.add(new Cell(q.x()+step,q.y(),q.z()));
                reached.add(new Cell(q.x(),q.y()+step,q.z()));
                reached.add(new Cell(q.x(),q.y(),q.z()+step));
            }
            assertEquals(462,reached.size());
            int[] layers=new int[17];
            for(int x=a.x()-9;x<=a.x()+9;x++)for(int z=a.z()-9;z<=a.z()+9;z++)for(int dy=-8;dy<=8;dy++){
                var point=new Cell(x,y+dy,z);
                boolean in=r.inRepairRange(base,x,y+dy,z);
                assertEquals(reached.contains(point),in,()->map.id()+" "+base.color()+" "+point);
                if(in)layers[dy+8]++;
            }
            assertArrayEquals(new int[]{0,0,2,8,18,32,50,72,98,72,50,32,18,8,2,0,0},layers);
            beds++;
        }
        assertEquals(24,beds);
    }
    @Test void repairCornersCostTwoStepsAndHeightWorksBothWays()throws Exception{
        var cfg=read("/config.yml");
        var r=new BaseSettings(cfg);
        for(var m:arenas())for(var b:m.bases()){
            var foot=b.foot();var head=b.head();
            int dx=foot.x()<head.x()?-1:1,dz=foot.z()<head.z()?-1:1;
            int y=(int)foot.y();
            for(int sign:new int[]{-1,1}){
                assertTrue(r.inRepairRange(b,foot.x()+3*dx,y+sign,foot.z()+2*dz));
                assertFalse(r.inRepairRange(b,foot.x()+3*dx,y+sign*2,foot.z()+2*dz));
                assertTrue(r.inRepairRange(b,head.x(),y+6*sign,head.z()));
                assertFalse(r.inRepairRange(b,head.x(),y+7*sign,head.z()));
            }
            assertFalse(r.inRepairRange(b,foot.x()+6*dx,y,foot.z()+6*dz));
        }
    }
    @Test void repairBudgetCanBeConfiguredWithoutChangingEnemyReach()throws Exception{
        var cfg=read("/config.yml");var b=arenas()[0].bases().getFirst();var p=b.head();
        for(int n:new int[]{0,1,3,7,100}){
            cfg.set("base.bridge.bed-margin",n);var r=new BaseSettings(cfg);
            assertTrue(r.inRepairRange(b,p.x(),(int)p.y()+n,p.z()));
            assertFalse(r.inRepairRange(b,p.x(),(int)p.y()-n-1,p.z()));
            assertTrue(r.inEnemyRange(b,p.x()+40,p.z()+40));
        }
    }
    @Test void enemyRemovalCoversBothBedCellsThroughFortyButNeverFortyOne()throws Exception{
        var r=new BaseSettings(read("/config.yml"));
        Field[] maps;
        try(var reader=new InputStreamReader(Objects.requireNonNull(getClass().getResourceAsStream("/maps/arenas.json")),StandardCharsets.UTF_8)){
            maps=new com.google.gson.Gson().fromJson(reader,Field[].class);
        }
        int beds=0;
        for(var map:maps)for(var base:map.bases()){
            var a=base.foot();var b=base.head();
            int count=0;
            for(int x=a.x()-43;x<=a.x()+43;x++)for(int z=a.z()-43;z<=a.z()+43;z++){
                int gap=Math.min(Math.max(Math.abs(x-a.x()),Math.abs(z-a.z())),Math.max(Math.abs(x-b.x()),Math.abs(z-b.z())));
                boolean enemy=r.inEnemyRange(base,x,z);
                assertEquals(gap<=40,enemy);
                if(enemy)count++;
            }
            assertEquals(82*81,count,map.id()+" "+base.color());
            beds++;
        }
        assertEquals(24,beds);
    }
    @Test void engineerSettingsRemainIndependentAcrossUpgrades()throws Exception{
        var cfg=read("/config.yml");
        cfg.set("base.bridge.enemy-margin",null);  // Existing 1.3.1 config.
        cfg.set("base.bridge.bed-margin",6);
        var r=new BaseSettings(cfg);
        assertEquals(40,r.enemyMargin);assertEquals(6,r.bedMargin);
        cfg.set("base.bridge.bed-margin",3);
        cfg.set("base.bridge.min-radius",16);
        cfg.set("base.bridge.radius",88);
        assertEquals(40,new BaseSettings(cfg).enemyMargin);
        cfg.set("base.bridge.enemy-margin",19);
        var custom=new BaseSettings(cfg);
        assertEquals(19,custom.enemyMargin);assertEquals(3,custom.bedMargin);
        for(int bad:new int[]{-1,101}){
            cfg.set("base.bridge.enemy-margin",bad);
            assertThrows(IllegalArgumentException.class,()->new BaseSettings(cfg));
        }
    }
    @Test void legacyEngineerIntervalOnlySetsEnemyRemoval(){
        var c=new YamlConfiguration();
        c.set("base.bridge.interval-seconds",1);
        var r=new BaseSettings(c);
        assertEquals(20,r.removeEvery);assertEquals(40,r.repairEvery);
        c.set("base.bridge.interval-seconds",3);
        assertEquals(60,new BaseSettings(c).removeEvery);
        assertEquals(40,new BaseSettings(c).repairEvery);
        c.set("base.bridge.repair-interval-seconds",5);
        var custom=new BaseSettings(c);
        assertEquals(60,custom.removeEvery);assertEquals(100,custom.repairEvery);
        for(int bad:new int[]{0,181}){
            c.set("base.bridge.repair-interval-seconds",bad);
            assertThrows(IllegalArgumentException.class,()->new BaseSettings(c));
        }
    }
    @Test void oldAnnulusCannotKeepABlindSpotOrOverrideNewMargin()throws Exception{
        var c=new YamlConfiguration();
        c.set("base.bridge.min-radius",6);
        c.set("base.bridge.radius",40);
        c.set("base.bridge.interval-seconds",2);
        c.set("base.bridge.enemy-age-seconds",75);
        var r=new BaseSettings(c);
        assertEquals(6,r.bedMargin);
        assertEquals(40,r.removeEvery);assertEquals(40,r.repairEvery);
        assertEquals(1500,r.enemyAge);
        assertEquals("工程师助手",Squad.Facility.BRIDGE.title);
        assertEquals("bridge",Squad.Facility.BRIDGE.key);
        c.set("base.bridge.bed-margin",3);
        assertEquals(3,new BaseSettings(c).bedMargin);
        c.set("base.bridge.bed-margin",-1);
        assertThrows(IllegalArgumentException.class,()->new BaseSettings(c));
    }
    @Test void assistantMovesExistingItemsWithSeparateFractionalRemainders(){
        var random=new Random(42);
        for(int pct:new int[]{1,33,60,100}){
            var carry=new BaseSettings.Share();
            int available=0,moved=0;
            for(int i=0;i<10000;i++){
                int on=random.nextInt(65),n=carry.transfer(on,pct);
                assertTrue(n>=0&&n<=on);
                available+=on;moved+=n;
                assertEquals(available*pct/100,moved);
            }
        }
        var green=new BaseSettings.Share();
        assertEquals(0,green.transfer(1,60));assertEquals(1,green.transfer(1,60));
    }
    private static BedState brokenBed(){
        var b=new BedState(3,600);
        assertFalse(b.restoreSingle());
        assertEquals(DAMAGED,b.strike(0));
        assertEquals(DAMAGED,b.strike(600));
        assertEquals(BROKEN,b.strike(1200));
        return b;
    }
    @Test void kitCanRebuildExactlyOnceAfterFinalStrike(){
        var b=brokenBed();
        assertTrue(b.canRepair());assertTrue(b.repair());
        assertEquals(1,b.hearts());assertEquals(1,b.max);
        assertTrue(b.repaired());assertFalse(b.repair());
        assertEquals(0,b.remaining(1201));assertEquals(BROKEN,b.strike(1201));
        assertFalse(b.repair());assertFalse(b.standing());
    }
    @Test void spiritBedCanBeRepairedToTwoHeartsAndGetsNormalHitProtection(){
        var b=brokenBed();
        assertTrue(b.restoreSingle());assertEquals(1,b.hearts());
        assertFalse(b.repaired());assertEquals(2,b.max);
        assertTrue(b.repair());assertEquals(2,b.hearts());assertFalse(b.repair());
        assertEquals(DAMAGED,b.strike(1201));assertEquals(1,b.hearts());
        assertEquals(PROTECTED,b.strike(1800));assertFalse(b.repair());
        assertEquals(BROKEN,b.strike(1801));assertFalse(b.repair());
    }
    @Test void spiritFirstCanSaveTheKitUntilTheBedFallsAgain(){
        var b=brokenBed();
        assertTrue(b.restoreSingle());assertTrue(b.canRepair());
        assertEquals(BROKEN,b.strike(1201));assertTrue(b.repair());
        assertEquals(1,b.hearts());assertTrue(b.repaired());
        assertEquals(1,b.max);
        assertEquals(BROKEN,b.strike(1202));assertFalse(b.repair());
    }
    @Test void kitFirstLeavesSpiritRestorationAvailableButNeverResetsKit(){
        var b=brokenBed();
        assertTrue(b.repair());assertFalse(b.restoreSingle());
        assertEquals(BROKEN,b.strike(1201));assertTrue(b.restoreSingle());
        assertEquals(1,b.hearts());assertTrue(b.repaired());assertEquals(1,b.max);
        assertEquals(BROKEN,b.strike(1202));assertFalse(b.repair());
    }
    @Test void toppingUpOriginalBedConsumesTheSameKitAsRebuilding(){
        var b=new BedState(3,600);
        b.strike(0);b.strike(600);assertTrue(b.repair());
        assertEquals(2,b.hearts());assertEquals(600,b.remaining(600));
        b.strike(1200);assertEquals(BROKEN,b.strike(1800));
        assertFalse(b.repair());assertTrue(b.restoreSingle());
        assertEquals(BROKEN,b.strike(1801));assertFalse(b.repair());
    }
    @Test void globalRemovalAlsoClosesAlreadyBrokenBeds(){
        var b=brokenBed();
        b.remove();
        assertFalse(b.repaired());assertFalse(b.canRepair());
        assertFalse(b.repair());assertFalse(b.restoreSingle());
        assertEquals(0,b.hearts());
    }
}
