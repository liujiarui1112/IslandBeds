package cn.xianjian.islandbeds;

import org.bukkit.*;
import org.bukkit.block.*;
import org.bukkit.block.data.Directional;
import org.bukkit.entity.*;
import org.bukkit.inventory.*;
import org.bukkit.util.Vector;
import java.util.*;

/** Player-built terrain, limited-duration projectiles and defenders for one world. */
final class Powers {
    private record Missile(Projectile projectile,Fighter owner,int expires){}
    private record Guard(Mob mob,Fighter owner,int expires){}
    private final Match game;
    private final World world;
    final Set<Block> placed=new HashSet<>(), water=new HashSet<>();
    private final Map<UUID,Missile> missiles=new HashMap<>();
    private final Map<UUID,Guard> guards=new HashMap<>();
    private final Map<UUID,Fighter> explosives=new HashMap<>();
    private static final Set<Material> BLOCKS;
    static {
        var blocks=EnumSet.of(Material.END_STONE,Material.OAK_PLANKS,Material.OBSIDIAN,Material.LADDER,Material.TNT,Material.SPONGE);
        for(Side s:Side.values())for(String mat:List.of("WOOL","TERRACOTTA","STAINED_GLASS"))blocks.add(s.block(mat));
        BLOCKS=Set.copyOf(blocks);
    }
    Powers(Match game){this.game=game;world=game.world;}
    private boolean buildable(Block b) {
        if(b.getWorld()!=world||b.getY()>game.map.ceiling()||b.getY()<game.map.voidY()+3)return false;
        Location pos=b.getLocation().add(.5,.5,.5);
        if(!game.map.inBounds(pos)||!world.getWorldBorder().isInside(pos))return false;
        for(Squad t:game.teams.values())if(t.base.safeZone(pos))return false;
        for(var p:game.map.diamonds())if(p.horizontal(pos)<1.9 && Math.abs(p.y()-pos.getY())<4)return false;
        for(var p:game.map.emeralds())if(p.horizontal(pos)<1.9 && Math.abs(p.y()-pos.getY())<4)return false;
        return true;
    }
    boolean canPlace(Block b,Material mat,Player p){
        if(!BLOCKS.contains(mat))return false;
        if(!buildable(b)){
            Ui.bar(p,b.getY()>game.map.ceiling()?"§c已到搭建高度上限 "+game.map.ceiling():"§c这里是保护区或超出场地");
            return false;
        }
        return true;
    }
    void placed(Block b,Fighter f) {
        water.remove(b);
        placed.add(b);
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
        placed.remove(b);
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
            placed.add(next);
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
    private static void use(Player p){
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
            case "tracker" -> game.track(p,f,true);
            default -> {return false;}
        }
        return true;
    }
    private boolean free(Block b) {
        if(!b.isEmpty()||!buildable(b))return false;
        for(Player p:world.getNearbyPlayers(b.getLocation().add(.5,.5,.5),1.5)){
            if(p.getGameMode()!=GameMode.SPECTATOR&&p.getBoundingBox().overlaps(new org.bukkit.util.BoundingBox(b.getX(),b.getY(),b.getZ(),b.getX()+1,b.getY()+1,b.getZ()+1)))return false;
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
        for(Block b:walls){b.setType(side.block("WOOL"),false);placed.add(b);}
        for(int y=0;y<5;y++){
            var back=block.getRelative(door.getOppositeFace(),2).getRelative(0,y,0);
            var b=back.getRelative(door);
            if(!walls.contains(back)||!free(b))continue;
            var data=(Directional)Material.LADDER.createBlockData();
            data.setFacing(door);b.setBlockData(data,false);placed.add(b);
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
                    b.setType(owner.team.side.block("WOOL"),false);placed.add(b);
                }
            }
        }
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
        double radius=tnt?4.15:2.85;
        var broken=new ArrayList<Block>();
        for(Block b:placed){
            Material type=b.getType();
            if(type==Material.OBSIDIAN||type.name().endsWith("_STAINED_GLASS")||type==Material.TNT)continue;
            if(!tnt && (type==Material.END_STONE||type.name().endsWith("_TERRACOTTA")))continue;
            double range=type==Material.END_STONE?2.1:radius;
            if(b.getLocation().add(.5,.5,.5).distanceSquared(at)>range*range || shielded(at,b,tnt))continue;
            broken.add(b);
        }
        for(var b:broken){placed.remove(b);b.setType(Material.AIR,false);}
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
            if(!f.alive())continue;
            if(distance<.05)delta.setY(1);
            Vector kb=delta.normalize().multiply((tnt?2.5:2.05)*scale);
            kb.setY(Math.min(1.4,Math.max(.34,Math.abs(kb.getY())*.45+.74*scale)));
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
        guards.put(m.getUniqueId(),new Guard(m,owner,game.age+(large?1200:300)));
    }
    Fighter owner(Entity e) {
        if(e instanceof Player p)return game.member(p);
        if(e instanceof Projectile pr && pr.getShooter() instanceof Player p)return game.member(p);
        if(e==null)return null;
        var guard=guards.get(e.getUniqueId());return guard!=null?guard.owner:explosives.get(e.getUniqueId());
    }
    boolean permitTarget(Entity entity,Entity target) {
        Guard g=guards.get(entity.getUniqueId());
        if(g==null||!(target instanceof Player p))return false;
        Fighter f=game.member(p);
        return game.canPlay(f)&&f.team!=g.owner.team&&!p.hasPotionEffect(org.bukkit.potion.PotionEffectType.INVISIBILITY);
    }
    void tick(){
        for(var it=missiles.values().iterator();it.hasNext();){
            Missile m=it.next();
            if(game.age>=m.expires||!m.projectile.isValid()||!game.map.inBounds(m.projectile.getLocation())){
                m.projectile.remove();it.remove();continue;
            }
            if(m.projectile instanceof Egg)bridge(m.projectile,m.owner);
        }
        if(game.age%10==0) {
            for(var it=guards.values().iterator();it.hasNext();) {
                var g=it.next();Mob m=g.mob;
                if(!m.isValid()||game.age>=g.expires||g.owner.team.eliminated||m.getY()<game.map.voidY()){
                    m.remove();it.remove();continue;
                }
                m.customName(Ui.c(g.owner.team.side.tint+(m instanceof IronGolem?"守卫":"蠹虫")+" §f"+((g.expires-game.age+19)/20)+"s"));
                Player target=null;double best=18*18;
                for(Player p:world.getNearbyPlayers(m.getLocation(),18)) {
                    if(!permitTarget(m,p))continue;
                    double distance=m.getLocation().distanceSquared(p.getLocation());
                    if(distance<best){target=p;best=distance;}
                }
                if(m.getTarget()!=target)m.setTarget(target);
            }
        }
        if(game.age%100==0){
            water.removeIf(b->b.getType()!=Material.WATER);
            placed.removeIf(b->b.getType().isAir());
        }
    }
    void ownerDied(Fighter f) {
        for(EnderPearl e:world.getEntitiesByClass(EnderPearl.class))if(e.getShooter() instanceof Player p&&p.getUniqueId().equals(f.id))e.remove();
    }
    void clear(){
        for(var m:missiles.values())m.projectile.remove();
        for(var g:guards.values())g.mob.remove();
        for(UUID id:explosives.keySet()){Entity e=world.getEntity(id);if(e!=null)e.remove();}
        guards.clear();missiles.clear();explosives.clear();placed.clear();water.clear();
    }
}

