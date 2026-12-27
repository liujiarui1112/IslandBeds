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
    @Test void kitCollectionUsesAllTwentyFiveColumnsAndStopsAtTheirEdges() {
        for(var point:List.of(new Field.Point(-47,63,-43),new Field.Point(0,68,0),new Field.Point(45,65,45))){
            for(double offset:new double[]{0,.001,.5,.9999}){
                int cells=0;
                for(int dx=-3;dx<=3;dx++)for(int dz=-3;dz<=3;dz++){
                    var pos=new org.bukkit.Location(null,point.x()+dx+offset,point.y()+1,point.z()+dz+offset);
                    boolean in=Bases.inKitArea(point,pos);
                    assertEquals(dx>=-2 && dx<=2 && dz>=-2 && dz<=2,in);
                    if(in)cells++;
                }
                assertEquals(25,cells);
            }
        }
    }
    @Test void kitCollectionCoversRecessedGeneratorsStairsAndRaisedRimsOnly()throws Exception {
        var point=new Field.Point(-48,86,0);
        var pos=new org.bukkit.Location(null,-49.5,87,2.5);
        for(double dy:new double[]{-.5,0,.5,1,1.5,2,2.02}){
            pos.setY(87+dy);
            assertTrue(Bases.inKitArea(point,pos));
        }
        for(double dy:new double[]{-2,-1,2.5,3,8}){
            pos.setY(87+dy);
            assertFalse(Bases.inKitArea(point,pos));
        }
        assertEquals(400,new BaseSettings(read("/config.yml")).repair);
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
            assertEquals(20,r.removeEvery);assertEquals(60,r.repairEvery);
            assertEquals(1200,r.enemyAge);
            assertFalse(r.removable(400,1599));assertTrue(r.removable(400,1600));
            assertEquals(45,r.engineerRadius);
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
    @Test void unionOfTwoDiscsIncludesBothCapsOnAllTwentyFourIslands()throws Exception{
        BaseSettings r=new BaseSettings(read("/config.yml"));int n=0;
        for(var map:arenas())for(var base:map.bases()){
            n++;
            var a=base.foot();var b=base.head();
            for(int x=a.x()-47;x<=a.x()+47;x++)for(int z=a.z()-47;z<=a.z()+47;z++){
                double closest=Math.min(Math.hypot(x-a.x(),z-a.z()),Math.hypot(x-b.x(),z-b.z()));
                assertEquals(closest<=45,r.inEngineerRange(base,x,z));
            }
            int dx=b.x()-a.x(),dz=b.z()-a.z();
            assertTrue(r.inEngineerRange(base,b.x()+45*dx,b.z()+45*dz));
            assertTrue(r.inEngineerRange(base,a.x()-45*dx,a.z()-45*dz));
            assertFalse(r.inEngineerRange(base,b.x()+46*dx,b.z()+46*dz));
            assertTrue(r.inEngineerRange(base,b.x()+27*dx+36*dz,b.z()+27*dz-36*dx));
            assertFalse(r.inEngineerRange(base,b.x()+28*dx+36*dz,b.z()+28*dz-36*dx));
            assertFalse(r.inEngineerRange(base,a.x()+40,a.z()+40));
        }
        assertEquals(24,n);
    }
    @Test void engineerLegacyKeysCannotShrinkTheNewSharedRadius(){
        var cfg=new YamlConfiguration();
        cfg.set("base.bridge.enemy-margin",40);cfg.set("base.bridge.bed-margin",6);
        cfg.set("base.bridge.min-radius",16);cfg.set("base.bridge.radius",88);
        assertEquals(45,new BaseSettings(cfg).engineerRadius);
        for(int n:new int[]{0,1,14,45,100}){
            cfg.set("base.bridge.working-radius",n);
            assertEquals(n,new BaseSettings(cfg).engineerRadius);
        }
        for(int bad:new int[]{-1,101}){
            cfg.set("base.bridge.working-radius",bad);
            assertThrows(IllegalArgumentException.class,()->new BaseSettings(cfg));
        }
    }
    @Test void priorityUsesTheNearestHalfAndHeightWithoutChangingEligibility()throws Exception{
        var cfg=new YamlConfiguration();cfg.set("base.bridge.repair-interval-seconds",2);
        assertEquals(60,new BaseSettings(cfg).repairEvery);
        cfg.set("base.bridge.working-radius",45);
        assertEquals(40,new BaseSettings(cfg).repairEvery);
        for(var map:arenas())for(var b:map.bases())for(var a:List.of(b.foot(),b.head())){
            int x=a.x(),y=(int)Math.floor(a.y()),z=a.z();
            assertEquals(1,BaseSettings.repairPriority(b,x,y+1,z));
            assertEquals(9,BaseSettings.repairPriority(b,x,y-3,z));
            assertEquals(10000,BaseSettings.repairPriority(b,x,y+100,z));
        }
    }
    @Test void legacyEngineerIntervalOnlySetsEnemyRemoval(){
        var c=new YamlConfiguration();
        c.set("base.bridge.interval-seconds",1);
        var r=new BaseSettings(c);
        assertEquals(20,r.removeEvery);assertEquals(60,r.repairEvery);
        c.set("base.bridge.interval-seconds",3);
        assertEquals(60,new BaseSettings(c).removeEvery);
        assertEquals(60,new BaseSettings(c).repairEvery);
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
        assertEquals(45,r.engineerRadius);
        assertEquals(40,r.removeEvery);assertEquals(60,r.repairEvery);
        assertEquals(1500,r.enemyAge);
        assertEquals("工程师助手",Squad.Facility.BRIDGE.title);
        assertEquals("bridge",Squad.Facility.BRIDGE.key);
        c.set("base.bridge.working-radius",3);
        assertEquals(3,new BaseSettings(c).engineerRadius);
        c.set("base.bridge.working-radius",-1);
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
