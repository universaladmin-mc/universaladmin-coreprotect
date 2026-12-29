package dev.universaladmin.coreprotect.action;

import dev.universaladmin.action.Action;
import dev.universaladmin.action.ActionContext;
import dev.universaladmin.action.ActionDefinition;
import dev.universaladmin.action.ActionId;
import dev.universaladmin.action.ActionResult;
import dev.universaladmin.action.ActionResult.FailureReason;
import dev.universaladmin.action.ActionTarget;
import dev.universaladmin.action.AuditDetails;
import dev.universaladmin.audit.AuditPosition;
import dev.universaladmin.coreprotect.CoreProtectPermissions;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.scheduler.TaskScheduler;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.Waterlogged;
import org.bukkit.entity.Player;

/** Brings a staff member to an entry of the block log - next to the block, not into it. */
public final class TeleportAction implements Action<TeleportAction.Input, Void> {

    /** @param who whose entry it is, for the audit log */
    public record Input(String world, int x, int y, int z, String who) {

        String position() {
            return world + " " + x + " " + y + " " + z;
        }
    }

    /** Solid, but nothing to stand on. */
    private static final Set<Material> HOT = Set.of(Material.MAGMA_BLOCK, Material.CACTUS, Material.CAMPFIRE, Material.SOUL_CAMPFIRE);

    private final TaskScheduler scheduler;

    private TeleportAction(TaskScheduler scheduler) {
        this.scheduler = scheduler;
    }

    public static ActionDefinition<Input, Void> definition(TaskScheduler scheduler, String module) {
        return ActionDefinition.builder(new TeleportAction(scheduler))
                .permission(CoreProtectPermissions.TELEPORT)
                .module(module)
                .target(input -> Optional.of(ActionTarget.of("block-log", input.who(), input.who())))
                .auditSummary(input -> "Teleported to a block log entry of " + input.who() + " at " + input.position())
                .auditArgs(input -> List.of(input.position()))
                .auditDetails((input, result) -> AuditDetails.builder().world(input.world())
                        .position(new AuditPosition(input.x(), input.y(), input.z())).build())
                .build();
    }

    @Override
    public ActionId id() {
        return CoreProtectActions.TELEPORT;
    }

    @Override
    public CompletableFuture<ActionResult<Void>> execute(ActionContext context, Input input) {
        UUID staffId = context.actor().playerId();
        if (staffId == null) {
            return CompletableFuture.completedFuture(ActionResult.failure(FailureReason.VALIDATION, MessageKey.of("command.error.player-only")));
        }
        return scheduler.supplyOnMainThread(() -> {
            World world = Bukkit.getWorld(input.world());
            if (world == null) {
                return CompletableFuture.completedFuture(ActionResult.<Void>failure(
                        FailureReason.NOT_FOUND, MessageKey.of("command.error.world-not-found"), input.world()));
            }
            // The chunk is loaded in the background; looking around in it then costs nothing.
            return world.getChunkAtAsync(input.x() >> 4, input.z() >> 4)
                    .thenCompose(chunk -> scheduler.supplyOnMainThread(() -> teleport(staffId, world, input)).thenCompose(done -> done));
        }).thenCompose(done -> done);
    }

    private static CompletableFuture<ActionResult<Void>> teleport(UUID staffId, World world, Input input) {
        Player staff = Bukkit.getPlayer(staffId);
        if (staff == null) {
            return CompletableFuture.completedFuture(ActionResult.failure(FailureReason.VALIDATION, MessageKey.of("command.error.player-only")));
        }
        SafeSpot.Blocks blocks = around(world, input);
        Optional<SafeSpot.Spot> spot = SafeSpot.near(blocks, input.x(), input.y(), input.z());
        boolean fly = false;
        if (staff.getAllowFlight() || staff.getGameMode() == GameMode.SPECTATOR) {
            Optional<SafeSpot.Spot> inAir = SafeSpot.nearInAir(blocks, input.x(), input.y(), input.z());
            fly = inAir.isPresent();
            spot = inAir.or(() -> SafeSpot.near(blocks, input.x(), input.y(), input.z()));
        }
        if (spot.isEmpty()) {
            return CompletableFuture.completedFuture(ActionResult.failure(
                    FailureReason.VALIDATION, MessageKey.of("coreprotect.teleport.no-room"), input.position()));
        }
        Location destination = new Location(world, spot.get().x() + 0.5, spot.get().y(), spot.get().z() + 0.5,
                staff.getLocation().getYaw(), staff.getLocation().getPitch());
        boolean flying = fly;
        return staff.teleportAsync(destination).thenApply(arrived -> {
            if (!Boolean.TRUE.equals(arrived)) {
                return ActionResult.failure(FailureReason.CONFLICT, MessageKey.of("coreprotect.teleport.refused"));
            }
            if (flying) {
                staff.setFlying(true);
            }
            return ActionResult.success(null, MessageKey.of("coreprotect.teleport.done"), input.position());
        });
    }

    /** The blocks of loaded chunks only: a neighbour nobody has loaded counts as full. */
    private static SafeSpot.Blocks around(World world, Input input) {
        return new SafeSpot.Blocks() {
            @Override
            public SafeSpot.Room room(int x, int y, int z) {
                Block block = at(x, y, z);
                return block == null ? SafeSpot.Room.NONE : SafeSpot.room(block.getType(), block.isPassable(),
                        block.getBlockData() instanceof Waterlogged water && water.isWaterlogged());
            }

            @Override
            public boolean solid(int x, int y, int z) {
                Block block = at(x, y, z);
                return block != null && block.isSolid() && !HOT.contains(block.getType());
            }

            @Override
            public int lowest() {
                return world.getMinHeight();
            }

            private Block at(int x, int y, int z) {
                return world.isChunkLoaded(x >> 4, z >> 4) ? world.getBlockAt(x, y, z) : null;
            }
        };
    }
}
