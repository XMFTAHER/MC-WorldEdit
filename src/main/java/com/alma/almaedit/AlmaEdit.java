package com.alma.almaedit;

import com.alma.almaedit.config.AlmaEditConfig;
import com.alma.almaedit.network.AlmaEditNetwork;
import com.alma.almaedit.selection.SelectionEvents;
import com.alma.almaedit.server.AlmaEditPermissions;
import com.mojang.logging.LogUtils;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.event.config.ModConfigEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.slf4j.Logger;

@Mod(AlmaEdit.MOD_ID)
public final class AlmaEdit {
    public static final String MOD_ID = "almaedit";
    private static final Logger LOGGER = LogUtils.getLogger();

    public AlmaEdit(IEventBus modBus, ModContainer container) {
        container.registerConfig(ModConfig.Type.COMMON, AlmaEditConfig.SPEC);
        modBus.addListener(AlmaEdit::onConfigLoaded);
        modBus.addListener(AlmaEditNetwork::onRegisterPayloads);
        NeoForge.EVENT_BUS.addListener(AlmaEditPermissions::onGatherPermissions);
        SelectionEvents.register(NeoForge.EVENT_BUS);
        LOGGER.info("AlmaEdit initialized");
    }

    private static void onConfigLoaded(ModConfigEvent.Loading event) {
        if (event.getConfig().getSpec() == AlmaEditConfig.SPEC && AlmaEditConfig.DIAGNOSTICS.getAsBoolean()) {
            LOGGER.info("AlmaEdit diagnostics enabled for {}", event.getConfig().getFileName());
        }
    }
}
