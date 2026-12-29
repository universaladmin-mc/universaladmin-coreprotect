package dev.universaladmin.coreprotect.log;

/** The parts of the block log that are read one by one, each newest first. */
public enum ChangeSource {
    BLOCKS,
    OPENED,
    ITEMS,
    KILLS
}
