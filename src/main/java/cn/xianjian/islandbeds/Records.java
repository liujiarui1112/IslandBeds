package cn.xianjian.islandbeds;

import com.google.gson.*;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.logging.Level;

/** Only immutable snapshots cross onto the disk writer. Writes are ordered and atomic. */
final class Records implements AutoCloseable {
    static final class Profile {
        String name="";
        int games,wins,kills,finals,beds,deaths;
        long partialBedPoints;
        int streak,best;
        List<String> favorites;

        // Newest first. Older files may have neither field. An empty team is a
        // real solo round and pushes an earlier pairing one step out of memory.
        List<Long> recentPoints;
        List<List<UUID>> recentTeams;
        // Factors correspond to newest raw scores. Missing old factors mean 1.0.
        List<Integer> recentFactors;
        long sizeCorrection;

        private long total(){return MatchRating.points(beds,partialBedPoints,finals,kills);}

        // Lifetime value stays separate from the form used to create a team.
        OptionalLong ratingHundredths(){
            if(games<=0)return OptionalLong.empty();
            return OptionalLong.of(TeamBalancer.mean(total()*100L,games));
        }
        TeamBalancer.History<UUID> history(){
            return new TeamBalancer.History<>(games,
                MatchRating.form(games,total(),recentPoints,sizeCorrection,recentFactors),recentTeams);
        }
        private static <T> List<T> prepend(T item,List<T> old,int cap){
            var result=new ArrayList<T>(cap);
            result.add(item);
            if(old!=null)result.addAll(old.subList(0,Math.min(cap-1,old.size())));
            return result;
        }
        void addGame(boolean won,int brokenBeds,int partialPoints,int finalKills,int normalKills,int timesDied,
                     UUID... teammates){
            addWeighted(SizeLearning.ONE,won,brokenBeds,partialPoints,finalKills,normalKills,timesDied,teammates);
        }
        void addWeighted(int factor,boolean won,int brokenBeds,int partialPoints,int finalKills,int normalKills,
                         int timesDied,UUID... teammates){
            if(factor<SizeLearning.MIN||factor>SizeLearning.MAX)throw new IllegalArgumentException("invalid factor");
            long score=MatchRating.points(brokenBeds,partialPoints,finalKills,normalKills);
            recentPoints=prepend(score,recentPoints,MatchRating.WINDOW);
            recentFactors=prepend(factor,recentFactors,MatchRating.WINDOW);
            sizeCorrection+=score*(factor-SizeLearning.ONE);
            recentTeams=prepend(List.of(teammates),recentTeams,MatchRating.TEAM_MEMORY);
            games++;
            if(won){wins++;streak++;best=Math.max(best,streak);}
            else streak=0;
            beds+=brokenBeds;partialBedPoints+=partialPoints;
            finals+=finalKills;kills+=normalKills;deaths+=timesDied;
        }
    }
    private final Map<UUID,Profile> profiles=new HashMap<>();
    private final ExecutorService io=Executors.newSingleThreadExecutor(Thread.ofPlatform().daemon(true).name("IslandBeds-stats").factory());
    private final Path dir;
    private final JavaPlugin plugin;
    private final Gson gson=new GsonBuilder().setPrettyPrinting().create();
    private final Gson compact=new Gson();
    private final SizeLearning learning;
    private final Path learningFile;
    Records(JavaPlugin plugin)throws IOException {
        this.plugin=plugin;
        dir=plugin.getDataFolder().toPath().resolve("players");
        Files.createDirectories(dir);
        learningFile=dir.resolveSibling("matchmaking.json");
        learning=loadLearning();
    }
    private SizeLearning loadLearning(){
        if(Files.isRegularFile(learningFile)){
            try{
                var saved=compact.fromJson(Files.readString(learningFile),SizeLearning.State.class);
                return new SizeLearning(saved);
            } catch(IOException|RuntimeException ex){
                plugin.getLogger().log(Level.WARNING,"无法读取人数修正数据，将使用中性系数重新学习。",ex);
            }
        }
        return new SizeLearning();
    }
    int sizeFactor(int starters){return learning.factor(starters);}
    void learn(int starters,Map<UUID,Long> scores){
        if(!learning.observe(starters,scores))return;
        var state=learning.snapshot();
        io.execute(()->{
            try{write(learningFile,compact.toJson(state));}
            catch(IOException|RuntimeException ex){plugin.getLogger().log(Level.SEVERE,"人数修正数据保存失败",ex);}
        });
    }
    Profile player(Player p){Profile v=get(p.getUniqueId());v.name=p.getName();return v;}
    Profile get(UUID id) {
        return profiles.computeIfAbsent(id,key->{
            Path path=dir.resolve(key+".json");
            if(Files.isRegularFile(path)) {
                try { Profile old=gson.fromJson(Files.readString(path),Profile.class);if(old!=null)return old; }
                catch(Exception e) {
                    plugin.getLogger().log(Level.SEVERE,"读取战绩失败 "+key,e);
                    try {Files.copy(path,path.resolveSibling(key+".bad-"+System.nanoTime()));}catch(IOException ignored){}
                }
            }
            return new Profile();
        });
    }
    void save(UUID id) {
        String data=gson.toJson(get(id));
        io.execute(()->{
            try{write(dir.resolve(id+".json"),data);}
            catch(IOException e){plugin.getLogger().log(Level.SEVERE,"战绩保存失败 "+id,e);}
        });
    }
    static void write(Path target,String text)throws IOException {
        Path temp=Files.createTempFile(target.getParent(),"pending-",".tmp");
        try {
            Files.writeString(temp,text);
            try {Files.move(temp,target,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);}
            catch(AtomicMoveNotSupportedException ex){Files.move(temp,target,StandardCopyOption.REPLACE_EXISTING);}
        } finally { Files.deleteIfExists(temp); }
    }
    void stats(Player p) {
        var s=player(p);
        Ui.say(p,"§e"+p.getName()+" §8· §f四队战绩");
        p.sendMessage(Ui.c("§7对局 §f"+s.games+"   §7胜场 §a"+s.wins+"   §7当前连胜 §6"+s.streak+"   §7最高 §e"+s.best));
        p.sendMessage(Ui.c("§7击杀 §f"+s.kills+"   §7最终击杀 §b"+s.finals+"   §7破床 §c"+s.beds+"   §7死亡 §f"+s.deaths));
    }
    @Override public void close() {
        io.shutdown();
        try { if(!io.awaitTermination(8,TimeUnit.SECONDS))plugin.getLogger().warning("战绩写入仍在进行"); }
        catch(InterruptedException e){Thread.currentThread().interrupt();}
    }
}
