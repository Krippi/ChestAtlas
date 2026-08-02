package com.chestatlas.config;

/**
 * One explicitly excluded container location. Deliberately separate from {@link
 * com.chestatlas.data.ContainerLocation} (same shape, different package) since config persistence
 * and the container index are unrelated concerns — this stays a plain Gson-friendly bean (no-arg
 * constructor, mutable fields) independent of how the index models locations.
 */
public final class BlacklistedContainer {
	public String dimension;
	public int x;
	public int y;
	public int z;

	public BlacklistedContainer() {
	}

	public BlacklistedContainer(String dimension, int x, int y, int z) {
		this.dimension = dimension;
		this.x = x;
		this.y = y;
		this.z = z;
	}

	public boolean matches(String dimension, int x, int y, int z) {
		return this.x == x && this.y == y && this.z == z && this.dimension.equals(dimension);
	}
}
