package dev.universaladmin.coreprotect;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.universaladmin.coreprotect.action.CoreProtectActions;
import dev.universaladmin.coreprotect.log.ChangeKind;
import dev.universaladmin.coreprotect.log.LogState;
import dev.universaladmin.coreprotect.rollback.Operation;
import dev.universaladmin.localization.MessageBundles;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.text.MessageFormat;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.junit.jupiter.api.Test;

class PluginFilesTest {

    private static final Object[] VALUES = {"a", "b", "c", "d", "e", "f"};

    @Test
    void bothLanguagesHaveTheSameTextsWithTheSameValues() throws Exception {
        Map<String, String> english = bundled("en_US");
        Map<String, String> german = bundled("de_DE");

        assertEquals(english.keySet(), german.keySet());
        english.forEach((key, text) -> {
            assertEquals(placeholders(text), placeholders(german.get(key)), key);
            for (String any : List.of(text, german.get(key))) {
                // A single apostrophe would swallow the value behind it.
                String shown = MessageFormat.format(any, VALUES);
                assertFalse(shown.contains("{"), key);
                if (!key.endsWith(".usage")) {
                    // Strict: every tag is known and closed in the right order.
                    MiniMessage.miniMessage().deserialize(shown);
                    assertFalse(MiniMessage.miniMessage().stripTags(shown).contains("<"), key);
                }
            }
        });
    }

    /** The button of a form is 150 pixels wide. The game moves what does not fit back and forth, so nobody can read it at once. */
    @Test
    void theButtonsOfFormsShowTheirWholeText() throws Exception {
        for (String locale : List.of("en_US", "de_DE")) {
            Map<String, String> texts = bundled(locale);
            for (String key : List.of("coreprotect.form.submit", "coreprotect.place-form.submit", "coreprotect.preview.others.confirm",
                    "coreprotect.preview.contents.confirm", "coreprotect.preview.contents.confirm-both")) {
                String shown = MiniMessage.miniMessage().stripTags(texts.get(key));
                assertTrue(width(shown) <= 146, locale + ": " + key + " is " + width(shown) + " pixels wide");
            }
        }
    }

    /** In the game's own font, counting every letter that is not especially narrow as six pixels. */
    private static int width(String text) {
        return text.chars().map(letter -> switch (letter) {
            case 'i', '!', ',', '.', ':', ';', '|', '\'' -> 2;
            case 'l' -> 3;
            case 't', 'I', ' ' -> 4;
            case 'f', 'k', '(', ')', '"', '*', '<', '>' -> 5;
            default -> 6;
        }).sum();
    }

    @Test
    void everyTextTheCodeNamesExists() throws Exception {
        Set<String> known = bundled("en_US").keySet();
        Set<String> settings = new TreeSet<>();
        CoreProtectSettings.all().forEach(setting -> settings.add(setting.key().configPath()));
        Pattern key = Pattern.compile("\"(coreprotect\\.[a-z0-9.-]+[a-z0-9])\"");
        Set<String> missing = new TreeSet<>();
        for (Path source : sources()) {
            Matcher matcher = key.matcher(Files.readString(source));
            while (matcher.find()) {
                if (!known.contains(matcher.group(1)) && !settings.contains(matcher.group(1))) {
                    missing.add(matcher.group(1));
                }
            }
        }
        assertEquals(Set.of(), missing);
    }

    @Test
    void everyKindStateAndActionHasItsText() throws Exception {
        Set<String> known = bundled("en_US").keySet();
        Set<String> wanted = new TreeSet<>();
        for (ChangeKind kind : ChangeKind.values()) {
            wanted.add("coreprotect.entry." + kind.key());
            wanted.add("coreprotect.kind." + kind.key());
        }
        wanted.add("coreprotect.kind.all");
        for (LogState state : LogState.values()) {
            wanted.add(state.messageKey());
        }
        for (Operation operation : Operation.values()) {
            for (String text : List.of("form.%s.title", "form.%s.intro", "home.running.%s", "home.done.%s", "preview.title.%s", "preview.already.%s",
                    "preview.confirm.%s", "rollback.running.%s", "result.%s", "result.%s-everybody")) {
                wanted.add("coreprotect." + text.formatted(operation.key()));
            }
        }
        for (String button : List.of("here", "player", "rollback", "restore")) {
            wanted.add("coreprotect.home." + button);
            wanted.add("coreprotect.home." + button + "-hint");
        }
        CoreProtectSettings.all().forEach(setting -> {
            wanted.add("settings.entry." + setting.key().configPath() + ".name");
            wanted.add("settings.entry." + setting.key().configPath() + ".description");
        });
        for (var action : List.of(CoreProtectActions.ROLLBACK, CoreProtectActions.RESTORE, CoreProtectActions.TELEPORT)) {
            wanted.add("audit.entry." + action.toString().replace(':', '.') + ".title");
            wanted.add("audit.entry." + action.toString().replace(':', '.') + ".text");
        }
        String menu = "menu." + CoreProtectModule.ID.toString().replace(':', '.');
        wanted.add(menu + ".name");
        wanted.add(menu + ".description");

        wanted.removeAll(known);
        assertEquals(Set.of(), wanted);
    }

    /** Everything behind {@link dev.universaladmin.coreprotect.log.BlockLog} works without CoreProtect. */
    @Test
    void onlyTwoClassesTouchCoreProtect() throws Exception {
        Set<String> users = new TreeSet<>();
        for (Path source : sources()) {
            if (Files.readString(source).contains("import net.coreprotect")) {
                users.add(source.getFileName().toString());
            }
        }
        assertEquals(Set.of("CoreProtectAccess.java", "CoreProtectLog.java"), users);
    }

    @Test
    void versionsCompareNumerically() {
        assertTrue(ApiVersion.compare("2.10", "2.4") > 0);
        assertTrue(ApiVersion.compare("2.3", "2.4") < 0);
        assertEquals(0, ApiVersion.compare("2.4", "2.4.0"));
    }

    private static List<Path> sources() throws IOException {
        try (Stream<Path> files = Files.walk(Path.of("src/main/java"))) {
            return files.filter(path -> path.toString().endsWith(".java")).toList();
        }
    }

    private static Set<String> placeholders(String text) {
        Set<String> result = new TreeSet<>();
        Matcher matcher = Pattern.compile("\\{\\d+}").matcher(text);
        while (matcher.find()) {
            result.add(matcher.group());
        }
        return result;
    }

    private static Map<String, String> bundled(String locale) throws Exception {
        try (var in = PluginFilesTest.class.getResourceAsStream("/lang/" + locale + ".yml")) {
            return MessageBundles.read(new String(in.readAllBytes(), StandardCharsets.UTF_8));
        }
    }
}
