package cn.xianjian.islandbeds;

import org.bukkit.*;
import java.util.*;

final class Squad {
    enum Facility {
        ASSISTANT("assistant","资源助手",Material.CHEST,10),
        BRIDGE("bridge","工程师助手",Material.RAIL,12),
        RECALL("recall","队友回城台",Material.NETHER_STAR,12);
        final String key,title;
        final Material icon;
        final int price;
        Facility(String key,String title,Material icon,int price){
            this.key=key;this.title=title;this.icon=icon;this.price=price;
        }
    }
    enum Trap {
        DARK("失明陷阱",Material.TRIPWIRE_HOOK,"入侵者失明、缓慢 8 秒"),
        FATIGUE("挖掘疲劳",Material.IRON_PICKAXE,"入侵者挖掘疲劳 10 秒"),
        ALARM("警报陷阱",Material.REDSTONE_TORCH,"解除隐身并标亮入侵者 10 秒"),
        AID("反击陷阱",Material.FEATHER,"基地守军获得速度和跳跃提升 15 秒");
        final String title,detail;final Material icon;
        Trap(String title,Material icon,String detail){this.title=title;this.icon=icon;this.detail=detail;}
    }
    final Field.Base base;
    final Side side;
    final TeamVault vault;
    final BedState bed;
    org.bukkit.block.data.BlockData footData,headData;
    int energy;
    boolean waitingForRevival,teamRevived;
    final EnumSet<Facility> facilities=EnumSet.noneOf(Facility.class);
    int assistantStart=-1,nextRemoval,nextRepair,repairedBlocks,removedBlocks;
    int starters;
    boolean eliminated;
    int sharp,protection,haste,forge,heal,alarmUntil;
    final Deque<Trap> traps=new ArrayDeque<>();
    Squad(Field.Base base,BaseSettings cfg){
        this.base=base;side=base.color();
        bed=new BedState(cfg.hearts,cfg.shield);
        vault=new TeamVault(side);
    }
}
