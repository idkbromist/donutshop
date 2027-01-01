package com.donutshop;

import com.donutshop.auction.AuctionConfig;
import com.donutshop.auction.AuctionManager;
import com.donutshop.auction.OrderManager;
import com.donutshop.command.HomeCommands;
import com.donutshop.command.ShopCommands;
import com.donutshop.config.ShopConfig;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.server.MinecraftServer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class DonutShopMod implements ModInitializer {
	public static final String MOD_ID = "donutshop";
	public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

	private static MinecraftServer server;

	/** The running (dedicated or integrated) server, or null when none is running. */
	public static MinecraftServer server() {
		return server;
	}

	@Override
	public void onInitialize() {
		CommandRegistrationCallback.EVENT.register(
				(dispatcher, registryAccess, environment) -> {
					ShopCommands.register(dispatcher);
					HomeCommands.register(dispatcher);
				});

		ServerLifecycleEvents.SERVER_STARTING.register(s -> server = s);
		ServerLifecycleEvents.SERVER_STARTED.register(s -> {
			server = s;
			// Loaded after data packs/tags exist so items can be classified correctly.
			ShopConfig.load();
			AuctionConfig.load();
			AuctionManager.reset();
			OrderManager.reset();
		});
		ServerTickEvents.END_SERVER_TICK.register(AuctionManager::tick);
		ServerTickEvents.END_SERVER_TICK.register(OrderManager::tick);
		ServerPlayConnectionEvents.JOIN.register(
				(handler, sender, s) -> AuctionManager.deliverNotices(handler.player, s));
		ServerLifecycleEvents.SERVER_STOPPED.register(s -> server = null);
		LOGGER.info("Donut Shop loaded.");
	}
}
