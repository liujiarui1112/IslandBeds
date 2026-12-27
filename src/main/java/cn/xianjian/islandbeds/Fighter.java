package cn.xianjian.islandbeds;

import org.bukkit.*;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import java.util.*;

final class Fighter {
    final UUID id;
    final String name;
    final Inventory personal= Bukkit.createInventory(null,27,Ui.c("§5私人潜影盒 §8· 仅本人可见"));
    Squad team;
    int kills,finals,beds,deaths,partialBedPoints;
    final Honours honours=new Honours();
    final KillLoot loot=new KillLoot();
    boolean lastHitAtAttackersBase;
    void earnEnergy(){team.energy++;honours.energy++;}
    int totalKills(){return kills+finals;}
    Honours.Entry result(){return new Honours.Entry(team.side,name,totalKills(),honours);}
    int waitingSlot,spawnSlot;
    int armor,pick,axe;
    boolean shears;
    boolean out,left,offline,scored,prepared;
    final UUID ticket=UUID.randomUUID();
    org.bukkit.scoreboard.Scoreboard priorBoard;
    Ui.Panel queueBoard;
    void beginWait(Player p){
        priorBoard=p.getScoreboard();queueBoard=Ui.Panel.waiting(name);
    }
    org.bukkit.scoreboard.Scoreboard hostBoard(Player p){
        return queueBoard!=null&&p.getScoreboard()==queueBoard.board&&priorBoard!=null?priorBoard:p.getScoreboard();
    }
    void endWait(Player p){
        if(p!=null&&queueBoard!=null&&p.getScoreboard()==queueBoard.board&&priorBoard!=null)p.setScoreboard(priorBoard);
        releaseQueue();
    }
    void releaseQueue(){priorBoard=null;queueBoard=null;}
    int reborn=-1,lease=-1,shieldUntil,milkUntil,ballUntil,eggUntil,guardUntil;
    boolean quickBridge;
    int lastToggle=-20;
    int lastHit=-1000;
    int recallUntil,recallDue,combatUntil,collectTicks;
    int ropeUntil,courierUntil;
    Location recallStart;
    // Only the consumable needs to remain in the original hotbar slot.
    int scrollSlot=-1;
    Field.Point collectingAt;
    boolean parcel,waitingForStar;
    boolean singleRevival,pendingRevival;
    boolean readingScroll(){return scrollSlot>=0;}
    void stopRecall(){recallStart=null;recallDue=0;scrollSlot=-1;}
    void disablePad(){waitingForStar=false;if(!readingScroll())stopRecall();}
    void stopCollecting(){collectTicks=0;collectingAt=null;}
    void clearRepair(){stopCollecting();parcel=false;}
    void resetActions(){stopRecall();waitingForStar=false;clearRepair();}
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
        resetActions();lastHitAtAttackersBase=false;
        pendingRevival=false;reborn=-1;lease=-1;offline=false;attacker=null;lastHit=-1000;shieldUntil=t+60;
        milkUntil=0;ballUntil=0;eggUntil=0;hidden=false;track=null;
    }
    void downgrade(){pick=Math.max(pick>0?1:0,pick-1);axe=Math.max(axe>0?1:0,axe-1);}
    String display(){return (team==null?"§f":team.side.tint)+name+"§r";}
}
