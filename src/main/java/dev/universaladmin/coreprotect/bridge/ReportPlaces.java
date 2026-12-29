package dev.universaladmin.coreprotect.bridge;

import dev.universaladmin.core.UniversalAdmin;
import dev.universaladmin.modules.reports.Report;
import dev.universaladmin.modules.reports.ReportService;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * Where the reports about somebody were made. The Reports module publishes
 * its service for other modules, but it is not part of the extension API: if
 * it is missing or has changed, there is simply no button.
 */
public final class ReportPlaces {

    /** How many reports about one player are looked at, newest first. */
    private static final int LATEST = 100;

    /**
     * @param report its number
     * @param world  {@code null} if the report has no place
     * @param server {@code null} without network mode
     * @param at     when it was made, in seconds since 1970
     */
    public record Place(long report, String reason, String world, int x, int y, int z, String server, long at) {
    }

    private final UniversalAdmin platform;

    public ReportPlaces(UniversalAdmin platform) {
        this.platform = platform;
    }

    public boolean available() {
        try {
            return service().isPresent();
        } catch (LinkageError changed) {
            return false;
        }
    }

    /** Asks the database on a background thread. */
    public CompletableFuture<List<Place>> about(UUID player) {
        try {
            return service().map(reports -> reports.about(player, LATEST).thenApply(found -> found.stream().map(ReportPlaces::place).toList()))
                    .orElseGet(() -> CompletableFuture.completedFuture(List.of()));
        } catch (LinkageError changed) {
            return CompletableFuture.completedFuture(List.of());
        }
    }

    private Optional<ReportService> service() {
        return platform.services().get(ReportService.class);
    }

    private static Place place(Report report) {
        boolean has = report.hasLocation();
        return new Place(report.id(), report.reason(), has ? report.world() : null, has ? block(report.x()) : 0, has ? block(report.y()) : 0,
                has ? block(report.z()) : 0, report.server(), report.createdAt().getEpochSecond());
    }

    private static int block(double coordinate) {
        return (int) Math.floor(coordinate);
    }
}
