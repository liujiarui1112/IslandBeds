package cn.xianjian.islandbeds;

import java.util.*;
import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.Player;

/** This wool exists in the world, but is not a constructed block. Only this
 * match owns its lifetime. The wearer sees the original cell for movement. */
final class WoolMasks {
    static final int LIFE=200;
    private final Match game;
    private final Footing floor;
    private record Mask(Fighter wearer,Player player,Location origin,Block cell,
                        BlockData before,Material wool,int end){}
    private final Map<Block,Mask> cells=new HashMap<>();
    private final Map<Fighter,Mask> masks=new HashMap<>();
    WoolMasks(Match game,Footing floor){this.game=game;this.floor=floor;}
    boolean at(Block cell){return cells.containsKey(cell);}
    boolean active(Fighter f){return masks.containsKey(f);}
    static boolean moving(Input in){
        return in.isForward()||in.isBackward()||in.isLeft()||in.isRight()||in.isJump();
    }
    void move(Fighter f,org.bukkit.event.player.PlayerMoveEvent e){
        Mask mask=masks.get(f);if(mask==null)return;
        // The vanilla client can try to push itself out of a full cube before
        // its private air update arrives. Never mistake that nudge for a walk.
        if(!moving(e.getPlayer().getCurrentInput())&&mask.end-game.age>=LIFE-6
                &&Math.abs(e.getTo().getY()-mask.origin.getY())<.001
                &&e.getTo().distanceSquared(mask.origin)<.16){
            e.setCancelled(true);
            mask.player.sendBlockChange(mask.cell.getLocation(),mask.before);
            return;
        }
        end(f,"移动解除了伪装");
    }
    void finishTick(){
        // Chunk block updates are flushed after the normal task tick.
        if(!masks.isEmpty())for(var m:masks.values())if(m.end-game.age>=LIFE-3)
            m.player.sendBlockChange(m.cell.getLocation(),m.before);
    }
    boolean begin(Player p,Fighter f){
        if(active(f)){Ui.fail(p,"你已伪装成羊毛");return false;}
        Location origin=p.getLocation();
        Block cell=origin.getBlock();
        if(p.isInsideVehicle()||p.isGliding()||p.isSwimming()||p.isRiptiding()||floor.stand(origin)==null||
                !cell.isEmpty()&&!cell.getType().name().endsWith("_CARPET")||
                game.powers.placed.contains(cell)||!game.powers.buildable(cell)){
            Ui.fail(p,"请在保护区外的空地站稳后再伪装");return false;
        }
        for(Player other:game.world.getNearbyPlayers(origin,2.5)){
            if(p!=other&&game.canPlay(game.member(other))&&other.getBoundingBox().overlaps(
                org.bukkit.util.BoundingBox.of(cell))){Ui.fail(p,"这里站着其他玩家");return false;}
        }
        Material wool=f.team.side.block("WOOL");
        var m=new Mask(f,p,origin,cell,cell.getBlockData(),wool,game.age+LIFE);
        masks.put(f,m);cells.put(cell,m);
        cell.setType(wool,false);
        game.forPlayers(viewer->{if(viewer!=p)viewer.hidePlayer(game.plugin,p);});
        p.sendBlockChange(cell.getLocation(),m.before);
        Ui.ok(p,"已变成本队羊毛 · 10 秒 · 移动、攻击或受伤会现身");
        return true;
    }
    void hideFor(Player viewer){
        for(Mask m:masks.values())if(m.player!=viewer)viewer.hidePlayer(game.plugin,m.player);
    }
    void leave(Fighter f,Player p){
        end(f,null);
        for(Mask m:masks.values())if(m.player!=p)p.showPlayer(game.plugin,m.player);
    }
    boolean dig(Fighter miner,Block cell){
        Mask mask=cells.get(cell);if(mask==null)return false;
        if(miner.team!=mask.wearer.team)end(mask.wearer,"敌人开始挖掘，伪装解除");
        return true;
    }
    void end(Fighter f,String reason){
        Mask mask=masks.remove(f);if(mask==null)return;
        cells.remove(mask.cell);
        if(mask.cell.getType()==mask.wool)mask.cell.setBlockData(mask.before,false);
        Player p=mask.player;
        game.forPlayers(viewer->{if(viewer!=p)viewer.showPlayer(game.plugin,p);});
        if(p.isOnline()&&p.getWorld()==game.world){
            p.sendBlockChange(mask.cell.getLocation(),mask.cell.getBlockData());
            if(reason!=null)Ui.bar(p,"§e"+reason);
        }
    }
    void tick(){
        if(masks.isEmpty())return;
        for(Mask mask:List.copyOf(masks.values())){
            var p=mask.player;var f=mask.wearer;
            if(!game.canPlay(f)||!p.isOnline()||p.getWorld()!=game.world||
                    mask.cell.getType()!=mask.wool||game.age>=mask.end){
                end(f,"羊毛伪装结束");continue;
            }
            if(p.isInsideVehicle()||p.getLocation().distanceSquared(mask.origin)>.0001){
                end(f,"移动解除了伪装");continue;
            }
            // Paper batches real block updates after our interaction callback.
            int left=mask.end-game.age;
            if(left%20==0)p.sendBlockChange(mask.cell.getLocation(),mask.before);
            if(left%20==0)Ui.bar(p,"§b羊毛伪装 §f"+left/20+" 秒");
        }
    }
    void clear(){for(Fighter f:List.copyOf(masks.keySet()))end(f,null);}
}
