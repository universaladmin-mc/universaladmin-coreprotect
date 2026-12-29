package dev.universaladmin.coreprotect.gui;

import dev.universaladmin.core.PlayerRef;
import dev.universaladmin.coreprotect.CoreProtectPermissions;
import dev.universaladmin.coreprotect.log.LogState;
import dev.universaladmin.gui.GuiClickContext;
import dev.universaladmin.gui.GuiItem;
import dev.universaladmin.gui.PlayerMenuEntry;
import dev.universaladmin.gui.PlayerMenuGroup;
import dev.universaladmin.permission.PermissionNode;
import java.util.List;
import org.bukkit.Material;
import org.bukkit.entity.Player;

/** "What did they do?" on a player's profile and on a report about them. */
public final class ProfileEntry implements PlayerMenuEntry {

    private final Desk desk;

    public ProfileEntry(Desk desk) {
        this.desk = desk;
    }

    @Override
    public String id() {
        return "coreprotect:changes";
    }

    @Override
    public PlayerMenuGroup group() {
        return PlayerMenuGroup.VIEW;
    }

    @Override
    public int order() {
        return 50;
    }

    @Override
    public PermissionNode permission() {
        return CoreProtectPermissions.LOOKUP;
    }

    @Override
    public GuiItem icon(Player viewer, PlayerRef target) {
        GuiItem item = GuiItem.of(Material.IRON_PICKAXE, desk.texts().text("coreprotect.profile.name"),
                List.of(desk.texts().text("coreprotect.profile.hint")));
        LogState state = desk.log().state();
        return state == LogState.READY ? item : item.unavailable(desk.texts().state(state, desk.log().version()));
    }

    @Override
    public void onClick(GuiClickContext context, PlayerRef target) {
        if (desk.log().state() == LogState.READY) {
            context.open(ChangesPage.of(desk, context.viewer(), target, HomePage.FIRST_SPAN));
        }
    }
}
