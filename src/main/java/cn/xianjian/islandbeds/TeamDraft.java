package cn.xianjian.islandbeds;

import java.util.*;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Function;

/**
 * Preparing a draw never locks the queue. The worker has IDs and immutable
 * history only. A stale or unfinished plan cannot delay a start or restore a
 * withdrawn player. The configured scheduler owns the worker's lifetime.
 */
final class TeamDraft<T> implements Runnable {
    private final Map<T,TeamBalancer.History<T>> snapshot;
    private volatile Map<T,Integer> result;

    TeamDraft(Collection<T> players, Function<T,TeamBalancer.History<T>> read) {
        Rules.checkRoster(players);
        var saved = new LinkedHashMap<T,TeamBalancer.History<T>>();
        for (T id : players) saved.put(id,read.apply(id));
        snapshot = Collections.unmodifiableMap(saved);
    }

    @Override public void run() {
        result = Collections.unmodifiableMap(TeamBalancer.draw(
                snapshot.keySet(), snapshot::get, ThreadLocalRandom.current()));
    }

    /** Called on the server thread after final seat and inventory checks. */
    static <T> Map<T,Integer> finish(TeamDraft<T> pending, Collection<T> players,
                                     Function<T,TeamBalancer.History<T>> read) {
        Map<T,Integer> ready = pending == null ? null : pending.result;
        if (ready != null && players.size() == ready.size()
                && pending.snapshot.keySet().equals(new HashSet<>(players))
                && players.stream().allMatch(id -> pending.snapshot.get(id).equals(read.apply(id))))
            return ready;
        return TeamBalancer.draw(players, read, ThreadLocalRandom.current());
    }
}
