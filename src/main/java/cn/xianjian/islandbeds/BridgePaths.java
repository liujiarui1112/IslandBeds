package cn.xianjian.islandbeds;

import java.util.*;

/** Choose a single continuous approach per colour from existing build history.
 * Vertices are floor blocks. Do not fabricate missing spans or keep parallel lanes. */
final class BridgePaths {
    record Cell(int x,int y,int z){
        Cell step(int dx,int dy,int dz){return new Cell(x+dx,y+dy,z+dz);}
    }
    record Entry(Cell at,int price){}
    private record Visit(Cell at,int dir,int cost,Visit prev){}
    private static final int[] DX={1,0,-1,0,1,1,-1,-1},DZ={0,1,0,-1,1,-1,1,-1};
    private static final Comparator<Visit> ORDER=Comparator.comparingInt(Visit::cost)
        .thenComparingInt(v->v.at.x).thenComparingInt(v->v.at.z)
        .thenComparingInt(v->v.at.y).thenComparingInt(Visit::dir);
    private final CenterZone zone;
    private final Map<Cell,Side> floor;
    private final EnumMap<Side,List<Entry>> gates=new EnumMap<>(Side.class);
    private final Map<Side,Field.Point> home=new EnumMap<>(Side.class);

    BridgePaths(CenterZone zone,Map<Cell,Side> built,List<Field.Base> bases){
        this.zone=zone;
        floor=built;
        for(var b:bases)home.put(b.color(),b.foot());
        for(var pair:floor.entrySet()){
            Cell c=pair.getKey();
            if(!zone.inside(c.x,c.z)||!zone.clear(c.x,c.y,c.z)||zone.middle(c.x,c.z))continue;
            int best=Integer.MAX_VALUE;
            for(int dir=0;dir<8;dir++){
                int x=c.x+DX[dir],z=c.z+DZ[dir];
                boolean outside=!zone.inside(x,z);
                if(outside){
                    for(int y=c.y-1;y<=c.y+1;y++){
                        Cell q=new Cell(x,y,z);
                        Side builder=floor.get(q);
                        if(builder!=null&&!floor.containsKey(q.step(0,1,0))&&!floor.containsKey(q.step(0,2,0))){
                            int pen=(builder==pair.getValue()?0:15)+(dir<4?0:28);
                            best=Math.min(best,pen);
                        }
                    }
                    if(best>900)best=900; // A bridge built out from mid, ending exactly on the margin.
                }
                if(!zone.middle(x,z)){
                    int h=zone.ground(x,z,c.y+1);
                    if(h>=c.y-1&&h>=0)best=Math.min(best,(outside?0:420)+(dir<4?0:28));
                }
            }
            if(best<Integer.MAX_VALUE){
                var h=home.get(pair.getValue());
                int bias=h==null?0:(int)Math.round(Math.hypot(c.x-h.x(),c.z-h.z())*.75);
                gates.computeIfAbsent(pair.getValue(),s->new ArrayList<>()).add(new Entry(c,best+bias));
            }
        }
    }
    private boolean valid(Cell c){
        return zone.inside(c.x,c.z)&&(floor.containsKey(c)&&zone.clear(c.x,c.y,c.z)||
            !zone.middle(c.x,c.z)&&zone.surface(c.x,c.y,c.z));
    }
    private boolean corner(Cell a,Cell b,int dx,int dz){
        for(int y=Math.max(a.y,b.y)-1;y<=Math.min(a.y,b.y)+1;y++)
            if(valid(new Cell(a.x+dx,y,a.z))||valid(new Cell(a.x,y,a.z+dz)))return true;
        return false;
    }
    private int landing(Cell c){
        int best=Integer.MAX_VALUE;
        for(int dir=0;dir<=8;dir++){
            int x=c.x+(dir==8?0:DX[dir]),z=c.z+(dir==8?0:DZ[dir]);
            if(!zone.middle(x,z))continue;
            int h=zone.ground(x,z,c.y+1);
            if(h<0)continue;
            int delta=c.y-h;
            // Prefer walking directly ashore. A high bridge can still lead to a drop onto the island.
            if(delta>3&&dir!=8)continue;
            if(dir==8&&delta<1)continue;
            int cost=(dir<4?0:dir==8?15:28)+(delta>3?190+delta:Math.abs(delta)*4);
            best=Math.min(best,cost);
        }
        return best;
    }
    private static boolean improve(Map<Cell,Integer> best,Cell cell,int cost){
        if(cost>=best.getOrDefault(cell,Integer.MAX_VALUE))return false;
        best.put(cell,cost);return true;
    }
    Set<Cell> route(Side side){
        var starts=gates.get(side);
        if(starts==null)return Set.of();
        var order=new PriorityQueue<>(ORDER);
        var best=new HashMap<Cell,Integer>();
        for(var e:starts)if(improve(best,e.at,e.price))order.add(new Visit(e.at,-1,e.price,null));
        Visit chosen=null;
        int limit=Integer.MAX_VALUE;
        while(!order.isEmpty()){
            var v=order.remove();Cell a=v.at;
            if(v.cost>=limit)break;
            if(v.cost>best.get(a))continue;
            int finish=landing(a);
            if(finish<limit-v.cost){chosen=v;limit=v.cost+finish;}
            for(int dir=0;dir<8;dir++){
                int dx=DX[dir],dz=DZ[dir];
                for(int dy=-1;dy<=1;dy++){
                    Cell b=a.step(dx,dy,dz);
                    if(!valid(b))continue;
                    // Keep the corner block of staircase diagonals. Only take a diagonal
                    // step directly if neither connecting side actually exists.
                    if(dir>=4&&corner(a,b,dx,dz))continue;
                    Side builder=floor.get(b);
                    int score=v.cost+(builder==null?5:10)+(dir>=4?11:0)+(dy!=0?4:0)
                        +(v.dir>=0&&v.dir!=dir?7:0)+(builder!=null&&builder!=side?8:0);
                    if(score>=limit||!improve(best,b,score))continue;
                    order.add(new Visit(b,dir,score,v));
                }
            }
        }
        var route=new LinkedHashSet<Cell>();
        for(;chosen!=null;chosen=chosen.prev)if(floor.containsKey(chosen.at))route.add(chosen.at);
        return route;
    }
    Set<Cell> preserve(){
        var keep=new HashSet<Cell>();
        for(var side:Side.values())keep.addAll(route(side));
        return keep;
    }
}
