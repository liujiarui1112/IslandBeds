package cn.xianjian.islandbeds;

import com.google.gson.Gson;
import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.util.Vector;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

record Field(String id,String name,int waitingY,int limit,int voidY,int ceiling,
             List<Base> bases,List<Point> diamonds,List<Point> emeralds) {
    record Point(int x,double y,int z) {
        Location at(World w){return new Location(w,x+.5,y,z+.5);}
        Block block(World w){return w.getBlockAt(x,(int)Math.floor(y),z);}
        boolean same(Block b){return b.getX()==x && b.getY()==(int)Math.floor(y) && b.getZ()==z;}
        double distance2(Location l) {
            double dx=x+.5-l.getX(),dy=y-l.getY(),dz=z+.5-l.getZ();
            return dx*dx+dy*dy+dz*dz;
        }
        double horizontal(Location l){return Math.hypot(x+.5-l.getX(), z+.5-l.getZ());}
        Location facing(World w,Point target) {
            return at(w).setDirection(new Vector(target.x-x,0,target.z-z));
        }
    }
    record Base(Side color,Point foot,Point head,Point chest,Point ender,Point spawn,Point forge,Point items,Point upgrades) {
        boolean bed(Block b){return foot.same(b)||head.same(b);}
        boolean near(Location l){return spawn.distance2(l)<17*17 || foot.distance2(l)<11*11;}
        Location start(World w){return spawn.facing(w,foot);}
        Location start(World w,int slot) {
            var pos=start(w);
            // All 24 team spawns have a clear cross of five floor blocks. Keep one
            // player at the anchor, two at its sides, and the last one behind.
            int x=foot.x-spawn.x,z=foot.z-spawn.z;
            int fx=Math.abs(x)>Math.abs(z)?Integer.signum(x):0;
            int fz=fx==0?Integer.signum(z):0;
            switch(slot){
                case 1 -> pos.add(fz,0,-fx);
                case 2 -> pos.add(-fz,0,fx);
                case 3 -> pos.add(-fx,0,-fz);
            }
            if(slot!=0)pos.setY(pos.getBlockY()+(pos.getBlock().getType().name().endsWith("_CARPET")?.0625:0));
            return pos.add(0,.025,0);
        }
        boolean safeZone(Location l) {
            return (spawn.horizontal(l)<2.2 && Math.abs(spawn.y-l.getY())<3.2)
                || (forge.horizontal(l)<2.6 && Math.abs(forge.y-l.getY())<4)
                || (items.horizontal(l)<2 && Math.abs(items.y-l.getY())<3.2)
                || (upgrades.horizontal(l)<2 && Math.abs(upgrades.y-l.getY())<3.2)
                || chest.distance2(l)<1.8 || ender.distance2(l)<1.8;
        }
    }
    static Map<String,Field> load(JavaPlugin plugin) throws IOException {
        var map=new LinkedHashMap<String,Field>();
        try(var r=new InputStreamReader(Objects.requireNonNull(plugin.getResource("maps/arenas.json")),StandardCharsets.UTF_8)) {
            for(var f:new Gson().fromJson(r,Field[].class)) {
                if(f.diamonds.size()!=4 || f.emeralds.size()!=2 || f.bases.size()!=4 ||
                    f.bases.stream().map(Base::color).distinct().count()!=4 || !Rules.MAPS.contains(f.id))
                    throw new IOException("场地参数不完整 "+f.id);
                map.put(f.id,f);
            }
        }
        if(!map.keySet().containsAll(Rules.MAPS))throw new IOException("缺少地图");
        return map;
    }
    Location waiting(World w){return new Location(w,.5,waitingY+.08,.5,0,7);}
    Location waiting(World w,int slot){
        double angle=Math.PI*2*((slot*5)%Rules.CAP)/Rules.CAP;
        double dx=Math.sin(angle)*3.35,dz=Math.cos(angle)*3.35;
        var pos=waiting(w).add(dx,0,dz);
        pos.setYaw((float)-Math.toDegrees(angle)+(slot%4==0?-34:0));pos.setPitch(14);
        return pos;
    }
    boolean inBounds(Location l){return Math.max(Math.abs(l.getX()-.5),Math.abs(l.getZ()-.5))<limit;}
}
