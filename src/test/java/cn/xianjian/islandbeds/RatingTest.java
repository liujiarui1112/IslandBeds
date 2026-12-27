package cn.xianjian.islandbeds;

import com.google.gson.Gson;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

final class RatingTest {
    @Test void threeHeartHitsOnlyTheLastCountsAsABrokenBed(){
        var bed=new BedState(3,600);
        assertEquals(BedState.Result.DAMAGED,bed.strike(0));assertEquals(3,bed.partialPoints());
        assertEquals(BedState.Result.PROTECTED,bed.strike(599));
        assertEquals(BedState.Result.DAMAGED,bed.strike(600));assertEquals(4,bed.partialPoints());
        assertEquals(BedState.Result.BROKEN,bed.strike(1200));
        assertEquals(BedState.Result.GONE,bed.strike(1201));
        assertTrue(bed.restoreSingle());assertTrue(bed.repair());
        assertEquals(BedState.Result.DAMAGED,bed.strike(1300));assertEquals(4,bed.partialPoints());
        assertEquals(BedState.Result.BROKEN,bed.strike(1900));
        var p=new Records.Profile();
        p.addGame(true,2,3+4+4,1,2,3);
        assertEquals(2600,p.ratingHundredths().orElseThrow());
        assertEquals(2,p.beds);assertEquals(1,p.finals);assertEquals(2,p.kills);
    }
    @Test void oldStatsAreReusedAndNewStatsPersistWithoutAnyRoundTripDrift(){
        var gson=new Gson();
        var p=gson.fromJson("""
            {"games":4,"wins":2,"kills":7,"finals":3,"beds":2,"deaths":20,"favorites":["wool"]}
            """,Records.Profile.class);
        assertEquals(650,p.ratingHundredths().orElseThrow());
        p.addGame(true,1,7,1,1,0);
        assertEquals(840,p.ratingHundredths().orElseThrow());
        var saved=gson.toJson(p);assertFalse(saved.contains("rating"));
        var reloaded=gson.fromJson(saved,Records.Profile.class);
        assertEquals(p.ratingHundredths(),reloaded.ratingHundredths());
        assertEquals(7,reloaded.partialBedPoints);
        assertEquals(List.of("wool"),reloaded.favorites);
        assertEquals(1,reloaded.streak);assertEquals(3,reloaded.wins);
        reloaded.addGame(false,0,0,0,0,9);
        assertEquals(700,reloaded.ratingHundredths().orElseThrow());
        assertEquals(0,reloaded.streak);
    }
    @Test void exactHalfUpAtTheHundredthAndNoCumulativeRounding(){
        var p=new Records.Profile();
        assertTrue(p.ratingHundredths().isEmpty());
        p.addGame(false,0,0,0,0,1);
        assertEquals(0,p.ratingHundredths().orElseThrow());
        p.addGame(true,0,0,0,1,0);
        for(int n=3;n<=250;n++){
            p.addGame(false,0,0,0,0,1);
            long expected=BigDecimal.ONE.divide(BigDecimal.valueOf(n),2,RoundingMode.HALF_UP).movePointRight(2).longValueExact();
            assertEquals(expected,p.ratingHundredths().orElseThrow(),"games "+n);
            if(n==8)assertEquals(13,expected);
        }
        p.games=200;p.kills=201;
        assertEquals(101,p.ratingHundredths().orElseThrow());
        assertEquals(501,TeamBalancer.mean(1001,2));
        assertEquals(700,TeamBalancer.mean(2099,3));
        assertEquals(251,TeamBalancer.mean(1002,4));
    }
    @Test void highTotalsDoNotOverflowOrImposeARatingCeiling(){
        var p=new Records.Profile();
        p.addGame(false,1_000_000_000,0,1_000_000_000,3,0);
        assertEquals(800_000_000_300L,p.ratingHundredths().orElseThrow());
    }
}
