package com.chikika;

import com.mojang.brigadier.CommandDispatcher;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.minecraft.commands.CommandBuildContext;
import net.minecraft.commands.CommandPermissionLevels;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.IntegerArgument;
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
					source.sendSuccess(() -> CleanerTranslations.component(source.getPlayer(), "cleaner.command.now.success", cleaned), true);
					return cleaned > 0 ? cleaned : 1;
				}))
			.then(Commands.literal("reload")
				.executes(context -> {
					CommandSourceStack source = context.getSource();
					CleanerManager.reloadConfig(source.getServer());
					source.sendSuccess(() -> CleanerTranslations.component(source.getPlayer(), "cleaner.command.reload.success"), true);
					return 1;
				})));
	}

	private static int openTrash(CommandSourceStack source, int page) {
		ServerPlayer player = source.getPlayer();
		if (player == null) {
			source.sendFailure(CleanerTranslations.component(null, "cleaner.command.player_only"));
			return 0;
		}
		CleanerManager.openTrash(player, page);
		return 1;
	}
}
