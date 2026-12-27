package cn.xianjian.islandbeds;

import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.entity.*;
import org.bukkit.inventory.*;
import org.bukkit.potion.*;
import java.util.*;
import java.util.function.Consumer;
import java.util.logging.Level;

final class Match {
    enum Phase { WAITING, RUNNING, FINISHED, CLOSED }
    final IslandBeds plugin;
    final Rules rules;
    final Field map;
    final World world;
    final Map<UUID,Fighter> roster=new LinkedHashMap<>();
    final EnumMap<Side,Squad> teams=new EnumMap<>(Side.class);
    final Powers powers;
    private Resources resources;
    private int countdown=-1,emptyTicks,finishTicks,stage;
    int age;
    Phase phase=Phase.WAITING;
    boolean ready;
    Match(IslandBeds plugin,Field map)throws Exception {
        this.plugin=plugin;this.rules=plugin.rules;this.map=map;
        for(var base:map.bases())teams.put(base.color(),new Squad(base));
        world=plugin.worlds.arena(map);
        powers=new Powers(this);
        plugin.worlds.prepare(world,map).whenComplete((ok,error)->plugin.later(()->{
            if(phase==Phase.CLOSED)return;
            if(error!=null) {
                plugin.getLogger().log(Level.SEVERE,"地图加载失败 "+map.name(),error);abort();return;
            }
            ready=true;
            for(Fighter f:List.copyOf(roster.values())){
                Player p=f.online();if(p!=null)toCage(p);
            }
            plugin.getLogger().info("地图就绪 "+map.name()+" · 已校准 4 个基地和 6 个公共资源点");
        }));
    }
    Fighter member(Player p){return p==null?null:roster.get(p.getUniqueId());}
    boolean canPlay(Fighter f){return phase==Phase.RUNNING && f!=null && f.alive();}
    boolean canJoin(){return phase==Phase.WAITING&&roster.size()<Rules.CAP;}
    int countdownForGate(){return countdown;}
    void forPlayers(Consumer<Player> action){
        for(Fighter f:List.copyOf(roster.values())){
            Player p=f.online();if(p!=null&&plugin.current.get(f.id)==this)action.accept(p);
        }
    }
    void say(String s){forPlayers(p->Ui.say(p,s));}
    void teamMessage(Squad t,String s){forPlayers(p->{if(member(p).team==t)Ui.say(p,s);});}
    int remaining(Squad t){int count=0;for(Fighter f:roster.values())if(f.team==t&&f.remains())count++;return count;}
    String status(){
        return switch(phase) {
            case WAITING -> !ready?"准备地图":countdown<0?"等待玩家":Rules.time(countdown)+" 后开局";
            case RUNNING -> "比赛中 "+Rules.time(age);
            case FINISHED -> "结算中";
            case CLOSED -> "已结束";
        };
    }
    boolean enqueue(Player p) {
        if(!canJoin() || roster.containsKey(p.getUniqueId()))return false;
        Fighter f=new Fighter(p,rules.bridgeDefault);
        BitSet occupied=new BitSet(Rules.CAP);
        for(var other:roster.values())occupied.set(other.waitingSlot);
        f.waitingSlot=occupied.nextClearBit(0);
        roster.put(f.id,f);plugin.current.put(f.id,this);
        if(ready)toCage(p);else Ui.bar(p,"§f正在准备 §e"+map.name()+" §7…");
        say("§e"+p.getName()+" §7加入了 §f"+map.name()+"   §a"+roster.size()+"§7/16");
        refreshCountdown();
        panel(p);return true;
    }
    private void toCage(Player p) {
        Sessions.clean(p,GameMode.ADVENTURE,false);
        if(!plugin.sessions.warp(p,map.waiting(world,member(p).waitingSlot))){plugin.returnLobby(p);return;}
        Ui.bar(p,"");
        p.getInventory().setItem(8,IslandBeds.backItem());
        Ui.title(p,"§e"+map.name(),"§f4v4v4v4 §8· §7满 4 人开始倒计时",32);
        Ui.sound(p,Sound.BLOCK_NOTE_BLOCK_PLING,1.3f);
    }
    private void refreshCountdown(){
        if(phase!=Phase.WAITING)return;
        int n=roster.size();
        if(n<Rules.MIN){
            if(countdown>=0)say("§e未满 4 人，已取消倒计时。");
            countdown=-1;
        } else if(countdown<0){
            countdown=rules.waitSeconds*20;
            say("§a四队已齐，§f"+rules.waitSeconds+" 秒后开始。");
        }
        if(n==Rules.CAP)countdown=Math.min(countdown,rules.fullSeconds*20);
    }
    boolean startSoon(){
        if(phase!=Phase.WAITING||roster.size()<Rules.MIN)return false;
        countdown=Math.min(countdown<0?60:countdown,60);return true;
    }
    void tick(){
        if(phase==Phase.CLOSED)return;
        if(phase==Phase.FINISHED){if(--finishTicks<=0)close();return;}
        if(phase==Phase.WAITING) {
            if(roster.isEmpty()){if(++emptyTicks>=400 && ready)close();return;}
            emptyTicks=0;
            if(!ready)return;
            if(countdown>0 && countdown%20==0){
                int s=countdown/20;
                if(s<=5||s%10==0)forPlayers(p->{
                    if(s<=5)Ui.title(p,"§e§l"+s,"§f保护床，摧毁其他队伍的床",12);
                    Ui.sound(p,Sound.BLOCK_NOTE_BLOCK_HAT,s<=5?1.75f:1f);
                });
            }
            if(countdown>0&&--countdown==0)start();
            return;
        }
        age++;
        if(stage<rules.events.length && age>=rules.events[stage]){stageEvent(stage++);if(phase!=Phase.RUNNING)return;}
        resources.tick();
        powers.tick();
        for(Fighter f:List.copyOf(roster.values())) {
            if(phase!=Phase.RUNNING)return;
            if(f.left||f.out)continue;
            if(f.offline){
                if(age>=f.lease)expire(f);
                continue;
            }
            Player p=f.online();if(p==null)continue;
            if(f.reborn>=0){
                int left=f.reborn-age;
                if(left<=0)spawn(p,f,false);
                else if(left%20==0) {
                    Ui.title(p,"§c阵亡","§e"+left/20+" §f秒后重生",19);
                    Ui.sound(p,Sound.BLOCK_NOTE_BLOCK_HAT,1f);
                }
                continue;
            }
            Location at=p.getLocation();
            if(at.getY()<map.voidY()){death(f,null,false,"坠入虚空");continue;}
            if(age%5==0){
                if(age>=rules.events[5]&&!world.getWorldBorder().isInside(at)) {
                    if(age%20==0)p.damage(3);
                    if(!canPlay(f))continue;
                }
                detectTraps(f,p,at);
                if(f.hidden&&!p.hasPotionEffect(PotionEffectType.INVISIBILITY))Gear.disguise(this,f,true);
            }
            if(age%20==0){
                if(f.team.heal>0&&f.team.base.near(at))p.addPotionEffect(new PotionEffect(PotionEffectType.REGENERATION,80,0,true,false,true));
                if(f.hidden)Gear.disguise(this,f,false);
                if(f.track!=null)track(p,f,false);
                if(age%40==0)Gear.refresh(p,f);
            }
        }
    }
    private void start(){
        if(phase!=Phase.WAITING || !ready)return;
        for(var f:List.copyOf(roster.values()))if(f.online()==null||plugin.current.get(f.id)!=this){
            roster.remove(f.id);plugin.current.remove(f.id,this);
        }
        if(roster.size()<Rules.MIN){refreshCountdown();return;}
        var draw=Rules.distribute(roster.keySet(),java.util.concurrent.ThreadLocalRandom.current());
        int[] count=new int[Rules.SIDES];
        draw.forEach((id,i)->{
            Fighter f=roster.get(id);
            f.team=teams.get(Side.values()[i]);
            f.spawnSlot=count[i]++;
        });
        phase=Phase.RUNNING;age=0;
        for(Squad t:teams.values()) {
            vendor(t.base.items(),t,"items","§6§l物品商店");
            vendor(t.base.upgrades(),t,"upgrades","§b§l团队升级");
        }
        resources=new Resources(this);
        for(var f:roster.values()){
            var p=f.online();
            if(p==null)continue;
            var panel=plugin.sessions.panel(p);panel.clearTeams();
            for(var other:roster.values())panel.assign(other.team.side,other.name);
            spawn(p,f,true);
            Ui.say(p,"§e"+map.name()+" §8· §f守住己方床，破坏敌方床并淘汰敌队。");
            Ui.say(p,"§7身后领取铁金，右键商人购物。聊天默认发给队友，前缀 §f! §7发全场。");
            Ui.say(p,"§7手持羊毛 §e左键切换快速搭路§7。开启后右键沿所点的面铺至多 §f"+(rules.bridgeExtra+1)+" §7格，只扣 1 块。");
        }
        plugin.worlds.removeCage(world,map);
        forPlayers(this::panel);
        plugin.getLogger().info("开局 "+map.name()+" · "+roster.size()+" 人 · "+teams.values().stream().map(this::remaining).toList());
    }
    private void vendor(Field.Point where,Squad t,String kind,String label) {
        var at=where.facing(world,t.base.spawn());
        Ui.npc(at,kind);
        Ui.label(at.clone().add(0,2.10,0),label+"\n§f右键购买");
    }
    private void spawn(Player p,Fighter f,boolean first) {
        f.beginLife(age);
        Sessions.clean(p,GameMode.SURVIVAL,rules.fast);
        var pos=f.team.base.start(world,f.spawnSlot);
        if(!plugin.sessions.warp(p,pos))throw new IllegalStateException("无法传送到出生点 "+p.getName());
        Gear.kit(p,f);p.setCompassTarget(f.team.base.foot().at(world));
        if(first)Ui.title(p,f.team.side.name,"§f守床 · 收集资源 · 淘汰敌队",40);
        else Ui.title(p,"§a已重生","§f短暂保护，攻击后解除",20);
        Ui.sound(p,first?Sound.BLOCK_BEACON_ACTIVATE:Sound.ENTITY_PLAYER_LEVELUP,1.35f);
    }
    private void stageEvent(int i) {
        if(i==6){
            var live=teams.values().stream().filter(t->remaining(t)>0).sorted(Comparator.comparingInt(this::remaining).reversed()).toList();
            Squad win=live.size()>0 && (live.size()==1||remaining(live.get(0))>remaining(live.get(1)))?live.getFirst():null;
            finish(win);return;
        }
        if(i==4){
            for(var t:teams.values())if(t.bed)destroy(t,null);
            say("§c所有床都已消失，接下来阵亡将无法重生。");
            forPlayers(p->Ui.title(p,"§c全场拆床","§f最后存活的队伍获胜",50));
            evaluate();return;
        }
        if(i==5){
            long sec=Math.max(1,(rules.events[6]-rules.events[5])/20-10);
            var border=world.getWorldBorder();
            border.setSize(2*map.limit()+1);
            border.changeSize(18,sec*20);
            say("§c边界开始收缩，尽快前往中央岛。");
            forPlayers(p->Ui.title(p,"§6决胜阶段","§f边界开始向中心收缩",48));
        }else say("§e"+Rules.STAGES[i]+" §f已生效，资源点产量提升！");
        forPlayers(p->Ui.sound(p,Sound.BLOCK_NOTE_BLOCK_CHIME,1.25f));
    }

    private void detectTraps(Fighter f,Player p,Location at){
        if(age<f.milkUntil)return;
        for(Squad t:teams.values()){
            if(t==f.team||t.eliminated||t.traps.isEmpty()||age<t.alarmUntil||!t.base.near(at))continue;
            Squad.Trap trap=t.traps.removeFirst(); t.alarmUntil=age+600;
            switch(trap) {
                case DARK -> {
                    effect(p,PotionEffectType.BLINDNESS,8,0);effect(p,PotionEffectType.SLOWNESS,8,0);
                }
                case FATIGUE -> effect(p,PotionEffectType.MINING_FATIGUE,10,0);
                case ALARM -> {
                    Gear.reveal(this,f);effect(p,PotionEffectType.GLOWING,10,0);
                }
                case AID -> {
                    for(var ally:roster.values()) {
                        Player to=ally.online();
                        if(ally.alive()&&ally.team==t&&to!=null&&t.base.near(to.getLocation())){
                            effect(to,PotionEffectType.SPEED,15,0);effect(to,PotionEffectType.JUMP_BOOST,15,1);
                        }
                    }
                }
            }
            forPlayers(to->{
                if(member(to).team==t){
                    Ui.title(to,"§c基地遇袭",f.display()+" §f触发了"+trap.title,36);
                    Ui.sound(to,Sound.BLOCK_BELL_USE,1f);
                }
            });
            Ui.bar(p,"§c你触发了"+t.side.name+"§c的"+trap.title);break;
        }
    }
    static void effect(Player p,PotionEffectType type,int seconds,int level) {
        p.addPotionEffect(new PotionEffect(type,seconds*20,level,false,false,true));
    }
    void track(Player p,Fighter f,boolean next){
        if(Gear.taggedSlot(p,"tracker")<0){f.track=null;return;}
        List<Side> options=teams.values().stream().filter(t->t!=f.team&&remaining(t)>0).map(t->t.side).toList();
        if(options.isEmpty())return;
        if(next || f.track==null || !options.contains(f.track))f.track=options.get((options.indexOf(f.track)+1)%options.size());
        Player target=null;double best=Double.MAX_VALUE;
        for(Fighter enemy:roster.values()){
            if(!enemy.alive()||enemy.team.side!=f.track)continue;
            Player to=enemy.online();
            if(to==null||to.getWorld()!=world||to.hasPotionEffect(PotionEffectType.INVISIBILITY))continue;
            double d=to.getLocation().distanceSquared(p.getLocation());
            if(d<best){target=to;best=d;}
        }
        if(target!=null)p.setCompassTarget(target.getLocation());
        if(next||Ui.kind(p.getInventory().getItemInMainHand()).equals("tracker"))
            Ui.bar(p,(target==null?f.track.name+" §7暂无可追踪目标":f.track.name+" §f"+target.getName()+" §e"+Math.round(Math.sqrt(best))+" 格")+" §8· §7右键切换");
    }
    Squad bedAt(Block b){for(Squad t:teams.values())if(t.bed&&t.base.bed(b))return t;return null;}
    void destroy(Squad t,Fighter breaker){
        if(!t.bed||phase!=Phase.RUNNING)return;
        if(breaker!=null && (!canPlay(breaker)||breaker.team==t))return;
        t.bed=false;
        t.base.foot().block(world).setType(Material.AIR,false);
        t.base.head().block(world).setType(Material.AIR,false);
        if(breaker!=null){
            breaker.beds++;
            say("§c✦ §f"+t.side.name+"§f的床被 "+breaker.display()+" §f摧毁！");
            forPlayers(p->{
                if(member(p).team==t){
                    Ui.title(p,"§c床已被摧毁","§f下次阵亡将被淘汰",55);
                    Ui.sound(p,Sound.ENTITY_WITHER_DEATH,.85f);
                }else Ui.sound(p,Sound.ENTITY_ENDER_DRAGON_GROWL,1.6f);
            });
        }
        // A respawn earned before a break is honoured. A disconnected seat is released.
        for(var f:roster.values())if(f.team==t && f.offline && f.remains())dropSeat(f);
        if(breaker!=null)evaluate();
    }
    boolean openVault(Player p,Fighter f,Block target) {
        if(!canPlay(f))return false;
        for(Squad t:teams.values()){
            if(t.base.ender().same(target)){p.openInventory(f.ender);Ui.sound(p,Sound.BLOCK_ENDER_CHEST_OPEN,1f);return true;}
            if(t.base.chest().same(target)){
                if(f.team!=t&&!t.eliminated)Ui.fail(p,"敌队尚未淘汰，不能打开该队伍箱");
                else {p.openInventory(t.chest);Ui.sound(p,Sound.BLOCK_CHEST_OPEN,1f);}
                return true;
            }
        }
        return false;
    }
    void hit(Fighter victim,Fighter enemy) {
        if(enemy==null||victim==enemy||enemy.team==victim.team)return;
        victim.lastHit=age;victim.attacker=enemy.id;
        if(enemy.alive()){
            enemy.shieldUntil=0;
            if(enemy.hidden)Gear.reveal(this,enemy);
        }
        if(victim.hidden)Gear.reveal(this,victim);
    }
    private Fighter credit(Fighter dead,Fighter direct){
        Fighter f=direct;
        if((f==null||f==dead)&&dead.attacker!=null&&age-dead.lastHit<=200)f=roster.get(dead.attacker);
        return f==null||f.team==dead.team||f.left?null:f;
    }
    private void loot(Fighter dead,Player victim,Fighter killer,boolean last){
        if(victim==null)return;
        Player to=killer!=null&&killer.alive()?killer.online():null;
        Inventory chest=dead.team.chest;
        for(Material m:Gear.MONEY){
            int n=Gear.count(victim,m);
            if(last) {
                for(ItemStack i:dead.ender.getContents())if(!Ui.empty(i)&&i.getType()==m)n+=i.getAmount();
                dead.ender.remove(m);
            }
            if(n==0)continue;
            if(to!=null)to.sendMessage(Ui.c("§a+ "+n+" "+Gear.unit(m)));
            while(n>0){
                var s=new ItemStack(m,Math.min(n,64));n-=s.getAmount();
                if(to!=null)Gear.give(to,s);
                else if(last)chest.addItem(s).values().forEach(left->Gear.drop(dead.team.base.forge().at(world),left));
                else if(victim.getLocation().getY()>=map.voidY())Gear.drop(victim.getLocation(),s);
            }
        }
    }
    void death(Fighter f,Fighter by,boolean forfeit,String cause) {
        if(!canPlay(f))return;
        Player p=f.online();Fighter killer=credit(f,by);
        boolean last=forfeit||!f.team.bed;
        if(p!=null){p.closeInventory();if(f.hidden)Gear.reveal(this,f);}
        f.deaths++;f.out=last;f.reborn=last?-1:age+rules.respawn;
        f.downgrade();
        if(killer!=null){
            if(last)killer.finals++;else killer.kills++;
            if(killer.online()!=null)Ui.sound(killer.online(),Sound.ENTITY_PLAYER_LEVELUP,1.7f);
        }
        say(f.display()+" §7"+(killer!=null?"被 "+killer.display()+" §7击败":cause)+(last?"  §b§l最终击杀":""));
        loot(f,p,killer,last);
        if(p!=null){
            powers.ownerDied(f);
            Location here=p.getLocation();
            Sessions.clean(p,GameMode.SPECTATOR,false);
            Location safe=(here.getY()<map.voidY()+3||!map.inBounds(here))?f.team.base.start(world).add(0,2,0):here;
            plugin.sessions.warp(p,safe);
            if(last){
                Ui.title(p,"§c你已被淘汰","§f旁观比赛  §8· §e/bw lobby §f回大厅",55);
                Ui.say(p,"§7可旁观队友，也可以使用 §f/bw join §7加入下一场。");
            }else Ui.title(p,"§c阵亡","§e"+(rules.respawn/20)+" §f秒后重生",18);
        }
        evaluate();
    }
    private void evaluate() {
        if(phase!=Phase.RUNNING)return;
        int alive=0;Squad last=null;
        for(Squad t:teams.values()){
            if(remaining(t)>0){last=t;alive++;continue;}
            if(!t.eliminated){
                t.eliminated=true;if(t.bed)destroy(t,null);
                say(t.side.name+" §7已全员淘汰。");
            }
        }
        if(alive<=1)finish(last);
    }
    private void record(Fighter f,boolean win) {
        if(f.scored||f.team==null)return;f.scored=true;
        var profile=plugin.records.get(f.id);
        profile.games++;if(win){profile.wins++;profile.streak++;profile.best=Math.max(profile.best,profile.streak);}
        else profile.streak=0;
        profile.kills+=f.kills;profile.finals+=f.finals;profile.beds+=f.beds;profile.deaths+=f.deaths;
        plugin.records.save(f.id);
    }
    private void finish(Squad winner) {
        if(phase!=Phase.RUNNING)return;
        phase=Phase.FINISHED;finishTicks=rules.finish;
        if(resources!=null)resources.clear();
        powers.clear();
        String result=winner==null?"§e平局":winner.side.name+" §f获胜";
        var best=roster.values().stream().max(Comparator.comparingInt(f->f.finals*4+f.beds*3+f.kills)).orElse(null);
        for(Fighter f:roster.values()){
            plugin.reserved.remove(f.id,this);
            record(f,f.team==winner&&!f.left&&!f.offline);
        }
        forPlayers(p->{
            Fighter f=member(p);
            boolean won=f.team==winner;
            p.closeInventory();
            Ui.title(p,won?"§6§l胜利":result,"§f破床 "+f.beds+"    §b最终击杀 "+f.finals+"    §7击杀 "+f.kills,95);
            Ui.sound(p,won?Sound.UI_TOAST_CHALLENGE_COMPLETE:Sound.BLOCK_NOTE_BLOCK_CHIME,1f);
            Ui.say(p,result+"  §8· §7"+map.name()+"   "+Rules.time(age));
            if(best!=null)Ui.say(p,"§e本场之星 "+best.display()+" §7· 破床 "+best.beds+" / 最终击杀 "+best.finals+" / 击杀 "+best.kills);
            Ui.say(p,"§f"+finishTicks/20+" 秒后返回大厅。");
        });
    }

    void leave(Player p,boolean disconnect){
        Fighter f=member(p);if(f==null||f.left)return;
        plugin.current.remove(f.id,this);
        if(phase==Phase.WAITING){
            roster.remove(f.id);refreshCountdown();
            say("§7"+f.name+" 离开了队列   §f"+roster.size()+"§7/16");
            return;
        }
        if(phase==Phase.RUNNING&&f.remains()){
            if(disconnect&&f.team.bed){
                if(f.alive())death(f,null,false,"掉线");
                if(phase==Phase.RUNNING&&f.remains()){
                    f.offline=true;f.lease=age+rules.rejoin;
                    plugin.reserved.put(f.id,this);
                    teamMessage(f.team,f.display()+" §7已掉线，保留位置 "+rules.rejoin/20+" 秒。");
                    return;
                }
            } else if(f.alive())death(f,null,true,"离开了战场");
        }
        f.left=true;f.out=true;
        plugin.reserved.remove(f.id,this);
        if(phase==Phase.RUNNING){record(f,false);evaluate();}
    }
    private void dropSeat(Fighter f) {
        f.left=true;f.out=true;plugin.reserved.remove(f.id,this);
        record(f,false);
    }
    private void expire(Fighter f){dropSeat(f);say(f.display()+" §7重连超时。");evaluate();}
    boolean reconnect(Player p) {
        Fighter f=member(p);
        if(phase!=Phase.RUNNING||f==null||!f.offline||!f.remains()||age>=f.lease||!f.team.bed)return false;
        if(!plugin.sessions.capture(p))return false;
        plugin.reserved.remove(f.id,this);plugin.current.put(f.id,this);f.offline=false;
        Ui.Panel panel=plugin.sessions.panel(p);panel.clearTeams();
        for(var other:roster.values())panel.assign(other.team.side,other.name);
        if(f.reborn<=age)spawn(p,f,false);
        else {
            Sessions.clean(p,GameMode.SPECTATOR,false);
            plugin.sessions.warp(p,f.team.base.start(world).add(0,2,0));
        }
        teamMessage(f.team,f.display()+" §a已重新连接。");return true;
    }
    void panel(Player p){
        Fighter f=member(p);if(f==null||!plugin.sessions.in(p))return;
        var view=plugin.sessions.panel(p);
        if(phase==Phase.WAITING){
            String state=!ready?"§7正在加载地图":countdown<0?"§e还差 "+(Rules.MIN-roster.size())+" 人开局":"§a将在 "+Rules.time(countdown)+" 后开始";
            view.draw(p,"§8──────────────","§7地图   §f"+map.name(),"§7人数   §e"+roster.size()+" §8/ §f16"," ",
                "§f四支队伍 · 每队最多 4 人",state,"","§7右键红床返回大厅","§8──────────────");
            if(countdown>=0&&ready){p.setLevel((countdown+19)/20);p.setExp(Math.min(.99f,countdown/(20f*rules.waitSeconds)));}
            else{p.setLevel(0);p.setExp(0);}
            return;
        }
        if(f.team==null||phase==Phase.CLOSED)return;
        String[] line=new String[4];int i=0;
        for(Squad t:teams.values()) {
            String mark=t.eliminated?"§c✕":t.bed?"§a✔":"§f"+remaining(t)+" 人";
            line[i++]=t.side.name+"  "+mark+(f.team==t?"  §7◀ 你":"");
        }
        String soon=phase==Phase.FINISHED?"§e返回大厅  "+Rules.time(finishTicks):
            "§f"+Rules.STAGES[Math.min(stage,6)]+"  §e"+Rules.time(rules.events[Math.min(stage,6)]-age);
        String bridge=canPlay(f)&&Gear.wool(p.getInventory().getItemInMainHand().getType())?f.bridgeState():" ";
        view.draw(p,"§7"+map.name()+"   §f"+Rules.time(age)," ",soon,"§8─────────────",
            line[0],line[1],line[2],line[3],"§8─────────────",
            "§7击杀     §f"+f.kills,"§7最终击杀 §b"+f.finals,"§7破床     §c"+f.beds,bridge,
            f.out?"§e旁观中  §7/bw lobby":!f.team.bed?"§c无床 · 无法重生":"§a床仍在 · 可重生");
    }
    void abort(){
        if(phase==Phase.CLOSED)return;
        say("§e本场对局已取消，返回大厅。");close();
    }
    void close(){
        if(phase==Phase.CLOSED)return;
        phase=Phase.CLOSED;
        if(resources!=null)resources.clear();powers.clear();
        for(var f:roster.values()){
            plugin.reserved.remove(f.id,this);
            if(!plugin.current.remove(f.id,this))continue;
            Player p=f.online();
            if(p!=null&&plugin.sessions.in(p)){
                if(plugin.shuttingDown)plugin.sessions.restore(p);else plugin.showLobby(p);
            }
        }
        plugin.games.remove(this);
        for(var p:List.copyOf(world.getPlayers())){
            if(plugin.sessions.in(p))plugin.sessions.restore(p);else plugin.sessions.warp(p,Sessions.fallback());
        }
        plugin.retire(world);
    }
}
