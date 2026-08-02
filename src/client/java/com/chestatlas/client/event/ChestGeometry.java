package com.chestatlas.client.event;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.ChestType;

/** Canonicalizes double chests to a single, deterministic position regardless of which half was opened/broken. */
public final class ChestGeometry {
	private ChestGeometry() {
	}

	/** @return the canonical position, or {@code pos} unchanged if this isn't half of a double chest. */
	public static BlockPos canonicalize(BlockState state, BlockPos pos) {
		BlockPos neighbor = otherHalf(state, pos);
		return neighbor == null ? pos : lexMin(pos, neighbor);
	}

	/** @return the position of the other half of the double chest {@code pos} belongs to, or {@code null} if it's a single chest. */
	public static BlockPos otherHalf(BlockState state, BlockPos pos) {
		if (!state.hasProperty(BlockStateProperties.CHEST_TYPE)) {
			return null;
		}
		ChestType type = state.getValue(BlockStateProperties.CHEST_TYPE);
		if (type == ChestType.SINGLE) {
			return null;
		}
		Direction facing = state.getValue(BlockStateProperties.HORIZONTAL_FACING);
		Direction neighborDir = type == ChestType.LEFT ? facing.getClockWise() : facing.getCounterClockWise();
		return pos.relative(neighborDir);
	}

	public static boolean isDouble(BlockState state) {
		return state.hasProperty(BlockStateProperties.CHEST_TYPE)
			&& state.getValue(BlockStateProperties.CHEST_TYPE) != ChestType.SINGLE;
	}

	private static BlockPos lexMin(BlockPos a, BlockPos b) {
		if (a.getX() != b.getX()) return a.getX() < b.getX() ? a : b;
		if (a.getZ() != b.getZ()) return a.getZ() < b.getZ() ? a : b;
		return a.getY() <= b.getY() ? a : b;
	}
}
