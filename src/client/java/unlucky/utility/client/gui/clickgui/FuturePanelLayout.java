package unlucky.utility.client.gui.clickgui;

import java.util.ArrayList;
import java.util.List;

/** Reserve the headers and one usable row before allowing any list to grow down. */
final class FuturePanelLayout {
	static final int GAP = 4;
	private static final int SIDE_GAP = 2;

	record Box(int x, int y, int width, int height) {
		int right() { return x + width; }
		int bottom() { return y + height; }

		boolean crosses(int left, int w) {
			return left < right() && x < left + w;
		}
	}

	private final List<Box> slots = new ArrayList<>();
	private final int width, bottom;

	FuturePanelLayout(int width, int bottom) {
		this.width = width;
		this.bottom = bottom;
	}

	void reserve(Box box) { slots.add(box); }

	/** A column only stops for panels occupying part of its actual horizontal span. */
	int available(Box box) {
		int end = bottom;
		for (Box other : slots) {
			if (other.y > box.y && other.crosses(box.x, box.width)) end = Math.min(end, other.y - GAP);
		}
		return end - box.y;
	}

	private boolean fits(int x, int y, int w, int h) {
		if (x < 0 || y < 0 || x + w > width || y + h > bottom) return false;
		for (Box other : slots) {
			if (other.crosses(x, w) && y < other.bottom() + GAP && other.y < y + h + GAP) return false;
		}
		return true;
	}

	/** For colliding headers (e.g. after resizing), try the nearest clear edges.
	 * These temporary coordinates never replace the player's saved positions. */
	Box place(int x, int y, int w, int h) {
		x = Math.clamp(x, 0, Math.max(0, width - w));
		y = Math.clamp(y, 0, Math.max(0, bottom - h));
		if (fits(x, y, w, h)) return add(x, y, w, h);
		int[] xs = new int[3 + 2 * slots.size()];
		int[] ys = new int[xs.length];
		xs[0] = x;
		ys[0] = y;
		xs[2] = width - w;
		ys[2] = bottom - h;
		int i = 3;
		for (Box other : slots) {
			xs[i] = other.right() + SIDE_GAP;
			ys[i++] = other.bottom() + GAP;
			xs[i] = other.x - w - SIDE_GAP;
			ys[i++] = other.y - h - GAP;
		}
		int best = Integer.MAX_VALUE;
		int left = x, top = y;
		for (int cx : xs) {
			for (int cy : ys) {
				int distance = Math.abs(cx - x) + Math.abs(cy - y);
				if (distance < best && fits(cx, cy, w, h)) {
					best = distance;
					left = cx;
					top = cy;
				}
			}
		}
		return best == Integer.MAX_VALUE ? null : add(left, top, w, h);
	}

	private Box add(int x, int y, int w, int h) {
		var slot = new Box(x, y, w, h);
		reserve(slot);
		return slot;
	}
}
