package cn.xianjian.islandbeds;

import java.util.*;
import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.*;
import org.bukkit.util.Vector;

/** Each turret has its own clock. A volley groups simultaneous hits on one player. */
final class Turrets {
    static final int PERIOD=10*20,LIFETIME=60*20,HITS=3,RANGE=40;

    private static final class Gun {
        final Fighter owner;
        final TurretModel model;
        final int built;
        final Block lower;
        int hp=HITS;
        Gun(Fighter owner,TurretModel model,int tick,Block lower){
            this.owner=owner;this.model=model;built=tick;this.lower=lower;
        }
    }
    static final class Volley {
        int damage;
        double x,z;
        Fighter source;
        void add(Fighter owner,double dx,double dz){
            damage++;
            source=owner;
            double len=Math.hypot(dx,dz);
            if(len<1.0e-7)x+=1;
            else {x+=dx/len;z+=dz/len;}
        }
    }

    private final Match game;
    private final HomeIslands homes;
    private final Set<Gun> guns=new LinkedHashSet<>();
    private final Map<UUID,Gun> targets=new HashMap<>();
    private final Set<Block> reserved=new HashSet<>();

    Turrets(Match game){
        this.game=game;
        homes=game.plugin.worlds.homes.get(game.map.id());
    }
    static boolean inRange(double dx,double dz){return dx*dx+dz*dz<=RANGE*RANGE;}
    static boolean fires(int elapsed){return elapsed>0&&elapsed<=LIFETIME&&elapsed%PERIOD==0;}
    boolean occupies(Block block){return reserved.contains(block);}
    boolean place(Player p,Fighter builder,Block floor,BlockFace face){
        if(floor==null||face!=BlockFace.UP||!floor.isSolid()){
            Ui.fail(p,"请右键己方主岛地面的上表面");return false;
        }
        if(!homes.contains(builder.team.side,floor.getX(),floor.getY(),floor.getZ())||
                game.powers.placed.contains(floor)||game.bedAt(floor)!=null){
            Ui.fail(p,"炮台只能放在己方主岛的原有地面上");return false;
        }
        Block lower=floor.getRelative(BlockFace.UP),upper=lower.getRelative(BlockFace.UP);
        double y=floor.getBoundingBox().getMaxY();
        if(y>lower.getY()+.01||y<lower.getY()-.51||!game.powers.free(lower)||!game.powers.free(upper)){
            Ui.fail(p,"请在保护区外选择上方有两格空位的地面");return false;
        }
        var at=new Location(game.world,floor.getX()+.5,y,floor.getZ()+.5);
        var model=new TurretModel(at,builder.team.side);
        var gun=new Gun(builder,model,game.age,lower);
        guns.add(gun);
        targets.put(model.target.getUniqueId(),gun);
        targets.put(model.golem.getUniqueId(),gun);
        reserved.add(lower);reserved.add(upper);
        outline(gun,true);
        game.world.playSound(at,Sound.ENTITY_COPPER_GOLEM_SPAWN,.8f,1.15f);
        Ui.ok(p,"炮台已部署，10 秒后首次开火，共 6 轮");
        return true;
    }

    boolean attack(Player p,Fighter attacker,Entity target,boolean axe){
        var gun=targets.get(target.getUniqueId());
        if(gun==null||gun.owner.team==attacker.team||!target.isValid())return false;
        game.bases.inCombat(attacker);
        attacker.shieldUntil=0;
        if(attacker.hidden)Gear.reveal(game,attacker);
        gun.hp=axe?0:gun.hp-1;
        gun.model.hit(gun.hp==0);
        if(gun.hp==0){
            guns.remove(gun);remove(gun);
            Ui.ok(p,"已摧毁敌方城防炮台");
            game.teamMessage(gun.owner.team,"§c一座城防炮台被 "+attacker.display()+" §c摧毁。");
        }else{
            gun.model.update(LIFETIME-(game.age-gun.built),gun.hp);
            Ui.bar(p,"§e敌方城防炮台 §8· §f还需命中 "+gun.hp+" 次");
        }
        return true;
    }
    void restoreOutlines(Player viewer){
        var panel=game.plugin.sessions.panel(viewer);
        for(var gun:guns)gun.model.outline(panel,true);
    }
    private void outline(Gun gun,boolean show){
        var sessions=game.plugin.sessions;
        game.forPlayers(viewer->{if(sessions.in(viewer))gun.model.outline(sessions.panel(viewer),show);});
    }
    private void remove(Gun gun){
        outline(gun,false);
        targets.remove(gun.model.target.getUniqueId());
        targets.remove(gun.model.golem.getUniqueId());
        gun.model.remove();
        reserved.remove(gun.lower);reserved.remove(gun.lower.getRelative(BlockFace.UP));
    }
    void clear(){
        for(var gun:guns)remove(gun);
        guns.clear();targets.clear();reserved.clear();
    }

    void tick(){
        if(guns.isEmpty())return;
        Map<Fighter,Volley> hits=null;
        for(var it=guns.iterator();it.hasNext();){
            Gun gun=it.next();
            int elapsed=game.age-gun.built;
            if(gun.owner.team.eliminated||!gun.model.target.isValid()||!gun.model.golem.isValid()||elapsed>LIFETIME){
                it.remove();remove(gun);continue;
            }
            gun.model.lock();
            if(elapsed%20!=0)continue;
            if(fires(elapsed)){
                gun.model.fire();
                if(hits==null)hits=new LinkedHashMap<>();
                Location center=gun.model.at;
                for(var f:game.roster.values()){
                    if(!game.canPlay(f)||f.team==gun.owner.team||f.protectedNow(game.age))continue;
                    Player p=f.online();
                    if(p==null||p.getWorld()!=game.world)continue;
                    var pos=p.getLocation();
                    double dx=pos.getX()-center.getX(),dz=pos.getZ()-center.getZ();
                    if(inRange(dx,dz))hits.computeIfAbsent(f,k->new Volley()).add(gun.owner,dx,dz);
                }
            }
            // The last shot and removal share tick 1200, in that order.
            if(elapsed==LIFETIME){it.remove();remove(gun);}
            else gun.model.update(LIFETIME-elapsed,gun.hp);
        }
        // A lethal pulse can finish the match and clear all its entities.
        if(hits!=null)for(var entry:hits.entrySet()){
            if(game.phase!=Match.Phase.RUNNING)return;
            strike(entry.getKey(),entry.getValue());
        }
    }

    // Vanilla multiplies horizontal motion by drag after each move. One free, level
    // block of travel needs 1-drag initial speed, since the remaining speeds form a series.
    static double impulse(double friction){return 1.0-.91*friction;}
    private void strike(Fighter victim,Volley hit){
        var player=victim.online();
        if(player==null||!game.canPlay(victim)||player.getWorld()!=game.world)return;
        game.markVictim(victim,hit.source);
        if(player.getHealth()<=hit.damage){
            game.death(victim,hit.source,false,"被城防炮台击败");return;
        }
        player.setHealth(player.getHealth()-hit.damage);
        player.playHurtAnimation(0);
        player.playSound(player.getLocation(),Sound.ENTITY_PLAYER_HURT,.68f,1.1f);
        var at=player.getLocation();
        game.world.spawnParticle(Particle.ELECTRIC_SPARK,at.clone().add(0,1,0),9,.24,.42,.24,.045);
        double friction=player.isOnGround()?at.clone().subtract(0,.18,0).getBlock().getType().getSlipperiness():1;
        double k=impulse(friction);
        var velocity=player.getVelocity();
        velocity.add(new Vector(hit.x*k,0,hit.z*k));
        player.setVelocity(velocity);
        Ui.bar(player,"§c城防炮台 §8· §f受到 "+hit.damage+" 点伤害");
    }
}
