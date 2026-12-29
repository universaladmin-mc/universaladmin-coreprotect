package dev.universaladmin.coreprotect.rollback;

import java.util.Locale;

/** Undoing what the log says, or doing it again. */
public enum Operation {
    ROLLBACK,
    RESTORE;

    /** The way back. */
    public Operation opposite() {
        return this == ROLLBACK ? RESTORE : ROLLBACK;
    }

    /** The part of its message keys. */
    public String key() {
        return name().toLowerCase(Locale.ROOT);
    }
}
