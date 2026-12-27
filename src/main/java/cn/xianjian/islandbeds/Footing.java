package cn.xianjian.islandbeds;

import java.util.*;
import org.bukkit.*;
import org.bukkit.util.BoundingBox;

/** Walk on collision surfaces, including slabs and stairs. Never use the
 * highest block of a column as a landing site (there may be a roof). */
final class Footing {
    private final Match game;
    private static final double EPS=.0001;
    Footing(Match game){this.game=game;}
    boolean within(Location l){
        return l.getWorld()==game.world&&game.map.inBounds(l)&&game.insideRing(l)
            &&l.getY()>game.map.voidY()+1&&l.getY()<=game.map.ceiling()+2;
    }
    private static int cell(double d){return (int)Math.floor(d);}
    private Collection<BoundingBox> boxes(int x,int y,int z){
        var b=game.world.getBlockAt(x,y,z);
        if(b.isEmpty()||b.isLiquid())return List.of();
        return b.getCollisionShape().getBoundingBoxes();
    }
    boolean clear(Location l,double height,double radius){
        if(!within(l))return false;
        double x=l.getX(),y=l.getY(),z=l.getZ();
        for(int i=cell(x-radius+EPS);i<=cell(x+radius-EPS);i++)
        for(int k=cell(z-radius+EPS);k<=cell(z+radius-EPS);k++)
        for(int j=cell(y)-1;j<=cell(y+height-EPS);j++){
            for(var box:boxes(i,j,k)){
                if(box.getMinX()+i<x+radius-EPS&&box.getMaxX()+i>x-radius+EPS
                    &&box.getMinZ()+k<z+radius-EPS&&box.getMaxZ()+k>z-radius+EPS
                    &&box.getMinY()+j<y+height-EPS&&box.getMaxY()+j>y+EPS)return false;
            }
        }
        return true;
    }
    // The topmost supporting shape must be under the centre of the feet.
    Location surface(Location at,double rise,double drop,double height,double radius){
        if(!within(at))return null;
        int i=at.getBlockX(),k=at.getBlockZ();
        double x=at.getX()-i,z=at.getZ()-k,y=at.getY();
        for(int j=cell(y+rise);j>=cell(y-drop)-2;j--){
            double top=Double.NEGATIVE_INFINITY;
            for(var b:boxes(i,j,k)){
                if(x>=b.getMinX()&&x<b.getMaxX()&&z>=b.getMinZ()&&z<b.getMaxZ())
                    top=Math.max(top,b.getMaxY()+j);
            }
            if(top<y-drop-EPS||top>y+rise+EPS)continue;
            Location out=at.clone();out.setY(top);
            if(clear(out,height,radius))return out;
        }
        return null;
    }
    Location stand(Location at){return surface(at,.05,.14,1.81,.30);}
    Location rescue(Location start){
        // Prefer the exact anchor. If another player removed it, search only
        // adjacent ground on the same level, never a distant roof or base.
        Location best=stand(start);
        if(best!=null)return best;
        double nearest=Double.POSITIVE_INFINITY;
        for(int x=-2;x<=2;x++)for(int z=-2;z<=2;z++){
            Location at=start.clone();
            at.setX(start.getBlockX()+x+.5);at.setZ(start.getBlockZ()+z+.5);
            if(at.distanceSquared(start)>4.01)continue;
            Location candidate=surface(at,1,1,1.81,.30);
            if(candidate!=null&&candidate.distanceSquared(start)<nearest){
                best=candidate;nearest=best.distanceSquared(start);
            }
        }
        return best;
    }
}
