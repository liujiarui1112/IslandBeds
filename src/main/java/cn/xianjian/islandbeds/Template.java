package cn.xianjian.islandbeds;

import org.bukkit.*;
import org.bukkit.block.Biome;
import org.bukkit.block.data.BlockData;
import org.bukkit.generator.*;
import org.bukkit.plugin.java.JavaPlugin;
import java.io.*;
import java.util.*;
import java.util.concurrent.CompletableFuture;

/** Immutable, read-only chunk source. Only block data is present in a template. */
final class Template extends ChunkGenerator {
    private final BlockData[] palette;
    private final Map<Integer,int[]> chunks;
    private final int y;

    Template(JavaPlugin plugin,String id,int y) throws IOException {
        this.y=y;
        Map<Integer,int[]> packed=new HashMap<>();
        String path="maps/"+id+".ibm";
        try(var in=new DataInputStream(new BufferedInputStream(Objects.requireNonNull(plugin.getResource(path),path)))) {
            if(in.readInt()!=0x49424D31)throw new IOException("未知地图格式 "+id);
            palette=new BlockData[in.readUnsignedShort()];
            for(int i=0;i<palette.length;i++) {
                String data=in.readUTF();
                try { palette[i]=Bukkit.createBlockData("minecraft:"+data); }
                catch(IllegalArgumentException ex) { throw new IOException(id+" 无效方块 "+data,ex); }
            }
            int count=in.readUnsignedShort();
            for(int n=0;n<count;n++) {
                int x=in.readByte(), z=in.readByte(), size=in.readInt();
                if(size<0||size>65536)throw new IOException("区块数据异常");
                int[] a=new int[size];
                for(int i=0;i<size;i++) {
                    a[i]=in.readInt();
                    if((a[i]&65535)>=palette.length)throw new IOException("无效调色板索引");
                }
                packed.put(key(x,z),a);
            }
            if(in.read()!=-1 || packed.size()!=count)throw new IOException("区块数量异常");
        }
        chunks=Map.copyOf(packed);
    }
    CenterZone center(Field map){
        var zone=new CenterZone(map.id());
        boolean[] solid=new boolean[palette.length],walkable=new boolean[palette.length],passable=new boolean[palette.length];
        for(int i=0;i<solid.length;i++){
            Material m=palette[i].getMaterial();
            String n=m.name();
            solid[i]=m.isSolid();
            // Eastwood spawns on carpet. Ground decorations below knee height
            // and vegetation must not seal the way out of a base.
            passable[i]=n.endsWith("_CARPET")||n.endsWith("_TORCH")||m==Material.TORCH||
                    m==Material.SHORT_GRASS||m==Material.TALL_GRASS||m==Material.DEAD_BUSH||
                    n.endsWith("_WALL_SIGN");
            walkable[i]=solid[i]&&!n.endsWith("_FENCE")&&!n.endsWith("_WALL")&&!n.endsWith("_PANE");
        }
        for(var e:chunks.entrySet()){
            int x=(e.getKey()>>16)*16,z=(short)(int)e.getKey()*16;
            for(int v:e.getValue())if((v>>>24)<y-3&&!passable[v&65535])
                zone.sample(x+((v>>>16)&15),v>>>24,z+((v>>>20)&15),solid[v&65535],walkable[v&65535]);
        }
        zone.finish(map.emeralds(),10);
        return zone;
    }
    private static int key(int x,int z){return x<<16|(z&65535);}
    @Override public void generateNoise(WorldInfo info,Random random,int x,int z,ChunkData out) {
        if(Math.abs(x)>32||Math.abs(z)>32)return;
        int[] blocks=chunks.get(key(x,z));
        if(blocks==null)return;
        for(int v:blocks) out.setBlock((v>>>16)&15,v>>>24,(v>>>20)&15,palette[v&65535]);
    }
    @Override public BiomeProvider getDefaultBiomeProvider(WorldInfo info) {
        return new BiomeProvider() {
            @Override public Biome getBiome(WorldInfo i,int x,int y,int z){return Biome.PLAINS;}
            @Override public List<Biome> getBiomes(WorldInfo i){return List.of(Biome.PLAINS);}
        };
    }
    @Override public Location getFixedSpawnLocation(World w,Random random) {
        return new Location(w,.5,y+.05,.5);
    }
    CompletableFuture<Void> prepare(World w,JavaPlugin plugin) {
        var jobs = new ArrayList<CompletableFuture<?>>();
        for(int k:chunks.keySet()) {
            int x=k>>16,z=(short)k;
            jobs.add(w.getChunkAtAsync(x,z,true).thenAccept(c->{
                // Paper completes chunk loads on the primary thread.
                if(plugin.isEnabled() && Bukkit.getWorld(w.getUID())==w)
                    c.addPluginChunkTicket(plugin);
            }));
        }
        return CompletableFuture.allOf(jobs.toArray(CompletableFuture<?>[]::new));
    }
    void clearWaitingRoom(World w) {
        for(var e:chunks.entrySet()) {
            int x=(e.getKey()>>16)*16, z=(short)(int)e.getKey()*16;
            for(int v:e.getValue()) if((v>>>24)>=y-3)
                w.getBlockAt(x+((v>>>16)&15),v>>>24,z+((v>>>20)&15)).setType(Material.AIR,false);
        }
    }
}
