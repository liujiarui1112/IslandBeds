package cn.xianjian.islandbeds;

import org.bukkit.*;
import org.bukkit.entity.*;
import org.bukkit.inventory.*;
import org.bukkit.util.Vector;
import java.util.*;

/** Each node owns just one display item per currency. Inventory transfers are server-side. */
final class Resources {
    private final Match game;
    private final List<Node> nodes=new ArrayList<>();
    private final PublicGroup diamonds,emeralds;
    // A single pickup pass runs on the server thread. Positions are stable during
    // this pass, but earlier currencies can fill the last free inventory slot.
    private record Picker(Player player,Squad team,double x,double y,double z){}
    private final List<Picker> pickers=new ArrayList<>(Rules.CAP);
    private final List<Picker> sharing=new ArrayList<>(4);
    private boolean sampled;
    Resources(Match game) {
        this.game=game;
        var cfg=game.rules;
        for(Squad team:game.teams.values()) {
            Location forge=team.base.forge().at(game.world);
            nodes.add(new Node(forge.clone().add(-.19,.16,-.1),team,Material.IRON_INGOT,cfg.ironCap));
            nodes.add(new Node(forge.clone().add(.19,.16,.1),team,Material.GOLD_INGOT,cfg.goldCap));
            nodes.add(new Node(forge.clone().add(0,.16,-.22),team,Material.EMERALD,cfg.forgeCap));
            nodes.add(new Node(forge.clone().add(0,.16,.22),team,Material.DIAMOND,cfg.forgeDiamondCap));
        }
        diamonds=new PublicGroup(game.map.diamonds(),Material.DIAMOND,cfg.diamondCap,PublicMineCycle.DIAMONDS,0,cfg.diamond,cfg.speeds[0]);
        emeralds=new PublicGroup(game.map.emeralds(),Material.EMERALD,cfg.emeraldCap,PublicMineCycle.EMERALDS,1,cfg.emerald,cfg.emeraldSpeed);
    }
    private final class PublicGroup implements java.util.function.IntUnaryOperator {
        final int first,offset;
        final int[] periods;
        final long speed;
        final PublicMineCycle cycle;
        int tier;
        PublicGroup(List<Field.Point> sites,Material item,int cap,int quota,int offset,int[] periods,long speed){
            this.first=nodes.size();this.offset=offset;this.periods=periods;this.speed=speed;
            cycle=new PublicMineCycle(sites.size(),quota,java.util.random.RandomGenerator.getDefault());
            for(var p:sites){
                var node=new Node(p.at(game.world).add(0,1.13,0),null,item,cap);
                node.group=this;node.index=nodes.size()-first;
                nodes.add(node);
            }
        }
        @Override public int applyAsInt(int i){
            var node=nodes.get(first+i);
            return node.cap-node.amount;
        }
        void tick(){
            int[] events=game.rules.events;
            tier=game.age>=events[offset+2]?2:game.age>=events[offset]?1:0;
            cycle.tick(periods[tier],speed,this);
        }
    }
    void tick(){
        diamonds.tick();emeralds.tick();
        try{
            for(var node:nodes)node.tick();
        }finally{
            sampled=false;
            pickers.clear();
            sharing.clear();
        }
    }
    private void samplePickers(){
        if(sampled)return;
        for(Fighter f:game.roster.values()){
            if(!f.alive())continue;
            Player p=f.online();
            if(p==null||p.getWorld()!=game.world)continue;
            pickers.add(new Picker(p,f.team,p.getX(),p.getY(),p.getZ()));
        }
        sampled=true;
    }
    void clear(){for(var node:nodes)node.clear();nodes.clear();}
    private final class Node {
        final Location at;
        final Squad base;
        final Material currency;
        final Rules.Clock clock=new Rules.Clock();
        final BaseSettings.Share share=new BaseSettings.Share();
        final int cap;
        PublicGroup group;
        int index;
        int amount;
        Item visual;
        TextDisplay label;
        ItemDisplay beacon;
        String previous="";
        Node(Location at,Squad base,Material currency,int cap){
            this.at=at;this.base=base;this.currency=currency;this.cap=cap;
            if(base==null) {
                label=Ui.label(at.clone().add(0,2.53,0),"");
                label.setBackgroundColor(Color.fromARGB(146,14,18,30));
                Material icon=currency==Material.DIAMOND?Material.DIAMOND_BLOCK:Material.EMERALD_BLOCK;
                beacon=game.world.spawn(at.clone().add(0,2.04,0),ItemDisplay.class,e->{
                    Ui.tag(e,"node");e.setItemStack(new ItemStack(icon));
                    e.setBrightness(new Display.Brightness(15,15));
                    e.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.NONE);
                    e.setGravity(false);e.setInvulnerable(true);
                    var tr=e.getTransformation();tr.getScale().set(.54f);e.setTransformation(tr);
                    e.setInterpolationDuration(10);e.setViewRange(1.1f);
                });
            }
        }
        void tick(){
            int count;
            var rules=game.rules;
            if(base!=null) {
                int period;
                long speed=rules.emeraldSpeed;
                if(currency==Material.DIAMOND) {
                    if(base.forge<2)return;
                    period=rules.forgeDiamond[base.forge-2];
                    speed=Rules.UNIT;
                } else if(currency==Material.EMERALD) {
                    if(base.forge<3)return;
                    period=rules.forgeEmerald[base.forge-3];
                } else {
                    period=currency==Material.IRON_INGOT?rules.iron:rules.gold;
                    speed=rules.speeds[base.forge];
                }
                count=clock.tick(period,speed);
            } else {
                count=group.cycle.due(index);
            }
            int before=amount;
            amount=Math.min(cap,amount+count);
            if(amount>0 && ((game.age&1)==0 || count>0))take();
            if(base!=null && !base.eliminated && amount>0 && base.assistantStart>=0 &&
                    game.age>base.assistantStart && (game.age-base.assistantStart)%rules.base.storeEvery==0){
                // Claim only uncollected items. Rounding is tracked separately for each material.
                int move=share.transfer(amount,rules.base.percent);
                if(move>0){
                    base.vault.deposit(new ItemStack(currency,move));
                    amount-=move;
                }
            }
            if(before!=amount || (amount!=0 && (visual==null||!visual.isValid())))refresh();
            if(beacon!=null && game.age%10==0) {
                float angle=(float)((game.age%160)*Math.PI/80);
                var tr=beacon.getTransformation();
                tr.getTranslation().set(0,.068f*(float)Math.sin(2*angle),0);
                tr.getLeftRotation().rotationY(angle);
                beacon.setInterpolationDelay(0);
                beacon.setTransformation(tr);
            }
            if(base==null && (game.age==1 || game.age%5==0 || before!=amount)) {
                String name=currency==Material.DIAMOND?"§b§l钻石":"§a§l绿宝石";
                int secs=group.cycle.seconds();
                String status=amount>=cap?"§e已满 "+amount+"/"+cap:"§f"+secs+" 秒 §8· §7"+amount+"/"+cap;
                String text=name+" "+Rules.ROMAN[group.tier]+group.cycle.label()+"\n"+status;
                if(!previous.equals(text)){label.text(Ui.c(text));previous=text;}
            }
        }
        void take() {
            samplePickers();
            Picker near=null;
            double best=Double.MAX_VALUE;
            int room=0;
            boolean shared=base!=null&&game.rules.split&&(currency==Material.IRON_INGOT||currency==Material.GOLD_INGOT);
            double cx=base==null?at.getX():base.base.forge().x()+.5;
            double cz=base==null?at.getZ():base.base.forge().z()+.5;
            if(shared)sharing.clear();
            for(int i=0;i<pickers.size();i++){
                Picker candidate=pickers.get(i);
                double dy=at.getY()-candidate.y;
                if(dy>1.85||dy< -1.18)continue;
                double dx=cx-candidate.x,dz=cz-candidate.z;
                double r=dx*dx+dz*dz;
                // A teammate in the 2-block ring receives a share, but never starts the pickup.
                if(shared&&r<=4)sharing.add(candidate);
                if(r<=(base==null?1.45:1.0)&&r<best){
                    int free=Gear.room(candidate.player,currency);
                    if(free>0){near=candidate;best=r;room=free;}
                }
            }
            if(near==null)return;
            int received=add(near.player,Math.min(amount,room));
            if(received==0)return;
            amount-=received;
            if(shared)for(Picker mate:sharing){
                if(mate!=near&&mate.team==near.team)
                    add(mate.player,Math.min(received,Gear.room(mate.player,currency)));
            }
        }
        private int add(Player player,int accepted) {
            if(accepted<=0)return 0;
            var extra=player.getInventory().addItem(new ItemStack(currency,accepted));
            for(var left:extra.values())accepted-=left.getAmount();
            if(accepted>0)player.playSound(player.getLocation(),Sound.ENTITY_ITEM_PICKUP,.2f,1.6f);
            return accepted;
        }
        private void refresh() {
            if(amount<=0){if(visual!=null)visual.remove();visual=null;return;}
            var item=new ItemStack(currency,amount);
            if(visual!=null&&visual.isValid()){visual.setItemStack(item);return;}
            visual=game.world.dropItem(at,item,e->{
                Ui.tag(e,"generator");e.setVelocity(new Vector());e.setGravity(false);
                e.setCanMobPickup(false);e.setCanPlayerPickup(false);e.setPickupDelay(32767);
                e.setUnlimitedLifetime(true);e.setInvulnerable(true);
            });
            visual.setVelocity(new Vector());
        }
        private void clear(){
            if(visual!=null)visual.remove();
            if(label!=null)label.remove();
            if(beacon!=null)beacon.remove();
        }
    }
}
