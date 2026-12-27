package cn.xianjian.islandbeds;

/** One state for both bed blocks and all players in a squad. Times use match ticks. */
final class BedState {
    enum Result { GONE, PROTECTED, DAMAGED, BROKEN }
    final int shieldTicks;
    int max;
    private int hearts,until;
    private boolean repaired;
    BedState(int max,int shieldTicks){
        this.max=max;this.shieldTicks=shieldTicks;hearts=max;
    }
    boolean standing(){return hearts>0;}
    int hearts(){return hearts;}
    boolean repaired(){return repaired;}
    int remaining(int now){return Math.max(0,until-now);}
    boolean canRepair(){return !repaired && standing() && hearts<max;}
    Result strike(int now){
        if(!standing())return Result.GONE;
        if(remaining(now)>0)return Result.PROTECTED;
        if(--hearts==0){until=0;return Result.BROKEN;}
        until=now+shieldTicks;
        return Result.DAMAGED;
    }
    boolean repair(){
        if(!canRepair())return false;
        ++hearts;
        repaired=true;
        return true;
    }
    void remove(){hearts=0;until=0;}
    boolean restoreSingle(){
        if(standing())return false;
        max=1;hearts=1;until=0;repaired=true;return true;
    }
    String display(int now){
        int wait=(remaining(now)+19)/20;
        return "§c"+"♥".repeat(hearts)+"§8"+"♥".repeat(max-hearts)+(wait>0?" §b"+wait+"s":"");
    }
}
