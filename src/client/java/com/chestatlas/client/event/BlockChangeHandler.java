package com.chestatlas.client.event;

import com.chestatlas.client.ChestAtlasClient;
import com.chestatlas.data.ContainerIndex;
import com.chestatlas.data.ContainerLocation;
import net.fabricmc.fabric.api.event.client.player.ClientPlayerBlockBreakEvents;
import net.minecraft.core.BlockPos;

/**
 * Removes a container's index entry the moment its block is broken, so a newly placed block at
 * the same position never inherits stale contents.
 *
 * <p>Uses {@link ClientPlayerBlockBreakEvents#AFTER} rather than the server-only
 * {@code PlayerBlockBreakEvents#AFTER} (which never fires with a client-side level, so its
 * {@code isClientSide()} guard would always bail out) — this is the client-side equivalent.
 */
public final class BlockChangeHandler {
	private BlockChangeHandler() {
	}

	public static void register() {
		ClientPlayerBlockBreakEvents.AFTER.register((level, player, pos, state) -> {
			ContainerIndex index = ChestAtlasClient.containerIndex;
			if (index == null) {
				return;
			}
			String dimension = level.dimension().identifier().toString();
			index.remove(new ContainerLocation(dimension, pos.getX(), pos.getY(), pos.getZ()));

			BlockPos canonical = ChestGeometry.canonicalize(state, pos);
			if (!canonical.equals(pos)) {
				index.remove(new ContainerLocation(dimension, canonical.getX(), canonical.getY(), canonical.getZ()));
			}
			ChestAtlasClient.storage.scheduleSave(index);
		});
	}
}
