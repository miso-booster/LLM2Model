package es.uam.llm2model.experiment;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

@Timeout(30)
class ParallelCallsTest {

    /** A run that records in which thread and order each step happens. */
    private static class TestRun implements ParallelCalls.Run {
        final String name;
        final List<String> events;
        final List<Thread> workThreads;
        Runnable duringCall = () -> { };
        boolean hasCall = true;

        TestRun(String name, List<String> events, List<Thread> workThreads) {
            this.name = name;
            this.events = events;
            this.workThreads = workThreads;
        }

        @Override
        public boolean prepare() {
            workThreads.add(Thread.currentThread());
            events.add("prepare " + name);
            return hasCall;
        }

        @Override
        public void call() {
            assertNotEquals(workThreads.get(0), Thread.currentThread());
            duringCall.run();
            events.add("call " + name);
        }

        @Override
        public void complete() {
            workThreads.add(Thread.currentThread());
            events.add("complete " + name);
        }
    }

    private final List<String> events = Collections.synchronizedList(new ArrayList<>());
    private final List<Thread> workThreads = Collections.synchronizedList(new ArrayList<>());

    private TestRun run(String name) {
        return new TestRun(name, events, workThreads);
    }

    @Test
    void theRunsOfALineGoOneAfterAnother() {
        ParallelCalls.execute(List.of(List.of(run("a"), run("b"))));

        assertEquals(List.of("prepare a", "call a", "complete a", "prepare b", "call b", "complete b"), events);
    }

    @Test
    void allTheLinesAreCallingAtTheSameTime() {
        // Each call waits for the others: without running at the same time, it would time out
        CountDownLatch allCalling = new CountDownLatch(3);
        List<List<TestRun>> lines = new ArrayList<>();
        for (String name : List.of("a", "b", "c")) {
            TestRun run = run(name);
            run.duringCall = () -> {
                allCalling.countDown();
                try {
                    assertTrue(allCalling.await(10, TimeUnit.SECONDS));
                } catch (InterruptedException e) {
                    throw new RuntimeException(e);
                }
            };
            lines.add(List.of(run));
        }

        ParallelCalls.execute(lines);

        assertEquals(0, allCalling.getCount());
        assertEquals(9, events.size());
    }

    @Test
    void preparingAndProcessingStayInTheThreadOfTheCaller() {
        ParallelCalls.execute(List.of(List.of(run("a"), run("b")), List.of(run("c")), List.of(run("d"))));

        assertEquals(8, workThreads.size());
        workThreads.forEach(thread -> assertSame(Thread.currentThread(), thread));
    }

    @Test
    void theResponsesAreProcessedInOrderOfArrival() {
        CountDownLatch firstProcessed = new CountDownLatch(1);
        TestRun slow = run("slow");
        slow.duringCall = () -> {
            try {
                assertTrue(firstProcessed.await(10, TimeUnit.SECONDS));
            } catch (InterruptedException e) {
                throw new RuntimeException(e);
            }
        };
        TestRun fast = new TestRun("fast", events, workThreads) {
            @Override
            public void complete() {
                super.complete();
                firstProcessed.countDown();
            }
        };

        ParallelCalls.execute(List.of(List.of(slow), List.of(fast)));

        assertTrue(events.indexOf("complete fast") < events.indexOf("complete slow"));
    }

    @Test
    void aRunWithoutACallLeavesItsLineGoingOn() {
        TestRun failed = run("a");
        failed.hasCall = false;

        ParallelCalls.execute(List.of(List.of(failed, run("b"))));

        assertEquals(List.of("prepare a", "prepare b", "call b", "complete b"), events);
    }

    @Test
    void anExceptionStopsTheNewCallsButNotTheOnesInProgress() {
        CountDownLatch failedToPrepare = new CountDownLatch(1);
        TestRun inProgress = run("inProgress");
        inProgress.duringCall = () -> {
            try {
                assertTrue(failedToPrepare.await(10, TimeUnit.SECONDS));
            } catch (InterruptedException e) {
                throw new RuntimeException(e);
            }
        };
        IllegalStateException error = new IllegalStateException("no metamodel");
        TestRun failing = new TestRun("failing", events, workThreads) {
            @Override
            public boolean prepare() {
                failedToPrepare.countDown();
                throw error;
            }
        };

        RuntimeException thrown = assertThrows(RuntimeException.class,
                () -> ParallelCalls.execute(List.of(List.of(inProgress, run("next")), List.of(failing))));

        assertSame(error, thrown);
        assertTrue(events.contains("complete inProgress"));
        assertFalse(events.contains("prepare next"));
    }

    @Test
    void anInterruptionCutsTheCallsAndKeepsTheResponsesThatArrived() throws InterruptedException {
        CountDownLatch calling = new CountDownLatch(1);
        AtomicInteger cut = new AtomicInteger();
        TestRun answered = run("answered");
        TestRun blocked = run("blocked");
        blocked.duringCall = () -> {
            calling.countDown();
            try {
                new CountDownLatch(1).await();
            } catch (InterruptedException e) {
                cut.incrementAndGet();
            }
        };

        boolean[] flagAfterwards = new boolean[1];
        Thread caller = new Thread(() -> {
            ParallelCalls.execute(List.of(List.of(answered), List.of(blocked, run("nextOfBlocked"))));
            flagAfterwards[0] = Thread.currentThread().isInterrupted();
        });
        caller.start();
        assertTrue(calling.await(10, TimeUnit.SECONDS));
        while (!events.contains("complete answered")) Thread.sleep(5);
        caller.interrupt();
        caller.join();

        assertEquals(1, cut.get());
        assertTrue(events.contains("complete blocked"));
        assertFalse(events.contains("prepare nextOfBlocked"));
        assertTrue(flagAfterwards[0]);
    }

    @Test
    void anInterruptionDoesNotLoseTheResponsesWaitingInTheQueue() throws InterruptedException {
        CountDownLatch processing = new CountDownLatch(1);
        TestRun first = new TestRun("first", events, workThreads) {
            @Override
            public void complete() {
                processing.countDown();
                try {
                    // The interruption arrives here, with the other response on its way to the queue
                    new CountDownLatch(1).await();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
                super.complete();
            }
        };
        TestRun second = run("second");
        second.duringCall = () -> {
            try {
                assertTrue(processing.await(10, TimeUnit.SECONDS));
            } catch (InterruptedException e) {
                throw new RuntimeException(e);
            }
        };

        Thread caller = new Thread(() -> ParallelCalls.execute(List.of(List.of(first, run("next")), List.of(second))));
        caller.start();
        while (!events.contains("call second")) Thread.sleep(5);
        caller.interrupt();
        caller.join();

        assertTrue(events.contains("complete first"));
        assertTrue(events.contains("complete second"));
        assertFalse(events.contains("prepare next"));
    }

    @Test
    void noLinesIsNothingToDo() {
        ParallelCalls.execute(List.of());
        assertTrue(events.isEmpty());
    }
}
