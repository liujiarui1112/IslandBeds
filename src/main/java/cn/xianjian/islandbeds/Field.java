package cn.xianjian.islandbeds;

import com.google.gson.Gson;
import org.bukkit.*;
import org.bukkit.block.Block;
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
    /** Centre of the entire forge pad. Even spans place the origin between blocks. */
    record Forge(double x,double y,double z){
        Location at(World world){return new Location(world,x+.5,y,z+.5);}
        double horizontal(Location p){return Math.hypot(x+.5-p.getX(),z+.5-p.getZ());}
    }
    /** The same block-centre convention as Point, with half-cell offsets for even-width counters. */
    record Stall(double x,double y,double z,int dx,int dz,double sign) {
        Stall {
            if(Math.max(Math.abs(dx),Math.abs(dz))!=1||!Double.isFinite(x+y+z+sign)||sign<0||sign>2)
                throw new IllegalArgumentException("商店坐标或朝向无效");
        }
        Location at(World world){
            return new Location(world,x+.5,y,z+.5).setDirection(new Vector(dx,0,dz));
        }
        Location label(World world){
            double offset=sign/Math.hypot(dx,dz);
            return new Location(world,x+.5+dx*offset,y+2.10,z+.5+dz*offset);
        }
        boolean protects(Location l){
            if(Math.abs(y-l.getY())>=3.2)return false;
            // Moving the trader behind the counter must not allow a block to seal the window.
            double u=l.getX()-x-.5,v=l.getZ()-z-.5;
            double t=Math.clamp((u*dx+v*dz)/(dx*dx+dz*dz),0.0,2.0/Math.hypot(dx,dz));
            u-=t*dx;v-=t*dz;
            return u*u+v*v<4;
        }
    }
    record Base(Side color,Point foot,Point head,Point chest,Point ender,Point spawn,Forge forge,Stall items,Stall upgrades) {
        boolean bed(Block b){return foot.same(b)||head.same(b);}
        boolean near(Location l){return spawn.distance2(l)<17*17 || foot.distance2(l)<11*11;}
        Location start(World w){return spawn.facing(w,foot);}
        // One row perpendicular to the rear axis of the home island, including diagonal layouts.
        Point puzzle(int slot,int limit){
            if(slot<0||slot>3)throw new IllegalArgumentException("场地编号须在 0 至 3");
            double dx=spawn.x-foot.x,dz=spawn.z-foot.z,length=Math.hypot(dx,dz);
            if(length==0)throw new IllegalStateException("出生点与床重叠");
            dx/=length;dz/=length;
            int distance=12;
            for(;;distance++){
                boolean away=true;
                for(int offset:new int[]{-21,-7,7,21}){
                    double x=spawn.x+dx*distance-dz*offset,z=spawn.z+dz*distance+dx*offset;
                    if(Math.max(Math.abs(x),Math.abs(z))<limit+9){away=false;break;}
                }
                if(away)break;
                if(distance>limit*3)throw new IllegalStateException("岛后没有合适位置");
            }
            // Occupy the inner pair first in small matches.
            int offset=new int[]{-7,7,-21,21}[slot];
            return new Point((int)Math.round(spawn.x+dx*distance-dz*offset),Math.floor(spawn.y),
                (int)Math.round(spawn.z+dz*distance+dx*offset));
        }
        Location start(World w,int slot) {
            var pos=start(w);
            // All team spawns have a clear cross of five floor blocks. Keep one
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
                || items.protects(l) || upgrades.protects(l)
                || chest.distance2(l)<1.8 || ender.distance2(l)<1.8;
        }
    }
    // Load the small index once. Terrain belongs to its live match, never to this index.
    static final Map<String,Field> CATALOGUE=load();
    private static Map<String,Field> load() {
        var map=new LinkedHashMap<String,Field>();
        var names=new HashSet<String>();
        try(var r=new InputStreamReader(Objects.requireNonNull(Field.class.getResourceAsStream("/maps/arenas.json")),StandardCharsets.UTF_8)) {
            for(var f:new Gson().fromJson(r,Field[].class)) {
                if(f.diamonds.isEmpty() || f.emeralds.isEmpty() || f.bases.size()!=4 ||
                    new HashSet<>(f.diamonds).size()!=f.diamonds.size() || new HashSet<>(f.emeralds).size()!=f.emeralds.size() ||
                    !Collections.disjoint(f.diamonds,f.emeralds) ||
                    f.bases.stream().map(Base::color).distinct().count()!=4 ||
                    !f.id.matches("[a-z0-9-]+") || f.name.isBlank() || !names.add(f.name) ||
                    map.putIfAbsent(f.id,f)!=null)
                    throw new IOException("场地参数不完整 "+f.id);
            }
            if(map.isEmpty())throw new IOException("缺少地图");
        } catch(IOException error){throw new UncheckedIOException(error);}
        return Collections.unmodifiableMap(map);
    }
    static String resolve(String input){
        String id=input.strip().toLowerCase(Locale.ROOT).replace(' ','-');
        if(CATALOGUE.containsKey(id))return id;
        String compact=id.replace("-","");
        for(var field:CATALOGUE.values())
            if(field.name.replace(" ","").equals(compact))return field.id;
        return id;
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
