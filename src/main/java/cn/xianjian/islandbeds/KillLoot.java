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
        // Round 50% and 20% independently from this material's total. Odd halves
        // go to the killer (including a single unit). Only the remainder is lost.
        int reward=(int)((total+1L)/2);
        int saved=(int)((total+2L)/5);
        return new Split(reward,saved);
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
