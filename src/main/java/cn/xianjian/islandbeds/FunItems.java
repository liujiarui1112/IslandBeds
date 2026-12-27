package cn.xianjian.islandbeds;

import java.util.*;
import org.bukkit.*;
import org.bukkit.entity.Player;

/** One service per running match. Cooldowns are stored on the fighter, while
 * active effects are always removed at death, departure and match shutdown. */
final class FunItems {
    static final int ROPE_LIFE=15*20, ROPE_COOLDOWN=75*20;
    private final Match game;
    private final Footing floor;
    private record Anchor(Location site,int expires){}
    private final Map<Fighter,Anchor> ropes=new HashMap<>();
    final Mounts mounts;
    final WoolMasks masks;
    final Courier courier;
    final Copies copies;
    FunItems(Match game){
        this.game=game;floor=new Footing(game);
        mounts=new Mounts(game,floor);masks=new WoolMasks(game,floor);
        courier=new Courier(game);copies=new Copies(game,floor);
    }
    boolean use(Player p,Fighter f,String id){
        if(!game.canPlay(f)||p.getWorld()!=game.world)return false;
        return switch(id){
            case "safety-rope"->tie(p,f);
            case "crazy-pig"->mounts.begin(p,f);
            case "wool-mask"->masks.begin(p,f);
            case "double"->copies.begin(p,f);
            case "courier"->{courier.open(p,f);yield false;}
            default->false;
        };
    }
    private boolean tie(Player p,Fighter f){
        if(f.ropeUntil>game.age){Ui.fail(p,"救命绳冷却中，还剩 "+Rules.time(f.ropeUntil-game.age));return false;}
        var at=floor.stand(p.getLocation());
        if(at==null||p.isInsideVehicle()){Ui.fail(p,"请在稳固地面上设点");return false;}
        ropes.put(f,new Anchor(at,game.age+ROPE_LIFE));f.ropeUntil=game.age+ROPE_COOLDOWN;
        Ui.ok(p,"救命绳已固定 · 15 秒内防坠一次 · 冷却 75 秒");
        return true;
    }
    boolean rescue(Fighter f){
        Anchor anchor=ropes.remove(f);
        if(anchor==null||game.age>=anchor.expires||!game.canPlay(f))return false;
        var p=f.online();if(p==null||p.getWorld()!=game.world)return false;
        var to=floor.rescue(anchor.site);
        if(to==null){Ui.fail(p,"救命绳附近已无安全落脚点");return false;}
        masks.end(f,null);mounts.stop(f,false);
        if(!game.plugin.sessions.warp(p,to))return false;
        game.bases.cancel(f,"救命绳已触发");
        Ui.sound(p,Sound.ENTITY_FISHING_BOBBER_RETRIEVE,1.1f);
        Ui.ok(p,"救命绳把你拉回了安全位置");
        return true;
    }
    void attack(Fighter f){masks.end(f,"攻击解除了伪装");}
    void hurt(Fighter f){masks.end(f,"受伤解除了伪装");courier.cancel(f,true);}
    void tick(){
        masks.tick();mounts.tick();copies.tick();courier.tick();
        if(!ropes.isEmpty())ropes.entrySet().removeIf(e->{
            int left=e.getValue().expires-game.age;
            if(left>0)return false;
            var p=e.getKey().online();
            if(p!=null)Ui.bar(p,"§7救命绳已失效");
            return true;
        });
    }
    void death(Fighter f){
        masks.end(f,null);ropes.remove(f);mounts.stop(f,false);
        courier.leave(f);copies.leave(f);
    }
    void leave(Fighter f,Player p){masks.leave(f,p);death(f);}
    void clear(){
        masks.clear();ropes.clear();mounts.clear();copies.clear();courier.clear();
    }
}
