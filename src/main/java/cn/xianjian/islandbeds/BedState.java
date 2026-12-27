package cn.xianjian.islandbeds;

/** One state for both bed blocks and all players in a squad. Times use match ticks. */
final class BedState {
    enum Result { GONE, PROTECTED, DAMAGED, BROKEN }
    final int shieldTicks;
    int max;
    private int hearts,until;
    // Forced removal (empty island, elimination or the match clock) is permanent.
    // A final enemy strike is recoverable. The kit is independent of Squad.teamRevived.
    private boolean repaired, retired;
    BedState(int max,int shieldTicks){
        this.max=max;this.shieldTicks=shieldTicks;hearts=max;
    }
    boolean standing(){return hearts>0;}
    int hearts(){return hearts;}
    // For a successful, non-final strike only. Final breaks already count in 'beds'.
    int partialPoints(){return hearts==1?4:3;}
    boolean repaired(){return repaired;}
    int remaining(int now){return Math.max(0,until-now);}
    boolean canRepair(){return !retired && !repaired && hearts<max;}
    Result strike(int now){
        if(!standing())return Result.GONE;
        if(remaining(now)>0)return Result.PROTECTED;
        if(--hearts==0){until=0;return Result.BROKEN;}
        until=now+shieldTicks;
        return Result.DAMAGED;
    }
    boolean repair(){
        if(!canRepair())return false;
        if(standing())++hearts;
        else rebuild(1);
        repaired=true;
        return true;
    }
    void remove(){hearts=0;until=0;retired=true;}
    private void rebuild(int capacity){max=capacity;hearts=1;until=0;}
    boolean restoreSingle(){
        if(retired||standing())return false;
        // Spirit always restores exactly one heart. Only an unspent kit can add the second.
        rebuild(repaired?1:2);
        return true;
    }
    String display(int now){
        int wait=(remaining(now)+19)/20;
        return "§c"+"♥".repeat(hearts)+"§8"+"♥".repeat(max-hearts)+(wait>0?" §b"+wait+"s":"");
    }
}
