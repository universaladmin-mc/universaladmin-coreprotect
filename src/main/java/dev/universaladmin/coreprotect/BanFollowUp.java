package dev.universaladmin.coreprotect;

import dev.universaladmin.action.ActorType;
import dev.universaladmin.audit.AuditEvent;
import dev.universaladmin.audit.AuditListener;
import dev.universaladmin.core.UniversalAdmin;
import dev.universaladmin.localization.ComponentMessages;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.localization.MessageService;
import dev.universaladmin.status.Nicks;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

/**
 * After somebody was banned for griefing, offers whoever banned them to look
 * up what they did - one line in the chat to click, nothing happens on its own.
 */
final class BanFollowUp implements AuditListener {

    private static final Set<String> BANS = Set.of("core:moderation.ban", "core:moderation.tempban");
    /** Where an audit entry keeps the reason of a ban: its second value, after the name. */
    private static final String REASON = "arg.1";
    /** ... and the nick, if the ban only knew the player by it. */
    private static final String NICK = "target-nick";

    private final UniversalAdmin platform;

    BanFollowUp(UniversalAdmin platform) {
        this.platform = platform;
    }

    @Override
    public void onAuditEvent(AuditEvent event) {
        if (!platform.settings().get(CoreProtectSettings.OFFER_AFTER_BAN)) {
            return;
        }
        // Asked right now: the nick is gone as soon as the player is.
        Function<UUID, Optional<String>> nickOf = player ->
                platform.services().get(Nicks.class).flatMap(nicks -> nicks.nick(player)).map(Nicks.Nick::name);
        griefer(event, platform.settings().get(CoreProtectSettings.GRIEFING_WORDS), nickOf).ifPresent(griefer ->
                platform.scheduler().runOnMainThread(() -> offer(Bukkit.getPlayer(event.actor().playerId()), griefer)));
    }

    /**
     * @param nick      what everybody saw them as, {@code null} without one - the block log knows what they did by it
     * @param underNick whether they were banned by the nick, so that whoever did it knows that and nothing else
     */
    record Griefer(String name, String nick, boolean underNick) {

        /** What to look up. Whoever may not see through nicks gets the one name they know, and nothing about the other. */
        List<String> names(boolean seesThroughNicks) {
            if (nick != null && seesThroughNicks) {
                return List.of(name, nick);
            }
            return List.of(underNick ? nick : name);
        }
    }

    /** Who was banned for griefing, if {@code event} says so. */
    static Optional<Griefer> griefer(AuditEvent event, List<String> words, Function<UUID, Optional<String>> nickOf) {
        if (!event.success() || event.actor().type() != ActorType.PLAYER || event.target() == null
                || event.target().displayName() == null || !BANS.contains(event.type().toString())) {
            return Optional.empty();
        }
        String reason = String.valueOf(event.metadata().getOrDefault(REASON, "")).toLowerCase(Locale.ROOT);
        boolean griefing = words.stream().map(word -> word.trim().toLowerCase(Locale.ROOT)).anyMatch(word -> !word.isEmpty() && reason.contains(word));
        if (!griefing) {
            return Optional.empty();
        }
        String name = event.target().displayName();
        return Optional.of(event.metadata().get(NICK) instanceof String nick ? new Griefer(name, nick, true)
                : new Griefer(name, nickOf.apply(event.target().playerId()).orElse(null), false));
    }

    private void offer(Player staff, Griefer griefer) {
        if (staff == null || !staff.hasPermission(CoreProtectPermissions.LOOKUP.value())) {
            return;
        }
        MessageService messages = platform.messages();
        for (String name : griefer.names(staff.hasPermission(Nicks.SEE_REAL_NAME.value()))) {
            String line = messages.get(staff, MessageKey.of("command.prefix"))
                    + messages.get(staff, MessageKey.of("coreprotect.after-ban.look"), name);
            // The nick is gone with the player: only the log remembers it, and that needs the other permission.
            if (staff.hasPermission((name.equals(griefer.nick()) ? CoreProtectPermissions.ROLLBACK_EVERYBODY
                    : CoreProtectPermissions.ROLLBACK).value())) {
                line += " " + messages.get(staff, MessageKey.of("coreprotect.after-ban.rollback"), name);
            }
            staff.sendMessage(ComponentMessages.render(line));
        }
    }
}
