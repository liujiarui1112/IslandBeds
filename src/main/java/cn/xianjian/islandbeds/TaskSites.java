package cn.xianjian.islandbeds;

import java.util.*;
import java.util.random.RandomGenerator;
import static cn.xianjian.islandbeds.Field.Point;

/** Walk the original floor from spawn. A newly built bridge, overhang or floating
 * decoration must never move the targets onto another island. */
final class TaskSites {
    private static final int[][] STEP={{1,0},{-1,0},{0,1},{0,-1}};
    final List<Point> floor;
    final List<Point> patrol;
    private final List<Point> soulSpots;
    final Point edge;
    final double dx,dz;

    TaskSites(Field.Base b,HomeIslands homes,CenterZone terrain){
        var spawn=b.spawn();
        double x=b.foot().x()-spawn.x(),z=b.foot().z()-spawn.z(),length=Math.hypot(x,z);
        dx=x/length;dz=z/length;
        Set<Point> seen=new LinkedHashSet<>();
        var queue=new ArrayDeque<Point>();
        Point start=new Point(spawn.x(),Math.floor(spawn.y()),spawn.z());
        double low=Math.floor(Math.min(spawn.y(),b.foot().y()))-1;
        double high=Math.floor(Math.max(spawn.y(),b.foot().y()))+1;
        seen.add(start);queue.add(start);
        while(!queue.isEmpty()){
            var p=queue.removeFirst();
            for(int[] step:STEP){
                int u=p.x()+step[0],v=p.z()+step[1];
                int height=terrain.ground(u,v,(int)p.y());
                if(height+1<low||height+1>high)continue;
                if(height<0||Math.abs(height+1-p.y())>1||!homes.contains(b.color(),u,height,v))continue;
                var next=new Point(u,height+1,v);
                if(seen.add(next))queue.addLast(next);
            }
        }
        floor=List.copyOf(seen);
        // Precompute sheltered positions once with the template. Do not scan
        // the whole island again for every candidate when a task is claimed.
        var sheltered=new ArrayList<Point>();
        for(Point p:floor){
            int neighbours=0;
            for(int[] step:STEP){
                for(int dy=-1;dy<=1;dy++)if(seen.contains(new Point(p.x()+step[0],p.y()+dy,p.z()+step[1]))){
                    neighbours++;break;
                }
            }
            if(neighbours>=3)sheltered.add(p);
        }
        soulSpots=sheltered.size()>=5?List.copyOf(sheltered):floor;
        edge=floor.stream().min(Comparator.comparingDouble(p->{
            double along=(p.x()-spawn.x())*dx+(p.z()-spawn.z())*dz;
            double lateral=Math.abs((p.z()-spawn.z())*dx-(p.x()-spawn.x())*dz);
            double rise=Math.abs(p.y()-b.foot().y());
            return -along+.56*lateral+rise*1.5;
        })).orElseThrow();
        List<Point> stops=new ArrayList<>();
        addClosest(stops,b.foot());
        addClosest(stops,b.forge().x(),b.forge().y(),b.forge().z());
        var shop=b.items();
        addClosest(stops,new Point((int)Math.round(shop.x()+shop.dx()*2),shop.y(),(int)Math.round(shop.z()+shop.dz()*2)));
        addClosest(stops,b.chest());
        addClosest(stops,edge);
        patrol=List.copyOf(stops);
    }
    private void addClosest(List<Point> stops,Point want){
        addClosest(stops,want.x(),want.y(),want.z());
    }
    private void addClosest(List<Point> stops,double x,double y,double z){
        var p=floor.stream().min(Comparator.comparingDouble(candidate->{
            double penalty=stops.stream().anyMatch(other->distance2(candidate,other)<6)?1000:0;
            if(stops.contains(candidate))penalty+=10000;
            double u=x-candidate.x(),v=y-candidate.y(),w=z-candidate.z();
            return penalty+u*u+v*v+w*w;
        })).orElseThrow();
        stops.add(p);
    }
    private static double distance2(Point a,Point b){
        double u=a.x()-b.x(),v=a.y()-b.y(),w=a.z()-b.z();
        return u*u+v*v+w*w;
    }
    List<Point> souls(RandomGenerator random){
        List<Point> options=new ArrayList<>(soulSpots),picks=new ArrayList<>();
        Collections.shuffle(options,random);
        for(int gap:new int[]{16,9,4,1})for(Point p:options){
            if(picks.stream().noneMatch(other->distance2(p,other)<gap))picks.add(p);
            if(picks.size()==5)return picks;
        }
        throw new IllegalStateException("基地缺少灵魂收集场地");
    }
}
