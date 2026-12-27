package cn.xianjian.islandbeds;

import java.util.*;
import org.bukkit.*;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.inventory.ItemStack;

/** All bouts share one physical ring. Pair membership, visibility and rewards belong to this match only. */
final class GhostDuels {
    final Match game;
    final SpiritGames spirits;
    final DuelArena arena;
    final DuelInvites invites;
    private record Entry(Fighter f,Player player,boolean observing,boolean visible){}
    private record Bout(Entry a,Entry b,int start){
        Entry other(Fighter f){return f==a.f?b:a;}
    }
    private final Map<UUID,Bout> active=new LinkedHashMap<>();

    GhostDuels(SpiritGames spirits){
        this.spirits=spirits;game=spirits.game;
        arena=new DuelArena(game);invites=new DuelInvites(game,this);
    }
    boolean eligible(Fighter f){
        if(game.phase!=Match.Phase.RUNNING||f==null||!f.out||f.left||f.offline||f.team==null||
           game.plugin.current.get(f.id)!=game)return false;
        Player p=f.online();
        return p!=null&&p.isOnline()&&!p.isDead()&&p.getWorld()==game.world;
    }
    boolean busy(Fighter f){return f!=null&&active.containsKey(f.id);}
    boolean free(Fighter f){return eligible(f)&&!busy(f);}
    Fighter opponent(Fighter f){return busy(f)?active.get(f.id).other(f).f:null;}
    private Entry take(Fighter f){
        Player p=f.online();
        boolean observing=spirits.observing(f);
        spirits.pause(p,f);
        return new Entry(f,p,observing,p.isVisibleByDefault());
    }
    private static ItemStack stick(){
        var item=Ui.tag(Ui.icon(Material.STICK,"§b§l圆环击退棒  §d击退 V",
            "§7左键击退发光的对手，落入内圈或掉出外沿即负","§7仅限本次决斗"),"duel-stick");
        item.addUnsafeEnchantment(Enchantment.KNOCKBACK,5);
        return item;
    }
    private boolean place(Entry entry,boolean east){
        Player p=entry.player;
        Sessions.clean(p,GameMode.ADVENTURE);
        p.setVisibleByDefault(false);
        if(!game.plugin.sessions.warp(p,arena.spawn(east)))return false;
        p.setGlowing(true);p.setCollidable(false);
        p.getInventory().setItem(0,stick());
        p.getInventory().setItem(8,Ui.tag(Ui.icon(Material.RED_DYE,"§c退出本次决斗",
            "§7右键结束对战，双方不计分","§7仍留在本场起床战争内"),"end-duel"));
        p.getInventory().setHeldItemSlot(0);
        p.setWalkSpeed(0);
        return true;
    }
    void start(Fighter a,Fighter b){
        if(!free(a)||!free(b)||a.team==b.team)return;
        Bout bout=new Bout(take(a),take(b),game.age+DuelArena.COUNTDOWN);
        active.put(a.id,bout);active.put(b.id,bout);
        if(!place(bout.a,false)||!place(bout.b,true)){
            end(bout,null,null,"传送未成功");return;
        }
        // The default is hidden (also for late joiners). Give only the two endpoints
        // an exception, after both have arrived and before accepting any attacks.
        bout.a.player.showPlayer(game.plugin,bout.b.player);
        bout.b.player.showPlayer(game.plugin,bout.a.player);
        for(var e:List.of(bout.a,bout.b)){
            Ui.say(e.player,"§b亡灵决斗 §f· 对手 "+bout.other(e.f).f.display()+" §7· 击退 V，掉下圆环即负。");
            Ui.say(e.player,e.f.team.eliminated?"§7本队已淘汰，本场只娱乐。":"§d获胜为本队增加 1 点灵能。");
            countdown(bout,e,DuelArena.COUNTDOWN);
        }
    }
    private void countdown(Bout bout,Entry e,int left){
        var p=e.player;
        if(left>0){
            Ui.title(p,"§e§l"+left/20,"§f击退发光的对手  §8·  "+bout.other(e.f).f.display(),11);
            Ui.sound(p,Sound.BLOCK_NOTE_BLOCK_HAT,1.5f);
        }else{
            p.setWalkSpeed(.2f);
            Ui.title(p,"§b§l开始","§f掉出外沿或落入内圈即负",9);
            Ui.sound(p,Sound.BLOCK_NOTE_BLOCK_PLING,1.8f);
        }
        game.panel(p);
    }
    boolean move(PlayerMoveEvent event,Fighter f){
        if(!busy(f))return false;
        var bout=active.get(f.id);
        if(game.age<bout.start&&event.hasChangedPosition()){
            var dest=event.getTo();
            var spawn=arena.spawn(f==bout.b.f);
            spawn.setYaw(dest.getYaw());spawn.setPitch(dest.getPitch());
            event.setTo(spawn);
        }
        return true;
    }
    boolean canHit(Player source,Player target){
        var f=game.member(source);var t=game.member(target);
        if(!busy(f)||!eligible(f)||!eligible(t))return false;
        var bout=active.get(f.id);
        return game.age>=bout.start&&bout.other(f).player==target&&active.get(t.id)==bout
            &&!arena.fell(source.getY())&&!arena.fell(target.getY())
            &&Ui.kind(source.getInventory().getItemInMainHand()).equals("duel-stick");
    }
    private boolean valid(Entry e){return eligible(e.f)&&e.f.online()==e.player;}
    void tick(){
        invites.tick();
        if(active.isEmpty())return;
        for(var bout:new LinkedHashSet<>(active.values())){
            var a=bout.a;var b=bout.b;
            if(!valid(a)||!valid(b)){end(bout,null,null,"玩家已离场");continue;}
            int left=bout.start-game.age;
            if(left>=0&&left%20==0){
                countdown(bout,a,left);countdown(bout,b,left);
            }
            if(left>0)continue;
            // Sample both heights in the same tick so movement packet ordering
            // cannot give one player a point when both fall together.
            boolean fa=arena.fell(a.player.getY()),fb=arena.fell(b.player.getY());
            if(fa||fb)end(bout,fa==fb?null:fa?b:a,null,fa==fb?"双方同时掉落，平局":"");
        }
    }
    boolean draw(Player p,Fighter f,Ui.Panel view){
        if(!busy(f))return false;
        var bout=active.get(f.id);
        int left=bout.start-game.age;
        var other=bout.other(f).f;
        String name=other.name,tint=other.team.side.tint;
        view.round(p,false,"§b§l亡灵决斗","§7对手 §f· "+other.team.side.name,
            name.length()>13?tint+name.substring(0,8):other.display(),
            name.length()>13?tint+name.substring(8):null,Ui.RULE,
            left>0?"§e倒计时 "+((left+19)/20)+" 秒":"§a对战中 §f击退 V",
            "§f击落发光的对手","§7掉入内圈也算输",Ui.RULE,
            f.team.eliminated?"§7已淘汰 · 仅娱乐":"§d胜利 +1 灵能",
            f.team.eliminated?null:"§7队伍灵能 §f"+f.team.energy,
            "§f9 §7右键退出决斗");
        return true;
    }
    boolean withdraw(Fighter f){
        if(!busy(f))return false;
        end(active.get(f.id),null,null,"一方主动退出");return true;
    }
    void leave(Fighter f){
        invites.cancel(f);
        if(busy(f))end(active.get(f.id),null,f,"对手已复活或离开");
    }
    private void reset(Entry self,Entry peer){
        Player p=self.player;
        // Release the per-viewer override before restoring normal visibility.
        p.hidePlayer(game.plugin,peer.player);
        p.setGlowing(false);p.setWalkSpeed(.2f);p.setFallDistance(0);
        p.setVelocity(new org.bukkit.util.Vector());
        p.getInventory().clear();p.clearTitle();
    }
    private void end(Bout bout,Entry winner,Fighter departing,String reason){
        if(!active.remove(bout.a.f.id,bout))return;
        active.remove(bout.b.f.id,bout);
        reset(bout.a,bout.b);reset(bout.b,bout.a);
        bout.a.player.setVisibleByDefault(bout.a.visible);
        bout.b.player.setVisibleByDefault(bout.b.visible);
        if(game.phase!=Match.Phase.RUNNING)return;
        boolean score=winner!=null&&valid(winner)&&!winner.f.team.eliminated;
        if(score)winner.f.team.energy++;
        for(var e:List.of(bout.a,bout.b)){
            if(e.f==departing||!valid(e))continue;
            Player p=e.player;
            if(e.observing||e.f.team.eliminated)spirits.observe(p,e.f,e.f.team.eliminated);
            else{
                spirits.enter(p,e.f);
                var room=spirits.room(e.f);
                if(room!=null&&room.present)room.next=game.age+40;
            }
            if(winner==null){Ui.say(p,"§7"+reason+"，双方不计分。");continue;}
            boolean won=winner==e;
            Ui.title(p,won?"§6§l决斗胜利":"§c掉出圆环",won?(score?"§d本队 +1 灵能":"§7娱乐场，不计分"):
                "§f胜者  "+winner.f.display(),23);
            Ui.sound(p,won?Sound.ENTITY_PLAYER_LEVELUP:Sound.BLOCK_NOTE_BLOCK_BASS,won?1.45f:.85f);
            Ui.say(p,"§b亡灵决斗 §7· "+winner.f.display()+" §f获胜"+(score?"。":"，队伍已淘汰，不计分。"));
        }
        if(score){
            var t=winner.f.team;
            game.teamMessage(t,winner.f.display()+" §a赢得圆环决斗 §d+1 灵能 §7· 本队共有 "+t.energy+" 点");
            spirits.updateTeam(t);
        }
    }
    void clear(){
        invites.clear();
        for(var bout:new LinkedHashSet<>(active.values()))end(bout,null,null,"比赛结束");
    }
}
