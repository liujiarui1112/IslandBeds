package cn.xianjian.islandbeds;

import java.util.*;
import org.bukkit.*;
import org.bukkit.entity.*;
import org.bukkit.event.inventory.*;
import org.bukkit.inventory.*;
import org.bukkit.inventory.meta.SkullMeta;

/** The menu only previews items. Expense and delivery are committed on the same
 * game tick from a freshly checked storage snapshot, never from a GUI item. */
final class Courier {
    static final int LIMIT=5, CHANNEL=60, COOLDOWN=15*20;
    private final Match game;
    private record Order(ItemStack sample,int amount,int due,Fighter recipient){}
    private final Map<Fighter,Order> orders=new HashMap<>();
    final Deliveries flights;
    Courier(Match game){this.game=game;flights=new Deliveries(game);}
    static boolean allowed(ItemStack s){
        return !Ui.empty(s)&&!Gear.bound(s)&&!"courier".equals(Ui.kind(s));
    }
    static int available(ItemStack[] bag,ItemStack sample){
        int amount=0;
        for(ItemStack stack:bag)if(sample.isSimilar(stack))amount+=stack.getAmount();
        return Math.min(LIMIT,amount);
    }
    static ItemStack[] spend(ItemStack[] contents,ItemStack sample,int count){
        if(!allowed(sample)||count<1||count>LIMIT)return null;
        ItemStack[] result=contents.clone();
        boolean ticket=false;
        for(int i=0;i<contents.length;i++){
            ItemStack stack=contents[i];if(Ui.empty(stack))continue;
            int take=0;
            if(!ticket&&"courier".equals(Ui.kind(stack))){ticket=true;take=1;}
            else if(count>0&&sample.isSimilar(stack)){take=Math.min(count,stack.getAmount());count-=take;}
            if(take>0)result[i]=take==stack.getAmount()?null:stack.asQuantity(stack.getAmount()-take);
        }
        return ticket&&count==0?result:null;
    }
    final class Menu implements InventoryHolder {
        final Player owner;
        final Fighter fighter;
        final Inventory inv=Bukkit.createInventory(this,27,Ui.c("§8快递鹦鹉   §3◆   选择收件处"));
        final Map<Integer,Fighter> destinations=new LinkedHashMap<>();
        Fighter recipient;
        ItemStack sample;
        int amount;
        boolean sent;
        Menu(Player p,Fighter f){
            owner=p;fighter=f;
            int slot=4;
            for(var other:game.roster.values())if(flights.eligible(f,other))destinations.put(slot++,other);
            draw();
        }
        public Inventory getInventory(){return inv;}
        boolean valid(Match g,Player p){return g==game&&owner==p&&game.member(p)==fighter&&game.canPlay(fighter);}
        private void draw(){
            inv.clear();
            inv.setItem(0,Ui.icon(Material.WRITABLE_BOOK,"§e先选收件处，再点背包里的货物",
                "§7每次同一种物品 1～5 个，附魔须相同","§7打包 3 秒，受伤中断，起飞后冷却 "+COOLDOWN/20+" 秒",
                "§7飞行速度每秒 4 格，队友右键鹦鹉收件","§7队友阵亡、离场或到达 60 秒后转送队伍箱"));
            inv.setItem(2,Ui.icon(Material.CHEST,recipient==null?"§a✔ 基地队伍箱":"§e基地队伍箱","§7抵达基地后自动入箱"));
            for(var en:destinations.entrySet()){
                Fighter f=en.getValue();var player=f.online();
                boolean live=flights.eligible(fighter,f);
                var icon=Ui.icon(live?Material.PLAYER_HEAD:Material.GRAY_DYE,
                    !live?"§8"+f.name+" 暂不可收件":(f==recipient?"§a✔ ":"§e")+f.name,"§7寄给本队存活队友");
                if(live)icon.editMeta(SkullMeta.class,m->m.setOwningPlayer(player));
                inv.setItem(en.getKey(),icon);
            }
            inv.setItem(11,Ui.icon(Material.RED_STAINED_GLASS_PANE,"§c减少 1 个"));
            inv.setItem(13,sample==null?Ui.icon(Material.BUNDLE,"§7等待选货"):sample.asQuantity(amount));
            inv.setItem(15,Ui.icon(Material.LIME_STAINED_GLASS_PANE,"§a增加 1 个"));
            inv.setItem(22,Ui.icon(sample==null?Material.GRAY_DYE:Material.LIME_DYE,
                sample==null?"§7请先选择物品":"§a确认寄出 × "+amount,"§f收件处  §e"+(recipient==null?"基地队伍箱":recipient.name),"§7起飞时扣除 1 只快递鹦鹉"));
            inv.setItem(26,Ui.icon(Material.BARRIER,"§c取消"));
        }
        void click(InventoryClickEvent e){
            e.setCancelled(true);
            if(sent||!valid(game,owner)||e.getWhoClicked()!=owner||e.getView().getTopInventory()!=inv||
                    (e.getClick()!=ClickType.LEFT&&e.getClick()!=ClickType.RIGHT))return;
            int raw=e.getRawSlot();
            if(raw==2){recipient=null;draw();return;}
            if(destinations.containsKey(raw)){
                Fighter next=destinations.get(raw);
                if(!flights.eligible(fighter,next)){draw();Ui.fail(owner,"该队友暂时无法收件");return;}
                recipient=next;draw();return;
            }
            if(raw==26){game.plugin.later(()->{if(owner.getOpenInventory().getTopInventory()==inv)owner.closeInventory();});return;}
            var bag=owner.getInventory().getStorageContents();
            if(raw>=inv.getSize()&&e.getSlot()>=0&&e.getSlot()<bag.length){
                var selected=bag[e.getSlot()];
                if(!allowed(selected)){Ui.fail(owner,"请选择可存入队伍箱的物品，不能寄鹦鹉或绑定道具");return;}
                sample=selected.asOne();amount=available(bag,sample);
            }else if(sample!=null){
                int total=available(bag,sample);
                if(total==0){sample=null;amount=0;draw();return;}
                if(raw==11)amount=Math.max(1,amount-1);
                if(raw==15)amount=Math.min(total,amount+1);
                if(raw==22&&ready(owner,fighter)){
                    if(recipient!=null&&!flights.eligible(fighter,recipient)){
                        recipient=null;draw();Ui.fail(owner,"队友已离场或阵亡，请确认收件处");return;
                    }
                    if(spend(bag,sample,amount)==null){Ui.fail(owner,"物品不足，请重新选择");return;}
                    sent=true;
                    orders.put(fighter,new Order(sample,amount,game.age+CHANNEL,recipient));
                    game.plugin.later(()->{if(owner.getOpenInventory().getTopInventory()==inv)owner.closeInventory();});
                    Ui.bar(owner,"§e鹦鹉正在打包 · 3 秒");return;
                }
            }
            draw();
        }
    }
    private boolean ready(Player p,Fighter f){
        if(orders.containsKey(f)){Ui.fail(p,"鹦鹉正在打包");return false;}
        if(f.courierUntil>game.age){Ui.fail(p,"快递鹦鹉冷却中，还剩 "+Rules.time(f.courierUntil-game.age));return false;}
        return true;
    }
    void open(Player p,Fighter f){if(ready(p,f))p.openInventory(new Menu(p,f).inv);}
    void cancel(Fighter f,boolean hurt){
        if(orders.remove(f)!=null&&hurt&&f.online()!=null)Ui.fail(f.online(),"受伤，快递中断 · 未消耗物品");
    }
    void leave(Fighter f){
        cancel(f,false);flights.unavailable(f);
        for(var e:orders.entrySet()){
            var order=e.getValue();if(order.recipient!=f)continue;
            e.setValue(new Order(order.sample,order.amount,order.due,null));
            if(e.getKey().online()!=null)Ui.say(e.getKey().online(),"§e收件人已离场或阵亡，改寄基地队伍箱。");
        }
    }
    void tick(){
        flights.tick();
        if(orders.isEmpty())return;
        for(var en:List.copyOf(orders.entrySet())){
            var f=en.getKey();var p=f.online();var order=en.getValue();
            if(!game.canPlay(f)||p==null||p.getWorld()!=game.world){cancel(f,false);continue;}
            int left=order.due-game.age;
            if(left>0){if(left%5==0)Ui.bar(p,"§e鹦鹉正在打包 · "+(left+19)/20+" 秒");continue;}
            orders.remove(f);
            var bag=p.getInventory();
            var after=spend(bag.getStorageContents(),order.sample,order.amount);
            if(after==null){Ui.fail(p,"物品或鹦鹉不足，快递已取消");continue;}
            if(!flights.launch(p,f,order.recipient,order.sample,order.amount)){
                Ui.fail(p,"快递鹦鹉无法起飞，未消耗物品");continue;
            }
            bag.setStorageContents(after);
            f.courierUntil=game.age+COOLDOWN;
            Ui.ok(p,"快递已起飞 × "+order.amount+" · 寄往 "+(order.recipient==null?"队伍箱":order.recipient.name)+" · 冷却 "+COOLDOWN/20+" 秒");
        }
    }
    void clear(){orders.clear();flights.clear();}
}
