package com.chestatlas.client;

import com.chestatlas.client.event.BlockChangeHandler;
import com.chestatlas.client.event.ContainerTrackingHandler;
import com.chestatlas.client.gui.SearchScreen;
import com.chestatlas.client.render.WaypointBeamRenderer;
import com.chestatlas.client.render.WaypointHudOverlay;
import com.chestatlas.config.ChestAtlasConfig;
import com.chestatlas.data.ContainerIndex;
import com.chestatlas.data.IndexStorage;
import com.chestatlas.waypoint.WaypointManager;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
//? if <26.1 {
/*import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
*///?} else {
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
//?}
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

public class ChestAtlasClient implements ClientModInitializer {
	public static final String MOD_ID = "chestatlas";
	public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);
	/** The mod's config folder was named this before the ChestRadar -> ChestAtlas rename. */
	private static final String LEGACY_CONFIG_FOLDER_NAME = "chestradar";

	public static ChestAtlasConfig config;
	public static IndexStorage storage;
	public static ContainerIndex containerIndex = new ContainerIndex();
	public static WaypointManager waypointManager = new WaypointManager();
	/** Guards against opening a second SearchScreen while one is already mid-lifecycle (crashes the GUI render pipeline). */
	public static volatile boolean searchScreenOpen = false;
	/** While false, opened containers are neither scanned nor stored — lets players open chests without logging them. */
	public static volatile boolean loggingEnabled = true;

	@Override
	public void onInitializeClient() {
		Path configDir = FabricLoader.getInstance().getConfigDir();
		migrateLegacyConfigFolder(configDir);
		config = ChestAtlasConfig.load(configDir);
		storage = new IndexStorage(configDir);

		ChestAtlasKeybinds.register();
		ContainerTrackingHandler.register();
		BlockChangeHandler.register();

		//? if <26.1 {
		/*HudRenderCallback.EVENT.register(new WaypointHudOverlay(waypointManager)::render);
		*///?} else {
		HudElementRegistry.addLast(Identifier.fromNamespaceAndPath(MOD_ID, "waypoint_hud"),
			new WaypointHudOverlay(waypointManager));
		//?}
		new WaypointBeamRenderer(waypointManager).register();

		ClientPlayConnectionEvents.JOIN.register((handler, sender, client) ->
			containerIndex = storage.load(resolveWorldContext(client)));

		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
			storage.flushNow(containerIndex);
			containerIndex = new ContainerIndex();
			waypointManager.clear();
		});

		ClientTickEvents.END_CLIENT_TICK.register(this::onClientTick);

		LOGGER.info("ChestAtlas initialized");
	}

	private void onClientTick(Minecraft client) {
		while (ChestAtlasKeybinds.openSearch.consumeClick()) {
			// setScreenAndShow renders a frame synchronously to avoid a flicker frame; calling it
			// directly from a tick callback re-enters the GUI render pipeline mid-frame and trips
			// GuiRenderState's "blur once per frame" guard. Defer to the next safe point instead.
			// Also guard against opening a second instance while one is already open, which trips
			// the same guard even when deferred.
			if (!searchScreenOpen) {
				LOGGER.info("Opening SearchScreen (guard was clear)");
				searchScreenOpen = true;
				client.execute(() -> client.setScreenAndShow(new SearchScreen()));
			} else {
				LOGGER.info("Blocked duplicate SearchScreen open attempt (guard already set)");
			}
		}
		while (ChestAtlasKeybinds.cancelWaypoint.consumeClick()) {
			waypointManager.clear();
		}
		while (ChestAtlasKeybinds.toggleLogging.consumeClick()) {
			loggingEnabled = !loggingEnabled;
			if (client.player != null) {
				Component message = Component.translatable(
					loggingEnabled ? "chestatlas.message.logging_enabled" : "chestatlas.message.logging_disabled");
				//? if <26.1 {
				/*client.player.displayClientMessage(message, true);
				*///?} else
				client.player.sendOverlayMessage(message);
			}
		}
		if (client.player != null && config.autoClearWaypointOnArrival) {
			String dimension = client.player.level().dimension().identifier().toString();
			String targetDimension = waypointManager.dimension();
			int targetX = waypointManager.blockX();
			int targetY = waypointManager.blockY();
			int targetZ = waypointManager.blockZ();
			boolean arrived = waypointManager.maybeAutoClearOnArrival(dimension, client.player.getX(), client.player.getY(), client.player.getZ());
			if (arrived) {
				ContainerTrackingHandler.validateStillExists(client.level, targetDimension, targetX, targetY, targetZ);
			}
		}
	}

	/**
	 * One-time upgrade path for players who used the mod before the ChestRadar -> ChestAtlas
	 * rename: their config and per-world container indexes live under the old {@code chestradar}
	 * folder name. Renaming that folder to {@code chestatlas} in place preserves everything
	 * (settings, blacklists, every remembered container) instead of silently starting fresh.
	 * Skipped if the new folder already exists, so it never overwrites anything.
	 */
	private static void migrateLegacyConfigFolder(Path configDir) {
		Path legacyDir = configDir.resolve(LEGACY_CONFIG_FOLDER_NAME);
		Path currentDir = configDir.resolve(MOD_ID);
		if (Files.isDirectory(legacyDir) && !Files.exists(currentDir)) {
			try {
				Files.move(legacyDir, currentDir);
				LOGGER.info("Migrated config folder '{}' -> '{}'", LEGACY_CONFIG_FOLDER_NAME, MOD_ID);
			} catch (IOException e) {
				LOGGER.warn("Failed to migrate legacy '{}' config folder", LEGACY_CONFIG_FOLDER_NAME, e);
			}
		}
	}

	/**
	 * Singleplayer worlds are keyed by level name, multiplayer by server address — a documented
	 * limitation is that renaming a save or changing a server's address starts fresh data.
	 */
	private static String resolveWorldContext(Minecraft client) {
		IntegratedServer integrated = client.getSingleplayerServer();
		if (integrated != null) {
			return "sp_" + integrated.getWorldData().getLevelName();
		}
		ServerData server = client.getCurrentServer();
		if (server != null) {
			return "mp_" + server.ip;
		}
		return "unknown_world";
	}
}
