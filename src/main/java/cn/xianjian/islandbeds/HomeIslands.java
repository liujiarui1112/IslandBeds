package cn.xianjian.islandbeds;

import java.util.*;

/** Flood each original island in 3D, starting under the bed. Built bridges never change this map. */
final class HomeIslands {
    private record Span(int x,int z,int bottom,int top){}
    private final EnumMap<Side,Map<Integer,BitSet>> blocks=new EnumMap<>(Side.class);
    private final EnumMap<Side,BitSet> taskArea=new EnumMap<>(Side.class);
    private static final int RETURN_DISTANCE=10;

    HomeIslands(Field field,CenterZone terrain){
        // Reuse a direct lookup table while flooding. Only occupied columns are
        // retained in the four small island maps after construction.
        var columns=new BitSet[CenterZone.COLUMNS];
        var queue=new ArrayDeque<Span>();
        for(var base:field.bases()){
            var start=base.foot();
            var part=new HashMap<Integer,BitSet>();
            BitSet area=new BitSet();
            visit(columns,queue,terrain,start.x(),(int)Math.floor(start.y())-1,start.z());
            if(queue.isEmpty())throw new IllegalArgumentException(field.id()+" 找不到主岛地面 "+base.color());
            while(!queue.isEmpty()){
                var c=queue.removeFirst();
                int key=CenterZone.index(c.x,c.z);
                if(part.putIfAbsent(key,columns[key])==null)extend(area,c.x,c.z);
                for(int y=c.bottom;y<=c.top;y++){
                    visit(columns,queue,terrain,c.x-1,y,c.z);
                    visit(columns,queue,terrain,c.x+1,y,c.z);
                    visit(columns,queue,terrain,c.x,y,c.z-1);
                    visit(columns,queue,terrain,c.x,y,c.z+1);
                }
            }
            blocks.put(base.color(),part);
            taskArea.put(base.color(),area);
            for(int key:part.keySet())columns[key]=null;
        }
    }

    // A continuous vertical run is already connected. Queue it once and only
    // expand sideways. Air gaps still separate e.g. a roof from the ground.
    private static void visit(BitSet[] columns,Deque<Span> queue,CenterZone terrain,int x,int y,int z){
        if(!terrain.occupied(x,y,z))return;
        int key=CenterZone.index(x,z);
        BitSet column=columns[key];
        if(column==null)columns[key]=column=new BitSet();
        if(column.get(y))return;
        int bottom=y,top=y;
        while(terrain.occupied(x,bottom-1,z))bottom--;
        while(terrain.occupied(x,top+1,z))top++;
        column.set(bottom,top+1);
        queue.addLast(new Span(x,z,bottom,top));
    }

    private static void extend(BitSet area,int x,int z){
        for(int dx=1-RETURN_DISTANCE;dx<RETURN_DISTANCE;dx++)
            for(int dz=1-RETURN_DISTANCE;dz<RETURN_DISTANCE;dz++)
                if(dx*dx+dz*dz<RETURN_DISTANCE*RETURN_DISTANCE&&CenterZone.valid(x+dx,z+dz))
                    area.set(CenterZone.index(x+dx,z+dz));
    }
    // Use the original island footprint, even on blocks placed above it. A bridge
    // over the void does not expand an island. This is evaluated only on summon.
    GuardZone guardZone(Side owner,int x,int z){
        int column=CenterZone.index(x,z);
        for(var island:blocks.entrySet()){
            if(island.getValue().containsKey(column))return island.getKey()==owner ? GuardZone.HOME : GuardZone.ENEMY;
        }
        return GuardZone.PUBLIC;
    }
    boolean nearIsland(Side team,int x,int z){
        return taskArea.get(team).get(CenterZone.index(x,z));
    }
    boolean contains(Side team,int x,int y,int z){
        var column=blocks.get(team).get(CenterZone.index(x,z));
        return column!=null&&y>=0&&column.get(y);
    }
}
