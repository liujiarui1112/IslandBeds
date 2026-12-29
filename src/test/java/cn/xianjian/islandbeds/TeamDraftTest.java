package cn.xianjian.islandbeds;

import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

final class TeamDraftTest {
    private static final List<Integer> IDS=IntStream.range(0,16).boxed().toList();

    private static TeamBalancer.History<Integer> profile(int i) {
        return new TeamBalancer.History<>(1,2000-100L*i,List.of());
    }

    @Test void noMutableHistoryOrProfileReadCrossesThreads() throws Exception {
        var last=new ArrayList<>(List.of(1));
        var memory=new ArrayList<List<Integer>>();
        memory.add(last);
        var h=new TeamBalancer.History<>(1,2000,memory);
        last.clear();memory.clear();
        assertEquals(9,h.repeatCost(1));
        assertThrows(UnsupportedOperationException.class,()->h.previous().getFirst().clear());
        var reads=new AtomicInteger();
        Thread caller=Thread.currentThread();
        var draft=new TeamDraft<>(IDS,i->{
            assertSame(caller,Thread.currentThread());reads.incrementAndGet();
            return i==0?h:profile(i);
        });
        Thread.ofPlatform().start(draft).join();
        assertEquals(16,reads.get());
        var result=TeamDraft.finish(draft,IDS,i->i==0?h:profile(i));
        assertSame(result,TeamDraft.finish(draft,IDS.reversed(),i->i==0?h:profile(i)));
        assertThrows(UnsupportedOperationException.class,result::clear);
    }

    @Test void lateWithdrawalsReplacementsAndOldResultsCannotOccupyASeat() {
        var draft=new TeamDraft<>(IDS,TeamDraftTest::profile);
        draft.run();
        var first=TeamDraft.finish(draft,IDS,TeamDraftTest::profile);
        var shortList=IDS.subList(0,15);
        var fewer=TeamDraft.finish(draft,shortList,TeamDraftTest::profile);
        assertEquals(Set.copyOf(shortList),fewer.keySet());
        var other=IntStream.rangeClosed(1,16).boxed().toList();
        var replaced=TeamDraft.finish(draft,other,TeamDraftTest::profile);
        assertEquals(Set.copyOf(other),replaced.keySet());
        assertNotSame(first,TeamDraft.finish(draft,IDS,
                i->i==10?new TeamBalancer.History<>(2,0,null):profile(i)));
        assertNotSame(first,TeamDraft.finish(draft,IDS,
                i->i==10?new TeamBalancer.History<>(1,1000,List.of(List.of(13))):profile(i)));
        assertThrows(IllegalArgumentException.class,()->TeamDraft.finish(draft,
                Collections.nCopies(16,0),TeamDraftTest::profile));
    }

    @Test void noWaitWhenTheWorkerHasNotRunAndSmallMatchesStayManual(){
        var draft=new TeamDraft<>(IDS,TeamDraftTest::profile);
        var now=TeamDraft.finish(draft,IDS,TeamDraftTest::profile);
        assertEquals(16,now.size());
        assertEquals(4,IDS.subList(0,4).stream().map(now::get).distinct().count());
        var copy=new LinkedHashMap<>(now);
        draft.run();
        assertEquals(copy,now);
        for(int n=2;n<=4;n++){
            var solo=TeamDraft.finish(draft,IDS.subList(0,n),i->{throw new AssertionError();});
            assertEquals(n,new HashSet<>(solo.values()).size());
        }
    }
}
