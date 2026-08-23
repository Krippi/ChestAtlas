package com.chestatlas.client.gui;

import com.chestatlas.client.ChestAtlasClient;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** Minimal hand-rolled options screen; toggles persist immediately via {@link com.chestatlas.config.ChestAtlasConfig#save()}. */
public final class ConfigScreen extends Screen {
	private Button enderChestButton;
	private Button autoClearButton;
	private Button otherDimButton;
	private Button dimIconButton;
	private Button waypointHudButton;
	private boolean confirmingClear = false;

	public ConfigScreen() {
		super(Component.translatable("chestatlas.config.title"));
	}

	@Override
	protected void init() {
		int centerX = this.width / 2;
		int y = this.height / 2 - 140;

		enderChestButton = Button.builder(trackEnderChestsLabel(), b -> {
			ChestAtlasClient.config.trackEnderChests = !ChestAtlasClient.config.trackEnderChests;
			ChestAtlasClient.config.save();
			b.setMessage(trackEnderChestsLabel());
		}).pos(centerX - 100, y).size(200, 20).build();

		autoClearButton = Button.builder(autoClearLabel(), b -> {
			ChestAtlasClient.config.autoClearWaypointOnArrival = !ChestAtlasClient.config.autoClearWaypointOnArrival;
			ChestAtlasClient.config.save();
			b.setMessage(autoClearLabel());
		}).pos(centerX - 100, y + 24).size(200, 20).build();

		otherDimButton = Button.builder(otherDimLabel(), b -> {
			ChestAtlasClient.config.showOtherDimensionResults = !ChestAtlasClient.config.showOtherDimensionResults;
			ChestAtlasClient.config.save();
			b.setMessage(otherDimLabel());
		}).pos(centerX - 100, y + 48).size(200, 20).build();

		dimIconButton = Button.builder(dimIconLabel(), b -> {
			ChestAtlasClient.config.alwaysShowDimensionIcon = !ChestAtlasClient.config.alwaysShowDimensionIcon;
			ChestAtlasClient.config.save();
			b.setMessage(dimIconLabel());
		}).pos(centerX - 100, y + 72).size(200, 20).build();

		waypointHudButton = Button.builder(waypointHudLabel(), b -> {
			ChestAtlasClient.config.showWaypointHud = !ChestAtlasClient.config.showWaypointHud;
			ChestAtlasClient.config.save();
			b.setMessage(waypointHudLabel());
		}).pos(centerX - 100, y + 96).size(200, 20).build();

		Button itemBlacklistButton = Button.builder(Component.translatable("chestatlas.config.item_blacklist"),
			b -> this.minecraft.setScreenAndShow(new BlacklistScreen(BlacklistScreen.Mode.ITEMS)))
			.pos(centerX - 100, y + 132).size(200, 20).build();

		Button containerTypeBlacklistButton = Button.builder(Component.translatable("chestatlas.config.container_type_blacklist"),
			b -> this.minecraft.setScreenAndShow(new BlacklistScreen(BlacklistScreen.Mode.CONTAINER_TYPES)))
			.pos(centerX - 100, y + 156).size(200, 20).build();

		Button containerBlacklistButton = Button.builder(Component.translatable("chestatlas.config.container_blacklist"),
			b -> this.minecraft.setScreenAndShow(new ContainerBlacklistScreen()))
			.pos(centerX - 100, y + 180).size(200, 20).build();

		Button clearButton = Button.builder(Component.translatable("chestatlas.config.clear_index"), b -> {
			if (confirmingClear) {
				ChestAtlasClient.containerIndex.clear();
				ChestAtlasClient.storage.flushNow(ChestAtlasClient.containerIndex);
				confirmingClear = false;
				b.setMessage(Component.translatable("chestatlas.config.clear_index"));
			} else {
				confirmingClear = true;
				b.setMessage(Component.translatable("chestatlas.config.clear_index_confirm"));
			}
		}).pos(centerX - 100, y + 216).size(200, 20).build();

		Button doneButton = Button.builder(Component.translatable("chestatlas.config.done"), b -> this.onClose())
			.pos(centerX - 100, y + 248).size(200, 20).build();

		this.addRenderableWidget(enderChestButton);
		this.addRenderableWidget(autoClearButton);
		this.addRenderableWidget(otherDimButton);
		this.addRenderableWidget(dimIconButton);
		this.addRenderableWidget(waypointHudButton);
		this.addRenderableWidget(itemBlacklistButton);
		this.addRenderableWidget(containerTypeBlacklistButton);
		this.addRenderableWidget(containerBlacklistButton);
		this.addRenderableWidget(clearButton);
		this.addRenderableWidget(doneButton);
	}

	private static Component onOff(boolean value) {
		return Component.translatable(value ? "chestatlas.generic.on" : "chestatlas.generic.off");
	}

	private static Component toggleLabel(String labelKey, boolean value) {
		return Component.translatable(labelKey).append(": ").append(onOff(value));
	}

	private static Component trackEnderChestsLabel() {
		return toggleLabel("chestatlas.config.track_ender_chests", ChestAtlasClient.config.trackEnderChests);
	}

	private static Component autoClearLabel() {
		return toggleLabel("chestatlas.config.auto_clear_waypoint", ChestAtlasClient.config.autoClearWaypointOnArrival);
	}

	private static Component otherDimLabel() {
		return toggleLabel("chestatlas.config.show_other_dimension", ChestAtlasClient.config.showOtherDimensionResults);
	}

	private static Component dimIconLabel() {
		return toggleLabel("chestatlas.config.always_show_dimension_icon", ChestAtlasClient.config.alwaysShowDimensionIcon);
	}

	private static Component waypointHudLabel() {
		return toggleLabel("chestatlas.config.show_waypoint_hud", ChestAtlasClient.config.showWaypointHud);
	}

	//? if <26.1 {
	/*@Override
	public void render(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
	*///?} else {
	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
	//?}
		// See SearchScreen for why this avoids extractBackground()'s blur path.
		graphics.fill(0, 0, this.width, this.height, 0xC0101010);
		//? if <26.1 {
		/*super.render(graphics, mouseX, mouseY, delta);
		*///?} else
		super.extractRenderState(graphics, mouseX, mouseY, delta);
		graphics.centeredText(this.font, Component.translatable("chestatlas.config.title"), this.width / 2, this.height / 2 - 160, 0xFFFFFFFF);
	}

	@Override
	public void onClose() {
		// Reopen a fresh SearchScreen rather than the caller's (already-removed) instance —
		// reusing a removed Screen leaves it in an inconsistent lifecycle state.
		if (this.minecraft != null) {
			ChestAtlasClient.searchScreenOpen = true;
			this.minecraft.setScreenAndShow(new SearchScreen());
		}
	}
}
