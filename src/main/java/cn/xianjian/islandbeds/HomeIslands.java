package cn.xianjian.islandbeds;

import java.util.*;

/** Flood each original island in 3D, starting under the bed. Built bridges never change this map. */
final class HomeIslands {
    private record Cell(int x,int y,int z){}
    private final EnumMap<Side,Map<Integer,BitSet>> blocks=new EnumMap<>(Side.class);
    private final EnumMap<Side,BitSet> taskArea=new EnumMap<>(Side.class);
    private static final int RETURN_DISTANCE=10;

    HomeIslands(Field field,CenterZone terrain){
        for(var base:field.bases()){
            var start=base.foot();
            var part=new HashMap<Integer,BitSet>();
            BitSet area=new BitSet(),visited=new BitSet();
            var queue=new ArrayDeque<Cell>();
            visit(part,queue,terrain,start.x(),(int)Math.floor(start.y())-1,start.z());
            if(queue.isEmpty())throw new IllegalArgumentException(field.id()+" 找不到主岛地面 "+base.color());
            while(!queue.isEmpty()){
                var c=queue.removeFirst();
                // Only the first block in a terrain column has to expand its X/Z footprint.
                int key=CenterZone.index(c.x,c.z);
                if(!visited.get(key)){visited.set(key);extend(area,c.x,c.z);}
                visit(part,queue,terrain,c.x-1,c.y,c.z);
                visit(part,queue,terrain,c.x+1,c.y,c.z);
                visit(part,queue,terrain,c.x,c.y-1,c.z);
                visit(part,queue,terrain,c.x,c.y+1,c.z);
                visit(part,queue,terrain,c.x,c.y,c.z-1);
                visit(part,queue,terrain,c.x,c.y,c.z+1);
            }
            blocks.put(base.color(),part);
            taskArea.put(base.color(),area);
        }
    }

    private static void visit(Map<Integer,BitSet> part,Deque<Cell> queue,CenterZone terrain,int x,int y,int z){
        if(!terrain.occupied(x,y,z))return;
        var column=part.computeIfAbsent(CenterZone.index(x,z),ignored->new BitSet());
        if(column.get(y))return;
        column.set(y);
        queue.addLast(new Cell(x,y,z));
    }

    private static void extend(BitSet area,int x,int z){
        for(int dx=1-RETURN_DISTANCE;dx<RETURN_DISTANCE;dx++)
            for(int dz=1-RETURN_DISTANCE;dz<RETURN_DISTANCE;dz++)
                if(dx*dx+dz*dz<RETURN_DISTANCE*RETURN_DISTANCE&&CenterZone.valid(x+dx,z+dz))
                    area.set(CenterZone.index(x+dx,z+dz));
    }
    boolean nearIsland(Side team,int x,int z){
        return taskArea.get(team).get(CenterZone.index(x,z));
    }
    boolean contains(Side team,int x,int y,int z){
        var column=blocks.get(team).get(CenterZone.index(x,z));
        return column!=null&&y>=0&&column.get(y);
    }
}
