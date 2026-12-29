package dev.universaladmin.coreprotect.log;

import java.util.List;
import java.util.Locale;
import java.util.Set;

/** The names people - and things that are not people - have in the block log. */
public final class LogNames {

    /** Names that mean something else to CoreProtect: the first stands for everybody. */
    private static final Set<String> RESERVED = Set.of("#global", "#container");

    private LogNames() {
    }

    /** Whether {@code name} means exactly one player or cause. */
    public static boolean valid(String name) {
        return name != null && !name.isBlank() && name.equals(name.trim()) && !name.contains(",")
                && !RESERVED.contains(name.toLowerCase(Locale.ROOT));
    }

    /** Whether {@code name} is a cause such as {@code #tnt} and not a player. */
    public static boolean isCause(String name) {
        return name.startsWith("#");
    }

    /** {@code names}, checked: a blank or reserved name would silently mean everybody. */
    public static List<String> checked(List<String> names) {
        for (String name : names) {
            if (!valid(name)) {
                throw new IllegalArgumentException("Not a name of the block log: '" + name + "'");
            }
        }
        return List.copyOf(names);
    }
}
