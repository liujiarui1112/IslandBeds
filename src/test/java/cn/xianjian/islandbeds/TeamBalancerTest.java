package cn.xianjian.islandbeds;

import java.util.*;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

final class TeamBalancerTest {
    // Test inputs are hundredths. Only the test uses -1 for no prior games.
    private Map<Integer,Integer> draw(long[] data,long seed){
        var ids=IntStream.range(0,data.length).boxed().toList();
        return TeamBalancer.draw(ids,i->new TeamBalancer.History<Integer>(data[i]<0?0:8,Math.max(data[i],0),List.of()),new Random(seed));
    }
    private static int[] sizes(Map<Integer,Integer> draw){
        int[] counts=new int[4];
        draw.values().forEach(i->counts[i]++);
        Arrays.sort(counts);return counts;
    }
    @Test void everySizeSupportsUnequalRatingsAndNoHistory(){
        var rng=new Random(184);
        for(int n=2;n<=16;n++)for(int pass=0;pass<24;pass++){
            long[] data=new long[n];
            for(int i=0;i<n;i++)data[i]=(pass%3==0||pass%3==1&&i%2==0)?-1:rng.nextInt(8000);
            var map=draw(data,rng.nextLong());
            var counts=sizes(map);
            assertEquals(n,map.size());assertTrue(counts[3]<=4&&counts[3]-counts[0]<=1);
            assertEquals(Math.min(n,4),Arrays.stream(counts).filter(v->v>0).count());
            for(int i=0;i<n;i++)assertTrue(map.containsKey(i));
        }
    }
    @Test void samePlayersCanGetDifferentColoursAndSpawnSlots(){
        long[] data={2500,2200,1900,1800,440,410,240,130};
        var colors=new HashSet<Integer>();var positions=new HashSet<Integer>();
        for(int i=0;i<150;i++){
            var map=draw(data,i*311L);
            colors.add(map.get(0));
            positions.add(map.keySet().stream().filter(k->map.get(k).equals(map.get(0))).toList().indexOf(0));
            assertEquals(4,IntStream.range(0,4).map(map::get).distinct().count());
        }
        assertEquals(4,colors.size());assertEquals(2,positions.size());
    }
    @Test void estimatedRookiesAreSpreadEvenlyWhenMeansPermit(){
        for(int known=1;known<16;known++){
            long[] data=new long[16];
            Arrays.fill(data,0,known,827);Arrays.fill(data,known,16,-1);
            var map=draw(data,239+known);
            int[] rookies=new int[4];
            for(int i=known;i<16;i++)rookies[map.get(i)]++;
            Arrays.sort(rookies);assertTrue(rookies[3]-rookies[0]<=1);
        }
    }
    @Test void pinnedSeedsAndClosestMeansForEightPlayers(){
        var map=draw(new long[]{800,1300,500,1700,1100,1200,1000,900},7);
        assertEquals(map.get(0),map.get(1));
        assertEquals(map.get(2),map.get(3));
        assertEquals(map.get(5),map.get(7));
        assertEquals(map.get(4),map.get(6));
        assertEquals(4,Set.of(map.get(1),map.get(3),map.get(4),map.get(5)).size());
    }
    @Test void invalidRostersAreRejectedBeforeReadingStats(){
        for(int n:List.of(0,1,17))
            assertThrows(IllegalArgumentException.class,()->draw(new long[n],2));
        assertThrows(IllegalArgumentException.class,()->TeamBalancer.draw(List.of(1,2,3,4,4),
            i->{throw new AssertionError();},new Random()));
    }

    @Test void oneGameCountsFullyAndOnlyZeroGamesGetTheMedian() {
        long[] raw={2200,1600,1350,1200,1100,950,100,-1};
        var ids=IntStream.range(0,raw.length).boxed().toList();
        for(int seed=0;seed<40;seed++) {
            var first=TeamBalancer.draw(ids,i->new TeamBalancer.History<Integer>(
                    raw[i]<0?0:i==0||i==6?1:10,Math.max(0,raw[i]),List.of()),new Random(seed));
            assertEquals(draw(raw,seed),first);
            assertEquals(first.get(0),first.get(6));
        }
        for(int games=1;games<=4;games++){
            final int played=games;
            var history=ids.stream().map(i->new TeamBalancer.History<Integer>(
                    raw[i]<0?0:i%2==0?played:60,Math.max(0,raw[i]),List.of())).toList();
            verify(history,180L+games);
        }
    }
    @Test void oneExtraTeammateHelpsTheWeakerSide() {
        for (int seed=0;seed<30;seed++) {
            var result = draw(new long[]{1200,1100,1000,900,800},seed);
            assertEquals(result.get(3),result.get(4));
        }
        for (int base=1;base<=3;base++) {
            long team = 1220L*base;
            assertTrue(TeamBalancer.power(team,0,base+1,base,680) > 1220);
            assertEquals(1220,TeamBalancer.power(team,1220,base,base,680));
        }
    }
    @Test void spreadNewPlayersWithinTheBandEvenIfTheGapIncreasesSlightly() {
        long[] data={2820,2552,1655,1571,-1,-1,606,101,246,982,1064,13,4,850,814,696};
        var result=draw(data,712);
        assertNotEquals(result.get(4),result.get(5));
        long[] sums=new long[4];
        for(int i=0;i<16;i++) sums[result.get(i)]+=data[i]<0?832:data[i];
        Arrays.sort(sums);
        assertEquals(16,Math.round(sums[3]/4.0)-Math.round(sums[0]/4.0));
        assertEquals(5,TeamBalancer.tolerance(100));
        assertEquals(8,TeamBalancer.tolerance(832));
        assertEquals(10,TeamBalancer.tolerance(3000));
    }
    @Test void aPastPartnerCannotOverrideTheFixedStrengthLimit() {
        List<Integer> ids=IntStream.range(0,8).boxed().toList();
        for(int i=0;i<30;i++){
            var map=TeamBalancer.draw(ids,id->new TeamBalancer.History<>(10,1400L-100L*id,
                Collections.nCopies(3,List.of(7-id))),new Random(i));
            for(int p=0;p<4;p++)assertEquals(map.get(p),map.get(7-p));
        }
    }
    @Test void aCloseAlternativeSeparatesRecentPartners(){
        long[] scores={1200,1195,1000,900,800,700,505,500};
        var ids=IntStream.range(0,8).boxed().toList();
        for(int i=0;i<24;i++){
            var map=TeamBalancer.draw(ids,id->new TeamBalancer.History<>(4,scores[id],
                    id==0?List.of(List.of(7)):List.of()),new Random(i));
            assertEquals(map.get(0),map.get(6));
            assertEquals(map.get(1),map.get(7));
        }
    }

    @Test void aTieAtFourthMustNotDiscardTheBetterPartnerArrangement(){
        int[][][] previous={{{1},{},{1,2,7}},{{5,8},{}},{{5},{7},{1,7}},{{1},{},{}},
                {{6}},{{4},{1,2,4}},{{3},{5,7},{2,4}},{{},{6},{0,4}},{{},{4},{0,7}}};
        int[] scores={807,806,808,803,805,808,806,801,803};
        var profiles=new ArrayList<TeamBalancer.History<Integer>>();
        for(int i=0;i<scores.length;i++){
            var previousTeams=Arrays.stream(previous[i]).map(x->Arrays.stream(x).boxed().toList()).toList();
            profiles.add(new TeamBalancer.History<>(7,scores[i],previousTeams));
        }
        verify(profiles,-8710128728415327657L);
        for(int i=0;i<12;i++)verify(profiles,i);
    }

    @Test void denseTiesAndPartialHistoriesMatchIndependentEnumeration(){
        var rng=new Random(721013);
        for(int n=5;n<=13;n++)for(int trial=0;trial<10;trial++){
            var history=new ArrayList<TeamBalancer.History<Integer>>();
            for(int i=0;i<n;i++){
                int games=rng.nextInt(8);
                var previous=new ArrayList<List<Integer>>();
                for(int j=0;j<Math.min(3,games);j++){
                    var team=new ArrayList<Integer>();
                    for(int k=0;k<n&&team.size()<3;k++)
                        if(i!=k&&rng.nextInt(5)==0)team.add(k);
                    previous.add(team);
                }
                history.add(new TeamBalancer.History<>(games,800+rng.nextInt(1+trial%4),previous));
            }
            verify(history,rng.nextLong());
        }
    }

    @Test void equalMeansCanHaveVeryDifferentSkillDistributions(){
        long[] form={1900,1800,1600,1300,1300,1200,1200,900,800,700,600,600,400,300,200,0};
        for(int seed=0;seed<24;seed++){
            var groups=draw(form,seed);
            long low=Long.MAX_VALUE,high=0;
            for(int t=0;t<4;t++){
                long sum=0,squares=0;
                for(int i=0;i<form.length;i++)if(groups.get(i)==t){
                    sum+=form[i];squares+=(form[i]-925)*(form[i]-925);
                }
                assertEquals(3700,sum);
                long sd=Math.round(Math.sqrt(squares/4.0));
                low=Math.min(low,sd);high=Math.max(high,sd);
            }
            assertEquals(44,high-low);
        }
        verify(Arrays.stream(form).mapToObj(x->new TeamBalancer.History<Integer>(5,x,List.of())).toList(),712);
    }

    @Test void trueSinglesHaveNoSpreadAndPairsUsePopulationDeviation() {
        assertEquals(-1,TeamBalancer.deviation(0,1));
        assertEquals(0,TeamBalancer.deviation(0,2));
        assertEquals(251,TeamBalancer.deviation(501.0*501,2));
        assertEquals(500,TeamBalancer.deviation(4.0*1000*1000,4));
    }

    @Test void repeatedTeamsAreFullyMixedWhenEveryoneHasTheSameRating(){
        List<Integer> ids=IntStream.range(0,16).boxed().toList();
        var last=ids.stream().map(i->ids.stream().filter(j->!i.equals(j)&&i/4==j/4).toList()).toList();
        for(int i=0;i<12;i++){
            var map=TeamBalancer.draw(ids,id->new TeamBalancer.History<>(12,800,List.of(last.get(id))),new Random(i));
            for(int a:ids) for(int b:last.get(a)) assertNotEquals(map.get(a),map.get(b));
        }
    }
    @Test void avoidRepeatingTheMostRecentPairEvenWithOneSidedHistory(){
        var ids=IntStream.range(0,8).boxed().toList();
        for(int i=0;i<20;i++){
            var map=TeamBalancer.draw(ids,id->new TeamBalancer.History<>(8,id<4?1100:600,
                    id==0?List.of(List.of(4,5), List.of(4,6), List.of(7)):List.of()),new Random(i));
            assertEquals(map.get(0),map.get(7));
        }
    }

    // Independent reference: place one player at a time, including equal-rated
    // identities. No bit masks, equivalence collapsing or strength pruning.
    private static final class Reference {
        final List<TeamBalancer.History<Integer>> data;
        final int n,low,high,strict,eligible;
        final int[] order,team,counts=new int[4],fresh=new int[4];
        final long[] rating,totals=new long[4],power=new long[4],weakest=new long[4];
        final int[][] repeats;
        final long median;
        final long[] sum2=new long[4],spread=new long[4];
        final long[] score=new long[9];
        long[] best;
        long limit=-1,minGap=Long.MAX_VALUE;
        int checked,repeat;
        long second,third;
        static long center(long[] values) {
            if(values.length==0)return 0;
            Arrays.sort(values);
            return Math.round((values[(values.length-1)/2]+values[values.length/2])*.5);
        }
        static int historyCost(TeamBalancer.History<Integer> h,int partner) {
            var past=h.previous();
            boolean one=past.size()>=1&&past.get(0).contains(partner);
            boolean two=past.size()>=2&&past.get(1).contains(partner);
            boolean three=past.size()>=3&&past.get(2).contains(partner);
            return (one?9:0)+(two?4:0)+(three?1:0)+(one&&two?8:0)+(one&&two&&three?6:0);
        }
        Reference(List<TeamBalancer.History<Integer>> data,Map<Integer,Integer> drawn) {
            this.data=data;
            n=data.size();low=n/4;high=(n+3)/4;
            median=center(data.stream().filter(h->h.games()>0).mapToLong(h->h.form()).toArray());
            rating=new long[n];repeats=new int[n][n];team=new int[n];
            for(int i=0;i<n;i++){
                var h=data.get(i);
                rating[i]=h.games()>0?h.form():median;
                for(int j=0;j<i;j++)repeats[i][j]=repeats[j][i]=historyCost(data.get(i),j)+historyCost(data.get(j),i);
            }
            var ranked=IntStream.range(0,n).boxed().sorted(
                    Comparator.<Integer>comparingLong(i->-rating[i])
                        .thenComparing(i->data.get(i).games()==0)).toList();
            var leaders=new LinkedHashMap<Integer,Integer>();
            for(int i:ranked)leaders.putIfAbsent(drawn.get(i),i);
            assertEquals(4,leaders.size());
            var list=new ArrayList<>(leaders.values());
            // Every player stronger than the cutoff must lead, including ties above it.
            for(int k=0;k<4;k++) {
                int actual=list.get(k),expected=ranked.get(k);
                assertEquals(rating[expected],rating[actual]);
                assertEquals(data.get(expected).games()==0,data.get(actual).games()==0);
            }
            order=ranked.stream().mapToInt(i->i).toArray();
            int start=3,end=4;
            while(start>0&&sameRank(order[start-1],order[3]))start--;
            while(end<n&&sameRank(order[end],order[3]))end++;
            strict=start;eligible=end;
        }
        boolean sameRank(int i,int j){
            return rating[i]==rating[j]&&(data.get(i).games()==0)==(data.get(j).games()==0);
        }
        long[] assess(Map<Integer,Integer> drawn) {
            for(int k=0;k<n;k++) add(k,drawn.get(order[k]));
            for(int c:counts) assertTrue(c>=low&&c<=high);
            evaluate();
            long[] actual=score.clone();
            Arrays.fill(weakest,0);
            for(int k=n-1;k>=0;k--) remove(k,team[k]);
            return actual;
        }
        void add(int k,int t) {
            int i=order[k]; team[k]=t;
            if(counts[t]==1)second+=rating[i];
            if(counts[t]==2)third+=rating[i];
            counts[t]++;
            totals[t]+=rating[i];weakest[t]=rating[i];sum2[t]+=rating[i]*rating[i];
            if(data.get(i).games()==0)fresh[t]++;
            for(int j=0;j<k;j++)if(team[j]==t)repeat+=repeats[i][order[j]];
        }
        void remove(int k,int t) {
            int i=order[k];
            counts[t]--; totals[t]-=rating[i];sum2[t]-=rating[i]*rating[i];
            if(counts[t]==1)second-=rating[i];
            if(counts[t]==2)third-=rating[i];
            if(data.get(i).games()==0)fresh[t]--;
            for(int j=0;j<k;j++)if(team[j]==t)repeat-=repeats[i][order[j]];
        }
        void evaluate() {
            long min=Long.MAX_VALUE,max=Long.MIN_VALUE,pairs=0,squares=0;
            long minSpread=Long.MAX_VALUE,maxSpread=0,spreadSquares=0;
            for(int t=0;t<4;t++){
                double mean=(double)totals[t]/counts[t];
                spread[t]=Math.round(Math.sqrt(Math.max(0,sum2[t]/(double)counts[t]-mean*mean)));
                if(counts[t]>1) {
                    minSpread=Math.min(minSpread,spread[t]);maxSpread=Math.max(maxSpread,spread[t]);
                    for(int s=0;s<t;s++)if(counts[s]>1){
                        long delta=spread[t]-spread[s];spreadSquares+=delta*delta;
                    }
                }
                double core=totals[t];
                if(counts[t]>low)core+=.125*(median+weakest[t])-weakest[t];
                power[t]=Math.round(core/low);
                min=Math.min(min,power[t]);max=Math.max(max,power[t]);
                pairs+=fresh[t]*(fresh[t]-1)/2;
                for(int s=0;s<t;s++){
                    long d=power[t]-power[s];
                    squares+=d*d;
                }
            }
            score[0]=pairs;score[1]=repeat;score[2]=max==min?0:1;
            score[3]=24*(max-min)+maxSpread-minSpread;
            score[4]=max-min;score[5]=squares;score[6]=spreadSquares;
            score[7]=-second;score[8]=-third;
        }
        void assign(int k) {
            if(k==n) {
                for(int c:counts)if(c<low)return;
                evaluate();
                if(limit<0) {
                    checked++;
                    minGap=Math.min(minGap,score[4]);
                } else if(score[4]<=limit&&(best==null||Arrays.compare(score,best)<0))best=score.clone();
                return;
            }
            for(int t=0;t<4;t++){
                if(t>0&&counts[t-1]==0)break;
                if((k<strict&&t!=k)||counts[t]>=high||(k>=eligible&&counts[t]==0))continue;
                long old=weakest[t];
                add(k,t);assign(k+1);remove(k,t);
                weakest[t]=old;
            }
        }
    }

    private void verify(List<TeamBalancer.History<Integer>> profiles,long seed) {
        int n=profiles.size();
        var ids=IntStream.range(0,n).boxed().toList();
        var map=TeamBalancer.draw(ids,profiles::get,new Random(seed));
        var oracle=new Reference(profiles,map);
        long[] actual=oracle.assess(map);
        oracle.assign(0);
        if(n==16&&oracle.eligible==4)assertEquals(369600,oracle.checked);
        if(n==16)assertTrue(oracle.checked>=369600);
        oracle.limit=oracle.minGap+Math.min(10,Math.max(5,Math.round(oracle.median*.01)));
        oracle.assign(0);
        assertArrayEquals(oracle.best,actual,()->"size "+n+" seed "+seed+" "+profiles);
    }
    @Test void unequalSizesFractionsAndTiesAgreeWithEveryPermutation() {
        Random rng=new Random(1392);
        for(int n=5;n<=16;n++)for(int trial=0;trial<6;trial++){
            var profiles=new ArrayList<TeamBalancer.History<Integer>>();
            for(int i=0;i<n;i++){
                long form=switch(trial){
                    case 0->rng.nextInt(3900);
                    case 1->rng.nextInt(5)*100;
                    case 2->rng.nextInt(2800);
                    case 3->i==0?8200:rng.nextInt(11);
                    case 4->rng.nextInt(10)+800;
                    default->rng.nextInt(30)*25;
                };
                int games=trial==2&&i%3==0?0:trial>=4?rng.nextInt(9):8;
                var history=new ArrayList<List<Integer>>();
                if(trial>=4) for(int j=0;j<Math.min(3,games);j++){
                    var group=new ArrayList<Integer>();
                    for(int k=0;k<n&&group.size()<3;k++)if(i!=k&&rng.nextInt(7)==0)group.add(k);
                    history.add(group);
                }
                profiles.add(new TeamBalancer.History<>(games,form,history));
            }
            verify(profiles,rng.nextLong());
        }
        for(long[] raw:List.of(new long[]{0,1,100,101,550,551,-1,-1,-1},new long[]{1299,800,400,390,0})) {
            verify(Arrays.stream(raw).mapToObj(r->new TeamBalancer.History<Integer>(r<0?0:8,Math.max(0,r),List.of())).toList(),123);
        }
    }
}
