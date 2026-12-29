package dev.universaladmin.coreprotect.bridge;

import dev.universaladmin.coreprotect.rollback.Content;
import dev.universaladmin.coreprotect.rollback.Content.Keeping;
import dev.universaladmin.coreprotect.rollback.Place;
import java.util.Arrays;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Stream;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Tag;
import org.bukkit.block.Beacon;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.block.BrushableBlock;
import org.bukkit.block.Campfire;
import org.bukkit.block.CommandBlock;
import org.bukkit.block.CreatureSpawner;
import org.bukkit.block.EntityBlockStorage;
import org.bukkit.block.Sign;
import org.bukkit.block.data.Bisected;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.Levelled;
import org.bukkit.block.data.type.Bed;
import org.bukkit.block.data.type.Beehive;
import org.bukkit.block.data.type.ChiseledBookshelf;
import org.bukkit.block.data.type.Jukebox;
import org.bukkit.block.data.type.Lectern;
import org.bukkit.block.data.type.RespawnAnchor;
import org.bukkit.block.data.type.Stairs;
import org.bukkit.block.data.type.TrapDoor;
import org.bukkit.block.sign.Side;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Entity;
import org.bukkit.entity.ItemFrame;
import org.bukkit.entity.Painting;
import org.bukkit.inventory.DoubleChestInventory;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.loot.Lootable;

/**
 * What can have something in it, of all that CoreProtect logs as a block, and
 * whether there is something right now. It is about what the log does not see:
 * a potted flower or one more candle are entries of their own, a text on an
 * empty sign is not.
 */
final class Holders {

    /** CoreProtect looks for a stand a bit higher than it is, for those on slabs and carpets. */
    private static final double STAND_HEIGHT = 0.99;

    private static final Map<Material, Optional<Keeping>> KEEPING = new ConcurrentHashMap<>();
    private static final Map<Material, Boolean> HALVES = new ConcurrentHashMap<>();

    private Holders() {
    }

    /** What becomes of the content of such a thing if it is set once more; empty if it never has any. */
    static Optional<Keeping> keeping(Material type) {
        return KEEPING.computeIfAbsent(type, Holders::find);
    }

    /** By what the server makes of the block, so that new ones count from the start. */
    private static Optional<Keeping> find(Material type) {
        if (type == Material.ARMOR_STAND) {
            return Optional.of(Keeping.STAYS); // CoreProtect leaves the one that is there alone
        }
        if (type == Material.ITEM_FRAME || type == Material.GLOW_ITEM_FRAME) {
            return Optional.of(Keeping.GOES);
        }
        if (!type.isBlock()) {
            return Optional.empty();
        }
        BlockData data = type.createBlockData();
        if (data instanceof Lectern || data instanceof Jukebox || data instanceof ChiseledBookshelf || holdsInState(type, data)) {
            return Optional.of(Keeping.IF_SAME_STATE);
        }
        BlockState state = data.createBlockState();
        return state instanceof InventoryHolder || state instanceof Campfire || state instanceof EntityBlockStorage<?> || state instanceof Beacon
                || state instanceof BrushableBlock || state instanceof CreatureSpawner || state instanceof CommandBlock || state instanceof Sign
                ? Optional.of(Keeping.STAYS) : Optional.empty();
    }

    /** Whether its content is nothing but the state of the block: honey, water, glowstone, compost. */
    private static boolean holdsInState(Material type, BlockData data) {
        return data instanceof Beehive || data instanceof RespawnAnchor || type == Material.COMPOSTER || Tag.CAULDRONS.isTagged(type);
    }

    /** Whether a rollback has to know the state of such a block from the log. */
    static boolean stateMatters(Material type) {
        return keeping(type).filter(Keeping.IF_SAME_STATE::equals).isPresent() || HALVES.computeIfAbsent(type, Holders::comesInHalves);
    }

    private static boolean comesInHalves(Material type) {
        BlockData data = type.isBlock() ? type.createBlockData() : null;
        return data instanceof Bed || data instanceof Bisected && !(data instanceof Stairs || data instanceof TrapDoor);
    }

    /** What is in the state of {@code block}, if there is something. */
    static Optional<Content> inState(Block block) {
        Material type = block.getType();
        if (keeping(type).filter(Keeping.IF_SAME_STATE::equals).isEmpty()) {
            return Optional.empty();
        }
        BlockData data = block.getBlockData();
        boolean something = switch (data) {
            case Beehive hive -> hive.getHoneyLevel() > 0;
            case RespawnAnchor anchor -> anchor.getCharges() > 0;
            case Levelled compost when type == Material.COMPOSTER -> compost.getLevel() > 0;
            default -> holdsInState(type, data) && type != Material.CAULDRON;
        };
        return something ? Optional.of(content(type, data, place(block.getLocation(), Place.Layer.BLOCK))) : Optional.empty();
    }

    /** What is in {@code state}, if there is something. */
    static Optional<Content> in(BlockState state) {
        if (!holdsSomething(state)) {
            return Optional.empty();
        }
        Location at = state instanceof InventoryHolder holder && holder.getInventory() instanceof DoubleChestInventory both
                && both.getLeftSide().getLocation() != null ? both.getLeftSide().getLocation() : state.getLocation();
        return Optional.of(content(state.getType(), state.getBlockData(), place(at, Place.Layer.BLOCK)));
    }

    private static Content content(Material type, BlockData data, Place at) {
        Keeping keeping = keeping(type).orElse(Keeping.GOES);
        return new Content(CoreProtectLog.name(type), keeping, keeping == Keeping.IF_SAME_STATE ? data.getAsString() : "", at);
    }

    /** Where {@code entity} is for CoreProtect, if it is one that it logs as a block. */
    static Optional<Place> place(Entity entity) {
        return switch (entity) {
            case ArmorStand stand -> Optional.of(place(stand.getLocation().add(0, STAND_HEIGHT, 0), Place.Layer.STAND));
            case ItemFrame frame -> Optional.of(place(frame.getLocation(), Place.Layer.HANGING));
            case Painting painting -> Optional.of(place(painting.getLocation(), Place.Layer.HANGING));
            default -> Optional.empty();
        };
    }

    /** What {@code entity} holds, if there is something. */
    static Optional<Content> on(Entity entity, Place at) {
        return switch (entity) {
            case ArmorStand stand when isEquipped(stand.getEquipment()) ->
                    Optional.of(new Content(CoreProtectLog.name(stand.getType()), Keeping.STAYS, "", at));
            case ItemFrame frame when isSomething(frame.getItem()) ->
                    Optional.of(new Content(CoreProtectLog.name(frame.getType()), Keeping.GOES, "", at));
            default -> Optional.empty();
        };
    }

    private static Place place(Location at, Place.Layer layer) {
        return new Place(at.getBlockX(), at.getBlockY(), at.getBlockZ(), layer);
    }

    private static boolean isEquipped(EntityEquipment equipment) {
        return Stream.concat(Arrays.stream(equipment.getArmorContents()), Stream.of(equipment.getItemInMainHand(), equipment.getItemInOffHand()))
                .anyMatch(Holders::isSomething);
    }

    private static boolean isSomething(ItemStack item) {
        return item != null && !item.isEmpty();
    }

    private static boolean holdsSomething(BlockState state) {
        return switch (state) {
            case Campfire fire -> {
                boolean something = false;
                for (int slot = 0; slot < fire.getSize(); slot++) {
                    something |= isSomething(fire.getItem(slot));
                }
                yield something;
            }
            case EntityBlockStorage<?> hive -> hive.getEntityCount() > 0;
            case Beacon beacon -> beacon.getPrimaryEffect() != null;
            case CreatureSpawner spawner -> spawner.getSpawnedType() != null;
            case CommandBlock block -> !block.getCommand().isEmpty();
            case Sign sign -> isWrittenOn(sign, Side.FRONT) || isWrittenOn(sign, Side.BACK);
            case BrushableBlock sand -> sand.getLootTable() != null || isSomething(sand.getItem());
            // CoreProtect empties both halves of a double chest, also when only one of them vanishes.
            case InventoryHolder holder when holder.getInventory() instanceof DoubleChestInventory both ->
                    holdsSomething(both.getLeftSide()) || holdsSomething(both.getRightSide());
            case InventoryHolder holder -> holdsSomething(holder.getInventory());
            default -> false;
        };
    }

    private static boolean isWrittenOn(Sign sign, Side side) {
        return sign.getSide(side).lines().stream().anyMatch(line -> !PlainTextComponentSerializer.plainText().serialize(line).isBlank());
    }

    private static boolean holdsSomething(Inventory inventory) {
        // Treasure nobody has found yet is rolled as soon as somebody looks at it.
        return inventory.getHolder(false) instanceof Lootable treasure && treasure.getLootTable() != null || !inventory.isEmpty();
    }
}
