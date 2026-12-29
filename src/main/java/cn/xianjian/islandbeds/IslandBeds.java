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
    Entrance entrance;
    private int cursor,clock;
    boolean shuttingDown;
    @Override public void onEnable(){
        try{
            saveDefaultConfig();
            rules=new Rules(getConfig());
            var configured=getConfig().getStringList("rotation");
            if(!configured.equals(List.of("all"))&&!configured.equals(rules.rotation))
                getLogger().info("已按内置地图清单匹配轮换，共 "+rules.rotation.size()+" 张，保留原 config.yml。");
            worlds=new Worlds(this);
            records=new Records(this);
            sessions=new Sessions(this);
            shop=new Shop(new Catalog(this),records);
            Path state=getDataFolder().toPath().resolve("rotation.txt");
            if(Files.exists(state))cursor=Math.max(0,rules.rotation.indexOf(Files.readString(state).trim()));
            entrance=new Entrance(this);
            getServer().getPluginManager().registerEvents(new Events(this),this);
            getServer().getScheduler().runTaskTimer(this,this::tick,1,1);
            for(Player p:Bukkit.getOnlinePlayers())later(()->arrival(p));
            getLogger().info("IslandBeds ready | host lobby | 4v4v4v4 | "+Rules.MIN+"-"+Rules.CAP+" | "+rules.rotation+" | Fe/Au/D "+rules.multiplier+"x | E "+rules.emeraldMultiplier+"x");
            getLogger().info("Bed kit "+rules.base.repair/20+"s | engineer clear "+rules.base.removeEvery/20+"s, repair "+rules.base.repairEvery/20+"s");
        } catch(Exception e) {
            getLogger().log(Level.SEVERE,"无法启用云岛起床战争，请检查配置和 Paper 版本。",e);
            getServer().getPluginManager().disablePlugin(this);
        }
    }
    @Override public void onDisable() {
        shuttingDown=true;
        for(Match m:List.copyOf(games))m.close();
        if(sessions!=null)for(Player p:List.copyOf(Bukkit.getOnlinePlayers()))if(sessions.in(p))sessions.restore(p);
        if(entrance!=null)entrance.close();
        if(worlds!=null) {
            for(World w:List.copyOf(retiring))worlds.close(w);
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
    private void tick(){
        clock++;
        for(Match m:List.copyOf(games)) {
            try {m.tick();}
            catch(Exception ex){getLogger().log(Level.SEVERE,"对局发生异常，正在安全送回玩家 "+m.map.name(),ex);m.abort();}
        }
        if(clock%4==0)entrance.look();
        if(clock%20!=0)return;
        entrance.refresh();
        for(Player p:Bukkit.getOnlinePlayers()){
            Match m=match(p);
            if(m!=null)m.panel(p);
        }
        if(clock%200==0)for(World w:List.copyOf(retiring)){
            if(w.getPlayers().isEmpty())worlds.close(w);
            if(Bukkit.getWorld(w.getUID())==null)retiring.remove(w);
        }
    }
    Match match(Player p){return current.get(p.getUniqueId());}

    /**
     * Read-only integration point for IslandVoice. Main thread only.
     * Empty is public (including the queue), null means an unresolved transition.
     * A team remains assigned during respawn, the memory game and spectating.
     */
    public String voiceTeam(UUID playerId){
        Match game=current.get(playerId);
        if(game==null||game.phase==Match.Phase.WAITING)return "";
        Fighter member=game.roster.get(playerId);
        if(game.phase==Match.Phase.CLOSED||member==null||member.left||member.offline||member.team==null)
            return null;
        return game.world.getUID()+"/"+member.team.side.name();
    }
    /** Same team identity, with /D only for a final death in a running game.
     * Short respawn timers and the post-game results screen remain team-only. */
    public String voicePresence(UUID playerId){
        String side=voiceTeam(playerId);
        if(side==null||side.isEmpty())return side;
        Match game=current.get(playerId);
        return game.phase==Match.Phase.RUNNING&&game.roster.get(playerId).out?side+"/D":side;
    }
    private void voicePanel(Player p){
        PluginCommand action=Bukkit.getPluginCommand("islandvoice:islandvoice");
        if(action!=null&&action.getPlugin().isEnabled()&&action.getPlugin().getName().equals("IslandVoice")){
            action.execute(p,"islandvoice",new String[0]);
        }else Ui.say(p,"§7服务器未启用独立语音插件 IslandVoice。你仍可正常游玩。");
    }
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
        if(rules.autoLobby&&entrance.lobby()!=null)returnLobby(p);
    }
    void quit(Player p){
        Match match=match(p);
        if(match!=null)match.leave(p,true);
        if(sessions.in(p)){
            sessions.restore(p);
            sessions.disconnected(p);
        }
    }
    private boolean sendTo(Player p,Location point) {
        if(point==null||point.getWorld()==null)return false;
        boolean success=pluginMove(p,point);
        if(!success){Ui.say(p,"§c传送失败，请检查大厅传送权限。");return false;}
        float yaw=Entrance.cardinal(point.getYaw());
        p.setRotation(yaw,0);p.setBodyYaw(yaw);
        p.setFallDistance(0);p.setVelocity(new org.bukkit.util.Vector());
        return true;
    }
    private boolean pluginMove(Player p,Location point){
        if(sessions.in(p)||sessions.pending(p))return sessions.restore(p,point);
        return sessions.warp(p,point);
    }
    void showLobby(Player p) {
        if(!p.isOnline())return;
        var dest=entrance.lobby();
        if(dest==null){sessions.restore(p);return;}
        if(!sendTo(p,dest)&&sessions.in(p))sessions.restore(p);
    }
    void returnLobby(Player p) {
        var dest=entrance.lobby();
        if(dest==null){
            Ui.say(p,"§e大厅点未设置或世界未加载。请联系管理员使用 /bw setlobby。");
            if(match(p)!=null)Ui.say(p,"§7本次未退出，§e/bw leave §7可以退出。");
            return;
        }
        Match game=match(p);if(game!=null)game.leave(p,false);
        if(sendTo(p,dest))Ui.say(p,"§a已返回大厅。");
        else if(sessions.in(p))sessions.restore(p);
    }
    void leave(Player p) {
        var game=match(p);
        if(game!=null&&game.phase==Match.Phase.WAITING){
            game.leave(p,false);Ui.afterLeave(p);return;
        }
        if(!sessions.in(p)&&!sessions.pending(p)){Ui.say(p,"§7输入 §e/bw join §7参加起床战争。");return;}
        if(entrance.lobby()!=null){returnLobby(p);return;}
        // A missing or unloaded lobby must never trap a player in a temporary world.
        if(game!=null)game.leave(p,false);
        if(sessions.restore(p))Ui.say(p,"§e大厅点不可用，已恢复开局前的位置和背包。");
    }
    void join(Player p) {
        if(!p.isOnline())return;
        Match other=match(p);
        if(other!=null) {
            if(other.phase==Match.Phase.FINISHED||other.member(p).out)leave(p);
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
        if(match(p)!=null||sessions.in(p)||sessions.pending(p))return;
        records.player(p);
        if(!q.enqueue(p))Ui.fail(p,"无法加入此队列，请稍后重试");
    }
    private void saveRotation(){
        try {Records.write(getDataFolder().toPath().resolve("rotation.txt"),rules.rotation.get(cursor));}
        catch(Exception e){getLogger().log(Level.WARNING,"地图轮换顺序未能写入",e);}
    }

    private void help(CommandSender sender) {
        Ui.say(sender,"§6§l起床战争  §f4v4v4v4  §8· §7"+Rules.MIN+"～"+Rules.CAP+" 人，最多四队，每队最多 4 人");
        sender.sendMessage(Ui.c("§e/bw join §7排队    §e/bw leave §7排队时原地退出，开局后回大厅"));
        sender.sendMessage(Ui.c("§e/bw §7或 §e/bw lobby §7退出并回大厅   §e/bw rejoin §7重连   §e/bw stats §7查看战绩"));
        sender.sendMessage(Ui.c("§e/bw ready §7准备    §e/bw maps §7轮换地图    §e/bw rates §7产速   §e/bw status §7对局状态"));
        sender.sendMessage(Ui.c("§e/bw base §7设施与维修    §b回城星 §7手持右键回到出生点"));
        sender.sendMessage(Ui.c("§e/bw task §7重开基地任务   §7在自家团队村民处领取任务"));
        sender.sendMessage(Ui.c("§e/bw voice §7语音设置。本队不限距离，无床阵亡后还能与同局阵亡者互听。"));
        sender.sendMessage(Ui.c("§e/bw puzzle §7返回阵亡记忆赛   §e/bw soul §7亡灵交易所"));
        sender.sendMessage(Ui.c("§e/bw duel §7亡灵决斗    §e/bw duel leave §7仅退出决斗"));
        if(sender.hasPermission(ADMIN))sender.sendMessage(Ui.c("§6管理  §e/bw setnpc §7入口    §e/bw setlobby §7大厅点    §e/bw next <地图> §7指定下一张   §e/bw start §7缩短倒计时   §e/bw stop <地图> §7终止"));
    }
    private static String interval(int ticks,long speed){return Shop.compact((double)ticks*Rules.UNIT/(20*speed));}
    private static String intervals(int[] ticks,long speed){return String.join(" / ",Arrays.stream(ticks).mapToObj(t->interval(t,speed)).toList());}
    private static String publicRate(int sites,int quota,int[] periods,long speed){
        String extra=PublicMineCycle.describe(sites,quota);
        String timing=intervals(periods,speed*PublicMineCycle.factor(sites,quota));
        return "§f"+timing+" 秒 §8· §7"+(extra.isEmpty()?"每点各 1 颗":extra);
    }
    void rates(CommandSender s){
        Match m=s instanceof Player p?match(p):null;
        int diamonds=m==null?PublicMineCycle.DIAMONDS:m.map.diamonds().size();
        int emeralds=m==null?PublicMineCycle.EMERALDS:m.map.emeralds().size();
        Ui.say(s,"§f"+(m==null?"标准地图":m.map.name())+" §8· §7I / II / III，矿点满后暂停掉落");
        s.sendMessage(Ui.c("§f铁 §e"+Shop.compact(1200.0*rules.multiplier/rules.iron)+"§7/分    §6金 §e"+Shop.compact(1200.0*rules.multiplier/rules.gold)+"§7/分    §8· §7未升级基地"));
        s.sendMessage(Ui.c("§b钻石  "+publicRate(diamonds,PublicMineCycle.DIAMONDS,rules.diamond,rules.speeds[0])+" §8· §7每岛上限 "+rules.diamondCap));
        s.sendMessage(Ui.c("§a绿宝石  "+publicRate(emeralds,PublicMineCycle.EMERALDS,rules.emerald,rules.emeraldSpeed)));
        if(m==null)s.sendMessage(Ui.c("§7绿宝石单点间隔减半，三点每轮随机选两处。"));
        s.sendMessage(Ui.c("§b基地钻石  §f"+intervals(rules.forgeDiamond,Rules.UNIT)+" 秒    §8· §7熔炉 II / III / IV / V"));
        s.sendMessage(Ui.c("§7基地铁金 §f"+(rules.split?"内圈 1 格拾取，2 格内同队共享":"普通拾取")+" §8· §7钻石和绿宝石不共享"));
        s.sendMessage(Ui.c("§a基地绿宝石  §f"+intervals(rules.forgeEmerald,rules.emeraldSpeed)+" 秒    §8· §7熔炉 III / IV / V"));
    }
    private static final int MAPS_PER_PAGE=5;
    private int pages(){return Math.ceilDiv(rules.rotation.size(),MAPS_PER_PAGE);}
    private void showMaps(CommandSender sender,String input){
        int page=1;
        if(!input.isBlank()){
            try{page=Integer.parseInt(input);}catch(NumberFormatException ignored){page=0;}
        }
        if(page<1||page>pages()){Ui.say(sender,"§e/bw maps <页码> §7· 1～"+pages());return;}
        int first=(page-1)*MAPS_PER_PAGE;
        Ui.say(sender,"§e轮换地图 §f"+rules.rotation.size()+" 张 §8· §7第 "+page+"/"+pages()+" 页");
        for(int i=first;i<Math.min(first+MAPS_PER_PAGE,rules.rotation.size());i++){
            String id=rules.rotation.get(i);
            String suffix=sender.hasPermission(ADMIN)?"  §8"+id:"";
            sender.sendMessage(Ui.c(" §7"+(i+1)+". §f"+worlds.maps.get(id).name()+suffix));
        }
        if(pages()>1){
            var links=Ui.c(" ");
            if(page>1)links=links.append(Ui.link("上一页","/bw maps "+(page-1),"上一页地图")).append(Ui.c("  "));
            if(page<pages())links=links.append(Ui.link("下一页","/bw maps "+(page+1),"下一页地图"));
            sender.sendMessage(links);
        }
    }
    @Override public boolean onCommand(CommandSender sender,Command cmd,String label,String[] args){
        String sub=args.length==0?"lobby":args[0].toLowerCase(Locale.ROOT);
        String argument=args.length<2?"":String.join("-",Arrays.copyOfRange(args,1,args.length)).toLowerCase(Locale.ROOT);
        String id=switch(sub){case "next","start","stop" -> Field.resolve(argument);default -> argument;};
        if(sub.equals("help")){help(sender);return true;}
        if(sub.equals("maps")){showMaps(sender,id);return true;}
        if(sub.equals("rates")){rates(sender);return true;}
        if(sub.equals("status")){
            Match q=queue();
            String next=q==null?freeMap():q.map.id();
            Ui.say(sender,"§f4v4v4v4 §7· 2～4 人可全员准备，4 人起倒计时，"+Rules.CAP+" 人满   §e当前入口 §f"+(next==null?"场地已满":worlds.maps.get(next).name()));
            for(Match m:games)sender.sendMessage(Ui.c("§7"+m.map.name()+" §e"+m.status()+" §f"+m.roster.values().stream().filter(f->!f.left).count()+"/16"));
            return true;
        }
        if(Set.of("setnpc","setlobby","admin").contains(sub)){
            if(!sender.hasPermission(ADMIN)){Ui.say(sender,"§c没有比赛管理权限。");return true;}
            if(sub.equals("admin")){
                if(args.length!=3||!Set.of("npc","lobby").contains(args[1])){
                    Ui.say(sender,"§e/bw admin <npc|lobby> <set|show|remove>");return true;
                }
                entrance.command(sender,args[1],args[2]);
            }else entrance.command(sender,sub.substring(3),"set");
            return true;
        }
        if(Set.of("start","stop","next").contains(sub)){
            if(!sender.hasPermission(ADMIN)){Ui.say(sender,"§c没有比赛管理权限。");return true;}
            if(sub.equals("next")){
                if(!rules.rotation.contains(id)){Ui.say(sender,"§e/bw next <中文名或地图 ID> §7· /bw maps 查看轮换地图");return true;}
                if(games.stream().anyMatch(g->g.map.id().equals(id))){Ui.say(sender,"§e该地图已有场次。");return true;}
                cursor=rules.rotation.indexOf(id);saveRotation();
                Ui.say(sender,"§a下一批新建队列使用 "+worlds.maps.get(id).name()+"，当前排队不变。");return true;
            }
            if(sub.equals("start")){
                var wait=games.stream().filter(g->g.phase==Match.Phase.WAITING&&(id.isEmpty()||id.equals(g.map.id()))).findFirst().orElse(null);
                if(wait==null||!wait.startSoon())Ui.say(sender,"§c需 4 人才能缩短倒计时，2～3 人请全员准备。");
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
        if(sub.equals("lobby")&&id.equals("idle")){
            // A return link offered after unqueuing must never forfeit a subsequent round.
            if(match(p)!=null)Ui.say(p,"§7这条返回操作已失效，请使用当前按钮或 /bw lobby。");
            else returnLobby(p);
            return true;
        }
        if(sub.equals("unqueue")||args.length>1&&Set.of("ready","lobby").contains(sub)){
            var g=match(p);
            if(g==null||g.phase!=Match.Phase.WAITING||!g.member(p).ticket.toString().equals(id)){
                Ui.say(p,"§7这条排队操作已失效，请使用当前按钮。");return true;
            }
        }
        switch(sub) {
            case "lobby","hub" -> returnLobby(p);
            case "unqueue" -> leave(p);
            case "join","play" -> join(p);
            case "leave","exit" -> leave(p);
            case "stats" -> records.stats(p);
            case "voice" -> voicePanel(p);
            case "ready" -> {
                var m=match(p);
                if(m==null||m.phase!=Match.Phase.WAITING)Ui.say(p,"§7请先用 /bw join 进入等候区。");
                else m.toggleReady(p);
            }
            case "duel" -> {
                Match g=match(p);
                if(g==null)Ui.say(p,"§7无床阵亡后才能参加圆环决斗。");
                else g.spirits.duels.invites.command(p,args);
            }
            case "puzzle","soul" -> {
                Match g=match(p);
                if(g==null||!g.spirits.allowed(g.member(p))){Ui.say(p,"§7请在无床阵亡后、队伍淘汰前使用。");return true;}
                if(sub.equals("soul"))g.spirits.open(p,g.member(p),false);
                else if(g.spirits.playing(g.member(p)))g.spirits.open(p,g.member(p),true);
                else g.spirits.enter(p,g.member(p));
            }
            case "task" -> {
                Match g=match(p);
                if(g==null||!g.canPlay(g.member(p)))Ui.say(p,"§7存活的参赛玩家可以在己方主岛做任务。");
                else g.tasks.resume(p);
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
        var ops=new ArrayList<>(List.of("lobby","join","leave","ready","voice","rejoin","maps","status","rates","stats","base","task","puzzle","soul","duel","help"));
        if(admin)ops.addAll(List.of("setnpc","setlobby","admin","next","start","stop"));
        if(sender.hasPermission(ADMIN)&&args.length>1&&args[0].equals("admin")){
            var options=args.length==2?List.of("npc","lobby"):args.length==3?List.of("set","show","remove"):List.<String>of();
            return options.stream().filter(o->o.startsWith(args[args.length-1].toLowerCase(Locale.ROOT))).toList();
        }
        if(args.length==2&&args[0].equalsIgnoreCase("maps"))
            return java.util.stream.IntStream.rangeClosed(1,pages()).mapToObj(Integer::toString).filter(s->s.startsWith(args[1])).toList();
        List<String> list=args.length==1?ops:args.length==2&&admin&&List.of("next","stop","start").contains(args[0])?rules.rotation:List.of();
        return list.stream().filter(o->o.startsWith(args[args.length-1].toLowerCase(Locale.ROOT))).toList();
    }
}

