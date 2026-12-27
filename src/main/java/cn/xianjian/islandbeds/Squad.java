package cn.xianjian.islandbeds;

import org.bukkit.*;
import org.bukkit.inventory.Inventory;
import java.util.*;

final class Squad {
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
    final Inventory chest;
    boolean bed=true,eliminated=false;
    int sharp,protection,haste,forge,heal,alarmUntil;
    final Deque<Trap> traps=new ArrayDeque<>();
    Squad(Field.Base base){
        this.base=base;side=base.color();
        chest=Bukkit.createInventory(null,27,Ui.c(side.name+" §8· 队伍箱"));
    }
}
