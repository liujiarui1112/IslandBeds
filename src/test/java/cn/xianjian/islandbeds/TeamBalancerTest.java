package cn.xianjian.islandbeds;

import java.util.*;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

final class TeamBalancerTest {
    // Test inputs are hundredths. Only the test uses -1 for no prior games.
    private Map<Integer,Integer> draw(long[] data,long seed){
        var ids=IntStream.range(0,data.length).boxed().toList();
        return TeamBalancer.draw(ids,i->data[i]<0?OptionalLong.empty():OptionalLong.of(data[i]),new Random(seed));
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

    // Independent oracle assigns one person at a time, without candidate masks,
    // duplicate collapsing or pruning on skill. This also covers 5, 9 and 13
    // players, where optimizing totals would give a different answer.
    private static final class Reference {
        final long[] ratings;
        final int low,high;
        final int[] members=new int[4];
        final long[] sums=new long[4],average=new long[4];
        long best=Long.MAX_VALUE,bestSquares=Long.MAX_VALUE;
        int checked;
        Reference(long[] ratings){
            this.ratings=ratings;
            low=ratings.length/4;high=(ratings.length+3)/4;
        }
        void assign(int index){
            if(index==ratings.length){
                for(int n:members)if(n<low)return;
                checked++;
                long min=Long.MAX_VALUE,max=Long.MIN_VALUE,gaps=0;
                for(int i=0;i<4;i++){
                    average[i]=Math.round((double)sums[i]/members[i]);
                    min=Math.min(min,average[i]);max=Math.max(max,average[i]);
                    for(int j=0;j<i;j++){
                        long d=average[i]-average[j];
                        gaps+=d*d;
                    }
                }
                if(max-min<best||(max-min==best&&gaps<bestSquares)){
                    best=max-min;bestSquares=gaps;
                }
                return;
            }
            for(int team=0;team<4;team++){
                if(index<4&&team!=index||members[team]>=high)continue;
                members[team]++;sums[team]+=ratings[index];
                assign(index+1);
                members[team]--;sums[team]-=ratings[index];
            }
        }
    }
    private int verify(long[] ratings,long seed){
        long[] known=Arrays.stream(ratings).filter(a->a>=0).sorted().toArray();
        long median=known.length==0?0:(known[(known.length-1)/2]+known[known.length/2]+1)/2;
        var map=draw(ratings,seed);
        long[] effective=Arrays.stream(ratings).map(r->r<0?median:r).toArray();
        long[] heads=new long[4],sums=new long[4],means=new long[4];
        int[] count=new int[4];
        for(int p=0;p<ratings.length;p++){
            int team=map.get(p);
            sums[team]+=effective[p];count[team]++;
            heads[team]=Math.max(heads[team],effective[p]);
        }
        long[] sorted=Arrays.stream(effective).boxed().sorted(Comparator.reverseOrder()).mapToLong(Long::longValue).toArray();
        Arrays.sort(heads);
        long squares=0;
        for(int team=0;team<4;team++){
            assertEquals(sorted[team],heads[3-team]);
            means[team]=Math.round(sums[team]/(double)count[team]);
            for(int j=0;j<team;j++){
                long d=means[team]-means[j];squares+=d*d;
            }
        }
        Arrays.sort(means);
        var oracle=new Reference(sorted);oracle.assign(0);
        String sample=Arrays.toString(ratings);
        assertEquals(oracle.best,means[3]-means[0],sample);
        assertEquals(oracle.bestSquares,squares,sample);
        return oracle.checked;
    }
    @Test void unequalSizesFractionsAndTiesAgreeWithEveryPermutation(){
        Random rng=new Random(1392);
        for(int n=5;n<=16;n++)for(int trial=0;trial<4;trial++){
            long[] data=new long[n];
            for(int i=0;i<n;i++)
                data[i]=switch(trial){
                    case 0->rng.nextInt(3900);
                    case 1->rng.nextInt(5)*100;
                    case 2->i%3==0?-1:rng.nextInt(2800);
                    default->i==0?8200:rng.nextInt(11);
                };
            int checked=verify(data,rng.nextLong());
            if(n==16)assertEquals(369600,checked);
        }
        verify(new long[]{0,1,100,101,550,551,-1,-1,-1},192);
        verify(new long[]{1299,800,400,390,0},123);
    }
}
