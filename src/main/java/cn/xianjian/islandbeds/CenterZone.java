package cn.xianjian.islandbeds;

import java.util.*;

/** Static X/Z footprint of the main island, sampled from the unmodified arena template.
 * Heights are kept so an overhanging branch is not mistaken for a walkable shore. */
final class CenterZone {
    private static final int R=128,W=2*R+1;
    private final BitSet core=new BitSet(W*W),zone=new BitSet(W*W),land=new BitSet(W*W);
    private final int[] outward=new int[W*W+1];
    private int limit;
    // Heights remain sparse. The last slot is the off-map sentinel from index().
    static final int COLUMNS=W*W;
    private final BitSet[] solids=new BitSet[COLUMNS+1],occupied=new BitSet[COLUMNS+1];
    private final BitSet pathArea=new BitSet(COLUMNS);
    final String name;
    CenterZone(String name){this.name=name;}
    static boolean valid(int x,int z){return x>=-R&&x<=R&&z>=-R&&z<=R;}
    static int index(int x,int z){
        if(!valid(x,z))return W*W;
        return (x+R)*W+z+R;
    }
    void sample(int x,int y,int z,boolean solid){
        sample(x,y,z,solid,solid);
    }
    void sample(int x,int y,int z,boolean solid,boolean walkable){
        int k=index(x,z);
        if(k==W*W||y<0)return;
        if(occupied[k]==null)occupied[k]=new BitSet();
        occupied[k].set(y);
        if(!solid)return;
        if(walkable){
            if(solids[k]==null)solids[k]=new BitSet();
            solids[k].set(y);
        }
        // The elevated crane booms in Build Site project all the way toward home bases.
        // Permanent walkways on the Eastwood layout reach the diamond islands.
        if(name.equals("build-site")&&y>80)return;
        if((name.equals("orientwood")||name.equals("eastwood"))&&Math.max(Math.abs(x),Math.abs(z))>23)return;
        land.set(k);
    }
    void finish(List<Field.Point> emeralds,int margin){
        var todo=new ArrayDeque<Integer>();
        for(var p:emeralds){
            int k=index(p.x(),p.z());
            if(!land.get(k))throw new IllegalArgumentException("中岛定位失败 "+name);
            if(!core.get(k)){core.set(k);todo.add(k);}
        }
        // Seed the detached central platforms too. Stop before the first
        // outlying island and follow each platform's actual footprint.
        int reach=switch(name){
            case "invasion" -> 32;
            case "usagi" -> 19;
            case "katsu","horizon" -> 25;
            default -> 0;
        };
        if(reach>0){
            for(int x=-reach;x<=reach;x++)for(int z=-reach;z<=reach;z++){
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
        Arrays.fill(outward,Integer.MAX_VALUE);limit=margin*margin;
        for(int k=core.nextSetBit(0);k>=0;k=core.nextSetBit(k+1)){
            int x=k/W-R,z=k%W-R;
            for(int dx=-margin;dx<=margin;dx++)for(int dz=-margin;dz<=margin;dz++)
                if(dx*dx+dz*dz<=limit){
                    int col=index(x+dx,z+dz);
                    zone.set(col);outward[col]=Math.min(outward[col],dx*dx+dz*dz);
                }
        }
        zone.clear(W*W);
        // Paths stop at the cleanup boundary, but a step or a corner check can
        // read an adjacent column just beyond it, including a diagonal.
        for(int k=zone.nextSetBit(0);k>=0;k=zone.nextSetBit(k+1)){
            int x=k/W-R,z=k%W-R;
            for(int dx=-1;dx<=1;dx++)for(int dz=-1;dz<=1;dz++)
                pathArea.set(index(x+dx,z+dz));
        }
        pathArea.clear(COLUMNS);
        for(int k=0;k<COLUMNS;k++){
            var column=solids[k];
            if(column==null)continue;
            var all=occupied[k];
            for(int y=column.nextSetBit(0);y>=0;y=column.nextSetBit(y+1))
                if(all.get(y+1)||all.get(y+2))column.clear(y);
        }
        land.clear();
    }
    boolean pathColumn(int x,int z){return pathArea.get(index(x,z));}
    boolean inside(int x,int z){return zone.get(index(x,z));}
    boolean middle(int x,int z){return core.get(index(x,z));}
    int distanceSquared(int x,int z){return outward[index(x,z)];}
    boolean edge(int x,int z){return distanceSquared(x,z)==limit;}
    boolean occupied(int x,int y,int z){
        var f=occupied[index(x,z)];return f!=null&&y>=0&&f.get(y);
    }
    boolean clear(int x,int y,int z){
        var bs=occupied[index(x,z)];return bs==null||!bs.get(y+1)&&!bs.get(y+2);
    }
    boolean surface(int x,int y,int z){
        var f=solids[index(x,z)];return f!=null&&y>=0&&f.get(y);
    }
    int ground(int x,int z,int target){
        var f=solids[index(x,z)];return f==null||target<0?-1:f.previousSetBit(target);
    }
    int size(){return core.cardinality();}
}
