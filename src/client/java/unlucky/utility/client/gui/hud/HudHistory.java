package unlucky.utility.client.gui.hud;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import unlucky.utility.client.UnluckyClient;
import unlucky.utility.client.module.modules.hud.HudModule;
import unlucky.utility.client.settings.Setting;

/** Editor-local history. Retain the actual instances so undoing a duplicate and
 * redoing it preserves its identity, settings and position in the draw order. */
final class HudHistory {
	private record Entry(HudWidget widget, double x, double y, String group) {
		boolean changed() {
			return x != widget.getFracX() || y != widget.getFracY() || !Objects.equals(group, widget.editorGroup());
		}
	}

	private record State(List<Entry> widgets, List<Setting.Snapshot<?>> settings, List<HudWidget> selection) {}
	private final ArrayDeque<State> undo = new ArrayDeque<>();
	private final ArrayDeque<State> redo = new ArrayDeque<>();
	private final HudSelection selection;
	private final HudManager hud;
	private State before;

	HudHistory(HudManager hud, HudSelection selection) {
		this.hud = hud;
		this.selection = selection;
	}

	private State capture() {
		List<Entry> entries = new ArrayList<>();
		List<Setting.Snapshot<?>> values = new ArrayList<>();
		var module = UnluckyClient.INSTANCE.modules.get(HudModule.class);
		values.add(module.editorGrid.snapshot());
		values.add(module.editorSafeAreas.snapshot());
		for (HudWidget w : hud.widgets()) {
			entries.add(new Entry(w, w.getFracX(), w.getFracY(), w.editorGroup()));
			for (Setting<?> s : w.settings()) if (s.editable()) values.add(s.snapshot());
		}
		return new State(entries, values, List.copyOf(selection.members));
	}

	void begin() {
		commit();
		before = capture();
	}

	void commit() {
		if (before == null) return;
		if (before.widgets.size() != hud.widgets().size() || before.widgets.stream().anyMatch(Entry::changed)
				|| before.settings.stream().anyMatch(Setting.Snapshot::changed)) {
			if (undo.size() >= 64) undo.removeFirst();
			undo.addLast(before);
			redo.clear();
		}
		before = null;
	}

	boolean canUndo() { return !undo.isEmpty(); }
	boolean canRedo() { return !redo.isEmpty(); }

	boolean step(boolean forward) {
		commit();
		State state = (forward ? redo : undo).pollLast();
		if (state == null) return false;
		(forward ? undo : redo).addLast(capture());
		hud.widgets().clear();
		for (Entry e : state.widgets) {
			hud.widgets().add(e.widget);
			e.widget.setFractions(e.x, e.y);
			e.widget.setEditorGroup(e.group);
		}
		for (var value : state.settings) if (value.changed()) value.restore();
		selection.members.clear();
		selection.members.addAll(state.selection);
		return true;
	}
}
