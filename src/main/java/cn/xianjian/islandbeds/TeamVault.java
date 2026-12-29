package cn.xianjian.islandbeds;

import java.util.*;
import org.bukkit.*;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.*;
import org.bukkit.inventory.*;

/** One inventory object per page per team. No copied views, so concurrent edits are native chest operations. */
final class TeamVault {
    static final int SIZE=54, FIRST=9, CAPACITY=SIZE-FIRST, GROUP=45;
    static final int PREV=0,NEXT=8;
    static boolean header(int raw){return raw>=0&&raw<FIRST;}
    static int destination(int current,int slot,int count){
        if(slot==PREV&&current>0)return current-1;
        if(slot==NEXT&&current>=0&&current+1<count)return current+1;
        return -1;
    }
    final Side side;
    final List<Inventory> pages=new ArrayList<>();
    private record Transfer(Inventory page,Honours owner,int[] before){}
    private Transfer pending;
    TeamVault(Side side){this.side=side;append();}
    private Inventory append(){
        int n=pages.size()+1;
        var inv=Bukkit.createInventory(null,SIZE,Ui.c(side.name+" §8队伍箱 · 第 "+n+" 页"));
        if(!pages.isEmpty()){
            pages.getLast().setItem(NEXT,Ui.tag(Ui.icon(Material.RED_STAINED_GLASS,"§c下一页"),"vault-next"));
            inv.setItem(PREV,Ui.tag(Ui.icon(Material.LIME_STAINED_GLASS,"§a上一页"),"vault-prev"));
        }
        pages.add(inv);
        return inv;
    }
    boolean owns(Inventory inventory){return pages.contains(inventory);}
    private static int[] contents(Inventory page){
        int[] totals=new int[Honours.KINDS];
        for(int slot=FIRST;slot<SIZE;slot++){
            var item=page.getItem(slot);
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
        if(change.page==pages.getLast())expandIfFull();
    }
    void receiveParcel(ItemStack stack,Fighter sender){
        deposit(stack);
        if(Ui.kind(stack).isEmpty())sender.honours.transfer(Honours.resource(stack.getType()),stack.getAmount());
    }
    void expandIfFull(){
        var last=pages.getLast();
        for(int slot=FIRST;slot<SIZE;slot++)if(Ui.empty(last.getItem(slot)))return;
        append();
    }
    // The header must stay truly empty between the two navigation buttons.
    // Vanilla addItem and shift insertion would start at slot 0.
    private static int insert(Inventory page,ItemStack source,int left,boolean blanks){
        int max=Math.min(source.getMaxStackSize(),page.getMaxStackSize());
        for(int slot=FIRST;slot<SIZE&&left>0;slot++){
            var old=page.getItem(slot);
            if(Ui.empty(old)!=blanks)continue;
            if(!blanks&&!old.isSimilar(source))continue;
            int existing=blanks?0:old.getAmount();
            int add=Math.min(max-existing,left);
            if(add<=0)continue;
            page.setItem(slot,source.asQuantity(existing+add));
            left-=add;
        }
        return left;
    }
    void deposit(ItemStack stack){
        settle();
        if(Ui.empty(stack))return;
        int left=stack.getAmount();
        for(var page:pages){
            left=insert(page,stack,left,false);
            if(left==0)return;
        }
        for(var page:pages){
            left=insert(page,stack,left,true);
            if(left==0)break;
        }
        while(left>0)left=insert(append(),stack,left,true);
        expandIfFull();
    }
    /** Called after checking equipment and task item restrictions. */
    void click(Match game,Player p,InventoryClickEvent e){
        var current=e.getView().getTopInventory();
        int index=pages.indexOf(current);
        if(index<0)return;
        int raw=e.getRawSlot();
        if(header(raw)){
            e.setCancelled(true);
            if(e.getClick()!=ClickType.LEFT&&e.getClick()!=ClickType.RIGHT)return;
            int dest=destination(index,raw,pages.size());
            if(dest<0||!Ui.empty(e.getCursor())||Ui.empty(e.getCurrentItem()))return;
            game.plugin.later(()->{if(valid(game,p,current))open(p,dest);});
            return;
        }
        if(raw<SIZE||e.getAction()!=InventoryAction.MOVE_TO_OTHER_INVENTORY)return;
        e.setCancelled(true);
        var item=e.getCurrentItem();
        if(Ui.empty(item)||!Ui.empty(e.getCursor())||Gear.bound(item))return;
        observe(current,game.member(p).honours);
        int left=insert(current,item,item.getAmount(),false);
        left=insert(current,item,left,true);
        e.setCurrentItem(left==0?null:item.asQuantity(left));
        settle();
    }
    int stock(Material type){
        int total=0;
        for(var inv:pages)for(int slot=FIRST;slot<SIZE;slot++){
            ItemStack stack=inv.getItem(slot);
            if(!Ui.empty(stack)&&stack.getType()==type)total+=stack.getAmount();
        }
        return total;
    }
    void open(Player p,int index){
        expandIfFull();
        int page=Math.floorMod(index,pages.size());
        p.openInventory(pages.get(page));
        Ui.bar(p,"§e队伍箱 "+(page+1)+"/"+pages.size()+
                (pages.size()>1?"  §f点击顶行玻璃翻页":"  §7满页自动扩容")+"  §7空手潜行右键选页");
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
            for(int slot=FIRST;slot<SIZE;slot++)if(!Ui.empty(inv.getItem(slot)))n++;
            menu.inv.setItem(i-start,Ui.icon(n==CAPACITY?Material.BARREL:Material.CHEST,"§e第 "+(i+1)+" 页",
                "§f已用 "+n+" / "+CAPACITY+" 格","§a点击打开本页"));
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
