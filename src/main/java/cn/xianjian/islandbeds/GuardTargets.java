package cn.xianjian.islandbeds;

/** One scan of eligible opponents. Distances are squared, measured from the guard's feet. */
final class GuardTargets<T> {
    static final int RANGE=18, CLOSE=8;
    private T player, golem;
    private double playerDistance=RANGE*RANGE, golemDistance=RANGE*RANGE;

    void player(T candidate,double distanceSquared){
        if(distanceSquared<playerDistance){
            player=candidate;
            playerDistance=distanceSquared;
        }
    }
    void golem(T candidate,double distanceSquared){
        if(distanceSquared<golemDistance){
            golem=candidate;
            golemDistance=distanceSquared;
        }
    }
    T preferred(){
        return golem==null||playerDistance<=CLOSE*CLOSE ? player : golem;
    }
    // Keep vanilla player retaliation unchanged unless a rival guard is in range.
    boolean allows(T target,boolean eligiblePlayer){
        return golem==null ? eligiblePlayer : target.equals(preferred());
    }
}
