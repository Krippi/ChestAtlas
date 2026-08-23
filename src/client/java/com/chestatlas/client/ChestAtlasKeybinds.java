package com.chestatlas.client;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.resources.Identifier;
import org.lwjgl.glfw.GLFW;

public final class ChestAtlasKeybinds {
	//? if <1.21.9 {
	/*private static final String CATEGORY = "key.categories.chestatlas";
	*///?} else {
	private static final KeyMapping.Category CATEGORY =
		KeyMapping.Category.register(Identifier.fromNamespaceAndPath(ChestAtlasClient.MOD_ID, "chestatlas"));
	//?}

	public static KeyMapping openSearch;
	public static KeyMapping cancelWaypoint;
	public static KeyMapping toggleLogging;
	/**
	 * Held (not tapped) while left- or right-clicking a container to toggle it in/out of the
	 * specific-container blacklist; see {@code ContainerTrackingHandler}. Unbound by default like
	 * the other rarely-used keybinds here — deliberate holds are opt-in, not accidental.
	 */
	public static KeyMapping blacklistModifier;

	private ChestAtlasKeybinds() {
	}

	public static void register() {
		openSearch = KeyMappingHelper.registerKeyMapping(
			new KeyMapping("key.chestatlas.search", GLFW.GLFW_KEY_K, CATEGORY));
		cancelWaypoint = KeyMappingHelper.registerKeyMapping(
			new KeyMapping("key.chestatlas.cancel_waypoint", InputConstants.UNKNOWN.getValue(), CATEGORY));
		toggleLogging = KeyMappingHelper.registerKeyMapping(
			new KeyMapping("key.chestatlas.toggle_logging", InputConstants.UNKNOWN.getValue(), CATEGORY));
		blacklistModifier = KeyMappingHelper.registerKeyMapping(
			new KeyMapping("key.chestatlas.blacklist_modifier", InputConstants.UNKNOWN.getValue(), CATEGORY));
	}
}
