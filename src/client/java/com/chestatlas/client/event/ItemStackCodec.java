package com.chestatlas.client.event;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.nbt.TagParser;
import net.minecraft.resources.RegistryOps;
import net.minecraft.world.item.ItemStack;

/**
 * Encodes/decodes a full {@link ItemStack} (item, count, and every data component — enchantments,
 * lore, custom name, ...) to/from an SNBT string for persistence. This is what lets the search
 * screen later reconstruct the real stack and render its actual vanilla tooltip, instead of just
 * the bare item name captured at scan time.
 */
public final class ItemStackCodec {
	private ItemStackCodec() {
	}

	public static String encode(ItemStack stack, HolderLookup.Provider registries) {
		RegistryOps<Tag> ops = RegistryOps.create(NbtOps.INSTANCE, registries);
		return ItemStack.CODEC.encodeStart(ops, stack).result().map(Object::toString).orElse(null);
	}

	/**
	 * @return the decoded stack, or {@code null} if {@code snbt} is missing or no longer parses
	 * (e.g. an older index entry saved before this field existed, or an item from a mod that's
	 * since been removed).
	 */
	public static ItemStack decode(String snbt, HolderLookup.Provider registries) {
		if (snbt == null || snbt.isEmpty()) {
			return null;
		}
		try {
			CompoundTag tag = TagParser.parseCompoundFully(snbt);
			RegistryOps<Tag> ops = RegistryOps.create(NbtOps.INSTANCE, registries);
			return ItemStack.CODEC.parse(ops, tag).result().orElse(null);
		} catch (CommandSyntaxException e) {
			return null;
		}
	}
}