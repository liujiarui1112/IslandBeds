package cn.xianjian.islandbeds;

import org.bukkit.*;
import org.bukkit.entity.Player;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.inventory.*;
import org.bukkit.inventory.meta.*;
import org.bukkit.potion.*;
import org.bukkit.util.Vector;
import java.util.*;

final class Gear {
    static final List<Material> MONEY=List.of(Material.IRON_INGOT,Material.GOLD_INGOT,Material.DIAMOND,Material.EMERALD);
    static final String[] PICKS={"","WOODEN","IRON","GOLDEN","DIAMOND"};
    static final String[] AXES={"","WOODEN","STONE","IRON","DIAMOND"};
    static final String[] ARMOR={"LEATHER","CHAINMAIL","IRON","DIAMOND"};
    static final Set<String> LOCKED=Set.of("wood-sword","pick","axe","shears","armor","exit","home-star",TaskKit.BOOK,TaskKit.TOOL);
    static boolean bound(ItemStack s){return LOCKED.contains(Ui.kind(s));}
    static boolean wool(Material m){return m.name().endsWith("_WOOL");}
    static String unit(Material m) {return switch(m){
        case IRON_INGOT -> "§f铁锭";case GOLD_INGOT -> "§6金锭";case DIAMOND -> "§b钻石";
        case EMERALD -> "§a绿宝石";default -> "§7资源";
    };}
    static int count(Player p,Material currency) {
        int n=0;for(ItemStack s:p.getInventory().getStorageContents())if(!Ui.empty(s)&&s.getType()==currency)n+=s.getAmount();
        return n;
    }
    static int room(Player p,Material currency) {
        int n=0;
        for(ItemStack s:p.getInventory().getStorageContents()) {
            if(Ui.empty(s))return n+currency.getMaxStackSize();
            if(s.getType()==currency&&!s.hasItemMeta())n+=Math.max(0,currency.getMaxStackSize()-s.getAmount());
        }
        return n;
    }
    static boolean charge(Player p,Material type,int amount){
        if(amount<0 || count(p,type)<amount)return false;
        var inv=p.getInventory();
        for(int i=0;i<36 && amount>0;i++){
            var s=inv.getItem(i);
            if(Ui.empty(s)||s.getType()!=type)continue;
            int n=Math.min(s.getAmount(),amount);
            if(n==s.getAmount())inv.setItem(i,null);else {s.setAmount(s.getAmount()-n);inv.setItem(i,s);}
            amount-=n;
        }
        return amount==0;
    }
    static void give(Player p,ItemStack stack) {
        p.getInventory().addItem(stack).values().forEach(s->drop(p.getLocation(),s));
    }
    static void drop(Location where,ItemStack s) {
        if(Ui.empty(s))return;
        where.getWorld().dropItem(where.clone().add(0,.2,0),s,e->{
            e.setPersistent(false);e.setPickupDelay(10);e.setVelocity(new Vector(0,.09,0));
        });
    }
    static ItemStack durable(Material m){
        var s=new ItemStack(m);s.editMeta(meta->meta.setUnbreakable(true));return s;
    }
    static boolean blade(Material m){return m==Material.WOODEN_SWORD||m==Material.STONE_SWORD||m==Material.IRON_SWORD||m==Material.DIAMOND_SWORD;}
    static boolean chopping(Material m){return m.name().endsWith("_AXE");}
    static boolean executionAxe(ItemStack item){
        return !Ui.empty(item)&&item.getType()==Material.NETHERITE_AXE&&"execution-axe".equals(Ui.kind(item));
    }
    static void sharpen(ItemStack s,Squad t) {
        if(Ui.empty(s)||!(blade(s.getType())||chopping(s.getType()))||executionAxe(s))return;
        if(t.sharp>0 && !s.containsEnchantment(Enchantment.SHARPNESS))s.addUnsafeEnchantment(Enchantment.SHARPNESS,1);
        else if(t.sharp==0 && s.containsEnchantment(Enchantment.SHARPNESS))s.removeEnchantment(Enchantment.SHARPNESS);
    }
    static ItemStack sword(Material m,Squad t){
        var s=durable(m);sharpen(s,t);
        if(m==Material.WOODEN_SWORD)Ui.tag(s,"wood-sword");
        return s;
    }
    static ItemStack tool(boolean pick,int tier,Squad t) {
        var m=Material.valueOf((pick?PICKS:AXES)[tier]+(pick?"_PICKAXE":"_AXE"));
        var s=Ui.tag(durable(m),pick?"pick":"axe");
        s.addUnsafeEnchantment(Enchantment.EFFICIENCY,pick?new int[]{0,1,2,3,3}[tier]:new int[]{0,1,1,2,3}[tier]);
        if(pick&&tier==3)s.addUnsafeEnchantment(Enchantment.SHARPNESS,2);
        sharpen(s,t);return s;
    }
    static ItemStack shears(){return Ui.tag(durable(Material.SHEARS),"shears");}
    static ItemStack armorPiece(Fighter f,String id) {
        var s=Ui.tag(durable(Material.valueOf(id)),"armor");
        if(id.startsWith("LEATHER"))s.editMeta(LeatherArmorMeta.class,meta->{meta.setColor(f.team.side.dye);meta.addItemFlags(ItemFlag.HIDE_DYE);});
        if(f.team.protection>0)s.addUnsafeEnchantment(Enchantment.PROTECTION,f.team.protection);
        return s;
    }
    static void dress(Player p,Fighter f) {
        var inv=p.getInventory();String armor=ARMOR[f.armor];
        inv.setHelmet(armorPiece(f,"LEATHER_HELMET"));inv.setChestplate(armorPiece(f,"LEATHER_CHESTPLATE"));
        inv.setLeggings(armorPiece(f,armor+"_LEGGINGS"));inv.setBoots(armorPiece(f,armor+"_BOOTS"));
    }
    static void kit(Player p,Fighter f) {
        dress(p,f);
        var inv=p.getInventory();
        inv.setItem(0,sword(Material.WOODEN_SWORD,f.team));
        if(f.pick>0)inv.setItem(1,tool(true,f.pick,f.team));
        if(f.axe>0)inv.setItem(2,tool(false,f.axe,f.team));
        if(f.shears)inv.setItem(3,shears());
        inv.setHeldItemSlot(0);
        haste(p,f.team);
    }
    static void haste(Player p,Squad s) {
        if(s.haste>0)p.addPotionEffect(new PotionEffect(PotionEffectType.HASTE,PotionEffect.INFINITE_DURATION,s.haste-1,true,false,true));
    }
    static int taggedSlot(Player p,String tag) {
        for(int i=0;i<36;i++)if(tag.equals(Ui.kind(p.getInventory().getItem(i))))return i;
        return -1;
    }
    static void refresh(Player p,Fighter f) {
        if(!f.alive())return;
        boolean blade=false;int wooden=-1;
        var inv=p.getInventory();
        for(int i=0;i<36;i++){
            var item=inv.getItem(i);if(Ui.empty(item))continue;
            if(item.getType()==Material.WOODEN_SWORD)wooden=i;
            else if(blade(item.getType()))blade=true;
            if(blade(item.getType())||chopping(item.getType()))sharpen(item,f.team);
        }
        if(blade&&wooden>=0)inv.setItem(wooden,null);
        if(!blade&&wooden<0&&inv.firstEmpty()>=0&&Ui.empty(p.getItemOnCursor()))inv.addItem(sword(Material.WOODEN_SWORD,f.team));
    }
    static void disguise(Match game,Fighter f,boolean show) {
        Player p=f.online();if(p==null)return;
        f.hidden=!show;
        Map<EquipmentSlot,ItemStack> slots=new EnumMap<>(EquipmentSlot.class);
        for(var slot:List.of(EquipmentSlot.HEAD,EquipmentSlot.CHEST,EquipmentSlot.LEGS,EquipmentSlot.FEET))
            slots.put(slot,show?p.getInventory().getItem(slot):new ItemStack(Material.AIR));
        for(var other:game.roster.values()){
            Player to=other.online();
            if(to!=null&&to!=p&&f.team!=other.team)to.sendEquipmentChange(p,slots);
        }
    }
    static void reveal(Match game,Fighter f){
        Player p=f.online();if(p==null)return;
        if(p.hasPotionEffect(PotionEffectType.INVISIBILITY))p.removePotionEffect(PotionEffectType.INVISIBILITY);
        if(f.hidden)disguise(game,f,true);
    }
}
