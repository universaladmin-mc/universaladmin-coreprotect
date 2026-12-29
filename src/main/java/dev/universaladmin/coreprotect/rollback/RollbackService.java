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
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.LongSupplier;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Previews rollbacks and restores and runs them, one at a time on the whole
 * server. Changing the world is CoreProtect's part: it does so in small steps
 * on the main thread while this service waits on a thread of its own.
 */
public final class RollbackService implements AutoCloseable {

    /** How often, and how many times, it looks whether the log has noted what was done. */
    private static final long NOTED_EVERY_MILLIS = 250;
    private static final int NOTED_CHECKS = 60;

    /**
     * One that runs right now.
     *
     * @param since   when it began, in seconds since 1970
     * @param entries how many entries it is about
     */
    public record Running(Operation operation, Selection selection, String by, long since, int entries) {
    }

    /** Finds out which of these chunks are loaded - asked on a background thread. */
    @FunctionalInterface
    public interface LoadedChunks {
        Set<Preview.Chunk> of(String world, Set<Preview.Chunk> chunks);
    }

    private final BlockLog log;
    private final Supplier<Limits> limits;
    private final RollbackHistory history;
    private final LoadedChunks loadedChunks;
    private final LongSupplier clock;
    private final Logger logger;
    private final ExecutorService worker = Executors.newSingleThreadExecutor(LookupGate.daemons("UniversalAdmin CoreProtect rollback"));
    private final AtomicReference<Running> running = new AtomicReference<>();

    /** @param clock now, in seconds since 1970 */
    public RollbackService(BlockLog log, Supplier<Limits> limits, RollbackHistory history, LoadedChunks loadedChunks,
            LongSupplier clock, Logger logger) {
        this.log = log;
        this.limits = limits;
        this.history = history;
        this.loadedChunks = loadedChunks;
        this.clock = clock;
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
        List<Change> others = rows.isEmpty() || selection.everybody() ? List.of() : log.blocksByOthers(selection, max + 1);
        Set<Preview.Chunk> loaded = loadedChunks.of(selection.area().world(), Preview.chunksOf(rows));
        int expected = history.find(wayBack).map(RollbackRecord::entries).orElse(-1);
        return Preview.of(operation, selection, rows, others, max, expected, loaded::contains, now());
    }

    /**
     * Does what {@code preview} showed. Refuses while another one runs; the
     * numbers of the result are those of what was really changed.
     */
    public CompletableFuture<ActionResult<RollbackRecord>> run(Preview preview, int wayBack, String by) {
        Running next = new Running(preview.operation(), preview.selection(), by, now(), preview.entries());
        if (!running.compareAndSet(null, next)) {
            return CompletableFuture.completedFuture(alreadyRunning());
        }
        CompletableFuture<ActionResult<RollbackRecord>> result = new CompletableFuture<>();
        try {
            worker.execute(() -> {
                ActionResult<RollbackRecord> outcome;
                try {
                    outcome = change(preview, wayBack, by);
                } catch (RuntimeException | LinkageError e) {
                    logger.log(Level.SEVERE, "A " + preview.operation().key() + " failed", e);
                    outcome = ActionResult.internalError(e);
                } finally {
                    running.set(null);
                }
                result.complete(outcome);
            });
        } catch (RejectedExecutionException closed) {
            running.set(null);
            result.complete(ActionResult.failure(FailureReason.FEATURE_DISABLED, "The module is switched off"));
        }
        return result;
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

    private ActionResult<RollbackRecord> change(Preview preview, int wayBack, String by) {
        Operation operation = preview.operation();
        Selection selection = preview.selection();
        int max = limits().maxEntries();
        try {
            // Counted again: they may have gone on since the preview.
            List<Change> rows = log.blocksIn(selection, max + 1);
            if (rows.size() > max) {
                return ActionResult.failure(FailureReason.VALIDATION, MessageKey.of("coreprotect.rollback.too-many"), String.valueOf(max));
            }
            int before = done(operation, rows);
            int entries = rows.size() - before;
            if (entries == 0) {
                return ActionResult.failure(FailureReason.VALIDATION, MessageKey.of("coreprotect.rollback.nothing"));
            }
            BlockLog.Applied applied = log.apply(operation, selection);
            return switch (applied) {
                case NOT_STARTED -> ActionResult.failure(FailureReason.CONFLICT, MessageKey.of("coreprotect.rollback.not-started"));
                case ABORTED -> ActionResult.failure(FailureReason.INTERNAL_ERROR, MessageKey.of("coreprotect.rollback.aborted"));
                case DONE -> {
                    waitUntilNoted(operation, selection, before + entries);
                    yield ActionResult.success(history.add(operation, selection, by, now(), entries, wayBack));
                }
            };
        } catch (BlockLogException e) {
            return ActionResult.failure(FailureReason.CONFLICT,
                    MessageKey.of(e.state() == LogState.READY ? "coreprotect.lookup.no-answer" : e.state().messageKey()), log.version());
        }
    }

    /**
     * The world is changed first and the log a moment later. Until then a
     * preview of the way back would claim that there is nothing to take back.
     */
    private void waitUntilNoted(Operation operation, Selection selection, int expected) throws BlockLogException {
        for (int check = 0; check < NOTED_CHECKS; check++) {
            if (done(operation, log.blocksIn(selection, limits().maxEntries() + 1)) >= expected) {
                return;
            }
            try {
                Thread.sleep(NOTED_EVERY_MILLIS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            }
        }
        logger.warning("CoreProtect has not noted the " + operation.key() + " in its log yet - taking it back may find less than expected.");
    }

    /** How many of {@code rows} are as {@code operation} leaves them. */
    private static int done(Operation operation, List<Change> rows) {
        return (int) rows.stream().filter(row -> row.rolledBack() == (operation == Operation.ROLLBACK)).count();
    }

    @Override
    public void close() {
        // What runs goes on: it waits for the main thread, which must not wait for it.
        worker.shutdown();
    }
}
