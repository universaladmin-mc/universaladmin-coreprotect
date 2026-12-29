package dev.universaladmin.coreprotect.log;

import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Asks the block log on background threads, never twice at once for the same
 * person: a new question replaces the one before it, whose answer nobody
 * waits for any more. A question that takes longer than the time limit is
 * answered with {@link TimedOut}; the database cannot be stopped, so its
 * person has to wait until it is through ({@link Busy}).
 */
public final class LookupGate implements AutoCloseable {

    /** Enough for a few staff members at once, few enough to leave the database alone. */
    private static final int THREADS = 2;

    /** A question; {@code cancelled} says that nobody waits for the answer any more. */
    @FunctionalInterface
    public interface Task<T> {
        T run(BooleanSupplier cancelled) throws BlockLogException;
    }

    public sealed interface Answer<T> {
    }

    public record Found<T>(T value) implements Answer<T> {
    }

    /** The log cannot be asked right now, or gave no answer. */
    public record Refused<T>(LogState state) implements Answer<T> {
    }

    public record TimedOut<T>(Duration limit) implements Answer<T> {
    }

    /** An earlier question of the same person is over its time limit and still running. */
    public record Busy<T>() implements Answer<T> {
    }

    /** Something went wrong; the reason is in the log. */
    public record Failed<T>() implements Answer<T> {
    }

    private final Supplier<Duration> limit;
    private final Logger logger;
    private final ExecutorService workers;
    private final ScheduledExecutorService clock;
    private final Map<UUID, Slot> slots = new HashMap<>();

    public LookupGate(Supplier<Duration> limit, Logger logger) {
        this.limit = limit;
        this.logger = logger;
        this.workers = Executors.newFixedThreadPool(THREADS, daemons("UniversalAdmin CoreProtect lookup"));
        this.clock = Executors.newSingleThreadScheduledExecutor(daemons("UniversalAdmin CoreProtect clock"));
    }

    public static ThreadFactory daemons(String name) {
        return task -> {
            Thread thread = new Thread(task, name);
            thread.setDaemon(true);
            return thread;
        };
    }

    /** Runs {@code task} for {@code person}; {@code answer} gets its result on a background thread, or nothing if it was replaced. */
    public <T> void ask(UUID person, Task<T> task, Consumer<Answer<T>> answer) {
        Duration time = limit.get();
        Job<T> job = new Job<>(task, answer, time);
        boolean busy;
        synchronized (slots) {
            Slot slot = slots.computeIfAbsent(person, ignored -> new Slot());
            busy = slot.running != null && slot.running.late;
            if (!busy) {
                if (slot.running == null) {
                    start(person, slot, job);
                } else {
                    slot.running.cancelled = true;
                    slot.waiting = job;
                }
            }
        }
        if (busy) {
            answer.accept(new Busy<>());
            return;
        }
        try {
            clock.schedule(() -> late(person, job), time.toMillis(), TimeUnit.MILLISECONDS);
        } catch (RejectedExecutionException closed) {
            job.cancelled = true;
        }
    }

    /** Nobody waits for {@code person}'s question any more - they closed the menu, or left. */
    public void cancel(UUID person) {
        synchronized (slots) {
            Slot slot = slots.get(person);
            if (slot != null) {
                slot.waiting = null;
                if (slot.running != null) {
                    slot.running.cancelled = true;
                }
            }
        }
    }

    private void start(UUID person, Slot slot, Job<?> job) {
        slot.running = job;
        try {
            workers.execute(() -> run(person, job));
        } catch (RejectedExecutionException closed) {
            slots.remove(person);
        }
    }

    private <T> void run(UUID person, Job<T> job) {
        Answer<T> answer = null;
        if (!job.cancelled) {
            try {
                answer = new Found<>(job.task.run(() -> job.cancelled));
            } catch (BlockLogException e) {
                answer = new Refused<>(e.state());
            } catch (RuntimeException | LinkageError e) {
                logger.log(Level.SEVERE, "Asking the block log failed", e);
                answer = new Failed<>();
            }
        }
        boolean wanted;
        synchronized (slots) {
            wanted = answer != null && !job.cancelled && !job.late;
            job.done = true;
            Slot slot = slots.get(person);
            Job<?> next = slot.waiting;
            slot.waiting = null;
            if (next == null) {
                slots.remove(person);
            } else {
                start(person, slot, next);
            }
        }
        if (wanted) {
            job.answer.accept(answer);
        }
    }

    private <T> void late(UUID person, Job<T> job) {
        boolean wanted;
        synchronized (slots) {
            if (job.done) {
                return;
            }
            Slot slot = slots.get(person);
            boolean running = slot != null && slot.running == job;
            boolean waiting = slot != null && slot.waiting == job;
            if (waiting) {
                slot.waiting = null;
            }
            // A cancelled one that runs on blocks the database all the same.
            job.late = running;
            wanted = (running || waiting) && !job.cancelled;
        }
        if (wanted) {
            job.answer.accept(new TimedOut<>(job.time));
        }
    }

    @Override
    public void close() {
        clock.shutdownNow();
        // Not interrupted: a database driver may take that badly in the middle of a question.
        workers.shutdown();
    }

    private static final class Slot {
        private Job<?> running;
        private Job<?> waiting;
    }

    private static final class Job<T> {
        private final Task<T> task;
        private final Consumer<Answer<T>> answer;
        private final Duration time;
        private volatile boolean cancelled;
        private boolean late;
        private boolean done;

        private Job(Task<T> task, Consumer<Answer<T>> answer, Duration time) {
            this.task = task;
            this.answer = answer;
            this.time = time;
        }
    }
}
