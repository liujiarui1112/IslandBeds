package cn.xianjian.islandbeds;

import static cn.xianjian.islandbeds.Catalog.*;
import java.util.*;
import org.bukkit.*;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.*;

final class Shop {
    private static final int[] CELLS={19,20,21,22,23,24,25,28,29,30,31,32,33,34,37,38,39,40,41,42,43};
    private static final String[] UPGRADES={"sharp","protection","haste","forge","heal"};
    private static final String[] NAMES={"锋利武器","盔甲强化","急迫","基地熔炉","治愈池"};
    private static final String[] ABOUT={"全队剑和斧获得锋利 I","全队盔甲获得更高保护等级","全队提高挖掘速度","II 级产钻，III 级起还产绿宝石","在自家基地持续回复生命"};
    private static final Material[] ICON={Material.IRON_SWORD,Material.IRON_CHESTPLATE,Material.GOLDEN_PICKAXE,Material.FURNACE,Material.BEACON};
    static final class Menu implements InventoryHolder {
        final UUID id;
        final Match game;
        final Inventory inv;
        final Map<Integer,String> action=new HashMap<>();
        final boolean team,hub;
        Page page;
        Menu(Player p,Match game,boolean team,boolean hub,Page page) {
            this.id=p.getUniqueId();this.game=game;this.team=team;this.hub=hub;this.page=page;
            this.inv=Bukkit.createInventory(this,hub?27:54,Ui.c(hub?"§8团队服务   §3◆   请选择":
                team?"§8团队增益   §3◆   基地防守":page==Page.FUN?"§6★ 趣味道具   §8·   金锭商店":"§8物品商店   §3◆   四队战"));
        }
        public Inventory getInventory(){return inv;}
        void slot(int i,ItemStack icon,String key){inv.setItem(i,icon);if(key!=null)action.put(i,key);}
        void clear(){action.clear();inv.clear();}
    }
    final Catalog catalog;
    final Records records;
    Shop(Catalog catalog,Records records){this.catalog=catalog;this.records=records;}
    void open(Match game,Player p,boolean team){
        open(game,p,team,team);
    }
    private void open(Match game,Player p,boolean team,boolean hub){
        open(game,p,team,hub,Page.QUICK);
    }
    private void open(Match game,Player p,boolean team,boolean hub,Page page){
        Fighter f=game.member(p);
        if(!game.canPlay(f)||game.plugin.match(p)!=game||p.getWorld()!=game.world)return;
        var menu=new Menu(p,game,team,hub,page);
        draw(menu,p,f);
        p.openInventory(menu.inv);
    }
    private List<String> favorites(Fighter f) {
        var profile=records.get(f.id);
        if(profile.favorites==null)profile.favorites=new ArrayList<>(QUICK);
        profile.favorites.removeIf(k->!catalog.goods.containsKey(k));
        return profile.favorites;
    }
    private void draw(Menu menu,Player p,Fighter f) {
        menu.clear();
        if(menu.hub){
            for(int i=0;i<9;i++){
                menu.inv.setItem(i,Ui.icon(i<4?Material.CYAN_STAINED_GLASS_PANE:i>4?Material.ORANGE_STAINED_GLASS_PANE:Material.GRAY_STAINED_GLASS_PANE," "));
                menu.inv.setItem(i+18,menu.inv.getItem(i));
            }
            menu.slot(11,Ui.icon(Material.DIAMOND,"§b§l团队增益",
                "§f锋利、保护、急迫、熔炉、治愈池","§f资源助手、工程师助手、队友回城台",
                "§7也可以在这里布置陷阱","§e点击进入"),"buffs");
            menu.slot(15,Ui.icon(Material.WRITABLE_BOOK,"§6§l基地任务",
                "§790 秒三选一，同队同时限 1 人领取","§7完成后物资进队伍箱，灵能全队共享",
                menu.game.tasks.summary(f.team),"§e点击查看任务与领取道具"),"tasks");
            return;
        }
        ItemStack separator=Ui.icon(Material.GRAY_STAINED_GLASS_PANE," ");
        for(int i=9;i<18;i++)menu.inv.setItem(i,separator);
        for(int i=45;i<54;i++)menu.inv.setItem(i,separator);
        if(menu.team)teamMenu(menu,p,f);
        else itemMenu(menu,p,f);
        if(menu.team)menu.slot(45,Ui.icon(Material.ARROW,"§e返回团队服务"),"hub");
        menu.slot(49,Ui.icon(Material.BARRIER,"§c关闭"),"close");
        menu.slot(53,Ui.icon(Material.SUNFLOWER,"§e随身资源",
                "§f铁锭  "+Gear.count(p,Material.IRON_INGOT)+"    §6金锭  "+Gear.count(p,Material.GOLD_INGOT),
                "§b钻石  "+Gear.count(p,Material.DIAMOND)+"    §a绿宝石  "+Gear.count(p,Material.EMERALD)),null);
    }
    private void itemMenu(Menu view,Player p,Fighter f) {
        var quick=favorites(f);
        for(Page tab:Page.values()) {
            var icon=Ui.icon(tab.icon,(tab==view.page?"§e§l":tab==Page.FUN?"§6§l":"§f")+tab.title,tab==view.page?"§a正在浏览":tab==Page.FUN?"§e点击进入趣味道具商店":"§7点击浏览");
            if(tab==view.page){
                icon.editMeta(m->m.setEnchantmentGlintOverride(true));
                view.inv.setItem(tab.ordinal()+9,Ui.icon(Material.LIME_STAINED_GLASS_PANE,"§a"+tab.title));
            }
            view.slot(tab.ordinal(),icon,"tab:"+tab);
        }
        view.slot(45,Ui.icon(Material.BOOK,"§e常用栏设置","§7点击商品购买一次","§7Shift 点击商品可收藏或移除","§7最多收藏 21 种，退出后保留","§e点击这里恢复默认排列"),"reset");
        List<String> ids=view.page==Page.QUICK?quick:catalog.goods.values().stream().filter(g->g.page()==view.page).map(Goods::id).toList();
        boolean feature=view.page==Page.FUN && ids.size()<=7;
        if(feature)view.slot(22,Ui.icon(Material.SUNFLOWER,"§6§l★ 趣味道具","§7点击下方物品购买，Shift 点击收藏"),null);
        for(int i=0;i<CELLS.length && i<ids.size();i++) {
            String id=ids.get(i);var offer=catalog.offer(id,f);var price=offer.price();
            int missing=price.cost()-Gear.count(p,price.money());
            String tail=offer.max()?"§b已拥有或已满级":missing>0?"§c还差 "+missing+" "+Gear.unit(price.money()):"§a点击购买";
            String fav=quick.contains(id)?"§8Shift 点击移出常用":"§8Shift 点击加入常用";
            var lore=new ArrayList<>(offer.goods().lore());
            Collections.addAll(lore," ","§7价格  §f"+price.cost()+" "+Gear.unit(price.money()),tail,fav);
            var icon=Ui.decorate(offer.stack().clone(),(offer.max()?"§b":missing>0?"§c":"§a")+offer.name()+
                (price.amount()>1?" §7× "+price.amount():""),lore.toArray(String[]::new));
            view.slot(feature?31-ids.size()/2+i:CELLS[i],icon,"buy:"+id);
        }
        if(ids.isEmpty())view.slot(22,Ui.icon(Material.PAPER,"§e暂时没有常用商品","§7到任意分类 Shift 点击商品即可收藏"),null);
    }
    private int level(Squad t,int i){return switch(i){case 0->t.sharp;case 1->t.protection;case 2->t.haste;case 3->t.forge;default->t.heal;};}
    private void teamMenu(Menu v,Player p,Fighter f) {
        Squad t=f.team;int cash=Gear.count(p,Material.DIAMOND);
        var cfg=v.game.rules.base;
        v.slot(1,Ui.icon(t.side.block("BED"),t.side.name+" §f"+(t.bed.standing()?t.bed.display(v.game.age):"§c床已消失"),
            "§7每次拆床扣 1 心，保护 "+cfg.shield/20+" 秒",
            "§7在钻石矿点 5×5 内潜行 "+cfg.repair/20+" 秒后回出生点",
            "§7全场拆床前，可补 1 心或重建一心床",
            v.game.bases.repairStatus(f)),null);
        for(var type:Squad.Facility.values()){
            int price=catalog.facilities.get(type);
            boolean owned=t.facilities.contains(type);
            List<String> lines=new ArrayList<>();
            lines.add("§7本局全队共享   §8·   §b"+price+" 颗钻石");
            switch(type){
                case ASSISTANT -> {
                    lines.add("§7每 "+cfg.storeEvery/20+" 秒将基地矿点 "+cfg.percent+"% 的资源存入队伍箱");
                    lines.add("§7收铁、金和升级后的钻石、绿宝石");
                    lines.add("§7每页 "+TeamVault.CAPACITY+" 格，满页自动扩容，点击顶行玻璃翻页");
                    if(owned)lines.add("§f库存 "+Bases.stock(t,Material.IRON_INGOT)+" 铁 / "+Bases.stock(t,Material.GOLD_INGOT)+" 金");
                }
                case BRIDGE -> {
                    lines.add("§7床头、床尾各覆盖半径 "+cfg.engineerRadius+" 格的圆");
                    lines.add("§7任一圆内均生效，高度不限");
                    lines.add("§c清敌方 §7· 仅清理放满 "+cfg.enemyAge/20+" 秒的方块");
                    lines.add("§a补己方 §7· 优先补靠近床、被敌人拆掉或炸毁的方块");
                    lines.add("§7每 "+cfg.removeEvery/20+" 秒清 1 格，每 "+cfg.repairEvery/20+" 秒补 1 格，己方手拆不补");
                    if(owned)lines.add("§f已清 "+t.removedBlocks+" 格 / 已补 "+t.repairedBlocks+" 格");
                }
                case RECALL -> {
                    lines.add("§7全队各获 §b回城星 §8· §7手持右键使用");
                    lines.add("§e背包满时会替换数量最少的一格羊毛");
                    lines.add("§7脱战 "+cfg.combat/20+" 秒后站定 "+cfg.channel/20+" 秒传送");
                    lines.add("§7个人冷却 "+cfg.cooldown/20+" 秒，没床后停用");
                }
            }
            lines.add(type==Squad.Facility.RECALL&&!t.bed.standing()?"§c床已消失，无法使用":
                owned?"§a✓ 已启用":price>cash?"§c还差 "+(price-cash)+" 颗钻石":"§e点击建造");
            var icon=Ui.icon(type.icon,(owned?"§a":"§b")+type.title,lines.toArray(String[]::new));
            if(owned)icon.editMeta(meta->meta.setEnchantmentGlintOverride(true));
            v.slot(19+UPGRADES.length+type.ordinal(),icon,"facility:"+type);
        }
        v.slot(4,Ui.icon(Material.DIAMOND,"§b全队共有 8 项增益","§7同一行从左到右购买，阵亡不丢失",
            "§a后三项为资源助手、工程师助手、队友回城台","§e/bw base §7查看本队状态"),null);
        v.slot(18,Ui.icon(Material.CYAN_STAINED_GLASS_PANE,"§b团队增益 →"),null);
        v.slot(27,Ui.icon(Material.ORANGE_STAINED_GLASS_PANE,"§6防守陷阱 →"),null);
        for(int i=0;i<5;i++){
            var costs=catalog.upgrades.get(UPGRADES[i]);int current=level(t,i);
            List<String> lore=new ArrayList<>();
            lore.add("§7"+ABOUT[i]);lore.add("");
            for(int l=0;l<costs.size();l++){
                String extra="";
                if(i==3) {
                    var r=v.game.rules;
                    extra=" §8· §7铁金 ×"+compact((double)r.speeds[l+1]/r.speeds[0]);
                    if(l>=1)extra+=" §b钻 "+compact(r.forgeDiamond[l-1]/20.0)+"s";
                    if(l>=2)extra+=" §a绿 "+compact(r.forgeEmerald[l-2]*Rules.UNIT/(20.0*r.emeraldSpeed))+"s";
                }
                lore.add((l<current?"§a✓ ":l==current?"§e➜ ":"§8· ")+Rules.ROMAN[l]+"   "+costs.get(l)+" 钻石"+extra);
            }
            lore.add(current==costs.size()?"§a已满级":costs.get(current)>cash?"§c钻石不足":"§e点击升级");
            v.slot(19+i,Ui.icon(ICON[i],"§b"+NAMES[i],lore.toArray(String[]::new)),"up:"+i);
        }
        int at=0,used=t.traps.size();
        for(Squad.Trap trap:Squad.Trap.values()){
            String line=used==3?"§c队列已满":"§b"+catalog.upgrades.get("traps").get(used)+" 钻石 §8· §e购买";
            v.slot(29+at++,Ui.icon(trap.icon,"§e"+trap.title,"§7"+trap.detail,line),"trap:"+trap);
        }
        v.slot(33,Ui.icon(Material.BELL,"§e陷阱队列","§7敌人靠近基地时按顺序触发","§7每次触发后冷却 30 秒","§7潜行牛奶期间不会触发"),null);
        var q=new ArrayList<>(t.traps);
        for(int i=0;i<3;i++)v.slot(39+i,Ui.icon(i<used?q.get(i).icon:Material.LIGHT_GRAY_STAINED_GLASS_PANE,"§7第 "+(i+1)+" 位   "+(i<used?"§a"+q.get(i).title:"§8空位")),null);
    }
    static String compact(double n){return String.format(Locale.ROOT,"%.2f",n).replaceAll("0+$","").replaceAll("\\.$","");}
    void click(InventoryClickEvent event,Menu v) {
        event.setCancelled(true);
        if(!(event.getWhoClicked() instanceof Player p)||!p.getUniqueId().equals(v.id))return;
        if(!event.isLeftClick()&&!event.isRightClick())return;
        Fighter f=v.game.member(p);
        if(!v.game.canPlay(f)||p.getWorld()!=v.game.world||!Ui.empty(event.getCursor()))return;
        String action=v.action.get(event.getRawSlot());if(action==null)return;
        String[] part=action.split(":",2);
        switch(part[0]){
            case "buffs","tasks","hub" -> {
                v.game.plugin.later(()->{
                    if(!p.isOnline()||p.getOpenInventory().getTopInventory()!=v.inv)return;
                    if(part[0].equals("tasks"))v.game.tasks.board(p);
                    else open(v.game,p,true,part[0].equals("hub"));
                });
                return;
            }
            case "close" -> {v.game.plugin.later(()->{if(p.getOpenInventory().getTopInventory()==v.inv)p.closeInventory();});return;}
            case "tab" -> {
                Page next=Page.valueOf(part[1]);
                if((v.page==Page.FUN)!=(next==Page.FUN)){
                    v.game.plugin.later(()->{
                        if(p.isOnline()&&p.getOpenInventory().getTopInventory()==v.inv)open(v.game,p,false,false,next);
                    });
                    return;
                }
                v.page=next;
            }
            case "reset" -> {records.get(f.id).favorites=new ArrayList<>(QUICK);records.save(f.id);Ui.ok(p,"已恢复默认常用栏");}
            case "buy" -> {
                if(event.isShiftClick()) {
                    List<String> q=favorites(f);
                    if(q.remove(part[1]))Ui.ok(p,"已移出常用");
                    else if(q.size()>=CELLS.length){Ui.fail(p,"常用栏已满，请先 Shift 点击移除一件");return;}
                    else {q.add(part[1]);Ui.ok(p,"已加入常用");}
                    records.save(f.id);
                }else buy(p,f,part[1]);
            }
            case "up" -> upgrade(v.game,p,f,Integer.parseInt(part[1]));
            case "facility" -> build(v.game,p,f,Squad.Facility.valueOf(part[1]));
            case "trap" -> trap(v.game,p,f,Squad.Trap.valueOf(part[1]));
        }
        draw(v,p,f);
    }
    boolean buy(Player p,Fighter f,String id) {
        var offer=catalog.offer(id,f);
        if(offer.max()){Ui.fail(p,"已拥有或已达到最高等级");return false;}
        var price=offer.price();var inv=p.getInventory();
        int shortage=price.cost()-Gear.count(p,price.money());
        if(shortage>0){Ui.fail(p,"还差 "+shortage+" "+Gear.unit(price.money()));return false;}
        var old=Arrays.stream(inv.getStorageContents()).map(s->s==null?null:s.clone()).toArray(ItemStack[]::new);
        if(!Gear.charge(p,price.money(),price.cost()))return false;
        if(offer.goods().page()==Page.ARMOR){
            f.armor=offer.level();Gear.dress(p,f);
        } else {
            int slot=catalog.tool(offer.goods())?Gear.taggedSlot(p,id):Gear.blade(offer.stack().getType())?Gear.taggedSlot(p,"wood-sword"):-1;
            if(slot>=0)inv.setItem(slot,offer.stack());
            else if(!inv.addItem(offer.stack()).isEmpty()) {
                inv.setStorageContents(old);Ui.fail(p,"背包空间不足，未扣款");return false;
            }
            if(id.equals("pick"))f.pick=offer.level();
            if(id.equals("axe"))f.axe=offer.level();
            if(id.equals("shears"))f.shears=true;
        }
        Ui.ok(p,"已购买 "+offer.name()+(price.amount()>1?" × "+price.amount():""));return true;
    }
    private boolean pay(Player p,int diamonds){
        if(Gear.charge(p,Material.DIAMOND,diamonds))return true;
        Ui.fail(p,"还差 "+(diamonds-Gear.count(p,Material.DIAMOND))+" 颗钻石");return false;
    }
    void refreshTeam(Match game,Player p){
        if(p.getOpenInventory().getTopInventory().getHolder() instanceof Menu menu&&menu.team&&menu.game==game)
            draw(menu,p,game.member(p));
    }
    private void build(Match g,Player p,Fighter f,Squad.Facility type){
        Squad t=f.team;
        if(t.facilities.contains(type)){Ui.fail(p,"本队已建造"+type.title);return;}
        if(type==Squad.Facility.RECALL&&!t.bed.standing()){Ui.fail(p,"床已消失，无法建造回城台");return;}
        if(!pay(p,catalog.facilities.get(type)))return;
        g.teamMessage(t,"§a"+p.getName()+" §f建成了 §b"+type.title+" §8· §f全队共享");
        g.bases.install(t,type);
        g.forPlayers(to->{
            if(g.member(to).team!=t)return;
            Ui.sound(to,Sound.ENTITY_PLAYER_LEVELUP,1.2f);g.panel(to);
            if(to!=p)refreshTeam(g,to);
        });
    }
    void upgrade(Match g,Player p,Fighter f,int i){
        Squad t=f.team;int stage=level(t,i);
        var cost=catalog.upgrades.get(UPGRADES[i]);
        if(stage>=cost.size()){Ui.fail(p,"该项已满级");return;}
        if(!pay(p,cost.get(stage)))return;
        switch(i){case 0->t.sharp++;case 1->t.protection++;case 2->t.haste++;case 3->t.forge++;case 4->t.heal++;}
        g.teamMessage(t,"§a"+p.getName()+" §f升级了 §b"+NAMES[i]+" "+Rules.ROMAN[stage]);
        for(var ally:g.roster.values()) {
            if(ally.team!=t || !ally.alive())continue;
            var pl=ally.online();if(pl==null)continue;
            Gear.refresh(pl,ally);Gear.dress(pl,ally);Gear.haste(pl,t);
            if(ally.hidden)Gear.disguise(g,ally,false);
            Ui.sound(pl,Sound.ENTITY_PLAYER_LEVELUP,1.3f);
        }
    }
    void trap(Match g,Player p,Fighter f,Squad.Trap trap) {
        Squad t=f.team;
        if(t.traps.size()>=3){Ui.fail(p,"陷阱队列已满");return;}
        if(!pay(p,catalog.upgrades.get("traps").get(t.traps.size())))return;
        t.traps.add(trap);
        g.teamMessage(t,"§a"+p.getName()+" §f布置了 §e"+trap.title+" §7("+t.traps.size()+"/3)");
        Ui.sound(p,Sound.BLOCK_NOTE_BLOCK_CHIME,1.4f);
    }
}
