package com.chestatlas.data;

import java.util.ArrayList;
import java.util.List;

/** One remembered container location and its last-scanned contents. */
public final class ContainerEntry {
	public String dimension;
	public int x;
	public int y;
	public int z;
	public String containerType;
	public boolean isDoubleChest;
	/** True for position-less shared containers (currently only the ender chest). */
	public boolean isSynthetic;
	public long lastSeenUtcMillis;
	public List<IndexedItem> items = new ArrayList<>();

	public ContainerEntry() {
	}

	public ContainerLocation location() {
		return isSynthetic ? ContainerLocation.synthetic(dimension) : new ContainerLocation(dimension, x, y, z);
	}

	public boolean isEmpty() {
		return items.isEmpty();
	}

	/**
	 * Adds to an existing matching variant's count, or appends a new row. {@code nestedIn} is part
	 * of the matching key so e.g. loose dirt and dirt inside a shulker box never merge.
	 */
	public void addOrMerge(String itemId, String displayName, int count, String variantKey, List<PortableRef> nestedIn,
			String stackNbt, List<String> enchantmentNames) {
		for (IndexedItem existing : items) {
			if (existing.sameVariant(itemId, variantKey, nestedIn)) {
				existing.count += count;
				return;
			}
		}
		items.add(new IndexedItem(itemId, displayName, count, variantKey, nestedIn, stackNbt, enchantmentNames));
	}
}
