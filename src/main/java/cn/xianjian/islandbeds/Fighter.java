package cn.xianjian.islandbeds;

import org.bukkit.*;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import java.util.*;

final class Fighter {
    final UUID id;
    final String name;
    final Inventory ender= Bukkit.createInventory(null,27,Ui.c("§5个人末影箱 §8· 本局保留"));
    Squad team;
    int kills,finals,beds,deaths;
    int waitingSlot,spawnSlot;
    int armor,pick,axe;
    boolean shears;
    boolean out,left,offline,scored;
    int reborn=-1,lease=-1,shieldUntil,milkUntil,ballUntil,eggUntil,guardUntil;
    boolean quickBridge;
    int lastToggle=-20;
    int lastHit=-1000;
    UUID attacker;
    Side track;
    boolean hidden;
    int lastMenu=-1;
    Fighter(Player p,boolean bridgeDefault){id=p.getUniqueId();name=p.getName();quickBridge=bridgeDefault;}
    String bridgeState(){return "§f快速搭路 "+(quickBridge?"§a已开启":"§c已关闭");}
    void bridgeTip(Player p,Rules rules){
        Ui.bar(p,bridgeState()+"   §7左键切换   "+(quickBridge?"§e1 块羊毛可铺 "+(1+rules.bridgeExtra)+" 格":"§f右键单格放置"));
    }
    Player online(){return offline||left?null:Bukkit.getPlayer(id);}
    boolean alive(){return team!=null&&!offline&&!left&&!out&&reborn<0;}
    boolean remains(){return !out&&!left;}
    boolean protectedNow(int tick){return tick<shieldUntil;}
    void beginLife(int t){
        reborn=-1;lease=-1;offline=false;attacker=null;lastHit=-1000;shieldUntil=t+60;
        milkUntil=0;ballUntil=0;eggUntil=0;hidden=false;track=null;
    }
    void downgrade(){pick=Math.max(pick>0?1:0,pick-1);axe=Math.max(axe>0?1:0,axe-1);}
    String display(){return (team==null?"§f":team.side.tint)+name+"§r";}
}
