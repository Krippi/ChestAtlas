package com.chestatlas.client.event;

import com.chestatlas.client.ChestAtlasClient;
import com.chestatlas.client.ChestAtlasKeybinds;
import com.chestatlas.config.ChestAtlasConfig;
import com.chestatlas.data.ContainerEntry;
import com.chestatlas.data.ContainerIndex;
import com.chestatlas.data.ContainerLocation;
import com.chestatlas.waypoint.WaypointManager;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.event.player.AttackBlockCallback;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.NonNullList;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.List;

/**
 * Captures the position a player is about to interact with (before the screen exists), then
 * scans the backing container on screen close. Never runs on tick; cheap by construction.
 *
 * <p>Items are read from the open screen's {@link AbstractContainerMenu} slots rather than
 * {@code Level#getBlockEntity}: in singleplayer the client and integrated server are still
 * separate logical sides communicating over packets, so the client's world block entity is not
 * guaranteed to reflect contents placed during the current menu session. The menu's slots are
 * exactly what the GUI itself renders from, so they're always live.
 */
public final class ContainerTrackingHandler {
	private static final long PENDING_TIMEOUT_MILLIS = 500L;

	private static BlockPos pendingPos;
	private static long pendingAtMillis;

	private ContainerTrackingHandler() {
	}

	public static void register() {
		UseBlockCallback.EVENT.register(ContainerTrackingHandler::onUseBlock);
		AttackBlockCallback.EVENT.register(ContainerTrackingHandler::onAttackBlock);
		ScreenEvents.AFTER_INIT.register(ContainerTrackingHandler::onScreenInit);
	}

	private static InteractionResult onUseBlock(net.minecraft.world.entity.player.Player player, net.minecraft.world.level.Level level,
			net.minecraft.world.InteractionHand hand, net.minecraft.world.phys.BlockHitResult hitResult) {
		if (!level.isClientSide()) {
			return InteractionResult.PASS;
		}
		if (ChestAtlasKeybinds.blacklistModifier.isDown()) {
			toggleContainerBlacklist(level, hitResult.getBlockPos());
			return InteractionResult.FAIL;
		}
		pendingPos = hitResult.getBlockPos();
		pendingAtMillis = System.currentTimeMillis();
		return InteractionResult.PASS;
	}

	/** Left-click counterpart of {@link #onUseBlock}: same modifier-held toggle, but cancels the attack (so it never starts breaking the block) instead of cancelling an open. */
	private static InteractionResult onAttackBlock(net.minecraft.world.entity.player.Player player, net.minecraft.world.level.Level level,
			net.minecraft.world.InteractionHand hand, BlockPos pos, net.minecraft.core.Direction direction) {
		if (level.isClientSide() && ChestAtlasKeybinds.blacklistModifier.isDown()) {
			toggleContainerBlacklist(level, pos);
			return InteractionResult.FAIL;
		}
		return InteractionResult.PASS;
	}

	/**
	 * Toggles {@code pos} in the specific-container blacklist, keyed the same way {@link
	 * ContainerEntry#location()} would key it — an ender chest always toggles the single shared
	 * synthetic entry (0,0,0 in the "ender_chest" pseudo-dimension) rather than its own block
	 * position, since every ender chest already shares one logical container in the index.
	 * Doesn't require the block to already be tracked, or even be a container at all: blacklisting
	 * an irrelevant block is harmless since it will simply never match anything scanAndStore looks up.
	 */
	private static void toggleContainerBlacklist(net.minecraft.world.level.Level level, BlockPos pos) {
		BlockState state = level.getBlockState(pos);
		if (state.isAir()) {
			return;
		}
		boolean isEnderChest = state.is(Blocks.ENDER_CHEST);
		String dimension = isEnderChest ? "ender_chest" : level.dimension().identifier().toString();
		BlockPos canonicalPos = isEnderChest ? BlockPos.ZERO : ChestGeometry.canonicalize(state, pos);
		String containerType = BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString();

		ChestAtlasConfig config = ChestAtlasClient.config;
		boolean nowBlacklisted = config.toggleBlacklistedContainer(
			dimension, canonicalPos.getX(), canonicalPos.getY(), canonicalPos.getZ(), containerType);
		config.save();

		if (nowBlacklisted) {
			ContainerLocation location = new ContainerLocation(dimension, canonicalPos.getX(), canonicalPos.getY(), canonicalPos.getZ());
			ChestAtlasClient.containerIndex.remove(location);
			ChestAtlasClient.storage.scheduleSave(ChestAtlasClient.containerIndex);
		}

		if (Minecraft.getInstance().player != null) {
			Component message = Component.translatable(
				nowBlacklisted ? "chestatlas.message.container_blacklisted" : "chestatlas.message.container_unblacklisted");
			//? if <26.1 {
			/*Minecraft.getInstance().player.displayClientMessage(message, true);
			*///?} else
			Minecraft.getInstance().player.sendOverlayMessage(message);
		}
	}

	private static void onScreenInit(Minecraft client, Screen screen, int scaledWidth, int scaledHeight) {
		if (pendingPos == null) {
			return;
		}
		BlockPos pos = pendingPos;
		pendingPos = null;
		if (System.currentTimeMillis() - pendingAtMillis > PENDING_TIMEOUT_MILLIS) {
			return;
		}
		ClientLevel level = client.level;
		if (level == null || client.player == null) {
			return;
		}

		if (!(screen instanceof AbstractContainerScreen<?> containerScreen)) {
			return;
		}

		// Must run before any waypointManager.clear() below (e.g. from opening the exact tracked
		// container) since it needs the still-active waypoint's tracked item identity.
		maybeHighlightTrackedItem(containerScreen);

		BlockState state = level.getBlockState(pos);
		boolean isEnderChest = state.is(Blocks.ENDER_CHEST);

		if (isEnderChest && !ChestAtlasClient.config.trackEnderChests) {
			return;
		}

		String containerType = BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString();
		String dimension = level.dimension().identifier().toString();
		boolean isDouble = !isEnderChest && ChestGeometry.isDouble(state);
		BlockPos canonicalPos = isEnderChest ? pos : ChestGeometry.canonicalize(state, pos);

		// Opening the actually-tracked container is a far more reliable "found it" signal than mere
		// proximity, so clear the waypoint here regardless of the arrival-radius config option.
		if (ChestAtlasClient.waypointManager.targets(dimension, canonicalPos.getX(), canonicalPos.getY(), canonicalPos.getZ())) {
			ChestAtlasClient.waypointManager.clear();
		}

		if (ChestAtlasClient.config.isContainerTypeBlacklisted(containerType)
				|| ChestAtlasClient.config.isContainerBlacklisted(dimension, canonicalPos.getX(), canonicalPos.getY(), canonicalPos.getZ())) {
			return;
		}

		ScreenEvents.remove(screen).register(closedScreen -> scanAndStore(
			closedScreen, level, dimension, canonicalPos, containerType, isDouble, isEnderChest));
	}

	private static void scanAndStore(Screen screen, ClientLevel level, String dimension, BlockPos pos,
			String containerType, boolean isDouble, boolean isSynthetic) {
		if (!ChestAtlasClient.loggingEnabled) {
			return;
		}
		ContainerIndex index = ChestAtlasClient.containerIndex;
		if (index == null) {
			return;
		}

		ContainerEntry entry = new ContainerEntry();
		entry.dimension = isSynthetic ? "ender_chest" : dimension;
		entry.x = pos.getX();
		entry.y = pos.getY();
		entry.z = pos.getZ();
		entry.containerType = containerType;
		entry.isDoubleChest = isDouble;
		entry.isSynthetic = isSynthetic;
		entry.lastSeenUtcMillis = System.currentTimeMillis();

		NestedItemScanner.forEach(collectContainerStacks(screen), (stack, path) -> {
			String itemId = BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
			if (ChestAtlasClient.config.isItemBlacklisted(itemId)) {
				return;
			}
			String displayName = stack.getHoverName().getString();
			String variantKey = NestedItemScanner.variantKeyFor(stack);
			String stackNbt = ItemStackCodec.encode(stack, level.registryAccess());
			List<String> enchantmentNames = NestedItemScanner.enchantmentNamesFor(stack);
			entry.addOrMerge(itemId, displayName, stack.getCount(), variantKey, path, stackNbt, enchantmentNames);
		});

		ContainerLocation location = entry.location();
		if (entry.isEmpty()) {
			ChestAtlasClient.LOGGER.info("scanAndStore: container at {} is empty, removing entry", location);
			index.remove(location);
		} else {
			ChestAtlasClient.LOGGER.info("scanAndStore: storing {} item row(s) at {}", entry.items.size(), location);
			index.put(entry);
		}
		ChestAtlasClient.storage.scheduleSave(index);
	}

	/**
	 * Reads from the open screen's menu slots rather than {@code player.getEnderChestInventory()}
	 * for the ender chest case too, which keeps it consistent with every other container since that
	 * client-side inventory reference isn't reliably kept in sync with the menu's own networked slot
	 * contents.
	 */
	private static Iterable<ItemStack> collectContainerStacks(Screen screen) {
		List<ItemStack> stacks = new ArrayList<>();
		for (Slot slot : containerOwnSlots(screen)) {
			stacks.add(slot.getItem());
		}
		return stacks;
	}

	/**
	 * Only the leading run of slots that share the same backing {@link Container} as the very
	 * first slot are the container's own slots — the rest belong to the player's inventory, which
	 * every vanilla container menu appends after its own slots.
	 */
	private static List<Slot> containerOwnSlots(Screen screen) {
		if (!(screen instanceof AbstractContainerScreen<?> containerScreen)) {
			return List.of();
		}
		AbstractContainerMenu menu = containerScreen.getMenu();
		NonNullList<Slot> slots = menu.slots;
		if (slots.isEmpty()) {
			return List.of();
		}

		Container backing = slots.get(0).container;
		List<Slot> ownSlots = new ArrayList<>();
		for (Slot slot : slots) {
			if (slot.container != backing) {
				break;
			}
			ownSlots.add(slot);
		}
		return ownSlots;
	}

	/**
	 * Called once the player physically arrives at a tracked waypoint. There is no way to notice a
	 * container being destroyed while its chunk isn't loaded — by someone else on a server, by an
	 * explosion, or by any other means the local {@link BlockChangeHandler} can't observe — so the
	 * only reliable moment to catch a stale entry is when the player is standing right on top of it
	 * and the chunk is guaranteed loaded.
	 */
	public static void validateStillExists(ClientLevel level, String dimension, int x, int y, int z) {
		ContainerIndex index = ChestAtlasClient.containerIndex;
		if (index == null) {
			return;
		}
		ContainerLocation location = new ContainerLocation(dimension, x, y, z);
		ContainerEntry entry = index.get(location);
		if (entry == null || entry.isSynthetic) {
			return;
		}

		BlockState state = level.getBlockState(new BlockPos(x, y, z));
		String currentBlockType = BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString();
		boolean sameBlock = currentBlockType.equals(entry.containerType);
		boolean doubleChestMismatch = sameBlock && entry.isDoubleChest && !ChestGeometry.isDouble(state);

		if (!sameBlock || doubleChestMismatch) {
			ChestAtlasClient.LOGGER.info("validateStillExists: container at {} no longer matches (expected {}, found {}), removing stale entry",
				location, entry.containerType, currentBlockType);
			index.remove(location);
			ChestAtlasClient.storage.scheduleSave(index);
			ChestAtlasClient.waypointManager.disarmHighlight();
			if (Minecraft.getInstance().player != null) {
				Component message = Component.translatable("chestatlas.message.entry_removed");
				//? if <26.1 {
				/*Minecraft.getInstance().player.displayClientMessage(message, true);
				*///?} else
				Minecraft.getInstance().player.sendOverlayMessage(message);
			}
		}
	}

	private static final int HIGHLIGHT_COLOR = 0xFFE5C77B;
	private static final int HIGHLIGHT_PADDING = 2;
	private static final int NOT_FOUND_COLOR = 0xFFFFAA00;
	/**
	 * Grace period before concluding the search genuinely came up empty, rather than an actual
	 * actionbar/chat message: an actionbar message is easy to miss while looking at a container GUI
	 * (it renders behind/around it, not in it), so this draws directly inside the open container
	 * instead — but the real slot contents only land a packet round-trip after the screen opens
	 * (same reason {@link #scanAndStore} reads on screen close rather than open), so concluding
	 * "not found" needs to wait for that instead of firing on the very first render frame.
	 */
	private static final long NOT_FOUND_DELAY_MILLIS = 400L;

	/**
	 * Searches the very first container opened after a waypoint starts tracking an item — whether
	 * or not it's the actually-tracked container — for that item (recursing into any shulker box /
	 * bundle sitting in its slots). Deliberately position-independent: no need to persist or compare
	 * slot coordinates ahead of time, since the search just runs live against whatever container is
	 * opened.
	 *
	 * <p>The search itself only ever runs until it reaches a verdict — found, or genuinely not
	 * found — and then stops for good. It does <em>not</em> keep re-scanning every frame after that:
	 * if it kept scanning live, taking the just-found item out of its slot (to actually collect it,
	 * the whole point of finding it) would make the search "lose" its match on the next frame and
	 * wrongly flip to showing the "not found" label for an item that very much *was* found. Locking
	 * the verdict in once and reusing it for the rest of the screen's lifetime avoids that entirely.
	 *
	 * <p>The one-shot "first container only" behavior comes from
	 * {@link WaypointManager#consumeHighlightArm()}. Arrival auto-clear deliberately does
	 * <em>not</em> disarm it (see {@link WaypointManager#highlightArmed}), since arrival routinely
	 * happens before the container is even open; user cancel, disconnect, and a stale entry being
	 * removed do disarm it, via {@link WaypointManager#clear()} / {@link WaypointManager#disarmHighlight()}.
	 */
	private static void maybeHighlightTrackedItem(AbstractContainerScreen<?> containerScreen) {
		WaypointManager waypoints = ChestAtlasClient.waypointManager;
		// Deliberately not gated on waypoints.isActive(): arrival auto-clear deactivates the beam
		// (see WaypointManager.maybeAutoClearOnArrival) the instant the player gets close, which is
		// routinely before they've opened the container — the highlight arm outlives that on purpose.
		if (!waypoints.consumeHighlightArm()) {
			return;
		}
		String itemId = waypoints.trackedItemId();
		if (itemId == null) {
			return;
		}
		String variantKey = waypoints.trackedVariantKey();
		ChestAtlasClient.LOGGER.info("maybeHighlightTrackedItem: armed for itemId={} variantKey={} in {}",
			itemId, variantKey, containerScreen.getClass().getSimpleName());

		// The search itself can't run here yet: at AFTER_INIT the menu's slots are still whatever
		// they defaulted to when the screen was constructed, since even in singleplayer the actual
		// contents arrive from the integrated server over a packet a moment later (same reason
		// scanAndStore reads on screen *close* rather than open). Re-searching each frame *until a
		// verdict is reached* means the first frame where the real contents have landed is the one
		// that finds the match — but once found (or once the not-found grace period elapses), the
		// verdict is locked and no further scanning happens; see the method doc for why.
		boolean[] resolved = new boolean[1];
		boolean[] matchFound = new boolean[1];
		Slot[] highlightedSlot = new Slot[1];
		long openedAtMillis = System.currentTimeMillis();
		ScreenEvents.afterExtract(containerScreen).register((closedScreen, graphics, mouseX, mouseY, delta) -> {
			if (!resolved[0]) {
				Slot matchedSlot = findMatchingSlot(containerScreen, itemId, variantKey);
				if (matchedSlot != null) {
					ChestAtlasClient.LOGGER.info("maybeHighlightTrackedItem: found matching slot {} at ({},{})",
						matchedSlot.getContainerSlot(), matchedSlot.x, matchedSlot.y);
					matchFound[0] = true;
					highlightedSlot[0] = matchedSlot;
					resolved[0] = true;
				} else if (System.currentTimeMillis() - openedAtMillis >= NOT_FOUND_DELAY_MILLIS) {
					resolved[0] = true;
				}
			}
			if (resolved[0]) {
				if (matchFound[0]) {
					renderSlotHighlight(containerScreen, graphics, highlightedSlot[0]);
				} else {
					renderNotFoundLabel(containerScreen, graphics);
				}
			}
		});
	}

	private static void renderNotFoundLabel(AbstractContainerScreen<?> screen, GuiGraphicsExtractor graphics) {
		int x = screen.leftPos + screen.imageWidth / 2;
		int y = screen.topPos - 12;
		graphics.centeredText(Minecraft.getInstance().font, Component.translatable("chestatlas.message.item_not_found"),
			x, y, NOT_FOUND_COLOR);
	}

	private static Slot findMatchingSlot(AbstractContainerScreen<?> containerScreen, String itemId, String variantKey) {
		for (Slot slot : containerOwnSlots(containerScreen)) {
			if (NestedItemScanner.containsMatch(slot.getItem(), itemId, variantKey)) {
				return slot;
			}
		}
		return null;
	}

	private static void renderSlotHighlight(AbstractContainerScreen<?> screen, GuiGraphicsExtractor graphics, Slot slot) {
		int x = screen.leftPos + slot.x - HIGHLIGHT_PADDING;
		int y = screen.topPos + slot.y - HIGHLIGHT_PADDING;
		int size = 16 + HIGHLIGHT_PADDING * 2;
		drawBorder(graphics, x, y, size, size, HIGHLIGHT_COLOR);
	}

	/**
	 * Hand-drawn 1px border via four {@code fill} calls instead of GuiGraphics' own
	 * outline method: that one submits to a per-frame deferred batch that's meant to be
	 * flushed at the end of the screen's own render pass, but this highlight is drawn from
	 * a Fabric {@code ScreenEvents.afterRender} callback that fires after that flush point —
	 * which showed up in-game as a corrupted partial box (only two corner triangles) instead
	 * of a full rectangle. {@code fill} draws immediately, so it isn't affected by that timing.
	 */
	private static void drawBorder(GuiGraphicsExtractor graphics, int x, int y, int width, int height, int color) {
		graphics.fill(x, y, x + width, y + 1, color);
		graphics.fill(x, y + height - 1, x + width, y + height, color);
		graphics.fill(x, y + 1, x + 1, y + height - 1, color);
		graphics.fill(x + width - 1, y + 1, x + width, y + height - 1, color);
	}
}
