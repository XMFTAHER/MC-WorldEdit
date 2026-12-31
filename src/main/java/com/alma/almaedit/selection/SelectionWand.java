package com.alma.almaedit.selection;

import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;

public final class SelectionWand {
    private static final String WAND_TAG_KEY = "almaedit_selection_wand";

    enum GiveResult {
        GIVEN,
        INVENTORY_FULL
    }

    private SelectionWand() {
    }

    private static ItemStack createWand() {
        ItemStack stack = new ItemStack(Items.WOODEN_AXE);
        CustomData.update(DataComponents.CUSTOM_DATA, stack, tag -> tag.putBoolean(WAND_TAG_KEY, true));
        stack.set(DataComponents.CUSTOM_NAME, Component.translatable("item.almaedit.selection_wand"));
        return stack;
    }

    public static boolean isWand(ItemStack stack) {
        if (stack == null || stack.isEmpty() || !stack.is(Items.WOODEN_AXE)) {
            return false;
        }
        CustomData customData = stack.get(DataComponents.CUSTOM_DATA);
        return customData != null
                && customData.contains(WAND_TAG_KEY)
                && customData.copyTag().getBoolean(WAND_TAG_KEY);
    }

    static int findWand(Inventory inventory) {
        for (int slot = 0; slot < Inventory.INVENTORY_SIZE; slot++) {
            if (isWand(inventory.getItem(slot))) {
                return slot;
            }
        }
        return isWand(inventory.getItem(Inventory.SLOT_OFFHAND)) ? Inventory.SLOT_OFFHAND : -1;
    }

    static GiveResult giveWand(ServerPlayer player) {
        Inventory inventory = player.getInventory();
        if (inventory.getFreeSlot() == -1) {
            return GiveResult.INVENTORY_FULL;
        }
        ItemStack wand = createWand();
        if (!inventory.add(wand)) {
            return GiveResult.INVENTORY_FULL;
        }
        player.inventoryMenu.broadcastChanges();
        return GiveResult.GIVEN;
    }
}
