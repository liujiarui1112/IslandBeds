package cn.xianjian.islandbeds;

import java.util.*;
import java.util.function.Function;
import java.util.random.RandomGenerator;

/**
 * Seed the four strongest players separately, including ties at the cutoff.
 * Each player uses one bit. First find the exact best power gap, then allow
 * roster preferences only inside a fixed band around that optimum.
 */
final class TeamBalancer {
    private static final int TEAMS = Rules.SIDES;

    // Ratings and team strengths are in hundredths, rounded half up.
    static long mean(long sum, int size) {
        return (sum + size / 2L) / size;
    }

    record History<T>(int games, long form, List<List<T>> previous) {
        History {
            // Older saves omit this list. Freeze both levels before a worker
            // can see them. Empty solo games still count towards the window.
            previous = previous == null ? List.of() : previous.stream()
                    .limit(MatchRating.TEAM_MEMORY)
                    .map(team -> team == null ? List.<T>of()
                            : team.stream().filter(Objects::nonNull).toList()).toList();
        }

        int repeatCost(T partner) {
            int mask = 0;
            for (int i = 0; i < previous.size(); i++)
                if (previous.get(i).contains(partner)) mask |= 1 << i;
            // Two consecutive rounds matter more than two isolated pairings.
            int cost = (mask & 1) * 9 + ((mask & 2) != 0 ? 4 : 0) + ((mask & 4) != 0 ? 1 : 0);
            if ((mask & 3) == 3) cost += 8;
            if (mask == 7) cost += 6;
            return cost;
        }
    }

    private record Entry<T>(T id, History<T> history, long rating, boolean newcomer) {}
    private record Group(int mask, long sum, long power, int newPairs,
                         int repeats, long second, long third, long spread) {}

    private static long median(long[] values, int length) {
        Arrays.sort(values, 0, length);
        return mean(values[(length - 1) / 2] + values[length / 2], 2);
    }

    /** An extra teammate must not dilute the strength of the players they join.
     * Compare the same number of leading members per team. For the extra
     * teammate, count a quarter of the midpoint of their rating and the
     * lobby median. That credits an extra defender even at low ratings.
     * For 8, 12 and 16 players this is exactly the ordinary team mean.
     */
    static long power(long sum, long weakest, int size, int base, long reference) {
        if (size == base) return mean(sum, base);
        return mean(8L * (sum - weakest) + weakest + reference, 8 * base);
    }

    static int tolerance(long reference) {
        // One percent of the reference, bounded to 0.05 .. 0.10 points.
        return Math.clamp(mean(reference, 100), 5, 10);
    }

    static <T> Map<T,Integer> draw(Collection<T> players, Function<T,History<T>> history,
                                   RandomGenerator random) {
        if (players.size() <= TEAMS) return Rules.distribute(players, random);
        Rules.checkRoster(players);
        int n = players.size();
        var input = new LinkedHashMap<T,History<T>>();
        long[] known = new long[n];
        int rated = 0;
        for (T id : players) {
            History<T> h = history.apply(id);
            input.put(id, h);
            if (h.games > 0) known[rated++] = h.form;
        }
        if (rated == 0) return Rules.distribute(players, random);
        long reference = median(known, rated);
        var ranked = new ArrayList<Entry<T>>(n);
        input.forEach((id,h) -> ranked.add(new Entry<>(id, h,
                h.games > 0 ? h.form : reference, h.games <= 0)));
        // Break true ties independently of queue order, UUID, colour and spawn slot.
        Collections.shuffle(ranked, random);
        ranked.sort(Comparator.comparingLong(Entry<T>::rating).reversed()
                .thenComparing(Entry<T>::newcomer));
        int[][] costs = new int[n][n];
        boolean hasPairs = false;
        for (int i = 0; i < n; i++) {
            Entry<T> a = ranked.get(i);
            for (int j = 0; j < i; j++) {
                Entry<T> b = ranked.get(j);
                // Histories can differ if only one player has played since.
                int value = a.history.repeatCost(b.id) + b.history.repeatCost(a.id);
                costs[i][j] = costs[j][i] = value;
                if (value > 0) hasPairs = true;
            }
        }
        int[] assignments = new int[n];
        if (!hasPairs && ranked.getFirst().rating == ranked.getLast().rating
                && ranked.getFirst().newcomer == ranked.getLast().newcomer) {
            for (int i = 0; i < n; i++) assignments[i] = i % TEAMS;
        } else {
            new TeamBalancer(ranked, costs, reference, random).solve(assignments);
        }

        var colours = new ArrayList<>(List.of(0,1,2,3));
        Collections.shuffle(colours, random);
        var order = new ArrayList<Integer>(n);
        for (int i = 0; i < n; i++) order.add(i);
        Collections.shuffle(order, random);
        var result = new LinkedHashMap<T,Integer>();
        for (int i : order) result.put(ranked.get(i).id, colours.get(assignments[i]));
        return result;
    }

    private static final int FIRST_FOUR = (1 << TEAMS) - 1;
    private final RandomGenerator random;
    private final int n, base, all, sameAsPrevious, required, eligible;
    private final long reference, total;
    private final Group[] byMask;
    private final Group[][] ordered;
    private final Group[] current = new Group[TEAMS];
    private final int[] winner = new int[TEAMS];
    private boolean ranking;
    private long limit = Long.MAX_VALUE;
    // One hundredth of mean gap must buy more than twenty-four hundredths
    // of improvement in the gap between team standard deviations.
    private static final int MEAN_PRIORITY = 24;
    private long bestBalance, bestGap, bestSecond, bestThird;
    private int bestNewPairs, bestRepeats, ties;
    private double bestVariance, bestSpreadVariance;

    private TeamBalancer(List<? extends Entry<?>> ranked, int[][] costs, long reference,
                         RandomGenerator random) {
        this.random = random;
        this.reference = reference;
        n = ranked.size();
        base = n / TEAMS;
        all = (1 << n) - 1;
        long sum = 0;
        int duplicates = 0;
        for (int i = 0; i < n; i++) {
            Entry<?> a = ranked.get(i);
            sum += a.rating;
            if (i > 0 && tied(a, ranked.get(i-1)) && equivalent(costs, i, i-1))
                duplicates |= 1 << i;
        }
        total = sum;
        sameAsPrevious = duplicates;

        // Everyone above fourth place must lead a different team. If the tie
        // crosses fourth, any tied player can fill a remaining lead position.
        // Only their partner costs can change; compare those identities too.
        int start = TEAMS-1, end = TEAMS;
        Entry<?> cutoff = ranked.get(start);
        while (start > 0 && tied(cutoff, ranked.get(start-1))) start--;
        while (end < n && tied(cutoff, ranked.get(end))) end++;
        int boundary = (1 << end) - (2 << start);
        boolean fixed = end == TEAMS || (duplicates & boundary) == boundary;
        required = fixed ? FIRST_FOUR : (1 << start) - 1;
        eligible = fixed ? FIRST_FOUR : (1 << end) - 1;

        int high = (n + TEAMS - 1) / TEAMS;
        byMask = new Group[all + 1];
        // After removing one team, the earliest remaining index is at most high.
        var buckets = new ArrayList<List<Group>>();
        for (int i = 0; i <= high; i++) buckets.add(new ArrayList<>());
        for (int mask = 1; mask <= all; mask++) {
            int count = Integer.bitCount(mask);
            if (count < base || count > high || (mask & eligible) == 0
                    || Integer.bitCount(mask & required) > 1) continue;
            Group g = byMask[mask] = group(ranked, costs, mask);
            int first = Integer.numberOfTrailingZeros(mask);
            if (first <= high) buckets.get(first).add(g);
        }
        ordered = new Group[high+1][];
        var byStrength = Comparator.comparingLong((Group g) -> Math.abs(g.power * n - total))
                .thenComparingInt(Group::newPairs).thenComparingInt(Group::repeats);
        for (int i = 0; i <= high; i++) {
            var candidates = buckets.get(i);
            candidates.sort(byStrength);
            ordered[i] = candidates.toArray(Group[]::new);
        }
    }

    private static boolean tied(Entry<?> a, Entry<?> b) {
        return a.rating == b.rating && a.newcomer == b.newcomer;
    }

    // Equal ratings alone are not interchangeable: swapping two players may
    // put one of them with the same teammates for a fourth consecutive game.
    private static boolean equivalent(int[][] costs, int a, int b) {
        for (int i = 0; i < costs.length; i++)
            if (i != a && i != b && costs[i][a] != costs[i][b]) return false;
        return true;
    }

    private Group group(List<? extends Entry<?>> ranked, int[][] costs, int mask) {
        long sum = 0, weakest = 0, second = 0, third = 0;
        int size = 0, fresh = 0, repeats = 0;
        double differences = 0;
        for (int bits = mask; bits != 0; bits &= bits - 1) {
            int index = Integer.numberOfTrailingZeros(bits);
            Entry<?> member = ranked.get(index);
            weakest = member.rating;
            sum += weakest;
            if (size == 1) second = weakest;
            if (size == 2) third = weakest;
            size++;
            if (member.newcomer) fresh++;
            for (int rest = bits & (bits - 1); rest != 0; rest &= rest - 1) {
                int other = Integer.numberOfTrailingZeros(rest);
                repeats += costs[index][other];
                Entry<?> teammate = ranked.get(other);
                differences += square(member.rating - teammate.rating);
            }
        }
        return new Group(mask, sum, power(sum, weakest, size, base, reference),
                fresh * (fresh - 1) / 2, repeats, second, third, deviation(differences, size));
    }

    // Population SD = sqrt(sum of all unordered squared pair differences) / size.
    // Compute once per candidate team using true personal ratings, excluding
    // the extra-player bonus. A solo team has no internal spread to compare.
    static long deviation(double differences, int size) {
        return size < 2 ? -1 : Math.round(Math.sqrt(differences) / size);
    }

    private void solve(int[] assignments) {
        search(0, all, Long.MAX_VALUE, Long.MIN_VALUE, total);
        if (limit == Long.MAX_VALUE) throw new IllegalStateException("no valid team sizes");
        // Pass one leaves limit one below the minimum. Freeze the new upper
        // bound so a chain of individually close choices cannot drift away.
        ranking = true;
        limit = limit + 1 + tolerance(reference);
        search(0, all, Long.MAX_VALUE, Long.MIN_VALUE, total);
        if (ties == 0) throw new IllegalStateException("no team within optimum band");
        for (int i = 0; i < TEAMS; i++)
            for (int bits = winner[i]; bits != 0; bits &= bits - 1)
                assignments[Integer.numberOfTrailingZeros(bits)] = i;
    }

    // Anchor each group at the highest remaining player, visiting an uncoloured
    // partition once. For the skill-only pass a fixed choice among ties is exact.
    private void search(int team, int available, long low, long high, long sum) {
        int left = TEAMS - team - 1;
        int leaders = ranking ? eligible : FIRST_FOUR;
        int duplicates = leaders == FIRST_FOUR ? sameAsPrevious & ~(FIRST_FOUR << 1) : sameAsPrevious;
        for (Group g : ordered[Integer.numberOfTrailingZeros(available)]) {
            if (limit < 0) return;
            if ((available & g.mask) != g.mask) continue;
            int rest = available ^ g.mask;
            if ((g.mask & duplicates & (rest << 1)) != 0 || Integer.bitCount(rest & leaders) < left) continue;
            int remaining = Integer.bitCount(rest);
            int extras = remaining - base * left;
            if (extras < 0 || extras > left) continue;
            long min = Math.min(g.power, low), max = Math.max(g.power, high);
            if (max - min > limit) continue;
            long unused = sum - g.sum;
            // Every group is at least as strong as its ordinary mean. Dropping
            // the weakest-member deduction gives a safe upper bound on the
            // remaining average power, even when the sizes differ.
            long lower = mean(unused, remaining);
            long upper = mean(unused * 8 + reference * extras, base * left * 8);
            if (Math.max(max, lower) - Math.min(min, upper) > limit) continue;
            if (ranking && ties > 0) {
                int fresh = g.newPairs, repeats = g.repeats;
                if (team > 0) {
                    fresh += current[0].newPairs;
                    repeats += current[0].repeats;
                }
                if (fresh > bestNewPairs || (fresh == bestNewPairs && repeats > bestRepeats)) continue;
            }
            current[team] = g;
            if (team == 0) search(1, rest, min, max, unused);
            else complete(rest, min, max, duplicates);
        }
    }

    // Picking the third group determines the fourth. Include the anchor alone
    // in the enumeration for games with one-player teams.
    private void complete(int available, long min, long max, int duplicates) {
        int anchor = Integer.lowestOneBit(available);
        int extras = available & ~anchor & ~(ranking ? required : FIRST_FOUR);
        for (int bits = extras; ; bits = (bits - 1) & extras) {
            int mask = anchor | bits, other = available ^ mask;
            Group c = byMask[mask], d = byMask[other];
            if (c != null && d != null && (mask & duplicates & (other << 1)) == 0) {
                long gap = Math.max(max, Math.max(c.power, d.power)) - Math.min(min, Math.min(c.power, d.power));
                if (gap <= limit) {
                    if (ranking) rank(current[0], current[1], c, d, gap);
                    else limit = gap - 1;
                }
            }
            if (bits == 0 || limit < 0) return;
        }
    }

    private static double square(long x) { return (double)x * x; }

    private static long lowerSpread(long x, long y) {
        if (x < 0) return y;
        return y < 0 ? x : Math.min(x, y);
    }

    private static double spreadDifference(long x, long y) {
        return x < 0 || y < 0 ? 0 : square(x-y);
    }

    private void rank(Group a, Group b, Group c, Group d, long gap) {
        int fresh = a.newPairs + b.newPairs + c.newPairs + d.newPairs;
        int repeats = a.repeats + b.repeats + c.repeats + d.repeats;
        int order = ties == 0 ? -1 : Integer.compare(fresh, bestNewPairs);
        if (order == 0) order = Integer.compare(repeats, bestRepeats);
        if (order > 0) return;
        long lo = lowerSpread(lowerSpread(a.spread,b.spread), lowerSpread(c.spread,d.spread));
        long hi = Math.max(Math.max(a.spread,b.spread), Math.max(c.spread,d.spread));
        long balance = MEAN_PRIORITY * gap + hi - lo;
        if (order == 0) order = Boolean.compare(gap != 0, bestGap != 0);
        if (order == 0) order = Long.compare(balance, bestBalance);
        if (order == 0) order = Long.compare(gap, bestGap);
        if (order > 0) return;
        double variance = square(a.power-b.power) + square(a.power-c.power) + square(a.power-d.power)
                + square(b.power-c.power) + square(b.power-d.power) + square(c.power-d.power);
        long second = a.second + b.second + c.second + d.second;
        long third = a.third + b.third + c.third + d.third;
        if (order == 0) order = Double.compare(variance, bestVariance);
        if (order > 0) return;
        double spreadVariance = spreadDifference(a.spread,b.spread) + spreadDifference(a.spread,c.spread)
                + spreadDifference(a.spread,d.spread) + spreadDifference(b.spread,c.spread)
                + spreadDifference(b.spread,d.spread) + spreadDifference(c.spread,d.spread);
        if (order == 0) order = Double.compare(spreadVariance, bestSpreadVariance);
        if (order == 0) order = Long.compare(bestSecond, second);
        if (order == 0) order = Long.compare(bestThird, third);
        if (order > 0) return;
        if (order < 0) ties = 0;
        if (random.nextInt(++ties) != 0) return;
        bestNewPairs = fresh;
        bestRepeats = repeats;
        bestBalance = balance;
        bestGap = gap;
        bestSpreadVariance = spreadVariance;
        bestVariance = variance;
        bestSecond = second;
        bestThird = third;
        winner[0] = a.mask;
        winner[1] = b.mask;
        winner[2] = c.mask;
        winner[3] = d.mask;
    }
}
