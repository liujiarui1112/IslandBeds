package cn.xianjian.islandbeds;

import org.bukkit.*;
import org.bukkit.plugin.java.JavaPlugin;
import io.papermc.paper.math.Position;
import java.util.*;
import java.io.*;
import java.nio.file.*;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.concurrent.CompletableFuture;
import java.util.logging.Level;

/** Dedicated Paper dimensions. An arena never writes into the lobby or a player's home world. */
final class Worlds {
    static final String NS="islandbeds";
    private static final String STAMP=".islandbeds-round";
    private final JavaPlugin plugin;
    final Map<String,Field> maps=Field.CATALOGUE;
    record Layout(Template template,CenterZone center,HomeIslands homes,Map<Side,TaskSites> sites){}
    private final Map<UUID,Path> ephemeral=new HashMap<>();
    private Path namespaceDir;

    Worlds(JavaPlugin plugin) {
        this.plugin=plugin;
    }
    // A match owns all derived terrain. Seasonal variants can have identical
    // base coordinates but different walkable surfaces and patrol routes.
    Layout load(Field field) throws IOException {
        var generator=new Template(plugin,field.id(),field.waitingY());
        var zone=generator.center(field);
        for(var point:field.diamonds())if(zone.middle(point.x(),point.z()))
            throw new IOException("中岛与钻石岛识别重叠 "+field.id());
        var islands=new HomeIslands(field,zone);
        var sites=new EnumMap<Side,TaskSites>(Side.class);
        for(var base:field.bases()){
            var tasks=new TaskSites(base,islands,zone);
            if(tasks.floor.size()<5)throw new IOException("基地任务点不足 "+field.id()+" "+base.color());
            sites.put(base.color(),tasks);
        }
        return new Layout(generator,zone,islands,Map.copyOf(sites));
    }
    static boolean managed(World w){
        return w!=null&&w.getKey().getNamespace().equals(NS)&&w.getKey().getKey().startsWith("round_");
    }
    private World create(String key,Template generator,Position spawn) {
        var wkey=new NamespacedKey(NS,key);
        World w=Bukkit.getWorld(wkey);
        if(w!=null)throw new IllegalStateException("场地已占用");
        if(w==null) w=WorldCreator.ofKey(wkey).generateStructures(false).generator(generator)
            .type(WorldType.FLAT).forcedSpawnPosition(spawn,0,0).createWorld();
        if(w==null||!w.getKey().equals(wkey))throw new IllegalStateException("无法创建独立游戏世界 "+wkey);
        w.setAutoSave(false); w.setTime(5500);w.setStorm(false);w.setThundering(false);
        w.setGameRule(GameRules.SPAWN_MOBS,false);
        w.setGameRule(GameRules.MOB_DROPS,false);
        w.setGameRule(GameRules.BLOCK_DROPS,false);
        w.setGameRule(GameRules.MOB_GRIEFING,false);
        w.setGameRule(GameRules.ADVANCE_WEATHER,false);
        w.setGameRule(GameRules.ADVANCE_TIME,false);
        w.setGameRule(GameRules.RANDOM_TICK_SPEED,0);
        w.setGameRule(GameRules.FIRE_SPREAD_RADIUS_AROUND_PLAYER,0);
        w.setGameRule(GameRules.KEEP_INVENTORY,true);
        w.setGameRule(GameRules.IMMEDIATE_RESPAWN,true);
        w.setGameRule(GameRules.SHOW_DEATH_MESSAGES,false);
        w.setGameRule(GameRules.SHOW_ADVANCEMENT_MESSAGES,false);
        w.setGameRule(GameRules.SPECTATORS_GENERATE_CHUNKS,false);
        w.setGameRule(GameRules.RESPAWN_RADIUS,0);
        w.setGameRule(GameRules.LOCATOR_BAR,false);
        w.setGameRule(GameRules.WATER_SOURCE_CONVERSION,false);
        w.setGameRule(GameRules.PVP,true);
        w.setSpawnLocation(generator.getFixedSpawnLocation(w,new Random(0)));
        w.setDifficulty(Difficulty.NORMAL);
        w.setViewDistance(Math.min(10,Bukkit.getViewDistance()));
        w.setSimulationDistance(Math.max(3,Math.min(5,Bukkit.getSimulationDistance())));
        return w;
    }
    private void discoverDirectory(Path path,String id) throws IOException {
        if(namespaceDir!=null||!path.endsWith(Path.of("dimensions",NS,id))||
                Files.isSymbolicLink(path)||Files.isSymbolicLink(path.getParent()))return;
        namespaceDir=path.getParent();
        try(var ds=Files.newDirectoryStream(namespaceDir,"round_*")){
            for(Path p:ds)if(!p.equals(path))removeOwned(p);
        }
    }
    World arena(Field field,Layout layout) throws IOException {
        String id="round_"+UUID.randomUUID().toString().replace("-","");
        var w=create(id,layout.template(),Position.block(0,field.waitingY(),0));
        var border=w.getWorldBorder();
        // Building, pearls and spectators use Field.inBounds. Keep the striped
        // border out of view at bases until the final shrinking phase.
        border.setCenter(.5,.5); border.setSize(2*field.limit()+257);
        border.setWarningDistance(2);border.setDamageBuffer(0);border.setDamageAmount(2);
        Path path=w.getWorldPath().toAbsolutePath().normalize();
        discoverDirectory(path,id);
        if(namespaceDir!=null && path.equals(namespaceDir.resolve(id)) && !Files.isSymbolicLink(path)) {
            try {
                Files.createDirectories(path);
                Files.writeString(path.resolve(STAMP),id,StandardOpenOption.CREATE_NEW);
                ephemeral.put(w.getUID(),path);
            } catch(IOException ex) {
                Bukkit.unloadWorld(w,false);throw ex;
            }
        }
        return w;
    }
    CompletableFuture<Void> prepare(World w,Field field,Layout layout){
        var jobs=new ArrayList<CompletableFuture<?>>();
        jobs.add(layout.template().prepare(w,plugin));
        var seen=new HashSet<Long>();
        for(var base:field.bases())for(int i=0;i<4;i++){
            var at=base.puzzle(i,field.limit());
            for(int x=(at.x()-4)>>4;x<=(at.x()+3)>>4;x++)for(int z=(at.z()-4)>>4;z<=(at.z()+4)>>4;z++){
                if(!seen.add(((long)x<<32)|(z&0xffffffffL)))continue;
                jobs.add(w.getChunkAtAsync(x,z,true).thenAccept(c->{
                    if(plugin.isEnabled()&&Bukkit.getWorld(w.getUID())==w)c.addPluginChunkTicket(plugin);
                }));
            }
        }
        return CompletableFuture.allOf(jobs.toArray(CompletableFuture<?>[]::new));
    }
    private boolean active(Path p) {return Bukkit.getWorld(new NamespacedKey(NS,p.getFileName().toString()))!=null;}
    void close(World w) {
        if(w==null || !managed(w) || Bukkit.getWorld(w.getUID())!=w)return;
        if(!w.getPlayers().isEmpty()) {
            plugin.getLogger().warning("场地内仍有玩家，暂不卸载 "+w.getKey());return;
        }
        w.removePluginChunkTickets(plugin);
        Path path=ephemeral.get(w.getUID());
        if(Bukkit.unloadWorld(w,false)) {
            ephemeral.remove(w.getUID());
            if(path!=null)removeOwned(path);
        } else plugin.getLogger().warning("未能卸载场地，已保留临时副本 "+w.getKey());
    }
    private void removeOwned(Path p) {
        // Exact parent, random key, ownership marker, unmounted world, no link following.
        if(namespaceDir==null||!p.normalize().getParent().equals(namespaceDir)||
            !p.getFileName().toString().matches("round_[a-f0-9]{32}")||Files.isSymbolicLink(p)||active(p))return;
        Path stamp=p.resolve(STAMP);
        try {
            if(!Files.isRegularFile(stamp,LinkOption.NOFOLLOW_LINKS)|| Files.size(stamp)>64 ||
                !Files.readString(stamp).equals(p.getFileName().toString()))return;
            Files.walkFileTree(p,new SimpleFileVisitor<>() {
                @Override public FileVisitResult visitFile(Path file,BasicFileAttributes attrs)throws IOException {
                    if(!file.equals(stamp))Files.delete(file);
                    return FileVisitResult.CONTINUE;
                }
                @Override public FileVisitResult postVisitDirectory(Path dir,IOException ex)throws IOException {
                    if(ex!=null)throw ex;
                    if(dir.equals(p))Files.deleteIfExists(stamp);
                    Files.delete(dir);
                    return FileVisitResult.CONTINUE;
                }
            });
        } catch(IOException ex){plugin.getLogger().warning("临时副本将在下次启动时清理 "+p+" "+ex.getMessage());}
    }
}

