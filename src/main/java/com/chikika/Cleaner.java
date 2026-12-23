package com.chikika;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.resources.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class Cleaner implements ModInitializer {
	public static final String MOD_ID = "cleaner";
	public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

	@Override
	public void onInitialize() {
		ServerLifecycleEvents.SERVER_STARTED.register(CleanerManager::onServerStarted);
		ServerLifecycleEvents.SERVER_STOPPED.register(CleanerManager::onServerStopped);
		ServerTickEvents.END_SERVER_TICK.register(CleanerManager::onServerTick);
		CommandRegistrationCallback.EVENT.register(CleanerCommands::register);
	}

	public static Identifier id(String path) {
		return Identifier.fromNamespaceAndPath(MOD_ID, path);
	}
}
