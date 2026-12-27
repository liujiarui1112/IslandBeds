package cn.xianjian.islandbeds;

import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.entity.*;
import org.bukkit.inventory.*;
import java.util.*;
import static cn.xianjian.islandbeds.Squad.Facility.*;

/** Match-local base service. No task survives the lifetime of an arena. */
final class Bases {
    private final Match game;
    private final BaseSettings cfg;
    private final Map<Squad,List<Entity>> pads=new HashMap<>();
    private final Map<Squad,TextDisplay> stores=new HashMap<>();
    private final Map<Squad,String> stockLabel=new HashMap<>();

    Bases(Match g){game=g;cfg=g.rules.base;}
    String instructions(){
        return "§b维修套件 §8· §f在任意钻石矿点周围的 5×5 区域内连续潜行 "+cfg.repair/20+" 秒，带回己方出生点补 1 心。破床后也能重建，只救床。每队一次，全场拆床前有效。";
    }
    String repairStatus(Fighter f){
        var bed=f.team.bed;
        if(!game.bedsOpen()||f.team.eliminated)return "§7维修已关闭";
        if(bed.repaired())return "§7本队本局维修机会已使用";
        if(!bed.canRepair())return "§a床满血，本队还可维修一次";
        if(f.parcel)return "§e携带维修套件，回己方出生点交付";
        if(f.team.teamRevived&&bed.standing())return "§a灵能复活的一心床可补到 2 心";
        return bed.standing()?"§a可修复 1 心，每队一次":"§a可重建一心床，不复活队员";
    }
    String panel(Fighter f){
        if(!game.canPlay(f))return null;
        if(game.bedsOpen()&&f.team.bed.canRepair()){
            if(f.parcel)return "§e套件 → 出生点";
            return "§b钻石岛潜行 "+cfg.repair/20+"s";
        }
        if(f.team.facilities.contains(RECALL)&&f.team.bed.standing())
            return f.waitingForStar?"§e请腾 1 格领星":f.recallUntil>game.age?"§7回城星 "+Rules.time(f.recallUntil-game.age):"§b右键回城星";
        return "§7基地 §f/bw base";
    }
    static int stock(Squad t,Material currency){
        return t.vault.stock(currency);
    }
    void info(Player p,Fighter f){
        var t=f.team;
        Ui.say(p,t.side.name+" §f基地经营    "+(t.bed.standing()?t.bed.display(game.age):"§c床已消失"));
        Ui.say(p,repairStatus(f));
        Ui.say(p,"§6基地任务  "+game.tasks.summary(t)+" §7· 自家团队村民领取，/bw task 继续");
        if(game.bedsOpen()&&t.bed.canRepair()&&!f.parcel)Ui.say(p,instructions());
        for(var type:Squad.Facility.values()){
            int cost=game.plugin.shop.catalog.facilities.get(type);
            String line="§b"+type.title+" §8· ";
            if(!t.facilities.contains(type))line+="§7在团队升级处花 §b"+cost+" 颗钻石 §7解锁";
            else line+=switch(type){
                case ASSISTANT->"§f队伍箱 "+stock(t,Material.IRON_INGOT)+" 铁   §6"+stock(t,Material.GOLD_INGOT)+" 金  §b"+stock(t,Material.DIAMOND)+" 钻  §a"+stock(t,Material.EMERALD)+" 绿宝石 §7· "+t.vault.pages.size()+" 页";
                case BRIDGE->"§f每 "+cfg.removeEvery/20+" 秒清 1 格，每 "+cfg.repairEvery/20+" 秒补 1 格   §a已清 "+t.removedBlocks+" 格   已修 "+t.repairedBlocks+" 格   §e待修 "+game.powers.pending(t)+" 格";
                case RECALL->!t.bed.standing()?"§c已停用":f.recallUntil>game.age?"§7冷却 "+Rules.time(f.recallUntil-game.age):
                    f.waitingForStar?"§e请腾空一个背包格领取回城星":"§a手持回城星，右键后原地站定";
            };
            Ui.say(p,line);
        }
    }
    void install(Squad t,Squad.Facility type){
        t.facilities.add(type);
        switch(type){
            case ASSISTANT->{
                t.assistantStart=game.age;
                var text=Ui.label(t.base.chest().at(game.world).add(0,1.16,0),"");
                text.setVisibleByDefault(false);
                game.forPlayers(p->{if(game.member(p).team==t)p.showEntity(game.plugin,text);});
                text.setViewRange(.26f);
                stores.put(t,text);
                showStock(t);
                game.teamMessage(t,"§f每 "+cfg.storeEvery/20+" 秒将基地资源点 "+cfg.percent+"% 的铁、金、钻石和绿宝石收进队伍箱，满页自动扩容。");
            }
            case BRIDGE->{
                t.nextRemoval=game.age+cfg.removeEvery;
                t.nextRepair=game.age+cfg.repairEvery;
                game.teamMessage(t,"§a工程师助手 §f· 拆除和修补均覆盖床头、床尾各自水平半径 "+cfg.engineerRadius+" 格的范围，高度不限。");
                game.teamMessage(t,"§f每 "+cfg.removeEvery/20+" 秒清 1 格放满 "+cfg.enemyAge/20+" 秒的敌方建筑，每 "+cfg.repairEvery/20+" 秒补 1 格被敌人拆掉或炸毁的己方建筑，优先修离床近的。");
            }
            case RECALL->{
                openPad(t);
                game.teamMessage(t,"§b回城已开放 §8· §f手持 §b回城星 §f右键，站定 "+cfg.channel/20+" 秒。个人冷却 "+cfg.cooldown/20+" 秒。");
            }
        }
    }
    void restoreFor(Player p,Fighter f){
        var label=stores.get(f.team);
        if(label!=null)p.showEntity(game.plugin,label);
    }
    void openPad(Squad t){
                if(!t.facilities.contains(RECALL)||pads.containsKey(t)||!t.bed.standing())return;
                // Render the pad with displays so original floors, carpets and collisions stay intact.
                var marks=new ArrayList<Entity>();pads.put(t,marks);
                var start=t.base.start(game.world,0);
                for(int i=0;i<4;i++){
                    float sx=i<2?1.5f:.09f,sz=i<2?.09f:1.32f;
                    double x=i<2?-.75:i==2?-.75:.66;
                    double z=i<2?(i==0?-.75:.66):-.66;
                    var at=start.clone().add(x,.006,z);
                    at.setYaw(0);at.setPitch(0);
                    marks.add(game.world.spawn(at,BlockDisplay.class,d->{
                        Ui.tag(d,"recall");d.setBrightness(new Display.Brightness(15,15));
                        d.setBlock(Material.SEA_LANTERN.createBlockData());d.setViewRange(.4f);
                        d.setInvulnerable(true);d.setGravity(false);
                        var tr=d.getTransformation();tr.getScale().set(sx,.025f,sz);d.setTransformation(tr);
                    }));
                }
                game.forPlayers(p->{
                    var f=game.member(p);
                    if(f.team==t&&game.canPlay(f))issueStar(p,f);
                });
    }
    void tick(){
        if(game.age%20!=0)return;
        for(var t:game.teams.values())t.vault.expandIfFull();
        for(var t:stores.keySet())showStock(t);
        if(game.age%40==0)for(var t:pads.keySet()){
            Location at=t.base.start(game.world,0).add(0,.08,0);
            game.world.spawnParticle(Particle.END_ROD,at,4,.46,.03,.46,.009);
        }
    }
    private void showStock(Squad t){
        String line="§e资源助手 §7· "+t.vault.pages.size()+" 页";
        line+="\n§f"+stock(t,Material.IRON_INGOT)+" 铁  §6"+stock(t,Material.GOLD_INGOT)+" 金";
        line+="\n§b"+stock(t,Material.DIAMOND)+" 钻  §a"+stock(t,Material.EMERALD)+" 绿宝石";
        if(!line.equals(stockLabel.put(t,line)))stores.get(t).text(Ui.c(line));
    }
    void clearRepairs(Squad t){
        for(var f:game.roster.values())if(f.team==t)f.clearRepair();
    }
    void bedGone(Squad t){
        List<Entity> pad=pads.remove(t);if(pad!=null)pad.forEach(Entity::remove);
        for(var f:game.roster.values())if(f.team==t){
            f.disablePad();
            if(!game.bedsOpen()||!t.bed.canRepair())f.clearRepair();
            var p=f.online();
            if(p!=null&&game.plugin.match(p)==game){
                for(int n=0;n<36;n++)if(star(p.getInventory().getItem(n)))p.getInventory().setItem(n,null);
                if(star(p.getItemOnCursor()))p.setItemOnCursor(null);
            }
        }
    }
    private static boolean star(ItemStack item){
        return "home-star".equals(Ui.kind(item))&&item.getType()==Material.NETHER_STAR;
    }
    private static boolean scroll(ItemStack item){
        return "recall-scroll".equals(Ui.kind(item))&&item.getType()==Material.PAPER;
    }
    void issueStar(Player p,Fighter f){
        if(!game.canPlay(f)||!f.team.bed.standing()||!f.team.facilities.contains(RECALL))return;
        if(Gear.taggedSlot(p,"home-star")>=0||star(p.getItemOnCursor())){
            f.waitingForStar=false;return;
        }
        var inv=p.getInventory();
        int slot=Ui.empty(inv.getItem(8))?8:inv.firstEmpty();
        int removed=0;
        if(slot<0||slot>=36){
            slot=-1;
            for(int i=0;i<36;i++){
                var stack=inv.getItem(i);
                if(Ui.empty(stack)||!Gear.wool(stack.getType()))continue;
                if(slot<0||stack.getAmount()<removed){slot=i;removed=stack.getAmount();}
            }
        }
        if(slot<0){
            if(!f.waitingForStar)Ui.say(p,"§e背包已满且没有羊毛。腾出一格，会自动发放回城星。");
            f.waitingForStar=true;return;
        }
        var item=Ui.icon(Material.NETHER_STAR,"§b§l回城星",
            "§f右键后站定 "+cfg.channel/20+" 秒，返回己方出生点",
            "§7移动、受伤或攻击会中断",
            "§7需脱战 "+cfg.combat/20+" 秒，冷却 "+cfg.cooldown/20+" 秒",
            "§7本局绑定，可重复使用，失去床后消失");
        item.editMeta(m->m.setEnchantmentGlintOverride(true));
        inv.setItem(slot,Ui.tag(item,"home-star"));
        f.waitingForStar=false;
        if(removed>0)Ui.say(p,"§e背包已满，已将最少的一格羊毛（"+removed+" 块）换成回城星。");
        Ui.say(p,"§b已领取回城星 §8· §f"+(slot<9?"快捷栏第 "+(slot+1)+" 格":"请在背包中查看")+"，手持右键使用。");
    }
    private static boolean grounded(Location at){
        Block feet=at.clone().subtract(0,.13,0).getBlock();
        return !feet.isEmpty()&&!feet.isLiquid()&&!feet.isPassable() && at.getBlockY()>=feet.getY();
    }
    void request(Player p,Fighter f){
        if(!game.canPlay(f)||f.recallStart!=null)return;
        var inv=p.getInventory();
        var held=inv.getItemInMainHand();
        boolean useScroll=scroll(held);
        if(!useScroll){
            if(!star(held))return;
            if(!f.team.facilities.contains(RECALL)){Ui.fail(p,"请先在团队升级购买队友回城台");return;}
            if(!f.team.bed.standing()){Ui.fail(p,"床已消失，回城台停用");return;}
            if(f.recallUntil>game.age){Ui.fail(p,"回城星冷却 "+Rules.time(f.recallUntil-game.age));return;}
        }
        if(f.combatUntil>game.age){Ui.fail(p,"战斗中，请等 "+Rules.time(f.combatUntil-game.age));return;}
        Location at=p.getLocation();
        if(!useScroll&&f.team.base.spawn().distance2(at)<9){Ui.fail(p,"已经在出生点附近");return;}
        if(!grounded(at)){Ui.fail(p,"请站在稳固的地面上回城");return;}
        int ticks=useScroll?cfg.scrollChannel:cfg.channel;
        f.scrollSlot=useScroll?inv.getHeldItemSlot():-1;
        f.recallStart=at;f.recallDue=game.age+ticks;
        Ui.sound(p,Sound.BLOCK_BEACON_ACTIVATE,1.6f);
        Ui.bar(p,(useScroll?"§b回城卷轴":"§b回城星")+" §f"+ticks/20+" 秒   §7请原地站好");
    }
    void cancel(Fighter f,String why){
        if(f==null||f.recallStart==null)return;
        f.stopRecall();
        if(f.online()!=null)Ui.bar(f.online(),"§c回城中断 §8· §f"+why);
    }
    void inCombat(Fighter f){
        if(f==null)return;
        cancel(f,"进入战斗");
        f.combatUntil=game.age+cfg.combat;
    }
    private void recall(Player p,Fighter f,Location at){
        boolean useScroll=f.readingScroll();
        if(useScroll&&(p.getInventory().getHeldItemSlot()!=f.scrollSlot||!scroll(p.getInventory().getItemInMainHand()))){
            cancel(f,"请持续手持回城卷轴");return;
        }
        if(!useScroll&&!f.team.bed.standing()){cancel(f,"床已消失，回城台停用");return;}
        if(at.getWorld()!=game.world||!grounded(at)||f.recallStart.distanceSquared(at)>.0025){
            cancel(f,"请站在原地");return;
        }
        int left=f.recallDue-game.age;
        if(left>0){
            if(left%5==0){
                Ui.bar(p,(useScroll?"§b回城卷轴":"§b回城星")+" §f"+Shop.compact(left/20.0)+" 秒   §7移动或战斗会打断");
                game.world.spawnParticle(Particle.PORTAL,at.clone().add(0,.5,0),7,.25,.32,.25,.15);
            }
            return;
        }
        int paymentSlot=f.scrollSlot;
        f.stopRecall();
        p.closeInventory();
        var inv=p.getInventory();
        if(useScroll&&(inv.getHeldItemSlot()!=paymentSlot||!scroll(inv.getItem(paymentSlot)))){
            Ui.fail(p,"回城中断，请持续手持回城卷轴");return;
        }
        var end=f.team.base.start(game.world,f.spawnSlot);
        if(!game.insideRing(end)||!game.plugin.sessions.warp(p,end)){
            Ui.fail(p,useScroll?"无法回到出生点，未消耗卷轴":"无法回到出生点，未进入冷却");return;
        }
        if(useScroll){
            // Other plugins may switch the selected slot inside the teleport event.
            if(!scroll(inv.getItem(paymentSlot)))paymentSlot=Gear.taggedSlot(p,"recall-scroll");
            if(paymentSlot>=0){
                var stack=inv.getItem(paymentSlot);
                if(scroll(stack))inv.setItem(paymentSlot,stack.getAmount()==1?null:stack.asQuantity(stack.getAmount()-1));
            }
            Ui.bar(p,"§a已回城 §8· §f消耗 1 张回城卷轴");
        }else{
            f.recallUntil=game.age+cfg.cooldown;
            Ui.bar(p,"§a已回城 §8· §f回城星冷却 "+cfg.cooldown/20+" 秒");
        }
        Ui.sound(p,Sound.ENTITY_ENDERMAN_TELEPORT,1.25f);
    }
    static boolean inKitArea(Field.Point node,Location feet){
        // Count complete block columns, including the outer edges of all four corners.
        if(Math.abs(feet.getBlockX()-node.x())>2 || Math.abs(feet.getBlockZ()-node.z())>2)return false;
        // Several maps recess the diamond block. The rim rises by up to two blocks.
        double dy=feet.getY()-(node.y()+1);
        return dy>=-.6 && dy<=2.125;
    }
    private Field.Point atDiamond(Location at){
        for(var d:game.map.diamonds())if(inKitArea(d,at))return d;
        return null;
    }
    void step(Player p,Fighter f,Location at){
        if(f.waitingForStar&&game.age%5==0)issueStar(p,f);
        if(f.recallStart!=null){
            recall(p,f,at);
            if(f.recallStart!=null){f.stopCollecting();return;}
            at=p.getLocation();
        }
        Squad t=f.team;
        if(!game.bedsOpen()||t.eliminated||!t.bed.canRepair())return;
        if(f.parcel){
            if(t.base.spawn().distance2(at)<=9){
                boolean rebuilding=!t.bed.standing();
                if(rebuilding){
                    if(!game.restoreBed(t,Match.Restoration.KIT)){
                        if(game.age%40==0)Ui.bar(p,"§e床位被占用，已保留套件。请清空原床两格。");
                        return;
                    }
                    openPad(t);
                }else if(!t.bed.repair()){
                    return;
                }
                f.honours.repaired=true;
                clearRepairs(t);
                game.say(t.side.name+(rebuilding?" §f用维修套件重建了一心床   ":" §f完成维修，床恢复 1 心   ")+t.bed.display(game.age));
                game.teamMessage(t,"§a"+p.getName()+" 已送回维修套件。§7本队本局维修机会已用完。");
                if(rebuilding)game.teamMessage(t,"§b恢复正常重生。§f已阵亡的队员仍需用灵能复活，灵能和复活次数不变。");
                game.forPlayers(to->{
                    if(game.member(to).team==t){
                        Ui.sound(to,Sound.BLOCK_ANVIL_USE,1.4f);
                        game.plugin.shop.refreshTeam(game,to);
                        if(rebuilding)game.spirits.refresh(to);
                    }
                    game.panel(to);
                });
            }else if(game.age%40==0)Ui.bar(p,"§e携带维修套件 §8· §f回己方出生点交付");
            return;
        }
        var node=atDiamond(at);
        if(node==null||!p.isSneaking()||!grounded(at)){
            if(f.collectTicks>0)Ui.bar(p,"§e维修采集中断 §8· §f可重新潜行领取");
            else if(node!=null&&game.age%40==0)Ui.bar(p,"§b钻石矿点 5×5 §8· §f连续潜行 "+cfg.repair/20+" 秒领取维修套件");
            f.stopCollecting();return;
        }
        if(f.collectingAt!=node){f.collectingAt=node;f.collectTicks=0;}
        if(++f.collectTicks>=cfg.repair){
            f.parcel=true;f.collectTicks=0;f.collectingAt=null;
            Ui.ok(p,"已取得维修套件，回到己方出生点交付");
            Ui.say(p,"§e已取得维修套件。§f步行、使用 §b回城卷轴"+(t.bed.standing()&&t.facilities.contains(RECALL)?" §f或 §b回城星":"")+" §f回到己方出生点，交付后"+(t.bed.standing()?"修复 1 心。":"重建一心床。"));
            game.plugin.shop.refreshTeam(game,p);
            game.panel(p);
        }else if(f.collectTicks==1||f.collectTicks%5==0){
            int ticks=cfg.repair-f.collectTicks;
            Ui.bar(p,"§b采集维修套件 §8· §f保持潜行 "+Shop.compact(ticks/20.0)+" 秒");
        }
    }
    void clear(){
        for(var pad:pads.values())pad.forEach(Entity::remove);
        pads.clear();
        stores.values().forEach(Entity::remove);stores.clear();stockLabel.clear();
    }
}
