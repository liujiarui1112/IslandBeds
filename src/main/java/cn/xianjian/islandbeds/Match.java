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
    final Worlds.Layout layout;
    final World world;
    final Map<UUID,Fighter> roster=new LinkedHashMap<>();
    final EnumMap<Side,Squad> teams=new EnumMap<>(Side.class);
    final Powers powers;
    final FunItems fun;
    final Bases bases;
    final BaseTasks tasks;
    final SpiritGames spirits;
    private Resources resources;
    private WorldBorder battleBorder;
    private int countdown=-1,emptyTicks,finishTicks,stage;
    private TeamDraft<UUID> draft;
    private int sizeFactor=SizeLearning.ONE;
    private final Set<UUID> withdrawn=new HashSet<>();
    int age;
    volatile Phase phase=Phase.WAITING;
    boolean ready;
    Match(IslandBeds plugin,Field map)throws Exception {
        this.plugin=plugin;this.rules=plugin.rules;this.map=map;
        for(var base:map.bases())teams.put(base.color(),new Squad(base,rules.base));
        layout=plugin.worlds.load(map);
        world=plugin.worlds.arena(map,layout);
        fun=new FunItems(this);
        powers=new Powers(this);
        bases=new Bases(this);
        tasks=new BaseTasks(this);
        spirits=new SpiritGames(this);
        plugin.worlds.prepare(world,map,layout).whenComplete((ok,error)->plugin.later(()->{
            if(phase==Phase.CLOSED)return;
            if(error!=null) {
                plugin.getLogger().log(Level.SEVERE,"地图加载失败 "+map.name(),error);abort();return;
            }
            for(var base:map.bases())for(int i=0;i<4;i++)SpiritRoom.build(this,base,i);
            spirits.duels.arena.build();
            ready=true;
            forPlayers(p->{Ui.bar(p,"");panel(p);});
            plugin.getLogger().info("地图就绪 "+map.name()+" · 4 个基地、"+map.diamonds().size()+" 个钻石点、"+
                    map.emeralds().size()+" 个绿宝石点、16 个记忆赛场地、1 个共享决斗圆环");
        }));
    }
    Fighter member(Player p){return p==null?null:roster.get(p.getUniqueId());}
    boolean canPlay(Fighter f){return phase==Phase.RUNNING && f!=null && f.alive();}
    boolean canJoin(){return phase==Phase.WAITING&&roster.size()<Rules.CAP;}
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
            case WAITING -> !ready?"准备地图":countdown<0?(Rules.manual(roster.size())?"准备 "+votes()+"/"+roster.size():"等待玩家"):Rules.time(countdown)+" 后开局";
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
        // Waiting players stay in their host world with their original inventory.
        // The inventory snapshot is taken only when the match actually starts.
        f.beginWait(p);
        say("§e"+p.getName()+" §7加入了 §f"+map.name()+"   §a"+roster.size()+"§7/16");
        refreshCountdown();
        return true;
    }
    private int votes(){
        int n=0;for(var f:roster.values())if(f.prepared)n++;return n;
    }
    private void waitingControls(){
        boolean manual=Rules.manual(roster.size());
        forPlayers(p->{
            Fighter f=member(p);
            var line=Ui.c("§a起床战争  ");
            if(manual)line=line.append(Ui.link(f.prepared?"取消准备":"立即开始","/bw ready "+f.ticket,
                f.prepared?"取消自己的准备":"点击准备，全员同意后提前开局")).append(Ui.c("  "));
            p.sendMessage(line.append(Ui.link("退出游戏","/bw unqueue "+f.ticket,"只取消本次排队，留在当前位置"))
                .append(Ui.c("  ")).append(Ui.link("返回大厅","/bw lobby "+f.ticket,"退出队列并传送到大厅点")));
            panel(p);
        });
    }
    void toggleReady(Player p){
        Fighter f=member(p);
        if(phase!=Phase.WAITING||f==null||!Rules.manual(roster.size())){
            Ui.fail(p,"等候区 2～4 人时才可准备");return;
        }
        f.prepared=!f.prepared;
        say("§f"+f.name+(f.prepared?" §a已准备":" §e已取消准备")+"  §7("+votes()+"/"+roster.size()+")");
        waitingControls();
        if(ready&&votes()==roster.size())start();
    }
    private void refreshCountdown(){
        if(phase!=Phase.WAITING)return;
        draft=null;
        int n=roster.size(),old=countdown;
        countdown=rules.countdown(n,old);
        if(!Rules.manual(n)||old>=0&&n<Rules.AUTO_MIN){
            for(var f:roster.values())f.prepared=false;
        }
        if(countdown<0&&old>=0)say("§e不足 4 人，已取消倒计时。");
        if(countdown>=0&&(old<0||countdown<old))say("§a开局倒计时 §f"+countdown/20+" 秒。");
        if(Rules.manual(n))say("§e点击聊天栏准备，全员准备即可提前开始。");
        waitingControls();
    }
    boolean startSoon(){
        if(phase!=Phase.WAITING||roster.size()<Rules.AUTO_MIN)return false;
        countdown=Math.min(countdown<0?60:countdown,60);return true;
    }
    /** Use the match state, never the mode requested by the client. The queue belongs to the host world. */
    static GameMode expectedMode(Phase phase,boolean out,boolean respawning) {
        if(phase!=Phase.RUNNING&&phase!=Phase.FINISHED)return null;
        if(respawning||out&&phase==Phase.FINISHED)return GameMode.SPECTATOR;
        return out?GameMode.ADVENTURE:GameMode.SURVIVAL;
    }
    private void enforceModes(){
        // Let the original change complete so a predicting client receives an actual mode correction.
        forPlayers(p->{
            if(!p.isOnline()||p.isDead()||p.getWorld()!=world||!plugin.sessions.in(p))return;
            Fighter f=member(p);
            var mode=expectedMode(phase,f.out,f.reborn>=0);
            if(mode==null)return;
            boolean changed=p.getGameMode()!=mode;
            if(changed){
                if(p.getGameMode()==GameMode.SPECTATOR&&p.getSpectatorTarget()!=null)p.setSpectatorTarget(null);
                p.setGameMode(mode);
                if(p.getGameMode()!=mode||plugin.match(p)!=this||p.getWorld()!=world)return;
            }
            if(mode==GameMode.SPECTATOR)return;
            if(mode==GameMode.ADVENTURE&&spirits.observing(f)){
                if(!p.getAllowFlight())p.setAllowFlight(true);
                if(changed&&!p.isFlying())p.setFlying(true);
            }else{
                if(p.isFlying())p.setFlying(false);
                if(p.getAllowFlight())p.setAllowFlight(false);
            }
        });
    }
    void tick(){
        if(phase==Phase.CLOSED)return;
        if(phase==Phase.RUNNING||phase==Phase.FINISHED)enforceModes();
        if(phase==Phase.FINISHED){if(--finishTicks<=0)close();return;}
        if(phase==Phase.WAITING) {
            if(roster.isEmpty()){if(++emptyTicks>=400 && ready)close();return;}
            emptyTicks=0;
            if(!ready)return;
            if(Rules.manual(roster.size())&&votes()==roster.size()){start();return;}
            // Take the roster snapshot on the server thread. The worker has
            // no player, world or plugin references and never changes the clock.
            if(countdown>1&&countdown<=60&&roster.size()>Rules.SIDES&&draft==null){
                draft=new TeamDraft<>(roster.keySet(),id->plugin.records.get(id).history());
                Bukkit.getScheduler().runTaskAsynchronously(plugin,draft);
            }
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
        if(battleBorder!=null&&age%10==0)battleBorder.setSize(2*ringRadius());
        resources.tick();
        fun.tick();
        powers.tick();
        if(phase!=Phase.RUNNING)return;
        bases.tick();
        tasks.tick();
        spirits.tick();
        if(phase!=Phase.RUNNING)return;
        for(Fighter f:List.copyOf(roster.values())) {
            if(phase!=Phase.RUNNING)return;
            if(f.left)continue;
            if(f.offline){
                if(age>=f.lease)expire(f);
                continue;
            }
            if(f.out)continue;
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
            if(at.getY()<map.voidY()){if(!fun.rescue(f))death(f,null,false,"坠入虚空");continue;}
            bases.step(p,f,at);
            at=p.getLocation();
            if(age%5==0){
                if(age>=rules.events[5]&&!insideRing(at)) {
                    if(age%20==0)p.damage(3);
                    if(!canPlay(f))continue;
                }
                detectTraps(f,p,at);
                if(f.hidden&&!p.hasPotionEffect(PotionEffectType.INVISIBILITY))Gear.disguise(this,f,true);
            }
            if(age%20==0){
                if(f.team.heal>0&&f.team.base.near(at))p.addPotionEffect(new PotionEffect(PotionEffectType.REGENERATION,80,0,true,false,true));
                if(f.hidden)Gear.disguise(this,f,false);
                if(f.track!=null&&f.recallStart==null&&f.collectTicks==0)track(p,f,false);
                if(age%40==0)Gear.refresh(p,f);
            }
        }
    }
    private void start(){
        if(phase!=Phase.WAITING || !ready)return;
        boolean changed=false;
        for(var f:List.copyOf(roster.values())){
            Player p=f.online();
            if(p==null||plugin.current.get(f.id)!=this||!plugin.sessions.capture(p,f)){
                f.endWait(p);
                roster.remove(f.id);plugin.current.remove(f.id,this);changed=true;
            }else f.releaseQueue();
        }
        // A last-tick failure to capture one person's inventory cannot lengthen an automatic
        // countdown. If there are still four or more eligible players, the round starts now.
        if(roster.size()<Rules.MIN||roster.size()<Rules.AUTO_MIN&&(changed||votes()!=roster.size())){
            forPlayers(p->{
                if(plugin.sessions.in(p))plugin.sessions.restore(p);
                member(p).prepared=false;member(p).beginWait(p);
            });
            refreshCountdown();return;
        }
        var draw=TeamDraft.finish(draft,roster.keySet(),id->plugin.records.get(id).history());
        // Lock after final seat checks. Another arena can settle while this
        // game is in progress; it cannot change this match's multiplier.
        sizeFactor=plugin.records.sizeFactor(draw.size());
        draft=null;
        int[] count=new int[Rules.SIDES];
        draw.forEach((id,i)->{
            Fighter f=roster.get(id);
            f.team=teams.get(Side.values()[i]);
            f.spawnSlot=count[i]++;
        });
        phase=Phase.RUNNING;age=0;
        for(Squad t:teams.values()) {
            t.starters=count[t.side.ordinal()];
            if(t.starters==0){
                // Keep the island, forge, shops and vault access. It has no bed or revival rights.
                t.eliminated=true;
                t.bed.remove();
                clearBedBlocks(t);
            }else{
                t.footData=t.base.foot().block(world).getBlockData();
                t.headData=t.base.head().block(world).getBlockData();
                t.vault.deposit(plugin.shop.catalog.starterEgg());
            }
            vendor(t.base.items(),"items","§6§l物品商店\n§f右键购买");
            // Keep each line within the narrowest shop window, including at an angle.
            vendor(t.base.upgrades(),"upgrades","§b§l团队增益\n§6§l基地任务\n§f右键打开");
        }
        tasks.start();
        resources=new Resources(this);
        for(var f:roster.values()){
            var p=f.online();
            if(p==null)continue;
            plugin.sessions.panel(p).prepare(f,roster.values());
            spawn(p,f,true);
            Ui.say(p,"§e"+map.name()+" §8· §f守住己方床，破坏敌方床并淘汰敌队。");
            Ui.say(p,"§e场上只剩一队立即获胜。§f阵亡后等待灵能复活的玩家不算在场人数。");
            Ui.say(p,"§c"+"♥".repeat(rules.base.hearts)+" §f每次拆床扣 1 心，保护 "+rules.base.shield/20+" 秒。§b/bw base §7查看维修和基地经营。");
            if(Bukkit.getPluginManager().isPluginEnabled("IslandVoice"))
                Ui.say(p,"§b云岛语音自动加入本队，无床阵亡后还能与同局阵亡者互听。§7安装客户端后按 §eV §7或输入 §e/bw voice §7设置。");
            Ui.say(p,"§7身后领取铁金，右键商人购物。聊天默认发给队友，前缀 §f! §7发全场。");
            Ui.say(p,"§7各岛普通箱通向己方队伍箱，§e开局全队共享 1 个搭桥蛋§7。");
            Ui.say(p,"§6基地任务已开放 §7· 找团队村民，每队 90 秒三选一，限一人进行。§e/bw task §7查看或取消。");
            Ui.say(p,"§7紫色潜影盒通向私人仓库。无床阵亡可玩记忆赛和决斗。");
            Ui.say(p,"§7手持羊毛 §e左键切换快速搭路§7。开启后右键沿所点的面铺至多 §f"+(rules.bridgeExtra+1)+" §7格，只扣 1 块。");
        }
        layout.template().clearWaitingRoom(world);
        forPlayers(this::panel);
        plugin.getLogger().info("开局 "+map.name()+" · "+roster.size()+" 人 · "+teams.values().stream().map(this::remaining).toList());
    }
    private void vendor(Field.Stall stall,String kind,String label) {
        Ui.npc(stall.at(world),kind);
        Ui.label(stall.label(world),label);
    }
    private void spawn(Player p,Fighter f,boolean first) {
        f.beginLife(age);
        Sessions.clean(p,GameMode.SURVIVAL);
        var pos=f.team.base.start(world,f.spawnSlot);
        if(!plugin.sessions.warp(p,pos))throw new IllegalStateException("无法传送到出生点 "+p.getName());
        if(battleBorder!=null)p.setWorldBorder(battleBorder);
        bases.restoreFor(p,f);
        Gear.kit(p,f);bases.issueStar(p,f);p.setCompassTarget(f.team.base.foot().at(world));
        f.loot.deliver(p);
        if(first)Ui.title(p,f.team.side.name,"§f守床 · 收集资源 · 淘汰敌队",40);
        else Ui.title(p,"§a已重生","§f短暂保护，攻击后解除",20);
        Ui.sound(p,first?Sound.BLOCK_BEACON_ACTIVATE:Sound.ENTITY_PLAYER_LEVELUP,1.35f);
    }
    void revive(Fighter f){
        Player p=f.online();if(p==null)return;
        spirits.leave(p,f);
        f.out=false;f.pick=0;f.axe=0;f.shears=false;
        spawn(p,f,false);
        Ui.title(p,"§d灵能复活","§f护甲与队伍升级保留 · 重新出战",34);
        panel(p);
    }
    enum Restoration { KIT, SPIRIT }
    boolean bedsOpen(){return phase==Phase.RUNNING && age<rules.events[4];}
    boolean restoreBed(Squad t,Restoration source){
        if(!bedsOpen()||t.eliminated||t.bed.standing()||t.footData==null||t.headData==null)return false;
        var foot=t.base.foot().block(world);var head=t.base.head().block(world);
        // Validate both spaces before spending either of the two independent opportunities.
        if(!foot.isEmpty()||!head.isEmpty())return false;
        boolean restored=switch(source){
            case KIT -> t.bed.repair();
            case SPIRIT -> !t.teamRevived && t.bed.restoreSingle();
        };
        if(!restored)return false;
        foot.setBlockData(t.footData,false);head.setBlockData(t.headData,false);
        forPlayers(p->{
            if(!canPlay(member(p)))return;
            var at=p.getLocation();
            if(t.base.bed(at.getBlock())&&at.getY()<foot.getY()+.58){
                at.setY(foot.getY()+.60);
                plugin.sessions.warp(p,at);
            }
        });
        return true;
    }
    private double ringRadius(){
        int length=Math.max(20,rules.events[6]-rules.events[5]-200);
        double progress=Math.clamp((age-rules.events[5])/(double)length,0,1);
        return (map.limit()+.5)*(1-progress)+9*progress;
    }
    boolean insideRing(Location l){
        if(age<rules.events[5])return true;
        return Math.max(Math.abs(l.getX()-.5),Math.abs(l.getZ()-.5))<ringRadius();
    }
    private void stageEvent(int i) {
        if(i==6){
            decideMatch(true);return;
        }
        if(i==4){
            // Resolve all beds first, then send one alarm per listener, even when four beds fall together.
            var broken=EnumSet.noneOf(Side.class);
            for(var t:teams.values()){
                if(t.bed.standing()){
                    broken.add(t.side);
                    destroy(t,null);
                }else{
                    t.bed.remove();
                    bases.clearRepairs(t);
                }
            }
            say("§c全场拆床，维修已关闭。§f仍可花 4 点复活一人、12 点复活全队，均不复床。决胜阶段关闭复活。");
            forPlayers(p->{
                plugin.shop.refreshTeam(this,p);
                spirits.refresh(p);
                Ui.title(p,"§c全场拆床","§f最后存活的队伍获胜",50);
                if(!broken.isEmpty())Ui.bedAlarm(p,broken.contains(member(p).team.side));
            });
            evaluate();return;
        }
        if(i==5){
            for(var f:roster.values())if(f.offline&&f.pendingRevival&&!f.left)dropSeat(f);
            evaluate();
            if(phase!=Phase.RUNNING)return;
            // Keep the actual dimension border outside the memory platforms. Only live players
            // receive a shrinking virtual border. Damage, placement and pearls use the same clock.
            battleBorder=Bukkit.createWorldBorder();
            battleBorder.setCenter(.5,.5);battleBorder.setWarningDistance(2);
            battleBorder.setSize(2*ringRadius());
            forPlayers(p->{if(canPlay(member(p)))p.setWorldBorder(battleBorder);});
            say("§c所有复活已关闭，边界开始收缩。§f阵亡队员仍可给场上的队友兑换绿宝石。");
            forPlayers(p->Ui.title(p,"§6决胜阶段","§f禁止复活 · 请前往中岛",48));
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
    Squad bedAt(Block b){for(Squad t:teams.values())if(t.bed.standing()&&t.base.bed(b))return t;return null;}
    private void clearBedBlocks(Squad t){
        t.base.foot().block(world).setType(Material.AIR,false);
        t.base.head().block(world).setType(Material.AIR,false);
    }
    void destroy(Squad t,Fighter breaker){
        if(!t.bed.standing()||phase!=Phase.RUNNING)return;
        if(breaker!=null && (!canPlay(breaker)||breaker.team==t))return;
        if(breaker!=null){
            var result=t.bed.strike(age);
            if(result==BedState.Result.PROTECTED){
                if(breaker.online()!=null)Ui.bar(breaker.online(),"§b床处于保护中，还剩 "+Rules.time(t.bed.remaining(age)));
                return;
            }
            if(result==BedState.Result.GONE)return;
            breaker.honours.strikes++;
            bases.inCombat(breaker);
            if(result==BedState.Result.DAMAGED){
                breaker.partialBedPoints+=t.bed.partialPoints();
                say(t.side.name+"§f的床被 "+breaker.display()+" §f拆掉 1 心   "+t.bed.display(age)+" §b保护中");
                forPlayers(p->{
                    Ui.bedHit(p);
                    if(member(p).team==t){
                        plugin.shop.refreshTeam(this,p);
                        Ui.title(p,t.side.name+"§c的床受损  "+t.bed.hearts()+" / "+t.bed.max,"§b保护 "+rules.base.shield/20+" 秒 §8· §f仍可重生",40);
                    }else Ui.bar(p,t.side.name+"§f的床受损   "+t.bed.display(age));
                });
                if(t.bed.canRepair())teamMessage(t,bases.instructions());
                forPlayers(this::panel);
                return;
            }
        }else t.bed.remove();
        bases.bedGone(t);
        clearBedBlocks(t);
        if(breaker!=null){
            breaker.beds++;
            say("§c✦ §f"+t.side.name+"§f的床被 "+breaker.display()+" §f摧毁！");
            forPlayers(p->{
                boolean own=member(p).team==t;
                Ui.bedAlarm(p,own);
                if(own){
                    plugin.shop.refreshTeam(this,p);
                    spirits.refresh(p);
                    Ui.title(p,t.side.name+"§c的床已被摧毁","§f下次阵亡将进入岛后记忆赛",55);
                }
                else Ui.bar(p,t.side.name+"§f的床已被摧毁  §8·  "+breaker.display());
            });
            if(t.bed.canRepair()&&bedsOpen())teamMessage(t,bases.instructions());
            if(!t.teamRevived)teamMessage(t,"§d阵亡队员可用 12 点灵能恢复一心床并复活全队。");
        }
        // A respawn earned before a break is honoured. A disconnected seat is released.
        for(var f:roster.values())if(f.team==t && f.offline && f.remains())dropSeat(f);
        if(breaker!=null)evaluate();
        forPlayers(this::panel);
    }
    boolean openVault(Player p,Fighter f,Block target) {
        if(!canPlay(f))return false;
        for(Squad t:teams.values()){
            if(t.base.ender().same(target)){p.openInventory(f.personal);Ui.sound(p,Sound.BLOCK_SHULKER_BOX_OPEN,1f);return true;}
            if(t.base.chest().same(target)){
                if(p.isSneaking())f.team.vault.pick(this,p,0);
                else f.team.vault.open(p,0);
                Ui.sound(p,Sound.BLOCK_CHEST_OPEN,1f);
                return true;
            }
        }
        return false;
    }
    void markVictim(Fighter victim,Fighter enemy){
        victim.lastHit=age;victim.attacker=enemy.id;
        var target=victim.online();
        victim.lastHitAtAttackersBase=target!=null&&enemy.team.base.near(target.getLocation());
        fun.hurt(victim);
        if(target!=null)tasks.interrupt(target);
        bases.inCombat(victim);
        if(victim.hidden)Gear.reveal(this,victim);
    }
    void hit(Fighter victim,Fighter enemy) {
        if(enemy==null||victim==enemy||enemy.team==victim.team)return;
        markVictim(victim,enemy);
        bases.inCombat(enemy);
        if(enemy.alive()){
            enemy.shieldUntil=0;
            if(enemy.hidden)Gear.reveal(this,enemy);
        }
    }
    private Fighter credit(Fighter dead,Fighter direct){
        Fighter f=direct;
        if((f==null||f==dead)&&dead.attacker!=null&&age-dead.lastHit<=200)f=roster.get(dead.attacker);
        return f==null||f.team==dead.team||f.left?null:f;
    }
    private void uncreditedDrops(Fighter dead,Player victim,boolean last){
        if(victim==null)return;
        TeamVault vault=dead.team.vault;
        for(Material m:Gear.MONEY){
            int n=Gear.count(victim,m);
            while(n>0){
                var s=new ItemStack(m,Math.min(n,64));n-=s.getAmount();
                if(last)vault.deposit(s);
                else if(victim.getLocation().getY()>=map.voidY())Gear.drop(victim.getLocation(),s);
            }
        }
    }
    void death(Fighter f,Fighter by,boolean forfeit,String cause) {
        if(!canPlay(f))return;
        Player p=f.online();Fighter killer=credit(f,by);
        boolean last=forfeit||!f.team.bed.standing();
        if(f.parcel&&bedsOpen()&&!f.team.bed.repaired())teamMessage(f.team,"§e维修套件遗失，床受损或被摧毁时可去钻石岛重新领取。");
        fun.death(f);
        if(p!=null)tasks.giveBack(p,"阵亡");
        f.resetActions();
        if(killer!=null&&p!=null)killer.loot.collect(p,f.team.vault);
        if(p!=null){p.closeInventory();if(f.hidden)Gear.reveal(this,f);}
        f.deaths++;f.out=last;f.reborn=last?-1:age+rules.respawn;
        f.downgrade();
        if(killer!=null){
            if(last)killer.finals++;else killer.kills++;
            // Use the trap / healing-pool boundary. A void kill belongs to the last credited hit.
            boolean fell=p!=null&&p.getY()<map.voidY();
            if(fell?killer.id.equals(f.attacker)&&age-f.lastHit<=200&&f.lastHitAtAttackersBase:
                p!=null&&killer.team.base.near(p.getLocation()))killer.honours.defences++;
            if(killer.online()!=null)Ui.sound(killer.online(),Sound.ENTITY_PLAYER_LEVELUP,1.7f);
        }
        say(f.display()+" §7"+(killer!=null?"被 "+killer.display()+" §7击败":cause)+(last?"  §b§l最终击杀":""));
        if(killer==null)uncreditedDrops(f,p,last);
        else if(killer.alive()){
            Player recipient=killer.online();
            if(recipient!=null)killer.loot.deliver(recipient);
        }
        if(p!=null){
            powers.ownerDied(f);
            Location here=p.getLocation();
            Sessions.clean(p,GameMode.SPECTATOR);
            Location safe=(here.getY()<map.voidY()+3||!map.inBounds(here))?f.team.base.start(world).add(0,2,0):here;
            plugin.sessions.warp(p,safe);
            if(!last)Ui.title(p,"§c阵亡","§e"+(rules.respawn/20)+" §f秒后重生",18);
        }
        evaluate();
        // A final kill that ends the game must not open a puzzle or offer a last redemption.
        if(last&&!forfeit&&p!=null&&spirits.allowed(f))spirits.enter(p,f);
    }
    private boolean decideMatch(boolean atTimeLimit){
        int[] fielded=new int[Rules.SIDES];
        for(var f:roster.values()){
            // A normal timed respawn was already earned while the bed stood.
            // A reserved offline slot or a potential spirit purchase isn't a player in the field.
            if(f.team!=null&&f.remains()&&!f.offline)fielded[f.team.side.ordinal()]++;
        }
        var result=Rules.outcome(fielded,atTimeLimit);
        if(!result.finished())return false;
        for(var t:teams.values()){
            t.waitingForRevival=false;
            if(fielded[t.side.ordinal()]==0)t.eliminated=true;
        }
        finish(result.winner()==null?null:teams.get(result.winner()));
        return true;
    }
    void evaluate() {
        if(phase!=Phase.RUNNING||decideMatch(false))return;
        for(Squad t:teams.values()){
            if(t.starters==0)continue;
            if(spirits.inLastStand(t))continue;
            if(!t.eliminated){
                t.eliminated=true;if(t.bed.standing())destroy(t,null);
                spirits.eliminate(t);
                say(t.side.name+" §7已全员淘汰。");
            }
        }
    }
    private void record(Fighter f,boolean win) {
        if(f.scored||f.team==null)return;f.scored=true;
        // Keep the original lineup, including teammates who left or went offline.
        UUID[] teammates=roster.values().stream().filter(other->other!=f&&other.team==f.team)
            .map(other->other.id).toArray(UUID[]::new);
        plugin.records.get(f.id).addWeighted(sizeFactor,win,f.beds,f.partialBedPoints,f.finals,f.kills,f.deaths,teammates);
        plugin.records.save(f.id);
    }
    private void finish(Squad winner) {
        if(phase!=Phase.RUNNING)return;
        for(var t:teams.values())t.vault.settle();
        phase=Phase.FINISHED;finishTicks=rules.finish;
        if(resources!=null)resources.clear();
        fun.clear();powers.clear();bases.clear();tasks.clear();spirits.clear();
        String result=winner==null?"§e平局":winner.side.name+" §f获胜";
        var awards=Honours.table(roster.values().stream().map(Fighter::result).toList()).stream()
            .map(line->Ui.c(line.text()).hoverEvent(Ui.c(line.explanation()))).toList();
        for(Fighter f:roster.values()){
            plugin.reserved.remove(f.id,this);
            record(f,f.team==winner&&!f.left&&!f.offline);
        }
        // Only learn after normal settlement, never on unqueue or abort.
        // Natural eliminations count even after leaving spectator mode.
        Map<UUID,Long> completed=new LinkedHashMap<>();
        for(Fighter f:roster.values())if(!withdrawn.contains(f.id))
            completed.put(f.id,MatchRating.points(f.beds,f.partialBedPoints,f.finals,f.kills));
        plugin.records.learn(roster.size(),completed);
        forPlayers(p->{
            Fighter f=member(p);
            boolean won=f.team==winner;
            p.closeInventory();p.setWorldBorder(null);
            if(f.out){
                Sessions.clean(p,GameMode.SPECTATOR);
                plugin.sessions.warp(p,f.team.base.start(world).add(0,3,0));
            }
            Ui.title(p,won?"§6§l胜利":result,"§f拆毁 "+f.honours.strikes+" 床    §b总击杀 "+f.totalKills()+" 人",95);
            Ui.sound(p,won?Sound.UI_TOAST_CHALLENGE_COMPLETE:Sound.BLOCK_NOTE_BLOCK_CHIME,1f);
            Ui.say(p,result+"  §8· §7"+map.name()+"   "+Rules.time(age)+(awards.isEmpty()?"":"  §6§l本局荣誉  §7悬停查看规则"));
            for(var line:awards)p.sendMessage(line);
            Ui.say(p,"§f"+finishTicks/20+" 秒后返回大厅。");
            panel(p);
        });
    }

    void leave(Player p,boolean disconnect){
        Fighter f=member(p);if(f==null||f.left)return;
        // A forfeit can immediately trigger finish() inside death().
        if(phase==Phase.RUNNING&&f.remains())withdrawn.add(f.id);
        fun.leave(f,p);
        tasks.leave(p);
        spirits.leave(p,f);
        plugin.current.remove(f.id,this);
        if(phase==Phase.WAITING){
            f.endWait(p);roster.remove(f.id);refreshCountdown();
            say("§7"+f.name+" 离开了队列   §f"+roster.size()+"§7/16");
            return;
        }
        if(phase==Phase.RUNNING&&disconnect&&f.out&&!f.team.eliminated){
            f.offline=true;f.lease=age+rules.rejoin;plugin.reserved.put(f.id,this);
            evaluate();return;
        }
        if(phase==Phase.RUNNING&&f.remains()){
            if(disconnect&&f.team.bed.standing()){
                if(f.alive())death(f,null,false,"掉线");
                if(phase==Phase.RUNNING&&f.remains()){
                    f.offline=true;f.lease=age+rules.rejoin;
                    plugin.reserved.put(f.id,this);
                    evaluate();
                    if(phase==Phase.RUNNING)teamMessage(f.team,f.display()+" §7已掉线，保留位置 "+rules.rejoin/20+" 秒。");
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
        if(phase!=Phase.RUNNING||f==null||!f.offline||f.left||age>=f.lease||f.team.eliminated||
            !f.out&&!f.team.bed.standing()&&!f.pendingRevival)return false;
        if(!plugin.sessions.capture(p))return false;
        plugin.reserved.remove(f.id,this);plugin.current.put(f.id,this);f.offline=false;
        withdrawn.remove(f.id);
        plugin.sessions.panel(p).prepare(f,roster.values());
        fun.masks.hideFor(p);
        powers.turrets.restoreOutlines(p);
        if(f.out)spirits.enter(p,f);
        else if(f.reborn<=age)spawn(p,f,false);
        else {
            Sessions.clean(p,GameMode.SPECTATOR);
            plugin.sessions.warp(p,f.team.base.start(world).add(0,2,0));
        }
        panel(p);
        teamMessage(f.team,f.display()+" §a已重新连接。");return true;
    }
    void panel(Player p){
        Fighter f=member(p);if(f==null)return;
        if(phase==Phase.WAITING){
            var view=f.queueBoard;if(view==null)return;
            int size=roster.size();boolean manual=Rules.manual(size);
            String state=!ready?"§7正在加载地图":countdown>=0?"§a开局倒计时 §f"+Rules.time(countdown):
                size<Rules.MIN?"§e再来 1 人可准备":"§e等待全员准备";
            view.draw(p,"§f"+map.name(),Ui.RULE,"§7人数 §e"+size+"§7/§f16",
                manual?"§7已准备 §a"+votes()+"§7/§f"+size:"§7每队最多 §f4 人",state,Ui.RULE,
                manual?(f.prepared?"§a已准备 §7可取消":"§e点聊天栏准备"):"§7满 4 人自动计时",
                "§7聊天栏可原地退出");
            return;
        }
        if(!plugin.sessions.in(p))return;
        var view=plugin.sessions.panel(p);
        if(f.team==null||phase==Phase.CLOSED)return;
        if(phase==Phase.FINISHED){
            var h=f.honours;
            view.round(p,true,"§f"+map.name(),"§7用时 §f"+Rules.time(age),
                "§e返回大厅 §f"+Rules.time(finishTicks),Ui.RULE,"§6本局个人贡献",
                "§7拆毁 §f"+h.strikes+" §7床","§7总击杀 §f"+f.totalKills()+" §7人",
                "§7歼灭外敌 §f"+h.defences+" §7人","§7完成基地任务 §f"+h.tasks+" §7个",
                "§7共获取 §d"+h.energy+" §7点灵能","§7维修队伍床 §f"+(h.repaired?1:0)+" §7次",
                "§7累计放入 §f"+h.supplies()+" §7个矿物",Ui.RULE);
            return;
        }
        if(spirits.draw(p,f,view))return;
        String[] line=new String[4];int i=0;
        for(Squad t:teams.values()) {
            String mark=t.starters==0?"§7未参赛":t.eliminated?"§c✕":t.waitingForRevival?"§d闯关中":
                t.bed.standing()?t.bed.display(age):"§f"+remaining(t)+" 人";
            line[i++]=t.side.name+" "+mark+(f.team==t?" §f你":"");
        }
        int next=Math.min(stage,6);
        String event=next==5?"禁复活缩圈":Rules.STAGES[next];
        String soon="§f"+event+" §e"+Rules.time(rules.events[next]-age);
        String action=canPlay(f)&&Gear.wool(p.getInventory().getItemInMainHand().getType())?f.bridgeState():Ui.RULE;
        String state=f.team.bed.standing()?"§a有床 · 可重生":"§c无床 · 可闯关";
        String tip=bases.panel(f);
        if(f.out){
            action=f.team.eliminated?"§b6 决斗 §7仅娱乐":"§b6 决斗 §f7 记忆赛";
            state=f.team.eliminated?"§7淘汰 · 旁观中":"§d9 亡灵交易所";
            tip=f.team.eliminated?null:"§f/bw puzzle";
        }else if(f.reborn>=0){
            state="§e重生 §f"+Rules.time(f.reborn-age);
        }
        view.round(p,false,"§f"+map.name(),"§7用时 §f"+Rules.time(age),soon,Ui.RULE,
            line[0],line[1],line[2],line[3],
            "§7击杀 §f"+f.kills+" §7终杀 §b"+f.finals,"§7破床 §c"+f.beds+" §7灵能 §d"+f.team.energy,
            action,state,tip);
    }
    void abort(){
        if(phase==Phase.CLOSED)return;
        say("§e本场对局已取消，返回大厅。");close();
    }
    void close(){
        if(phase==Phase.CLOSED)return;
        phase=Phase.CLOSED;
        if(resources!=null)resources.clear();fun.clear();powers.clear();bases.clear();tasks.clear();spirits.clear();
        for(var f:roster.values()){
            plugin.reserved.remove(f.id,this);
            if(!plugin.current.remove(f.id,this))continue;
            Player p=f.online();
            if(f.queueBoard!=null){f.endWait(p);continue;}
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
