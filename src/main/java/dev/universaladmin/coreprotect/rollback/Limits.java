package dev.universaladmin.coreprotect.rollback;

import dev.universaladmin.action.ActionResult.FailureReason;
import dev.universaladmin.action.ValidationError;
import dev.universaladmin.core.time.DurationParser;
import dev.universaladmin.localization.MessageKey;
import java.time.Duration;
import java.util.Optional;

/** How far a rollback may reach, from the settings. */
public record Limits(Duration maxTime, int maxRadius, int maxEntries) {

    /** A preview says what is there now; after this it has to be looked at again. */
    static final long PREVIEW_LASTS = 600;

    /**
     * Whether {@code selection} may be previewed at all.
     *
     * @param wayBack whether it takes back a rollback - which gets older while nobody looks, but not bigger
     */
    public Optional<ValidationError> check(Selection selection, boolean wayBack, long now) {
        if (selection.area().radius() > maxRadius) {
            return refuse("coreprotect.rollback.radius-too-big", String.valueOf(maxRadius));
        }
        // Whoever asks for exactly the longest time must not be refused for the second it took to ask.
        if (!wayBack && selection.reach(now).toSeconds() > maxTime.toSeconds() + PREVIEW_LASTS) {
            return refuse("coreprotect.rollback.time-too-long", DurationParser.format(maxTime));
        }
        return Optional.empty();
    }

    /** Whether what {@code preview} shows may be done. */
    public Optional<ValidationError> check(Preview preview, boolean wayBack, long now) {
        Optional<ValidationError> selection = check(preview.selection(), wayBack, now);
        if (selection.isPresent()) {
            return selection;
        }
        if (now - preview.madeAt() > PREVIEW_LASTS) {
            return refuse("coreprotect.rollback.preview-old");
        }
        if (preview.tooMany()) {
            return refuse("coreprotect.rollback.too-many", String.valueOf(maxEntries));
        }
        if (preview.nothingToDo()) {
            return refuse("coreprotect.rollback.nothing");
        }
        return Optional.empty();
    }

    private static Optional<ValidationError> refuse(String key, Object... args) {
        return Optional.of(ValidationError.of(FailureReason.VALIDATION, MessageKey.of(key), args));
    }
}
