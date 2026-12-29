package cn.xianjian.islandbeds;

import java.util.Arrays;
import java.util.function.IntUnaryOperator;
import java.util.random.RandomGenerator;

/** One clock per public material. A normal period pays out a map-wide quota,
 * not one drop multiplied by the number of markers in the template. */
final class PublicMineCycle {
    static final int DIAMONDS=4, EMERALDS=2;
    private final Rules.Clock clock=new Rules.Clock();
    private final RandomGenerator random;
    private final int[] due,eligible;
    final int factor,perWave;
    private int ticksLeft;

    PublicMineCycle(int sites,int quota,RandomGenerator random){
        if(sites<1||quota<1)throw new IllegalArgumentException("资源点和每轮产量必须大于 0");
        this.random=random;
        due=new int[sites];eligible=new int[sites];
        factor=factor(sites,quota);
        perWave=quota/factor;
    }
    static int factor(int sites,int quota){
        // E.g. a single emerald island produces one every half-period.
        return quota%sites==0?quota/sites:1;
    }
    static String describe(int sites,int quota){
        if(sites==quota)return "";
        int f=factor(sites,quota);
        if(f>1)return sites+" 点 · "+f+" 倍速";
        if(sites>quota)return sites+" 点随机选 "+quota+" 点";
        return sites+" 点分 "+quota+" 颗";
    }
    void tick(int period,long speed,IntUnaryOperator room){
        Arrays.fill(due,0);
        long rate=speed*factor;
        int waves=clock.tick(period,rate);
        ticksLeft=clock.remaining(period,rate);
        for(int wave=0;wave<waves;wave++){
            // Give each site its guaranteed share, then draw any extras
            // without replacement from non-full sites. Never redirect a
            // capped site's guaranteed drop to another regular island.
            int share=perWave/due.length,extra=perWave%due.length;
            int n=0;
            for(int i=0;i<due.length;i++){
                int available=room.applyAsInt(i)-due[i];
                due[i]+=Math.min(share,Math.max(0,available));
                if(extra>0&&available>share)eligible[n++]=i;
            }
            for(int j=0;j<extra&&n>0;j++){
                int pick=random.nextInt(n);
                due[eligible[pick]]++;
                eligible[pick]=eligible[--n];
            }
        }
    }
    int due(int slot){return due[slot];}
    int seconds(){return (ticksLeft+19)/20;}
    String label(){
        if(factor>1)return " §e×"+factor;
        if(perWave<due.length)return " §e随机 "+perWave+"/"+due.length;
        if(perWave>due.length)return " §e共 "+perWave+" 颗";
        return "";
    }
}
