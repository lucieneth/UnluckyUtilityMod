package unlucky.utility.client.gui.hud;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.UUID;

/** Selection is temporary. Persisted groups behave as one object for layout operations. */
final class HudSelection {
	final LinkedHashSet<HudWidget> members = new LinkedHashSet<>();
	private final HudManager hud;

	HudSelection(HudManager hud) {
		this.hud = hud;
	}

	void select(HudWidget widget, boolean toggle) {
		boolean remove = toggle && members.contains(widget);
		if (!toggle) members.clear();
		for (HudWidget w : hud.widgets()) {
			if (w == widget || widget.editorGroup() != null && widget.editorGroup().equals(w.editorGroup())) {
				if (remove) members.remove(w);
				else members.add(w);
			}
		}
	}

	void rectangle(Collection<? extends HudWidget> canvas, int x1, int y1, int x2, int y2, boolean additive) {
		if (!additive) members.clear();
		if (Math.abs(x1 - x2) < 3 && Math.abs(y1 - y2) < 3) return;
		for (HudWidget w : canvas) {
			if (w.getX() < Math.max(x1, x2) && w.getX() + w.getWidth() > Math.min(x1, x2)
					&& w.getY() < Math.max(y1, y2) && w.getY() + w.getHeight() > Math.min(y1, y2)
					&& !members.contains(w)) select(w, true);
		}
	}

	void group(boolean split) {
		if (members.size() < 2) return;
		String id = split ? null : UUID.randomUUID().toString();
		for (HudWidget w : members) w.setEditorGroup(id);
	}

	private record Part(HudWidget widget, int x, int y) {}

	/** Freeze origins at press time so dragging back from a clamped edge never distorts a group. */
	static final class Box {
		private final List<Part> parts = new ArrayList<>();
		final int x, y, width, height;
		final boolean locked;

		Box(Collection<HudWidget> widgets, int screenW, int screenH) {
			int left = Integer.MAX_VALUE, top = Integer.MAX_VALUE, right = 0, bottom = 0;
			boolean fixed = false;
			for (HudWidget w : widgets) {
				int wx = w.naturalLeft(screenW), wy = w.naturalTop(screenH);
				parts.add(new Part(w, wx, wy));
				left = Math.min(left, wx);
				top = Math.min(top, wy);
				right = Math.max(right, wx + w.getWidth());
				bottom = Math.max(bottom, wy + w.getHeight());
				fixed |= w.isLayoutLocked();
			}
			x = left;
			y = top;
			width = right - left;
			height = bottom - top;
			locked = fixed;
		}

		int start(boolean horizontal) { return horizontal ? x : y; }
		int size(boolean horizontal) { return horizontal ? width : height; }

		void move(int left, int top, int screenW, int screenH) {
			if (locked) return;
			int edge = HudWidget.margin();
			int dx = Math.clamp(left, edge, Math.max(edge, screenW - edge - width)) - x;
			int dy = Math.clamp(top, edge, Math.max(edge, screenH - edge - height)) - y;
			for (Part p : parts) p.widget.moveTo(p.x + dx, p.y + dy, screenW, screenH);
		}

		void moveAxis(boolean horizontal, int at, int screenW, int screenH) {
			if (start(horizontal) == at) return;
			move(horizontal ? at : x, horizontal ? y : at, screenW, screenH);
		}
	}

	private List<Box> units(int width, int height) {
		var groups = new LinkedHashMap<Object, List<HudWidget>>();
		for (HudWidget w : members) {
			Object key = w.editorGroup() == null ? w : w.editorGroup();
			groups.computeIfAbsent(key, k -> new ArrayList<>()).add(w);
		}
		List<Box> boxes = new ArrayList<>();
		for (var group : groups.values()) boxes.add(new Box(group, width, height));
		return boxes;
	}

	/** One object aligns to the screen. Multiple objects align to their shared bounds. */
	void align(boolean horizontal, int side, int width, int height) {
		if (members.isEmpty()) return;
		var boxes = units(width, height);
		Box bounds = new Box(members, width, height);
		int start = boxes.size() == 1 ? HudWidget.margin() : bounds.start(horizontal);
		int span = boxes.size() == 1 ? (horizontal ? width : height) - 2 * start : bounds.size(horizontal);
		for (Box box : boxes) {
			int at = start + (span - box.size(horizontal)) * side / 2;
			box.moveAxis(horizontal, at, width, height);
		}
	}

	/** Equal edge gaps, including for differently sized widgets. Never overlap to force a fit. */
	String distribute(boolean horizontal, int width, int height) {
		var boxes = units(width, height);
		if (boxes.size() < 3) return "Select at least three separate items";
		boxes.sort(Comparator.comparingInt(b -> b.start(horizontal)));
		int occupied = boxes.stream().mapToInt(b -> b.size(horizontal)).sum();
		int available = (horizontal ? width : height) - 2 * HudWidget.margin();
		if (occupied > available) return "Not enough space";
		int first = boxes.getFirst().start(horizontal);
		int end = boxes.stream().mapToInt(b -> b.start(horizontal) + b.size(horizontal)).max().orElseThrow();
		int span = Math.max(end - first, Math.min(available, occupied + 4 * (boxes.size() - 1)));
		int start = Math.clamp(first, HudWidget.margin(), HudWidget.margin() + available - span);
		int[] positions = new int[boxes.size()];
		int cursor = start;
		for (int i = 0; i < boxes.size(); i++) {
			Box b = boxes.get(i);
			positions[i] = cursor + Math.round((float) (span - occupied) * i / (boxes.size() - 1));
			if (b.locked && b.start(horizontal) != positions[i]) return "Unlock the selection first";
			cursor += b.size(horizontal);
		}
		for (int i = 0; i < boxes.size(); i++) boxes.get(i).moveAxis(horizontal, positions[i], width, height);
		return "Spacing adjusted";
	}
}
