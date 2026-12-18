package es.uam.llm2model.experiment;

import java.util.Iterator;
import java.util.List;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Executes lines of runs, making only their LLM calls in parallel. The calls of a line run one after
 * another and the lines run at the same time. The calling thread prepares the runs and processes the
 * finished calls in order of arrival.
 */
public final class ParallelCalls {

    /** A run. Only {@link #call()} runs in another thread. */
    public interface Run {

        /** @return whether there is a call to make; if not, the run is over */
        boolean prepare();

        void call();

        /** Processes the outcome of the call. */
        void complete();
    }

    private record Answer(Iterator<? extends Run> line, Run run, Throwable failure) { }

    private final BlockingQueue<Answer> answers = new LinkedBlockingQueue<>();
    private final ExecutorService threads;
    private int calling;
    private boolean stopping;
    private boolean interrupted;
    private RuntimeException problem;

    private ParallelCalls(int lines) {
        AtomicInteger number = new AtomicInteger();
        this.threads = Executors.newFixedThreadPool(lines, task -> {
            Thread thread = new Thread(task, "llm-call-" + number.incrementAndGet());
            thread.setDaemon(true);
            return thread;
        });
    }

    /**
     * @param lines the runs of each line, in execution order
     * @throws RuntimeException the first exception of a run
     */
    public static void execute(List<? extends List<? extends Run>> lines) {
        if (lines.isEmpty()) return;
        new ParallelCalls(lines.size()).run(lines);
    }

    private void run(List<? extends List<? extends Run>> lines) {
        try {
            for (List<? extends Run> line : lines) {
                startNext(line.iterator());
            }
            while (calling > 0) {
                Answer answer;
                try {
                    answer = answers.take();
                } catch (InterruptedException e) {
                    interrupt();
                    continue;
                }
                calling--;
                process(answer);
                startNext(answer.line());
            }
        } finally {
            threads.shutdownNow();
        }
        if (interrupted) Thread.currentThread().interrupt();
        if (problem != null) throw problem;
    }

    /** Starts the next call of a line, skipping the runs that have none. */
    private void startNext(Iterator<? extends Run> line) {
        if (Thread.interrupted()) interrupt();
        while (!stopping && line.hasNext()) {
            Run run = line.next();
            try {
                if (run.prepare()) {
                    calling++;
                    threads.execute(() -> call(line, run));
                    return;
                }
            } catch (RuntimeException e) {
                stop(e);
            }
        }
    }

    /** In a thread of the pool. */
    private void call(Iterator<? extends Run> line, Run run) {
        Throwable failure = null;
        try {
            run.call();
        } catch (Throwable e) {
            failure = e;
        }
        answers.add(new Answer(line, run, failure));
    }

    private void process(Answer answer) {
        if (answer.failure() != null) {
            stop(new IllegalStateException("LLM call failed: " + answer.failure(), answer.failure()));
            return;
        }
        try {
            answer.run().complete();
        } catch (RuntimeException e) {
            stop(e);
        }
    }

    private void stop(RuntimeException e) {
        stopping = true;
        if (problem == null) problem = e;
    }

    private void interrupt() {
        stopping = true;
        interrupted = true;
        // A call waiting for a free thread will not answer
        calling -= threads.shutdownNow().size();
    }
}
