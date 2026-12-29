package cn.xianjian.islandbeds;

import java.io.*;
import java.util.*;
import org.bukkit.*;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.inventory.*;
import org.bukkit.inventory.meta.PotionMeta;
import org.bukkit.potion.*;

final class Catalog {
    enum Page {
        QUICK("常用",Material.NETHER_STAR),BLOCK("方块",Material.BRICKS),MELEE("近战",Material.IRON_SWORD),
        ARMOR("护甲",Material.IRON_BOOTS),TOOL("工具",Material.IRON_PICKAXE),BOW("远程",Material.BOW),
        BREW("药水",Material.BREWING_STAND),GEAR("道具",Material.TNT),
        FUN("★ 趣味道具",Material.FIREWORK_ROCKET);
        final String title;final Material icon;
        Page(String title,Material icon){this.title=title;this.icon=icon;}
    }
    record Goods(Page page,String id,String label,Material type,List<String> lore){}
    record Price(Material money,int cost,int amount){}
    record Offer(Goods goods,ItemStack stack,String name,Price price,boolean max,int level){}
    final Map<String,Goods> goods=new LinkedHashMap<>();
    final Map<String,Price> prices=new LinkedHashMap<>();
    final Map<String,List<Integer>> upgrades=new HashMap<>();
    final Map<Squad.Facility,Integer> facilities=new EnumMap<>(Squad.Facility.class);
    static final List<String> QUICK=List.of("wool","stone-sword","iron-sword","iron-armor","shears","pick","axe",
        "wood","endstone","glass","bow","arrow","invisible","jump","apple","fireball","tnt","pearl","water","bridge","milk");
    Catalog(IslandBeds plugin)throws Exception {
        var file=new File(plugin.getDataFolder(),"shop.yml");
        if(!file.exists())plugin.saveResource("shop.yml",false);
        String original=java.nio.file.Files.readString(file.toPath());
        YamlConfiguration cfg=new YamlConfiguration();cfg.loadFromString(original);
        var changes=ShopUpgrade.apply(cfg);
        for(var facility:Squad.Facility.values()) {
            int price=cfg.getInt("facilities."+facility.key,facility.price);
            if(facility==Squad.Facility.ASSISTANT&&price==8&&cfg.getInt("shop-version",0)<3)price=facility.price;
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
        add(Page.MELEE,"stick","击退棒",Material.STICK,"击退 III · 把敌人推下桥");
        add(Page.MELEE,"execution-axe","秒人斧",Material.NETHERITE_AXE,
            "近战命中直接击杀敌人，无视护甲和附魔",
            "也能一击清除敌方铁傀儡、蠹虫或城防炮台",
            "§e仅 1 点耐久，击中有效目标后消耗",
            "友军与重生保护期内的玩家不消耗耐久");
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
        double melee=plugin.rules.golemDamage;
        add(Page.GEAR,"golem","铁傀儡守卫",Material.IRON_GOLEM_SPAWN_EGG,
            "右键地面召唤，时长和伤害按召唤点确定",
            "§a"+GuardZone.HOME.describe(melee),
            "§e"+GuardZone.PUBLIC.describe(melee),
            "§c"+GuardZone.ENEMY.describe(melee),
            "搜索 "+GuardTargets.RANGE+" 格，优先攻击 "+GuardTargets.CLOSE+" 格内的敌方玩家",
            "其次攻击敌方铁傀儡，最后追击最近的敌方玩家");
        add(Page.GEAR,"tower","速建塔",Material.CHEST,"对准地面右键，搭起带梯子的羊毛塔");
        add(Page.GEAR,"tracker","追踪指南针",Material.COMPASS,"右键切换目标队，指向最近的存活敌人");
        var base=plugin.rules.base;
        add(Page.GEAR,"recall-scroll","回城卷轴",Material.PAPER,
            "脱战 "+base.combat/20+" 秒后右键，原地站定 §b"+base.scrollChannel/20+" 秒",
            "回到己方出生点，无床也能用，无需回城台",
            "移动、受伤、攻击或切换手持物会中断",
            "§a成功才消耗 1 张，无冷却");
        add(Page.GEAR,"defense-turret","城防炮台",Material.WAXED_COPPER_CHEST,
            "铜傀儡固定在铜箱上，头顶显示 "+Turrets.HITS+" 格血量",
            "右键己方主岛地面放置，持续 §b60 秒",
            "每 10 秒攻击水平半径 40 格内的所有敌人",
            "不限高度，固定扣半颗心，向外击退 1 格",
            "§a多座炮台可叠加，最后一轮在第 60 秒",
            "§e敌人近战 "+Turrets.HITS+" 次或秒人斧 1 次可摧毁");
        add(Page.FUN,"safety-rope","救命绳",Material.LEAD,
            "站在稳固地面右键设点，立即消耗 1 根",
            "15 秒内坠入虚空时拉回一次",
            "设点后个人冷却 75 秒，死亡不重置");
        add(Page.FUN,"crazy-pig","疯狂骑猪",Material.SADDLE,
            "右键骑乘 10 秒，方向键骑行，潜行下猪",
            "桥边自动停步，最多越过 2 格缺口",
            "可爬高 2 格，撞到敌人会轻微击退");
        add(Page.FUN,"courier","快递鹦鹉",Material.PARROT_SPAWN_EGG,
            "右键寄给存活队友或本队箱，同种最多 5 个",
            "打包 3 秒，受伤中断。起飞后冷却 "+Courier.COOLDOWN/20+" 秒",
            "每秒飞 4 格，队友右键面前的鹦鹉取件",
            "阵亡、退场或送到 60 秒后，余货转送队伍箱");
        add(Page.FUN,"wool-mask","羊毛伪装",Material.RABBIT_HIDE,
            "右键在脚部变成一块本队羊毛，持续 10 秒",
            "移动、攻击、受伤或敌人开挖时现身",
            "不受中岛清理和工程师助手影响");
        add(Page.FUN,"double","分身术",Material.AMETHYST_SHARD,
            "右键生成两个和你装备相同的分身",
            "分别向左前方和右前方奔跑，持续 5 秒",
            "分身没有攻击力，被敌人击中即消失");
        for(var g:goods.values()){
            if(tool(g))for(int level=1;level<=4;level++)price(cfg,g,g.id+"-"+level);
            else price(cfg,g,g.id);
        }
        for(String id:List.of("sharp","protection","haste","forge","heal","traps")){
            int len=switch(id){case "forge"->5;case "protection"->4;case "haste"->2;case "traps"->3;default->1;};
            var a=new ArrayList<>(cfg.getIntegerList("upgrades."+id));
            if(id.equals("forge")&&a.size()==4)a.add(20);
            if(a.size()!=len||a.stream().anyMatch(n->n<1||n>256))throw new IOException("升级配置错误 "+id);
            upgrades.put(id,List.copyOf(a));
        }
        // Persist only once the entire catalog has passed validation.
        if(!changes.isEmpty())ShopUpgrade.persist(file.toPath(),original,changes,plugin.getLogger());
    }
    private void add(Page p,String id,String name,Material type,String... detail){
        goods.put(id,new Goods(p,id,name,type,Arrays.stream(detail).map(line->"§7"+line).toList()));
    }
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
    private static ItemStack taggedGear(Goods g){
        ItemStack item=Ui.decorate(new ItemStack(g.type),"§b"+g.label,g.lore.toArray(String[]::new));
        if(g.id.equals("recall-scroll"))item.editMeta(meta->meta.setEnchantmentGlintOverride(true));
        return Ui.tag(item,g.id);
    }
    // Match the shop item exactly, independent of the configured purchase quantity.
    ItemStack starterEgg(){return taggedGear(goods.get("bridge"));}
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
        else if(g.page==Page.BREW)s=Ui.tag(Ui.decorate(brew(id),"§d"+g.label,g.lore.toArray(String[]::new)),id);
        else if(g.type==Material.BOW){
            s=Gear.durable(Material.BOW);
            if(!id.equals("bow"))s.addUnsafeEnchantment(Enchantment.POWER,1);
            if(id.equals("punch-bow"))s.addUnsafeEnchantment(Enchantment.PUNCH,1);
        } else if(id.equals("stick")) {
            s=Ui.decorate(new ItemStack(g.type),"§b击退棒");s.addUnsafeEnchantment(Enchantment.KNOCKBACK,3);
        } else if(id.equals("execution-axe")){
            s=taggedGear(g);
            s.editMeta(org.bukkit.inventory.meta.Damageable.class,meta->{
                meta.setMaxDamage(1);meta.setDamage(0);meta.setEnchantmentGlintOverride(true);
            });
        } else if(g.page==Page.FUN||g.page==Page.GEAR && !Set.of("pearl","apple","water","tnt","sponge").contains(id)){
            s=taggedGear(g);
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
