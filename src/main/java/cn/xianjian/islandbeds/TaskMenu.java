package cn.xianjian.islandbeds;

import java.util.*;
import org.bukkit.*;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.*;
import org.bukkit.inventory.*;
import static cn.xianjian.islandbeds.BaseRound.Kind;

/** Virtual cells only. Neither the cursor nor the chest contains a tradable task material. */
final class TaskMenu implements InventoryHolder {
    static final int[] CARDS={11,13,15},BINS={14,16,23,25,33};
    static final Material[] GOODS={Material.IRON_INGOT,Material.GOLD_INGOT,Material.DIAMOND,Material.EMERALD,Material.WHITE_WOOL};
    static final Material[] BOXES={Material.LIGHT_GRAY_SHULKER_BOX,Material.YELLOW_SHULKER_BOX,
        Material.LIGHT_BLUE_SHULKER_BOX,Material.LIME_SHULKER_BOX,Material.WHITE_SHULKER_BOX};
    static final String[] LABEL={"§7铁锭","§6金锭","§b钻石","§a绿宝石","§f羊毛"};
    final BaseTasks tasks;
    final BaseTasks.Contract contract;
    final UUID owner;
    final BaseRound round;
    final Inventory inv;
    final boolean play;
    private int picked=-1;

    TaskMenu(BaseTasks tasks,BaseTasks.Contract c,Player player,boolean play){
        this.tasks=tasks;contract=c;round=c.round;owner=player.getUniqueId();this.play=play;
        inv=Bukkit.createInventory(this,play?54:27,Ui.c(play?"§8基地任务  §3◆  "+round.selected.title:"§8基地任务  §6◆  单人接取"));
        render();
    }
    public Inventory getInventory(){return inv;}
    private static ItemStack glow(ItemStack icon){
        icon.editMeta(meta->meta.setEnchantmentGlintOverride(true));return icon;
    }
    void clock(){
        String time=Rules.time(round.end-tasks.game.age);
        String progress=round.finished()?"§a本轮已完成":round.selected==null?"§e本轮三选一":
            "§b"+round.selected.title+"  §f"+round.progress+"/"+round.selected.goal;
        inv.setItem(4,Ui.icon(Material.CLOCK,progress,"§7距离刷新  §e"+time,
            "§7每轮 90 秒，同队同时限 1 人接取","§7关闭保留进度，取消则清零"));
    }
    void render(){
        inv.clear();
        var gray=Ui.icon(Material.GRAY_STAINED_GLASS_PANE," ");
        for(int i=0;i<9;i++)inv.setItem(i,gray);
        clock();
        inv.setItem(0,Ui.icon(Material.ARROW,play?"§e返回任务列表":"§e返回团队服务"));
        if(play){
            inv.setItem(8,Ui.icon(Material.WRITTEN_BOOK,"§6操作说明","§f"+TaskKit.intro(round.selected),
                "§7关闭后可再次右键"+TaskKit.toolName(round.selected),"§7进度保留至本轮结束"));
            if(round.selected==Kind.SORT)sortGrid();
            else mineGrid();
        }else cards();
        if(contract.equipped(owner))inv.setItem(play?53:26,Ui.icon(Material.RED_DYE,"§c§l取消任务",
            "§7收回工具和说明书，清空进度","§7保留原任务和倒计时，队友可接手",
            "§7阵亡或离开主岛 10 格也会归还","§e点击退回团队村民"));
    }
    private void cards(){
        boolean joined=contract.equipped(owner);
        for(int i=18;i<27;i++)inv.setItem(i,Ui.icon(Material.GRAY_STAINED_GLASS_PANE," "));
        for(int i=0;i<CARDS.length;i++){
            Kind k=round.offers.get(i);
            boolean current=k==round.selected,locked=round.selected!=null&&!current;
            String status=round.finished()?(current?"§a✔ 全队奖励已到账":"§7本轮已完成"):
                locked?"§7本队已选其他任务":joined?"§a点击继续任务":
                current?(round.owner()==null?"§e点击接手，从头开始":"§6"+tasks.ownerName(round)+" §7正在进行，归还后可接手"):
                "§e点击领取 · 同时限 1 人进行";
            String condition=k==Kind.SOUL?"§d每局限 2 次，已完成 "+contract.souls+" 次":"§7单人完成，奖励归全队";
            var card=Ui.icon(locked?Material.GRAY_DYE:TaskKit.icon(k),
                (locked?"§8":current?"§a§l":"§f§l")+k.title+"  "+k.tier(),
                "§f"+TaskKit.intro(k),"§7奖励  §a"+TaskKit.reward(k),condition,
                " ","§7领取  §b"+TaskKit.toolName(k)+" §7和 §6玩法说明书",status);
            inv.setItem(CARDS[i],current?glow(card):card);
        }
        inv.setItem(8,Ui.icon(Material.BARRIER,"§c关闭"));
        inv.setItem(22,Ui.icon(Material.BOOK,"§6任务说明","§7在自家主岛领取，背包需留 2 格",
            "§7用任务道具继续，右键说明书查看玩法","§7物资进队伍箱，灵能由本队共享",
            "§7仅给最终完成人记 §e1 分 §7· 首席工程师"));
    }
    static int cargoCell(int i){return 9+i/4*9+i%4;}
    static int gridCell(int i){return 11+i/5*9+i%5;}
    private void sortGrid(){
        if(round.cargo(picked)<0)picked=-1;
        for(int r=1;r<=4;r++)inv.setItem(9*r+4,Ui.icon(Material.GRAY_STAINED_GLASS_PANE," "));
        for(int i=0;i<16;i++){
            int type=round.cargo(i);
            var cell=type<0?Ui.icon(Material.LIME_STAINED_GLASS_PANE,"§a已入库"):
                Ui.icon(GOODS[type],LABEL[type],i==picked?"§e已选中，点击右侧同类箱子":"§f点击选择这件物资");
            inv.setItem(cargoCell(i),i==picked?glow(cell):cell);
        }
        for(int i=0;i<5;i++){
            var bin=Ui.icon(BOXES[i],LABEL[i]+"分类箱","§7先选左边物资，再点对应的箱子");
            inv.setItem(BINS[i],bin);
        }
        inv.setItem(49,Ui.icon(Material.HOPPER,picked<0?"§e先点左侧的一件物资":"§f已选  "+LABEL[round.cargo(picked)]+" §7→ 右侧对应箱子",
            "§7点错不扣分，任务不消耗背包物品"));
    }
    private void mineGrid(){
        boolean ore=round.selected==Kind.ORE;
        for(int i=0;i<25;i++){
            ItemStack tile;
            if(ore){
                int d=round.clue(i);
                if(d<0)tile=Ui.icon(Material.STONE,"§7未勘探","§e点击调查");
                else if(d==0)tile=glow(Ui.icon(Material.DIAMOND,"§b已发现钻石"));
                else{
                    Material m=d==1?Material.LIME_STAINED_GLASS_PANE:d<=3?Material.YELLOW_STAINED_GLASS_PANE:Material.ORANGE_STAINED_GLASS_PANE;
                    tile=Ui.icon(m,"§f最近钻石还有 §e"+d+" §f格","§7每步只横走或竖走 1 格");tile.setAmount(d);
                }
            }else tile=i==round.mole()?glow(Ui.icon(Material.SILVERFISH_SPAWN_EGG,"§e§l蠹虫 · 点我！")):
                Ui.icon(Material.BROWN_TERRACOTTA,"§8地洞");
            inv.setItem(gridCell(i),tile);
        }
        inv.setItem(27,ore?Ui.icon(Material.COMPASS,"§e数字是直走的总步数","§7横向格数 + 纵向格数","§7找到第一颗后，线索自动更新"):
            Ui.icon(Material.CLOCK,"§e点击发亮的蠹虫","§7每只停留 2 秒，点错不扣分"));
    }

    private void later(Player p,Runnable action){
        tasks.game.plugin.later(()->{
            if(p.isOnline()&&p.getOpenInventory().getTopInventory()==inv&&tasks.valid(p,this))action.run();
        });
    }
    void click(InventoryClickEvent event){
        event.setCancelled(true);
        if(!(event.getWhoClicked() instanceof Player p)||!tasks.valid(p,this)||
            event.getClick()!=ClickType.LEFT&&event.getClick()!=ClickType.RIGHT||!Ui.empty(event.getCursor()))return;
        int slot=event.getRawSlot();
        if(slot<0||slot>=inv.getSize())return;
        if(slot==0){
            later(p,()->{if(play)tasks.board(p);else tasks.game.plugin.shop.open(tasks.game,p,true);});
            return;
        }
        if(slot==(play?53:26)&&contract.equipped(owner)){
            later(p,()->{
                if(!contract.equipped(owner)||!round.open(tasks.game.age))return;
                p.closeInventory();tasks.giveBack(p,"取消了任务");Ui.ok(p,"任务已归还，进度已清零");
            });
            return;
        }
        if(!play){
            if(slot==8){later(p,p::closeInventory);return;}
            for(int i=0;i<CARDS.length;i++)if(slot==CARDS[i]){
                Kind k=round.offers.get(i);
                later(p,()->tasks.accept(p,contract,k));return;
            }
            return;
        }
        int age=tasks.game.age;
        if(!round.open(age))return;
        if(round.selected==Kind.SORT){
            for(int i=0;i<16;i++)if(slot==cargoCell(i)&&round.cargo(i)>=0){
                picked=i;sortGrid();Ui.sound(p,Sound.UI_BUTTON_CLICK,1.4f);return;
            }
            for(int i=0;i<BINS.length;i++)if(slot==BINS[i]){
                if(!round.sort(picked,i,age)){
                    Ui.fail(p,picked<0?"请先选左侧物资":"分类不符，换一个箱子试试");return;
                }
                picked=-1;tasks.changed(contract,p,true);return;
            }
        }else for(int i=0;i<25;i++)if(slot==gridCell(i)){
            if(round.selected==Kind.ORE&&round.dig(i,age)){
                boolean hit=round.clue(i)==0;
                if(!hit)Ui.bar(p,"§e距离最近的未发现钻石还有 "+round.clue(i)+" 格");
                tasks.changed(contract,p,hit);
            }else if(round.selected==Kind.MOLE&&round.whack(i,age))tasks.changed(contract,p,true);
            return;
        }
    }
}
