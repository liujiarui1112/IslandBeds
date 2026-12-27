package cn.xianjian.islandbeds;

import java.io.*;
import java.util.*;
import org.bukkit.*;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.inventory.*;
import org.bukkit.inventory.meta.PotionMeta;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.potion.*;

final class Catalog {
    enum Page {
        QUICK("常用",Material.NETHER_STAR),BLOCK("方块",Material.BRICKS),MELEE("近战",Material.IRON_SWORD),
        ARMOR("护甲",Material.IRON_BOOTS),TOOL("工具",Material.IRON_PICKAXE),BOW("远程",Material.BOW),
        BREW("药水",Material.BREWING_STAND),GEAR("道具",Material.TNT);
        final String title;final Material icon;
        Page(String title,Material icon){this.title=title;this.icon=icon;}
    }
    record Goods(Page page,String id,String label,Material type,String detail){}
    record Price(Material money,int cost,int amount){}
    record Offer(Goods goods,ItemStack stack,String name,Price price,boolean max,int level){}
    final Map<String,Goods> goods=new LinkedHashMap<>();
    final Map<String,Price> prices=new LinkedHashMap<>();
    final Map<String,List<Integer>> upgrades=new HashMap<>();
    final Map<Squad.Facility,Integer> facilities=new EnumMap<>(Squad.Facility.class);
    static final List<String> QUICK=List.of("wool","stone-sword","iron-sword","iron-armor","shears","pick","axe",
        "wood","endstone","glass","bow","arrow","invisible","jump","apple","fireball","tnt","pearl","water","bridge","milk");
    Catalog(JavaPlugin plugin)throws Exception {
        var file=new File(plugin.getDataFolder(),"shop.yml");
        if(!file.exists())plugin.saveResource("shop.yml",false);
        YamlConfiguration cfg=new YamlConfiguration();cfg.load(file);
        for(var facility:Squad.Facility.values()) {
            int price=cfg.getInt("facilities."+facility.key,facility.price);
            if(price<1||price>256)throw new IOException("设施价格需为 1 至 256 颗钻石 "+facility.key);
            facilities.put(facility,price);
        }
        add(Page.BLOCK,"wool","羊毛",Material.WHITE_WOOL,"左键切换快速搭路，右键沿所点方块面铺路");
        add(Page.BLOCK,"clay","陶瓦",Material.TERRACOTTA,"可用镐拆除的护床建材");
        add(Page.BLOCK,"glass","防爆玻璃",Material.GLASS,"保护身后的方块免受爆炸影响");
        add(Page.BLOCK,"endstone","末地石",Material.END_STONE,"坚硬的护床方块");
        add(Page.BLOCK,"ladder","梯子",Material.LADDER,"攀爬与高处落地");
        add(Page.BLOCK,"wood","橡木木板",Material.OAK_PLANKS,"需要斧头才能快速破坏");
        add(Page.BLOCK,"obsidian","黑曜石",Material.OBSIDIAN,"防爆，需要钻石镐才能拆除");
        add(Page.MELEE,"stone-sword","石剑",Material.STONE_SWORD,"击退 I，可叠加团队锋利");
        add(Page.MELEE,"iron-sword","铁剑",Material.IRON_SWORD,"击退 I，可叠加团队锋利");
        add(Page.MELEE,"diamond-sword","钻石剑",Material.DIAMOND_SWORD,"击退 I，可叠加团队锋利");
        add(Page.MELEE,"stick","击退棒",Material.STICK,"击退 X · 把敌人推下桥");
        add(Page.ARMOR,"chain-armor","锁链护甲",Material.CHAINMAIL_BOOTS,"护腿和靴子，本局重生保留");
        add(Page.ARMOR,"iron-armor","铁护甲",Material.IRON_BOOTS,"护腿和靴子，本局重生保留");
        add(Page.ARMOR,"diamond-armor","钻石护甲",Material.DIAMOND_BOOTS,"护腿和靴子，本局重生保留");
        add(Page.TOOL,"shears","剪刀",Material.SHEARS,"有床重生保留，灵能返场需重买");
        add(Page.TOOL,"pick","镐",Material.WOODEN_PICKAXE,"有床重生降一级，最低木镐。灵能返场重买");
        add(Page.TOOL,"axe","斧",Material.WOODEN_AXE,"有床重生降一级，最低木斧。灵能返场重买");
        add(Page.BOW,"arrow","箭",Material.ARROW,"弓使用的箭矢");
        add(Page.BOW,"bow","弓",Material.BOW,"远距离射击");
        add(Page.BOW,"power-bow","强力弓",Material.BOW,"力量 I");
        add(Page.BOW,"punch-bow","冲击弓",Material.BOW,"力量 I · 冲击 I");
        add(Page.BREW,"speed","迅捷药水",Material.POTION,"速度 II · 45 秒");
        add(Page.BREW,"jump","跳跃药水",Material.POTION,"跳跃提升 V · 45 秒");
        add(Page.BREW,"invisible","隐身药水",Material.POTION,"隐身 30 秒，交战或警报会显形");
        add(Page.GEAR,"apple","金苹果",Material.GOLDEN_APPLE,"短暂恢复与额外生命");
        add(Page.GEAR,"fireball","烈焰弹",Material.FIRE_CHARGE,"右键发射，击退敌人或反冲起跳");
        add(Page.GEAR,"tnt","TNT",Material.TNT,"放置后自动点燃，4 秒后爆炸");
        add(Page.GEAR,"pearl","末影珍珠",Material.ENDER_PEARL,"投掷后传送到落点");
        add(Page.GEAR,"water","水桶",Material.WATER_BUCKET,"布置水流或缓冲落地");
        add(Page.GEAR,"bridge","搭桥蛋",Material.EGG,"沿飞行轨迹铺设队色羊毛");
        add(Page.GEAR,"milk","潜行牛奶",Material.MILK_BUCKET,"饮用后 30 秒不触发陷阱");
        add(Page.GEAR,"sponge","海绵",Material.SPONGE,"吸收附近由玩家放置的水");
        add(Page.GEAR,"silverfish","蠹虫雪球",Material.SNOWBALL,"落地召唤蠹虫，追击敌人 15 秒");
        add(Page.GEAR,"golem","铁傀儡守卫",Material.IRON_GOLEM_SPAWN_EGG,"对准地面右键，守卫 60 秒");
        add(Page.GEAR,"tower","速建塔",Material.CHEST,"对准地面右键，搭起带梯子的羊毛塔");
        add(Page.GEAR,"tracker","追踪指南针",Material.COMPASS,"右键切换目标队，指向最近的存活敌人");
        for(var g:goods.values()){
            if(tool(g))for(int level=1;level<=4;level++)price(cfg,g,g.id+"-"+level);
            else price(cfg,g,g.id);
        }
        for(String id:List.of("sharp","protection","haste","forge","heal","traps")){
            int len=switch(id){case "protection","forge"->4;case "haste"->2;case "traps"->3;default->1;};
            var a=cfg.getIntegerList("upgrades."+id);
            if(a.size()!=len||a.stream().anyMatch(n->n<1||n>256))throw new IOException("升级配置错误 "+id);
            upgrades.put(id,List.copyOf(a));
        }
    }
    private void add(Page p,String id,String name,Material type,String detail){goods.put(id,new Goods(p,id,name,type,detail));}
    private void price(YamlConfiguration cfg,Goods g,String id)throws IOException {
        var a=cfg.getStringList("items."+id);
        if(a.size()!=3)throw new IOException("缺少价格 "+id);
        Material unit=switch(a.getFirst()){case "IRON"->Material.IRON_INGOT;case "GOLD"->Material.GOLD_INGOT;
            case "EMERALD"->Material.EMERALD;default->throw new IOException("未知货币 "+id);};
        int cost=Integer.parseInt(a.get(1)), count=Integer.parseInt(a.get(2));
        if(cost<1||cost>1024||count<1||count>g.type.getMaxStackSize()||
            (count!=1 && (g.page==Page.ARMOR||g.page==Page.TOOL||g.page==Page.BREW||g.id.equals("tracker"))))
            throw new IOException("价格或数量越界 "+id);
        prices.put(id,new Price(unit,cost,count));
    }
    boolean tool(Goods g){return "pick".equals(g.id)||"axe".equals(g.id);}
    static ItemStack brew(String id) {
        var s=new ItemStack(Material.POTION);
        var type=switch(id){case "jump"->PotionEffectType.JUMP_BOOST;case "speed"->PotionEffectType.SPEED;default->PotionEffectType.INVISIBILITY;};
        s.editMeta(PotionMeta.class,meta->{
            meta.setBasePotionType(PotionType.WATER);
            meta.setColor(switch(id){case "jump"->Color.LIME;case "speed"->Color.AQUA;default->Color.fromRGB(0x9285DF);});
            meta.addCustomEffect(new PotionEffect(type,id.equals("invisible")?600:900,
                id.equals("jump")?4:id.equals("speed")?1:0,false,false,true),true);
        });
        return s;
    }
    Offer offer(String id,Fighter f){
        Goods g=Objects.requireNonNull(goods.get(id),id);Squad team=f.team;
        String name=g.label,key=id;
        int rank=0;boolean max=false;
        ItemStack s;
        if(tool(g)) {
            boolean pick=id.equals("pick");int previous=pick?f.pick:f.axe;
            max=previous>=4;rank=Math.min(4,previous+1);key=id+"-"+rank;
            s=Gear.tool(pick,rank,team);
            name=(pick?List.of("木镐","铁镐","金镐","钻石镐"):List.of("木斧","石斧","铁斧","钻石斧")).get(rank-1)+" "+Rules.ROMAN[rank-1];
        } else if(g.page==Page.ARMOR) {
            rank=switch(id){case "chain-armor"->1;case "iron-armor"->2;default->3;};
            max=f.armor>=rank;s=new ItemStack(g.type);
        } else if(id.equals("shears")){s=Gear.shears();max=f.shears;}
        else if(Gear.blade(g.type)){
            s=Gear.sword(g.type,team);
            s.addEnchantment(Enchantment.KNOCKBACK,1);
        }
        else if(g.page==Page.BREW)s=Ui.tag(Ui.decorate(brew(id),"§d"+g.label,"§7"+g.detail),id);
        else if(g.type==Material.BOW){
            s=Gear.durable(Material.BOW);
            if(!id.equals("bow"))s.addUnsafeEnchantment(Enchantment.POWER,1);
            if(id.equals("punch-bow"))s.addUnsafeEnchantment(Enchantment.PUNCH,1);
        } else if(id.equals("stick")) {
            s=Ui.decorate(new ItemStack(g.type),"§b击退棒");s.addUnsafeEnchantment(Enchantment.KNOCKBACK,10);
        } else if(g.page==Page.GEAR && !Set.of("pearl","apple","water","tnt","sponge").contains(id)){
            s=Ui.tag(Ui.decorate(new ItemStack(g.type),"§b"+g.label,"§7"+g.detail),id);
        } else {
            Material m=switch(id){
                case "wool"->team.side.block("WOOL");case "clay"->team.side.block("TERRACOTTA");
                case "glass"->team.side.block("STAINED_GLASS");default->g.type;
            };
            s=new ItemStack(m);
        }
        Price price=prices.get(key);s.setAmount(price.amount);
        return new Offer(g,s,name,price,max,rank);
    }
}
