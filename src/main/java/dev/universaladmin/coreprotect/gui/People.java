package dev.universaladmin.coreprotect.gui;

import dev.universaladmin.command.Arguments;
import dev.universaladmin.core.PlayerDirectory;
import dev.universaladmin.core.PlayerNames;
import dev.universaladmin.core.PlayerRef;
import dev.universaladmin.core.UniversalAdmin;
import dev.universaladmin.status.Nicks;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import org.bukkit.entity.Player;

/** Who somebody is in the block log, which knows people only by the name they had at the time. */
public final class People {

    private People() {
    }

    /**
     * Every name {@code target} is known by, the one everybody sees first:
     * somebody under a nick is in the log with it. Whoever may not see through
     * nicks only gets the nick.
     */
    static List<String> names(UniversalAdmin platform, Player viewer, PlayerRef target) {
        return names(platform.services().get(Nicks.class).flatMap(nicks -> nicks.nick(target.id())), target.name(),
                viewer.hasPermission(Nicks.SEE_REAL_NAME.value()));
    }

    static List<String> names(Optional<Nicks.Nick> nick, String name, boolean seesRealName) {
        if (nick.isEmpty()) {
            return List.of(name);
        }
        Set<String> names = new LinkedHashSet<>();
        names.add(nick.get().name());
        if (seesRealName) {
            names.add(nick.get().realName());
        }
        return List.copyOf(names);
    }

    /** The player called {@code name}, also one who is not online; found on a background thread if need be. */
    static CompletableFuture<Optional<PlayerRef>> find(UniversalAdmin platform, String name) {
        Optional<PlayerRef> known = Arguments.knownPlayer(name);
        if (known.isPresent()) {
            return CompletableFuture.completedFuture(known);
        }
        return platform.services().get(PlayerDirectory.class).map(directory -> directory.findByName(name))
                .orElseGet(() -> CompletableFuture.completedFuture(Optional.empty()));
    }

    /** The name to act against {@code target} under: their own, as in the audit log. */
    static String recorded(PlayerRef target) {
        return PlayerNames.real(target.id(), target.name());
    }
}
