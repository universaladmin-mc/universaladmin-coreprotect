package dev.universaladmin.coreprotect.log;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Puts together what belongs together: the same person, the same thing, the same minute, the same place. */
public final class ChangeGroups {

    /** Somebody who digs a tunnel gets far in a minute; somebody who teleports gets further. */
    static final int SAME_PLACE = 32;

    private ChangeGroups() {
    }

    /** @param changes newest first */
    public static List<ChangeGroup> of(List<Change> changes) {
        List<ChangeGroup> groups = new ArrayList<>();
        Map<Key, List<Integer>> places = new HashMap<>();
        for (Change change : changes) {
            List<Integer> candidates = places.computeIfAbsent(Key.of(change), ignored -> new ArrayList<>(1));
            int found = -1;
            for (int index : candidates) {
                if (near(groups.get(index).newest(), change)) {
                    found = index;
                    break;
                }
            }
            if (found >= 0) {
                groups.set(found, groups.get(found).with(change));
            } else {
                candidates.add(groups.size());
                groups.add(ChangeGroup.of(change));
            }
        }
        return groups;
    }

    private static boolean near(Change one, Change other) {
        if (one.kind().inContainer()) {
            // Two chests side by side are two chests.
            return one.x() == other.x() && one.y() == other.y() && one.z() == other.z();
        }
        return Math.abs((long) one.x() - other.x()) <= SAME_PLACE && Math.abs((long) one.y() - other.y()) <= SAME_PLACE
                && Math.abs((long) one.z() - other.z()) <= SAME_PLACE;
    }

    private record Key(long minute, String who, ChangeKind kind, String what, String world) {

        static Key of(Change change) {
            return new Key(Math.floorDiv(change.time(), 60L), change.who(), change.kind(), change.what(), change.world());
        }
    }
}
