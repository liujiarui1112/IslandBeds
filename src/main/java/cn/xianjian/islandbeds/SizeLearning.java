package cn.xianjian.islandbeds;

import java.util.*;

/**
 * Server-local calibration of scoring opportunities across roster sizes.
 * Samples contain completed games only, never adjusted points. Compare the
 * same people on both sides of each estimate so a lobby full of strong or
 * weak players cannot, by itself, make a size easier or harder.
 */
final class SizeLearning {
    static final int ONE = 10_000; // Basis points; 10,000 is a neutral multiplier.
    static final int MIN = 8_500, MAX = 11_500, STEP = 50;
    static final int WINDOW = 256;
    private static final int BANDS = 4, VERSION = 1;
    private static final double DECAY = Math.pow(.5, 1.0 / 96);
    private static final double PRIOR = 6.0;
    private static final double MAX_LOG_RATIO = Math.log(1.5);
    private static final double NOISE_SCALE = .08;

    // Preserve order across JSON round trips and share no mutable data with IO.
    record Round(int starters, Map<UUID,Long> scores) {
        Round {
            if (starters < Rules.MIN || starters > Rules.CAP || scores == null
                    || scores.size() < 2 || scores.size() > starters || 4 * scores.size() < 3 * starters)
                throw new IllegalArgumentException("invalid completed roster");
            boolean activity = false;
            for (var entry : scores.entrySet()) {
                if (entry.getKey() == null || entry.getValue() == null || entry.getValue() < 0)
                    throw new IllegalArgumentException("invalid score");
                if (entry.getValue() > 0) activity = true;
            }
            if (!activity) throw new IllegalArgumentException("no scored action");
            scores = Collections.unmodifiableMap(new LinkedHashMap<>(scores));
        }
    }
    record State(int version, long rounds, List<Integer> factors, List<Round> recent) {
        State {
            if (version != VERSION || rounds < 0 || recent == null || recent.size() != Math.min(rounds, WINDOW)
                    || factors == null || factors.size() != BANDS || factors.stream().anyMatch(
                            factor -> factor == null || factor < MIN || factor > MAX))
                throw new IllegalArgumentException("invalid size learning state");
            factors = List.copyOf(factors);
            recent = List.copyOf(recent);
        }
    }

    private final Deque<Round> games = new ArrayDeque<>();
    private final int[] factors = {ONE,ONE,ONE,ONE};
    private long rounds;

    SizeLearning() {}

    SizeLearning(State saved) {
        games.addAll(saved.recent);
        for (int i=0; i<BANDS; i++) factors[i] = saved.factors.get(i);
        rounds = saved.rounds;
    }

    static int band(int starters) {
        if (starters < Rules.MIN || starters > Rules.CAP)
            throw new IllegalArgumentException("invalid starter count");
        return (starters - 1) / 4;
    }

    int factor(int starters) { return factors[band(starters)]; }
    State snapshot() {
        return new State(VERSION, rounds, Arrays.stream(factors).boxed().toList(), List.copyOf(games));
    }

    // Called once at normal settlement, after any missing active players have
    // been removed. A zero from an actual participant remains a valid score.
    boolean observe(int starters, Map<UUID,Long> completed) {
        if (starters < Rules.MIN || starters > Rules.CAP || completed.size() < 2
                || completed.size() > starters || 4 * completed.size() < 3 * starters
                || completed.values().stream().noneMatch(v -> v > 0)) return false;
        Round next = new Round(starters, completed);
        games.addFirst(next);
        if (games.size() > WINDOW) games.removeLast();
        rounds++;
        update();
        return true;
    }

    private static final class PlayerStats {
        final double[] points = new double[BANDS];
        final double[] games = new double[BANDS];
        final double[] exposure = new double[BANDS];
    }

    private void update() {
        Map<UUID,PlayerStats> players = new LinkedHashMap<>();
        double age = 1.0;
        for (Round game : games) {
            int i = band(game.starters);
            for (var entry : game.scores.entrySet()) {
                var p = players.computeIfAbsent(entry.getKey(), ignored -> new PlayerStats());
                p.points[i] += age * entry.getValue();
                p.games[i] += age;
                // A 16-player game is one observation, not sixteen independent matches.
                p.exposure[i] += age / game.starters;
            }
            age *= DECAY;
        }

        // Fit four log multipliers. The prior toward zero (=1.0) both damps
        // low support and anchors disconnected bands without a reference lobby.
        // For bands i,j the desired contrast is log(c_i/c_j)=log(raw_j/raw_i).
        double[][] a = new double[BANDS][BANDS+1];
        for (int i=0; i<BANDS; i++) a[i][i] = PRIOR;
        for (int i=0; i<BANDS; i++) {
            for (int j=0; j<i; j++) {
                double left = 0, right = 0, overlap = 0;
                for (PlayerStats p : players.values()) {
                    if (p.games[i] == 0 || p.games[j] == 0) continue;
                    double x = p.points[i] / p.games[i], y = p.points[j] / p.games[j];
                    if (x+y == 0) continue;
                    // Cap repeat exposure per player and apply identical leverage
                    // to both of their means. Outliers never alter actual scores.
                    double matched = Math.min(1.0, Math.min(p.exposure[i],p.exposure[j]));
                    double weight = matched * Math.min(1.0, 40.0 / (x+y));
                    left += weight*x;
                    right += weight*y;
                    overlap += matched * Math.min(1.0, (x+y)/6.0);
                }
                if (overlap == 0) continue;
                double contrast = left == 0 ? MAX_LOG_RATIO : right == 0 ? -MAX_LOG_RATIO
                        : Math.clamp(Math.log(right/left), -MAX_LOG_RATIO, MAX_LOG_RATIO);
                // Smoothly damp small contrasts caused by chance. No sample
                // threshold: there is still a signal from the first overlap.
                double signal = contrast * contrast;
                contrast *= .25 + .75 * signal / (signal + NOISE_SCALE * NOISE_SCALE);
                a[i][i] += overlap;
                a[j][j] += overlap;
                a[i][j] -= overlap;
                a[j][i] -= overlap;
                a[i][BANDS] += overlap*contrast;
                a[j][BANDS] -= overlap*contrast;
            }
        }
        solve(a);
        for (int i=0; i<BANDS; i++) {
            int target = Math.clamp(Math.round(ONE*Math.exp(a[i][BANDS])),MIN,MAX);
            factors[i] += Math.clamp(target-factors[i],-STEP,STEP);
        }
    }

    // The prior makes this 4x4 system strictly diagonally dominant.
    private static void solve(double[][] a) {
        for (int i=0; i<BANDS; i++) {
            double pivot = a[i][i];
            for (int k=i; k<=BANDS; k++) a[i][k] /= pivot;
            for (int j=0; j<BANDS; j++) {
                if (j == i) continue;
                double multiple = a[j][i];
                for (int k=i; k<=BANDS; k++) a[j][k] -= multiple*a[i][k];
            }
        }
    }
}
