package cn.xianjian.islandbeds;

import org.bukkit.*;
import org.bukkit.command.*;
import org.bukkit.entity.*;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;
import java.nio.file.*;
import java.util.*;
import java.util.logging.Level;

public final class IslandBeds extends JavaPlugin {
    static final String ADMIN="islandbeds.admin";
    Rules rules;
    Worlds worlds;
    Records records;
    Shop shop;
    Sessions sessions;
    final Map<UUID,Match> current=new java.util.concurrent.ConcurrentHashMap<>(), reserved=new HashMap<>();
    final List<Match> games=new ArrayList<>();
    private final Set<World> retiring=new HashSet<>();
    private Villager gate;
    private TextDisplay label;
    private String sign="";
    private int cursor,clock;
    boolean shuttingDown;
    @Override public void onEnable(){
        try{
            saveDefaultConfig();
            rules=new Rules(getConfig());
            worlds=new Worlds(this);
            records=new Records(this);
            sessions=new Sessions(this);
            shop=new Shop(new Catalog(this),records);
            Path state=getDataFolder().toPath().resolve("rotation.txt");
            if(Files.exists(state))cursor=Math.max(0,rules.rotation.indexOf(Files.readString(state).trim()));
            worlds.openLobby();setupGate();
            getServer().getPluginManager().registerEvents(new Events(this),this);
            getServer().getScheduler().runTaskTimer(this,this::tick,1,1);
            for(Player p:Bukkit.getOnlinePlayers())later(()->arrival(p));
            getLogger().info("IslandBeds ready | Lobby v1 | 4v4v4v4 | 4-16 | "+rules.rotation+" | Fe/Au/D "+rules.multiplier+"x | E "+rules.emeraldMultiplier+"x");
        } catch(Exception e) {
            getLogger().log(Level.SEVERE,"无法启用云岛起床战争，请检查配置和 Paper 版本。",e);
            getServer().getPluginManager().disablePlugin(this);
        }
    }
    @Override public void onDisable() {
        shuttingDown=true;
        for(Match m:List.copyOf(games))m.close();
        if(sessions!=null)for(Player p:List.copyOf(Bukkit.getOnlinePlayers()))if(sessions.in(p))sessions.restore(p);
        if(gate!=null)gate.remove();if(label!=null)label.remove();
        if(worlds!=null) {
            for(World w:List.copyOf(retiring))worlds.close(w);
            if(worlds.lobby!=null)worlds.lobby.removePluginChunkTickets(this);
        }
        if(records!=null)records.close();
    }
    void later(Runnable task){
        if(isEnabled()&&!shuttingDown)getServer().getScheduler().runTask(this,task);
    }
    void retire(World world){
        retiring.add(world);
        if(!shuttingDown)later(()->{
            worlds.close(world);
            if(Bukkit.getWorld(world.getUID())==null)retiring.remove(world);
        });
    }
    private void setupGate(){
        World w=worlds.lobby;
        for(Entity e:w.getNearbyEntities(Worlds.entry(w),5,6,5))
            if("gate".equals(Ui.kind(e))||"label".equals(Ui.kind(e)))e.remove();
        gate=Ui.npc(Worlds.entry(w),"gate");
        label=Ui.label(Worlds.entry(w).add(0,2.2,0),"");
        var transform=label.getTransformation();
        transform.getScale().set(1.48f);
        label.setTransformation(transform);
        label.setBackgroundColor(Color.fromARGB(159,13,19,32));
        sign="";gateStatus();
    }
    private void gateStatus(){
        Match q=queue();int n=q==null?0:q.roster.size();
        String next=q==null?freeMap():q.map.id();
        String title=next==null?"§7所有场地对局中":
            "§f"+worlds.maps.get(next).name()+"  §7·  §b"+n+"§f/16";
        String state=next==null?"§e请稍候":q!=null&&q.countdownForGate()>0?"§a右键加入   §e"+Rules.time(q.countdownForGate()):"§a右键加入   §f满 4 人开局";
        String text="§6§l起床战争\n§c§l4§fv§9§l4§fv§a§l4§fv§e§l4\n"+title+"\n"+state;
        if(!text.equals(sign)){label.text(Ui.c(text));sign=text;}
    }
    private void tick(){
        clock++;
        for(Match m:List.copyOf(games)) {
            try {m.tick();}
            catch(Exception ex){getLogger().log(Level.SEVERE,"对局发生异常，正在安全送回玩家 "+m.map.name(),ex);m.abort();}
        }
        if(clock%20!=0)return;
        if(!gate.isValid()||!label.isValid())setupGate();else gateStatus();
        for(Player p:Bukkit.getOnlinePlayers()){
            if(!sessions.in(p))continue;
            Match m=match(p);
            if(m!=null)m.panel(p);
            else if(p.getWorld()==worlds.lobby)lobbyPanel(p);
        }
        if(clock%200==0)for(World w:List.copyOf(retiring)){
            if(w.getPlayers().isEmpty())worlds.close(w);
            if(Bukkit.getWorld(w.getUID())==null)retiring.remove(w);
        }
    }
    Match match(Player p){return current.get(p.getUniqueId());}
    Match world(World w){for(Match game:games)if(game.world==w)return game;return null;}
    Match queue(){for(var game:games)if(game.canJoin())return game;return null;}
    String freeMap(){
        for(int i=0;i<rules.rotation.size();i++){
            String id=rules.rotation.get((cursor+i)%rules.rotation.size());
            if(games.stream().noneMatch(g->g.map.id().equals(id)))return id;
        }
        return null;
    }
    void arrival(Player p) {
        if(!p.isOnline()||sessions.in(p))return;
        if(sessions.pending(p) && !sessions.restore(p))return;
        if(Worlds.managed(p.getWorld()))sessions.warp(p,Sessions.fallback());
        if(reserved.containsKey(p.getUniqueId())&&reserved.get(p.getUniqueId()).reconnect(p))return;
        if(rules.autoLobby)enterLobby(p);
    }
    void quit(Player p){
        Match match=match(p);
        if(match!=null)match.leave(p,true);
        if(sessions.in(p)){
            sessions.restore(p);
            sessions.disconnected(p);
        }
    }
    static ItemStack backItem(){
        return Ui.tag(Ui.icon(Material.RED_BED,"§c返回大厅","§7右键离开等候区"),"exit");
    }
    void showLobby(Player p) {
        if(!p.isOnline()||!sessions.in(p))return;
        Sessions.clean(p,GameMode.ADVENTURE);
        if(!sessions.warp(p,Worlds.arrival(worlds.lobby,p))){
            Ui.say(p,"§c无法前往大厅。");sessions.restore(p);return;
        }
        p.setCompassTarget(Worlds.entry(worlds.lobby));
        sessions.panel(p).clearTeams();lobbyPanel(p);
        Ui.title(p,"§6§l起床战争","§f4v4v4v4   §8·   §e右键前方的商人加入",35);
        Ui.say(p,"§f右键前方村民加入 4v4v4v4。§7输入 §e/bw leave §7返回原世界。");
    }
    private void lobbyPanel(Player p){
        var stat=records.player(p);Match queue=queue();
        var id=queue==null?freeMap():queue.map.id();
        sessions.panel(p).draw(p,"§8─────────────","§7地图   §f"+(id==null?"场地已满":worlds.maps.get(id).name()),
            "§7等候   §e"+(queue==null?0:queue.roster.size())+"§7 / 16","§7开局   §f至少 4 人"," ",
            "§7胜场   §a"+stat.wins,"§7破床   §e"+stat.beds,"§7最终击杀   §b"+stat.finals," ",
            "§e右键村民加入","§f/bw leave §7返回");
    }
    void enterLobby(Player p){
        if(sessions.capture(p))showLobby(p);
    }
    void returnLobby(Player p) {
        Match game=match(p);if(game!=null)game.leave(p,false);
        enterLobby(p);
    }
    void leave(Player p) {
        if(!sessions.in(p)&&!sessions.pending(p)){Ui.say(p,"§7输入 §e/bw §7进入起床战争大厅。");return;}
        var game=match(p);if(game!=null)game.leave(p,false);
        if(sessions.restore(p))Ui.say(p,"§a已返回原世界，背包已恢复。");
    }
    void join(Player p) {
        if(!p.isOnline())return;
        Match other=match(p);
        if(other!=null) {
            if(other.phase==Match.Phase.FINISHED||other.member(p).out)returnLobby(p);
            else {Ui.say(p,"§e你已经在 "+other.map.name()+" 中。");return;}
        }
        Match previous=reserved.get(p.getUniqueId());
        if(previous!=null&&previous.reconnect(p))return;
        Match q=queue();
        if(q==null) {
            String id=freeMap();
            if(id==null){Ui.fail(p,"全部场地都在比赛中，请稍后再试");return;}
            try {q=new Match(this,worlds.maps.get(id));games.add(q);}
            catch(Exception e){getLogger().log(Level.SEVERE,"创建地图失败 "+id,e);Ui.say(p,"§c无法准备场地，请联系管理员。");return;}
            cursor=(rules.rotation.indexOf(id)+1)%rules.rotation.size();
            saveRotation();
        }
        if(!sessions.in(p))enterLobby(p);
        if(!sessions.in(p)||match(p)!=null)return;
        records.player(p);
        if(!q.enqueue(p))Ui.fail(p,"无法加入此队列，请稍后重试");
    }
    private void saveRotation(){
        try {Records.write(getDataFolder().toPath().resolve("rotation.txt"),rules.rotation.get(cursor));}
        catch(Exception e){getLogger().log(Level.WARNING,"地图轮换顺序未能写入",e);}
    }

    private void help(CommandSender sender) {
        Ui.say(sender,"§6§l起床战争  §f4v4v4v4  §8· §7四队，每队 1～4 人");
        sender.sendMessage(Ui.c("§e/bw §7进大厅    §e/bw join §7排队    §e/bw leave §7回原世界"));
        sender.sendMessage(Ui.c("§e/bw lobby §7回大厅   §e/bw rejoin §7重连   §e/bw stats §7查看战绩"));
        sender.sendMessage(Ui.c("§e/bw maps §7轮换地图    §e/bw rates §7产速   §e/bw status §7对局状态"));
        sender.sendMessage(Ui.c("§e/bw base §7设施与维修    §b回城星 §7手持右键回到出生点"));
        sender.sendMessage(Ui.c("§e/bw puzzle §7返回阵亡记忆赛   §e/bw soul §7灵能兑换"));
        if(sender.hasPermission(ADMIN))sender.sendMessage(Ui.c("§6管理  §e/bw next <地图> §7指定下一张   §e/bw start §7缩短倒计时   §e/bw stop <地图> §7终止"));
    }
    private static String interval(int ticks,long speed){return Shop.compact((double)ticks*Rules.UNIT/(20*speed));}
    private static String intervals(int[] ticks,long speed){return String.join(" / ",Arrays.stream(ticks).mapToObj(t->interval(t,speed)).toList());}
    void rates(CommandSender s){
        Ui.say(s,"§f每个资源点 §8· §7按每秒 20 游戏刻折算，满存量后暂停掉落");
        s.sendMessage(Ui.c("§f铁 §e"+Shop.compact(1200.0*rules.multiplier/rules.iron)+"§7/分    §6金 §e"+Shop.compact(1200.0*rules.multiplier/rules.gold)+"§7/分    §8· §7未升级基地"));
        s.sendMessage(Ui.c("§b钻石  §f"+intervals(rules.diamond,rules.speeds[0])+" 秒    §8· §7I / II / III"));
        s.sendMessage(Ui.c("§a绿宝石  §f"+intervals(rules.emerald,rules.emeraldSpeed)+" 秒    §8· §7I / II / III"));
        s.sendMessage(Ui.c("§b基地钻石  §f"+intervals(rules.forgeDiamond,Rules.UNIT)+" 秒    §8· §7熔炉 II / III / IV"));
        s.sendMessage(Ui.c("§7基地铁金 §f"+(rules.split?"内圈 1 格拾取，2 格内同队共享":"普通拾取")+" §8· §7钻石和绿宝石不共享"));
        s.sendMessage(Ui.c("§a基地绿宝石  §f"+intervals(rules.forgeEmerald,rules.emeraldSpeed)+" 秒    §8· §7熔炉 III / IV"));
    }
    @Override public boolean onCommand(CommandSender sender,Command cmd,String label,String[] args){
        String sub=args.length==0?"lobby":args[0].toLowerCase(Locale.ROOT);
        String id=args.length<2?"":String.join("-",Arrays.copyOfRange(args,1,args.length)).toLowerCase(Locale.ROOT);
        if(sub.equals("help")){help(sender);return true;}
        if(sub.equals("maps")){Ui.say(sender,"§e轮换地图 §7· §f"+String.join(" §8/ §f",rules.rotation.stream().map(k->worlds.maps.get(k).name()).toList()));return true;}
        if(sub.equals("rates")){rates(sender);return true;}
        if(sub.equals("status")){
            Match q=queue();
            String next=q==null?freeMap():q.map.id();
            Ui.say(sender,"§f4v4v4v4 §7· 4 人开局，16 人满   §e当前入口 §f"+(next==null?"场地已满":worlds.maps.get(next).name()));
            for(Match m:games)sender.sendMessage(Ui.c("§7"+m.map.name()+" §e"+m.status()+" §f"+m.roster.values().stream().filter(f->!f.left).count()+"/16"));
            return true;
        }
        if(Set.of("start","stop","next").contains(sub)){
            if(!sender.hasPermission(ADMIN)){Ui.say(sender,"§c没有比赛管理权限。");return true;}
            if(sub.equals("next")){
                if(!rules.rotation.contains(id)){Ui.say(sender,"§7可用地图  "+String.join(", ",rules.rotation));return true;}
                if(games.stream().anyMatch(g->g.map.id().equals(id))){Ui.say(sender,"§e该地图已有场次。");return true;}
                cursor=rules.rotation.indexOf(id);saveRotation();
                Ui.say(sender,"§a下一批新建队列使用 "+worlds.maps.get(id).name()+"，当前排队不变。");return true;
            }
            if(sub.equals("start")){
                var wait=games.stream().filter(g->g.phase==Match.Phase.WAITING&&(id.isEmpty()||id.equals(g.map.id()))).findFirst().orElse(null);
                if(wait==null||!wait.startSoon())Ui.say(sender,"§c等候区需至少 4 人，每队至少 1 人。");
                else Ui.say(sender,"§a已缩短开局倒计时。");return true;
            }
            Match m=id.isEmpty()&&sender instanceof Player p?match(p):games.stream().filter(g->id.equals(g.map.id())).findFirst().orElse(null);
            if(m==null&&id.isEmpty()&&games.size()==1)m=games.getFirst();
            if(m==null)Ui.say(sender,"§e请使用 /bw stop <地图> 指定已开启的对局。");
            else {m.abort();Ui.say(sender,"§a已终止 "+m.map.name());}
            return true;
        }
        if(!(sender instanceof Player p)){help(sender);return true;}
        if(p.isDead()||!p.isOnline())return true;
        switch(sub) {
            case "lobby","hub" -> returnLobby(p);
            case "join","play" -> join(p);
            case "leave","exit" -> leave(p);
            case "stats" -> records.stats(p);
            case "puzzle","soul" -> {
                Match g=match(p);
                if(g==null||!g.spirits.allowed(g.member(p))){Ui.say(p,"§7请在无床阵亡后、队伍淘汰前使用。");return true;}
                if(sub.equals("soul"))g.spirits.open(p,g.member(p),false);
                else if(g.spirits.playing(g.member(p)))g.spirits.open(p,g.member(p),true);
                else g.spirits.enter(p,g.member(p));
            }
            case "base" -> {
                Match g=match(p);
                if(g==null||g.phase!=Match.Phase.RUNNING||g.member(p)==null){Ui.say(p,"§7请在对局中使用。");return true;}
                g.bases.info(p,g.member(p));
            }
            case "rejoin" -> {
                var g=reserved.get(p.getUniqueId());
                if(g==null||!g.reconnect(p))Ui.say(p,"§7没有可重连的对局。");
            }
            default -> help(p);
        }
        return true;
    }
    @Override public List<String> onTabComplete(CommandSender sender,Command cmd,String alias,String[] args) {
        boolean admin=sender.hasPermission(ADMIN);
        var ops=new ArrayList<>(List.of("lobby","join","leave","rejoin","maps","status","rates","stats","base","puzzle","soul","help"));
        if(admin)ops.addAll(List.of("next","start","stop"));
        List<String> list=args.length==1?ops:args.length==2&&admin&&List.of("next","stop","start").contains(args[0])?rules.rotation:List.of();
        return list.stream().filter(o->o.startsWith(args[args.length-1].toLowerCase(Locale.ROOT))).toList();
    }
}

