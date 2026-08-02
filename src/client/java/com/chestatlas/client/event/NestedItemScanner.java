package com.chestatlas.client.event;

import com.chestatlas.data.PortableRef;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.BundleContents;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.ItemEnchantments;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

/**
 * Walks a container's stacks and recurses into any shulker box / bundle contents found among
 * them, since MC stores those directly as data components on the stack itself (no need to open
 * the portable container to read what's inside).
 */
public final class NestedItemScanner {
	/** Vanilla disallows shulker-in-shulker and bundle-in-bundle, so real nesting never gets deep; this is just a safety net. */
	private static final int MAX_DEPTH = 4;

	private NestedItemScanner() {
	}

	@FunctionalInterface
	public interface LeafVisitor {
		/** @param path the chain of portable containers {@code stack} sits inside, outermost first; empty if top-level. */
		void visit(ItemStack stack, List<PortableRef> path);
	}

	/** Visits every stack directly in {@code stacks}, then recurses into any of their nested contents. */
	public static void forEach(Iterable<ItemStack> stacks, LeafVisitor visitor) {
		for (ItemStack stack : stacks) {
			visit(stack, List.of(), visitor, 0);
		}
	}

	private static void visit(ItemStack stack, List<PortableRef> path, LeafVisitor visitor, int depth) {
		if (stack.isEmpty()) {
			return;
		}
		visitor.visit(stack, path);
		if (depth >= MAX_DEPTH) {
			return;
		}
		List<ItemStack> nested = nestedContentsOf(stack);
		if (nested.isEmpty()) {
			return;
		}
		List<PortableRef> childPath = new ArrayList<>(path);
		childPath.add(refFor(stack));
		for (ItemStack inner : nested) {
			visit(inner, childPath, visitor, depth + 1);
		}
	}

	/** @return the items directly inside {@code stack} (shulker box or bundle contents), or an empty list. */
	public static List<ItemStack> nestedContentsOf(ItemStack stack) {
		ItemContainerContents container = stack.get(DataComponents.CONTAINER);
		if (container != null) {
			return container.nonEmptyItemCopyStream().toList();
		}
		BundleContents bundle = stack.get(DataComponents.BUNDLE_CONTENTS);
		if (bundle != null) {
			return bundle.itemCopyStream().toList();
		}
		return List.of();
	}

	/** @return true if {@code stack} itself, or anything nested inside it (recursively), matches. */
	public static boolean containsMatch(ItemStack stack, String itemId, String variantKey) {
		if (stackMatches(stack, itemId, variantKey)) {
			return true;
		}
		for (ItemStack inner : nestedContentsOf(stack)) {
			if (containsMatch(inner, itemId, variantKey)) {
				return true;
			}
		}
		return false;
	}

	public static boolean stackMatches(ItemStack stack, String itemId, String variantKey) {
		if (stack.isEmpty()) {
			return false;
		}
		String stackItemId = BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
		if (!stackItemId.equals(itemId)) {
			return false;
		}
		String stackVariant = variantKeyFor(stack);
		return stackVariant.equals(variantKey == null ? "" : variantKey);
	}

	/**
	 * A canonical, content-based key for the stack's non-default components (enchantments, custom
	 * name, ...), stable across game restarts — unlike {@code stack.getComponents().hashCode()},
	 * which combines in identity-hash-derived terms from fastutil's reference-keyed patch map, so it
	 * produces a *different* value for the exact same logical item every time the JVM restarts. That
	 * broke cross-session matching entirely (e.g. tracking an item logged in an earlier session and
	 * highlighting it now never matched). Entries are explicitly sorted by their registry id since
	 * the patch map's own iteration order is hash-bucket order, not insertion order, and therefore
	 * isn't guaranteed stable across restarts either.
	 */
	public static String variantKeyFor(ItemStack stack) {
		DataComponentPatch patch = stack.getComponentsPatch();
		if (patch.isEmpty()) {
			return "";
		}
		return patch.entrySet().stream()
			.map(entry -> componentTypeId(entry.getKey()) + "=" + entry.getValue())
			.sorted()
			.collect(Collectors.joining(";"));
	}

	private static String componentTypeId(DataComponentType<?> type) {
		Identifier id = BuiltInRegistries.DATA_COMPONENT_TYPE.getKey(type);
		return id == null ? type.toString() : id.toString();
	}

	public static PortableRef refFor(ItemStack stack) {
		String itemId = BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
		String displayName = stack.getHoverName().getString();
		return new PortableRef(itemId, displayName, variantKeyFor(stack));
	}

	/**
	 * Localized names (e.g. "Sharpness V") of every enchantment on the stack — both actually
	 * applied ({@link DataComponents#ENCHANTMENTS}, e.g. a sword) and merely stored
	 * ({@link DataComponents#STORED_ENCHANTMENTS}, e.g. an enchanted book) — captured at scan time
	 * so search can later match on enchantment name without needing to decode the stack again.
	 */
	public static List<String> enchantmentNamesFor(ItemStack stack) {
		List<String> names = new ArrayList<>();
		collectEnchantmentNames(stack.get(DataComponents.ENCHANTMENTS), names);
		collectEnchantmentNames(stack.get(DataComponents.STORED_ENCHANTMENTS), names);
		return names;
	}

	private static void collectEnchantmentNames(ItemEnchantments enchantments, List<String> out) {
		if (enchantments == null || enchantments.isEmpty()) {
			return;
		}
		for (Holder<Enchantment> holder : enchantments.keySet()) {
			int level = enchantments.getLevel(holder);
			out.add(Enchantment.getFullname(holder, level).getString());
		}
	}
}