package dev.universaladmin.coreprotect.bridge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import dev.universaladmin.coreprotect.log.BlockLogException;
import dev.universaladmin.coreprotect.log.LogState;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Deque;
import java.util.List;
import org.junit.jupiter.api.Test;

class SureAnswerTest {

    private static final List<String> NOTHING = List.of();

    private LogState state = LogState.READY;
    private boolean answers = true;
    private int questions;

    @Test
    void whatIsFoundIsTakenAtOnce() throws BlockLogException {
        assertEquals(List.of("stone"), ask(List.of("stone")));
        assertEquals(1, questions);
    }

    @Test
    void nothingCountsOnceTheLogHasAnsweredSomethingElse() throws BlockLogException {
        assertEquals(NOTHING, ask(NOTHING, NOTHING));
        assertEquals(2, questions);
    }

    @Test
    void anEmptyAnswerOfABusyDatabaseIsNotBelieved() throws BlockLogException {
        assertEquals(List.of("stone"), ask(NOTHING, List.of("stone")), "it was busy for a moment only");
        answers = false;
        assertEquals(LogState.READY, assertThrows(BlockLogException.class, () -> ask(NOTHING)).state(), "no reason known");
        assertEquals(1, questions, "a locked database is not asked over and over");
    }

    @Test
    void noAnswerAtAllIsNotNothing() {
        assertThrows(BlockLogException.class, () -> ask(null, null));
    }

    @Test
    void theReasonIsPassedOn() {
        state = LogState.PURGING;
        assertEquals(LogState.PURGING, assertThrows(BlockLogException.class, () -> ask(NOTHING)).state());
    }

    @SafeVarargs
    private List<String> ask(List<String>... given) throws BlockLogException {
        questions = 0;
        Deque<Integer> order = new ArrayDeque<>();
        for (int i = 0; i < given.length; i++) {
            order.add(i);
        }
        List<List<String>> all = Arrays.asList(given);
        return new SureAnswer(() -> state, () -> answers).to(() -> {
            questions++;
            return all.get(order.remove());
        });
    }
}
