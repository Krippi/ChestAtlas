package com.chestatlas.client.gui;

import net.minecraft.client.gui.GuiGraphicsExtractor;

/**
 * A draggable scroll track+thumb, shared by {@link BlacklistScreen} and {@link
 * ContainerBlacklistScreen} (both simpler settings sub-screens added after {@link SearchScreen}
 * already had its own hand-rolled scrollbar — this is the version extracted for reuse, so
 * SearchScreen's proven, independently-tested implementation is left untouched).
 *
 * <p>Owns its own geometry (set once via {@link #layout}) and drag state; owns the scroll offset
 * itself too, since {@link #update} needs the current total/visible counts anyway to clamp it.
 * Sits in a {@code hitColumnWidth}-wide column (matching the up/down scroll buttons' width above
 * and below it) for a forgiving click target, even though the visible bar itself is much thinner.
 */
final class Scrollbar {
	private static final int BAR_WIDTH = 6;
	private static final int MIN_THUMB_HEIGHT = 12;
	private static final int COLOR_TRACK = 0x40FFFFFF;
	private static final int COLOR_THUMB = 0xB0FFFFFF;

	private final int hitColumnWidth;
	private final int activeColor;

	private int columnX;
	private int trackTop;
	private int trackBottom;
	private int visibleRows;
	private int totalRows;
	private int offset;
	private boolean dragging;
	private double dragGrabOffsetY;

	Scrollbar(int hitColumnWidth, int activeColor) {
		this.hitColumnWidth = hitColumnWidth;
		this.activeColor = activeColor;
	}

	void layout(int columnX, int trackTop, int trackBottom) {
		this.columnX = columnX;
		this.trackTop = trackTop;
		this.trackBottom = trackBottom;
	}

	/** Recomputes the clamped offset for the current list size; call whenever the filtered row count changes. */
	void update(int totalRows, int visibleRows) {
		this.totalRows = totalRows;
		this.visibleRows = visibleRows;
		offset = Math.max(0, Math.min(maxScroll(), offset));
	}

	int offset() {
		return offset;
	}

	void setOffset(int offset) {
		this.offset = Math.max(0, Math.min(maxScroll(), offset));
	}

	void scroll(int rows) {
		setOffset(offset + rows);
	}

	private int maxScroll() {
		return Math.max(0, totalRows - visibleRows);
	}

	private int trackHeight() {
		return Math.max(0, trackBottom - trackTop);
	}

	private int thumbHeight() {
		int trackHeight = trackHeight();
		if (totalRows <= visibleRows) {
			return trackHeight;
		}
		return Math.max(MIN_THUMB_HEIGHT, trackHeight * visibleRows / Math.max(1, totalRows));
	}

	private int thumbY() {
		int max = maxScroll();
		if (max == 0) {
			return trackTop;
		}
		int travel = trackHeight() - thumbHeight();
		return trackTop + travel * offset / max;
	}

	private boolean isOverColumn(double mouseX, double mouseY) {
		return mouseX >= columnX && mouseX <= columnX + hitColumnWidth
			&& mouseY >= trackTop && mouseY <= trackBottom;
	}

	private boolean isOverThumbY(double mouseY) {
		int thumbY = thumbY();
		return mouseY >= thumbY && mouseY <= thumbY + thumbHeight();
	}

	/** @return true if the click landed on this scrollbar (column claimed the click, drag started). */
	boolean handleClick(double mouseX, double mouseY) {
		if (!isOverColumn(mouseX, mouseY)) {
			return false;
		}
		dragging = true;
		if (isOverThumbY(mouseY)) {
			dragGrabOffsetY = mouseY - thumbY();
		} else {
			// Clicked the track outside the thumb: jump straight to that position, centered under the cursor.
			dragGrabOffsetY = thumbHeight() / 2.0;
			updateDrag(mouseY);
		}
		return true;
	}

	boolean handleDrag(double mouseY) {
		if (!dragging) {
			return false;
		}
		updateDrag(mouseY);
		return true;
	}

	boolean handleRelease() {
		if (!dragging) {
			return false;
		}
		dragging = false;
		return true;
	}

	private void updateDrag(double mouseY) {
		int max = maxScroll();
		if (max <= 0) {
			offset = 0;
			return;
		}
		int travel = trackHeight() - thumbHeight();
		if (travel <= 0) {
			offset = 0;
			return;
		}
		double thumbTop = mouseY - dragGrabOffsetY;
		double clamped = Math.max(trackTop, Math.min(trackTop + travel, thumbTop));
		offset = (int) Math.round((clamped - trackTop) / travel * max);
	}

	void render(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
		if (trackHeight() <= 0) {
			return;
		}
		int barX = columnX + (hitColumnWidth - BAR_WIDTH) / 2;
		graphics.fill(barX, trackTop, barX + BAR_WIDTH, trackBottom, COLOR_TRACK);

		int thumbHeight = thumbHeight();
		int thumbY = thumbY();
		boolean active = dragging || (isOverColumn(mouseX, mouseY) && isOverThumbY(mouseY));
		graphics.fill(barX, thumbY, barX + BAR_WIDTH, thumbY + thumbHeight, active ? activeColor : COLOR_THUMB);
	}
}
