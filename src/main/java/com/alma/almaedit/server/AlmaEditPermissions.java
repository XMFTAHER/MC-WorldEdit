package com.alma.almaedit.server;

import com.alma.almaedit.AlmaEdit;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.server.permission.PermissionAPI;
import net.neoforged.neoforge.server.permission.events.PermissionGatherEvent;
import net.neoforged.neoforge.server.permission.nodes.PermissionNode;
import net.neoforged.neoforge.server.permission.nodes.PermissionTypes;

/**
 * NeoForge PermissionAPI nodes for AlmaEdit. Defaults to OP level 2 on both integrated and dedicated servers,
 * while remaining compatible with external permission plugins.
 */
public final class AlmaEditPermissions {
    public static final PermissionNode<Boolean> EDIT_USE = new PermissionNode<>(
            AlmaEdit.MOD_ID,
            "edit.use",
            PermissionTypes.BOOLEAN,
            (player, playerUUID, context) -> player != null && player.hasPermissions(2)
    );

    private AlmaEditPermissions() {
    }

    public static void onGatherPermissions(PermissionGatherEvent.Nodes event) {
        event.addNodes(EDIT_USE);
    }

    public static boolean canUse(ServerPlayer player) {
        if (player == null) {
            return false;
        }
        try {
            return Boolean.TRUE.equals(PermissionAPI.getPermission(player, EDIT_USE));
        } catch (IllegalStateException notInitialized) {
            return player.hasPermissions(2);
        }
    }
}
