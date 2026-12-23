package com.chikika;

import com.mojang.brigadier.CommandDispatcher;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.minecraft.commands.CommandBuildContext;
import net.minecraft.commands.CommandPermissionLevels;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.IntegerArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

/**
 * Registers /trash and /cleaner commands.
 */
public final class CleanerCommands {
	private CleanerCommands() {
	}

	public static void register(
		CommandDispatcher<CommandSourceStack> dispatcher,
		CommandBuildContext registryAccess,
		Commands.CommandSelection environment
	) {
		dispatcher.register(Commands.literal("trash")
			.executes(context -> openTrash(context.getSource(), 1))
			.then(Commands.argument("page", IntegerArgument.integer(1))
				.executes(context -> openTrash(context.getSource(), IntegerArgument.getInteger(context, "page")))));

		dispatcher.register(Commands.literal("cleaner")
			.requires(Commands.hasPermission(CommandPermissionLevels.LEVEL_GAMEMASTERS))
			.then(Commands.literal("now")
				.executes(context -> {
					CommandSourceStack source = context.getSource();
					int cleaned = CleanerManager.runManualCleanup(source.getServer());
					source.sendSuccess(() -> Component.literal("已执行清理，清理掉落物 " + cleaned + " 个。"), true);
					return cleaned > 0 ? cleaned : 1;
				}))
			.then(Commands.literal("reload")
				.executes(context -> {
					CommandSourceStack source = context.getSource();
					CleanerManager.reloadConfig(source.getServer());
					source.sendSuccess(() -> Component.literal("Cleaner 配置已重新加载。"), true);
					return 1;
				})));
	}

	private static int openTrash(CommandSourceStack source, int page) {
		ServerPlayer player = source.getPlayer();
		if (player == null) {
			source.sendFailure(Component.literal("只有玩家可以使用 /trash 命令。"));
			return 0;
		}
		CleanerManager.openTrash(player, page);
		return 1;
	}
}
