package cn.xianjian.islandbeds;

import java.util.*;
import java.util.random.RandomGenerator;

/** Pure per-player 4x4 puzzle. Conservation holds even when repainting or erasing. */
final class MemoryRound {
    static final int SIZE=4,N=16,COLORS=4,SEE=100,COPY=400,EMPTY=-1;
    enum Phase { OBSERVE, COPY, COMPLETE, EXPIRED }
    final int[] target=new int[N],tiles=new int[N],stock=new int[COLORS];
    int observeUntil,deadline;
    private boolean started,complete;
    void begin(int now,RandomGenerator rng){
        var previous=target.clone();
        do{
            // At least one of each colour, then twelve independent draws and a shuffle.
            for(int i=0;i<N;i++)target[i]=i<COLORS?i:rng.nextInt(COLORS);
            for(int i=N-1;i>0;i--){
                int j=rng.nextInt(i+1),v=target[i];target[i]=target[j];target[j]=v;
            }
        }while(started&&Arrays.equals(previous,target));
        Arrays.fill(tiles,EMPTY);Arrays.fill(stock,0);
        for(int v:target)stock[v]++;
        started=true;complete=false;observeUntil=now+SEE;deadline=observeUntil+COPY;
    }
    Phase phase(int now){
        if(!started)return Phase.EXPIRED;
        if(complete)return Phase.COMPLETE;
        if(now>=deadline)return Phase.EXPIRED;
        return now<observeUntil?Phase.OBSERVE:Phase.COPY;
    }
    boolean edit(int now,int square,int color){
        if(phase(now)!=Phase.COPY||square<0||square>=N||color<EMPTY||color>=COLORS)return false;
        int old=tiles[square];
        if(old==color||color!=EMPTY&&stock[color]==0)return false;
        if(old!=EMPTY)stock[old]++;
        if(color!=EMPTY)stock[color]--;
        tiles[square]=color;complete=Arrays.equals(target,tiles);return true;
    }
    int spent(){return N-Arrays.stream(stock).sum();}
    boolean solved(){return complete;}
    static String seconds(int ticks){return Integer.toString(Math.max(0,(ticks+19)/20));}
}
