package com.chestatlas.client.render;

import com.chestatlas.client.ChestAtlasClient;
import com.chestatlas.waypoint.WaypointManager;
//? if <26.1 {
/*import net.minecraft.client.gui.GuiGraphics;
*///?} else {
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElement;
import net.minecraft.client.gui.GuiGraphicsExtractor;
//?}
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;

/** Top-right HUD label: direction arrow, live distance, and target label for the active waypoint. */
//? if <26.1 {
/*public final class WaypointHudOverlay {
*///?} else {
public final class WaypointHudOverlay implements HudElement {
//?}
	private static final String[] ARROWS = {"↑", "↗", "→", "↘", "↓", "↙", "←", "↖"};
	private static final int WHITE = 0xFFFFFFFF;
	private static final int GRAY = 0xFFAAAAAA;
	private static final int YELLOW = 0xFFFFFF55;
	private static final int PANEL_BG = 0x90000000;

	private final WaypointManager waypointManager;

	public WaypointHudOverlay(WaypointManager waypointManager) {
		this.waypointManager = waypointManager;
	}

	//? if <26.1 {
	/*public void render(GuiGraphicsExtractor graphics, DeltaTracker deltaTracker) {
	*///?} else {
	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, DeltaTracker deltaTracker) {
	//?}
		if (!ChestAtlasClient.config.showWaypointHud || !waypointManager.isActive()) {
			return;
		}
		Minecraft client = Minecraft.getInstance();
		Player player = client.player;
		if (player == null) {
			return;
		}

		int panelWidth = 170;
		int x = graphics.guiWidth() - panelWidth - 6;
		int y = 10;
		graphics.fill(x - 4, y - 4, x + panelWidth, y + 46, PANEL_BG);

		String currentDimension = player.level().dimension().identifier().toString();
		if (!waypointManager.isSameDimension(currentDimension)) {
			graphics.text(client.font, waypointManager.label(), x, y, WHITE);
			graphics.text(client.font, waypointManager.containerTypeLabel(), x, y + 12, GRAY);
			graphics.text(client.font, dimensionDisplayName(waypointManager.dimension()), x, y + 24, YELLOW);
			return;
		}

		double px = player.getX(), py = player.getY(), pz = player.getZ();
		double distance = waypointManager.distanceTo(px, py, pz);
		double dx = waypointManager.x() - px;
		double dz = waypointManager.z() - pz;
		double targetYaw = Math.toDegrees(Math.atan2(-dx, dz));
		double relative = ((targetYaw - player.getYRot()) % 360 + 360) % 360;
		String arrow = ARROWS[(int) Math.round(relative / 45.0) % 8];

		graphics.text(client.font, arrow + " " + waypointManager.label(), x, y, WHITE);
		graphics.text(client.font, waypointManager.containerTypeLabel(), x, y + 12, GRAY);
		graphics.text(client.font, Math.round(distance) + "m", x, y + 24, WHITE);
	}

	/**
	 * Localized name of the waypoint's target dimension (e.g. "Nether"), so the HUD tells the
	 * player which dimension they need to travel to instead of just a generic "different
	 * dimension" note. Modded dimensions (no translation on file) fall back to a readable form of
	 * their path, the same way {@code SearchScreen#shortContainerName} formats unfamiliar ids.
	 */
	private static Component dimensionDisplayName(String dimension) {
		String key = switch (dimension) {
			case "minecraft:overworld" -> "chestatlas.dimension.overworld";
			case "minecraft:the_nether" -> "chestatlas.dimension.nether";
			case "minecraft:the_end" -> "chestatlas.dimension.end";
			case "ender_chest" -> "chestatlas.dimension.ender_chest";
			default -> null;
		};
		if (key != null) {
			return Component.translatable(key);
		}
		int colon = dimension.indexOf(':');
		String path = colon >= 0 ? dimension.substring(colon + 1) : dimension;
		return Component.literal(path.replace('_', ' '));
	}
}
