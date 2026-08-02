package com.chestatlas.data;

import java.util.Objects;

/** Canonical, hashable key for a container's position within a dimension. Used as the index map key. */
public final class ContainerLocation {
	public final String dimension;
	public final int x;
	public final int y;
	public final int z;

	public ContainerLocation(String dimension, int x, int y, int z) {
		this.dimension = dimension;
		this.x = x;
		this.y = y;
		this.z = z;
	}

	/** Pseudo-location for shared, position-less containers such as the ender chest. */
	public static ContainerLocation synthetic(String key) {
		return new ContainerLocation(key, 0, 0, 0);
	}

	@Override
	public boolean equals(Object o) {
		if (this == o) return true;
		if (!(o instanceof ContainerLocation other)) return false;
		return x == other.x && y == other.y && z == other.z && dimension.equals(other.dimension);
	}

	@Override
	public int hashCode() {
		return Objects.hash(dimension, x, y, z);
	}

	@Override
	public String toString() {
		return dimension + "@" + x + "," + y + "," + z;
	}
}
