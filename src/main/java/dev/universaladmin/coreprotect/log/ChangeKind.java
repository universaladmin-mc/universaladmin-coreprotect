package dev.universaladmin.coreprotect.log;

import java.util.EnumSet;
import java.util.Locale;
import java.util.Set;

/** What somebody did - everything this extension shows; chat, commands and signs are left out on purpose. */
public enum ChangeKind {
    BROKEN(ChangeSource.BLOCKS),
    PLACED(ChangeSource.BLOCKS),
    KILLED(ChangeSource.KILLS),
    OPENED(ChangeSource.OPENED),
    TAKEN(ChangeSource.ITEMS),
    ADDED(ChangeSource.ITEMS);

    private final ChangeSource source;

    ChangeKind(ChangeSource source) {
        this.source = source;
    }

    public ChangeSource source() {
        return source;
    }

    /** Whether it is about what is inside a container - private, with a permission of its own. */
    public boolean inContainer() {
        return source == ChangeSource.OPENED || source == ChangeSource.ITEMS;
    }

    /** The part of its message keys. */
    public String key() {
        return name().toLowerCase(Locale.ROOT);
    }

    /** What a viewer may see. */
    public static Set<ChangeKind> visible(boolean containers) {
        Set<ChangeKind> kinds = EnumSet.allOf(ChangeKind.class);
        if (!containers) {
            kinds.removeIf(ChangeKind::inContainer);
        }
        return kinds;
    }
}
