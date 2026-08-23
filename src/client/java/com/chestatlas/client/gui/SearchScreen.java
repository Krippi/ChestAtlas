package com.chestatlas.client.gui;

import com.chestatlas.client.ChestAtlasClient;
import com.chestatlas.client.event.ItemStackCodec;
import com.chestatlas.data.ContainerEntry;
import com.chestatlas.data.ContainerLocation;
import com.chestatlas.data.IndexedItem;
import com.chestatlas.data.PortableRef;
import com.chestatlas.data.SearchResult;
import net.fabricmc.fabric.api.client.screen.v1.ScreenKeyboardEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
//? if >=1.21.9 {
import net.minecraft.client.input.MouseButtonEvent;
//?}
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/**
 * Hotkey search overlay. Each result row is hand-rendered (item icon, name, count, container icon,
 * coordinates) rather than built from a vanilla {@link Button}, since a plain button label can't
 * host an item icon. Row hit-testing is therefore done manually in {@link #mouseClicked} against
 * the same geometry {@link #renderRows} draws, instead of going through {@code Button.OnPress}.
 * The sortable column headers, the draggable scrollbar, and the dimension filter toggles are all
 * hand-rendered/hit-tested the same way, for the same reason and for visual consistency.
 *
 * <p>Column x-positions (count/name/container/distance/time) are computed exactly once in
 * {@link #init()} by {@link #computeColumnLayout()} and stored as fields, so the header row and
 * every data row draw from the very same numbers — they can never drift apart the way two
 * independently-computed layouts (one sized from label text, one from row content) would.
 *
 * <p>{@link #visibleRows} is computed from the screen's actual available height rather than being
 * a fixed constant, so the list neither gets clipped off the bottom of the window at a high GUI
 * Scale nor sits tiny and cramped at a low one.
 *
 * <p>Left-click a row to track it; right-click removes its entire container entry from the log
 * (all items at that location, not just the clicked row) after a second confirming right-click,
 * for manually clearing containers the player can no longer reach or that are known to be stale.
 */
public final class SearchScreen extends Screen {
	private static final int MIN_VISIBLE_ROWS = 4;
	private static final int MAX_VISIBLE_ROWS = 16;
	private static final int ROW_HEIGHT = 24;
	/** Leaves room above the list for the sortable column header row; see {@link #HEADER_Y}. */
	private static final int LIST_TOP = 68;
	private static final int MAX_LIST_WIDTH = 360;

	private static final int ICON_SIZE = 16;
	private static final int ROW_PAD = 4;
	private static final float SIDE_TEXT_SCALE = 0.75f;
	private static final int LINE_HEIGHT = 9;
	/** Wide enough for "x9999" plus a small gap, so the item name always starts at a fixed x. */
	private static final int COUNT_SLOT_WIDTH = 40;
	/** Gap left between adjacent columns, both in the header row and in each data row. */
	private static final int COLUMN_GAP = 6;
	/** Template sized to the widest realistic relative-time label, e.g. "23h ago"/"999d ago". */
	private static final String TIME_SLOT_TEMPLATE = "999d ago";
	/**
	 * Template the coords column is sized from. Not the true world-border extreme (±29999984) —
	 * that would reserve far more width than any realistic base needs and starve the item name of
	 * space. Covers up to ±99999 on x/z, which is already a very long way from spawn; a build
	 * beyond that just slightly crowds the container icon instead of breaking column alignment.
	 */
	private static final String COORDS_SLOT_TEMPLATE = "-99999, -999, -99999";
	/** How long a right-click "arms" a row before a second right-click is needed to confirm delete. */
	private static final long DELETE_CONFIRM_TIMEOUT_MILLIS = 4000L;

	private static final int DIM_ICON_SIZE = 8;
	/** Reserved regardless of whether the icon is actually drawn, so the item icon after it never shifts. */
	private static final int DIM_ICON_SLOT_WIDTH = 11;

	private static final int COLOR_NAME = 0xFFFFFFFF;
	private static final int COLOR_COUNT = 0xFFFFD966;
	private static final int COLOR_MUTED = 0xFFAAAAAA;
	private static final int COLOR_ROW_BG = 0x22FFFFFF;
	private static final int COLOR_ROW_HOVER = 0x50FFFFFF;
	private static final int COLOR_ACCENT = 0xFFE5C77B;
	private static final int COLOR_ROW_ARMED = 0x50FF5555;
	private static final int COLOR_ACCENT_DANGER = 0xFFFF5555;

	// --- Right-side button column (scroll buttons + scrollbar) ---
	private static final int SIDE_BUTTON_SIZE = 20;
	private static final int SCROLLBAR_WIDTH = 6;
	private static final int SCROLLBAR_MIN_THUMB_HEIGHT = 12;
	private static final int SCROLLBAR_GAP = 2;
	private static final int COLOR_SCROLLBAR_TRACK = 0x40FFFFFF;
	private static final int COLOR_SCROLLBAR_THUMB = 0xB0FFFFFF;

	// --- Sortable column headers ---
	private static final int HEADER_Y = LIST_TOP - 12;
	private static final int HEADER_HIT_PAD = 3;

	// --- Dimension/source filter buttons, to the left of the table ---
	private static final int FILTER_BUTTON_SIZE = 20;
	private static final int FILTER_BUTTON_GAP = 4;
	private static final int FILTER_COLUMN_GAP = 8;
	/**
	 * "ender_chest" is the literal {@link ContainerEntry#dimension} value {@code
	 * ContainerTrackingHandler} stamps on synthetic ender-chest entries (no "minecraft:" namespace,
	 * since it isn't a real dimension) — matching it here as a plain 4th entry is what lets the
	 * ender chest toggle reuse {@link #passesDimensionFilter} unchanged.
	 */
	private static final String[] FILTER_DIMENSIONS =
		{"minecraft:overworld", "minecraft:the_nether", "minecraft:the_end", "ender_chest"};
	private static final String[] FILTER_ICON_BLOCKS =
		{"minecraft:grass_block", "minecraft:netherrack", "minecraft:end_stone", "minecraft:ender_chest"};
	/** Shared with {@link com.chestatlas.client.render.WaypointHudOverlay}'s dimension-name display. */
	private static final String[] FILTER_LABEL_KEYS = {
		"chestatlas.dimension.overworld", "chestatlas.dimension.nether",
		"chestatlas.dimension.end", "chestatlas.dimension.ender_chest"
	};

	/** A sortable column. */
	private enum SortColumn {
		COUNT, NAME, CONTAINER, DISTANCE, TIME
	}

	private EditBox searchBox;
	private List<SearchResult> results = List.of();
	private int scrollOffset = 0;
	private int listWidth;
	private int listX;
	/** Number of data rows shown at once; recomputed in {@link #init()} from the window's actual height. */
	private int visibleRows;
	private ContainerLocation armedForDeletion;
	private long armedAtMillis;
	private String currentDimension;
	/** Per-{@link IndexedItem} decoded-stack cache; see {@link #resolveStack}. */
	private final Map<IndexedItem, ItemStack> resolvedStacks = new IdentityHashMap<>();

	// Shared column geometry — computed once in computeColumnLayout(), read by both the header
	// row and every data row.
	private int countColumnX;
	private int nameColumnX;
	private int nameColumnEndX;
	private int containerColumnX;
	private int containerColumnWidth;
	private int distanceColumnX;
	private int distanceColumnWidth;
	private int timeColumnX;
	private int timeColumnWidth;

	private int scrollbarColumnX;
	private int scrollbarTrackTop;
	private int scrollbarTrackBottom;
	private boolean draggingScrollbar = false;
	private double scrollbarDragGrabOffsetY = 0;

	/** Distance is the default sort, so its header shows the active-column arrow from the start — it isn't a separate "no column picked" state. */
	private SortColumn sortColumn = SortColumn.DISTANCE;
	private boolean sortAscending = true;

	private int filterColumnX;
	private int filterColumnTopY;
	private final boolean[] dimensionFilterEnabled = {true, true, true, true};

	public SearchScreen() {
		super(Component.translatable("chestatlas.search.title"));
	}

	@Override
	protected void init() {
		// Reserve room on the left for the dimension filter column and on the right for the
		// scroll-button/scrollbar column, so neither runs off the edge of the window.
		listWidth = Math.min(MAX_LIST_WIDTH, this.width - 110);
		listX = this.width / 2 - listWidth / 2;

		// Rows are sized to whatever vertical space is actually available instead of a fixed
		// count, so the list never gets clipped off the bottom at a high GUI Scale (small window)
		// nor sits tiny relative to a huge one at a low GUI Scale.
		int bottomChromeHeight = 20 /* settings button */ + 6 /* gap above it */ + 14 /* hint text below */ + 10 /* margin */;
		int availableHeight = this.height - LIST_TOP - bottomChromeHeight;
		visibleRows = Math.max(MIN_VISIBLE_ROWS, Math.min(MAX_VISIBLE_ROWS, availableHeight / ROW_HEIGHT));

		searchBox = new EditBox(this.font, listX, 24, listWidth, 20, Component.translatable("chestatlas.search.query"));
		searchBox.setMaxLength(64);
		searchBox.setResponder(query -> refresh());
		this.addRenderableWidget(searchBox);
		this.setInitialFocus(searchBox);

		Button scrollUp = Button.builder(Component.literal("^"), b -> scroll(-1))
			.pos(listX + listWidth + 4, LIST_TOP)
			.size(SIDE_BUTTON_SIZE, SIDE_BUTTON_SIZE)
			.build();
		Button scrollDown = Button.builder(Component.literal("v"), b -> scroll(1))
			.pos(listX + listWidth + 4, LIST_TOP + ROW_HEIGHT * visibleRows - 22)
			.size(SIDE_BUTTON_SIZE, SIDE_BUTTON_SIZE)
			.build();
		this.addRenderableWidget(scrollUp);
		this.addRenderableWidget(scrollDown);

		scrollbarColumnX = listX + listWidth + 4;
		scrollbarTrackTop = LIST_TOP + SIDE_BUTTON_SIZE + SCROLLBAR_GAP;
		scrollbarTrackBottom = LIST_TOP + ROW_HEIGHT * visibleRows - 22 - SCROLLBAR_GAP;

		filterColumnX = listX - FILTER_BUTTON_SIZE - FILTER_COLUMN_GAP;
		filterColumnTopY = LIST_TOP;

		Button settingsButton = Button.builder(Component.translatable("chestatlas.search.settings"), b -> this.minecraft.setScreenAndShow(new ConfigScreen()))
			.pos(listX, LIST_TOP + ROW_HEIGHT * visibleRows + 6)
			.size(80, 20)
			.build();
		this.addRenderableWidget(settingsButton);

		computeColumnLayout();

		//? if <1.21.9 {
		/*ScreenKeyboardEvents.afterKeyPress(this).register((screen, keyCode, scanCode, modifiers) -> handleKeyNav(keyCode));
		*///?} else
		ScreenKeyboardEvents.afterKeyPress(this).register((screen, event) -> handleKeyNav(event.key()));

		refresh();
	}

	/**
	 * Computes every column's x (and, for the container/distance/time columns, width) exactly
	 * once, from {@code listX}/{@code listWidth}/the font — the single source of truth {@link
	 * #renderHeader} and {@link #renderRows} both read from, so a header can never end up
	 * pointing at a different x than the column it's supposed to label.
	 *
	 * <p>The container column is widened to fit its own header label ("Container") when that's
	 * wider than the 16px icon it normally holds; the icon is then centered within that wider
	 * column. The distance and time columns are normally already wide enough for their headers
	 * (their content templates are longer than "Distance"/"Time"), but are defensively sized
	 * the same max(content, header) way for consistency.
	 */
	private void computeColumnLayout() {
		countColumnX = listX + ROW_PAD + DIM_ICON_SLOT_WIDTH + ICON_SIZE + 6;
		nameColumnX = countColumnX + COUNT_SLOT_WIDTH;

		int rightEdge = listX + listWidth - ROW_PAD;

		timeColumnWidth = Math.max(
			Math.round(this.font.width(TIME_SLOT_TEMPLATE) * SIDE_TEXT_SCALE),
			Math.round(this.font.width(headerLabel(SortColumn.TIME) + " ↓") * SIDE_TEXT_SCALE));
		timeColumnX = rightEdge - timeColumnWidth;

		distanceColumnWidth = Math.max(
			Math.round(this.font.width(COORDS_SLOT_TEMPLATE) * SIDE_TEXT_SCALE),
			Math.round(this.font.width(headerLabel(SortColumn.DISTANCE) + " ↓") * SIDE_TEXT_SCALE));
		distanceColumnX = timeColumnX - COLUMN_GAP - distanceColumnWidth;

		containerColumnWidth = Math.max(ICON_SIZE,
			Math.round(this.font.width(headerLabel(SortColumn.CONTAINER) + " ↓") * SIDE_TEXT_SCALE));
		containerColumnX = distanceColumnX - COLUMN_GAP - containerColumnWidth;

		nameColumnEndX = containerColumnX - COLUMN_GAP;
	}

	private void handleKeyNav(int key) {
		if (key == GLFW.GLFW_KEY_UP) {
			scroll(-1);
		} else if (key == GLFW.GLFW_KEY_DOWN) {
			scroll(1);
		} else if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) {
			activateRow(0);
		}
	}

	private void refresh() {
		String query = searchBox == null ? "" : searchBox.getValue();
		List<SearchResult> matches = new ArrayList<>(ChestAtlasClient.containerIndex.search(query));

		Player player = this.minecraft.player;
		String currentDim = (player != null) ? player.level().dimension().identifier().toString() : null;
		currentDimension = currentDim;
		double px = player != null ? player.getX() : 0;
		double py = player != null ? player.getY() : 0;
		double pz = player != null ? player.getZ() : 0;

		if (!ChestAtlasClient.config.showOtherDimensionResults && currentDim != null) {
			matches.removeIf(r -> !r.entry().isSynthetic && !r.entry().dimension.equals(currentDim));
		}
		matches.removeIf(r -> !passesDimensionFilter(r.entry()));

		sortResults(matches, currentDim, px, py, pz);

		results = matches;
		scrollOffset = 0;
		armedForDeletion = null;
	}

	/** Only modded dimensions (which have no filter button of their own) are unaffected by these toggles. */
	private boolean passesDimensionFilter(ContainerEntry entry) {
		for (int i = 0; i < FILTER_DIMENSIONS.length; i++) {
			if (FILTER_DIMENSIONS[i].equals(entry.dimension)) {
				return dimensionFilterEnabled[i];
			}
		}
		return true;
	}

	private void sortResults(List<SearchResult> matches, String dim, double px, double py, double pz) {
		Comparator<SearchResult> comparator = switch (sortColumn) {
			case TIME -> Comparator.comparingLong(r -> r.entry().lastSeenUtcMillis);
			case CONTAINER -> Comparator.comparing(r -> shortContainerName(r.entry().containerType), String.CASE_INSENSITIVE_ORDER);
			case NAME -> Comparator.comparing(r -> r.item().displayName == null ? r.item().itemId : r.item().displayName,
				String.CASE_INSENSITIVE_ORDER);
			case COUNT -> Comparator.comparingInt(r -> r.item().count);
			case DISTANCE -> dimensionAwareDistanceComparator(dim, px, py, pz);
		};
		matches.sort(sortAscending ? comparator : comparator.reversed());
	}

	/**
	 * Raw cross-dimension coordinate distance is meaningless (Nether coordinates are an 1:8 scale
	 * of the Overworld's), so "Distance" doesn't just compare distSq globally — same-dimension
	 * results sort by actual distance first, then everything else follows sorted by recency, same
	 * as this screen's very first design before per-column sorting existed. Reversing this
	 * comparator (the "descending" direction) puts farthest-in-dimension results first, then
	 * oldest-elsewhere last — an unusual but still coherent reading of "descending".
	 */
	private static Comparator<SearchResult> dimensionAwareDistanceComparator(String dim, double px, double py, double pz) {
		return (a, b) -> {
			boolean aSame = dim != null && (a.entry().isSynthetic || a.entry().dimension.equals(dim));
			boolean bSame = dim != null && (b.entry().isSynthetic || b.entry().dimension.equals(dim));
			if (aSame != bSame) {
				return aSame ? -1 : 1;
			}
			if (aSame) {
				// Ender chests have no real position (they're always the shared 0,0,0 synthetic
				// entry), so a raw distSq from there would place them wherever that coincidentally
				// falls among real distances instead of consistently at one end of the group.
				double aDist = a.entry().isSynthetic ? Double.MAX_VALUE : distSq(a.entry(), px, py, pz);
				double bDist = b.entry().isSynthetic ? Double.MAX_VALUE : distSq(b.entry(), px, py, pz);
				if (aDist == bDist) {
					return Long.compare(b.entry().lastSeenUtcMillis, a.entry().lastSeenUtcMillis);
				}
				return Double.compare(aDist, bDist);
			}
			return Long.compare(b.entry().lastSeenUtcMillis, a.entry().lastSeenUtcMillis);
		};
	}

	private static double distSq(ContainerEntry entry, double px, double py, double pz) {
		double dx = entry.x - px, dy = entry.y - py, dz = entry.z - pz;
		return dx * dx + dy * dy + dz * dz;
	}

	private void scroll(int rows) {
		int max = Math.max(0, results.size() - visibleRows);
		scrollOffset = Math.max(0, Math.min(max, scrollOffset + rows));
	}

	private static String shortContainerName(String id) {
		int colon = id.indexOf(':');
		String path = colon >= 0 ? id.substring(colon + 1) : id;
		return path.replace('_', ' ');
	}

	private static String relativeTime(long thenMillis) {
		long deltaSeconds = Math.max(0, (System.currentTimeMillis() - thenMillis) / 1000);
		if (deltaSeconds < 60) return deltaSeconds + "s ago";
		long minutes = deltaSeconds / 60;
		if (minutes < 60) return minutes + "m ago";
		long hours = minutes / 60;
		if (hours < 24) return hours + "h ago";
		return (hours / 24) + "d ago";
	}

	private static ItemStack stackForItem(String itemId) {
		Identifier id = Identifier.tryParse(itemId);
		Item item = id == null ? null : BuiltInRegistries.ITEM.getValue(id);
		return new ItemStack(item == null ? Items.AIR : item);
	}

	private static ItemStack stackForBlockId(String blockId) {
		Identifier id = Identifier.tryParse(blockId);
		Block block = id == null ? null : BuiltInRegistries.BLOCK.getValue(id);
		return new ItemStack(block == null ? Blocks.AIR : block);
	}

	/**
	 * A representative block per vanilla dimension, used only as a tiny "you'd need to travel to
	 * another dimension for this" marker. Returns null for anything else (modded dimensions, or the
	 * ender chest's synthetic "ender_chest" pseudo-dimension), which simply suppresses the marker.
	 */
	private static String dimensionIconBlockId(String dimension) {
		return switch (dimension) {
			case "minecraft:overworld" -> "minecraft:grass_block";
			case "minecraft:the_nether" -> "minecraft:netherrack";
			case "minecraft:the_end" -> "minecraft:end_stone";
			default -> null;
		};
	}

	private int rowTop(int rowIndex) {
		return LIST_TOP + rowIndex * ROW_HEIGHT;
	}

	private boolean isRowHovered(int rowIndex, int mouseX, int mouseY) {
		int top = rowTop(rowIndex);
		int bottom = top + ROW_HEIGHT - 2;
		return mouseX >= listX && mouseX <= listX + listWidth && mouseY >= top && mouseY < bottom;
	}

	private void renderRows(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
		for (int i = 0; i < visibleRows; i++) {
			int index = scrollOffset + i;
			if (index >= results.size()) {
				break;
			}
			SearchResult result = results.get(index);
			IndexedItem item = result.item();
			ContainerEntry entry = result.entry();

			int top = rowTop(i);
			int bottom = top + ROW_HEIGHT - 2;
			boolean hovered = isRowHovered(i, mouseX, mouseY);
			boolean armed = isArmedForDeletion(entry);

			graphics.fill(listX, top, listX + listWidth, bottom,
				armed ? COLOR_ROW_ARMED : (hovered ? COLOR_ROW_HOVER : COLOR_ROW_BG));
			if (armed) {
				graphics.fill(listX, top, listX + 2, bottom, COLOR_ACCENT_DANGER);
			} else if (hovered) {
				graphics.fill(listX, top, listX + 2, bottom, COLOR_ACCENT);
			}

			int iconY = top + (ROW_HEIGHT - 2 - ICON_SIZE) / 2;
			int textY = top + (ROW_HEIGHT - 2 - LINE_HEIGHT) / 2 + 1;
			int cursorX = listX + ROW_PAD;

			// Only a hint for "this result is in a different dimension than you're currently in" —
			// the common case (same dimension) draws nothing here, but the slot is still reserved
			// so the item icon after it never shifts. The "always show" setting overrides that
			// suppression for players who want the dimension icon visible on every row.
			String dimIconBlockId = dimensionIconBlockId(entry.dimension);
			boolean showDimIcon = dimIconBlockId != null
				&& (ChestAtlasClient.config.alwaysShowDimensionIcon || !entry.dimension.equals(currentDimension));
			if (showDimIcon) {
				int dimIconY = top + (ROW_HEIGHT - 2 - DIM_ICON_SIZE) / 2;
				float dimScale = DIM_ICON_SIZE / (float) ICON_SIZE;
				pushScaled(graphics, cursorX, dimIconY, dimScale);
				graphics.item(stackForBlockId(dimIconBlockId), 0, 0);
				popScaled(graphics);
			}
			cursorX += DIM_ICON_SLOT_WIDTH;

			// The real reconstructed stack (not the bare stackForItem(itemId) lookup) so the
			// enchantment glint renders automatically, same as vanilla item rendering does whenever
			// ItemStack#hasFoil() is true — no separate glint flag/parameter needed.
			graphics.item(resolveStack(item), cursorX, iconY);
			if (!item.nestedIn.isEmpty()) {
				PortableRef innermost = item.nestedIn.get(item.nestedIn.size() - 1);
				pushScaled(graphics, cursorX + ICON_SIZE / 2f, iconY + ICON_SIZE / 2f, 0.5f);
				graphics.item(stackForItem(innermost.itemId), 0, 0);
				popScaled(graphics);
			}
			cursorX += ICON_SIZE + 6;

			// Fixed-width slot for the count, so the name always starts at the same x regardless
			// of how many digits the count has, instead of drifting with a long item name.
			String countLabel = "x" + item.count;
			graphics.text(this.font, countLabel, cursorX, textY, COLOR_COUNT);
			cursorX += COUNT_SLOT_WIDTH;

			String coordsLabel = entry.isSynthetic
				? Component.translatable("chestatlas.search.shared").getString()
				: entry.x + ", " + entry.y + ", " + entry.z;
			String timeLabel = relativeTime(entry.lastSeenUtcMillis);

			// Container/distance/time all draw at the exact x/width computeColumnLayout() assigned
			// them, the same numbers renderHeader() uses — that's what keeps the header glued to
			// its column regardless of font metrics.
			int containerIconX = containerColumnX + (containerColumnWidth - ICON_SIZE) / 2;
			graphics.item(stackForBlockId(entry.containerType), containerIconX, iconY);
			if (entry.isDoubleChest) {
				pushScaled(graphics, containerIconX + 9, iconY + 9, 0.6f);
				graphics.text(this.font, "2", 0, 0, COLOR_NAME);
				popScaled(graphics);
			}

			float sideTextY = top + (ROW_HEIGHT - 2 - Math.round(LINE_HEIGHT * SIDE_TEXT_SCALE)) / 2f + 1;

			pushScaled(graphics, distanceColumnX, sideTextY, SIDE_TEXT_SCALE);
			graphics.text(this.font, coordsLabel, 0, 0, COLOR_MUTED);
			popScaled(graphics);

			int scaledTimeWidth = Math.round(this.font.width(timeLabel) * SIDE_TEXT_SCALE);
			int timeX = timeColumnX + timeColumnWidth - scaledTimeWidth;
			pushScaled(graphics, timeX, sideTextY, SIDE_TEXT_SCALE);
			graphics.text(this.font, timeLabel, 0, 0, COLOR_MUTED);
			popScaled(graphics);

			int nameAreaWidth = Math.max(0, nameColumnEndX - cursorX);
			String name = item.displayName == null ? item.itemId : item.displayName;
			if (this.font.width(name) > nameAreaWidth) {
				name = this.font.plainSubstrByWidth(name, Math.max(0, nameAreaWidth - this.font.width("…"))) + "…";
			}

			graphics.text(this.font, name, cursorX, textY, COLOR_NAME);

			if (hovered) {
				showItemTooltip(graphics, entry, item, mouseX, mouseY);
			}
		}
	}

	/**
	 * Resolves the real stack a row's icon/tooltip should use: the full stack captured at scan
	 * time (decoded from {@link IndexedItem#stackNbt}, complete with enchantments/lore/etc.) when
	 * available, otherwise a bare fallback stack of just the item type. Cached per {@link IndexedItem}
	 * for this screen's lifetime so scrolling/redrawing doesn't re-parse the same SNBT every frame.
	 */
	private ItemStack resolveStack(IndexedItem item) {
		ItemStack cached = resolvedStacks.get(item);
		if (cached != null) {
			return cached;
		}
		Player player = this.minecraft.player;
		ItemStack decoded = player == null ? null : ItemStackCodec.decode(item.stackNbt, player.level().registryAccess());
		ItemStack resolved = (decoded == null || decoded.isEmpty()) ? stackForItem(item.itemId) : decoded;
		resolvedStacks.put(item, resolved);
		return resolved;
	}

	/**
	 * Shows the item's real vanilla tooltip (name, enchantments, lore, attributes, ...) reconstructed
	 * from the full stack captured at scan time, with the nesting path (if any) appended as an extra
	 * line. Falls back to just the name/nesting-path text for entries saved before full stacks were
	 * captured, or if the stack no longer decodes (e.g. an item from a since-removed mod).
	 */
	private void showItemTooltip(GuiGraphicsExtractor graphics, ContainerEntry entry, IndexedItem item, int mouseX, int mouseY) {
		Player player = this.minecraft.player;
		boolean hasRealData = player != null && item.stackNbt != null && !item.stackNbt.isEmpty();
		if (!hasRealData) {
			Component fallback = item.nestedIn.isEmpty()
				? Component.literal(item.displayName == null ? item.itemId : item.displayName)
				: nestingTooltip(entry, item);
			graphics.setTooltipForNextFrame(this.font, fallback, mouseX, mouseY);
			return;
		}
		ItemStack stack = resolveStack(item);
		List<Component> lines = new ArrayList<>(stack.getTooltipLines(
			Item.TooltipContext.of(player.level()), player, TooltipFlag.NORMAL));
		if (!item.nestedIn.isEmpty()) {
			lines.add(nestingTooltip(entry, item));
		}
		graphics.setTooltipForNextFrame(this.font, lines, stack.getTooltipImage(), mouseX, mouseY);
	}

	/**
	 * e.g. "→ Barrel → Purple Shulker Box → Dirt Block", describing the path from the logged
	 * container down to the item. Styled in a distinct color (and led by an arrow icon) so it
	 * reads as ChestAtlas's own bookkeeping rather than the item's actual lore text, which vanilla
	 * always renders in italic gray.
	 */
	private static Component nestingTooltip(ContainerEntry entry, IndexedItem item) {
		List<String> chain = new ArrayList<>();
		chain.add(shortContainerName(entry.containerType));
		for (PortableRef ref : item.nestedIn) {
			chain.add(ref.displayName == null ? shortContainerName(ref.itemId) : ref.displayName);
		}
		chain.add(item.displayName == null ? item.itemId : item.displayName);
		return Component.literal("→ " + String.join(" → ", chain)).withStyle(ChatFormatting.LIGHT_PURPLE);
	}

	// ---------------------------------------------------------------------------------------
	// Column headers (click to sort)
	// ---------------------------------------------------------------------------------------

	/**
	 * Resolved fresh from the translation key on every call (not cached) so a language switched
	 * mid-session — Minecraft allows changing it in Options without restarting — takes effect
	 * immediately instead of sticking with whatever was active when the screen first opened.
	 */
	private static String headerLabel(SortColumn column) {
		String key = switch (column) {
			case COUNT -> "chestatlas.search.column.count";
			case NAME -> "chestatlas.search.column.item";
			case CONTAINER -> "chestatlas.search.column.container";
			case DISTANCE -> "chestatlas.search.column.distance";
			case TIME -> "chestatlas.search.column.time";
		};
		return Component.translatable(key).getString();
	}

	private void renderHeader(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
		drawHeaderLabel(graphics, SortColumn.COUNT, countColumnX, COUNT_SLOT_WIDTH, false, mouseX, mouseY);
		drawHeaderLabel(graphics, SortColumn.NAME, nameColumnX, nameColumnEndX - nameColumnX, false, mouseX, mouseY);
		drawHeaderLabel(graphics, SortColumn.CONTAINER, containerColumnX, containerColumnWidth, false, mouseX, mouseY);
		drawHeaderLabel(graphics, SortColumn.DISTANCE, distanceColumnX, distanceColumnWidth, false, mouseX, mouseY);
		drawHeaderLabel(graphics, SortColumn.TIME, timeColumnX, timeColumnWidth, true, mouseX, mouseY);
	}

	/**
	 * Draws one header label left-aligned at {@code columnX} (matching how count/name/container/
	 * distance content is drawn), or right-aligned to end at {@code columnX + columnWidth} for the
	 * time column, which mirrors its right-aligned row content instead.
	 */
	private void drawHeaderLabel(GuiGraphicsExtractor graphics, SortColumn column, int columnX, int columnWidth,
			boolean rightAlign, int mouseX, int mouseY) {
		boolean active = sortColumn == column;
		boolean hovered = isHeaderHovered(columnX, columnWidth, mouseX, mouseY);
		String text = headerLabel(column) + (active ? (sortAscending ? " ↑" : " ↓") : "");
		int color = active ? COLOR_ACCENT : (hovered ? COLOR_NAME : COLOR_MUTED);
		int scaledTextWidth = Math.round(this.font.width(text) * SIDE_TEXT_SCALE);
		int drawX = rightAlign ? columnX + columnWidth - scaledTextWidth : columnX;

		pushScaled(graphics, drawX, HEADER_Y, SIDE_TEXT_SCALE);
		graphics.text(this.font, text, 0, 0, color);
		popScaled(graphics);
	}

	/** Applies a uniform 2D scale+translate to {@code graphics}' pose, pairing with {@link #popScaled}. */
	private static void pushScaled(GuiGraphicsExtractor graphics, float x, float y, float scale) {
		//? if <1.21.9 {
		/*graphics.pose().pushPose();
		graphics.pose().translate(x, y, 0);
		graphics.pose().scale(scale, scale, 1);
		*///?} else {
		graphics.pose().pushMatrix();
		graphics.pose().translate(x, y);
		graphics.pose().scale(scale, scale);
		//?}
	}

	private static void popScaled(GuiGraphicsExtractor graphics) {
		//? if <1.21.9 {
		/*graphics.pose().popPose();
		*///?} else
		graphics.pose().popMatrix();
	}

	private boolean isHeaderHovered(int columnX, int columnWidth, int mouseX, int mouseY) {
		int scaledLineHeight = Math.round(LINE_HEIGHT * SIDE_TEXT_SCALE);
		return mouseX >= columnX - HEADER_HIT_PAD && mouseX <= columnX + columnWidth + HEADER_HIT_PAD
			&& mouseY >= HEADER_Y - HEADER_HIT_PAD && mouseY <= HEADER_Y + scaledLineHeight + HEADER_HIT_PAD;
	}

	/** The click zone for each header spans its whole column, not just the label text — easier to hit. */
	private boolean handleHeaderClick(double mouseX, double mouseY) {
		int mx = (int) mouseX;
		int my = (int) mouseY;
		if (isHeaderHovered(countColumnX, COUNT_SLOT_WIDTH, mx, my)) {
			return selectSortColumn(SortColumn.COUNT);
		}
		if (isHeaderHovered(nameColumnX, nameColumnEndX - nameColumnX, mx, my)) {
			return selectSortColumn(SortColumn.NAME);
		}
		if (isHeaderHovered(containerColumnX, containerColumnWidth, mx, my)) {
			return selectSortColumn(SortColumn.CONTAINER);
		}
		if (isHeaderHovered(distanceColumnX, distanceColumnWidth, mx, my)) {
			return selectSortColumn(SortColumn.DISTANCE);
		}
		if (isHeaderHovered(timeColumnX, timeColumnWidth, mx, my)) {
			return selectSortColumn(SortColumn.TIME);
		}
		return false;
	}

	private boolean selectSortColumn(SortColumn column) {
		if (sortColumn == column) {
			sortAscending = !sortAscending;
		} else {
			sortColumn = column;
			sortAscending = true;
		}
		refresh();
		return true;
	}

	// ---------------------------------------------------------------------------------------
	// Scrollbar
	// ---------------------------------------------------------------------------------------

	private int scrollbarTrackHeight() {
		return Math.max(0, scrollbarTrackBottom - scrollbarTrackTop);
	}

	private int scrollbarMaxScroll() {
		return Math.max(0, results.size() - visibleRows);
	}

	private int scrollbarThumbHeight() {
		int trackHeight = scrollbarTrackHeight();
		if (results.size() <= visibleRows) {
			return trackHeight;
		}
		return Math.max(SCROLLBAR_MIN_THUMB_HEIGHT, trackHeight * visibleRows / results.size());
	}

	private int scrollbarThumbY() {
		int maxScroll = scrollbarMaxScroll();
		if (maxScroll == 0) {
			return scrollbarTrackTop;
		}
		int travel = scrollbarTrackHeight() - scrollbarThumbHeight();
		return scrollbarTrackTop + travel * scrollOffset / maxScroll;
	}

	private boolean isOverScrollbarColumn(double mouseX, double mouseY) {
		return mouseX >= scrollbarColumnX && mouseX <= scrollbarColumnX + SIDE_BUTTON_SIZE
			&& mouseY >= scrollbarTrackTop && mouseY <= scrollbarTrackBottom;
	}

	private boolean isOverScrollbarThumb(double mouseX, double mouseY) {
		int barX = scrollbarColumnX + (SIDE_BUTTON_SIZE - SCROLLBAR_WIDTH) / 2;
		int thumbY = scrollbarThumbY();
		int thumbHeight = scrollbarThumbHeight();
		return mouseX >= barX && mouseX <= barX + SCROLLBAR_WIDTH && mouseY >= thumbY && mouseY <= thumbY + thumbHeight;
	}

	/** Shared by both drag-to-scroll and click-to-jump: positions the thumb's top at {@code mouseY - grabOffset}. */
	private void updateScrollbarDrag(double mouseY) {
		int maxScroll = scrollbarMaxScroll();
		if (maxScroll <= 0) {
			scrollOffset = 0;
			return;
		}
		int travel = scrollbarTrackHeight() - scrollbarThumbHeight();
		if (travel <= 0) {
			scrollOffset = 0;
			return;
		}
		double thumbTop = mouseY - scrollbarDragGrabOffsetY;
		double clamped = Math.max(scrollbarTrackTop, Math.min(scrollbarTrackTop + travel, thumbTop));
		scrollOffset = (int) Math.round((clamped - scrollbarTrackTop) / travel * maxScroll);
	}

	private void renderScrollbar(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
		if (scrollbarTrackHeight() <= 0) {
			return;
		}
		int barX = scrollbarColumnX + (SIDE_BUTTON_SIZE - SCROLLBAR_WIDTH) / 2;
		graphics.fill(barX, scrollbarTrackTop, barX + SCROLLBAR_WIDTH, scrollbarTrackBottom, COLOR_SCROLLBAR_TRACK);

		int thumbHeight = scrollbarThumbHeight();
		int thumbY = scrollbarThumbY();
		boolean active = draggingScrollbar || isOverScrollbarThumb(mouseX, mouseY);
		graphics.fill(barX, thumbY, barX + SCROLLBAR_WIDTH, thumbY + thumbHeight,
			active ? COLOR_ACCENT : COLOR_SCROLLBAR_THUMB);
	}

	// ---------------------------------------------------------------------------------------
	// Dimension filter buttons (left of the table)
	// ---------------------------------------------------------------------------------------

	private int filterButtonY(int index) {
		return filterColumnTopY + index * (FILTER_BUTTON_SIZE + FILTER_BUTTON_GAP);
	}

	private boolean isOverFilterButton(int index, double mouseX, double mouseY) {
		int by = filterButtonY(index);
		return mouseX >= filterColumnX && mouseX < filterColumnX + FILTER_BUTTON_SIZE
			&& mouseY >= by && mouseY < by + FILTER_BUTTON_SIZE;
	}

	private void renderDimensionFilters(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
		for (int i = 0; i < FILTER_DIMENSIONS.length; i++) {
			int by = filterButtonY(i);
			boolean enabled = dimensionFilterEnabled[i];
			boolean hovered = isOverFilterButton(i, mouseX, mouseY);

			int bg = enabled ? (hovered ? 0x80E5C77B : 0x50E5C77B) : (hovered ? COLOR_ROW_HOVER : COLOR_ROW_BG);
			graphics.fill(filterColumnX, by, filterColumnX + FILTER_BUTTON_SIZE, by + FILTER_BUTTON_SIZE, bg);
			if (enabled) {
				graphics.fill(filterColumnX, by, filterColumnX + FILTER_BUTTON_SIZE, by + 2, COLOR_ACCENT);
			}

			int iconInset = (FILTER_BUTTON_SIZE - ICON_SIZE) / 2;
			graphics.item(stackForBlockId(FILTER_ICON_BLOCKS[i]), filterColumnX + iconInset, by + iconInset);
			if (!enabled) {
				// Dims the icon so a disabled filter clearly reads as "off" without needing a
				// separate greyscale item render.
				graphics.fill(filterColumnX, by, filterColumnX + FILTER_BUTTON_SIZE, by + FILTER_BUTTON_SIZE, 0x90101010);
			}

			if (hovered) {
				Component stateComponent = Component.translatable(
					enabled ? "chestatlas.search.filter.state_on" : "chestatlas.search.filter.state_off");
				Component tooltip = Component.translatable(FILTER_LABEL_KEYS[i]).append(": ").append(stateComponent);
				graphics.setTooltipForNextFrame(this.font, tooltip, mouseX, mouseY);
			}
		}
	}

	private boolean handleDimensionFilterClick(double mouseX, double mouseY) {
		for (int i = 0; i < FILTER_DIMENSIONS.length; i++) {
			if (isOverFilterButton(i, mouseX, mouseY)) {
				dimensionFilterEnabled[i] = !dimensionFilterEnabled[i];
				refresh();
				return true;
			}
		}
		return false;
	}

	private void activateRow(int rowIndex) {
		int index = scrollOffset + rowIndex;
		if (index < 0 || index >= results.size()) {
			return;
		}
		SearchResult result = results.get(index);
		ContainerEntry entry = result.entry();
		if (!entry.isSynthetic) {
			ChestAtlasClient.waypointManager.set(entry.dimension, entry.x, entry.y, entry.z,
				result.item().displayName, shortContainerName(entry.containerType),
				result.item().itemId, result.item().variantKey);
		}
		this.onClose();
	}

	private boolean isArmedForDeletion(ContainerEntry entry) {
		return armedForDeletion != null && armedForDeletion.equals(entry.location())
			&& System.currentTimeMillis() - armedAtMillis <= DELETE_CONFIRM_TIMEOUT_MILLIS;
	}

	/**
	 * First right-click arms the row's whole container entry (every item logged at that location,
	 * not just the clicked row); a second right-click on the same entry within the timeout confirms
	 * the removal. This mirrors the "click again to confirm" pattern already used by the settings
	 * screen's clear-index button.
	 */
	private void handleDeleteClick(int rowIndex) {
		int index = scrollOffset + rowIndex;
		if (index < 0 || index >= results.size()) {
			return;
		}
		ContainerEntry entry = results.get(index).entry();
		ContainerLocation location = entry.location();
		if (isArmedForDeletion(entry)) {
			ChestAtlasClient.containerIndex.remove(location);
			ChestAtlasClient.storage.scheduleSave(ChestAtlasClient.containerIndex);
			armedForDeletion = null;
			refresh();
		} else {
			armedForDeletion = location;
			armedAtMillis = System.currentTimeMillis();
		}
	}

	//? if <1.21.9 {
	/*@Override
	public boolean mouseClicked(double mouseX, double mouseY, int button) {
	if (button == 0) {
		if (handleHeaderClick(mouseX, mouseY)) {
			return true;
		}
		if (handleDimensionFilterClick(mouseX, mouseY)) {
			return true;
		}
		if (isOverScrollbarColumn(mouseX, mouseY)) {
			if (isOverScrollbarThumb(mouseX, mouseY)) {
				draggingScrollbar = true;
				scrollbarDragGrabOffsetY = mouseY - scrollbarThumbY();
			} else {
				draggingScrollbar = true;
				scrollbarDragGrabOffsetY = scrollbarThumbHeight() / 2.0;
				updateScrollbarDrag(mouseY);
			}
			return true;
		}
	}

	for (int i = 0; i < visibleRows; i++) {
		if (isRowHovered(i, (int) mouseX, (int) mouseY)) {
			if (button == 0) {
				activateRow(i);
				return true;
			} else if (button == 1) {
				handleDeleteClick(i);
				return true;
			}
			break;
		}
	}
	return super.mouseClicked(mouseX, mouseY, button);
	}

	@Override
	public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
	if (draggingScrollbar) {
		updateScrollbarDrag(mouseY);
		return true;
	}
	return super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
	}
	*///?} else {
	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		if (event.button() == 0) {
			if (handleHeaderClick(event.x(), event.y())) {
				return true;
			}
			if (handleDimensionFilterClick(event.x(), event.y())) {
				return true;
			}
			if (isOverScrollbarColumn(event.x(), event.y())) {
				if (isOverScrollbarThumb(event.x(), event.y())) {
					draggingScrollbar = true;
					scrollbarDragGrabOffsetY = event.y() - scrollbarThumbY();
				} else {
					draggingScrollbar = true;
					scrollbarDragGrabOffsetY = scrollbarThumbHeight() / 2.0;
					updateScrollbarDrag(event.y());
				}
				return true;
			}
		}

		for (int i = 0; i < visibleRows; i++) {
			if (isRowHovered(i, (int) event.x(), (int) event.y())) {
				if (event.button() == 0) {
					activateRow(i);
					return true;
				} else if (event.button() == 1) {
					handleDeleteClick(i);
					return true;
				}
				break;
			}
		}
		return super.mouseClicked(event, doubleClick);
	}

	@Override
	public boolean mouseDragged(MouseButtonEvent event, double dragX, double dragY) {
		if (draggingScrollbar) {
			updateScrollbarDrag(event.y());
			return true;
		}
		return super.mouseDragged(event, dragX, dragY);
	}
	//?}

	//? if <1.21.9 {
	/*@Override
	public boolean mouseReleased(double mouseX, double mouseY, int button) {
	if (draggingScrollbar && button == 0) {
		draggingScrollbar = false;
		return true;
	}
	return super.mouseReleased(mouseX, mouseY, button);
	}
	*///?} else {
	@Override
	public boolean mouseReleased(MouseButtonEvent event) {
		if (draggingScrollbar && event.button() == 0) {
			draggingScrollbar = false;
			return true;
		}
		return super.mouseReleased(event);
	}
	//?}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
		if (mouseX >= listX && mouseX <= listX + listWidth && mouseY >= LIST_TOP) {
			scroll(scrollY > 0 ? -1 : 1);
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
		// Plain dark overlay instead of Screen#extractBackground()'s blur path: the base Screen
		// implementation (invoked via super below) already extracts its own background, and
		// calling extractBackground() here too blurs twice in the same frame, which crashes.
		graphics.fill(0, 0, this.width, this.height, 0xC0101010);
		//? if <26.1 {
		/*super.render(graphics, mouseX, mouseY, delta);
		*///?} else
		super.extractRenderState(graphics, mouseX, mouseY, delta);
		String resultsKey = results.size() == 1 ? "chestatlas.search.results_header.singular" : "chestatlas.search.results_header.plural";
		graphics.centeredText(this.font, Component.translatable(resultsKey, results.size()),
			this.width / 2, 8, 0xFFFFFFFF);
		renderHeader(graphics, mouseX, mouseY);
		renderRows(graphics, mouseX, mouseY);
		renderScrollbar(graphics, mouseX, mouseY);
		renderDimensionFilters(graphics, mouseX, mouseY);
		graphics.text(this.font, Component.translatable("chestatlas.search.hint"),
			listX + 90, LIST_TOP + ROW_HEIGHT * visibleRows + 12, COLOR_MUTED);
	}

	@Override
	public void onClose() {
		// removed() can fire during internal lifecycle churn (e.g. re-init) that isn't a real
		// user-driven close, so reset the re-open guard here instead, where it only fires for
		// genuine dismissal (Escape, or our own explicit calls).
		ChestAtlasClient.LOGGER.info("SearchScreen.onClose() - clearing guard");
		ChestAtlasClient.searchScreenOpen = false;
		super.onClose();
	}

	@Override
	public void removed() {
		ChestAtlasClient.LOGGER.info("SearchScreen.removed() fired");
		super.removed();
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}
}
