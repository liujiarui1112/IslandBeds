package cn.xianjian.islandbeds;

import com.google.gson.Gson;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.*;
import java.util.function.IntUnaryOperator;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

final class SizeLearningTest {
    private static final Gson JSON=new Gson();
    private static final int[] SIZES={4,8,12,16};

    private static Map<UUID,Long> sample(int offset,int n,IntUnaryOperator points) {
        Map<UUID,Long> stats=new LinkedHashMap<>();
        for(int k=offset;k<offset+n;k++)stats.put(new UUID(1,k),(long)points.applyAsInt(k));
        return stats;
    }

    private static Map<UUID,Long> sample(int offset,int n,int points) {
        return sample(offset,n,i->points);
    }

    private static void neutral(SizeLearning model) {
        for(int n=2;n<=16;n++)assertEquals(10_000,model.factor(n));
    }

    @Test void startsEnabledAndUsesTheActualNumberWhoStarted() {
        var model=new SizeLearning();
        neutral(model);
        for(int n=2;n<=16;n++)assertEquals(n<=4?0:n<=8?1:n<=12?2:3,SizeLearning.band(n));
        assertThrows(IllegalArgumentException.class,()->model.factor(1));
        assertThrows(IllegalArgumentException.class,()->model.factor(17));
        var first=sample(0,4,8);
        assertTrue(model.observe(4,first));
        first.clear();
        assertEquals(4,model.snapshot().recent().getFirst().scores().size());
        assertEquals(1,model.snapshot().rounds());
        neutral(model);
        int locked=model.factor(8);
        assertTrue(model.observe(8,sample(0,8,10)));
        assertEquals(10_000,locked);
        assertTrue(model.factor(4)>10_000);
        assertTrue(model.factor(8)<10_000);
        assertEquals(model.factor(2),model.factor(4));
        assertEquals(model.factor(5),model.factor(8));
        assertEquals(10_000,model.factor(9));
        assertEquals(10_000,model.factor(16));
    }

    @Test void disjointGroupsAndUnmatchedExpertsCannotChangeTheScale() {
        var model=new SizeLearning();
        for(int i=0;i<35;i++){
            model.observe(4,sample(0,4,2));
            model.observe(8,sample(4,8,90));
            model.observe(16,sample(20,16,15));
        }
        neutral(model);
        var overlap=new SizeLearning();
        for(int i=0;i<24;i++){
            overlap.observe(4,sample(0,4,x->x+1));
            overlap.observe(16,sample(0,16,x->x<4?x+1:400));
        }
        neutral(overlap);
    }

    @Test void learningIsBidirectionalAndEveryRoundAndMultiplierAreBounded() {
        var model=new SizeLearning();
        int[] before={10000,10000,10000,10000};
        for(int k=0;k<400;k++) {
            int n=SIZES[k%4];
            int start=(k/4*4)%(64-n+1);
            int pts=k%4<2?1:999_999;
            assertTrue(model.observe(n,sample(start,n,pts)));
            for(int j=0;j<4;j++){
                int factor=model.factor(SIZES[j]);
                assertTrue(8_500<=factor&&factor<=11_500);
                assertTrue(Math.abs(factor-before[j])<=50);
                before[j]=factor;
            }
        }
        assertEquals(400,model.snapshot().rounds());
        assertEquals(256,model.snapshot().recent().size());
        assertEquals(11500,model.factor(4));
        assertEquals(8500,model.factor(16));
        // The same server can later reverse its scoring environment.
        for(int k=0;k<420;k++){
            int n=SIZES[k%4];
            model.observe(n,sample((k/4*4)%(64-n+1),n,k%4<2?28:2));
        }
        assertTrue(model.factor(4)<10_000);
        assertTrue(model.factor(16)>10_000);
    }

    @Test void rejectsNoActivityAndMassForfeitsButKeepsLegitimateZeroes() {
        var model=new SizeLearning();
        assertFalse(model.observe(2,sample(0,2,0)));
        assertFalse(model.observe(2,sample(0,1,7)));
        assertFalse(model.observe(8,sample(0,5,300)));
        assertFalse(model.observe(12,sample(0,13,100)));
        assertFalse(model.observe(16,Map.of()));
        assertEquals(0,model.snapshot().rounds());
        assertTrue(model.observe(8,sample(0,6,k->k==0?9:0)));
        assertEquals(8,model.snapshot().recent().getFirst().starters());
        assertEquals(6,model.snapshot().recent().getFirst().scores().size());
        model.observe(4,sample(0,4,10));
        assertTrue(model.factor(8)>model.factor(4));
    }

    @Test void snapshotIsImmutableAndRestartLearnsExactlyTheSameNextCoefficients() {
        var model=new SizeLearning();
        for(int i=0;i<270;i++){
            int n=SIZES[i%4];
            model.observe(n,sample((i/4)%12,n,k->k%6+n));
        }
        var snapshot=model.snapshot();
        assertThrows(UnsupportedOperationException.class,()->snapshot.recent().getFirst().scores().clear());
        assertThrows(UnsupportedOperationException.class,()->snapshot.recent().clear());
        assertThrows(UnsupportedOperationException.class,()->snapshot.factors().clear());
        var loaded=new SizeLearning(JSON.fromJson(JSON.toJson(snapshot),SizeLearning.State.class));
        assertEquals(snapshot,loaded.snapshot());
        for(int i=0;i<10;i++){
            var game=sample(i,5,17+i);
            model.observe(5,game);loaded.observe(5,game);
            assertEquals(model.snapshot(),loaded.snapshot());
        }
        assertEquals(270,snapshot.rounds());
        assertThrows(IllegalArgumentException.class,()->new SizeLearning.State(1,0,List.of(10000,9900,0,10000),List.of()));
        assertThrows(IllegalArgumentException.class,()->new SizeLearning.State(2,0,List.of(10000,10000,10000,10000),List.of()));
    }

    @Test void fixedMultiplierNeverAltersRawStatisticsOrTheFirstGameRule(){
        var p=new Records.Profile();
        p.addWeighted(10_050,true,1,7,1,0,0);
        assertEquals(1508,p.history().form());
        assertEquals(1500,p.ratingHundredths().orElseThrow());
        assertEquals(1,p.beds);assertEquals(1,p.finals);
        assertEquals(7,p.partialBedPoints);
        assertEquals(List.of(15L),p.recentPoints);
        p.addWeighted(9_950,false,1,7,1,0,3);
        assertEquals(1500,p.history().form());
        assertEquals(0,p.sizeCorrection);
        assertEquals(List.of(9950,10050),p.recentFactors);
        assertThrows(IllegalArgumentException.class,()->p.addWeighted(0,false,0,0,0,0,0));
        assertEquals(2,p.games);
    }

    @Test void oldWindowStaysNeutralAndLockedCorrectionsOutliveTheRecentList(){
        var rng=new Random(1274);
        for(int prior:List.of(0,1,5,6,19,20,21,35,71,400)){
            var p=new Records.Profile();
            List<Long> expected=new ArrayList<>();
            long raw=0;
            for(int i=0;i<prior;i++){
                int score=rng.nextInt(42);
                p.addGame(false,0,0,0,score,1);
                raw+=score;
                expected.addFirst(score*10_000L);
            }
            p.recentFactors=null; // Existing 2.1.0 save, with real recent raw scores.
            assertEquals(MatchRating.form(p.games,raw,p.recentPoints),p.history().form());
            for(int k=0;k<115;k++){
                int factor=8500+rng.nextInt(3001),score=rng.nextInt(46);
                p.addWeighted(factor,false,0,0,0,score,2);
                expected.addFirst((long)score*factor);raw+=score;
                int n=expected.size(),scale=Math.max(1,n-20);
                long sum=0,units=0;
                for(int i=0;i<n;i++){
                    long weight=i<5?4L*scale:i<20?scale:Math.min(15,scale);
                    sum+=expected.get(i)*weight;
                    units+=weight;
                }
                long exact=BigDecimal.valueOf(sum).divide(BigDecimal.valueOf(100*units),
                        0,RoundingMode.HALF_UP).longValueExact();
                if(k%11==1)p=JSON.fromJson(JSON.toJson(p),Records.Profile.class);
                assertEquals(exact,p.history().form(),"old "+prior+" round "+k);
                assertEquals(Math.min(k+1,20),p.recentFactors.size());
                assertEquals(Math.min(n,20),p.recentPoints.size());
                assertEquals(raw,p.kills);
                assertEquals(Math.round(raw*100.0/n),p.ratingHundredths().orElseThrow());
            }
        }
    }

    @Test void smallDifferencesProduceSmallerCorrectionsThanPersistentLargeOnes(){
        var noise=new SizeLearning();
        var contrast=new SizeLearning();
        for(int i=0;i<100;i++){
            int offset=4*(i%12);
            noise.observe(4,sample(offset,4,20));
            noise.observe(8,sample(offset,8,21));
            contrast.observe(4,sample(offset,4,8));
            contrast.observe(8,sample(offset,8,10));
        }
        assertTrue(noise.factor(4)>10_000&&noise.factor(4)<10_150);
        assertTrue(noise.factor(8)<10_000&&noise.factor(8)>9_850);
        assertTrue(contrast.factor(4)>10_800);
        assertTrue(contrast.factor(8)<9_250);
        double correctedDifference=Math.abs(8.0*contrast.factor(4)-10.0*contrast.factor(8))/10_000.0;
        assertTrue(correctedDifference<.45);
    }

    @Test void zeroScoringSharedPlayersDoNotBreakTheFit(){
        var m=new SizeLearning();
        m.observe(4,sample(0,4,20));
        m.observe(12,sample(0,12,k->k<4?0:15));
        assertTrue(m.factor(4)<10000&&m.factor(12)>10000);
        var reverse=new SizeLearning();
        reverse.observe(12,sample(0,12,25));
        reverse.observe(4,sample(10,4,k->k<12?0:18));
        assertTrue(reverse.factor(4)>10000&&reverse.factor(12)<10000);
        assertEquals(10000,reverse.factor(8));
    }

    @Test void aServerWithNoNewOverlapEventuallyReturnsToNeutral(){
        var model=new SizeLearning();
        for(int i=0;i<12;i++){
            model.observe(8,sample(0,8,15));
            model.observe(4,sample(0,4,3));
        }
        assertTrue(model.factor(4)>model.factor(8));
        for(int i=0;i<SizeLearning.WINDOW+30;i++)model.observe(4,sample(0,4,9));
        neutral(model);
    }
}
