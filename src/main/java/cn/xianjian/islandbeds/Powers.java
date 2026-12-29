package cn.xianjian.islandbeds;

import org.bukkit.*;
import org.bukkit.block.*;
import org.bukkit.block.data.Directional;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.*;
import org.bukkit.inventory.*;
import org.bukkit.util.Vector;
import java.util.*;

/** Player-built terrain, limited-duration projectiles and defenders for one world. */
final class Powers {
    private record Missile(Projectile projectile,Fighter owner,int expires){}
    private record Guard(Mob mob,Fighter owner,int expires,double meleeMultiplier){}
    private final Match game;
    private final World world;
    private final CenterZone central;
    final Turrets turrets;
    static final int CLEAN_TICKS=120*20;
    final Set<Block> placed=new HashSet<>(), water=new HashSet<>();
    // Ownership follows the actual builder, including wool collected from another team.
    private record Built(Squad team,BlockData data,int when){}
    private final Map<Block,Built> owners=new HashMap<>(),repairs=new LinkedHashMap<>();
    private final Map<Squad,LinkedHashSet<Block>> targets=new HashMap<>();
    private final Map<UUID,Missile> missiles=new HashMap<>();
    private final Map<UUID,Guard> guards=new HashMap<>();
    private final Map<UUID,Fighter> explosives=new HashMap<>();
    private static final Set<Material> BLOCKS;
    static {
        var blocks=EnumSet.of(Material.END_STONE,Material.OAK_PLANKS,Material.OBSIDIAN,Material.LADDER,Material.TNT,Material.SPONGE);
        for(Side s:Side.values())for(String mat:List.of("WOOL","TERRACOTTA","STAINED_GLASS"))blocks.add(s.block(mat));
        BLOCKS=Set.copyOf(blocks);
    }
    Powers(Match game){
        this.game=game;world=game.world;central=game.layout.center();
        turrets=new Turrets(game);
    }
    boolean buildable(Block b) {
        if(game.fun.masks.at(b))return false;
        if(b.getWorld()!=world||b.getY()>game.map.ceiling()||b.getY()<game.map.voidY()+3||turrets.occupies(b))return false;
        Location pos=b.getLocation().add(.5,.5,.5);
        if(!game.map.inBounds(pos)||!game.insideRing(pos))return false;
        for(Squad t:game.teams.values())if(t.base.safeZone(pos)||t.base.bed(b))return false;
        for(var p:game.map.diamonds())if(p.horizontal(pos)<1.9 && Math.abs(p.y()-pos.getY())<4)return false;
        for(var p:game.map.emeralds())if(p.horizontal(pos)<1.9 && Math.abs(p.y()-pos.getY())<4)return false;
        return true;
    }
    static boolean buildingBlock(Material mat){return BLOCKS.contains(mat);}
    boolean canPlace(Block b,Material mat,Player p){
        if(!buildingBlock(mat))return false;
        if(!buildable(b)){
            Ui.bar(p,b.getY()>game.map.ceiling()?"§c已到搭建高度上限 "+game.map.ceiling():"§c这里是保护区或超出场地");
            return false;
        }
        return true;
    }
    void placed(Block b,Fighter f) {
        water.remove(b);
        remember(b,f.team);
        if(b.getType()==Material.TNT||b.getType()==Material.SPONGE) {
            Material mat=b.getType();
            game.plugin.later(()->{
                boolean soaked=mat==Material.SPONGE && b.getType()==Material.WET_SPONGE;
                if(game.phase!=Match.Phase.RUNNING || (b.getType()!=mat && !soaked) || !placed.remove(b))return;
                b.setType(Material.AIR,false);
                if(mat==Material.TNT)prime(f,b.getLocation().add(.5,.05,.5));
                else absorb(b);
            });
        }
    }
    boolean breakBuilt(Player p,Block b) {
        if(!placed.contains(b))return false;
        if(b.getType()==Material.OBSIDIAN&&p.getInventory().getItemInMainHand().getType()!=Material.DIAMOND_PICKAXE){
            Ui.bar(p,"§c黑曜石需要钻石镐");return false;
        }
        destroyed(b,game.member(p));
        Material m=b.getType();
        if(Gear.wool(m))Gear.give(p,new ItemStack(m));
        else if(m!=Material.TNT&&m!=Material.SPONGE&&m!=Material.WET_SPONGE&&m!=Material.AIR&&m.isItem())
            Gear.drop(b.getLocation().add(.5,.1,.5),new ItemStack(m));
        return true;
    }
    void extendWool(Player p,Block start,BlockFace face,Material wool) {
        if(!placed.contains(start)||start.getType()!=wool||!Gear.wool(wool))return;
        int count=1;
        Block end=start;
        for(int i=0;i<game.rules.bridgeExtra;i++){
            Block next=end.getRelative(face);
            // Stop at the first collision. Never jump over players, beds, terrain,
            // a protected area, a water stream or the current construction limit.
            if(!free(next))break;
            next.setType(wool,false);
            remember(next,game.member(p).team);
            end=next;count++;
        }
        // All segments are normal player-built wool, including the free ones.
        // breakBuilt gives the original colour back for every manually removed block.
        if(count>1)world.playSound(end.getLocation(),Sound.BLOCK_WOOL_PLACE,.65f,1.15f);
        Ui.bar(p,"§a快速搭路 §8· §f已铺 "+count+" 格 §8· §e消耗 1 块羊毛");
    }
    boolean canPour(Block target){
        return target.getType().isAir()&&buildable(target);
    }
    boolean flow(Block source,Block to){
        if(!water.contains(source))return false;
        if(water.contains(to))return true;
        if(!to.getType().isAir()||!buildable(to))return false;
        water.add(to);
        return true;
    }
    private void absorb(Block b) {
        for(var it=water.iterator();it.hasNext();) {
            Block t=it.next();
            if(Math.abs(t.getX()-b.getX())<=5&&Math.abs(t.getZ()-b.getZ())<=5&&Math.abs(t.getY()-b.getY())<=5){
                if(t.getType()==Material.WATER)t.setType(Material.AIR,false);
                it.remove();
            }
        }
        var at=b.getLocation().add(.5,.3,.5);
        world.playSound(at,Sound.BLOCK_SPONGE_ABSORB,1f,1.2f);
        world.spawnParticle(Particle.CLOUD,at,20,1,.4,1,.04);
    }
    static void use(Player p){
        var s=p.getInventory().getItemInMainHand();
        if(s.getAmount()<=1)p.getInventory().setItemInMainHand(null);
        else {s.setAmount(s.getAmount()-1);p.getInventory().setItemInMainHand(s);}
    }
    boolean special(Player p,Fighter f,String id,Block clicked,BlockFace face){
        switch(id){
            case "fireball" -> {
                if(f.ballUntil>game.age)return true;
                f.ballUntil=game.age+10;use(p);
                Vector dir=p.getEyeLocation().getDirection().normalize();
                var ball=world.spawn(p.getEyeLocation().add(dir.clone().multiply(.45)),LargeFireball.class,e->{
                    e.setShooter(p);e.setIsIncendiary(false);e.setYield(0);e.setAcceleration(dir.clone().multiply(.075));
                    e.setVelocity(dir.clone().multiply(1.35));Ui.tag(e,"fireball");
                });
                missiles.put(ball.getUniqueId(),new Missile(ball,f,game.age+125));
                world.playSound(p.getLocation(),Sound.ENTITY_BLAZE_SHOOT,.7f,1.25f);
                if(touchingOpponent(ball,f))impact(ball,ball.getLocation());
            }
            case "bridge","silverfish" -> {
                if(f.eggUntil>game.age)return true;
                f.eggUntil=game.age+6;use(p);
                Projectile pr=id.equals("bridge")?p.launchProjectile(Egg.class):p.launchProjectile(Snowball.class);
                Ui.tag(pr,id);
                if("bridge".equals(id))pr.setVelocity(p.getEyeLocation().getDirection().multiply(1.35));
                missiles.put(pr.getUniqueId(),new Missile(pr,f,game.age+("bridge".equals(id)?35:100)));
            }
            case "tower","golem" -> {
                if(clicked==null)return true;
                Block feet=clicked.getRelative(face);
                if(!feet.isEmpty()||!buildable(feet)){Ui.fail(p,"这里没有可用的空间");return true;}
                if(id.equals("tower")){
                    if(tower(p,feet,f.team.side))use(p);
                    else Ui.fail(p,"请在远离保护区的空地搭塔");
                } else {
                    if(f.guardUntil>game.age){Ui.fail(p,"请稍候再放置守卫");return true;}
                    if(!feet.getRelative(BlockFace.UP).isEmpty()||!feet.getRelative(0,2,0).isEmpty()||!feet.getRelative(BlockFace.DOWN).isSolid()){
                        Ui.fail(p,"需要三格高的空地");return true;
                    }
                    guard(feet.getLocation().add(.5,0,.5),f,true);
                    use(p);f.guardUntil=game.age+10;
                }
            }
            case "safety-rope","crazy-pig","courier","wool-mask","double" -> {
                if(game.fun.use(p,f,id))use(p);
            }
            case "defense-turret" -> {if(turrets.place(p,f,clicked,face))use(p);}
            case "tracker" -> game.track(p,f,true);
            default -> {return false;}
        }
        return true;
    }
    boolean free(Block b) {
        if(!b.isEmpty()||!buildable(b))return false;
        for(Player p:world.getNearbyPlayers(b.getLocation().add(.5,.5,.5),1.5)){
            if(game.canPlay(game.member(p))&&p.getBoundingBox().overlaps(new org.bukkit.util.BoundingBox(b.getX(),b.getY(),b.getZ(),b.getX()+1,b.getY()+1,b.getZ()+1)))return false;
        }
        return true;
    }
    private boolean tower(Player player,Block block,Side side) {
        var toward=player.getLocation().getDirection();toward.setY(0);
        BlockFace door=Math.abs(toward.getX())>Math.abs(toward.getZ())?
            (toward.getX()>0?BlockFace.WEST:BlockFace.EAST):(toward.getZ()>0?BlockFace.NORTH:BlockFace.SOUTH);
        Set<Block> walls=new LinkedHashSet<>();
        for(int y=0;y<5;y++)for(int x=-2;x<=2;x++)for(int z=-2;z<=2;z++){
            int d=Math.max(Math.abs(x),Math.abs(z));
            if(d!=2||(y==4&&((Math.abs(x)+Math.abs(z))%2==1)))continue;
            if(y<2&&x==door.getModX()*2&&z==door.getModZ()*2)continue;
            var b=block.getRelative(x,y,z);
            if(free(b))walls.add(b);
        }
        if(walls.size()<34)return false;
        for(Block b:walls){b.setType(side.block("WOOL"),false);remember(b,game.teams.get(side));}
        for(int y=0;y<5;y++){
            var back=block.getRelative(door.getOppositeFace(),2).getRelative(0,y,0);
            var b=back.getRelative(door);
            if(!walls.contains(back)||!free(b))continue;
            var data=(Directional)Material.LADDER.createBlockData();
            data.setFacing(door);b.setBlockData(data,false);remember(b,game.teams.get(side));
        }
        world.playSound(block.getLocation(),Sound.BLOCK_WOOL_PLACE,1f,.6f);
        return true;
    }
    private void bridge(Projectile pr,Fighter owner) {
        Location loc=pr.getLocation();
        Vector step=pr.getVelocity();
        if(!game.map.inBounds(loc)||loc.getY()<game.map.voidY()+5){pr.remove();return;}
        for(int i=0;i<3;i++) {
            var at=loc.clone().subtract(step.clone().multiply(i/3.0)).subtract(0,2.15,0);
            var center=at.getBlock();
            for(int w=-1;w<=1;w++){
                var b=Math.abs(step.getX())>Math.abs(step.getZ())?center.getRelative(0,0,w):center.getRelative(w,0,0);
                if(free(b)){
                    b.setType(owner.team.side.block("WOOL"),false);remember(b,owner.team);
                }
            }
        }
    }
    // Paper's ray clip finds an entry face. It can miss a shot that starts
    // inside a target, including when the hit margin grows between two ticks.
    // Only fill that gap; leave normal flight and block occlusion to the server.
    private boolean touchingOpponent(LargeFireball ball,Fighter owner){
        Vector point=ball.getLocation().toVector();
        double margin=Math.clamp((ball.getTicksLived()-1)*.05,0,.3);
        for(Fighter f:game.roster.values()){
            if(f.team==owner.team||!game.canPlay(f)||f.protectedNow(game.age))continue;
            Player target=f.online();
            if(target==null||target.getWorld()!=world)continue;
            var box=target.getBoundingBox();
            if(box.contains(point))return true;
            if(margin==0||!box.clone().expand(margin).contains(point))continue;
            Vector step=ball.getVelocity();
            if(step.lengthSquared()>1.0E-8 && box.rayTrace(point,step,step.length())!=null)return true;
        }
        return false;
    }
    void impact(Projectile projectile,Location hit){
        Missile m=missiles.remove(projectile.getUniqueId());if(m==null)return;
        String type=Ui.kind(projectile);
        projectile.remove();
        if(game.phase!=Match.Phase.RUNNING)return;
        if(type.equals("fireball"))blast(hit,m.owner,false);
        else if(type.equals("silverfish"))guard(hit,m.owner,false);
    }
    private void prime(Fighter owner,Location loc){
        var tnt=world.spawn(loc,TNTPrimed.class,e->{
            Ui.tag(e,"bomb");e.setFuseTicks(80);e.setSource(owner.online());
            e.setYield(0);e.setIsIncendiary(false);e.setVelocity(new Vector(0,.12,0));
        });
        explosives.put(tnt.getUniqueId(),owner);
        world.playSound(loc,Sound.ENTITY_TNT_PRIMED,1f,1f);
    }
    void explode(Entity entity){
        if(entity instanceof Projectile pr){impact(pr,pr.getLocation());return;}
        Fighter owner=explosives.remove(entity.getUniqueId());
        if(owner!=null && game.phase==Match.Phase.RUNNING)blast(entity.getLocation(),owner,true);
        entity.remove();
    }
    private boolean shielded(Location from,Block block,boolean tnt){
        Vector dir=block.getLocation().add(.5,.5,.5).toVector().subtract(from.toVector());
        double length=dir.length();if(length<=.6)return false;
        dir.normalize().multiply(.23);
        Location at=from.clone();
        for(double s=0;s<length-.35;s+=.23,at.add(dir)) {
            Block b=at.getBlock();
            if(b.equals(block))continue;
            Material mat=b.getType();
            if(mat==Material.WATER||mat==Material.OBSIDIAN||mat.name().endsWith("_STAINED_GLASS")||(!tnt&&mat==Material.END_STONE))return true;
            if(mat.isOccluding()&&!placed.contains(b))return true;
        }
        return false;
    }
    void blast(Location at,Fighter user,boolean tnt){
        world.spawnParticle(Particle.EXPLOSION_EMITTER,at,1);
        world.playSound(at,Sound.ENTITY_GENERIC_EXPLODE,1.5f,tnt?.8f:1.15f);
        game.fun.copies.blast(user,at,tnt?6.1:5.45);
        double radius=tnt?4.15:2.85*game.rules.fireballBreak;
        var broken=new ArrayList<Block>();
        for(Block b:placed){
            Material type=b.getType();
            if(type==Material.OBSIDIAN||type.name().endsWith("_STAINED_GLASS")||type==Material.TNT)continue;
            if(!tnt && (type==Material.END_STONE||type.name().endsWith("_TERRACOTTA")))continue;
            double range=type==Material.END_STONE?2.1:radius;
            if(range<=0||b.getLocation().add(.5,.5,.5).distanceSquared(at)>range*range || shielded(at,b,tnt))continue;
            broken.add(b);
        }
        for(var b:broken){destroyed(b,user);b.setType(Material.AIR,false);}
        for(Fighter f:game.roster.values()){
            if(!f.alive()||f!=user&&user.team==f.team)continue;
            Player p=f.online();if(p==null||p.getWorld()!=world)continue;
            Vector delta=p.getLocation().add(0,.72,0).toVector().subtract(at.toVector());
            double distance=delta.length(),r=tnt?6.1:5.45;
            if(distance>r || (f!=user&&f.protectedNow(game.age)))continue;
            boolean self=f==user;double scale=1-distance/r;
            if(!self)game.hit(f,user);
            double damage=self?(tnt?6:2.5):(tnt?14:8);
            p.damage(Math.max(.1,damage*scale));
            if(game.phase!=Match.Phase.RUNNING)return;
            if(!f.alive())continue;
            if(distance<.05)delta.setY(1);
            Vector kb=delta.normalize().multiply((tnt?2.5:2.05)*scale);
            kb.setY(Math.min(1.4,Math.max(.34,Math.abs(kb.getY())*.45+.74*scale)));
            if(!tnt)kb.multiply(game.rules.fireballPush);
            p.setVelocity(p.getVelocity().multiply(.25).add(kb));
        }
    }

    private void guard(Location at,Fighter owner,boolean large) {
        if(!game.map.inBounds(at)||at.getY()<game.map.voidY()||owner.team.eliminated)return;
        Mob m=large?world.spawn(at,IronGolem.class,e->e.setPlayerCreated(false)):world.spawn(at,Silverfish.class);
        Ui.tag(m,"guard");m.setCanPickupItems(false);m.setRemoveWhenFarAway(false);
        m.setCustomNameVisible(true);
        var max=m.getAttribute(org.bukkit.attribute.Attribute.MAX_HEALTH);
        if(max!=null){max.setBaseValue(large?36:8);m.setHealth(max.getValue());}
        int seconds=15;
        double melee=1;
        if(large){
            var zone=game.layout.homes().guardZone(owner.team.side,at.getBlockX(),at.getBlockZ());
            seconds=zone.seconds;
            melee=zone.damage(game.rules.golemDamage);
        }
        Guard guard=new Guard(m,owner,game.age+seconds*20,melee);
        guards.put(m.getUniqueId(),guard);
        guardName(guard);
    }
    double guardMeleeMultiplier(IronGolem mob){
        Guard g=guards.get(mob.getUniqueId());
        return g==null ? 1 : g.meleeMultiplier;
    }
    private void guardName(Guard g) {
        int left=(g.expires-game.age+19)/20;
        g.mob.customName(Ui.c(g.owner.team.side.tint+(g.mob instanceof IronGolem?"守卫":"蠹虫")+" §f"+left+"s"));
    }
    private void tickGuards(){
        if(guards.isEmpty())return;
        for(var it=guards.values().iterator();it.hasNext();){
            Guard g=it.next();
            if(!active(g)){
                g.mob.remove();it.remove();continue;
            }
            if((g.expires-game.age)%20==0)guardName(g);
            if(game.age%10!=0)continue;
            LivingEntity target=guardTargets(g).preferred();
            if(!Objects.equals(g.mob.getTarget(),target))g.mob.setTarget(target);
        }
    }
    boolean executeGuard(Entity target,Fighter attacker){
        Guard guard=guards.get(target.getUniqueId());
        if(guard==null||guard.owner.team==attacker.team||!guard.mob.isValid()||guard.mob.isDead())return false;
        guards.remove(target.getUniqueId());
        guard.mob.remove();
        game.bases.inCombat(attacker);
        attacker.shieldUntil=0;
        if(attacker.hidden)Gear.reveal(game,attacker);
        return true;
    }
    Fighter owner(Entity e) {
        if(e instanceof Player p)return game.member(p);
        if(e instanceof Projectile pr && pr.getShooter() instanceof Player p)return game.member(p);
        if(e==null)return null;
        var guard=guards.get(e.getUniqueId());return guard!=null?guard.owner:explosives.get(e.getUniqueId());
    }
    private boolean active(Guard g) {
        return g!=null&&game.age<g.expires&&!g.owner.team.eliminated&&g.mob.isValid()&&!g.mob.isDead()
            &&g.mob.getWorld()==world&&g.mob.getY()>=game.map.voidY();
    }
    private boolean enemyPlayer(Guard g,Player p) {
        Fighter f=game.member(p);
        return game.canPlay(f)&&f.team!=g.owner.team&&!p.hasPotionEffect(org.bukkit.potion.PotionEffectType.INVISIBILITY);
    }
    private GuardTargets<LivingEntity> guardTargets(Guard g) {
        var options=new GuardTargets<LivingEntity>();
        Location at=g.mob.getLocation();
        for(Player p:world.getNearbyPlayers(at,GuardTargets.RANGE)){
            if(enemyPlayer(g,p))options.player(p,at.distanceSquared(p.getLocation()));
        }
        if(g.mob instanceof IronGolem&&guards.size()>1){
            for(IronGolem other:world.getNearbyEntitiesByType(IronGolem.class,at,GuardTargets.RANGE)){
                Guard rival=guards.get(other.getUniqueId());
                if(active(rival)&&rival.owner.team!=g.owner.team)options.golem(other,at.distanceSquared(other.getLocation()));
            }
        }
        return options;
    }
    boolean permitTarget(Entity entity,LivingEntity target) {
        Guard g=guards.get(entity.getUniqueId());
        if(!active(g))return false;
        boolean player=target instanceof Player p&&enemyPlayer(g,p);
        if(!(g.mob instanceof IronGolem)||guards.size()==1)return player;
        if(!player&&!(target instanceof IronGolem))return false;
        // Native retaliation must obey the same priorities as the regular scan.
        return guardTargets(g).allows(target,player);
    }
    int pending(Squad t){return (int)repairs.values().stream().filter(x->x.team==t).count();}
    private Built forget(Block b){
        for(var set:targets.values())set.remove(b);
        placed.remove(b);return owners.remove(b);
    }
    private void remember(Block b,Squad builder){
        // A replacement has a fresh owner and age. Never repair over a newer build.
        forget(b);repairs.remove(b);placed.add(b);
        Material type=b.getType();
        if(type==Material.TNT||type==Material.SPONGE||type==Material.WET_SPONGE)return;
        owners.put(b,new Built(builder,b.getBlockData(),game.age));
        // Track existing construction as well as blocks placed after the purchase.
        for(Squad t:game.teams.values()){
            if(t!=builder&&!t.eliminated&&game.rules.base.inEngineerRange(t.base,b.getX(),b.getZ()))
                targets.computeIfAbsent(t,ignored->new LinkedHashSet<>()).add(b);
        }
    }
    private void destroyed(Block b,Fighter by){
        Built old=forget(b);
        if(old==null||by==null||old.team==by.team||old.team.eliminated)return;
        if(old.team.facilities.contains(Squad.Facility.BRIDGE)
            &&game.rules.base.inEngineerRange(old.team.base,b.getX(),b.getZ()))repairs.put(b,old);
    }
    private void removeOne(Squad t){
        var set=targets.get(t);if(set==null)return;
        while(!set.isEmpty()){
            Block b=set.getFirst();
            Built old=owners.get(b);
            if(old==null||old.team==t||!placed.contains(b)){set.removeFirst();continue;}
            if(!game.rules.base.removable(old.when,game.age))return;
            if(b.getType()!=old.data.getMaterial()){forget(b);continue;}
            // Machine cleanup has no item drop and never queues a repair in an overlapping zone.
            forget(b);b.setType(Material.AIR,false);t.removedBlocks++;
            game.world.spawnParticle(Particle.CLOUD,b.getLocation().add(.5,.5,.5),4,.15,.15,.15,.025);
            return;
        }
    }
    private void restoreOne(Squad t){
        Block best=null;long nearest=Long.MAX_VALUE;
        // Insertion order breaks ties. A player or a mask in a closer spot
        // postpones that cell, without blocking all other repairs.
        for(var it=repairs.entrySet().iterator();it.hasNext();){
            var e=it.next();var b=e.getKey();var old=e.getValue();
            if(old.team!=t||game.fun.masks.at(b))continue;
            long distance=BaseSettings.repairPriority(t.base,b.getX(),b.getY(),b.getZ());
            if(distance>=nearest)continue;
            if(placed.contains(b)||!b.isEmpty()&&!water.contains(b)){it.remove();continue;}
            if(water.contains(b)||!free(b)||!old.data.isSupported(b))continue;
            best=b;nearest=distance;
        }
        if(best==null)return;
        Built old=repairs.remove(best);
        best.setBlockData(old.data,false);remember(best,t);t.repairedBlocks++;
        world.spawnParticle(Particle.HAPPY_VILLAGER,best.getLocation().add(.5,1.03,.5),3,.24,.06,.24);
    }
    private void maintain(){
        for(Squad t:game.teams.values()){
            if(t.eliminated||!t.facilities.contains(Squad.Facility.BRIDGE))continue;
            if(game.age>=t.nextRemoval){
                t.nextRemoval=game.age+game.rules.base.removeEvery;
                removeOne(t);
            }
            if(game.age>=t.nextRepair){
                t.nextRepair=game.age+game.rules.base.repairEvery;
                restoreOne(t);
            }
        }
    }
    private static BridgePaths.Cell pos(Block b){
        return new BridgePaths.Cell(b.getX(),b.getY(),b.getZ());
    }
    private boolean center(Block b){return central.inside(b.getX(),b.getZ());}
    private void cleanCenter(){
        var floor=new HashMap<BridgePaths.Cell,Side>();
        for(var e:owners.entrySet()){
            Block b=e.getKey();
            if(!central.pathColumn(b.getX(),b.getZ()))continue;
            Material type=b.getType();
            if(type!=e.getValue().data.getMaterial()||!type.isSolid())continue;
            floor.put(pos(b),switch(type){
                case RED_WOOL -> Side.R;
                case BLUE_WOOL -> Side.B;
                case LIME_WOOL -> Side.G;
                case YELLOW_WOOL -> Side.Y;
                default -> null;
            });
        }
        var keep=new BridgePaths(central,floor).preserve();
        // A scheduled cleanup never awards inventory or queues automatic rebuilding.
        repairs.keySet().removeIf(this::center);
        int count=0;
        var clearing=new ArrayList<Block>();
        for(Block b:placed)if(center(b)&&!keep.contains(pos(b)))clearing.add(b);
        for(Block b:clearing){
            var data=forget(b);
            if(data!=null&&b.getType()!=data.data.getMaterial())continue;
            if(data==null&&b.getType()!=Material.TNT&&b.getType()!=Material.SPONGE&&b.getType()!=Material.WET_SPONGE)continue;
            b.setType(Material.AIR,false);count++;
        }
        for(var it=water.iterator();it.hasNext();){
            var b=it.next();
            if(!center(b))continue;
            if(b.getType()==Material.WATER){b.setType(Material.AIR,false);count++;}
            it.remove();
        }
        if(count>0)game.say("§b中岛清理 §8· §f移除 "+count+" 格，按中岛桥头羊毛颜色，每色最多保留 3 条单格路。");
    }
    void tick(){
        turrets.tick();
        if(game.phase!=Match.Phase.RUNNING)return;
        if(game.age%CLEAN_TICKS==0)cleanCenter();
        else if(game.age%CLEAN_TICKS==CLEAN_TICKS-200&&
            (placed.stream().anyMatch(this::center)||water.stream().anyMatch(this::center)))
            game.say("§e10 秒后清理中岛及周边 10 格，从中岛向外每色最多留 3 条单格路，长桥优先。");
        maintain();
        // A hit removes the current missile, and a final kill can end the match.
        if(!missiles.isEmpty())for(Missile m:List.copyOf(missiles.values())){
            if(game.age>=m.expires||!m.projectile.isValid()||!game.map.inBounds(m.projectile.getLocation())){
                missiles.remove(m.projectile.getUniqueId());m.projectile.remove();continue;
            }
            if(m.projectile instanceof LargeFireball ball && touchingOpponent(ball,m.owner)){
                impact(ball,ball.getLocation());
                if(game.phase!=Match.Phase.RUNNING)return;
                continue;
            }
            if(m.projectile instanceof Egg)bridge(m.projectile,m.owner);
        }
        tickGuards();
        if(game.age%100==0){
            water.removeIf(b->b.getType()!=Material.WATER);
            placed.removeIf(b->b.getType().isAir());
            owners.keySet().retainAll(placed);
            for(var set:targets.values())set.retainAll(placed);
        }
    }
    void ownerDied(Fighter f) {
        for(EnderPearl e:world.getEntitiesByClass(EnderPearl.class))if(e.getShooter() instanceof Player p&&p.getUniqueId().equals(f.id))e.remove();
    }
    void clear(){
        turrets.clear();
        for(var m:missiles.values())m.projectile.remove();
        for(var g:guards.values())g.mob.remove();
        for(UUID id:explosives.keySet()){Entity e=world.getEntity(id);if(e!=null)e.remove();}
        guards.clear();missiles.clear();explosives.clear();placed.clear();water.clear();
        owners.clear();repairs.clear();targets.clear();
    }
}
