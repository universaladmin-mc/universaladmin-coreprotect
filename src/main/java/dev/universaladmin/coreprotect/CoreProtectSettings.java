package dev.universaladmin.coreprotect;

import dev.universaladmin.coreprotect.rollback.Limits;
import dev.universaladmin.settings.SettingDefinition;
import dev.universaladmin.settings.SettingKey;
import dev.universaladmin.settings.SettingTypes;
import dev.universaladmin.settings.SettingValidators;
import dev.universaladmin.settings.SettingsService;
import java.time.Duration;
import java.util.List;

/** The settings of this extension, under {@code coreprotect.*} in UniversalAdmin's config.yml. */
public final class CoreProtectSettings {

    /** The widest square a lookup may cover. */
    public static final int WIDEST = 250;

    public static final SettingKey<Integer> LOOKUP_RADIUS = SettingKey.of("coreprotect", "coreprotect.lookup.radius");
    public static final SettingKey<Duration> LOOKUP_TIME_LIMIT = SettingKey.of("coreprotect", "coreprotect.lookup.time-limit");
    public static final SettingKey<Integer> LOOKUP_ENTRIES = SettingKey.of("coreprotect", "coreprotect.lookup.entries");
    public static final SettingKey<Duration> ROLLBACK_MAX_TIME = SettingKey.of("coreprotect", "coreprotect.rollback.max-time");
    public static final SettingKey<Integer> ROLLBACK_MAX_RADIUS = SettingKey.of("coreprotect", "coreprotect.rollback.max-radius");
    public static final SettingKey<Integer> ROLLBACK_MAX_ENTRIES = SettingKey.of("coreprotect", "coreprotect.rollback.max-entries");
    public static final SettingKey<Boolean> OFFER_AFTER_BAN = SettingKey.of("coreprotect", "coreprotect.after-ban.offer");
    public static final SettingKey<List<String>> GRIEFING_WORDS = SettingKey.of("coreprotect", "coreprotect.after-ban.words");

    private CoreProtectSettings() {
    }

    static List<SettingDefinition<?>> all() {
        return List.of(
                SettingDefinition.builder(LOOKUP_RADIUS, SettingTypes.INTEGER, 10)
                        .description("How far a lookup around a place reaches at first, in blocks to each side.")
                        .validator(SettingValidators.intRange(1, WIDEST))
                        .build(),
                SettingDefinition.builder(LOOKUP_TIME_LIMIT, SettingTypes.DURATION, Duration.ofSeconds(20))
                        .description("How long a lookup may take before it is given up.")
                        .validator(SettingValidators.durationRange(Duration.ofSeconds(2), Duration.ofMinutes(5)))
                        .build(),
                SettingDefinition.builder(LOOKUP_ENTRIES, SettingTypes.INTEGER, 1000)
                        .description("How many entries a lookup reads at once - older ones follow with a click.")
                        .validator(SettingValidators.intRange(100, 10_000))
                        .build(),
                SettingDefinition.builder(ROLLBACK_MAX_TIME, SettingTypes.DURATION, Duration.ofDays(7))
                        .description("How far back a rollback or restore may go.")
                        .validator(SettingValidators.durationRange(Duration.ofMinutes(1), Duration.ofDays(3650)))
                        .build(),
                SettingDefinition.builder(ROLLBACK_MAX_RADIUS, SettingTypes.INTEGER, 50)
                        .description("How far a rollback or restore may reach, in blocks to each side.")
                        .validator(SettingValidators.intRange(1, WIDEST))
                        .build(),
                SettingDefinition.builder(ROLLBACK_MAX_ENTRIES, SettingTypes.INTEGER, 20_000)
                        .description("How many entries of the block log one rollback or restore may be about.")
                        .validator(SettingValidators.intRange(100, 200_000))
                        .build(),
                SettingDefinition.builder(OFFER_AFTER_BAN, SettingTypes.BOOLEAN, true)
                        .description("After a ban for griefing, offer whoever banned to look up what the player did (a line in the chat).")
                        .build(),
                SettingDefinition.builder(GRIEFING_WORDS, SettingTypes.STRING_LIST, List.of("grief", "vandal", "destroy", "zerst\u00f6r"))
                        .description("A ban is for griefing if its reason has one of these in it.")
                        .build());
    }

    static Limits limits(SettingsService settings) {
        return new Limits(settings.get(ROLLBACK_MAX_TIME), settings.get(ROLLBACK_MAX_RADIUS), settings.get(ROLLBACK_MAX_ENTRIES));
    }
}
