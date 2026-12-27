package cn.xianjian.islandbeds;

import java.util.*;
import org.bukkit.*;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.*;

/** One inventory object per page per team. No copied views, so concurrent edits are native chest operations. */
final class TeamVault {
    static final int SIZE=54, GROUP=45;
    final Side side;
    final List<Inventory> pages=new ArrayList<>();
    private record Transfer(Inventory page,Honours owner,int[] before){}
    private Transfer pending;
    TeamVault(Side side){this.side=side;append();}
    private Inventory append(){
        int n=pages.size()+1;
        var inv=Bukkit.createInventory(null,SIZE,Ui.c(side.name+" §8队伍箱 "+n+"  §6F 翻页"));
        pages.add(inv);
        return inv;
    }
    boolean owns(Inventory inventory){return pages.contains(inventory);}
    private static int[] contents(Inventory page){
        int[] totals=new int[Honours.KINDS];
        for(var item:page.getStorageContents()){
            if(Ui.empty(item))continue;
            int i=Honours.resource(item.getType());
            if(i>=0&&Ui.kind(item).isEmpty())totals[i]+=item.getAmount();
        }
        return totals;
    }
    // Bukkit dispatches the click before committing it. Resolve the previous operation before
    // another viewer, page or automatic delivery can touch the vault, even in the same tick.
    void observe(Inventory page,Honours owner){
        if(!owns(page))return;
        settle();
        pending=new Transfer(page,owner,contents(page));
    }
    void settle(){
        var change=pending;
        if(change==null)return;
        pending=null;
        var after=contents(change.page);
        for(int i=0;i<after.length;i++)change.owner.transfer(i,after[i]-change.before[i]);
    }
    void receiveParcel(ItemStack stack,Fighter sender){
        deposit(stack);
        if(Ui.kind(stack).isEmpty())sender.honours.transfer(Honours.resource(stack.getType()),stack.getAmount());
    }
    void expandIfFull(){
        if(pages.getLast().firstEmpty()<0)append();
    }
    // No buttons occupy storage cells. Existing stacks across all pages are filled before growing.
    void deposit(ItemStack stack){
        settle();
        ItemStack rest=stack.clone();
        if(Ui.empty(rest))return;
        for(Inventory page:pages){
            var left=page.addItem(rest);
            if(left.isEmpty()){expandIfFull();return;}
            rest=left.get(0);
        }
        while(!Ui.empty(rest)){
            var left=append().addItem(rest);
            if(left.isEmpty())break;
            rest=left.get(0);
        }
        expandIfFull();
    }
    int stock(Material type){
        int total=0;
        for(var inv:pages)for(ItemStack stack:inv.getStorageContents())
            if(!Ui.empty(stack)&&stack.getType()==type)total+=stack.getAmount();
        return total;
    }
    void open(Player p,int index){
        expandIfFull();
        int page=Math.floorMod(index,pages.size());
        p.openInventory(pages.get(page));
        Ui.bar(p,"§e队伍箱 "+(page+1)+"/"+pages.size()+"  §f指向格子按 F 翻页  §7空手潜行右键箱子选页");
    }
    void next(Match game,Player p,Inventory current){
        int index=pages.indexOf(current);
        if(index<0||!Ui.empty(p.getItemOnCursor()))return;
        game.plugin.later(()->{
            if(!valid(game,p,current))return;
            expandIfFull();
            if(pages.size()==1){Ui.bar(p,"§e队伍箱共 1 页  §7本页装满时自动扩容");return;}
            open(p,index+1);
        });
    }
    private boolean valid(Match g,Player p,Inventory current){
        if(!p.isOnline()||g.plugin.match(p)!=g||p.getOpenInventory().getTopInventory()!=current||
            !Ui.empty(p.getItemOnCursor()))return false;
        var f=g.member(p);
        return g.canPlay(f)&&f.team.vault==this;
    }
    void pick(Match game,Player p,int group){
        expandIfFull();
        int start=group*GROUP;
        if(start<0||start>=pages.size())return;
        var menu=new Index(game,this,group,p.getUniqueId());
        for(int i=start;i<Math.min(pages.size(),start+GROUP);i++){
            var inv=pages.get(i);
            int n=0;
            for(var s:inv.getStorageContents())if(!Ui.empty(s))n++;
            menu.inv.setItem(i-start,Ui.icon(n==SIZE?Material.BARREL:Material.CHEST,"§e第 "+(i+1)+" 页",
                "§f已用 "+n+" / 54 格","§a点击打开本页"));
        }
        if(group>0)menu.inv.setItem(45,Ui.icon(Material.ARROW,"§e上一组"));
        menu.inv.setItem(49,Ui.icon(Material.BOOK,"§f共有 "+pages.size()+" 页","§7队伍共享，装满自动增加新页"));
        if(start+GROUP<pages.size())menu.inv.setItem(53,Ui.icon(Material.ARROW,"§e下一组"));
        p.openInventory(menu.inv);
    }
    static final class Index implements InventoryHolder {
        final Match game;
        final TeamVault vault;
        final int group;
        final UUID owner;
        final Inventory inv;
        Index(Match game,TeamVault vault,int group,UUID owner){
            this.game=game;this.vault=vault;this.group=group;this.owner=owner;
            inv=Bukkit.createInventory(this,SIZE,Ui.c(vault.side.name+" §8队伍箱 · 选择页码"));
        }
        public Inventory getInventory(){return inv;}
        void click(InventoryClickEvent e){
            e.setCancelled(true);
            if(!(e.getWhoClicked() instanceof Player p)||!p.getUniqueId().equals(owner)||
                e.isShiftClick()||!e.isLeftClick()&&!e.isRightClick())return;
            int slot=e.getRawSlot();
            if(slot<0||slot>=SIZE||Ui.empty(inv.getItem(slot)))return;
            game.plugin.later(()->{
                if(!vault.valid(game,p,inv))return;
                if(slot<GROUP)vault.open(p,group*GROUP+slot);
                else if(slot==45||slot==53)vault.pick(game,p,group+(slot==45?-1:1));
            });
        }
    }
}
