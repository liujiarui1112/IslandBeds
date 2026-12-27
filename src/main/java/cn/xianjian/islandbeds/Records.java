package cn.xianjian.islandbeds;

import com.google.gson.*;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.logging.Level;

/** Only immutable strings cross onto the disk writer. Writes are ordered and atomic. */
final class Records implements AutoCloseable {
    static final class Profile {
        String name="";
        int games,wins,kills,finals,beds,deaths;
        long partialBedPoints;
        int streak,best;
        List<String> favorites;

        // Derive from the existing totals, including games played before matchmaking
        // was introduced. A real zero after one game is different from no history.
        OptionalLong ratingHundredths(){
            if(games<=0)return OptionalLong.empty();
            long total=partialBedPoints+5L*beds+3L*finals+kills;
            return OptionalLong.of(TeamBalancer.mean(total*100L,games));
        }
        void addGame(boolean won,int brokenBeds,int partialPoints,int finalKills,int normalKills,int timesDied){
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
    Records(JavaPlugin plugin)throws IOException {
        this.plugin=plugin;
        dir=plugin.getDataFolder().toPath().resolve("players");
        Files.createDirectories(dir);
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
