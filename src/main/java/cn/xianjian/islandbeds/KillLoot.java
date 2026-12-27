package cn.xianjian.islandbeds;

import java.util.EnumMap;
import java.util.function.Consumer;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

/** Per-fighter combat rewards. A delayed kill may arrive while the attacker is respawning. */
final class KillLoot {
    record Split(int killer,int vault) {}

    static Split split(int total) {
        if(total<0)throw new IllegalArgumentException("Negative resource count");
        if(total==0)return new Split(0,0);
        // Round 2/5 and 1/5 of the same total to nearest integers. The remainder is lost.
        int reward=(int)((2L*total+2)/5);
        if(reward==0)return new Split(1,0);
        return new Split(reward,(int)((total+2L)/5));
    }

    private final EnumMap<Material,Integer> pending=new EnumMap<>(Material.class);

    /** Call before closing the victim's inventory. A full pack would spill the cursor stack. */
    void collect(Player victim,TeamVault victimVault) {
        ItemStack cursor=victim.getItemOnCursor();
        ItemStack offhand=victim.getInventory().getItemInOffHand();
        for(Material type:Gear.MONEY) {
            int total=Gear.count(victim,type);
            if(!Ui.empty(cursor)&&cursor.getType()==type) {
                total+=cursor.getAmount();
                victim.setItemOnCursor(null);
            }
            if(!Ui.empty(offhand)&&offhand.getType()==type)total+=offhand.getAmount();
            if(total==0)continue;
            Split parts=split(total);
            pending.merge(type,parts.killer(),Integer::sum);
            stacks(type,parts.vault(),victimVault::deposit);
        }
    }

    /** Only pay to the combat inventory, never into a puzzle, duel or lobby. */
    void deliver(Player player) {
        if(pending.isEmpty())return;
        pending.forEach((type,count)->{
            player.sendMessage(Ui.c("§a+ "+count+" "+Gear.unit(type)));
            stacks(type,count,stack->Gear.give(player,stack));
        });
        pending.clear();
    }

    private static void stacks(Material type,int total,Consumer<ItemStack> give) {
        while(total>0) {
            int amount=Math.min(total,type.getMaxStackSize());
            give.accept(new ItemStack(type,amount));
            total-=amount;
        }
    }
}
