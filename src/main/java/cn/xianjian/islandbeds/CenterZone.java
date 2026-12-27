package cn.xianjian.islandbeds;

import java.util.*;

/** Static X/Z footprint of the main island, sampled from the unmodified arena template.
 * Heights are kept so an overhanging branch is not mistaken for a walkable shore. */
final class CenterZone {
    private static final int R=128,W=2*R+1;
    private final BitSet core=new BitSet(W*W),zone=new BitSet(W*W),land=new BitSet(W*W);
    private final Map<Integer,BitSet> solids=new HashMap<>();
    private final Map<Integer,BitSet> occupied=new HashMap<>();
    final String name;
    CenterZone(String name){this.name=name;}
    static int index(int x,int z){
        if(x< -R||x>R||z< -R||z>R)return W*W;
        return (x+R)*W+z+R;
    }
    void sample(int x,int y,int z,boolean solid){
        sample(x,y,z,solid,solid);
    }
    void sample(int x,int y,int z,boolean solid,boolean walkable){
        int k=index(x,z);
        if(k==W*W||y<0)return;
        occupied.computeIfAbsent(k,i->new BitSet()).set(y);
        if(!solid)return;
        if(walkable)solids.computeIfAbsent(k,i->new BitSet()).set(y);
        // The elevated crane booms in Build Site project all the way toward home bases.
        // In Eastwood permanent diagonal walkways touch the four diamond islands.
        if(name.equals("build-site")&&y>80)return;
        if(name.equals("eastwood")&&Math.max(Math.abs(x),Math.abs(z))>23)return;
        land.set(k);
    }
    void finish(List<Field.Point> emeralds,int margin){
        var todo=new ArrayDeque<Integer>();
        for(var p:emeralds){
            int k=index(p.x(),p.z());
            if(!land.get(k))throw new IllegalArgumentException("中岛定位失败 "+name);
            if(!core.get(k)){core.set(k);todo.add(k);}
        }
        // The central part of Invasion is split across four disconnected pieces.
        if(name.equals("invasion")){
            for(int x=-32;x<=32;x++)for(int z=-32;z<=32;z++){
                int k=index(x,z);
                if(land.get(k)&&!core.get(k)){core.set(k);todo.add(k);}
            }
        }
        while(!todo.isEmpty()){
            int k=todo.removeFirst(),x=k/W-R,z=k%W-R;
            for(int dx=-1;dx<=1;dx++)for(int dz=-1;dz<=1;dz++){
                int n=index(x+dx,z+dz);
                if(land.get(n)&&!core.get(n)){core.set(n);todo.addLast(n);}
            }
        }
        for(int k=core.nextSetBit(0);k>=0;k=core.nextSetBit(k+1)){
            int x=k/W-R,z=k%W-R;
            for(int dx=-margin;dx<=margin;dx++)for(int dz=-margin;dz<=margin;dz++)
                if(dx*dx+dz*dz<=margin*margin)zone.set(index(x+dx,z+dz));
        }
        zone.clear(W*W);
        for(var entry:solids.entrySet()){
            var column=entry.getValue();var all=occupied.get(entry.getKey());
            for(int y=column.nextSetBit(0);y>=0;y=column.nextSetBit(y+1))
                if(all.get(y+1)||all.get(y+2))column.clear(y);
        }
        land.clear();
    }
    boolean inside(int x,int z){return zone.get(index(x,z));}
    boolean middle(int x,int z){return core.get(index(x,z));}
    boolean occupied(int x,int y,int z){
        var f=occupied.get(index(x,z));return f!=null&&y>=0&&f.get(y);
    }
    boolean clear(int x,int y,int z){
        var bs=occupied.get(index(x,z));return bs==null||!bs.get(y+1)&&!bs.get(y+2);
    }
    boolean surface(int x,int y,int z){
        var f=solids.get(index(x,z));return f!=null&&y>=0&&f.get(y);
    }
    int ground(int x,int z,int target){
        var f=solids.get(index(x,z));return f==null||target<0?-1:f.previousSetBit(target);
    }
    int size(){return core.cardinality();}
}
