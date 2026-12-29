package dev.universaladmin.coreprotect.rollback;

import java.util.Map;
import java.util.Set;

/**
 * What is in the world right now at the places a preview is about. The log
 * cannot say it: it is not asked what somebody has put into a chest.
 *
 * @param loaded     the chunks that are loaded - nobody looks into the others
 * @param filled     the containers in these that are not empty, and what kind of block they are
 * @param containers which of the kinds of blocks in the log can hold items
 */
public record Site(Set<Preview.Chunk> loaded, Map<Preview.Block, String> filled, Set<String> containers) {
}
