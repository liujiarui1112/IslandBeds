package cn.xianjian.islandbeds;

import java.util.*;
import org.bukkit.*;
import org.bukkit.entity.*;
import org.bukkit.event.inventory.*;
import org.bukkit.inventory.*;
import org.bukkit.util.Vector;

/** Cargo belongs to the flight after dispatch. A sender's death or departure
 * must never cancel it. The entity and the menu are views of that one cargo. */
final class Deliveries {
    static final int WAIT_TICKS=60*20;
    static final double STEP=4.0/20;
    private final Match game;
    private final Map<UUID,Parcel> flights=new LinkedHashMap<>();
    private static final class Parcel {
        final Parrot bird;
        final Fighter sender;
        final ItemStack sample;
        Fighter recipient;
        int remaining,expires;
        Parcel(Parrot bird,Fighter sender,Fighter recipient,ItemStack sample,int amount){
            this.bird=bird;this.sender=sender;this.recipient=recipient;
            this.sample=sample.asOne();remaining=amount;
        }
        boolean waiting(){return expires!=0;}
    }
    Deliveries(Match game){this.game=game;}
    boolean eligible(Fighter sender,Fighter recipient){
        if(!game.canPlay(recipient)||recipient==sender||recipient.team!=sender.team)return false;
        Player p=recipient.online();
        return p!=null&&p.getWorld()==game.world&&game.plugin.match(p)==game;
    }
    private static Parrot.Variant colour(Side s){
        return switch(s){
            case R->Parrot.Variant.RED;case G->Parrot.Variant.GREEN;
            case B->Parrot.Variant.BLUE;case Y->Parrot.Variant.GRAY;
        };
    }
    private static String target(Parcel q){return q.recipient==null?"队伍箱":q.recipient.name;}
    private static void label(Parcel q){
        String message=q.waiting()?"§e右键收件  §f"+q.remaining+" 件":"§f飞往 "+target(q);
        q.bird.customName(Ui.c(q.sender.team.side.tint+"✉ "+q.sender.name+"  "+message));
        q.bird.setCustomNameVisible(true);
    }
    boolean launch(Player p,Fighter sender,Fighter recipient,ItemStack sample,int amount){
        Location origin=p.getEyeLocation().add(0,.35,0);
        var bird=game.world.spawn(origin,Parrot.class,a->{
            Ui.tag(a,"delivery");a.setAI(false);a.setAware(false);a.setGravity(false);
            a.setCollidable(false);a.setNoPhysics(true);a.setInvulnerable(true);a.setRemoveWhenFarAway(false);
            a.setSilent(true);a.setCanPickupItems(false);a.setVariant(colour(sender.team.side));
        });
        if(!bird.isValid()){bird.remove();return false;}
        var q=new Parcel(bird,sender,eligible(sender,recipient)?recipient:null,sample,amount);
        label(q);flights.put(bird.getUniqueId(),q);
        return true;
    }
    static Vector step(Vector from,Vector goal){
        Vector delta=goal.clone().subtract(from);
        return delta.lengthSquared()<=STEP*STEP?goal.clone():from.clone().add(delta.normalize().multiply(STEP));
    }
    // Keep the bird at eye level and one block in front even if the player
    // looks straight up. Near a wall, choose a free spot within reach.
    private Location front(Player receiver){
        var eye=receiver.getEyeLocation().subtract(0,.27,0);
        for(int turn:new int[]{0,45,-45,90,-90,135,-135,180}){
            var loc=eye.clone().add(Mounts.steer(eye.getYaw()+turn,1,0));
            if(loc.getBlock().isPassable()&&loc.clone().add(0,.48,0).getBlock().isPassable()){
                loc.setYaw(eye.getYaw()+turn+180);loc.setPitch(0);return loc;
            }
        }
        return eye.add(0,.38,0);
    }
    private Location box(Parcel q){return q.sender.team.base.chest().at(game.world).add(0,1.15,0);}
    private void notice(Parcel q,String message){
        Player p=q.sender.online();
        if(p!=null&&game.plugin.match(p)==game)Ui.say(p,message);
    }
    private static void closeView(Parcel q){
        if(q.recipient==null)return;
        Player p=q.recipient.online();
        if(p!=null&&p.getOpenInventory().getTopInventory().getHolder() instanceof Inbox menu&&menu.parcel==q)
            p.closeInventory();
    }
    private void divert(Parcel q,String reason){
        if(q.recipient==null)return;
        var previous=q.recipient;
        closeView(q);
        q.recipient=null;q.expires=0;label(q);
        notice(q,"§e"+previous.name+" "+reason+"，剩余 "+q.remaining+" 件改送队伍箱。");
        if(previous.online()!=null&&game.canPlay(previous)&&reason.equals("收件超时"))
            Ui.say(previous.online(),"§e收件时间已到，剩余物品正在转送队伍箱。");
    }
    void unavailable(Fighter f){
        for(var q:flights.values())if(q.recipient==f)divert(q,"已离场或阵亡");
    }
    private void finish(Parcel q){
        flights.remove(q.bird.getUniqueId());q.bird.remove();
    }
    private void deposit(Parcel q){
        int n=q.remaining;
        while(q.remaining>0){
            int count=Math.min(q.remaining,q.sample.getMaxStackSize());
            q.sender.team.vault.receiveParcel(q.sample.asQuantity(count),q.sender);q.remaining-=count;
        }
        game.world.spawnParticle(Particle.HAPPY_VILLAGER,box(q),8,.2,.13,.2);
        notice(q,"§a快递已送达队伍箱 × "+n);finish(q);
    }
    void tick(){
        if(flights.isEmpty())return;
        for(var q:List.copyOf(flights.values())){
            if(!q.bird.isValid()){closeView(q);deposit(q);continue;}
            if(q.recipient!=null&&!eligible(q.sender,q.recipient))divert(q,"已离场或阵亡");
            if(q.waiting()&&game.age>=q.expires)divert(q,"收件超时");
            var receiver=q.recipient==null?null:q.recipient.online();
            Location from=q.bird.getLocation(),to=receiver==null?box(q):front(receiver);
            if(q.waiting()){
                // Once arrived it stays with the player, including when they turn.
                if(from.distanceSquared(to)>.00001||from.getYaw()!=to.getYaw())q.bird.teleport(to);
                if((q.expires-game.age)%20==0&&receiver.getOpenInventory().getTopInventory().getHolder() instanceof Inbox menu&&menu.parcel==q)
                    menu.draw();
                continue;
            }
            if(from.distanceSquared(to)>STEP*STEP){
                var delta=to.toVector().subtract(from.toVector());
                var next=step(from.toVector(),to.toVector()).toLocation(game.world).setDirection(delta);
                q.bird.teleport(next);q.bird.setBodyYaw(next.getYaw());
                continue;
            }
            if(receiver==null){deposit(q);continue;}
            q.bird.teleport(to);
            q.expires=game.age+WAIT_TICKS;label(q);
            Ui.sound(receiver,Sound.ENTITY_PARROT_AMBIENT,1.24f);
            Ui.say(receiver,"§a"+q.sender.name+" 的快递已到。§e右键面前的鹦鹉领取，60 秒后剩余物品转送队伍箱。");
        }
    }
    void interact(Player p,Entity bird){
        var q=flights.get(bird.getUniqueId());
        if(q==null||!game.canPlay(game.member(p)))return;
        if(q.recipient!=game.member(p)){Ui.fail(p,"只有指定收件人可以打开快递");return;}
        if(!q.waiting()){Ui.bar(p,"§e快递正在路上");return;}
        if(!Ui.empty(p.getItemOnCursor())||p.getEyeLocation().distanceSquared(bird.getLocation())>10)return;
        p.openInventory(new Inbox(p,q).inv);
    }
    final class Inbox implements InventoryHolder {
        final Player owner;
        final Parcel parcel;
        final Inventory inv;
        Inbox(Player owner,Parcel q){
            this.owner=owner;parcel=q;
            inv=Bukkit.createInventory(this,27,Ui.c("§8快递收件  §3◆  "+q.sender.name));
            draw();
        }
        public Inventory getInventory(){return inv;}
        boolean valid(Match g,Player p){
            return g==game&&p==owner&&parcel.waiting()&&game.age<parcel.expires&&parcel.remaining>0&&
                parcel.recipient==game.member(p)&&eligible(parcel.sender,parcel.recipient)&&
                flights.get(parcel.bird.getUniqueId())==parcel;
        }
        void draw(){
            inv.clear();
            inv.setItem(4,Ui.icon(Material.CLOCK,"§e剩余 "+Rules.time(Math.max(0,parcel.expires-game.age)),
                "§7寄件人  §f"+parcel.sender.name,"§7未取完的物品会转送队伍箱"));
            inv.setItem(11,Ui.icon(Material.FEATHER,"§b领取 1 个"));
            inv.setItem(13,parcel.sample.asQuantity(Math.min(parcel.remaining,parcel.sample.getMaxStackSize())));
            inv.setItem(15,Ui.icon(Material.LIME_DYE,"§a全部领取 × "+parcel.remaining,"§7背包满时可腾出空间后再领"));
            inv.setItem(26,Ui.icon(Material.BARRIER,"§e稍后再领"));
        }
        private void closeLater(){
            game.plugin.later(()->{if(owner.isOnline()&&owner.getOpenInventory().getTopInventory()==inv)owner.closeInventory();});
        }
        void click(InventoryClickEvent e){
            e.setCancelled(true);
            if(e.getWhoClicked()!=owner||!valid(game,owner)||!Ui.empty(e.getCursor())
                    ||(!e.isLeftClick()&&!e.isRightClick())||e.getClick()==ClickType.DOUBLE_CLICK)return;
            int slot=e.getRawSlot();
            if(slot==26){closeLater();return;}
            if(slot!=11&&slot!=13&&slot!=15)return;
            int limit=slot==11||slot==13&&e.isRightClick()?1:parcel.remaining;
            int taken=0;
            while(taken<limit&&owner.getInventory().addItem(parcel.sample.asOne()).isEmpty()){
                taken++;parcel.remaining--;
            }
            if(taken==0){Ui.fail(owner,"背包已满，腾出空间后可再次领取");return;}
            if(parcel.remaining>0){
                draw();label(parcel);Ui.ok(owner,"已领取 "+taken+" 个，还剩 "+parcel.remaining+" 个");return;
            }
            finish(parcel);closeLater();
            Ui.ok(owner,"快递已全部领取");
            notice(parcel,"§a"+owner.getName()+" 已签收快递。");
        }
    }
    void clear(){
        for(var q:flights.values()){closeView(q);q.bird.remove();}
        flights.clear();
    }
}
