package cn.xianjian.islandbeds;

import org.junit.jupiter.api.Test;
import java.util.stream.IntStream;
import static org.junit.jupiter.api.Assertions.*;

final class TurretTest {
    @Test void tenSecondIntervalsIncludingLastSecond(){
        assertArrayEquals(new int[]{200,400,600,800,1000,1200},
            IntStream.rangeClosed(-200,1600).filter(Turrets::fires).toArray());
        assertEquals(1200,Turrets.LIFETIME);
    }
    @Test void horizontalRangeIsACircleWithInclusiveEdge(){
        assertTrue(Turrets.inRange(0,0));
        assertTrue(Turrets.inRange(-40,0));
        assertTrue(Turrets.inRange(24,-32));
        assertFalse(Turrets.inRange(40.001,0));
        assertFalse(Turrets.inRange(24,32.001));
        assertFalse(Turrets.inRange(-30,30));
    }
    @Test void simultaneousHitsAddOnePointAndOneNormalizedImpulsePerGun(){
        var hits=new Turrets.Volley();
        hits.add(null,3,4);hits.add(null,12,16);
        assertEquals(2,hits.damage);
        assertEquals(1.2,hits.x,1e-9);
        assertEquals(1.6,hits.z,1e-9);
        hits.add(null,-6,-8);hits.add(null,-3,-4);
        assertEquals(4,hits.damage);
        assertEquals(0,hits.x,1e-9);assertEquals(0,hits.z,1e-9);
        hits.add(null,0,0);
        assertEquals(1,Math.hypot(hits.x,hits.z),1e-9);
    }
    @Test void horizontalVelocityDependsOnSurfaceDrag(){
        for(double friction:new double[]{.6,.8,.98,1.0}){
            double sum=0,velocity=Turrets.impulse(friction);
            for(int n=0;n<400;n++){
                sum+=velocity;
                velocity*=friction*.91;
            }
            assertEquals(1,sum,1e-8);
        }
    }
    @Test void threeVisibleHeartsShowRemainingHits(){
        assertEquals(3,Turrets.HITS);
        for(int hp=3;hp>0;hp--){
            String text=TurretModel.healthBar(hp);
            assertTrue(text.startsWith("§c"+"❤".repeat(hp)+"§8"+"❤".repeat(3-hp)));
            assertTrue(text.endsWith(hp+"/3"));
        }
    }
}
