package com.chestatlas.data;

import java.util.ArrayList;
import java.util.List;

/**
 * One distinct item variant summarized within a single container entry.
 * {@code variantKey} distinguishes e.g. an enchanted sword from a plain one so they
 * are never silently merged, while {@code itemId} alone is what free-text search matches against.
 */
public final class IndexedItem {
	public String itemId;
	public String displayName;
	public int count;
	public String variantKey;
	/**
	 * Chain of portable containers (shulker box, bundle, ...) this item sits inside, outermost
	 * first. Empty if the item sits directly in the entry's own container.
	 */
	public List<PortableRef> nestedIn = new ArrayList<>();
	/**
	 * SNBT encoding of the full stack (item, count, and every data component) captured at scan
	 * time, via {@link com.chestatlas.client.event.ItemStackCodec}. Lets the search screen
	 * reconstruct the real stack and render its actual vanilla tooltip (enchantments, lore, ...).
	 * Null for entries saved before this field existed.
	 */
	public String stackNbt;
	/**
	 * Localized names of every enchantment on the item (applied or, for an enchanted book, merely
	 * stored), e.g. "Sharpness V" — captured at scan time so {@link #matchesSearch} can match a
	 * query like "sharpness" against enchanted items, not just items literally named that.
	 */
	public List<String> enchantmentNames = new ArrayList<>();

	public IndexedItem() {
	}

	public IndexedItem(String itemId, String displayName, int count, String variantKey, List<PortableRef> nestedIn,
			String stackNbt, List<String> enchantmentNames) {
		this.itemId = itemId;
		this.displayName = displayName;
		this.count = count;
		this.variantKey = variantKey == null ? "" : variantKey;
		this.nestedIn = nestedIn == null ? new ArrayList<>() : nestedIn;
		this.stackNbt = stackNbt;
		this.enchantmentNames = enchantmentNames == null ? new ArrayList<>() : enchantmentNames;
	}

	public boolean sameVariant(String otherItemId, String otherVariantKey, List<PortableRef> otherNestedIn) {
		if (!itemId.equals(otherItemId) || !variantKey.equals(otherVariantKey == null ? "" : otherVariantKey)) {
			return false;
		}
		return samePath(nestedIn, otherNestedIn == null ? List.of() : otherNestedIn);
	}

	private static boolean samePath(List<PortableRef> a, List<PortableRef> b) {
		if (a.size() != b.size()) {
			return false;
		}
		for (int i = 0; i < a.size(); i++) {
			if (!a.get(i).sameAs(b.get(i))) {
				return false;
			}
		}
		return true;
	}

	/**
	 * {@code displayName} is the item's hover name captured at scan time, which is already the
	 * client's localized name (or a custom name) — no separate localization lookup is needed.
	 * Also matches against enchantment names, so a query like "sharpness" finds both items
	 * literally named that (e.g. an enchanted book) and items enchanted with it (e.g. a sword).
	 */
	public boolean matchesSearch(String query) {
		if (query.isEmpty()) {
			return true;
		}
		String q = query.toLowerCase();
		if (itemId.toLowerCase().contains(q) || (displayName != null && displayName.toLowerCase().contains(q))) {
			return true;
		}
		for (String enchantmentName : enchantmentNames) {
			if (enchantmentName.toLowerCase().contains(q)) {
				return true;
			}
		}
		return false;
	}
}
