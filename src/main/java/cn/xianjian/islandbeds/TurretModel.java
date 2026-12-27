package cn.xianjian.islandbeds;

import java.util.ArrayList;
import java.util.List;
import org.bukkit.*;
import org.bukkit.entity.*;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.Vector;

/** A motionless, waxed copper golem on a copper chest. No actual storage is created. */
final class TurretModel {
    final Location at;
    final Interaction target;
    final CopperGolem golem;
    private final Location anchor;
    private final Side side;
    private final List<Entity> parts=new ArrayList<>();
    private final TextDisplay label;
    private final Particle.DustOptions dust;

    TurretModel(Location at,Side side){
        this.at=at;this.side=side;
        dust=new Particle.DustOptions(side.dye,1.25f);
        var world=at.getWorld();
        var forward=new Vector(.5-at.getX(),0,.5-at.getZ());
        anchor=at.clone().add(0,1,0).setDirection(forward);
        try{
            parts.add(world.spawn(at.clone().add(-.5,0,-.5),BlockDisplay.class,b->{
                b.setBlock(side.block("CONCRETE").createBlockData());
                b.setGravity(false);Ui.tag(b,"turret-part");
                b.setGlowColorOverride(Color.fromRGB(side.color.value()));b.setGlowing(true);
                var tr=b.getTransformation();tr.getScale().set(1,.125f,1);
                b.setTransformation(tr);
            }));
            // A chest uses a special item renderer. Block displays alone cannot show its lid.
            parts.add(world.spawn(at.clone().add(0,.625,0).setDirection(forward),ItemDisplay.class,d->{
                d.setItemStack(new ItemStack(Material.WAXED_COPPER_CHEST));
                d.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.NONE);
                d.setGlowColorOverride(Color.fromRGB(side.color.value()));d.setGlowing(true);
                d.setGravity(false);d.setBrightness(new Display.Brightness(15,15));Ui.tag(d,"turret-part");
            }));
            target=world.spawn(at,Interaction.class,e->{
                e.setInteractionWidth(1.0f);e.setInteractionHeight(1.0f);
                e.setResponsive(true);e.setGravity(false);Ui.tag(e,"turret");
            });
            parts.add(target);
            golem=world.spawn(anchor,CopperGolem.class,e->{
                Ui.tag(e,"turret");
                e.setAI(false);e.setAware(false);e.setSilent(true);e.setGravity(false);
                e.setCollidable(false);e.setNoPhysics(true);e.setInvulnerable(true);
                e.setGlowing(true);
                e.setCanPickupItems(false);e.setRemoveWhenFarAway(false);
                e.setOxidizing(CopperGolem.Oxidizing.waxed());
                e.setGolemState(CopperGolem.State.IDLE);
                e.setRotation(anchor.getYaw(),0);e.setBodyYaw(anchor.getYaw());
                var max=e.getAttribute(org.bukkit.attribute.Attribute.MAX_HEALTH);
                if(max!=null)max.setBaseValue(Turrets.HITS);
                e.setHealth(Turrets.HITS);
            });
            parts.add(golem);
            label=Ui.label(anchor.clone().add(0,golem.getHeight()+.20,0),"");
            parts.add(label);label.setViewRange(.58f);
            update(Turrets.LIFETIME,Turrets.HITS);
        }catch(RuntimeException failure){
            remove();throw failure;
        }
    }

    // Living entities take their outline colour from the viewer's scoreboard.
    void outline(Ui.Panel panel,boolean show){
        var team=panel.board.getTeam("ib"+side.name());
        if(team==null)return;
        if(show)team.addEntity(golem);
        else team.removeEntity(golem);
    }
    void lock(){
        if(golem.getVelocity().lengthSquared()>1e-8)golem.setVelocity(new Vector());
        if(golem.getWorld()!=at.getWorld()||golem.getLocation().distanceSquared(anchor)>1e-8)
            golem.teleport(anchor);
    }
    static String healthBar(int hp){
        return "§c"+"❤".repeat(hp)+"§8"+"❤".repeat(Turrets.HITS-hp)+"  §f"+hp+"/"+Turrets.HITS;
    }
    void update(int ticks,int hp){
        int next=((ticks-1)%Turrets.PERIOD+20)/20;
        if(golem.getHealth()!=hp)golem.setHealth(hp);
        label.text(Ui.c(side.name+" §f城防炮台 §7· §e"+((ticks+19)/20)+"s\n"+
            healthBar(hp)+"   §7开火 §f"+next+"s"));
    }
    void fire(){
        var w=at.getWorld();var center=anchor.clone().add(0,.48,0);
        w.playSound(center,Sound.ENTITY_FIREWORK_ROCKET_BLAST,.68f,.8f);
        w.spawnParticle(Particle.FLASH,center,1,side.dye);
        for(int i=0;i<20;i++){
            double angle=i*Math.PI/10;
            w.spawnParticle(Particle.DUST,center.clone().add(Math.cos(angle)*1.23,0,Math.sin(angle)*1.23),1,0,0,0,0,dust);
        }
    }
    void hit(boolean broken){
        var w=at.getWorld();
        w.playSound(anchor,broken?Sound.ENTITY_COPPER_GOLEM_DEATH:Sound.ENTITY_COPPER_GOLEM_HURT,.74f,1.1f);
        w.spawnParticle(Particle.ELECTRIC_SPARK,anchor,broken?26:7,.36,.36,.36,.04);
        if(!broken)golem.playHurtAnimation(0);
    }
    void remove(){
        for(var part:parts)part.remove();
        parts.clear();
    }
}
