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
    private record Visit(Cell at,int dir,int cost,Visit prev,Cell entrance,Side colour){}
    private record Road(Visit end,boolean complete,int reach){}
    private static final Comparator<Cell> POSITION=Comparator.comparingInt(Cell::x)
        .thenComparingInt(Cell::z).thenComparingInt(Cell::y);
    private static final int[] DX={1,0,-1,0,1,1,-1,-1},DZ={0,1,0,-1,1,-1,1,-1};
    private static final Comparator<Visit> ORDER=Comparator.comparingInt(Visit::cost)
        .thenComparingInt(v->v.at.x).thenComparingInt(v->v.at.z)
        .thenComparingInt(v->v.at.y).thenComparingInt(Visit::dir);
    private final CenterZone zone;
    private final Map<Cell,Side> floor;
    private final Map<Side,Set<Cell>> routes=new EnumMap<>(Side.class);
    // Values are actual wool colours. An uncoloured solid (null) can patch
    // a bridge but cannot earn a quota solely by itself.
    private final Map<Cell,List<Step>> edges=new HashMap<>();
    private final Map<Cell,Cell> groups=new HashMap<>();
    private final Set<Cell> removable=new HashSet<>();

    BridgePaths(CenterZone zone,Map<Cell,Side> built){
        this.zone=zone;floor=built;
        for(Cell p:built.keySet())if(zone.inside(p.x,p.z))removable.add(p);
        plan();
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
                if(removable.contains(b)&&!zone.middle(b.x,b.z)&&groups.putIfAbsent(b,seed)==null)todo.addLast(b);
            }
        }
        return seed;
    }
    private static final Comparator<Road> RANK=Comparator.<Road>comparingInt(r->r.complete?0:1)
        .thenComparingInt(r->r.complete?0:-r.reach)
        .thenComparingInt(r->r.end.cost)
        .thenComparing(r->r.end.entrance,POSITION)
        .thenComparing(r->r.end.at,POSITION);
    private static int cost(Visit v,Step s){
        return v.cost+(s.dir<4?10:15)+(v.dir>=0&&s.dir!=v.dir?6:0)+(s.to.y!=v.at.y?4:0);
    }
    // Search outwards from actual, reachable template shoreline. No path to
    // a particular team, spawn, diamond island, or previous owner is required.
    private void plan(){
        if(removable.isEmpty())return;
        var queue=new PriorityQueue<>(ORDER);
        var best=new HashMap<Cell,Integer>();
        for(Cell c:removable){
            if(zone.distanceSquared(c.x,c.z)>2||!stand(c))continue;
            if(neighbors(c).stream().noneMatch(s->landing(s.to)))continue;
            boolean outer=!zone.middle(c.x,c.z);
            queue.add(new Visit(c,-1,0,null,outer?c:null,outer?floor.get(c):null));
            best.put(c,0);
        }
        // Only the best single walk across a physical deck competes for a
        // colour's quota, even if a wide mouth has several different colours.
        var decks=new HashMap<Cell,Road>();
        while(!queue.isEmpty()){
            Visit v=queue.remove();
            if(v.cost!=best.get(v.at))continue;
            boolean through=zone.edge(v.at.x,v.at.z);
            for(Step s:neighbors(v.at)){
                Cell b=s.to;
                if(!zone.inside(b.x,b.z)){through=true;continue;}
                boolean middle=zone.middle(b.x,b.z);
                if(middle&&(v.entrance!=null||landing(b)))continue;
                int price=cost(v,s);
                if(price>=best.getOrDefault(b,Integer.MAX_VALUE))continue;
                best.put(b,price);
                Cell entry=v.entrance!=null?v.entrance:!middle&&removable.contains(b)?b:null;
                Side colour=v.colour!=null?v.colour:entry!=null?floor.get(b):null;
                queue.add(new Visit(b,s.dir,price,v,entry,colour));
            }
            if(v.entrance==null||v.colour==null||!removable.contains(v.at))continue;
            var road=new Road(v,through,zone.distanceSquared(v.at.x,v.at.z));
            decks.merge(deck(v.entrance),road,(a,b)->RANK.compare(a,b)<=0?a:b);
        }
        var counts=new EnumMap<Side,Integer>(Side.class);
        for(Road r:decks.values().stream().sorted(RANK).toList()){
            Side side=r.end.colour;
            if(counts.getOrDefault(side,0)>=LIMIT)continue;
            counts.merge(side,1,Integer::sum);
            var keep=routes.computeIfAbsent(side,ignored->new LinkedHashSet<>());
            for(Visit step=r.end;step!=null;step=step.prev)
                if(removable.contains(step.at))keep.add(step.at);
        }
    }
    Set<Cell> route(Side side){return Collections.unmodifiableSet(routes.getOrDefault(side,Set.of()));}
    Set<Cell> preserve(){
        var keep=new HashSet<Cell>();
        for(var line:routes.values())keep.addAll(line);
        return keep;
    }
}
