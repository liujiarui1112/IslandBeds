package cn.xianjian.islandbeds;

import static org.junit.jupiter.api.Assertions.*;
import java.util.*;
import org.bukkit.Material;
import org.junit.jupiter.api.Test;

final class HonoursTest {
    private static Honours.Entry player(String name,Side side,Honours h,int kills){
        return new Honours.Entry(side,name,kills,h);
    }
    private static String table(Honours.Entry... players){
        return String.join("\n",Honours.table(List.of(players)).stream().map(Honours.Line::text).toList()).replaceAll("§.","");
    }
    @Test void noWinnersAtZeroAndNoStateAcrossRounds(){
        assertEquals("",table(player("Solo",Side.B,new Honours(),0)));
        var h=new Honours();h.tasks=4;
        assertTrue(table(player("Solo",Side.B,h,0)).contains("首席工程师"));
        assertEquals("",table(player("Solo",Side.B,new Honours(),0)));
    }
    @Test void highestAndTiesInTeamOrderWithEveryRepairer(){
        var a=new Honours();var b=new Honours();var c=new Honours();
        a.strikes=b.strikes=3;c.strikes=2;
        b.defences=4;a.defences=3;
        c.tasks=1;
        a.energy=c.energy=9;b.energy=1;
        a.repaired=b.repaired=c.repaired=true;
        String[] rows=table(player("Cee",Side.G,c,5),player("Bee",Side.B,b,5),player("Aye",Side.R,a,3)).split("\n");
        assertEquals(6,rows.length);
        assertTrue(rows[0].contains("睡眠毁灭者 并列  拆毁 3 床  Aye · Bee"));
        assertTrue(rows[1].contains("战斗大师 并列  总击杀 5 人  Bee · Cee"));
        assertTrue(rows[2].contains("金牌守卫  在己方基地歼灭外敌 4 人  Bee"));
        assertTrue(rows[3].contains("首席工程师  完成 1 个基地任务  Cee"));
        assertTrue(rows[4].contains("亡灵领袖 并列  共获取 9 点灵能  Aye · Cee"));
        assertTrue(rows[5].contains("起死回生 并列  成功维修队伍床  红队 Aye · 蓝队 Bee · 绿队 Cee"));
    }
    @Test void everyLineHasItsOwnRulesAndNeverExposesRatings(){
        var a=new Honours();
        a.strikes=a.defences=a.tasks=a.energy=1;
        a.repaired=true;a.transfer(0,4);
        var lines=Honours.table(List.of(player("Solo",Side.Y,a,1)));
        assertEquals(8,lines.size());
        var phrases=List.of("颗心","最终击杀","10 秒","最终交任务","花掉","维修套件","鹦鹉","鹦鹉");
        for(int i=0;i<lines.size();i++){
            var row=lines.get(i);
            assertTrue(row.explanation().contains(phrases.get(i)));
            assertFalse(row.text().contains("并列"));
            assertFalse(row.explanation().contains("评级"));
        }
    }
    @Test void equalWeightForEachUnitOfStockAndShowEveryBreakdown(){
        var a=new Honours();var b=new Honours();var c=new Honours();
        a.transfer(Honours.resource(Material.IRON_INGOT),21);
        b.transfer(Honours.resource(Material.GOLD_INGOT),7);
        b.transfer(Honours.resource(Material.DIAMOND),4);
        b.transfer(Honours.resource(Material.EMERALD),10);
        c.transfer(Honours.resource(Material.EMERALD),20);
        c.transfer(Honours.resource(Material.EGG),800);
        String text=table(player("Aye",Side.R,a,0),player("Bee",Side.B,b,0),player("Cee",Side.G,c,0));
        assertTrue(text.contains("后勤部长 并列  累计放入 21 个矿物  Aye\n   铁锭 21"));
        assertTrue(text.contains("铁锭 21  金锭 0  钻石 0  绿宝石 0"));
        assertTrue(text.contains("后勤部长 并列  累计放入 21 个矿物  Bee"));
        assertTrue(text.contains("铁锭 0  金锭 7  钻石 4  绿宝石 10"));
        assertFalse(text.contains("Cee"));
    }
    @Test void repackingDoesNotCountAndReturningAutoStockIsNotDonating(){
        var a=new Honours();
        a.transfer(0,-34);a.transfer(0,34);
        assertEquals(0,a.supplies());
        a.transfer(0,16);
        for(int i=0;i<100;i++){a.transfer(0,-64);a.transfer(0,64);}
        assertEquals(16,a.supplies());
        a.transfer(0,-4);a.transfer(0,8);
        assertEquals(20,a.supplies());
        a.transfer(1,-7);a.transfer(2,3);a.transfer(3,5);
        assertEquals(28,a.supplies());
    }
}
