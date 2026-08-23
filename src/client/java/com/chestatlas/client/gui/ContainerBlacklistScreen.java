package com.chestatlas.client.gui;

import com.chestatlas.client.ChestAtlasClient;
import com.chestatlas.config.BlacklistedContainer;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
//? if >=1.21.9
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

import java.util.ArrayList;
import java.util.List;

/**
 * Read/remove view of the specific-container blacklist. There's deliberately no "add" flow here —
 * entries are added in-world via the blacklist-modifier hotkey + click (see {@code
 * ContainerTrackingHandler}); this screen exists so the player can review and undo those without
 * needing to remember the hotkey or find the container again.
 */
public final class ContainerBlacklistScreen extends Screen {
	private static final int VISIBLE_ROWS = 10;
	private static final int ROW_HEIGHT = 20;
	private static final int LIST_TOP = 40;
	private static final int MAX_LIST_WIDTH = 320;
	private static final int ROW_PAD = 6;
	private static final int LINE_HEIGHT = 9;
	private static final int SIDE_BUTTON_SIZE = 20;
	private static final int ICON_SIZE = 16;

	private static final int COLOR_NAME = 0xFFFFFFFF;
	private static final int COLOR_MUTED = 0xFFAAAAAA;
	private static final int COLOR_ROW_BG = 0x22FFFFFF;
	private static final int COLOR_ROW_HOVER = 0x50FF5555;
	private static final int COLOR_ACCENT = 0xFFE5C77B;
	private static final int COLOR_ACCENT_DANGER = 0xFFFF5555;

	private List<BlacklistedContainer> entries = List.of();
	private final Scrollbar scrollbar = new Scrollbar(SIDE_BUTTON_SIZE, COLOR_ACCENT);
	private int listWidth;
	private int listX;

	public ContainerBlacklistScreen() {
		super(Component.translatable("chestatlas.blacklist.containers.title"));
	}

	@Override
	protected void init() {
		listWidth = Math.min(MAX_LIST_WIDTH, this.width - 40);
		listX = this.width / 2 - listWidth / 2;

		Button scrollUp = Button.builder(Component.literal("^"), b -> scrollbar.scroll(-1))
			.pos(listX + listWidth + 4, LIST_TOP).size(SIDE_BUTTON_SIZE, SIDE_BUTTON_SIZE).build();
		Button scrollDown = Button.builder(Component.literal("v"), b -> scrollbar.scroll(1))
			.pos(listX + listWidth + 4, LIST_TOP + ROW_HEIGHT * VISIBLE_ROWS - 22).size(SIDE_BUTTON_SIZE, SIDE_BUTTON_SIZE).build();
		this.addRenderableWidget(scrollUp);
		this.addRenderableWidget(scrollDown);

		scrollbar.layout(listX + listWidth + 4, LIST_TOP + SIDE_BUTTON_SIZE + 2, LIST_TOP + ROW_HEIGHT * VISIBLE_ROWS - 24);

		Button doneButton = Button.builder(Component.translatable("chestatlas.config.done"), b -> this.onClose())
			.pos(listX, LIST_TOP + ROW_HEIGHT * VISIBLE_ROWS + 10).size(listWidth, 20).build();
		this.addRenderableWidget(doneButton);

		refresh();
	}

	private void refresh() {
		entries = new ArrayList<>(ChestAtlasClient.config.blacklistedContainers);
		scrollbar.update(entries.size(), VISIBLE_ROWS);
	}

	private void remove(BlacklistedContainer entry) {
		ChestAtlasClient.config.removeBlacklistedContainer(entry.dimension, entry.x, entry.y, entry.z);
		ChestAtlasClient.config.save();
		refresh();
	}

	/** Same short-form mapping {@code WaypointHudOverlay}/{@code SearchScreen} use, kept local since it's only a few lines. */
	private static String dimensionLabel(String dimension) {
		String key = switch (dimension) {
			case "minecraft:overworld" -> "chestatlas.dimension.overworld";
			case "minecraft:the_nether" -> "chestatlas.dimension.nether";
			case "minecraft:the_end" -> "chestatlas.dimension.end";
			case "ender_chest" -> "chestatlas.dimension.ender_chest";
			default -> null;
		};
		if (key != null) {
			return Component.translatable(key).getString();
		}
		int colon = dimension.indexOf(':');
		String path = colon >= 0 ? dimension.substring(colon + 1) : dimension;
		return path.replace('_', ' ');
	}

	private static String rowLabel(BlacklistedContainer entry) {
		String dimension = dimensionLabel(entry.dimension);
		if (entry.dimension.equals("ender_chest")) {
			return dimension + " " + Component.translatable("chestatlas.search.shared").getString();
		}
		return dimension + "  " + entry.x + ", " + entry.y + ", " + entry.z;
	}

	/** Null/unparseable for entries added before {@link BlacklistedContainer#containerType} existed — renders as a blank AIR icon (no crash, no icon). */
	private static ItemStack stackForBlockId(String blockId) {
		Identifier id = blockId == null ? null : Identifier.tryParse(blockId);
		Block block = id == null ? null : BuiltInRegistries.BLOCK.getValue(id);
		return new ItemStack(block == null ? Blocks.AIR : block);
	}

	private int rowTop(int rowIndex) {
		return LIST_TOP + rowIndex * ROW_HEIGHT;
	}

	private boolean isRowHovered(int rowIndex, int mouseX, int mouseY) {
		int top = rowTop(rowIndex);
		return mouseX >= listX && mouseX <= listX + listWidth && mouseY >= top && mouseY < top + ROW_HEIGHT - 2;
	}

	private void renderRows(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
		if (entries.isEmpty()) {
			graphics.centeredText(this.font, Component.translatable("chestatlas.blacklist.empty"),
				this.width / 2, LIST_TOP + 20, COLOR_MUTED);
			return;
		}
		int scrollOffset = scrollbar.offset();
		for (int i = 0; i < VISIBLE_ROWS; i++) {
			int index = scrollOffset + i;
			if (index >= entries.size()) {
				break;
			}
			BlacklistedContainer entry = entries.get(index);
			boolean hovered = isRowHovered(i, mouseX, mouseY);
			int top = rowTop(i);
			int bottom = top + ROW_HEIGHT - 2;

			graphics.fill(listX, top, listX + listWidth, bottom, hovered ? COLOR_ROW_HOVER : COLOR_ROW_BG);
			if (hovered) {
				graphics.fill(listX, top, listX + 2, bottom, COLOR_ACCENT_DANGER);
			}

			int iconY = top + (ROW_HEIGHT - 2 - ICON_SIZE) / 2;
			graphics.item(stackForBlockId(entry.containerType), listX + ROW_PAD, iconY);

			int textY = top + (ROW_HEIGHT - 2 - LINE_HEIGHT) / 2 + 1;
			graphics.text(this.font, rowLabel(entry), listX + ROW_PAD + ICON_SIZE + 6, textY, COLOR_NAME);

			if (hovered) {
				graphics.setTooltipForNextFrame(this.font,
					Component.translatable("chestatlas.blacklist.hint_remove"), mouseX, mouseY);
			}
		}
	}

	//? if <1.21.9 {
	/*@Override
	public boolean mouseClicked(double mouseX, double mouseY, int button) {
	if (button == 0) {
		if (scrollbar.handleClick(mouseX, mouseY)) {
			return true;
		}
		for (int i = 0; i < VISIBLE_ROWS; i++) {
			if (isRowHovered(i, (int) mouseX, (int) mouseY)) {
				int index = scrollbar.offset() + i;
				if (index < entries.size()) {
					remove(entries.get(index));
				}
				return true;
			}
		}
	}
	return super.mouseClicked(mouseX, mouseY, button);
	}

	@Override
	public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
	if (scrollbar.handleDrag(mouseY)) {
		return true;
	}
	return super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
	}

	@Override
	public boolean mouseReleased(double mouseX, double mouseY, int button) {
	if (button == 0 && scrollbar.handleRelease()) {
		return true;
	}
	return super.mouseReleased(mouseX, mouseY, button);
	}
	*///?} else {
	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		if (event.button() == 0) {
			if (scrollbar.handleClick(event.x(), event.y())) {
				return true;
			}
			for (int i = 0; i < VISIBLE_ROWS; i++) {
				if (isRowHovered(i, (int) event.x(), (int) event.y())) {
					int index = scrollbar.offset() + i;
					if (index < entries.size()) {
						remove(entries.get(index));
					}
					return true;
				}
			}
		}
		return super.mouseClicked(event, doubleClick);
	}

	@Override
	public boolean mouseDragged(MouseButtonEvent event, double dragX, double dragY) {
		if (scrollbar.handleDrag(event.y())) {
			return true;
		}
		return super.mouseDragged(event, dragX, dragY);
	}

	@Override
	public boolean mouseReleased(MouseButtonEvent event) {
		if (event.button() == 0 && scrollbar.handleRelease()) {
			return true;
		}
		return super.mouseReleased(event);
	}
	//?}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
		if (mouseX >= listX && mouseX <= listX + listWidth && mouseY >= LIST_TOP) {
			scrollbar.scroll(scrollY > 0 ? -1 : 1);
			return true;
		}
		return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
	}

	//? if <26.1 {
	/*@Override
	public void render(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
	*///?} else {
	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
	//?}
		graphics.fill(0, 0, this.width, this.height, 0xC0101010);
		//? if <26.1 {
		/*super.render(graphics, mouseX, mouseY, delta);
		*///?} else
		super.extractRenderState(graphics, mouseX, mouseY, delta);
		graphics.centeredText(this.font, this.getTitle(), this.width / 2, 8, 0xFFFFFFFF);
		renderRows(graphics, mouseX, mouseY);
		scrollbar.render(graphics, mouseX, mouseY);
	}

	@Override
	public void onClose() {
		if (this.minecraft != null) {
			this.minecraft.setScreenAndShow(new ConfigScreen());
		}
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}
}
