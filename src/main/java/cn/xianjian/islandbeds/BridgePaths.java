package cn.xianjian.islandbeds;

import java.util.*;

/** Plan the next cleanup using only the template and an immutable snapshot
 * of surviving construction. No world/chunk reads are needed during search. */
final class BridgePaths {
    static final int LIMIT=3;
    record Cell(int x,int y,int z){
        Cell step(int dx,int dy,int dz){return new Cell(x+dx,y+dy,z+dz);}
    }
    private record Step(Cell to,int dir){}
    private record Visit(Cell at,int dir,int cost,Visit prev,Cell approach){}
    private static final int[] DX={1,0,-1,0,1,1,-1,-1},DZ={0,1,0,-1,1,-1,1,-1};
    private static final Comparator<Visit> ORDER=Comparator.comparingInt(Visit::cost)
        .thenComparingInt(v->v.at.x).thenComparingInt(v->v.at.z)
        .thenComparingInt(v->v.at.y).thenComparingInt(Visit::dir);
    private final CenterZone zone;
    private final Map<Cell,Side> floor;
    private final Map<Side,Cell> starts=new EnumMap<>(Side.class);
    // All teams see the same surfaces. Only material preference and starting point vary.
    private final Map<Cell,List<Step>> edges=new HashMap<>();
    private final Map<Cell,Cell> groups=new HashMap<>();
    private final Set<Cell> removable=new HashSet<>();

    BridgePaths(CenterZone zone,Map<Cell,Side> built,List<Field.Base> bases){
        this.zone=zone;
        floor=built;
        for(var b:bases){
            var s=b.spawn();
            starts.put(b.color(),new Cell(s.x(),(int)Math.floor(s.y())-1,s.z()));
        }
        for(Cell p:built.keySet())if(zone.inside(p.x,p.z))removable.add(p);
    }
    private boolean blocked(int x,int y,int z){
        return zone.occupied(x,y,z)||floor.containsKey(new Cell(x,y,z));
    }
    private boolean stand(Cell p){
        if(!zone.surface(p.x,p.y,p.z)&&!(floor.containsKey(p)&&zone.clear(p.x,p.y,p.z)))return false;
        return !floor.containsKey(p.step(0,1,0))&&!floor.containsKey(p.step(0,2,0));
    }
    private boolean landing(Cell p){
        return zone.middle(p.x,p.z)&&zone.surface(p.x,p.y,p.z);
    }
    private boolean corner(Cell a,Cell b,int dx,int dz){
        // Keep an existing bend rather than deleting the connecting stair.
        for(int y=Math.max(a.y,b.y)-1;y<=Math.min(a.y,b.y)+1;y++){
            if(stand(new Cell(a.x+dx,y,a.z))||stand(new Cell(a.x,y,a.z+dz)))return true;
        }
        return false;
    }
    private boolean wall(int x,int y,int z){
        return blocked(x,y+1,z)||blocked(x,y+2,z);
    }
    private List<Step> neighbors(Cell a){
        var known=edges.get(a);
        if(known!=null)return known;
        var steps=new ArrayList<Step>(6);
        for(int dir=0;dir<8;dir++){
            int dx=DX[dir],dz=DZ[dir];
            for(int dy=-1;dy<=1;dy++){
                Cell b=a.step(dx,dy,dz);
                if(!stand(b))continue;
                // A step up also needs space for the jumping player's head.
                if(dy>0&&blocked(a.x,a.y+3,a.z)||dy<0&&blocked(b.x,b.y+3,b.z))continue;
                if(dir>=4){
                    int high=Math.max(a.y,b.y);
                    if(wall(b.x,high,a.z)||wall(a.x,high,b.z))continue;
                    if((removable.contains(a)||removable.contains(b))&&corner(a,b,dx,dz))continue;
                }
                steps.add(new Step(b,dir));
            }
        }
        edges.put(a,steps);
        return steps;
    }
    // Flood across the actual deck, never across empty space, natural ground,
    // or a common stem beyond the cleanup boundary. Even a very wide deck has
    // just one identifier, independent of wool colour or number of builders.
    private Cell deck(Cell seed){
        Cell known=groups.get(seed);
        if(known!=null)return known;
        var todo=new ArrayDeque<Cell>();
        groups.put(seed,seed);todo.add(seed);
        while(!todo.isEmpty()){
            for(var step:neighbors(todo.removeFirst())){
                Cell b=step.to;
                if(removable.contains(b)&&groups.putIfAbsent(b,seed)==null)todo.addLast(b);
            }
        }
        return seed;
    }
    private static int cost(Visit v,Step s,Side builder,Side side){
        return v.cost+(s.dir<4?10:15)+(v.dir>=0&&s.dir!=v.dir?6:0)
            +(s.to.y!=v.at.y?4:0)+(builder!=null&&builder!=side?14:0);
    }
    // Check the entire walk against the proposed post-cleanup floor. Removing
    // other blocks cannot reduce the headroom already checked by neighbors().
    private boolean survives(Visit end,Cell start,Set<Cell> keep){
        if(!landing(end.at))return false;
        for(Visit v=end;v!=null;v=v.prev){
            if(removable.contains(v.at)&&!keep.contains(v.at))return false;
            if(v.prev==null)return v.at.equals(start);
            if(!neighbors(v.prev.at).contains(new Step(v.at,v.dir)))return false;
        }
        return false;
    }
    private int choose(Side side,Set<Cell> keep,Set<Cell> locked){
        Cell start=starts.get(side);
        if(start==null||removable.isEmpty()||!stand(start))return 0;
        var queue=new PriorityQueue<>(ORDER);
        var best=new HashMap<Cell,Integer>();
        var selected=new HashSet<Cell>();
        var lockNext=new HashSet<Cell>();
        queue.add(new Visit(start,-1,0,null,null));best.put(start,0);
        while(!queue.isEmpty()&&selected.size()<LIMIT){
            Visit v=queue.remove();
            if(landing(v.at)){
                // The search stops on the first natural shore, never crossing
                // the middle to claim a disconnected bridge from the far side.
                if(v.approach==null)continue;
                Cell group=deck(v.approach);
                if(selected.contains(group))continue;
                var line=new LinkedHashSet<Cell>();
                for(Visit q=v;q!=null;q=q.prev)if(removable.contains(q.at))line.add(q.at);
                if(!survives(v,start,line))continue;
                selected.add(group);
                keep.addAll(line);
                for(Cell b:line)lockNext.add(deck(b));
                continue;
            }
            if(v.cost!=best.get(v.at))continue;
            for(Step s:neighbors(v.at)){
                Cell b=s.to;
                boolean built=removable.contains(b);
                if(built&&!locked.isEmpty()&&!keep.contains(b)&&locked.contains(deck(b)))continue;
                int price=cost(v,s,floor.get(b),side);
                if(landing(b)){
                    if(v.approach==null||selected.contains(deck(v.approach)))continue;
                }else{
                    if(price>=best.getOrDefault(b,Integer.MAX_VALUE))continue;
                    best.put(b,price);
                }
                queue.add(new Visit(b,s.dir,price,v,built?b:v.approach));
            }
        }
        locked.addAll(lockNext);
        return selected.size();
    }
    Set<Cell> route(Side side){
        var keep=new LinkedHashSet<Cell>();
        choose(side,keep,new HashSet<>());
        return keep;
    }
    Set<Cell> preserve(){
        var keep=new HashSet<Cell>();
        var locked=new HashSet<Cell>();
        for(var side:Side.values())choose(side,keep,locked);
        return keep;
    }
}
