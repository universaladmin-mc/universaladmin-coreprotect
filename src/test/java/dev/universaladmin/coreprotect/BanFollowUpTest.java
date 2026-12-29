package dev.universaladmin.coreprotect;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.universaladmin.action.ActionTarget;
import dev.universaladmin.action.Actor;
import dev.universaladmin.action.Source;
import dev.universaladmin.audit.AuditEvent;
import dev.universaladmin.audit.AuditEventType;
import dev.universaladmin.permission.PermissionEvaluator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class BanFollowUpTest {

    private static final List<String> WORDS = List.of("grief", "zerst\u00f6r", " ");
    private static final Actor STAFF = Actor.player(UUID.randomUUID(), "Nick", PermissionEvaluator.allowAll());

    private static AuditEvent.Builder event(String action, Actor actor, String reason) {
        return AuditEvent.builder(AuditEventType.core(action), actor, Source.GUI, "").success(true)
                .target(ActionTarget.player(UUID.randomUUID(), "Griefer")).metadata(Map.of("arg.0", "Griefer", "arg.1", reason));
    }

    private static Optional<String> griefer(AuditEvent.Builder event) {
        return BanFollowUp.griefer(event.build(), WORDS);
    }

    @Test
    void aBanForGriefingIsRecognized() {
        assertEquals(Optional.of("Griefer"), griefer(event("moderation.ban", STAFF, "Griefing at spawn")));
        assertEquals(Optional.of("Griefer"), griefer(event("moderation.tempban", STAFF, "Haus ZERST\u00d6RT")));
    }

    @Test
    void nothingElseIs() {
        assertEquals(Optional.empty(), griefer(event("moderation.ban", STAFF, "Hacking")));
        assertEquals(Optional.empty(), griefer(event("moderation.kick", STAFF, "Griefing")));
        assertEquals(Optional.empty(), griefer(event("moderation.ban", STAFF, "Griefing").success(false)));
        assertEquals(Optional.empty(), griefer(event("moderation.ban", Actor.console(), "Griefing")), "nobody to offer it to");
        assertEquals(Optional.empty(), griefer(event("moderation.ban", STAFF, "Griefing").metadata(Map.of())));
    }
}
