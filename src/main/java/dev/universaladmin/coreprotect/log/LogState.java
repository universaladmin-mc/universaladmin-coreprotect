package dev.universaladmin.coreprotect.log;

import java.util.Locale;

/** Whether the block log can be asked right now, and if not, why. */
public enum LogState {
    READY,
    /** CoreProtect is not installed, or did not start. */
    MISSING,
    /** Its version lacks what this extension needs. */
    TOO_OLD,
    /** Switched off in CoreProtect's own configuration. */
    API_OFF,
    /** It is deleting old entries and answers nobody meanwhile. */
    PURGING,
    /** It is converting its database and answers nobody meanwhile. */
    CONVERTING;

    /** The message that explains it. */
    public String messageKey() {
        return "coreprotect.state." + name().toLowerCase(Locale.ROOT).replace('_', '-');
    }
}
