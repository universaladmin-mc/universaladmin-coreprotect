package dev.universaladmin.coreprotect.rollback;

import static dev.universaladmin.coreprotect.MemoryLog.change;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.universaladmin.action.ActionResult;
import dev.universaladmin.coreprotect.MemoryLog;
import dev.universaladmin.coreprotect.log.Area;
import dev.universaladmin.coreprotect.log.BlockLog;
import dev.universaladmin.coreprotect.log.Change;
import dev.universaladmin.coreprotect.log.ChangeKind;
import dev.universaladmin.coreprotect.log.LogState;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.logging.Logger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class RollbackServiceTest {

    private static final Selection SELECTION = new Selection(List.of("Griefer"), 1000, new Area("world", 0, 64, 0, 20));

    @TempDir
    Path folder;

    private final MemoryLog log = new MemoryLog().with(
            change(1503, "Griefer", ChangeKind.PLACED, "tnt", 0, 70, 0),
            change(1502, "Griefer", ChangeKind.BROKEN, "stone", 1, 64, 0),
            change(1501, "Griefer", ChangeKind.OPENED, "chest", 2, 64, 0),
            change(1500, "Other", ChangeKind.BROKEN, "stone", 3, 64, 0),
            change(999, "Griefer", ChangeKind.BROKEN, "stone", 4, 64, 0),
            change(1505, "Griefer", ChangeKind.BROKEN, "stone", 21, 64, 0));
    private RollbackService service;

    private RollbackService service() {
        if (service == null) {
            service = new RollbackService(log, () -> new Limits(Duration.ofDays(7), 50, 5),
                    new RollbackHistory(new YamlRollbackStore(folder.resolve("data/rollbacks.yml"), Logger.getAnonymousLogger())),
                    (world, chunks) -> chunks, () -> 2000L, Logger.getAnonymousLogger());
        }
        return service;
    }

    @AfterEach
    void close() {
        service().close();
    }

    private ActionResult<RollbackRecord> run(Operation operation, int wayBack) throws Exception {
        return service().run(service().preview(operation, SELECTION, wayBack), wayBack, "Nick").get(10, TimeUnit.SECONDS);
    }

    private static RollbackRecord success(ActionResult<RollbackRecord> result) {
        return (RollbackRecord) assertInstanceOf(ActionResult.Success.class, result).value();
    }

    private static String failure(ActionResult<RollbackRecord> result) {
        return assertInstanceOf(ActionResult.Failure.class, result).messageKey().value();
    }

    @Test
    void theWayBackLeavesEverythingAsItWas() throws Exception {
        List<Change> before = log.entries();
        RollbackRecord first = success(run(Operation.ROLLBACK, 0));
        assertEquals(2, first.entries());
        assertEquals(2, log.entries().stream().filter(Change::rolledBack).count(), "neither the other player nor the far nor the old one");

        Preview way = service().preview(Operation.RESTORE, first.selection(), first.id());
        assertEquals(2, way.entries());
        assertEquals(0, way.doneByOthers());
        success(run(Operation.RESTORE, first.id()));

        assertEquals(before, log.entries());
        assertTrue(service().history().find(first.id()).orElseThrow().undone());
        assertEquals(2, service().history().latest().orElseThrow().id(), "the restore can be taken back in turn");
    }

    @Test
    void onlyOneAtATime() throws Exception {
        CountDownLatch started = new CountDownLatch(1);
        CountDownLatch go = new CountDownLatch(1);
        log.whileApplying = () -> {
            started.countDown();
            try {
                assertTrue(go.await(10, TimeUnit.SECONDS));
            } catch (InterruptedException e) {
                throw new IllegalStateException(e);
            }
        };
        Preview preview = service().preview(Operation.ROLLBACK, SELECTION, 0);
        CompletableFuture<ActionResult<RollbackRecord>> first = service().run(preview, 0, "Nick");
        assertTrue(started.await(5, TimeUnit.SECONDS));

        assertEquals("Nick", service().running().orElseThrow().by());
        assertEquals("coreprotect.rollback.running.rollback", service().busy().orElseThrow().messageKey().value());
        assertEquals("coreprotect.rollback.running.rollback", failure(service().run(preview, 0, "Other").get(5, TimeUnit.SECONDS)));

        go.countDown();
        success(first.get(10, TimeUnit.SECONDS));
        assertTrue(service().busy().isEmpty());
        assertEquals(1, service().history().all().size());
    }

    @Test
    void whatWasDoneMeanwhileIsNotDoneAgain() throws Exception {
        Preview preview = service().preview(Operation.ROLLBACK, SELECTION, 0);
        run(Operation.ROLLBACK, 0);
        assertEquals("coreprotect.rollback.nothing", failure(service().run(preview, 0, "Nick").get(5, TimeUnit.SECONDS)));
    }

    @Test
    void moreThanAllowedSinceThePreviewIsRefused() throws Exception {
        Preview preview = service().preview(Operation.ROLLBACK, SELECTION, 0);
        for (int i = 0; i < 6; i++) {
            log.with(change(1600 + i, "Griefer", ChangeKind.BROKEN, "stone", 5, 64, i));
        }
        assertEquals("coreprotect.rollback.too-many", failure(service().run(preview, 0, "Nick").get(5, TimeUnit.SECONDS)));
        assertFalse(log.entries().stream().anyMatch(Change::rolledBack));
    }

    @Test
    void whateverGoesWrongHasASentenceAndLeavesTheNextOneFree() throws Exception {
        Preview preview = service().preview(Operation.ROLLBACK, SELECTION, 0);
        log.applied = BlockLog.Applied.NOT_STARTED;
        assertEquals("coreprotect.rollback.not-started", failure(service().run(preview, 0, "Nick").get(5, TimeUnit.SECONDS)));
        log.applied = BlockLog.Applied.ABORTED;
        assertEquals("coreprotect.rollback.aborted", failure(service().run(preview, 0, "Nick").get(5, TimeUnit.SECONDS)));
        log.state = LogState.PURGING;
        assertEquals("coreprotect.state.purging", failure(service().run(preview, 0, "Nick").get(5, TimeUnit.SECONDS)));
        log.state = LogState.READY;
        log.applied = BlockLog.Applied.DONE;
        assertTrue(service().running().isEmpty());
        success(service().run(preview, 0, "Nick").get(5, TimeUnit.SECONDS));
    }

    @Test
    void theHistorySurvivesARestart() throws Exception {
        run(Operation.ROLLBACK, 0);
        run(Operation.RESTORE, 1);
        RollbackHistory again = new RollbackHistory(new YamlRollbackStore(folder.resolve("data/rollbacks.yml"), Logger.getAnonymousLogger()));

        assertEquals(service().history().all(), again.all());
        assertFalse(Files.readString(folder.resolve("data/rollbacks.yml")).contains("*"), "no YAML references");
        assertEquals(2, again.all().getFirst().id());
        assertEquals(2, again.find(1).orElseThrow().undoneBy());
    }

    @Test
    void aBrokenFileOnlyCostsWhatIsBroken() throws Exception {
        run(Operation.ROLLBACK, 0);
        Path file = folder.resolve("data/rollbacks.yml");
        Files.writeString(file, Files.readString(file) + "- id: 7\n  operation: nonsense\n");
        Logger quiet = Logger.getAnonymousLogger();
        quiet.setLevel(java.util.logging.Level.OFF);
        assertEquals(1, new YamlRollbackStore(file, quiet).load().size());

        Files.writeString(file, "rollbacks: [");
        assertEquals(List.of(), new YamlRollbackStore(file, quiet).load());
    }

    @Test
    void onlyTheLatestAreKept() {
        List<List<RollbackRecord>> saved = new ArrayList<>();
        RollbackHistory history = new RollbackHistory(new RollbackHistory.Store() {
            @Override
            public List<RollbackRecord> load() {
                return List.of();
            }

            @Override
            public void save(List<RollbackRecord> records) {
                saved.add(records);
            }
        });
        for (int i = 0; i < 40; i++) {
            history.add(Operation.ROLLBACK, SELECTION, "Nick", 2000, 1, 0);
        }
        assertEquals(RollbackHistory.KEPT, history.all().size());
        assertEquals(40, history.all().getFirst().id());
        assertEquals(history.all(), saved.getLast());
    }
}
