package cn.xianjian.islandbeds;

import java.util.*;
import java.util.function.Function;
import java.util.random.RandomGenerator;

/**
 * The four highest rated players seed four different teams. A bit in a mask
 * represents one of the remaining (at most twelve) players. At most 369,600
 * legal assignments remain even for a full lobby, before pruning.
 */
final class TeamBalancer {
    private static final int TEAMS=Rules.SIDES;
    // Ratings are integer hundredths throughout, including the provisional median
    // and team averages. HALF_UP is exact for non-negative scores.
    static long mean(long sum,int size){return (sum+size/2L)/size;}
    private record Entry<T>(T id,long rating,boolean newcomer){}
    private record Group(int mask,int size,long sum,long avg,int newcomers,long second,long third){}

    static <T> Map<T,Integer> draw(Collection<T> players,Function<T,OptionalLong> history,RandomGenerator random){
        if(players.size()<=TEAMS)return Rules.distribute(players,random);
        Rules.checkRoster(players);
        var ranked=new ArrayList<Entry<T>>();
        var fresh=new ArrayList<T>();
        for(T id:players){
            OptionalLong score=history.apply(id);
            if(score.isPresent())ranked.add(new Entry<>(id,score.getAsLong(),false));
            else fresh.add(id);
        }
        int known=ranked.size();
        if(known==0)return Rules.distribute(players,random);
        var bySkill=Comparator.comparingLong(Entry<T>::rating).reversed().thenComparing(Entry<T>::newcomer);
        ranked.sort(bySkill);
        long median=mean(ranked.get((known-1)/2).rating+ranked.get(known/2).rating,2);
        for(T id:fresh)ranked.add(new Entry<>(id,median,true));
        // Equal histories are interchangeable. Shuffle first so neither signup
        // order nor UUID consistently decides which players are grouped together.
        Collections.shuffle(ranked,random);
        ranked.sort(bySkill);
        int n=ranked.size();
        int[] assignments=new int[n];
        if(ranked.getFirst().rating==ranked.getLast().rating){
            // Newcomers are consecutive here, so round robin spreads them evenly.
            for(int p=0;p<n;p++)assignments[p]=p%TEAMS;
        }else{
            var solver=new TeamBalancer(ranked,random);
            solver.solve(assignments);
        }
        // Do not encode the seed or any player's skill in colour or spawn position.
        var colors=new ArrayList<>(List.of(0,1,2,3));
        Collections.shuffle(colors,random);
        var order=new ArrayList<Integer>(n);
        for(int p=0;p<n;p++)order.add(p);
        Collections.shuffle(order,random);
        var out=new LinkedHashMap<T,Integer>();
        for(int p:order)out.put(ranked.get(p).id,colors.get(assignments[p]));
        return out;
    }

    private final RandomGenerator random;
    private final int n,minOthers,maxOthers,all;
    private final long sum;
    private final Group[][] choices=new Group[TEAMS][];
    private final Group[] current=new Group[TEAMS];
    private final int[] winner=new int[TEAMS];
    private int sameAsPrevious;
    private int ties;
    private long bestRange=Long.MAX_VALUE,bestSecond,bestThird;
    private double bestVariance;
    private int bestNewcomers;

    private TeamBalancer(List<? extends Entry<?>> ranked,RandomGenerator random){
        this.random=random;
        n=ranked.size();
        minOthers=n/TEAMS-1;
        maxOthers=(n-1)/TEAMS;
        all=(1<<(n-TEAMS))-1;
        long total=0;
        for(int i=0;i<n;i++){
            Entry<?> p=ranked.get(i);
            total+=p.rating;
            if(i>TEAMS){
                Entry<?> before=ranked.get(i-1);
                if(p.rating==before.rating&&p.newcomer==before.newcomer)sameAsPrevious|=1<<(i-TEAMS);
            }
        }
        sum=total;
        for(int i=0;i<TEAMS;i++)choices[i]=groups(ranked,i);
    }
    private Group[] groups(List<? extends Entry<?>> ranked,int i){
        Entry<?> seed=ranked.get(i);
        boolean last=i==TEAMS-1;
        var list=new ArrayList<Group>();
        Group[] byMask=last?new Group[all+1]:null;
        for(int mask=0;mask<=all;mask++){
            int size=Integer.bitCount(mask);
            if(size<minOthers||size>maxOthers)continue;
            int rookies=seed.newcomer?1:0;
            long score=seed.rating,second=0,third=0;
            for(int bits=mask,slot=1;bits!=0;bits&=bits-1,slot++){
                Entry<?> p=ranked.get(TEAMS+Integer.numberOfTrailingZeros(bits));
                score+=p.rating;
                if(p.newcomer)rookies++;
                if(slot==1)second=p.rating;
                if(slot==2)third=p.rating;
            }
            var g=new Group(mask,size+1,score,mean(score,size+1),rookies,second,third);
            if(last)byMask[mask]=g;else list.add(g);
        }
        if(last)return byMask;
        // A tight bound early in the search makes full lobbies inexpensive.
        list.sort(Comparator.comparingLong(g->Math.abs(g.avg*n-sum)));
        return list.toArray(Group[]::new);
    }

    private void solve(int[] assignments){
        search(0,all,Long.MAX_VALUE,Long.MIN_VALUE,sum);
        if(ties==0)throw new IllegalStateException("找不到合法的四队分配");
        for(int i=0;i<TEAMS;i++){
            assignments[i]=i;
            for(int bits=winner[i];bits!=0;bits&=bits-1)
                assignments[TEAMS+Integer.numberOfTrailingZeros(bits)]=i;
        }
    }
    private void search(int team,int available,long low,long high,long remainingSum){
        if(team==TEAMS-1){
            Group last=choices[team][available];
            if(last==null)return;
            current[team]=last;
            evaluate(Math.max(high,last.avg)-Math.min(low,last.avg));
            return;
        }
        int left=TEAMS-team-1;
        for(Group g:choices[team]){
            if((available&g.mask)!=g.mask)continue;
            int rest=available^g.mask;
            // For an equal-score run use its earliest available members first.
            // Otherwise we would consider the same skill composition many times.
            if((g.mask&sameAsPrevious&(rest<<1))!=0)continue;
            int count=Integer.bitCount(rest);
            if(count<left*minOthers||count>left*maxOthers)continue;
            long lo=Math.min(low,g.avg),hi=Math.max(high,g.avg);
            if(hi-lo>bestRange)continue;
            long nextSum=remainingSum-g.sum;
            // The unassigned players' mean must lie between the smallest and
            // largest means of the remaining teams, even for unequal team sizes.
            long mean=mean(nextSum,count+left);
            if(Math.max(hi,mean)-Math.min(lo,mean)>bestRange)continue;
            current[team]=g;
            search(team+1,rest,lo,hi,nextSum);
        }
    }
    private static double square(double x){return x*x;}
    private void evaluate(long range){
        int order=Long.compare(range,bestRange);
        if(order>0)return;
        double variance=0;
        long second=0,third=0;
        int rookies=0;
        for(int i=0;i<TEAMS;i++){
            Group g=current[i];
            for(int j=0;j<i;j++)variance+=square(g.avg-current[j].avg);
            rookies+=g.newcomers*g.newcomers;
            second+=g.second;third+=g.third;
        }
        // Minimize worst disparity, then all pairwise gaps. For equivalent means
        // split newcomers, then spread the next tiers of high ratings.
        if(order==0)order=Double.compare(variance,bestVariance);
        if(order==0)order=Integer.compare(rookies,bestNewcomers);
        if(order==0)order=Long.compare(bestSecond,second);
        if(order==0)order=Long.compare(bestThird,third);
        if(order>0)return;
        if(order<0)ties=0;
        if(random.nextInt(++ties)!=0)return;
        bestRange=range;bestVariance=variance;bestNewcomers=rookies;
        bestSecond=second;bestThird=third;
        for(int i=0;i<TEAMS;i++)winner[i]=current[i].mask;
    }
}
