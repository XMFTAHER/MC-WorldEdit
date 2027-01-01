package com.alma.almaedit.server;

import com.alma.almaedit.config.AlmaEditConfig;
import com.mojang.logging.LogUtils;
import net.minecraft.server.level.ServerPlayer;
import org.slf4j.Logger;

/**
 * Structured server-side audit logging for world modifications performed via AlmaEdit.
 */
public final class AlmaEditAudit {
    private static final Logger LOGGER = LogUtils.getLogger();

    private AlmaEditAudit() {
    }

    public static void logEdit(ServerPlayer player, String operation, String rangeSummary, int changedBlocks) {
        if (!AlmaEditConfig.auditLog() || player == null) {
            return;
        }
        String dim = player.serverLevel().dimension().location().toString();
        LOGGER.info("[AlmaEdit Audit] player={}({}) dim={} op={} range={} changed={}",
                player.getGameProfile().getName(),
                player.getUUID(),
                dim,
                operation,
                rangeSummary,
                changedBlocks);
    }
}
