package cn.xianjian.islandbeds;

import org.bukkit.configuration.file.FileConfiguration;
import java.util.*;
import java.util.random.RandomGenerator;

/** Match rules are shared by all arenas. Durations are measured in server ticks. */
final class Rules {
    static final int MIN = 2, CAP = 16, SIDES = 4, AUTO_MIN=4;
    static final long UNIT = 1_000_000L;
    final boolean autoLobby, split;
    final BaseSettings base;
    final boolean bridgeDefault;
    final int bridgeExtra;
    final int waitSeconds, midSeconds, fullSeconds, respawn, rejoin, finish;
    final int iron, gold, ironCap, goldCap, diamondCap, emeraldCap, forgeCap, forgeDiamondCap;
    final int[] diamond, emerald, forgeEmerald, forgeDiamond, events;
    final long[] speeds;
    final double multiplier, emeraldMultiplier, fireballPush, fireballBreak, golemDamage;
    final long emeraldSpeed;
    final Set<String> allowed;
    final List<String> rotation;
    static final List<String> MAPS = List.copyOf(Field.CATALOGUE.keySet());
    private static final List<String> PREVIOUS = List.of("jurassic","ashore","invasion","dreamgrove-v2","eastwood","build-site");
    static List<String> rotationOf(List<String> configured) {
        if(configured.isEmpty())throw new IllegalArgumentException("rotation 不能为空");
        // Accept the unchanged six-map configuration without modifying the server's config.yml.
        if(configured.equals(List.of("all")) || configured.equals(PREVIOUS))return MAPS;
        var selected=new LinkedHashSet<String>();
        for(String raw:configured){
            String id=Field.resolve(raw);
            if(MAPS.contains(id))selected.add(id);
            else if(!PREVIOUS.contains(id))throw new IllegalArgumentException("rotation 含未知地图 "+raw);
        }
        return selected.isEmpty()?MAPS:List.copyOf(selected);
    }
    static final String[] STAGES = {"钻石 II", "绿宝石 II", "钻石 III", "绿宝石 III", "全场拆床", "禁止复活 · 缩圈", "时间到"};
    static final String[] ROMAN = {"I","II","III","IV","V"};

    Rules(FileConfiguration cfg) {
        base=new BaseSettings(cfg);
        fireballPush=cfg.getDouble("fireball.knockback",.60);
        fireballBreak=cfg.getDouble("fireball.break-radius",.60);
        if(!(fireballPush>=0&&fireballPush<=3&&fireballBreak>=0&&fireballBreak<=3))
            throw new IllegalArgumentException("烈焰弹系数须在 0 至 3 之间");
        // Paper overlays bundled defaults on old files, so check the saved version explicitly.
        double melee=cfg.getDouble("golem.damage-multiplier",.85);
        boolean oldGuard=!cfg.contains("config-version",true)||cfg.getInt("config-version")<4;
        golemDamage=oldGuard&&melee==.75 ? .85 : melee;
        if(!(golemDamage>=0&&golemDamage<=3))
            throw new IllegalArgumentException("铁傀儡伤害系数须在 0 至 3 之间");
        autoLobby = cfg.getBoolean("lobby-on-join");
        bridgeDefault=cfg.getBoolean("quick-bridge.default-enabled",false);
        bridgeExtra=cfg.getInt("quick-bridge.extra-blocks",5);
        if(bridgeExtra<1||bridgeExtra>16)throw new IllegalArgumentException("quick-bridge.extra-blocks 需介于 1 和 16 之间");
        waitSeconds = number(cfg,"queue.four-to-seven-seconds",60,1,300);
        midSeconds = number(cfg,"queue.eight-to-fifteen-seconds",30,1,300);
        fullSeconds = number(cfg,"queue.sixteen-seconds",10,1,300);
        if(midSeconds>waitSeconds||fullSeconds>midSeconds)throw new IllegalArgumentException("排队时间必须随人数增加而缩短或持平");
        respawn = number(cfg,"respawn-seconds",1,60)*20;
        rejoin = number(cfg,"reconnect-seconds",1,600)*20;
        finish = number(cfg,"victory-seconds",2,90)*20;
        split = cfg.getBoolean("resources.split-team-forge",true);
        allowed = new HashSet<>(cfg.getStringList("allow-commands"));
        rotation=rotationOf(cfg.getStringList("rotation"));
        multiplier = cfg.getDouble("resources.multiplier");
        // Paper supplies the new bundled defaults even on older installations.
        // Inspect explicit keys so a JAR-only upgrade halves the old rate exactly
        // once without rewriting the operator's YAML or compounding on restart.
        boolean legacyEmerald=cfg.contains("resources.emerald-multiplier",true)
                && !cfg.contains("resources.emerald-rate",true);
        emeraldMultiplier=legacyEmerald ? cfg.getDouble("resources.emerald-multiplier")*.5
                : cfg.getDouble("resources.emerald-rate",.5);
        if (!(emeraldMultiplier >= .005 && emeraldMultiplier <= 20)) throw new IllegalArgumentException("resources.emerald-rate 应在 0.005 至 20 之间");
        emeraldSpeed=Math.round(UNIT*emeraldMultiplier);
        if (!(multiplier >= 0.01 && multiplier <= 20)) throw new IllegalArgumentException("resources.multiplier 应在 0.01 至 20 之间");
        iron = number(cfg,"resources.iron-ticks",1,72000);
        gold = number(cfg,"resources.gold-ticks",1,72000);
        diamond = seconds(cfg,"diamond-seconds",3);
        emerald = seconds(cfg,"emerald-seconds",3);
        forgeEmerald=forgeTicks(cfg,"forge-emerald-seconds",3,emeraldMultiplier);
        forgeDiamond=cfg.contains("resources.forge-diamond-seconds")?
                forgeTicks(cfg,"forge-diamond-seconds",4,1):new int[]{1200,900,600,300};
        forgeDiamondCap=cfg.contains("resources.limits.forge-diamond")?cap(cfg,"forge-diamond"):4;
        var rates = new ArrayList<>(cfg.getDoubleList("resources.forge-factors"));
        if(rates.size()==5)rates.add(4.0);
        if(rates.size()!=6 || rates.getFirst()!=1.0)throw new IllegalArgumentException("forge-factors 需 6 项，并以 1.0 开头");
        speeds = new long[rates.size()];
        for(int i=0;i<rates.size();i++) {
            double r=rates.get(i);
            if (!(r>=0.1 && r<=32)) throw new IllegalArgumentException("熔炉系数越界");
            speeds[i]=Math.round(UNIT*multiplier*r);
        }
        ironCap=cap(cfg,"iron"); goldCap=cap(cfg,"gold");
        int islandLimit=cap(cfg,"diamond");
        // Earlier installations have diamond: 8 in their saved config.yml.
        diamondCap=islandLimit==8&&BaseSettings.legacyEconomy(cfg)?12:islandLimit;
        emeraldCap=cap(cfg,"emerald"); forgeCap=cap(cfg,"forge-emerald");
        String[] keys={"diamond-ii","emerald-ii","diamond-iii","emerald-iii","beds-gone","shrinking-border","end"};
        events = new int[keys.length];
        for(int i=0;i<keys.length;i++) {
            events[i]=20*number(cfg,"events."+keys[i],1,86400);
            if(i>0 && events[i]<=events[i-1]) throw new IllegalArgumentException("对局事件时间需严格递增");
        }
    }
    static boolean manual(int count){return count>=MIN&&count<=AUTO_MIN;}
    int countdown(int count,int remaining){
        if(count<AUTO_MIN)return -1;
        int cap=(count==CAP?fullSeconds:count>=8?midSeconds:waitSeconds)*20;
        return remaining<0?cap:Math.min(remaining,cap);
    }
    private static int number(FileConfiguration cfg,String path,int fallback,int min,int max) {
        return cfg.contains(path)?number(cfg,path,min,max):fallback;
    }
    private static int number(FileConfiguration cfg,String path,int min,int max) {
        int v=cfg.getInt(path);
        if (v<min||v>max)throw new IllegalArgumentException(path+" 超出范围 "+min+" ～ "+max);
        return v;
    }
    private static int cap(FileConfiguration cfg,String key){return number(cfg,"resources.limits."+key,1,64);}
    private static int[] forgeTicks(FileConfiguration cfg,String key,int n,double multiplier){
        var values=new ArrayList<>(cfg.getDoubleList("resources."+key));
        // Upgrade an existing four-tier installation in memory. These values
        // are pre-multiplier seconds, so subtract 15 seconds of real game time.
        if(values.size()==n-1)values.add(Math.max(1.0,values.getLast()-15*multiplier));
        if(values.size()!=n)throw new IllegalArgumentException(key+" 数量不正确");
        int[] ticks=new int[n];
        for(int i=0;i<n;i++){
            double seconds=values.get(i);
            if(!(seconds>=1&&seconds<=3600))throw new IllegalArgumentException(key+" 需介于 1 和 3600 秒");
            ticks[i]=(int)Math.round(seconds*20);
        }
        return ticks;
    }
    private static int[] seconds(FileConfiguration cfg,String key,int n) {
        int[] r=cfg.getIntegerList("resources."+key).stream().mapToInt(Integer::intValue).toArray();
        if(r.length!=n)throw new IllegalArgumentException(key+" 数量不正确");
        for(int i=0;i<n;i++) {
            if(r[i]<1||r[i]>3600)throw new IllegalArgumentException(key+" 需介于 1 和 3600 秒");
            r[i]*=20;
        }
        return r;
    }

    static String time(int ticks) {
        int s=Math.max(0,(ticks+19)/20);
        return (s/60)+":"+(s%60<10?"0":"")+(s%60);
    }

    static void checkRoster(Collection<?> players){
        if(players.size()<MIN || players.size()>CAP || new HashSet<>(players).size()!=players.size())
            throw new IllegalArgumentException("需要 "+MIN+"～"+CAP+" 名不同玩家");
    }
    /** One player per team or an entire lobby with no history. */
    static <T> Map<T,Integer> distribute(Collection<T> players, RandomGenerator rng) {
        checkRoster(players);
        ArrayList<T> order = new ArrayList<>(players);
        Collections.shuffle(order,rng);
        List<Integer> sides = new ArrayList<>(List.of(0,1,2,3));
        Collections.shuffle(sides,rng);
        Map<T,Integer> out = new LinkedHashMap<>();
        for(int i=0;i<order.size();i++) out.put(order.get(i),sides.get(i%SIDES));
        return out;
    }

    /** Only fielded players decide a match. Energy, spare revivals and puzzle seats never count. */
    record Outcome(boolean finished,Side winner) {}
    static Outcome outcome(int[] fielded,boolean atTimeLimit){
        int teams=0,most=0;
        Side lead=null;
        for(Side side:Side.values()){
            int n=fielded[side.ordinal()];
            if(n<=0)continue;
            teams++;
            if(n>most){most=n;lead=side;}
            else if(n==most)lead=null;
        }
        return !atTimeLimit&&teams>1?new Outcome(false,null):new Outcome(true,lead);
    }

    /** Retain the fractional time between spawns. A full generator never banks future drops. */
    static final class Clock {
        private long progress;
        private int lastPeriod;
        int tick(int period,long speed) {
            if(period!=lastPeriod) {
                if(lastPeriod!=0) progress=progress*period/lastPeriod;
                lastPeriod=period;
            }
            progress+=speed;
            long goal=period*UNIT;
            int n=(int)(progress/goal);
            progress%=goal;
            return n;
        }
        int remaining(int period,long speed) {
            long goal=period*UNIT;
            return (int)((goal-progress+speed-1)/speed);
        }
    }
}
