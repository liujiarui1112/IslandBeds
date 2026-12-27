package cn.xianjian.islandbeds;

import java.util.*;
import org.bukkit.*;
import org.bukkit.entity.*;
import org.bukkit.util.Vector;

/** Server-steered, short lived rides. An unsupported step is never sent to
 * the client until the entire crossing has a checked landing. */
final class Mounts {
    static final double SPEED=.45, HEIGHT=2.65, HALF=.42;
    static final int LIFETIME=200;
    private final Match game;
    private final Footing floor;
    private final Map<Fighter,Ride> active=new HashMap<>();
    private static final class Ride {
        final Pig pig;
        final int end;
        final Map<Fighter,Integer> bumps=new HashMap<>();
        Location safe,landing;
        int elapsed,duration;
        Ride(Pig pig,int now,Location start){this.pig=pig;end=now+LIFETIME;safe=start;}
    }
    Mounts(Match game,Footing floor){this.game=game;this.floor=floor;}
    boolean riding(Fighter f){return active.containsKey(f);}
    boolean begin(Player p,Fighter f){
        if(riding(f)||p.isInsideVehicle()){Ui.fail(p,"你已经在骑乘了");return false;}
        var start=floor.surface(p.getLocation(),.05,.15,HEIGHT,HALF);
        if(start==null){Ui.fail(p,"请站稳，并留出足够的骑乘空间");return false;}
        start.setPitch(0);
        var pig=game.world.spawn(start,Pig.class,e->{
            Ui.tag(e,"ride");
            e.setSaddle(true);e.setAI(false);e.setAware(false);
            e.setGravity(false);e.setCollidable(false);e.setInvulnerable(true);
            e.setNoPhysics(true);e.setCanPickupItems(false);e.setRemoveWhenFarAway(false);
        });
        if(!pig.addPassenger(p)){pig.remove();Ui.fail(p,"这里无法骑乘");return false;}
        active.put(f,new Ride(pig,game.age,start));
        Ui.sound(p,Sound.ENTITY_PIG_AMBIENT,1.3f);
        Ui.ok(p,"疯狂骑猪 · 10 秒 · 方向键移动，潜行下猪");
        return true;
    }
    static Vector steer(float yaw,int forward,int right){
        if(forward==0&&right==0)return new Vector();
        double a=Math.toRadians(yaw),s=Math.sin(a),c=Math.cos(a);
        return new Vector(-s*forward-c*right,0,c*forward-s*right).normalize();
    }
    private static Vector input(Player p){
        var k=p.getCurrentInput();
        return steer(p.getYaw(),(k.isForward()?1:0)-(k.isBackward()?1:0),(k.isRight()?1:0)-(k.isLeft()?1:0));
    }
    private Location step(Location pos){
        return floor.surface(pos,2,2,HEIGHT,HALF);
    }
    // Find the first boundary on the centre line, then measure the empty
    // span from there. Two missing blocks are crossable, three are not.
    static double boundary(double x,double dx){
        if(Math.abs(dx)<1e-8)return Double.POSITIVE_INFINITY;
        return ((dx>0?Math.floor(x)+1:Math.floor(x))-x)/dx;
    }
    private Location next(Location from,Vector u){
        Location candidate=step(from.clone().add(u.clone().multiply(SPEED)));
        if(candidate!=null)return candidate;
        double edge=Math.min(boundary(from.getX(),u.getX()),boundary(from.getZ(),u.getZ()));
        if(edge>SPEED+HALF+.01)return null;
        for(int i=0;i<=20;i++){
            double d=edge+.001+.1*i;
            Location probe=from.clone().add(u.clone().multiply(d));
            Location to=step(probe);
            if(to==null)continue;
            // Land firmly inside the block, not a millimetre from the lip.
            var inside=step(probe.clone().add(u.clone().multiply(.34)));
            if(inside!=null&&Math.abs(inside.getY()-to.getY())<.05
                    &&inside.getBlockX()==to.getBlockX()&&inside.getBlockZ()==to.getBlockZ())return inside;
            return to;
        }
        return null;
    }
    static Location arc(Location a,Location b,double t){
        double dy=b.getY()-a.getY(),up=Math.max(0,dy),down=Math.min(0,dy);
        var v=b.toVector().subtract(a.toVector());
        // Rise first on steps and descend only after clearing the ledge.
        double height=up*Math.min(1,t*4)+down*Math.max(0,4*t-3);
        return a.clone().add(v.getX()*t,height+.18*Math.sin(Math.PI*t),v.getZ()*t);
    }
    private boolean traversable(Location a,Location b){
        // Check the full swept volume at the higher end. Large steps use a
        // short vertical transition, so the rider cannot pass through a roof.
        var v=b.toVector().subtract(a.toVector());
        double top=Math.max(a.getY(),b.getY());
        int samples=Math.max(2,(int)Math.ceil(v.length()*5));
        for(int i=0;i<=samples;i++){
            double t=(double)i/samples;
            var probe=a.clone().add(v.getX()*t,top-a.getY(),v.getZ()*t);
            if(!floor.clear(probe,HEIGHT+(samples>3?.18:0),HALF))return false;
        }
        return true;
    }
    private Location move(Ride r,Player p){
        if(r.landing==null){
            if(floor.surface(r.safe,.03,.04,HEIGHT,HALF)==null)return null;
            Vector v=input(p);
            if(v.lengthSquared()<.01)return r.safe.clone();
            var to=next(r.safe,v);
            if(to==null||!traversable(r.safe,to))return r.safe.clone();
            double dist=to.distance(r.safe);
            if(dist<.68)return (r.safe=to).clone();
            r.landing=to;r.duration=Math.max(4,(int)Math.ceil(dist/SPEED));r.elapsed=0;
        }
        if(floor.surface(r.landing,.03,.04,HEIGHT,HALF)==null){r.landing=null;return r.safe.clone();}
        if(++r.elapsed>=r.duration){
            r.safe=r.landing;r.landing=null;
            return r.safe.clone();
        }
        Location point=arc(r.safe,r.landing,(double)r.elapsed/r.duration);
        // Do not pass a newly built wall while crossing.
        var top=point.clone();top.setY(Math.max(r.safe.getY(),r.landing.getY()));
        if(!floor.clear(top,HEIGHT,HALF)){r.landing=null;return r.safe.clone();}
        return point;
    }
    private void bump(Ride r,Fighter f,Location at,Location old){
        if(at.distanceSquared(old)<.001)return;
        for(var other:game.roster.values()){
            if(!game.canPlay(other)||other.team==f.team||other.protectedNow(game.age)
                    ||r.bumps.getOrDefault(other,0)>game.age)continue;
            var p=other.online();if(p==null||p.getWorld()!=game.world)continue;
            var delta=p.getLocation().subtract(at).toVector();
            if(Math.abs(delta.getY())>1.35||delta.setY(0).lengthSquared()>1.1*1.1)continue;
            if(delta.lengthSquared()<.001)delta=at.toVector().subtract(old.toVector()).setY(0);
            if(delta.lengthSquared()<.001)continue;
            r.bumps.put(other,game.age+20);
            game.hit(other,f);
            p.setVelocity(delta.normalize().multiply(.32).setY(.17));
        }
    }
    void tick(){
        if(active.isEmpty())return;
        for(Fighter f:List.copyOf(active.keySet())){
            Ride r=active.get(f);
            var p=f.online();
            if(!game.canPlay(f)||p==null||p.getWorld()!=game.world){stop(f,false);continue;}
            if(!r.pig.isValid()||p.getVehicle()!=r.pig||game.age>=r.end||p.getCurrentInput().isSneak()){
                stop(f,p.getLocation().distanceSquared(r.pig.getLocation())<10);continue;
            }
            var old=r.pig.getLocation();
            Location at=move(r,p);
            if(at==null){stop(f,true);continue;}
            at.setYaw(p.getYaw());at.setPitch(0);
            if(!r.pig.teleport(at)){stop(f,true);continue;}
            r.pig.setBodyYaw(at.getYaw());
            p.setFallDistance(0);
            bump(r,f,at,old);
            if((r.end-game.age)%20==0)Ui.bar(p,"§d疯狂骑猪 §f"+(r.end-game.age)/20+" 秒 §7· 潜行下猪");
        }
    }
    void stop(Fighter f,boolean land){
        Ride r=active.remove(f);if(r==null)return;
        var p=f.online();
        if(p!=null&&p.getVehicle()==r.pig)p.leaveVehicle();
        r.pig.remove();
        if(land&&p!=null&&p.getWorld()==game.world){
            var back=floor.rescue(r.safe);
            if(back!=null){
                back.setYaw(p.getYaw());back.setPitch(p.getPitch());
                game.plugin.sessions.warp(p,back);
            }
        }
    }
    void clear(){for(var f:List.copyOf(active.keySet()))stop(f,false);}
}
