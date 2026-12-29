package cn.xianjian.islandbeds;

import com.google.gson.Gson;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

final class MatchRatingTest {
    @Test void noBufferFromTheFirstGameAndNoChangeToLifetimeRecords() {
        var p=new Records.Profile();
        p.addGame(false,1,7,2,4,3);
        assertEquals(2200,p.history().form());
        for(int i=1;i<5;i++) {
            p.addGame(false,0,0,0,0,0);
            assertEquals(p.ratingHundredths().orElseThrow(),p.history().form());
        }
        p.addGame(false,0,0,0,0,0);
        assertEquals(105,p.history().form());
        assertEquals(367,p.ratingHundredths().orElseThrow());
        assertEquals(List.of(0L,0L,0L,0L,0L,22L),p.recentPoints);
    }

    @Test void recentFiveThenFifteenAndLongHistoryContributeFortyThirtyThirty() {
        var p=new Records.Profile();
        for(int i=0;i<60;i++)p.addGame(false,0,0,0,2,0);
        for(int i=0;i<15;i++)p.addGame(false,0,0,0,6,0);
        for(int i=0;i<5;i++)p.addGame(false,0,0,0,19,0);
        assertEquals(1000,p.history().form()); // .40*19 + .30*6 + .30*2
        assertEquals(381,p.ratingHundredths().orElseThrow());
        assertEquals(20,p.recentPoints.size());
        assertEquals(3,p.recentTeams.size());
        assertEquals(0,MatchRating.form(0,0,null));
        assertEquals(100,MatchRating.form(21,36,Collections.nCopies(20,0L)));
        assertEquals(0,MatchRating.form(100,0,Collections.nCopies(20,0L)));
    }

    @Test void newestThreeLineupsSurviveRestartEvenWhenSoloRoundsIntervene() {
        var gson=new Gson();
        var p=gson.fromJson("""
            {"name":"test","games":51,"kills":102,"wins":9,"favorites":["wool"]}
            """,Records.Profile.class);
        UUID a=UUID.randomUUID(),b=UUID.randomUUID(),c=UUID.randomUUID();
        assertEquals(0,p.history().repeatCost(a));
        assertEquals(200,p.history().form());
        p.addGame(true,0,0,0,12,0,a,b,c);
        assertEquals(280,p.history().form());
        assertEquals(9,p.history().repeatCost(a));
        p.addGame(true,0,0,0,2,0,a,c);
        assertEquals(21,p.history().repeatCost(a));
        assertEquals(4,p.history().repeatCost(b));
        p.addGame(false,0,0,0,2,0,a);
        assertEquals(28,p.history().repeatCost(a));
        assertEquals(1,p.history().repeatCost(b));
        var loaded=gson.fromJson(gson.toJson(p),Records.Profile.class);
        assertEquals(p.history(),loaded.history());
        loaded.addGame(true,0,0,0,2,0);
        assertEquals(List.of(List.of(),List.of(a),List.of(a,c)),loaded.recentTeams);
        assertEquals(0,loaded.history().repeatCost(b));
        assertEquals(5,loaded.history().repeatCost(a));
        assertEquals(1,loaded.history().repeatCost(c));
        assertEquals(55,loaded.games);
        assertEquals(12,loaded.wins);
        assertEquals(List.of("wool"),loaded.favorites);
    }

    // For every unrecorded position expand the old aggregate as a fraction,
    // then average with an independent exact decimal calculation.
    @Test void legacyAndFreshWindowsMatchExactWeightedAverageAtEveryBoundary() {
        var rng=new Random(13209);
        var gson=new Gson();
        for(int previous:List.of(0,1,3,5,6,18,19,20,21,34,35,90,201,20000)){
            var p=new Records.Profile();
            p.games=previous;p.kills=previous==0?0:rng.nextInt(previous*13);
            int old=p.kills;
            var results=new ArrayList<Integer>();
            for(int extra=0;extra<90;extra++){
                long numerator=0,weight=0;
                int denom=Math.max(1,previous),n=previous+extra;
                // Each early game contributes at most one unit, all pre-window
                // games together at most fifteen. Scale to avoid fractions.
                long scale=Math.max(1,n-20);
                for(int k=0;k<Math.min(20,n);k++){
                    long unit=(k<5?4:1)*scale;
                    numerator+=unit*(k<extra?results.get(k)*(long)denom:old);
                    weight+=unit;
                }
                if(n>20){
                    int remaining=n-20;
                    long older=results.stream().skip(20).mapToLong(Integer::longValue).sum()*denom
                            +(long)old*Math.min(previous,remaining);
                    numerator+=Math.min(15,remaining)*older;
                    weight+=Math.min(15,remaining)*scale;
                }
                long expected=n==0?0:BigDecimal.valueOf(numerator).divide(BigDecimal.valueOf(weight*denom),
                        2,RoundingMode.HALF_UP).movePointRight(2).longValueExact();
                assertEquals(expected,p.history().form(),"old "+previous+" new "+extra);
                if(extra%8==3)p=gson.fromJson(gson.toJson(p),Records.Profile.class);
                int next=rng.nextInt(57);
                results.addFirst(next);
                p.addGame(false,0,0,0,next,1);
                assertEquals(Math.min(extra+1,20),p.recentPoints.size());
                assertEquals(Math.min(extra+1,3),p.recentTeams.size());
            }
        }
    }

    @Test void invalidOptionalWindowFallsBackToIntactLifetimeTotals(){
        for(var bad:List.of(List.of(100L),List.of(0L,-1L),Arrays.asList(null,2L),
                Collections.nCopies(6,0L)))assertEquals(167,MatchRating.form(6,10,bad));
    }
}
