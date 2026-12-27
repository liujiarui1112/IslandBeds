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
        assertFalse(b.repair());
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
            assertEquals(600,r.storeEvery);assertEquals(60,r.percent);assertEquals(20,r.repairEvery);
            assertEquals(1200,r.enemyAge);
            assertFalse(r.removable(400,1599));assertTrue(r.removable(400,1600));
            assertEquals(6,r.bedMargin);
        }
        var shop=read("/shop.yml");
        assertEquals(8,shop.getInt("facilities.assistant"));
        assertEquals(12,shop.getInt("facilities.bridge"));
        assertEquals(12,shop.getInt("facilities.recall"));
        var c=read("/config.yml");
        c.set("bed.repair-seconds",0);assertThrows(IllegalArgumentException.class,()->new BaseSettings(c));
    }
    @Test void engineerUsesBothBedCellsWithInclusiveDiagonalCornersOnEveryMap()throws Exception{
        var r=new BaseSettings(read("/config.yml"));
        Field[] maps;
        try(var reader=new InputStreamReader(Objects.requireNonNull(getClass().getResourceAsStream("/maps/arenas.json")),StandardCharsets.UTF_8)){
            maps=new com.google.gson.Gson().fromJson(reader,Field[].class);
        }
        int beds=0;
        for(var map:maps)for(var base:map.bases()){
            var a=base.foot();var b=base.head();
            assertEquals(1,Math.abs(a.x()-b.x())+Math.abs(a.z()-b.z()));
            int count=0;
            for(int x=a.x()-9;x<=a.x()+9;x++)for(int z=a.z()-9;z<=a.z()+9;z++){
                var d1=Math.max(Math.abs(x-a.x()),Math.abs(z-a.z()));
                var d2=Math.max(Math.abs(x-b.x()),Math.abs(z-b.z()));
                boolean in=r.inEngineerRange(base,x,z);
                assertEquals(Math.min(d1,d2)<=6,in,map.id()+" "+base.color()+" "+x+","+z);
                if(in)count++;
            }
            assertEquals(14*13,count);
            beds++;
        }
        assertEquals(24,beds);
    }
    @Test void oldAnnulusCannotKeepABlindSpotOrOverrideNewMargin()throws Exception{
        var c=new YamlConfiguration();
        c.set("base.bridge.min-radius",6);
        c.set("base.bridge.radius",40);
        c.set("base.bridge.interval-seconds",2);
        c.set("base.bridge.enemy-age-seconds",75);
        var r=new BaseSettings(c);
        assertEquals(6,r.bedMargin);
        assertEquals(40,r.repairEvery);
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
    @Test void oneHeartRestorationCannotReopenRepairs(){
        var b=new BedState(3,600);
        assertFalse(b.restoreSingle());
        b.remove();assertTrue(b.restoreSingle());assertEquals(1,b.hearts());
        assertEquals(1,b.max);assertFalse(b.repair());assertTrue(b.repaired());
        assertEquals(BROKEN,b.strike(10));assertFalse(b.standing());
    }
}
