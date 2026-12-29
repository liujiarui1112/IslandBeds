package cn.xianjian.islandbeds;

import static org.junit.jupiter.api.Assertions.*;
import org.bukkit.util.Vector;
import org.bukkit.Location;
import org.junit.jupiter.api.Test;

final class FunItemsTest {
    @Test void lifetimesAndIndependentPersonalTimers(){
        assertEquals(15*20,FunItems.ROPE_LIFE);
        assertEquals(75*20,FunItems.ROPE_COOLDOWN);
        assertEquals(10*20,Mounts.LIFETIME);
        assertEquals(10*20,WoolMasks.LIFE);
        assertEquals(5*20,Copies.LIFE);
        assertEquals(5,Courier.LIMIT);
        assertEquals(3*20,Courier.CHANNEL);
        assertEquals(15*20,Courier.COOLDOWN);
        assertEquals(60*20,Deliveries.WAIT_TICKS);
    }
    @Test void parrotMovesFourPerSecondInThreeDimensionsAndStopsAtArrival(){
        var start=new Vector(-12.5,56,42);var dest=new Vector(8.5,84,42);
        var v=start;
        for(int i=0;i<175;i++){
            var next=Deliveries.step(v,dest);
            assertEquals(.2,next.distance(v),1e-10);
            if(i==19)assertEquals(4,next.distance(start),1e-10);
            v=next;
        }
        assertEquals(0,v.distance(dest),1e-10);
        var near=dest.clone().add(new Vector(0,.05,-.02));
        assertEquals(dest,Deliveries.step(near,dest));
        assertEquals(dest,Deliveries.step(dest,dest));
        assertEquals(35,start.distance(dest),1e-10);
    }
    @Test void steeringUsesYawAndNormalizesDiagonalSpeed(){
        for(int angle=0;angle<360;angle+=15){
            var f=Mounts.steer(angle,1,0);var r=Mounts.steer(angle,0,1);
            assertEquals(0,f.dot(r),1e-8);assertEquals(1,Mounts.steer(angle,1,-1).length(),1e-8);
            assertEquals(0,Mounts.steer(angle,0,0).length(),1e-8);
        }
        assertEquals(1,Mounts.steer(0,1,0).getZ(),1e-8);
        assertEquals(-1,Mounts.steer(90,1,0).getX(),1e-8);
        assertEquals(.3,Mounts.boundary(-1.3,1),1e-8);
        assertEquals(.7,Mounts.boundary(-1.3,-1),1e-8);
    }
    @Test void shortCrossingHasContinuousEndpointsBothWays(){
        var a=new Location(null,4.5,80,-3.5);
        var b=new Location(null,4.5,82,-.5);
        assertEquals(a,Mounts.arc(a,b,0));
        assertEquals(b,Mounts.arc(a,b,1));
        assertEquals(a,Mounts.arc(b,a,1));
        var high=Mounts.arc(a,b,.5);
        assertEquals(-2,high.getZ());assertTrue(high.getY()>82);
    }
}
