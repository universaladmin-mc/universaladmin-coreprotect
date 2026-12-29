package dev.universaladmin.coreprotect.rollback;

import dev.universaladmin.core.PlayerRef;
import dev.universaladmin.coreprotect.log.Area;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;

/** {@code rollbacks.yml} in the plugin's folder. */
public final class YamlRollbackStore implements RollbackHistory.Store {

    private final Path file;
    private final Logger logger;

    public YamlRollbackStore(Path file, Logger logger) {
        this.file = file;
        this.logger = logger;
    }

    @Override
    public List<RollbackRecord> load() {
        if (!Files.exists(file)) {
            return List.of();
        }
        YamlConfiguration yaml = new YamlConfiguration();
        try {
            yaml.loadFromString(Files.readString(file));
        } catch (IOException | InvalidConfigurationException e) {
            logger.log(Level.WARNING, "Could not read " + file + " - earlier rollbacks cannot be taken back from the menu", e);
            return List.of();
        }
        List<RollbackRecord> records = new ArrayList<>();
        for (Map<?, ?> entry : yaml.getMapList("rollbacks")) {
            try {
                records.add(read(entry));
            } catch (RuntimeException e) {
                logger.log(Level.WARNING, "Skipping an unreadable entry in " + file + ": " + entry, e);
            }
        }
        return records;
    }

    @Override
    public void save(List<RollbackRecord> records) {
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.options().setHeader(List.of("The last rollbacks and restores, so that they can be taken back from the menu."));
        yaml.set("rollbacks", records.stream().map(YamlRollbackStore::write).toList());
        try {
            Files.createDirectories(file.getParent());
            Path fresh = file.resolveSibling(file.getFileName() + ".new");
            Files.writeString(fresh, yaml.saveToString());
            Files.move(fresh, file, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException | RuntimeException e) {
            logger.log(Level.WARNING, "Could not write " + file + " - after a restart the last rollback cannot be taken back from the menu", e);
        }
    }

    private static Map<String, Object> write(RollbackRecord entry) {
        Area area = entry.selection().area();
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("id", entry.id());
        map.put("operation", entry.operation().key());
        map.put("names", new ArrayList<>(entry.selection().names())); // of its own: YAML writes the same list twice as a reference
        if (entry.selection().player() != null) {
            map.put("player", entry.selection().player().id().toString());
            map.put("player-name", entry.selection().player().name());
        }
        map.put("since", entry.selection().since());
        map.put("world", area.world());
        map.put("x", area.x());
        map.put("y", area.y());
        map.put("z", area.z());
        map.put("radius", area.radius());
        map.put("by", entry.by());
        map.put("at", entry.at());
        map.put("entries", entry.entries());
        map.put("way-back-of", entry.wayBack());
        map.put("undone-by", entry.undoneBy());
        if (entry.partial()) {
            map.put("partial", true);
        }
        return map;
    }

    private static RollbackRecord read(Map<?, ?> map) {
        Area area = new Area(text(map, "world"), number(map, "x"), number(map, "y"), number(map, "z"), number(map, "radius"));
        List<String> names = ((List<?>) map.get("names")).stream().map(String::valueOf).toList();
        PlayerRef player = map.containsKey("player") ? new PlayerRef(UUID.fromString(text(map, "player")), text(map, "player-name")) : null;
        return new RollbackRecord(number(map, "id"), Operation.valueOf(text(map, "operation").toUpperCase(java.util.Locale.ROOT)),
                new Selection(names, whole(map, "since"), area, player), text(map, "by"), whole(map, "at"), number(map, "entries"),
                number(map, "way-back-of"), number(map, "undone-by"), Boolean.TRUE.equals(map.get("partial")));
    }

    private static String text(Map<?, ?> map, String key) {
        Object value = map.get(key);
        if (value == null) {
            throw new IllegalArgumentException("No " + key);
        }
        return String.valueOf(value);
    }

    private static int number(Map<?, ?> map, String key) {
        return Math.toIntExact(whole(map, key));
    }

    private static long whole(Map<?, ?> map, String key) {
        if (map.get(key) instanceof Number number) {
            return number.longValue();
        }
        throw new IllegalArgumentException("No " + key);
    }
}
