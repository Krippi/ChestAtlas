package com.chestatlas.data;

/** One portable container (shulker box, bundle, ...) in an item's nesting chain. */
public final class PortableRef {
	public String itemId;
	public String displayName;
	public String variantKey;

	public PortableRef() {
	}

	public PortableRef(String itemId, String displayName, String variantKey) {
		this.itemId = itemId;
		this.displayName = displayName;
		this.variantKey = variantKey == null ? "" : variantKey;
	}

	public boolean sameAs(PortableRef other) {
		return itemId.equals(other.itemId) && variantKey.equals(other.variantKey);
	}
}