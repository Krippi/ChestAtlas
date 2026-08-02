package com.chestatlas.waypoint;

/**
 * Holds the single active waypoint target. Deliberately free of any Minecraft type so it can be
 * unit-tested and reused from the HUD overlay, beam renderer, and search screen alike; callers
 * pass in whatever player position/dimension they have on hand.
 */
public final class WaypointManager {
	private static final double ARRIVAL_RADIUS = 3.0;

	private boolean active;
	private String dimension;
	private int blockX, blockY, blockZ;
	private String label;
	private String containerTypeLabel;
	/**
	 * True once the player has been observed outside {@link #ARRIVAL_RADIUS} since this waypoint
	 * was set. Arrival-clearing only fires after this is true, so setting a waypoint on a
	 * container the player is already standing next to doesn't clear it before they've had a
	 * chance to see the beam/highlight and pick out the right container.
	 */
	private boolean leftArrivalRadiusSinceSet;

	private String trackedItemId;
	private String trackedVariantKey;
	/**
	 * True from the moment a waypoint is set until the first container screen opened afterwards
	 * consumes it (see {@link #consumeHighlightArm()}) — that container, whether or not it turns
	 * out to be the tracked one, gets a one-shot live search for the tracked item so its slot can
	 * be highlighted.
	 *
	 * <p>Deliberately <em>not</em> reset by arrival auto-clear (see {@link #maybeAutoClearOnArrival}):
	 * arrival routinely fires the instant the player gets within {@link #ARRIVAL_RADIUS}, which is
	 * well within interact range, so it would almost always beat the player to opening the
	 * container and disarm the highlight before it ever got a chance to run. It's reset only by
	 * {@link #disarmHighlight()} (user cancel, disconnect, a stale entry being removed) or by being
	 * consumed.
	 */
	private boolean highlightArmed;

	public void set(String dimension, int blockX, int blockY, int blockZ, String label, String containerTypeLabel,
			String trackedItemId, String trackedVariantKey) {
		this.active = true;
		this.dimension = dimension;
		this.blockX = blockX;
		this.blockY = blockY;
		this.blockZ = blockZ;
		this.label = label;
		this.containerTypeLabel = containerTypeLabel;
		this.leftArrivalRadiusSinceSet = false;
		this.trackedItemId = trackedItemId;
		this.trackedVariantKey = trackedVariantKey;
		this.highlightArmed = true;
	}

	/** Full cancellation: stops the beam and discards any pending highlight search. */
	public void clear() {
		this.active = false;
		disarmHighlight();
	}

	/** Discards a pending highlight search without touching beam/active state. */
	public void disarmHighlight() {
		this.highlightArmed = false;
		this.trackedItemId = null;
		this.trackedVariantKey = null;
	}

	public String trackedItemId() {
		return trackedItemId;
	}

	public String trackedVariantKey() {
		return trackedVariantKey;
	}

	/** @return true if a highlight search was still armed; consumes the arm either way, so it fires at most once per tracked waypoint. */
	public boolean consumeHighlightArm() {
		if (!highlightArmed) {
			return false;
		}
		highlightArmed = false;
		return true;
	}

	public boolean isActive() {
		return active;
	}

	public String dimension() {
		return dimension;
	}

	public int blockX() {
		return blockX;
	}

	public int blockY() {
		return blockY;
	}

	public int blockZ() {
		return blockZ;
	}

	public double x() {
		return blockX + 0.5;
	}

	public double y() {
		return blockY + 0.5;
	}

	public double z() {
		return blockZ + 0.5;
	}

	/** @return true if this waypoint targets the given block in the given dimension. */
	public boolean targets(String dimension, int px, int py, int pz) {
		return active && this.dimension.equals(dimension) && blockX == px && blockY == py && blockZ == pz;
	}

	public String label() {
		return label;
	}

	public String containerTypeLabel() {
		return containerTypeLabel;
	}

	public boolean isSameDimension(String currentDimension) {
		return active && dimension.equals(currentDimension);
	}

	public double distanceTo(double px, double py, double pz) {
		double dx = x() - px, dy = y() - py, dz = z() - pz;
		return Math.sqrt(dx * dx + dy * dy + dz * dz);
	}

	/** @return true if the waypoint was just auto-cleared because the player arrived. */
	public boolean maybeAutoClearOnArrival(String currentDimension, double px, double py, double pz) {
		if (!active || !isSameDimension(currentDimension)) {
			return false;
		}
		boolean withinRadius = distanceTo(px, py, pz) <= ARRIVAL_RADIUS;
		if (!withinRadius) {
			leftArrivalRadiusSinceSet = true;
			return false;
		}
		if (leftArrivalRadiusSinceSet) {
			this.active = false;
			return true;
		}
		return false;
	}
}
