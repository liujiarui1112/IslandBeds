package cn.xianjian.islandbeds;

import java.util.*;
import java.util.concurrent.ThreadLocalRandom;
import org.bukkit.*;
import org.bukkit.entity.*;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.Vector;
import static cn.xianjian.islandbeds.BaseRound.*;

/** Private, non-colliding visuals. The only real items are the two bound loans.
 * No vanilla hook, fishing loot or damaging projectile is ever created. */
final class TaskField {
    static final class Worker {
        final Player player;
        int useAfter;
        int soul=-1,since;
        Line line;
        ItemDisplay bob;
        Worker(Player p){player=p;}
    }
    private static final String[] STATIONS={"床区","熔炉","商店","队伍箱","岛沿"};
    private static final Material[] MARKS={Material.RED_BED,Material.FURNACE,Material.GOLD_INGOT,Material.CHEST,Material.COMPASS};
    private static final Material[] BALLOONS={Material.RED_CONCRETE,Material.LIME_CONCRETE,Material.LIGHT_BLUE_CONCRETE,Material.YELLOW_CONCRETE,
        Material.PINK_CONCRETE,Material.ORANGE_CONCRETE,Material.PURPLE_CONCRETE,Material.CYAN_CONCRETE};
    private static final Color[] PALETTE={Color.RED,Color.LIME,Color.AQUA,Color.YELLOW,Color.FUCHSIA,Color.ORANGE,Color.PURPLE,Color.TEAL};
    private static final class Shot {
        final Worker owner;
        final ItemDisplay display;
        final Vector velocity;
        int life=18;
        Shot(Worker w,ItemDisplay display,Vector direction){owner=w;this.display=display;velocity=direction;}
    }
    private final BaseTasks service;
    private final Match game;
    private final BaseTasks.Contract contract;
    private final BaseRound round;
    private final TaskSites sites;
    private final CenterZone terrain;
    private final Map<Integer,ItemDisplay> marks=new LinkedHashMap<>();
    private final Map<Integer,TextDisplay> signs=new HashMap<>();
    private final List<Shot> shots=new ArrayList<>();
    private final Random random=new Random();
    private final Location edge;

    TaskField(BaseTasks service,BaseTasks.Contract c){
        this.service=service;game=service.game;contract=c;round=c.round;
        sites=game.plugin.worlds.taskSites.get(c.team.base);
        terrain=game.plugin.worlds.centers.get(game.map.id());
        edge=sites.edge.at(game.world);
        if(round.selected==Kind.PATROL||round.selected==Kind.SOUL){
            boolean soul=round.selected==Kind.SOUL;
            var points=soul?sites.souls(random):sites.patrol;
            Set<Field.Point> used=new HashSet<>();
            for(int i=0;i<5;i++){
                var p=openPoint(points.get(i),used);
                used.add(p);
                Location spot=p.at(game.world).add(0,1.22,0);
                ItemDisplay item=item(spot,soul?Material.SOUL_LANTERN:MARKS[i],.68f,soul?Color.AQUA:Color.YELLOW);
                marks.put(i,item);
                var name=soul?"§b✦ 灵魂 "+(i+1):"§e巡检 · "+STATIONS[i];
                signs.put(i,label(spot.clone().add(0,.48,0),name));
            }
        }else if(round.selected==Kind.AIR){
            for(int i=0;i<8;i++){
                var d=item(balloon(i),BALLOONS[i],1.45f,PALETTE[i]);
                var tr=d.getTransformation();
                tr.getScale().set(1.45f,1.66f,1.45f);d.setTransformation(tr);
                d.setTeleportDuration(2);marks.put(i,d);
            }
        }else if(round.selected==Kind.ANGLING){
            signs.put(-1,label(edge.clone().add(0,1.75,0),"§b抛竿区 · 朝岛外右键"));
        }
    }
    private Field.Point openPoint(Field.Point want,Set<Field.Point> used){
        if(free(want)&&!used.contains(want))return want;
        return sites.floor.stream().filter(p->!used.contains(p)&&free(p))
            .min(Comparator.comparingDouble(p->p.distance2(want.at(game.world)))).orElse(want);
    }
    private boolean free(Field.Point p){
        var feet=p.block(game.world);
        return feet.isPassable()&&feet.getRelative(0,1,0).isPassable();
    }
    private <D extends Display> void prepare(D d){
        Ui.tag(d,"task-effect");d.setVisibleByDefault(false);d.setGravity(false);d.setInvulnerable(true);
        d.setBrightness(new Display.Brightness(15,15));d.setViewRange(.85f);
    }
    private TextDisplay label(Location at,String name){
        return game.world.spawn(at,TextDisplay.class,d->{
            prepare(d);d.setBillboard(Display.Billboard.CENTER);
            d.setShadowed(true);d.setSeeThrough(true);d.text(Ui.c(name));
            d.setDefaultBackground(false);d.setBackgroundColor(Color.fromARGB(105,10,24,38));
        });
    }
    private ItemDisplay item(Location at,Material material,float scale,Color color){
        return game.world.spawn(at,ItemDisplay.class,d->{
            prepare(d);
            d.setItemStack(new ItemStack(material));
            d.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.NONE);
            var tr=d.getTransformation();tr.getScale().set(scale);d.setTransformation(tr);
            if(color!=null){d.setGlowColorOverride(color);d.setGlowing(true);}
        });
    }
    private Location balloon(int i){
        double angle=(game.age+i*23)*.038;
        double side=((i%4)-1.5)*3.2+Math.sin(angle)*.53;
        double ahead=4.5+(i/4)*1.4+Math.cos(angle)*.42;
        return edge.clone().add(sites.dx*ahead-sites.dz*side,5.4+i/4*3.25+Math.cos(angle)*.55,sites.dz*ahead+sites.dx*side);
    }
    void join(Worker w){
        for(var d:marks.values())w.player.showEntity(game.plugin,d);
        for(var d:signs.values())w.player.showEntity(game.plugin,d);
    }
    void leave(Worker w){
        if(w.player.isOnline()){
            for(var d:marks.values())w.player.hideEntity(game.plugin,d);
            for(var d:signs.values())w.player.hideEntity(game.plugin,d);
        }
        pull(w);
        shots.removeIf(shot->{if(shot.owner!=w)return false;shot.display.remove();return true;});
        w.soul=-1;
    }
    void clear(){
        marks.values().forEach(Entity::remove);signs.values().forEach(Entity::remove);
        marks.clear();signs.clear();
        for(var shot:shots)shot.display.remove();
        shots.clear();
    }
    private boolean holding(Worker w){
        return TaskKit.TOOL.equals(Ui.kind(w.player.getInventory().getItemInMainHand()));
    }
    void use(Worker w){
        switch(round.selected){
            case PATROL,SOUL -> checkPoint(w);
            case ANGLING -> fish(w);
            case AIR -> shoot(w);
            default -> {}
        }
    }
    private int closest(Location at){
        int index=-1;double best=Double.POSITIVE_INFINITY;
        for(var e:marks.entrySet()){
            double d=e.getValue().getLocation().distanceSquared(at);
            if(d<best){index=e.getKey();best=d;}
        }
        return index;
    }
    private void checkPoint(Worker w){
        Player p=w.player;
        int i=closest(p.getEyeLocation());
        if(i<0)return;
        double d=marks.get(i).getLocation().distance(p.getEyeLocation());
        if(d>3.2){Ui.fail(p,"靠近标记再右键，最近还有 "+(int)Math.ceil(d)+" 格");return;}
        if(round.selected==Kind.PATROL)take(w,i);
        else if(w.soul<0){
            w.soul=i;w.since=game.age;
            Ui.sound(p,Sound.BLOCK_AMETHYST_BLOCK_CHIME,1.05f);
            Ui.bar(p,"§b收集灵魂 · 保持手持灵魂瓶 2 秒");
        }
    }
    private void take(Worker w,int index){
        if(!round.collect(round.selected,index,game.age))return;
        var d=marks.remove(index);var sign=signs.remove(index);
        if(d!=null){
            w.player.spawnParticle(Particle.HAPPY_VILLAGER,d.getLocation(),10,.36,.42,.36,0);
            d.remove();
        }
        if(sign!=null)sign.remove();
        service.changed(contract,w.player,true);
    }

    private void pull(Worker w){
        if(w.bob!=null)w.bob.remove();
        w.bob=null;w.line=null;
    }
    private Location cast(Player p){
        var eye=p.getEyeLocation();
        var aim=eye.clone();aim.setPitch(0);
        var dir=aim.getDirection();
        for(int dist=5;dist<=12;dist++){
            var to=eye.clone().add(dir.clone().multiply(dist));
            to.setY(p.getY()-1.3);
            if(!game.map.inBounds(to))continue;
            if(terrain.ground(to.getBlockX(),to.getBlockZ(),eye.getBlockY()+1)>=0)continue;
            if(game.world.getHighestBlockYAt(to.getBlockX(),to.getBlockZ())>=game.map.voidY())continue;
            // A cast arcs over the lip. Check the horizontal part at eye height.
            if(game.world.rayTraceBlocks(eye,dir,dist,FluidCollisionMode.NEVER,true)!=null)return null;
            return to;
        }
        return null;
    }
    private void fish(Worker w){
        Player p=w.player;
        if(w.line!=null){
            boolean bite=w.line.bite(game.age);pull(w);
            if(bite&&round.catchFish(game.age)){
                Ui.sound(p,Sound.ENTITY_FISHING_BOBBER_RETRIEVE,1.3f);
                service.changed(contract,p,true);
            }else Ui.fail(p,"还没咬钩，再次右键抛竿");
            return;
        }
        var to=cast(p);
        if(to==null){Ui.fail(p,"面向岛外空旷处抛竿，可到蓝色标记旁尝试");return;}
        w.bob=item(to,Material.RED_WOOL,.48f,Color.RED);
        p.showEntity(game.plugin,w.bob);
        w.line=new Line(game.age,random);
        Ui.sound(p,Sound.ENTITY_FISHING_BOBBER_THROW,1.2f);
        Ui.bar(p,"§e等待浮漂变绿后右键收竿");
    }
    private void line(Worker w){
        Player p=w.player;
        var point=w.bob.getLocation();
        if(!holding(w)||point.distanceSquared(p.getLocation())>18*18){
            pull(w);Ui.bar(p,"§7已收线，可再次抛竿");return;
        }
        if(game.age>=w.line.expires){pull(w);Ui.bar(p,"§e鱼跑了，右键重新抛竿");return;}
        if(game.age==w.line.ready){
            w.bob.setItemStack(new ItemStack(Material.LIME_WOOL));w.bob.setGlowColorOverride(Color.LIME);
            Ui.sound(p,Sound.ENTITY_FISHING_BOBBER_SPLASH,1.2f);
        }
        if(game.age%4==0){
            boolean ready=w.line.bite(game.age);
            if(ready)p.spawnParticle(Particle.HAPPY_VILLAGER,point,8,.28,.32,.28,0);
            var here=p.getEyeLocation().add(0,-.32,0);
            var step=point.clone().subtract(here).toVector().multiply(1.0/14);
            for(int j=1;j<14;j++){
                here.add(step);
                p.spawnParticle(Particle.END_ROD,here.clone().add(0,Math.sin(j*Math.PI/14)*.75,0),1,0,0,0,0);
            }
            if(ready)Ui.bar(p,"§a§l咬钩了！现在右键收竿");
        }
    }
    private void shoot(Worker w){
        var eye=w.player.getEyeLocation();
        var d=item(eye,Material.SNOWBALL,.68f,null);d.setTeleportDuration(1);
        d.setBillboard(Display.Billboard.CENTER);
        w.player.showEntity(game.plugin,d);
        shots.add(new Shot(w,d,eye.getDirection().multiply(1.65)));
        Ui.sound(w.player,Sound.ENTITY_SNOWBALL_THROW,1.16f);
    }
    /** Return distance along the segment to the first sphere hit, or infinity for a miss. */
    static double intersection(Vector delta,Vector unit,double distance){
        double t=delta.dot(unit);
        double disc=1.21-delta.lengthSquared()+t*t;
        if(disc<0)return Double.POSITIVE_INFINITY;
        double half=Math.sqrt(disc);
        return t+half<0||t-half>distance?Double.POSITIVE_INFINITY:Math.max(0,t-half);
    }
    private void arrows(){
        for(var it=shots.iterator();it.hasNext();){
            var shot=it.next();
            var from=shot.display.getLocation();
            double dist=shot.velocity.length();
            var aim=shot.velocity.clone().normalize();
            var block=game.world.rayTraceBlocks(from,aim,dist,FluidCollisionMode.NEVER,true);
            double closest=block==null?Double.POSITIVE_INFINITY:block.getHitPosition().distance(from.toVector());
            int target=-1;
            for(var e:marks.entrySet()){
                var delta=e.getValue().getLocation().subtract(from).toVector();
                double hit=intersection(delta,aim,dist);
                if(hit<closest){target=e.getKey();closest=hit;}
            }
            if(target>=0||block!=null||--shot.life<=0){
                it.remove();shot.display.remove();
                if(target>=0){
                    Ui.sound(shot.owner.player,Sound.ENTITY_ITEM_PICKUP,1.6f);
                    take(shot.owner,target);
                    if(round.finished())return;
                }
            }else{
                var at=from.add(shot.velocity);
                shot.display.teleport(at);
                shot.owner.player.spawnParticle(Particle.SNOWFLAKE,at,2,.02,.02,.02,.007);
                shot.velocity.multiply(.99).setY(shot.velocity.getY()-.03);
            }
        }
    }

    void interrupt(Player p){
        Worker w=contract.equipped(p.getUniqueId())?contract.worker:null;
        if(w!=null&&w.soul>=0){w.soul=-1;Ui.bar(p,"§c收集已中断，靠近后可重新右键");}
    }
    private void soul(Worker w){
        var m=marks.get(w.soul);
        if(m==null||!holding(w)||m.getLocation().distanceSquared(w.player.getEyeLocation())>3.2*3.2){
            interrupt(w.player);return;
        }
        int elapsed=game.age-w.since;
        if(elapsed>=CHANNEL){
            int i=w.soul;w.soul=-1;take(w,i);
        }else if(elapsed%4==0){
            int bars=elapsed/4;
            Ui.bar(w.player,"§b收集灵魂   §3"+"▰".repeat(bars)+"§7"+"▱".repeat(10-bars));
        }
    }
    void tick(){
        if(round.selected==Kind.AIR){
            if(game.age%2==0)marks.forEach((i,d)->d.teleport(balloon(i)));
            arrows();
            if(round.finished())return;
        }
        Worker w=contract.worker;
        if(w==null)return;
        if(w.line!=null)line(w);
        if(w.soul>=0)soul(w);
        if(round.finished())return;
        if(game.age%8==0)for(var m:marks.values()){
            var at=m.getLocation();
            if(round.selected==Kind.SOUL)w.player.spawnParticle(Particle.SOUL_FIRE_FLAME,at,4,.23,.22,.23,.008);
            if(round.selected==Kind.AIR)for(int h=1;h<=3;h++)
                w.player.spawnParticle(Particle.END_ROD,at.clone().add(0,-.83-.21*h,0),1,0,0,0,0);
        }
        if(game.age%20==0&&holding(w)&&w.line==null&&w.soul<0){
            String hint=switch(round.selected){
                case PATROL,SOUL -> {
                    int i=closest(w.player.getEyeLocation());
                    if(i<0)yield "";
                    int distance=(int)Math.ceil(marks.get(i).getLocation().distance(w.player.getEyeLocation()));
                    yield "最近"+(round.selected==Kind.PATROL?STATIONS[i]:"灵魂")+" "+distance+" 格 · 靠近右键";
                }
                case AIR -> "面向中岛抬头 · 右键投雪球";
                case ANGLING -> "站在岛边 · 朝虚空右键抛竿";
                default -> "";
            };
            Ui.bar(w.player,"§b"+round.selected.title+" "+round.progress+"/"+round.selected.goal+"  §f"+hint+"  §e"+Rules.time(round.end-game.age));
        }
    }
}
