package cn.xianjian.islandbeds;

import io.papermc.paper.datacomponent.item.ResolvableProfile;
import java.util.*;
import org.bukkit.*;
import org.bukkit.entity.*;
import org.bukkit.inventory.*;
import org.bukkit.util.Vector;

/** Cosmetic, non-combat copies. No player seats, scores, drops or AI. */
final class Copies {
    static final int LIFE=100;
    private final Match game;
    private final Footing floor;
    private final Map<UUID,Copy> actors=new HashMap<>();
    private static final class Copy {
        final Fighter owner;
        final Mannequin actor;
        final int end,side;
        float yaw;
        Copy(Fighter owner,Mannequin actor,int now,float yaw,int side){
            this.owner=owner;this.actor=actor;end=now+LIFE;this.yaw=yaw;this.side=side;
        }
    }
    Copies(Match game,Footing floor){this.game=game;this.floor=floor;}
    boolean begin(Player p,Fighter f){
        var start=floor.stand(p.getLocation());
        if(start==null||p.isInsideVehicle()){Ui.fail(p,"请站在地面上再施放分身术");return false;}
        var profile=ResolvableProfile.resolvableProfile(p.getPlayerProfile());
        var created=new ArrayList<Mannequin>();
        try{
            for(int side:new int[]{-1,1}){
                float yaw=p.getYaw()+side*35;
                var pos=start.clone();pos.setPitch(0);pos.setYaw(yaw);
                var actor=game.world.spawn(pos,Mannequin.class,m->{
                    Ui.tag(m,"double");m.setProfile(profile);m.setDescription(null);
                    m.customName(Ui.c(f.display()));m.setCustomNameVisible(true);
                    m.setImmovable(true);m.setGravity(false);m.setSilent(true);
                    m.setCollidable(false);m.setCanPickupItems(false);m.setRemoveWhenFarAway(false);
                    m.setRotation(yaw,0);m.setBodyYaw(yaw);
                    var gear=m.getEquipment();
                    gear.setArmorContents(p.getInventory().getArmorContents());
                    var hand=p.getInventory().getItemInMainHand();
                    if(hand.getAmount()>1)gear.setItemInMainHand(hand.asQuantity(hand.getAmount()-1));
                    gear.setItemInOffHand(p.getInventory().getItemInOffHand());
                });
                created.add(actor);
                actors.put(actor.getUniqueId(),new Copy(f,actor,game.age,yaw,side));
            }
        }catch(RuntimeException ex){
            for(var actor:created){actors.remove(actor.getUniqueId());actor.remove();}
            throw ex;
        }
        Ui.sound(p,Sound.ENTITY_ILLUSIONER_MIRROR_MOVE,1.2f);
        Ui.ok(p,"两个分身已出发 · 持续 5 秒");
        return true;
    }
    private void remove(Copy c,boolean effect){
        actors.remove(c.actor.getUniqueId());
        if(effect)game.world.spawnParticle(Particle.CLOUD,c.actor.getLocation().add(0,1,0),10,.2,.4,.2,.025);
        c.actor.remove();
    }
    boolean strike(Entity target,Fighter source){
        var c=actors.get(target.getUniqueId());if(c==null)return false;
        if(game.canPlay(source)&&source.team!=c.owner.team)remove(c,true);
        return true;
    }
    void blast(Fighter source,Location at,double range){
        for(var c:List.copyOf(actors.values()))
            if(source!=null&&source.team!=c.owner.team&&c.actor.getLocation().distanceSquared(at)<=range*range)remove(c,true);
    }
    private Location path(Location from,float yaw){
        Vector v=Mounts.steer(yaw,1,0);
        var step=from.clone().add(v.clone().multiply(.255));
        Location to=floor.surface(step,1,1.25,1.8,.29);
        if(to==null){
            var high=floor.surface(from.clone().add(v.multiply(.56)),1,1.25,1.8,.29);
            if(high==null||high.getY()<=from.getY())return null;
            step.setY(high.getY());if(!floor.clear(step,1.8,.29))return null;
            to=step;
        }
        to.setYaw(yaw);to.setPitch(0);
        return to;
    }
    void tick(){
        if(actors.isEmpty())return;
        for(var c:List.copyOf(actors.values())){
            var actor=c.actor;
            if(game.age>=c.end||!game.canPlay(c.owner)||!actor.isValid()){remove(c,false);continue;}
            var at=actor.getLocation();
            var to=path(at,c.yaw);
            // A blocked copy tries to skirt the wall on its own side.
            if(to==null){
                for(int angle:new int[]{45,-45,90,-90,135,180}){
                    float yaw=c.yaw+angle*c.side;
                    to=path(at,yaw);if(to!=null){c.yaw=yaw;break;}
                }
            }
            if(to!=null){actor.teleport(to);actor.setBodyYaw(c.yaw);}
            var player=c.owner.online();
            if(player!=null&&game.age%4==0){
                actor.getEquipment().setItemInMainHand(player.getInventory().getItemInMainHand());
                actor.getEquipment().setArmorContents(player.getInventory().getArmorContents());
            }
        }
    }
    void leave(Fighter f){for(var c:List.copyOf(actors.values()))if(c.owner==f)remove(c,false);}
    void clear(){actors.values().forEach(c->c.actor.remove());actors.clear();}
}
