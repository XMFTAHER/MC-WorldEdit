package com.alma.almaedit.selection;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.context.CommandContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;

final class SelectionCommands {
    private SelectionCommands() {
    }

    static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("/wand").executes(SelectionCommands::giveWand));
        dispatcher.register(Commands.literal("/pos1").executes(context -> setPosition(context, true)));
        dispatcher.register(Commands.literal("/pos2").executes(context -> setPosition(context, false)));
    }

    private static int giveWand(CommandContext<CommandSourceStack> context) {
        CommandSourceStack source = context.getSource();
        ServerPlayer player = requirePermittedPlayer(source);
        if (player == null) {
            return 0;
        }
        var inventory = player.getInventory();
        int slot = SelectionWand.findWand(inventory);
        if (slot >= 0) {
            Component location = slot == Inventory.SLOT_OFFHAND
                    ? Component.translatable("command.almaedit.wand.offhand")
                    : Component.translatable("command.almaedit.wand.slot", slot + 1);
            source.sendFailure(Component.translatable("command.almaedit.wand.already_have", location));
            return 0;
        }
        return switch (SelectionWand.giveWand(player)) {
            case GIVEN -> {
                source.sendSuccess(() -> Component.translatable("command.almaedit.wand.given"), false);
                yield 1;
            }
            case INVENTORY_FULL -> {
                source.sendFailure(Component.translatable("command.almaedit.wand.inventory_full"));
                yield 0;
            }
        };
    }

    private static int setPosition(CommandContext<CommandSourceStack> context, boolean first) {
        CommandSourceStack source = context.getSource();
        ServerPlayer player = requirePermittedPlayer(source);
        if (player == null) {
            return 0;
        }
        SelectionEvents.selectCorner(player, player.blockPosition(), first,
                message -> source.sendSuccess(() -> message, false));
        return 1;
    }

    private static ServerPlayer requirePermittedPlayer(CommandSourceStack source) {
        ServerPlayer player = source.getPlayer();
        if (player == null) {
            source.sendFailure(Component.translatable("command.almaedit.player_only"));
            return null;
        }
        if (!SelectionEvents.hasSelectionPermission(player)) {
            source.sendFailure(SelectionEvents.noPermissionMessage());
            return null;
        }
        return player;
    }
}
