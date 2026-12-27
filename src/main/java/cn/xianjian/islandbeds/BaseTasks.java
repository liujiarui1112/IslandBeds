package cn.xianjian.islandbeds;

import java.util.*;
import java.util.concurrent.ThreadLocalRandom;
import org.bukkit.*;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import static cn.xianjian.islandbeds.BaseRound.*;

/** One independent contract per team per interval. The server owns the tools and payouts. */
final class BaseTasks {
    final Match game;
    private final HomeIslands homes;
    final Map<Side,Contract> teams=new EnumMap<>(Side.class);
    static final class Contract {
        final Squad team;
        BaseRound round;
        int souls;
        TaskField.Worker worker;
        boolean equipped(UUID id){return worker!=null&&round.ownedBy(id);}
        TaskField field;
        Contract(Squad team){this.team=team;refresh(0);}
        void refresh(int age){round=new BaseRound(age,souls,ThreadLocalRandom.current());}
    }
    BaseTasks(Match g){
        game=g;homes=g.plugin.worlds.homes.get(g.map.id());
    }
    String ownerName(BaseRound round){return game.roster.get(round.owner()).name;}
    void start(){
        for(Squad t:game.teams.values())if(t.starters>0)teams.put(t.side,new Contract(t));
    }
    String summary(Squad team){
        var c=teams.get(team.side);
        if(c==null)return "§7任务未开放";
        BaseRound r=c.round;
        return (r.finished()?"§a本轮已完成":r.selected==null?"§e本轮可领取":r.owner()==null?"§e可接手 "+r.selected.title:
            "§b"+r.selected.title+" "+r.progress+"/"+r.selected.goal+" §f"+ownerName(r))+
            "  §7刷新 "+Rules.time(r.end-game.age);
    }
    private boolean atHome(Location loc,Squad t){
        int x=loc.getBlockX(),y=loc.getBlockY(),z=loc.getBlockZ();
        for(int i=0;i<=6;i++)if(homes.contains(t.side,x,y-i,z))return true;
        return false;
    }
    private boolean active(Player p,Contract c){
        var f=game.member(p);
        if(c==null||c.team.eliminated||!game.canPlay(f)||f.team!=c.team||!p.isOnline()||
            game.plugin.match(p)!=game||p.getGameMode()!=GameMode.SURVIVAL||p.getWorld()!=game.world)return false;
        var loc=p.getLocation();
        return c.equipped(f.id)?homes.nearIsland(c.team.side,loc.getBlockX(),loc.getBlockZ()):atHome(loc,c.team);
    }
    private Contract contract(Player p){
        var f=game.member(p);
        return f!=null&&f.team!=null?teams.get(f.team.side):null;
    }
    boolean valid(Player p,TaskMenu view){
        var c=view.contract;
        return view.tasks==this&&view.owner.equals(p.getUniqueId())&&view.round==c.round&&
            c.round.end>game.age&&active(p,c)&&(!view.play||c.equipped(view.owner)&&c.round.open(game.age));
    }
    void board(Player p){
        var c=contract(p);
        if(!active(p,c)){Ui.fail(p,"请在己方主岛找团队村民领取任务");return;}
        if(!Ui.empty(p.getItemOnCursor())){Ui.fail(p,"请先放下鼠标上的物品");return;}
        p.openInventory(new TaskMenu(this,c,p,false).inv);
    }
    void resume(Player p){
        var c=contract(p);
        if(!active(p,c)||!c.equipped(p.getUniqueId())||!c.round.open(game.age)){
            Ui.say(p,"§7请回到己方主岛，通过团队村民领取本轮任务。");return;
        }
        if(!Ui.empty(p.getItemOnCursor())){Ui.fail(p,"请先放下鼠标上的物品");return;}
        if(c.round.selected.outdoors())board(p);
        else p.openInventory(new TaskMenu(this,c,p,true).inv);
    }
    void accept(Player p,Contract c,Kind kind){
        if(!active(p,c)||!c.round.open(game.age)){Ui.fail(p,"本轮任务已结束");return;}
        var id=p.getUniqueId();
        boolean first=c.round.selected==null;
        if(c.round.owner()!=null&&!c.round.ownedBy(id)){
            Ui.fail(p,"本轮已由 "+ownerName(c.round)+" 领取，归还后可接手");return;
        }
        if(!c.round.offers.contains(kind)||!first&&c.round.selected!=kind){
            Ui.fail(p,"本轮已选定任务，点击发亮的图标可继续");return;
        }
        if(!c.equipped(id)){
            if(!TaskKit.give(p,kind))return;
            if(!c.round.choose(kind,game.age,id)){TaskKit.remove(p);return;}
            var w=new TaskField.Worker(p);
            c.worker=w;
            if(kind.outdoors()){
                if(c.field==null)c.field=new TaskField(this,c);
                c.field.join(w);
            }
            game.teamMessage(c.team,"§e"+p.getName()+(first?" §f已接取 §b":" §f已接手 §b")+kind.title+"  §7剩余 "+Rules.time(c.round.end-game.age));
            Ui.say(p,"§a已领取 "+TaskKit.toolName(kind)+" 和玩法说明书。§f"+TaskKit.intro(kind)+"。");
            Ui.say(p,"§7"+(kind.outdoors()?"右键使用，潜行右键查看进度":"右键道具可重开小游戏")+"。§e/bw task §7可查看或取消。");
            Ui.sound(p,Sound.ENTITY_EXPERIENCE_ORB_PICKUP,1.3f);
            refresh(c,true);
        }
        if(kind.outdoors())p.closeInventory();else resume(p);
    }
    boolean use(Player p){
        var hand=p.getInventory().getItemInMainHand();
        if(!TaskKit.loan(hand))return false;
        var c=contract(p);
        if(!active(p,c)||!c.round.open(game.age))return true;
        var w=c.equipped(p.getUniqueId())?c.worker:null;
        if(w==null||w.useAfter>game.age)return true;
        w.useAfter=game.age+4;
        if(TaskKit.BOOK.equals(Ui.kind(hand))){
            p.openBook(hand);
        }else if(p.isSneaking())board(p);
        else if(c.field!=null)c.field.use(w);
        else resume(p);
        return true;
    }
    void interrupt(Player p){
        var c=contract(p);
        if(c!=null&&c.field!=null)c.field.interrupt(p);
    }
    void leave(Player p){giveBack(p,"离场");}
    void giveBack(Player p,String reason){
        var c=contract(p);
        if(c==null||!c.equipped(p.getUniqueId())||c.worker.player!=p)return;
        dropTools(c);
        if(!c.round.release(p.getUniqueId(),game.age))return;
        game.teamMessage(c.team,"§e"+p.getName()+" §7"+reason+"，§b"+c.round.selected.title+
            " §f已退回团队村民，进度清零。剩余 §e"+Rules.time(c.round.end-game.age)+" §f可接手。");
        refresh(c,true);
    }
    private void dropTools(Contract c){
        var w=c.worker;c.worker=null;
        if(w!=null){
            if(c.field!=null)c.field.leave(w);
            TaskKit.remove(w.player);
        }
        if(c.field!=null)c.field.clear();
        c.field=null;
    }
    private void refresh(Contract c,boolean full){
        game.forPlayers(p->{
            if(game.member(p).team!=c.team)return;
            var top=p.getOpenInventory().getTopInventory();
            if(top.getHolder() instanceof TaskMenu m&&m.contract==c&&m.round==c.round){
                if(full)m.render();else m.clock();
            }else if(top.getHolder() instanceof Shop.Menu shop&&shop.hub&&shop.game==game){
                game.plugin.shop.refreshTeam(game,p);
            }
        });
    }
    private void end(Contract c){
        dropTools(c);
        game.forPlayers(p->{
            var top=p.getOpenInventory().getTopInventory();
            if(top.getHolder() instanceof TaskMenu m&&m.contract==c)
                game.plugin.later(()->{if(p.isOnline()&&p.getOpenInventory().getTopInventory()==top)p.closeInventory();});
        });
    }
    void clear(){
        for(var c:teams.values())end(c);
        teams.clear();
    }

    void changed(Contract c,Player actor,boolean success){
        var r=c.round;
        if(!r.open(game.age)||!c.equipped(actor.getUniqueId())||c.worker.player!=actor)return;
        if(!r.complete()){
            if(success){
                Ui.bar(actor,"§b"+r.selected.title+"  §a"+r.progress+" §7/ §f"+r.selected.goal);
                Ui.sound(actor,Sound.ENTITY_EXPERIENCE_ORB_PICKUP,1.16f+.6f*r.progress/r.selected.goal);
            }
            refresh(c,true);return;
        }
        Prize prize=r.settle(game.age);
        if(prize==null)return;
        var t=c.team;
        var f=game.member(actor);
        switch(prize){
            case STOCK -> {t.vault.deposit(new ItemStack(Material.IRON_INGOT,24));t.vault.deposit(new ItemStack(Material.GOLD_INGOT,4));}
            case DIAMOND -> t.vault.deposit(new ItemStack(Material.DIAMOND));
            case IRON -> t.vault.deposit(new ItemStack(Material.IRON_INGOT,48));
            case GOLD -> t.vault.deposit(new ItemStack(Material.GOLD_INGOT,6));
            case FIRE -> t.vault.deposit(rewardItem("fireball",f,2));
            case EGG -> t.vault.deposit(game.plugin.shop.catalog.starterEgg());
            case SILVERFISH -> t.vault.deposit(rewardItem("silverfish",f,2));
            case BOW -> {t.vault.deposit(rewardItem("bow",f,1));t.vault.deposit(new ItemStack(Material.ARROW,8));}
            case ENERGY -> {c.souls++;f.earnEnergy();game.spirits.updateTeam(t);}
        }
        f.honours.tasks++;
        String text=prize==Prize.ENERGY?"§d全队 +1 灵能 §7· 现有 "+t.energy+" 点":"§a"+prize.text+" §f已存入队伍箱";
        game.teamMessage(t,"§a✔ "+f.name+" §f完成了 §b"+r.selected.title+"  "+text);
        game.forPlayers(p->{if(game.member(p).team==t)Ui.sound(p,Sound.ENTITY_PLAYER_LEVELUP,1.5f);});
        end(c);
    }
    private ItemStack rewardItem(String id,Fighter f,int amount){
        var stack=game.plugin.shop.catalog.offer(id,f).stack();stack.setAmount(amount);return stack;
    }
    void tick(){
        for(var it=teams.values().iterator();it.hasNext();){
            var c=it.next();
            if(c.team.eliminated){end(c);it.remove();continue;}
            if(game.age>=c.round.end){
                boolean incomplete=c.worker!=null;
                end(c);c.refresh(game.age);
                if(incomplete)game.teamMessage(c.team,"§e本轮任务已到期，道具已收回。团队村民处有新任务。");
            }
            if(c.worker!=null){
                Player p=c.worker.player;
                if(!active(p,c)){
                    giveBack(p,"离开主岛 10 格");
                    if(p.isOnline()&&game.canPlay(game.member(p)))Ui.bar(p,"§e已离开主岛 10 格，任务已退回团队村民。");
                }else if(c.field!=null)c.field.tick();
            }
            if(c.round.changeMole(game.age))refresh(c,true);
            else if(game.age%20==0)refresh(c,false);
        }
        if(game.age%5==0)game.forPlayers(p->{
            if(p.getOpenInventory().getTopInventory().getHolder() instanceof TaskMenu view&&!valid(p,view))p.closeInventory();
        });
    }
}
