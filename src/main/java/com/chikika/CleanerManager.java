package com.chikika;

import com.chikika.config.CleanerConfig;
import com.chikika.trash.TrashContainer;
import com.chikika.trash.TrashData;
import com.chikika.trash.TrashMenu;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Runtime state and periodic cleanup logic for the public trash.
 */
public final class CleanerManager {
	private static final int TICKS_PER_SECOND = 20;
	// Finish a couple of ticks before vanilla's 6000-tick item despawn so drops from the
	// start of the cycle cannot be discarded by vanilla just before our cleanup runs.
	private static final long CLEANUP_SAFETY_MARGIN_TICKS = 2;

	private static MinecraftServer server;
	private static CleanerConfig config;
	private static TrashData trash;
	private static Path configPath;
	private static long ticksSinceCleanup;
	private static boolean warningSent;

	private CleanerManager() {
	}

	public static void onServerStarted(MinecraftServer startedServer) {
		server = startedServer;
		configPath = startedServer.getServerDirectory().resolve("config").resolve("cleaner.json");
		config = CleanerConfig.load(configPath);
		trash = startedServer.overworld().getDataStorage().computeIfAbsent(TrashData.TYPE);
		ticksSinceCleanup = 0;
		warningSent = false;
		logConfigLoaded();
	}

	public static void onServerStopped(MinecraftServer stoppedServer) {
		if (server == stoppedServer) {
			server = null;
			config = null;
			trash = null;
			configPath = null;
			ticksSinceCleanup = 0;
			warningSent = false;
		}
	}

	public static boolean isReady() {
		return server != null && config != null && trash != null;
	}

	public static CleanerConfig getConfig() {
		return config;
	}

	public static TrashData getTrash() {
		return trash;
	}

	public static void reloadConfig(MinecraftServer currentServer) {
		if (currentServer == null) {
			return;
		}

		server = currentServer;
		configPath = currentServer.getServerDirectory().resolve("config").resolve("cleaner.json");
		config = CleanerConfig.load(configPath);
		ticksSinceCleanup = 0;
		warningSent = false;
		logConfigLoaded();
	}

	private static void logConfigLoaded() {
		if (config != null) {
			Cleaner.LOGGER.info(
				"Cleaner config loaded: enabled={}, interval_seconds={}, warning_seconds={}, skip_named_items={}",
				config.enabled, config.intervalSeconds, config.warningSeconds, config.skipNamedItems
			);
		}
	}

	public static void onServerTick(MinecraftServer tickingServer) {
		if (!isReady() || tickingServer != server) {
			return;
		}
		if (!config.enabled || tickingServer.isPaused()) {
			return;
		}

		long intervalTicks = (long) config.intervalSeconds * TICKS_PER_SECOND;
		long cleanupAt = Math.max(1L, intervalTicks - CLEANUP_SAFETY_MARGIN_TICKS);
		long warningTicks = (long) config.warningSeconds * TICKS_PER_SECOND;

		ticksSinceCleanup++;

		if (warningTicks > 0 && !warningSent && ticksSinceCleanup >= Math.max(0L, cleanupAt - warningTicks)) {
			warningSent = true;
			if (hasItemsToClean(tickingServer)) {
				long remainingTicks = Math.max(0L, cleanupAt - ticksSinceCleanup);
				long remainingSeconds = Math.max(1L, (remainingTicks + TICKS_PER_SECOND - 1) / TICKS_PER_SECOND);
				broadcast(tickingServer, ChatFormatting.YELLOW, "cleaner.warning", remainingSeconds);
			}
		}

		if (ticksSinceCleanup >= cleanupAt) {
			performCleanup(tickingServer);
			ticksSinceCleanup = 0;
			warningSent = false;
		}
	}

	public static int runManualCleanup(MinecraftServer currentServer) {
		ticksSinceCleanup = 0;
		warningSent = false;
		return performCleanup(currentServer);
	}

	public static int performCleanup(MinecraftServer currentServer) {
		if (!isReady() || currentServer == null) {
			return 0;
		}

		boolean oldTrashHadItems = !trash.isEmpty();

		List<ServerPlayer> closedPlayers = new ArrayList<>();
		for (ServerPlayer player : currentServer.getPlayerList().getPlayers()) {
			if (player.containerMenu instanceof TrashMenu) {
				player.closeContainer();
				closedPlayers.add(player);
			}
		}

		// Clear the previous round before collecting the new drops.
		trash.clear();

		List<ItemStack> collected = new ArrayList<>();
		int cleanedEntities = 0;

		for (ServerLevel level : currentServer.getAllLevels()) {
			List<ItemEntity> itemEntities = new ArrayList<>();
			for (Entity entity : level.getAllEntities()) {
				if (entity instanceof ItemEntity itemEntity && !itemEntity.isRemoved()) {
					itemEntities.add(itemEntity);
				}
			}

			for (ItemEntity itemEntity : itemEntities) {
				ItemStack stack = itemEntity.getItem();
				if (stack.isEmpty()) {
					itemEntity.discard();
					continue;
				}
				if (config.skipNamedItems && stack.getCustomName() != null) {
					continue;
				}

				ItemStack copy = stack.copy();
				itemEntity.discard();
				collected.add(copy);
				cleanedEntities++;
			}
		}

		List<ItemStack> merged = mergeStacks(collected);
		trash.replaceWith(merged);
		saveTrashNow();

		for (ServerPlayer player : closedPlayers) {
			player.sendSystemMessage(CleanerTranslations.component(player, "cleaner.trash_refreshed").withStyle(ChatFormatting.YELLOW));
		}

		if (oldTrashHadItems || cleanedEntities > 0) {
			if (cleanedEntities > 0) {
				broadcast(currentServer, ChatFormatting.GREEN, "cleaner.cleanup_finished_with_items", cleanedEntities, merged.size());
			} else {
				broadcast(currentServer, ChatFormatting.GREEN, "cleaner.cleanup_cleared_previous");
			}
			Cleaner.LOGGER.info(
				"Cleanup finished: cleaned_entities={}, stored_stacks={}, cleared_previous_trash={}",
				cleanedEntities, merged.size(), oldTrashHadItems
			);
		}

		return cleanedEntities;
	}

	public static void openTrash(ServerPlayer player, int requestedPage) {
		if (!isReady()) {
			player.sendSystemMessage(CleanerTranslations.component(player, "cleaner.not_ready").withStyle(ChatFormatting.RED));
			return;
		}

		int pageCount = trash.getPageCount();
		int page = Math.max(1, Math.min(requestedPage, pageCount));
		TrashContainer container = new TrashContainer(trash, page - 1, CleanerManager::saveTrashNow);
		Component title = CleanerTranslations.component(player, "cleaner.trash.title", page, pageCount);

		player.openMenu(new SimpleMenuProvider(
			(containerId, inventory, menuPlayer) -> new TrashMenu(containerId, inventory, container),
			title
		));
	}

	public static void saveTrashNow() {
		if (server == null) {
			return;
		}
		try {
			server.overworld().getDataStorage().scheduleSave().join();
		} catch (RuntimeException e) {
			Cleaner.LOGGER.warn("Could not save public trash", e);
		}
	}

	private static boolean hasItemsToClean(MinecraftServer currentServer) {
		if (!trash.isEmpty()) {
			return true;
		}

		for (ServerLevel level : currentServer.getAllLevels()) {
			for (Entity entity : level.getAllEntities()) {
				if (entity instanceof ItemEntity itemEntity && !itemEntity.isRemoved()) {
					ItemStack stack = itemEntity.getItem();
					if (stack.isEmpty()) {
						continue;
					}
					if (config.skipNamedItems && stack.getCustomName() != null) {
						continue;
					}
					return true;
				}
			}
		}
		return false;
	}

	private static List<ItemStack> mergeStacks(List<ItemStack> stacks) {
		List<ItemStack> result = new ArrayList<>();

		for (ItemStack source : stacks) {
			if (source.isEmpty()) {
				continue;
			}

			for (ItemStack existing : result) {
				if (source.isEmpty()) {
					break;
				}
				int maxSize = existing.getMaxStackSize();
				if (existing.getCount() < maxSize && ItemStack.isSameItemSameComponents(existing, source)) {
					int move = Math.min(source.getCount(), maxSize - existing.getCount());
					existing.grow(move);
					source.shrink(move);
				}
			}

			while (!source.isEmpty()) {
				int maxSize = Math.max(1, source.getMaxStackSize());
				int take = Math.min(source.getCount(), maxSize);
				result.add(source.copyWithCount(take));
				source.shrink(take);
			}
		}

		return result;
	}

	private static void broadcast(MinecraftServer currentServer, ChatFormatting color, String key, Object... args) {
		for (ServerPlayer player : currentServer.getPlayerList().getPlayers()) {
			player.sendSystemMessage(CleanerTranslations.component(player, key, args).withStyle(color));
		}
	}
}
