package dev.universaladmin.coreprotect.rollback;

import static dev.universaladmin.coreprotect.MemoryLog.change;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.universaladmin.action.ActionResult;
import dev.universaladmin.core.PlayerRef;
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
import java.util.Map;
import java.util.UUID;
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
    private volatile boolean stops;

    private RollbackService service() {
        if (service == null) {
            service = new RollbackService(log, () -> new Limits(Duration.ofDays(7), 50, 5),
                    new RollbackHistory(new YamlRollbackStore(folder.resolve("data/rollbacks.yml"), Logger.getAnonymousLogger())),
                    log::look, () -> 2000L, () -> stops, Logger.getAnonymousLogger());
        }
        return service;
    }

    @AfterEach
    void close() {
        service().close();
        // The service does not wait for one that has begun, and that one still writes into the folder at its end.
        assertTimeoutPreemptively(Duration.ofSeconds(20), () -> {
            while (service().running().isPresent()) {
                Thread.onSpinWait();
            }
        });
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
        log.applied = null;
        assertTrue(service().running().isEmpty());
        success(service().run(preview, 0, "Nick").get(5, TimeUnit.SECONDS));
    }

    @Test
    void whatWasRolledBackAlreadyIsSetAgain() throws Exception {
        run(Operation.ROLLBACK, 0);
        // The owner builds something else where the stone and the TNT were, then the griefer is back.
        log.with(change(1600, "Owner", ChangeKind.PLACED, "bricks", 1, 64, 0), change(1601, "Owner", ChangeKind.PLACED, "chest", 0, 70, 0),
                change(1700, "Griefer", ChangeKind.BROKEN, "glass", 5, 64, 0));

        Preview second = service().preview(Operation.ROLLBACK, SELECTION, 0);
        assertEquals(3, second.entries(), "CoreProtect does every entry of the selection, whatever it is marked as");
        assertEquals(3, second.blocks());
        assertEquals(2, second.alreadyDone());
        assertEquals(2, second.changedByOthers());
    }

    @Test
    void theWayBackSetsWhatWasNeverRolledBack() throws Exception {
        RollbackRecord first = success(run(Operation.ROLLBACK, 0));
        log.with(change(2100, "Griefer", ChangeKind.PLACED, "tnt", 6, 64, 0), change(2200, "Owner", ChangeKind.BROKEN, "tnt", 6, 64, 0));

        Preview way = service().preview(Operation.RESTORE, first.selection(), first.id());
        assertEquals(3, way.entries());
        assertEquals(1, way.alreadyDone());
        assertEquals(2, way.appearing().get("tnt"));
        assertEquals(1, way.changedByOthers(), "the owner cleaned that up");
    }

    @Test
    void aLogThatIsBusyAfterwardsMakesItNoFailure() throws Exception {
        Preview preview = service().preview(Operation.ROLLBACK, SELECTION, 0);
        log.whileApplying = () -> log.silent = 1;
        assertEquals(2, success(service().run(preview, 0, "Nick").get(10, TimeUnit.SECONDS)).entries());
        assertEquals(1, service().history().all().size());
    }

    @Test
    void moreThanThePreviewShowedIsNotDone() throws Exception {
        Preview preview = service().preview(Operation.ROLLBACK, SELECTION, 0);
        log.with(change(1600, "Griefer", ChangeKind.BROKEN, "stone", 5, 64, 0));
        assertEquals("coreprotect.rollback.changed", failure(service().run(preview, 0, "Nick").get(5, TimeUnit.SECONDS)));

        Preview again = service().preview(Operation.ROLLBACK, SELECTION, 0);
        log.with(change(1700, "Owner", ChangeKind.PLACED, "bricks", 1, 64, 0));
        assertEquals("coreprotect.rollback.changed", failure(service().run(again, 0, "Nick").get(5, TimeUnit.SECONDS)));
        assertFalse(log.entries().stream().anyMatch(Change::rolledBack));
        success(run(Operation.ROLLBACK, 0));
    }

    /** The log has the foot of a bed; its head can be one block outside of the area. */
    @Test
    void theOtherHalfAtTheEdgeIsLookedAtToo() throws Exception {
        int edge = SELECTION.area().radius();
        log.with(new Change(1500, "Griefer", ChangeKind.BROKEN, "red_bed", 1, MemoryLog.WORLD, edge, 64, 0, false,
                        "minecraft:red_bed[facing=east,occupied=false,part=foot]"),
                change(1600, "Owner", ChangeKind.PLACED, "chest", edge + 1, 64, 0));
        assertEquals(1, service().preview(Operation.ROLLBACK, SELECTION, 0).changedByOthers());
    }

    @Test
    void whatIsPutIntoAContainerSinceThePreviewIsNotLostUnasked() throws Exception {
        log.with(change(1600, "Griefer", ChangeKind.PLACED, "chest", 5, 64, 0));
        Preview preview = service().preview(Operation.ROLLBACK, SELECTION, 0);
        assertFalse(preview.losesSomething());
        log.filled = Map.of(new Place(5, 64, 0, Place.Layer.BLOCK), "chest");
        assertEquals("coreprotect.rollback.changed", failure(service().run(preview, 0, "Nick").get(5, TimeUnit.SECONDS)));
        assertEquals(1, service().preview(Operation.ROLLBACK, SELECTION, 0).contentsLost());
        assertFalse(log.entries().stream().anyMatch(Change::rolledBack));
    }

    @Test
    void oneThatStoppedInTheMiddleCanBeTakenBack() throws Exception {
        log.applied = BlockLog.Applied.ABORTED;
        ActionResult<RollbackRecord> stopped = run(Operation.ROLLBACK, 0);
        assertEquals("coreprotect.rollback.aborted", failure(stopped));

        RollbackRecord half = service().history().latest().orElseThrow();
        assertEquals(List.of(String.valueOf(half.id())), ((ActionResult.Failure<RollbackRecord>) stopped).messageArgs());
        // Nothing is marked in the log, but some blocks may be changed: every one has to be set.
        log.applied = null;
        success(run(Operation.RESTORE, half.id()));
        assertTrue(service().history().find(half.id()).orElseThrow().undone());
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

    /** What the server knows if it stops while the world is being changed. */
    @Test
    void oneTheServerStoppedInIsKnownAfterwards() throws Exception {
        Path file = folder.resolve("data/rollbacks.yml");
        List<RollbackRecord> onDisk = new ArrayList<>();
        List<String> said = new ArrayList<>();
        Logger logger = Logger.getAnonymousLogger();
        logger.setUseParentHandlers(false);
        logger.addHandler(new java.util.logging.Handler() {
            @Override
            public void publish(java.util.logging.LogRecord line) {
                said.add(line.getMessage());
            }

            @Override
            public void flush() {
            }

            @Override
            public void close() {
            }
        });
        RollbackService stopping = new RollbackService(log, () -> new Limits(Duration.ofDays(7), 50, 5),
                new RollbackHistory(new YamlRollbackStore(file, logger)), log::look, () -> 2000L, () -> stops, logger);
        log.whileApplying = () -> {
            stopping.close();
            onDisk.addAll(new YamlRollbackStore(file, logger).load());
            assertTrue(stopping.history().all().isEmpty(), "nobody can take back what still runs");
        };
        stopping.run(stopping.preview(Operation.ROLLBACK, SELECTION, 0), 0, "Nick").get(10, TimeUnit.SECONDS);

        assertEquals(1, onDisk.size());
        assertTrue(onDisk.getFirst().partial());
        assertEquals(1, said.size());
        assertTrue(said.getFirst().contains("rollback #1 by Nick") && said.getFirst().contains("/admin blocks undo 1"), said.getFirst());
        assertFalse(new YamlRollbackStore(file, logger).load().getFirst().partial(), "it got to its end after all");
    }

    /** Once the plugin is gone, everything fails - which says nothing new, and must not look like an error of its own. */
    @Test
    void whatFailsBecauseTheServerStoppedIsStillKnown() throws Exception {
        CountDownLatch failed = new CountDownLatch(1);
        log.whileApplying = () -> {
            service().close();
            failed.countDown();
            throw new IllegalStateException("zip file closed");
        };
        CompletableFuture<ActionResult<RollbackRecord>> result = service().run(service().preview(Operation.ROLLBACK, SELECTION, 0), 0, "Nick");
        assertTrue(failed.await(5, TimeUnit.SECONDS));
        while (service().running().isPresent()) {
            Thread.onSpinWait();
        }
        assertFalse(result.isDone());
        assertTrue(new YamlRollbackStore(folder.resolve("data/rollbacks.yml"), Logger.getAnonymousLogger()).load().getFirst().partial());
    }

    /** So that the audit log gets it: whatever comes after this never reaches it. */
    @Test
    void oneTheServerStopsInIsReportedAsStopped() throws Exception {
        CountDownLatch closed = new CountDownLatch(1);
        CountDownLatch go = new CountDownLatch(1);
        Preview preview = service().preview(Operation.ROLLBACK, SELECTION, 0);
        stops = true;
        log.whileApplying = () -> {
            service().close();
            closed.countDown();
            try {
                assertTrue(go.await(10, TimeUnit.SECONDS));
            } catch (InterruptedException e) {
                throw new IllegalStateException(e);
            }
        };
        CompletableFuture<ActionResult<RollbackRecord>> result = service().run(preview, 0, "Nick");
        assertTrue(closed.await(5, TimeUnit.SECONDS));
        ActionResult<RollbackRecord> stopped = result.getNow(null);
        go.countDown();
        assertEquals("coreprotect.rollback.stopped", failure(stopped));
        assertEquals(List.of("1"), ((ActionResult.Failure<RollbackRecord>) stopped).messageArgs());
    }

    /** What is done must not get lost, with everything that is said about it, because the log has not noted it yet. */
    @Test
    void whatIsDoneIsReportedBeforeEverythingIsGone() throws Exception {
        CountDownLatch done = new CountDownLatch(1);
        Preview preview = service().preview(Operation.ROLLBACK, SELECTION, 0);
        log.whileApplying = () -> {
            log.silent = Integer.MAX_VALUE;
            done.countDown();
        };
        CompletableFuture<ActionResult<RollbackRecord>> result = service().run(preview, 0, "Nick");
        assertTrue(done.await(5, TimeUnit.SECONDS));
        while (service().history().all().isEmpty()) {
            Thread.onSpinWait();
        }
        service().close();
        assertTrue(result.isDone());
        assertFalse(success(result.join()).partial());
    }

    @Test
    void nothingBeginsOnceTheServerStops() throws Exception {
        Preview preview = service().preview(Operation.ROLLBACK, SELECTION, 0);
        CountDownLatch looking = new CountDownLatch(1);
        CountDownLatch go = new CountDownLatch(1);
        RollbackService stopping = new RollbackService(log, () -> new Limits(Duration.ofDays(7), 50, 5), service().history(),
                (world, places, kinds) -> {
            looking.countDown();
            try {
                assertTrue(go.await(10, TimeUnit.SECONDS));
            } catch (InterruptedException e) {
                throw new IllegalStateException(e);
            }
            return log.look(world, places, kinds);
        }, () -> 2000L, () -> stops, Logger.getAnonymousLogger());
        CompletableFuture<ActionResult<RollbackRecord>> result = stopping.run(preview, 0, "Nick");
        assertTrue(looking.await(5, TimeUnit.SECONDS));
        Thread closing = new Thread(stopping::close);
        closing.start();
        closing.join(500);
        go.countDown();
        assertInstanceOf(ActionResult.Failure.class, result.get(5, TimeUnit.SECONDS));
        closing.join();
        assertFalse(log.entries().stream().anyMatch(Change::rolledBack));
    }

    @Test
    void anErrorOnTheWayLeavesSomethingToTakeBack() throws Exception {
        log.whileApplying = () -> {
            throw new IllegalStateException("expected in this test");
        };
        assertEquals("coreprotect.rollback.aborted", failure(run(Operation.ROLLBACK, 0)));
        assertTrue(service().history().latest().orElseThrow().partial());
    }

    @Test
    void whatDidNotBeginIsNotKept() throws Exception {
        log.applied = BlockLog.Applied.NOT_STARTED;
        assertEquals("coreprotect.rollback.not-started", failure(run(Operation.ROLLBACK, 0)));
        assertTrue(service().history().all().isEmpty());
        assertTrue(new YamlRollbackStore(folder.resolve("data/rollbacks.yml"), Logger.getAnonymousLogger()).load().isEmpty());
    }

    @Test
    void aWayBackThatStoppedInTheMiddleCanBeTriedAgain() throws Exception {
        RollbackRecord first = success(run(Operation.ROLLBACK, 0));
        log.applied = BlockLog.Applied.ABORTED;
        assertEquals("coreprotect.rollback.aborted", failure(run(Operation.RESTORE, first.id())));
        assertFalse(service().history().find(first.id()).orElseThrow().undone());
        log.applied = null;
        success(run(Operation.RESTORE, first.id()));
        assertTrue(service().history().find(first.id()).orElseThrow().undone());
    }

    /** The log may say that all is as wanted then, although the blocks still stand. */
    @Test
    void theOneThatStoppedComesBeforeTheOneItWasToTakeBack() throws Exception {
        RollbackRecord first = success(run(Operation.ROLLBACK, 0));
        assertTrue(service().history().stoppedOver(first.id()).isEmpty());
        log.applied = BlockLog.Applied.ABORTED;
        run(Operation.RESTORE, first.id());
        RollbackRecord stopped = service().history().stoppedOver(first.id()).orElseThrow();
        assertEquals(2, stopped.id());
        assertTrue(service().history().stoppedOver(stopped.id()).isEmpty());
        log.applied = null;
        success(run(Operation.ROLLBACK, stopped.id()));
        assertTrue(service().history().stoppedOver(first.id()).isEmpty(), "taken back");
    }

    @Test
    void whoItWasAboutIsKeptToo() throws Exception {
        PlayerRef griefer = new PlayerRef(UUID.randomUUID(), "Griefer");
        Selection selection = new Selection(SELECTION.names(), SELECTION.since(), SELECTION.area(), griefer);
        success(service().run(service().preview(Operation.ROLLBACK, selection, 0), 0, "Nick").get(10, TimeUnit.SECONDS));
        RollbackRecord loaded = new YamlRollbackStore(folder.resolve("data/rollbacks.yml"), Logger.getAnonymousLogger()).load().getFirst();
        assertEquals(selection, loaded.selection());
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
            history.finish(history.begin(Operation.ROLLBACK, SELECTION, "Nick", 2000, 1, 0), 1);
        }
        assertEquals(RollbackHistory.KEPT, history.all().size());
        assertEquals(40, history.all().getFirst().id());
        assertEquals(history.all(), saved.getLast());
    }
}
