package dev.universaladmin.coreprotect.rollback;

import java.util.Map;
import java.util.Set;

/**
 * What is in the world right now at the places a preview is about. The log
 * cannot say it: nobody asks it before putting something into a chest.
 *
 * @param loaded   the chunks somebody has looked into - not into those that are not loaded
 * @param contents what is in something there
 * @param entities how many armor stands, or frames and paintings, are in one spot: more than one fits
 * @param holders  which kinds in the log can have something in them, and what becomes of it
 */
public record Site(Set<Preview.Chunk> loaded, Map<Place, Content> contents, Map<Place, Integer> entities,
        Map<String, Content.Keeping> holders) {
}
