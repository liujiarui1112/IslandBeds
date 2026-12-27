package cn.xianjian.islandbeds;

import java.util.*;
import org.bukkit.*;
import org.bukkit.entity.Player;
import org.bukkit.inventory.*;
import org.bukkit.inventory.meta.BookMeta;
import static cn.xianjian.islandbeds.BaseRound.Kind;

/** Loans occupy two ordinary hotbar slots and never replace a real item. */
final class TaskKit {
    static final String TOOL="base-task-tool",BOOK="base-task-book";
    static boolean loan(ItemStack item){
        String id=Ui.kind(item);
        return TOOL.equals(id)||BOOK.equals(id);
    }
    static Material icon(Kind k){
        return switch(k){
            case SORT->Material.CHEST;
            case ORE->Material.AMETHYST_SHARD;
            case PATROL->Material.TRIPWIRE_HOOK;
            case ANGLING->Material.FISHING_ROD;
            case MOLE->Material.WOODEN_SHOVEL;
            case AIR->Material.SNOWBALL;
            case SOUL->Material.GLASS_BOTTLE;
        };
    }
    static String toolName(Kind k){
        return switch(k){
            case SORT->"分拣箱";
            case ORE->"探矿仪";
            case PATROL->"巡检扳手";
            case ANGLING->"虚空鱼竿";
            case MOLE->"地鼠锤";
            case AIR->"训练雪球";
            case SOUL->"灵魂瓶";
        };
    }
    static String intro(Kind k){
        return switch(k){
            case SORT->"把 16 件物资送进对应的分类箱";
            case ORE->"在 5×5 矿区找出 2 颗钻石";
            case PATROL->"到 5 个标记旁右键检查";
            case ANGLING->"去岛边向虚空抛竿，钓到 3 条鱼";
            case MOLE->"点中出现的蠹虫，共 12 次";
            case AIR->"用无限雪球击破 8 个气球中的 5 个";
            case SOUL->"在 5 处蓝色灵魂旁各收集 2 秒";
        };
    }
    static String reward(Kind k){
        return k==Kind.ANGLING?"随机一种 · 6 金 / 1 钻 / 2 烈焰弹 / 1 搭桥蛋":k.reward.text;
    }
    static String guide(Kind k){
        return switch(k){
            case SORT->"先点左边的物资，\n再点右边同类的箱子。\n\n箱子上写有分类名。\n点错可以重新选。\n不用自己的材料。";
            case ORE->"点击石块探矿。\n数字表示到最近一颗\n未发现钻石的步数。\n每步横走或竖走一格。\n\n找到第一颗后，\n数字会自动更新。";
            case PATROL->"拿起扳手，跟随标记\n前往五处检查点。\n\n走近后右键一次。\n顺序不限，完成后\n对应标记会消失。";
            case ANGLING->"走到岛边，朝虚空\n右键抛竿。等浮漂\n冒绿光、提示收竿时，\n再次右键。\n\n错过鱼讯可重新抛竿。\n不用走下岛。";
            case MOLE->"右键地鼠锤打开界面。\n在方格里点击发亮的\n蠹虫图标。\n\n每只停留两秒，\n点错或错过不扣分。";
            case AIR->"到床附近的开阔处，\n面向中岛，抬头寻找\n缓慢飘动的气球。\n\n瞄准后右键投雪球。\n雪球无限，仅能打气球。";
            case SOUL->"拿灵魂瓶靠近蓝光，\n右键开始收集。\n保持手持并停留两秒。\n\n受伤或离开会中断。\n本队每局最多完成两次。";
        };
    }
    private static ItemStack manual(Kind k){
        var book=Ui.icon(Material.WRITTEN_BOOK,"§6玩法说明书 §8· §f"+k.title,
            "§e右键阅读本任务规则","§7本轮结束时自动归还");
        book.editMeta(BookMeta.class,m->{
            m.title(Ui.c(k.title));m.author(Ui.c("基地委托中心"));
            m.addPages(Ui.c("§1§l"+k.title+"\n\n§0"+intro(k)+"\n\n"+guide(k)),
                Ui.c("§1§l全队奖励\n§0"+(k==Kind.ANGLING?"随机获得 6 金、1 钻、\n2 颗烈焰弹或搭桥蛋。":reward(k))+
                    "\n"+(k==Kind.SOUL?"灵能由本队共享。":"存入本队队伍箱。")+
                    "\n\n§1§l继续任务\n§0"+(k.outdoors()?"潜行右键任务道具":"右键任务道具")+
                    "\n或输入 /bw task。\n每轮 90 秒。取消、阵亡\n或离岛 10 格后自动归还。\n进度清零，队友可接手。"));
        });
        return Ui.tag(book,BOOK);
    }
    private static ItemStack tool(Kind k){
        ItemStack item=Ui.icon(icon(k),"§b"+toolName(k)+" §8· §f"+k.title,
            "§f"+intro(k),k.outdoors()?"§e右键使用，潜行右键查看任务":"§e右键打开小游戏，可反复打开",
            "§7仅限本队主岛 · 本轮结束自动归还");
        item.editMeta(m->{m.setEnchantmentGlintOverride(true);m.setUnbreakable(true);});
        return Ui.tag(item,TOOL);
    }
    static boolean give(Player p,Kind k){
        var inv=p.getInventory();
        var empties=new ArrayList<Integer>();
        for(int i=0;i<36;i++)if(Ui.empty(inv.getItem(i)))empties.add(i);
        if(empties.size()<2||!Ui.empty(p.getItemOnCursor())){
            Ui.fail(p,"请放下鼠标上的物品，背包留出两格再领取");return false;
        }
        var tool=tool(k);var book=manual(k);
        int first=empties.get(0),second=empties.get(1);
        if(first>8){inv.setItem(first,inv.getItem(7));first=7;}
        if(second>8){int move=first==8?7:8;inv.setItem(second,inv.getItem(move));second=move;}
        inv.setItem(first,tool);inv.setItem(second,book);
        inv.setHeldItemSlot(first);
        return true;
    }
    static void remove(Player p){
        var inv=p.getInventory();
        for(int i=0;i<inv.getSize();i++)if(loan(inv.getItem(i)))inv.setItem(i,null);
        if(loan(p.getItemOnCursor()))p.setItemOnCursor(null);
    }
}
