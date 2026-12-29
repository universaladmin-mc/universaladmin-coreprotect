package dev.universaladmin.coreprotect;

import dev.universaladmin.action.ActorType;
import dev.universaladmin.audit.AuditEvent;
import dev.universaladmin.audit.AuditListener;
import dev.universaladmin.core.UniversalAdmin;
import dev.universaladmin.localization.ComponentMessages;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.localization.MessageService;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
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

    private final UniversalAdmin platform;

    BanFollowUp(UniversalAdmin platform) {
        this.platform = platform;
    }

    @Override
    public void onAuditEvent(AuditEvent event) {
        if (!platform.settings().get(CoreProtectSettings.OFFER_AFTER_BAN)) {
            return;
        }
        griefer(event, platform.settings().get(CoreProtectSettings.GRIEFING_WORDS)).ifPresent(name ->
                platform.scheduler().runOnMainThread(() -> offer(Bukkit.getPlayer(event.actor().playerId()), name)));
    }

    /** Who was banned for griefing, if {@code event} says so. */
    static Optional<String> griefer(AuditEvent event, List<String> words) {
        if (!event.success() || event.actor().type() != ActorType.PLAYER || event.target() == null || !BANS.contains(event.type().toString())) {
            return Optional.empty();
        }
        String reason = String.valueOf(event.metadata().getOrDefault(REASON, "")).toLowerCase(Locale.ROOT);
        boolean griefing = words.stream().map(word -> word.trim().toLowerCase(Locale.ROOT)).anyMatch(word -> !word.isEmpty() && reason.contains(word));
        return griefing ? Optional.ofNullable(event.target().displayName()) : Optional.empty();
    }

    private void offer(Player staff, String name) {
        if (staff == null || !staff.hasPermission(CoreProtectPermissions.LOOKUP.value())) {
            return;
        }
        MessageService messages = platform.messages();
        String line = messages.get(staff, MessageKey.of("command.prefix")) + messages.get(staff, MessageKey.of("coreprotect.after-ban.look"), name);
        if (staff.hasPermission(CoreProtectPermissions.ROLLBACK.value())) {
            line += " " + messages.get(staff, MessageKey.of("coreprotect.after-ban.rollback"), name);
        }
        staff.sendMessage(ComponentMessages.render(line));
    }
}
