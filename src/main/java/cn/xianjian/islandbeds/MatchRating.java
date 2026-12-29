package cn.xianjian.islandbeds;

import java.util.List;

/** All public game totals stay cumulative. Only matchmaking uses this moving window. */
final class MatchRating {
    static final int RECENT = 5;
    static final int WINDOW = 20;
    static final int TEAM_MEMORY = 3;

    private MatchRating() {}

    static long points(int beds, long partial, int finals, int kills) {
        return partial + 5L * beds + 3L * finals + kills;
    }

    /**
     * Units per game, newest first: 4 for each of the last 5, 1 for each of
     * the next 15, then up to 15 units for the whole earlier history.
     * The full buckets have weights 20:15:15 (40:30:30). Ramp up an incomplete
     * bucket so the 21st game can't give one old result 30% of the rating.
     * A migrated save has no per-round data for its old games. Use their mean
     * only for the slots without data, never count the new rounds twice.
     */
    static long form(int games, long total, List<Long> newest) {
        return form(games,total,newest,0,null);
    }

    /** Each match uses the multiplier fixed when it started. Old, unlabelled
     * scores stay neutral. Keep basis points through the entire calculation,
     * including scores outside the twenty-game window; round only at the end.
     */
    static long form(int games, long total, List<Long> newest, long correction, List<Integer> factors) {
        if (games <= 0) return 0;
        if (total < 0) return 0;
        long neutral = total * SizeLearning.ONE;
        long lifetime = neutral + correction;
        if (lifetime < total * SizeLearning.MIN || lifetime > total * SizeLearning.MAX)
            return hundredths(neutral,games);
        if (games <= RECENT || newest == null || newest.isEmpty())
            return hundredths(lifetime,games);
        int tracked = Math.min(Math.min(games,WINDOW),newest.size());
        int units = 4 * RECENT + Math.min(games - RECENT, 2 * (WINDOW - RECENT));
        int knownUnits = tracked + 3 * Math.min(tracked,RECENT);
        long older = lifetime, rawLeft = total, weighted = 0;
        for (int i=0; i<tracked; i++) {
            Long score = newest.get(i);
            if (score == null || score < 0 || score > rawLeft) return hundredths(lifetime,games);
            int factor = SizeLearning.ONE;
            if (factors != null && i < factors.size()) {
                Integer saved = factors.get(i);
                if (saved == null || saved < SizeLearning.MIN || saved > SizeLearning.MAX)
                    return hundredths(lifetime,games);
                factor = saved;
            }
            rawLeft -= score;
            long value = score * factor;
            older -= value;
            weighted += value * (i < RECENT ? 4 : 1);
        }
        if (older < rawLeft * SizeLearning.MIN || older > rawLeft * SizeLearning.MAX)
            return hundredths(lifetime,games);
        int unknown = games - tracked;
        if (unknown == 0 && rawLeft != 0) return hundredths(lifetime,games);
        // The fractional part discarded here is < 1 basis point. The final
        // half-up threshold is an integer, so it cannot change the result.
        if (unknown > 0) weighted += older * (units-knownUnits) / unknown;
        return hundredths(weighted,units);
    }

    private static long hundredths(long scaledPoints, int units) {
        long divisor = (SizeLearning.ONE / 100L) * units;
        return (scaledPoints + divisor/2) / divisor;
    }
}
