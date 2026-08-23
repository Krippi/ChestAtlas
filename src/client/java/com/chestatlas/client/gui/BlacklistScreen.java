package com.chestatlas.client.gui;

import com.chestatlas.client.ChestAtlasClient;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
//? if >=1.21.9
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;

/**
 * A searchable, scrollable list of every item (or every container-capable block) that lets the
 * player toggle blacklist membership by clicking a row. One implementation serves both the item
 * blacklist and the container-type blacklist, parametrized by {@link Mode} — the two only differ
 * in which registry they list and which {@link com.chestatlas.config.ChestAtlasConfig} list they
 * read/mutate.
 */
public final class BlacklistScreen extends Screen {
	public enum Mode {
		ITEMS, CONTAINER_TYPES
	}

	private static final int VISIBLE_ROWS = 10;
	private static final int ROW_HEIGHT = 20;
	private static final int LIST_TOP = 54;
	private static final int MAX_LIST_WIDTH = 320;
	private static final int ICON_SIZE = 16;
	private static final int ROW_PAD = 4;
	private static final int LINE_HEIGHT = 9;

	private static final int SIDE_BUTTON_SIZE = 20;
	private static final int FILTER_BUTTON_WIDTH = 110;
	private static final int FILTER_BUTTON_GAP = 8;

	private static final int COLOR_NAME = 0xFFFFFFFF;
	private static final int COLOR_MUTED = 0xFFAAAAAA;
	private static final int COLOR_ROW_BG = 0x22FFFFFF;
	private static final int COLOR_ROW_HOVER = 0x50FFFFFF;
	private static final int COLOR_ROW_BLACKLISTED = 0x50FF5555;
	private static final int COLOR_ACCENT = 0xFFE5C77B;
	private static final int COLOR_ACCENT_DANGER = 0xFFFF5555;

	private record Candidate(String id, String name, String searchText, ItemStack icon) {
	}

	private final Mode mode;
	private EditBox searchBox;
	private List<Candidate> allCandidates = List.of();
	private List<Candidate> filtered = List.of();
	private boolean showOnlyBlacklisted = false;
	private Button filterButton;
	private final Scrollbar scrollbar = new Scrollbar(SIDE_BUTTON_SIZE, COLOR_ACCENT);
	private int listWidth;
	private int listX;

	public BlacklistScreen(Mode mode) {
		super(Component.translatable(mode == Mode.ITEMS
			? "chestatlas.blacklist.items.title" : "chestatlas.blacklist.container_types.title"));
		this.mode = mode;
	}

	@Override
	protected void init() {
		// Reserve room on the left for the "All/Blacklisted" filter button and on the right for
		// the scroll-button/scrollbar column, so neither runs off the edge of the window.
		listWidth = Math.min(MAX_LIST_WIDTH, this.width - 260);
		listX = this.width / 2 - listWidth / 2;

		allCandidates = buildCandidates();

		searchBox = new EditBox(this.font, listX, 24, listWidth, 20, Component.translatable("chestatlas.search.query"));
		searchBox.setMaxLength(64);
		searchBox.setResponder(query -> {
			scrollbar.setOffset(0);
			applyFilter();
		});
		this.addRenderableWidget(searchBox);
		this.setInitialFocus(searchBox);

		filterButton = Button.builder(filterButtonLabel(), b -> {
			showOnlyBlacklisted = !showOnlyBlacklisted;
			b.setMessage(filterButtonLabel());
			scrollbar.setOffset(0);
			applyFilter();
		}).pos(listX - FILTER_BUTTON_WIDTH - FILTER_BUTTON_GAP, LIST_TOP).size(FILTER_BUTTON_WIDTH, 20).build();
		this.addRenderableWidget(filterButton);

		Button scrollUp = Button.builder(Component.literal("^"), b -> scrollbar.scroll(-1))
			.pos(listX + listWidth + 4, LIST_TOP).size(SIDE_BUTTON_SIZE, SIDE_BUTTON_SIZE).build();
		Button scrollDown = Button.builder(Component.literal("v"), b -> scrollbar.scroll(1))
			.pos(listX + listWidth + 4, LIST_TOP + ROW_HEIGHT * VISIBLE_ROWS - 22).size(SIDE_BUTTON_SIZE, SIDE_BUTTON_SIZE).build();
		this.addRenderableWidget(scrollUp);
		this.addRenderableWidget(scrollDown);

		scrollbar.layout(listX + listWidth + 4, LIST_TOP + SIDE_BUTTON_SIZE + 2, LIST_TOP + ROW_HEIGHT * VISIBLE_ROWS - 24);

		Button doneButton = Button.builder(Component.translatable("chestatlas.config.done"), b -> this.onClose())
			.pos(listX, LIST_TOP + ROW_HEIGHT * VISIBLE_ROWS + 24).size(listWidth, 20).build();
		this.addRenderableWidget(doneButton);

		applyFilter();
	}

	private List<Candidate> buildCandidates() {
		List<Candidate> list = new ArrayList<>();
		if (mode == Mode.ITEMS) {
			for (Item item : BuiltInRegistries.ITEM) {
				if (item == Items.AIR) {
					continue;
				}
				addCandidate(list, BuiltInRegistries.ITEM.getKey(item).toString(), new ItemStack(item));
			}
		} else {
			for (Block block : BuiltInRegistries.BLOCK) {
				if (!opensAContainerMenu(block)) {
					continue;
				}
				Item item = block.asItem();
				if (item == Items.AIR) {
					continue;
				}
				addCandidate(list, BuiltInRegistries.BLOCK.getKey(block).toString(), new ItemStack(item));
			}
		}
		list.sort(Comparator.comparing(Candidate::name, String.CASE_INSENSITIVE_ORDER));
		return list;
	}

	/**
	 * Menu-having blocks that aren't actual item storage, so blacklisting them would never do
	 * anything useful: the beacon's slot only briefly holds a payment item that gets consumed, and
	 * the crafter's grid is consumed by its auto-crafting trigger rather than sitting there for
	 * later retrieval like a real container's contents do.
	 */
	private static final Set<Block> NOT_REAL_STORAGE = Set.of(Blocks.BEACON, Blocks.CRAFTER);

	/**
	 * True for exactly the blocks that could ever actually get scanned by {@code
	 * ContainerTrackingHandler} — which doesn't check block identity at all, just whether opening
	 * it produced an {@code AbstractContainerScreen}. A block entity that's also a {@link
	 * MenuProvider} is the same underlying condition vanilla itself uses to decide whether a block
	 * has a menu to open, so this stays correct for modded container blocks too instead of relying
	 * on a hardcoded list of known container types.
	 *
	 * <p>The ender chest is special-cased: its block entity ({@code EnderChestBlockEntity}) only
	 * implements {@code LidBlockEntity} for the lid animation — the menu itself is built inline in
	 * {@code EnderChestBlock#useWithoutItem} rather than through the block entity being a {@code
	 * MenuProvider}, so the general check below would otherwise miss it entirely.
	 */
	private static boolean opensAContainerMenu(Block block) {
		if (NOT_REAL_STORAGE.contains(block)) {
			return false;
		}
		if (block == Blocks.ENDER_CHEST) {
			return true;
		}
		if (!(block instanceof EntityBlock entityBlock)) {
			return false;
		}
		try {
			BlockEntity blockEntity = entityBlock.newBlockEntity(BlockPos.ZERO, block.defaultBlockState());
			return blockEntity instanceof MenuProvider;
		} catch (RuntimeException e) {
			// A misbehaving (typically modded) block entity constructor: treat it as "not a container"
			// rather than letting the whole screen fail to open over one bad entry.
			return false;
		}
	}

	private static void addCandidate(List<Candidate> list, String id, ItemStack stack) {
		String name = stack.getHoverName().getString();
		list.add(new Candidate(id, name, (id + " " + name).toLowerCase(), stack));
	}

	private Component filterButtonLabel() {
		return Component.translatable(showOnlyBlacklisted ? "chestatlas.blacklist.filter_blacklisted" : "chestatlas.blacklist.filter_all");
	}

	/** Recomputes {@link #filtered} from the search query and the all/blacklisted-only toggle, without touching scroll position. */
	private void applyFilter() {
		List<Candidate> base = showOnlyBlacklisted ? onlyBlacklisted(allCandidates) : allCandidates;
		String query = searchBox == null ? "" : searchBox.getValue().trim().toLowerCase();
		if (query.isEmpty()) {
			filtered = base;
		} else {
			List<Candidate> matches = new ArrayList<>();
			for (Candidate candidate : base) {
				if (candidate.searchText().contains(query)) {
					matches.add(candidate);
				}
			}
			filtered = matches;
		}
		scrollbar.update(filtered.size(), VISIBLE_ROWS);
	}

	private List<Candidate> onlyBlacklisted(List<Candidate> source) {
		List<Candidate> result = new ArrayList<>();
		for (Candidate candidate : source) {
			if (isBlacklisted(candidate.id())) {
				result.add(candidate);
			}
		}
		return result;
	}

	private boolean isBlacklisted(String id) {
		return mode == Mode.ITEMS
			? ChestAtlasClient.config.isItemBlacklisted(id)
			: ChestAtlasClient.config.isContainerTypeBlacklisted(id);
	}

	/** Toggling on also purges any already-indexed matches, so the search screen reflects the exclusion immediately. */
	private void toggle(String id) {
		boolean nowBlacklisted;
		if (mode == Mode.ITEMS) {
			nowBlacklisted = ChestAtlasClient.config.toggleItemBlacklist(id);
			if (nowBlacklisted) {
				ChestAtlasClient.containerIndex.removeItemsMatching(id);
				ChestAtlasClient.storage.scheduleSave(ChestAtlasClient.containerIndex);
			}
		} else {
			nowBlacklisted = ChestAtlasClient.config.toggleContainerTypeBlacklist(id);
			if (nowBlacklisted) {
				ChestAtlasClient.containerIndex.removeEntriesOfContainerType(id);
				ChestAtlasClient.storage.scheduleSave(ChestAtlasClient.containerIndex);
			}
		}
		ChestAtlasClient.config.save();
		// Re-applies without resetting scroll: in "blacklisted only" view this drops the row that
		// was just un-blacklisted, which is the whole point of that filter mode.
		applyFilter();
	}

	private int rowTop(int rowIndex) {
		return LIST_TOP + rowIndex * ROW_HEIGHT;
	}

	private boolean isRowHovered(int rowIndex, int mouseX, int mouseY) {
		int top = rowTop(rowIndex);
		return mouseX >= listX && mouseX <= listX + listWidth && mouseY >= top && mouseY < top + ROW_HEIGHT - 2;
	}

	private void renderRows(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
		if (filtered.isEmpty()) {
			graphics.centeredText(this.font, Component.translatable("chestatlas.blacklist.no_matches"),
				this.width / 2, LIST_TOP + 20, COLOR_MUTED);
			return;
		}
		int scrollOffset = scrollbar.offset();
		for (int i = 0; i < VISIBLE_ROWS; i++) {
			int index = scrollOffset + i;
			if (index >= filtered.size()) {
				break;
			}
			Candidate candidate = filtered.get(index);
			boolean blacklisted = isBlacklisted(candidate.id());
			boolean hovered = isRowHovered(i, mouseX, mouseY);
			int top = rowTop(i);
			int bottom = top + ROW_HEIGHT - 2;

			graphics.fill(listX, top, listX + listWidth, bottom,
				blacklisted ? COLOR_ROW_BLACKLISTED : (hovered ? COLOR_ROW_HOVER : COLOR_ROW_BG));
			if (blacklisted) {
				graphics.fill(listX, top, listX + 2, bottom, COLOR_ACCENT_DANGER);
			}

			int iconY = top + (ROW_HEIGHT - 2 - ICON_SIZE) / 2;
			graphics.item(candidate.icon(), listX + ROW_PAD, iconY);

			int textY = top + (ROW_HEIGHT - 2 - LINE_HEIGHT) / 2 + 1;
			graphics.text(this.font, candidate.name(), listX + ROW_PAD + ICON_SIZE + 6, textY, COLOR_NAME);

			if (hovered) {
				List<Component> tooltip = List.of(
					Component.literal(candidate.id()).withStyle(ChatFormatting.GRAY),
					Component.translatable("chestatlas.blacklist.hint_toggle").withStyle(ChatFormatting.DARK_GRAY));
				graphics.setComponentTooltipForNextFrame(this.font, tooltip, mouseX, mouseY);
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
				if (index < filtered.size()) {
					toggle(filtered.get(index).id());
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
					if (index < filtered.size()) {
						toggle(filtered.get(index).id());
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
		// Below the list (not overlapping the last row) — was previously drawn inside the list area.
		graphics.centeredText(this.font, Component.translatable("chestatlas.blacklist.hint_toggle"),
			this.width / 2, LIST_TOP + ROW_HEIGHT * VISIBLE_ROWS + 10, COLOR_MUTED);
	}

	@Override
	public void onClose() {
		// Always a fresh ConfigScreen rather than a stored parent reference — reusing an
		// already-removed Screen leaves it in an inconsistent lifecycle state (see SearchScreen/
		// ConfigScreen for the same pattern).
		if (this.minecraft != null) {
			this.minecraft.setScreenAndShow(new ConfigScreen());
		}
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}
}
