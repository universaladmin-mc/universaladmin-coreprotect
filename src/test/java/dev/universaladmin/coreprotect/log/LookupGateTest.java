package dev.universaladmin.coreprotect.log;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class LookupGateTest {

    private final UUID nick = UUID.randomUUID();
    private final BlockingQueue<LookupGate.Answer<String>> answers = new ArrayBlockingQueue<>(20);
    private volatile Duration limit = Duration.ofSeconds(30);
    private final LookupGate gate = new LookupGate(() -> limit, quiet());

    private static Logger quiet() {
        Logger logger = Logger.getAnonymousLogger();
        logger.setLevel(Level.OFF);
        return logger;
    }

    @AfterEach
    void close() {
        gate.close();
    }

    @Test
    void anAnswerComesBack() throws Exception {
        gate.ask(nick, cancelled -> "found", answers::add);
        assertEquals(new LookupGate.Found<>("found"), answers.poll(5, TimeUnit.SECONDS));
    }

    @Test
    void neverTwoAtOnceForOnePersonAndTheLastOneCounts() throws Exception {
        CountDownLatch started = new CountDownLatch(1);
        CountDownLatch go = new CountDownLatch(1);
        AtomicInteger running = new AtomicInteger();
        AtomicInteger most = new AtomicInteger();
        gate.ask(nick, cancelled -> {
            most.accumulateAndGet(running.incrementAndGet(), Math::max);
            started.countDown();
            await(go);
            running.decrementAndGet();
            return "first";
        }, answers::add);
        assertTrue(started.await(5, TimeUnit.SECONDS));
        for (String question : new String[] {"second", "third", "fourth"}) {
            gate.ask(nick, cancelled -> {
                most.accumulateAndGet(running.incrementAndGet(), Math::max);
                running.decrementAndGet();
                return question;
            }, answers::add);
        }
        go.countDown();

        assertEquals(new LookupGate.Found<>("fourth"), answers.poll(5, TimeUnit.SECONDS));
        assertNull(answers.poll(200, TimeUnit.MILLISECONDS), "nobody waits for the others");
        assertEquals(1, most.get());
    }

    @Test
    void twoPeopleDoNotWaitForEachOther() throws Exception {
        CountDownLatch go = new CountDownLatch(1);
        gate.ask(nick, cancelled -> {
            await(go);
            return "slow";
        }, answers::add);
        gate.ask(UUID.randomUUID(), cancelled -> "quick", answers::add);

        assertEquals(new LookupGate.Found<>("quick"), answers.poll(5, TimeUnit.SECONDS));
        go.countDown();
        assertEquals(new LookupGate.Found<>("slow"), answers.poll(5, TimeUnit.SECONDS));
    }

    @Test
    void tooLongEndsWithASentenceAndTheNextOneHasToWait() throws Exception {
        CountDownLatch go = new CountDownLatch(1);
        limit = Duration.ofMillis(50);
        gate.ask(nick, cancelled -> {
            await(go);
            return "late";
        }, answers::add);
        assertInstanceOf(LookupGate.TimedOut.class, answers.poll(5, TimeUnit.SECONDS));

        limit = Duration.ofSeconds(30);
        gate.ask(nick, cancelled -> "too early", answers::add);
        assertInstanceOf(LookupGate.Busy.class, answers.poll(5, TimeUnit.SECONDS));

        go.countDown();
        // Once the first is through, the next question is answered; the late answer itself reaches nobody.
        LookupGate.Answer<String> answer;
        do {
            gate.ask(nick, cancelled -> "now", answers::add);
            answer = answers.poll(5, TimeUnit.SECONDS);
        } while (answer instanceof LookupGate.Busy<String>);
        assertEquals(new LookupGate.Found<>("now"), answer);
        assertNull(answers.poll(100, TimeUnit.MILLISECONDS));
    }

    @Test
    void aClosedMenuCancels() throws Exception {
        CountDownLatch started = new CountDownLatch(1);
        CountDownLatch go = new CountDownLatch(1);
        CountDownLatch ended = new CountDownLatch(1);
        AtomicBoolean told = new AtomicBoolean();
        gate.ask(nick, cancelled -> {
            started.countDown();
            await(go);
            told.set(cancelled.getAsBoolean());
            ended.countDown();
            return "unwanted";
        }, answers::add);
        assertTrue(started.await(5, TimeUnit.SECONDS));
        gate.cancel(nick);
        go.countDown();

        assertTrue(ended.await(5, TimeUnit.SECONDS));
        assertTrue(told.get());
        assertNull(answers.poll(100, TimeUnit.MILLISECONDS));
    }

    @Test
    void theStateAndFailuresAreTold() throws Exception {
        gate.ask(nick, cancelled -> {
            throw new BlockLogException(LogState.PURGING);
        }, answers::add);
        assertEquals(new LookupGate.Refused<>(LogState.PURGING), answers.poll(5, TimeUnit.SECONDS));
        gate.ask(nick, cancelled -> {
            throw new IllegalStateException("broken");
        }, answers::add);
        assertInstanceOf(LookupGate.Failed.class, answers.poll(5, TimeUnit.SECONDS));
    }

    private static void await(CountDownLatch latch) {
        try {
            assertTrue(latch.await(10, TimeUnit.SECONDS));
        } catch (InterruptedException e) {
            throw new IllegalStateException(e);
        }
    }
}
