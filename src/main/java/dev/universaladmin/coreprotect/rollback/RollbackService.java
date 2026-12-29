package dev.universaladmin.coreprotect.rollback;

import dev.universaladmin.action.ActionResult;
import dev.universaladmin.action.ActionResult.FailureReason;
import dev.universaladmin.action.ValidationError;
import dev.universaladmin.coreprotect.log.BlockLog;
import dev.universaladmin.coreprotect.log.BlockLogException;
import dev.universaladmin.coreprotect.log.Change;
import dev.universaladmin.coreprotect.log.LogState;
import dev.universaladmin.coreprotect.log.LookupGate;
import dev.universaladmin.localization.MessageKey;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;
import java.util.function.LongSupplier;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Previews rollbacks and restores and runs them, one at a time on the whole
 * server. Changing the world is CoreProtect's part: it does so in small steps
 * on the main thread while this service waits on a thread of its own.
 */
public final class RollbackService implements AutoCloseable {

    /** More happened there since the preview: it has to be looked at again. */
    public static final MessageKey OUTDATED = MessageKey.of("coreprotect.rollback.changed");

    /** The two ways to stop in the middle; the number of the entry in the history comes with them. */
    public static final MessageKey ABORTED = MessageKey.of("coreprotect.rollback.aborted");
    public static final MessageKey STOPPED = MessageKey.of("coreprotect.rollback.stopped");

    /** How often, and for how long, it looks whether the log has noted what was done. */
    private static final long NOTED_EVERY_MILLIS = 250;
    private static final long NOTED_NANOS = TimeUnit.SECONDS.toNanos(15);
    /** How long the server may wait at its end for the report about one that is done. */
    private static final long REPORT_SECONDS = 3;

    /**
     * One that runs right now.
     *
     * @param since   when it began, in seconds since 1970
     * @param entries how many entries it is about
     */
    public record Running(Operation operation, Selection selection, String by, long since, int entries) {
    }

    /** Looks at the world as it is - asked on a background thread. */
    @FunctionalInterface
    public interface Sight {

        /** @param kinds what the log names, to say which of it can have something in it */
        Site look(String world, Set<Place> places, Set<String> kinds);
    }

    private final BlockLog log;
    private final Supplier<Limits> limits;
    private final RollbackHistory history;
    private final Sight sight;
    private final LongSupplier clock;
    private final BooleanSupplier serverStops;
    private final Logger logger;
    private final ExecutorService worker = Executors.newSingleThreadExecutor(LookupGate.daemons("UniversalAdmin CoreProtect rollback"));
    private final AtomicReference<Running> running = new AtomicReference<>();
    /** What whoever started the last one waits for. */
    private volatile CompletableFuture<ActionResult<RollbackRecord>> answer = new CompletableFuture<>();
    private volatile boolean closed;

    /**
     * @param clock       now, in seconds since 1970
     * @param serverStops whether the whole server is on its way down, not only this module
     */
    public RollbackService(BlockLog log, Supplier<Limits> limits, RollbackHistory history, Sight sight,
            LongSupplier clock, BooleanSupplier serverStops, Logger logger) {
        this.log = log;
        this.limits = limits;
        this.history = history;
        this.sight = sight;
        this.clock = clock;
        this.serverStops = serverStops;
        this.logger = logger;
    }

    public RollbackHistory history() {
        return history;
    }

    public Limits limits() {
        return limits.get();
    }

    public Optional<Running> running() {
        return Optional.ofNullable(running.get());
    }

    /** Now, in seconds since 1970. */
    public long now() {
        return clock.getAsLong();
    }

    /**
     * What it would do. Asks the database: never on the main thread.
     *
     * @param wayBack the entry of the history it takes back, 0 for none
     */
    public Preview preview(Operation operation, Selection selection, int wayBack) throws BlockLogException {
        int max = limits().maxEntries();
        List<Change> rows = log.blocksIn(selection, max + 1);
        // The other half of a bed at the edge is outside.
        List<Change> others = rows.isEmpty() || selection.everybody() ? List.of() : log.blocksByOthers(selection.wider(), max + 1);
        Set<String> kinds = Stream.concat(rows.stream(), others.stream()).map(Change::what).collect(Collectors.toSet());
        Site site = sight.look(selection.area().world(), Losses.places(operation, rows), kinds);
        return Preview.of(operation, selection, rows, others, max, history.find(wayBack).orElse(null), site, now());
    }

    /**
     * Does what {@code preview} showed, and nothing beyond it: it looks once
     * more right before, and refuses if there is more by now. Refuses while
     * another one runs, too. The numbers of the result are those of what was
     * really changed.
     */
    public CompletableFuture<ActionResult<RollbackRecord>> run(Preview preview, int wayBack, String by) {
        Running next = new Running(preview.operation(), preview.selection(), by, now(), preview.entries());
        if (!running.compareAndSet(null, next)) {
            return CompletableFuture.completedFuture(alreadyRunning());
        }
        CompletableFuture<ActionResult<RollbackRecord>> result = new CompletableFuture<>();
        answer = result;
        try {
            worker.execute(() -> {
                ActionResult<RollbackRecord> outcome;
                try {
                    outcome = change(preview, wayBack, by);
                } catch (RuntimeException | LinkageError e) {
                    if (closed) {
                        return; // the server has stopped below it; close() has said so, and the history knows
                    }
                    logger.log(Level.SEVERE, "A " + preview.operation().key() + " failed", e);
                    outcome = ActionResult.internalError(e);
                } finally {
                    running.set(null);
                }
                result.complete(outcome);
            });
        } catch (RejectedExecutionException rejected) {
            running.set(null);
            result.complete(switchedOff());
        }
        return result;
    }

    private static ActionResult<RollbackRecord> switchedOff() {
        return ActionResult.failure(FailureReason.FEATURE_DISABLED, "The module is switched off");
    }

    /** Why a new one cannot start right now, if it cannot. */
    public Optional<ValidationError> busy() {
        return running().map(now -> ValidationError.of(FailureReason.CONFLICT,
                MessageKey.of("coreprotect.rollback.running." + now.operation().key()), now.by()));
    }

    private ActionResult<RollbackRecord> alreadyRunning() {
        // Gone by now, if this finds nothing - whoever clicked can click again.
        Running now = running.get();
        return now == null
                ? ActionResult.failure(FailureReason.CONFLICT, MessageKey.of("coreprotect.rollback.not-started"))
                : ActionResult.failure(FailureReason.CONFLICT, MessageKey.of("coreprotect.rollback.running." + now.operation().key()), now.by());
    }

    private ActionResult<RollbackRecord> change(Preview shown, int wayBack, String by) {
        Operation operation = shown.operation();
        Selection selection = shown.selection();
        Preview preview;
        RollbackRecord record;
        BlockLog.Applied applied;
        try {
            preview = preview(operation, selection, wayBack);
            Optional<ValidationError> refused = limits().check(preview, wayBack != 0, now());
            if (refused.isPresent()) {
                ValidationError error = refused.get();
                return ActionResult.failure(error.reason(), error.messageKey(), error.messageArgs().toArray());
            }
            if (preview.goesFurtherThan(shown)) {
                return ActionResult.failure(FailureReason.CONFLICT, OUTDATED);
            }
            if (closed) {
                return switchedOff();
            }
            record = history.begin(operation, selection, by, now(), preview.entries(), wayBack);
            applied = apply(record);
        } catch (BlockLogException e) {
            return ActionResult.failure(FailureReason.CONFLICT,
                    MessageKey.of(e.state() == LogState.READY ? "coreprotect.lookup.no-answer" : e.state().messageKey()), log.version());
        }
        return switch (applied.outcome()) {
            case NOT_STARTED -> {
                history.drop(record);
                yield ActionResult.failure(FailureReason.CONFLICT, MessageKey.of("coreprotect.rollback.not-started"));
            }
            case ABORTED -> ActionResult.failure(FailureReason.INTERNAL_ERROR, ABORTED,
                    String.valueOf(history.stopped(record).id()));
            case DONE -> {
                // The world is changed: from here on it is done, whatever the log has to say.
                RollbackRecord done = history.finish(record, applied.entries());
                waitUntilNoted(operation, selection, preview.entries());
                yield ActionResult.success(done);
            }
        };
    }

    private BlockLog.Applied apply(RollbackRecord record) throws BlockLogException {
        try {
            return log.apply(record.operation(), record.selection());
        } catch (BlockLogException refused) {
            history.drop(record);
            throw refused;
        } catch (RuntimeException | LinkageError e) {
            if (closed) {
                throw e;
            }
            // Nobody knows how far it got.
            logger.log(Level.SEVERE, "A " + record.operation().key() + " failed", e);
            return BlockLog.Applied.ABORTED;
        }
    }

    /**
     * The world is changed first and the log a moment later. Until then a
     * preview of the way back would claim that there is nothing to take back.
     */
    private void waitUntilNoted(Operation operation, Selection selection, int expected) {
        long until = System.nanoTime() + NOTED_NANOS;
        while (!closed) {
            try {
                if (done(operation, log.blocksIn(selection, limits().maxEntries() + 1)) >= expected) {
                    return;
                }
            } catch (BlockLogException busy) {
                // Writing it down right now, probably.
            } catch (RuntimeException | LinkageError e) {
                logger.log(Level.WARNING, "Could not see whether CoreProtect has noted the " + operation.key(), e);
                return;
            }
            try {
                Thread.sleep(NOTED_EVERY_MILLIS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            }
            if (System.nanoTime() > until) {
                logger.warning("CoreProtect has not noted the " + operation.key() + " in its log yet - taking it back may find less than expected.");
                return;
            }
        }
    }

    /** How many of {@code rows} are as {@code operation} leaves them. */
    private static int done(Operation operation, List<Change> rows) {
        return (int) rows.stream().filter(row -> row.rolledBack() == (operation == Operation.ROLLBACK)).count();
    }

    @Override
    public void close() {
        closed = true;
        worker.shutdown();
        // What changes the world right now goes on: it waits for the main thread, which must not wait for it.
        if (history.begun().isEmpty()) {
            try {
                // Either done, then this is about the audit log, or not begun, then it does not any more.
                worker.awaitTermination(REPORT_SECONDS, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
        for (RollbackRecord record : history.begun()) {
            logger.warning("The " + record.operation().key() + " #" + record.id() + " by " + record.by() + " (" + record.entries()
                    + " entries) is still running. If the server stops now, only some of the blocks are changed; it can be taken "
                    + "back afterwards with /admin blocks undo " + record.id() + ".");
            if (serverStops.getAsBoolean()) {
                // Now or never: the audit log is still there, but not for much longer.
                answer.complete(ActionResult.failure(FailureReason.INTERNAL_ERROR, STOPPED, String.valueOf(record.id())));
            }
        }
    }
}
