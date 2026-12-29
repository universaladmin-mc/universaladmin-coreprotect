package dev.universaladmin.coreprotect.bridge;

import dev.universaladmin.coreprotect.log.BlockLogException;
import dev.universaladmin.coreprotect.log.LogState;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

/**
 * Tells "nothing happened there" from "the database did not answer".
 * CoreProtect gives back an empty list for both, e.g. while it writes a lot
 * itself - and somebody who did a lot must not look innocent because of that.
 * So nothing found only counts if the log can say something else in between,
 * and then still finds nothing.
 */
final class SureAnswer {

    private final Supplier<LogState> state;
    private final BooleanSupplier answers;

    /** @param answers asks for anything the log must know, and says whether it did */
    SureAnswer(Supplier<LogState> state, BooleanSupplier answers) {
        this.state = state;
        this.answers = answers;
    }

    /** What {@code question} finds - none only if there is none. */
    <T> List<T> to(Supplier<List<T>> question) throws BlockLogException {
        List<T> found = question.get();
        if (found != null && !found.isEmpty()) {
            return found;
        }
        // Not tried over and over: a locked database takes its time for every single question.
        if (state.get() == LogState.READY && answers.getAsBoolean()) {
            List<T> again = question.get();
            if (again != null) {
                return again;
            }
        }
        throw new BlockLogException(state.get());
    }
}
