package cn.xianjian.islandbeds;

import static org.junit.jupiter.api.Assertions.*;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.logging.Logger;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

final class ShopUpgradeTest {
    private static final Logger LOG=Logger.getLogger("shop-test");
    @TempDir Path dir;

    private YamlConfiguration load(String text)throws Exception {
        var c=new YamlConfiguration();
        c.loadFromString(text);
        return c;
    }

    @Test void freshCatalogChargesFourGoldAndGivesOne()throws Exception {
        var shop=BaseTest.read("/shop.yml");
        assertEquals(List.of("GOLD",4,1),shop.getList("items.fireball"));
        assertEquals(List.of("GOLD",8,1),shop.getList("items.tnt"));
        assertEquals(List.of("GOLD",10,1),shop.getList("items.recall-scroll"));
        assertEquals(List.of("IRON",120,1),shop.getList("items.golem"));
        assertEquals(List.of("IRON",288,1),shop.getList("items.defense-turret"));
        assertEquals(List.of("GOLD",88,1),shop.getList("items.execution-axe"));
        for(var change:ShopUpgrade.Change.values())assertEquals(change.after,shop.getList(change.key),change.key);
        assertEquals(List.of("EMERALD",1,1),shop.getList("items.bridge"));
        assertTrue(ShopUpgrade.apply(shop).isEmpty());
        assertEquals(3,shop.getInt("shop-version"));
        assertEquals(10,shop.getInt("facilities.assistant"));
    }

    private static String added(String spaces,String nl) {
        return spaces+"double: [GOLD, 36, 1]"+nl+spaces+"wool-mask: [GOLD, 20, 1]"+nl+
            spaces+"courier: [GOLD, 12, 1]"+nl+spaces+"crazy-pig: [GOLD, 20, 1]"+nl+
            spaces+"safety-rope: [GOLD, 12, 1]"+nl+spaces+"execution-axe: [GOLD, 88, 1]"+nl+spaces+"defense-turret: [IRON, 288, 1]"+nl+
            spaces+"recall-scroll: [GOLD, 10, 1]"+nl;
    }

    @Test void migratesOnlyTheOldDefaultAndPreservesCommentsAndLineEndings()throws Exception {
        Path f=dir.resolve("shop.yml");
        for(String nl:List.of("\n","\r\n")){
            String original="\uFEFF# 商店"+nl+"items:"+nl+"  wool: [IRON, 7, 32]"+nl+
                "  fireball: [IRON, 40, 1]  # 一颗"+nl+"  tnt: [GOLD, 11, 1]"+nl;
            Files.writeString(f,original);
            var shop=load(original);
            var changes=ShopUpgrade.apply(shop);
            assertEquals(java.util.EnumSet.allOf(ShopUpgrade.Change.class),changes);
            assertEquals(List.of("GOLD",4,1),shop.getList("items.fireball"));
            ShopUpgrade.persist(f,original,changes,LOG);
            String result=Files.readString(f);
            assertEquals(original.replace("items:"+nl,"items:"+nl+added("  ",nl))
                .replace("[IRON, 40, 1]","[GOLD, 4, 1]")+"shop-version: 2"+nl,result);
            assertTrue(ShopUpgrade.apply(load(result)).isEmpty());
            assertTrue(ShopUpgrade.apply(load(result.replace("[GOLD, 4, 1]","[IRON, 40, 1]"))).isEmpty());
        }
    }

    @Test void ignoresCustomPriceQuantityAndMissingItems()throws Exception {
        for(String entry:List.of("[GOLD, 4, 1]","[IRON, 39, 1]","[IRON, 40, 2]","[EMERALD, 1, 1]","[]")){
            var cfg=load("items:\n  double: [GOLD, 67, 1]\n  wool-mask: [GOLD, 19, 1]\n  courier: [GOLD, 6, 1]\n  crazy-pig: [GOLD, 31, 1]\n  safety-rope: [GOLD, 12, 1]\n  recall-scroll: [GOLD, 14, 2]\n  execution-axe: [GOLD, 99, 1]\n  defense-turret: [IRON, 255, 1]\n  fireball: "+entry);
            String before=cfg.saveToString();
            assertTrue(ShopUpgrade.apply(cfg).isEmpty());
            assertEquals(before,cfg.saveToString());
        }
        assertTrue(ShopUpgrade.apply(new YamlConfiguration()).isEmpty());
    }

    @Test void bukkitBlockListsCanBeUpgraded()throws Exception {
        String original="items:\n  fireball:\n  - IRON\n  - 40\n  - 1\n  tnt: [GOLD, 8, 1]";
        Path f=Files.writeString(dir.resolve("shop.yml"),original);
        var changes=ShopUpgrade.apply(load(original));
        assertEquals(java.util.EnumSet.allOf(ShopUpgrade.Change.class),changes);
        ShopUpgrade.persist(f,original,changes,LOG);
        var next=load(Files.readString(f));
        assertEquals(List.of("GOLD",4,1),next.getList("items.fireball"));
        assertEquals(List.of("GOLD",8,1),next.getList("items.tnt"));
        assertTrue(ShopUpgrade.apply(next).isEmpty());
    }

    @Test void neverOverwritesAnEditMadeDuringStartup()throws Exception {
        String original="items:\n  fireball: [IRON, 40, 1]\n";
        String edited=original.replace("40","45");
        Path f=Files.writeString(dir.resolve("shop.yml"),edited);
        var changes=ShopUpgrade.apply(load(original));
        assertEquals(java.util.EnumSet.allOf(ShopUpgrade.Change.class),changes);
        ShopUpgrade.persist(f,original,changes,LOG);
        assertEquals(edited,Files.readString(f));
    }

    @Test void onlyFireballMigratesAndGolemKeepsItsExistingPrice()throws Exception {
        for(int mask=0;mask<4;mask++){
            boolean fire=(mask&1)!=0,golem=(mask&2)!=0;
            String original="items:\n  fireball: [IRON, "+(fire?40:33)+", 1]\n"+
                "  golem: [IRON, "+(golem?120:170)+", 1]\n  bridge: [EMERALD, 3, 5]\n";
            var f=Files.writeString(dir.resolve("shop.yml"),original);
            var shop=load(original);
            var changes=ShopUpgrade.apply(shop);
            assertEquals(ShopUpgrade.Change.values().length-(fire?0:1),changes.size());
            ShopUpgrade.persist(f,original,changes,LOG);
            String saved=Files.readString(f);
            if(!fire)assertEquals(original.replace("items:\n","items:\n"+added("  ","\n")),saved);
            var after=load(saved);
            assertEquals(fire?List.of("GOLD",4,1):List.of("IRON",33,1),after.getList("items.fireball"));
            assertEquals(List.of("IRON",golem?120:170,1),after.getList("items.golem"));
            assertEquals(List.of("EMERALD",3,5),after.getList("items.bridge"));
            assertTrue(ShopUpgrade.apply(after).isEmpty());
        }
    }

    @Test void oldShopWithMarkerGetsScrollOnceAndKeepsCustomOffers()throws Exception {
        String original="items: # 价格\r\n    fireball: [IRON, 40, 1]\r\n    golem: [IRON, 155, 1]\r\nshop-version: 2\r\n";
        Path f=Files.writeString(dir.resolve("shop.yml"),original);
        var shop=load(original);
        var changes=ShopUpgrade.apply(shop);
        assertEquals(java.util.EnumSet.complementOf(java.util.EnumSet.of(ShopUpgrade.Change.FIREBALL)),changes);
        assertEquals(List.of("GOLD",10,1),shop.getList("items.recall-scroll"));
        ShopUpgrade.persist(f,original,changes,LOG);
        String upgraded=Files.readString(f);
        assertEquals(original.replace("    fireball:", added("    ","\r\n")+"    fireball:"),upgraded);
        assertTrue(ShopUpgrade.apply(load(upgraded)).isEmpty());
    }

    @Test void specialLayoutGetsRuntimeScrollWithoutFileRewrite()throws Exception {
        String original="items: {golem: [IRON, 120, 1], tracker: [EMERALD, 2, 1]}";
        Path f=Files.writeString(dir.resolve("shop.yml"),original);
        var cfg=load(original);
        var changes=ShopUpgrade.apply(cfg);
        assertEquals(List.of("GOLD",10,1),cfg.getList("items.recall-scroll"));
        ShopUpgrade.persist(f,original,changes,LOG);
        assertEquals(original,Files.readString(f));
    }

    @Test void starAndScrollUseSeparateTimesAndShareCombatDelay()throws Exception {
        var config=BaseTest.read("/config.yml");
        var base=new BaseSettings(config);
        assertEquals(200,base.scrollChannel);
        assertEquals(60,base.channel);
        assertEquals(100,base.combat);
        assertEquals(1200,base.cooldown);
        config.set("base.recall.scroll-seconds",null);
        config.set("base.recall.channel-seconds",7);
        assertEquals(200,new BaseSettings(config).scrollChannel);
        config.set("base.recall.scroll-seconds",0);
        assertThrows(IllegalArgumentException.class,()->new BaseSettings(config));
    }

    @Test void oldGuardDefaultsUpgradeOnceWithoutChangingTheSavedConfiguration()throws Exception {
        var saved=BaseTest.read("/config.yml");
        saved.setDefaults(BaseTest.read("/config.yml"));
        for(Integer version:new Integer[]{null,1,2,3}){
            saved.set("config-version",version);
            saved.set("golem.damage-multiplier",.75);
            for(int restart=0;restart<2;restart++)assertEquals(.85,new Rules(saved).golemDamage);
            assertEquals(.75,saved.getDouble("golem.damage-multiplier"));
            for(double custom:new double[]{0,.5,.76,1,1.5}){
                saved.set("golem.damage-multiplier",custom);
                assertEquals(custom,new Rules(saved).golemDamage);
            }
        }
    }
    @Test void golemDamageDefaultsAndExplicitConfigAreValidated()throws Exception {
        var c=BaseTest.read("/config.yml");
        assertEquals(.85,new Rules(c).golemDamage);
        c.set("golem.damage-multiplier",null);
        assertEquals(.85,new Rules(c).golemDamage);
        c.set("golem.damage-multiplier",.75);
        assertEquals(.75,new Rules(c).golemDamage);
        c.set("golem.damage-multiplier",1.0);
        assertEquals(1.0,new Rules(c).golemDamage);
        c.set("golem.damage-multiplier",-1.0);
        assertThrows(IllegalArgumentException.class,()->new Rules(c));
    }
}
