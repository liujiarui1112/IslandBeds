package cn.xianjian.islandbeds;

import java.util.*;
import org.bukkit.*;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.*;
import org.bukkit.inventory.*;

/** One outgoing invitation per player. Incoming challenges never lock a recipient. */
final class DuelInvites {
    private final Match game;
    private final GhostDuels duels;
    private record Offer(UUID token,Fighter from,Fighter to,int until){}
    private final Map<UUID,Offer> offers=new HashMap<>();
    private final Map<UUID,Integer> last=new HashMap<>();
    private static final int REFRESH=40;

    DuelInvites(Match game,GhostDuels duels){this.game=game;this.duels=duels;}
    static ItemStack item(){
        return Ui.tag(Ui.icon(Material.BLAZE_ROD,"§b§l亡灵决斗","§f右键挑选其他队的阵亡玩家",
            "§7共用中岛圆环，击退 V，掉下圆环即负","§d胜者队伍 +1 灵能 §7· 淘汰队只娱乐"),"duel");
    }
    void command(Player p,String[] args){
        Fighter f=game.member(p);
        if(!duels.eligible(f)){Ui.say(p,"§7只有本局无床阵亡的玩家可以参加亡灵决斗。");return;}
        if(args.length==2&&args[1].equalsIgnoreCase("leave")){
            if(!duels.withdraw(f))cancel(f);
            return;
        }
        if(duels.busy(f)){Ui.say(p,"§e你已在圆环上。§7/bw duel leave 可结束本次决斗。");return;}
        if(args.length==1){open(p,f);return;}
        String action=args[1].toLowerCase(Locale.ROOT);
        if(args.length==3&&Set.of("accept","decline","cancel").contains(action)){
            for(Offer o:List.copyOf(offers.values()))if(o.token.toString().equals(args[2])){
                if(action.equals("cancel")&&o.from==f)expire(o,"邀请已撤回。");
                else if(o.to==f&&!action.equals("cancel"))answer(p,f,o,action.equals("accept"));
                else Ui.say(p,"§7这条邀请不属于你。");
                return;
            }
            Ui.say(p,"§7这条邀请已过期。");return;
        }
        if(args.length==2||args.length==3&&action.equals("invite")){
            String name=args[args.length-1];
            for(Fighter t:game.roster.values())if(t.name.equalsIgnoreCase(name)){invite(p,f,t);return;}
        }
        Ui.say(p,"§e/bw duel §7选择对手，或使用 §e/bw duel invite <玩家名>§7。");
    }
    void later(Player p,Fighter f){
        game.plugin.later(()->{if(duels.free(f)&&p==f.online())open(p,f);});
    }
    private void invite(Player p,Fighter f,Fighter target){
        if(!duels.free(f)||!duels.free(target)||f.team==target.team){
            Ui.say(p,"§7只能邀请同一局、其他队、尚未参战的阵亡者。");return;
        }
        if(offers.containsKey(f.id)){Ui.say(p,"§7你已有邀请待答复，可在决斗面板撤回。");return;}
        Offer incoming=offers.get(target.id);
        if(incoming!=null&&incoming.to==f){Ui.say(p,"§e对方已邀请你，请在决斗面板点接受。");open(p,f);return;}
        if(game.age-last.getOrDefault(f.id,-60)<60){Ui.fail(p,"请稍等再发邀请");return;}
        var o=new Offer(UUID.randomUUID(),f,target,game.age+DuelArena.INVITE);
        offers.put(f.id,o);last.put(f.id,game.age);
        Player q=target.online();
        p.sendMessage(Ui.c("§b[亡灵决斗] §f已邀请 "+target.display()+" §7· 20 秒内有效  ")
            .append(Ui.link("撤回","/bw duel cancel "+o.token,"撤回本次邀请")));
        q.sendMessage(Ui.c("§b[亡灵决斗] "+f.display()+" §f邀请你参加圆环决斗，20 秒内有效。§7接受后中止当前题目。"));
        q.sendMessage(Ui.c("§b[亡灵决斗] ").append(Ui.link("接受","/bw duel accept "+o.token,"3 秒后开打，击退 V"))
            .append(Ui.c("    ")).append(Ui.link("拒绝","/bw duel decline "+o.token,"继续当前活动")));
        Ui.sound(q,Sound.BLOCK_NOTE_BLOCK_CHIME,1.5f);
        if(q.getOpenInventory().getTopInventory().getHolder() instanceof Menu m&&m.source==this)open(q,target);
    }
    private void answer(Player p,Fighter f,Offer o,boolean accept){
        if(o.to!=f||offers.get(o.from.id)!=o||game.age>=o.until||!duels.free(f)||!duels.free(o.from)){
            Ui.say(p,"§7挑战已失效，请重新选择对手。");return;
        }
        if(!accept){expire(o,"邀请已拒绝。");return;}
        offers.remove(o.from.id);cancel(o.from);cancel(f);
        duels.start(o.from,f);
    }
    private void expire(Offer o,String reason){
        if(!offers.remove(o.from.id,o))return;
        if(duels.eligible(o.from))Ui.say(o.from.online(),"§7与 "+o.to.display()+" §7的"+reason);
        if(duels.eligible(o.to))Ui.say(o.to.online(),"§7与 "+o.from.display()+" §7的"+reason);
    }
    void cancel(Fighter f){
        for(Offer o:List.copyOf(offers.values()))if(o.from==f||o.to==f)expire(o,"邀请已取消。");
    }
    void tick(){
        for(Offer o:List.copyOf(offers.values()))
            if(game.age>=o.until||!duels.free(o.from)||!duels.free(o.to))expire(o,"邀请已失效。");
    }
    void clear(){offers.clear();last.clear();}

    private record Choice(Fighter target,Offer offer){}
    static final class Menu implements InventoryHolder {
        final DuelInvites source;
        final UUID owner;
        final Inventory inv;
        // A click on a previous invite can never accept a replacement, or target a new player.
        final Map<Integer,Choice> buttons=new HashMap<>();
        Menu(DuelInvites source,UUID owner){
            this.source=source;this.owner=owner;
            inv=Bukkit.createInventory(this,45,Ui.c("§3亡灵决斗  §8·  选择对手"));
        }
        public Inventory getInventory(){return inv;}
    }
    void open(Player p,Fighter f){
        if(!duels.free(f))return;
        var m=new Menu(this,f.id);
        m.inv.setItem(4,Ui.icon(Material.STICK,"§b中岛圆环  §f击退 V","§7内半径 10 格，外半径 20 格。环面宽 10 格。",
            "§7只与发光对手交战，掉下即负。接受后重新出题。",
            f.team.eliminated?"§7本队已淘汰，仅娱乐，不计灵能。":"§d胜利为本队增加 1 点灵能。"));
        m.inv.setItem(REFRESH,Ui.icon(Material.COMPASS,"§e刷新名单","§7只显示异队无床阵亡者"));
        int n=0;
        for(Fighter t:game.roster.values()){
            if(t.team==f.team||!duels.eligible(t))continue;
            int slot=10+n/7*9+n%7;n++;
            Offer ask=offers.get(t.id),own=offers.get(f.id);
            Offer offer=ask!=null&&ask.to==f?ask:own!=null&&own.to==t?own:null;
            boolean busy=duels.busy(t);
            boolean incoming=offer!=null&&offer.to==f;
            String hint=busy?"§7正在决斗":incoming?"§a左键接受  §c右键拒绝":offer!=null?"§e等待答复 · 点击撤回":
                own!=null?"§7请先撤回已发出的邀请":"§e点击邀请，20 秒内有效";
            var icon=Ui.icon(busy?Material.GRAY_DYE:incoming?Material.LIME_DYE:offer!=null?Material.CLOCK:Material.PLAYER_HEAD,
                t.team.side.name+"  "+t.display(),hint,t.team.eliminated?"§7对手已淘汰，获胜不为其队计分。":"§7对手仍可为队伍赢得灵能。");
            if(icon.getType()==Material.PLAYER_HEAD){
                var profile=t.online().getPlayerProfile();
                if(profile.hasTextures())icon.editMeta(org.bukkit.inventory.meta.SkullMeta.class,meta->meta.setPlayerProfile(profile));
            }
            m.inv.setItem(slot,icon);
            if(!busy&&(own==null||offer!=null))m.buttons.put(slot,new Choice(t,offer));
        }
        if(n==0)m.inv.setItem(22,Ui.icon(Material.GRAY_STAINED_GLASS_PANE,"§7暂时没有异队阵亡者","§7稍后点下方指南针刷新"));
        p.openInventory(m.inv);
    }
    void click(InventoryClickEvent e,Menu m){
        e.setCancelled(true);
        if(!(e.getWhoClicked() instanceof Player p)||!p.getUniqueId().equals(m.owner)||m.source!=this||
            !Ui.empty(e.getCursor())||e.getClick()!=ClickType.LEFT&&e.getClick()!=ClickType.RIGHT)return;
        int slot=e.getRawSlot();var c=m.buttons.get(slot);boolean left=e.isLeftClick();
        Fighter f=game.member(p);
        if(c==null&&slot!=REFRESH)return;
        game.plugin.later(()->{
            if(!duels.free(f)||p!=f.online()||p.getOpenInventory().getTopInventory()!=m.inv)return;
            if(slot==REFRESH){open(p,f);return;}
            p.closeInventory();
            if(c.offer==null)invite(p,f,c.target);
            else if(c.offer.from==f)expire(c.offer,"邀请已撤回。");
            else answer(p,f,c.offer,left);
        });
    }
}
