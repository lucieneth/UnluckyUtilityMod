package unlucky.utility.client.gui.hud;

import java.util.List;

import com.google.gson.JsonObject;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.MouseButtonInfo;
import unlucky.utility.client.UnluckyClient;
import unlucky.utility.client.gui.hud.widgets.CustomTextWidget;
import unlucky.utility.client.settings.NumberSetting;

/** Multi-widget edits through the screen and deterministic layout checks. */
public final class HudEditorCheck {
	private HudEditorCheck() {}

	public static void run(ClientGameTestContext context) {
		var client = UnluckyClient.INSTANCE;
		var manager = client.hud;
		var original = context.computeOnClient(mc -> List.copyOf(manager.widgets()));
		var groups = context.computeOnClient(mc -> original.stream().map(HudWidget::editorGroup).toList());
		try {
			context.setScreen(HudEditorScreen::new);
			context.waitTicks(3);
			context.takeScreenshot("hud_tools");
			var widgets = context.computeOnClient(mc -> {
				var editor = (HudEditorScreen) mc.gui.screen();
				var collapse = mouse((editor.width - 132) / 2 + 122, (editor.height - 190) / 2 + 7, 0);
				editor.mouseClicked(collapse, false);
				editor.mouseReleased(collapse);
				var source = manager.get(CustomTextWidget.class);
				var copies = List.of((CustomTextWidget) manager.duplicate(source, editor.width, editor.height),
						(CustomTextWidget) manager.duplicate(source, editor.width, editor.height),
						(CustomTextWidget) manager.duplicate(source, editor.width, editor.height));
				for (int i = 0; i < copies.size(); i++) {
					var w = copies.get(i);
					w.enabled.set(true);
					w.value.set(List.of("Health", "Food", "Armor").get(i));
					w.setFractions(0.06 + i * 0.30, 0.38 + i * 0.14);
				}
				var first = copies.getFirst();
				opacity(first).set(65.0);
				var hidden = (CustomTextWidget) manager.duplicate(first, editor.width, editor.height);
				hidden.enabled.set(false);
				hidden.setFractions(first.getFracX(), first.getFracY());
				opacity(hidden).set(40.0);
				filter(editor, true);
				return copies;
			});
			context.waitTicks(3);
			var a = widgets.get(0);
			var b = widgets.get(1);
			var c = widgets.get(2);
			context.runOnClient(mc -> {
				var editor = (HudEditorScreen) mc.gui.screen();
				var hidden = manager.widgets().getLast();
				require(!hidden.isVisible() && hidden.getX() == a.getX() && hidden.getY() == a.getY(), "Overlaid hidden widget");
				click(editor, a, false);
				key(editor, InputConstants.KEY_C, InputConstants.MOD_CONTROL);
				click(editor, b, false);
				key(editor, InputConstants.KEY_V, InputConstants.MOD_CONTROL);
				require(opacity(b).getInt() == 40, "All selects the topmost inactive widget");
				key(editor, InputConstants.KEY_Z, InputConstants.MOD_CONTROL);
				filter(editor, false);
				key(editor, InputConstants.KEY_TAB, 0);
			});
			context.waitTicks(3);
			context.runOnClient(mc -> {
				var editor = (HudEditorScreen) mc.gui.screen();
				click(editor, a, false);
				key(editor, InputConstants.KEY_C, InputConstants.MOD_CONTROL);
				click(editor, b, false);
				click(editor, c, true);
				double x = b.getFracX();
				key(editor, InputConstants.KEY_V, InputConstants.MOD_CONTROL);
				require(opacity(b).getInt() == 65 && opacity(c).getInt() == 65 && b.value.get().equals("Food")
						&& b.getFracX() == x && b.enabled.get(), "Style paste preserves content, visibility and location");
				key(editor, InputConstants.KEY_Z, InputConstants.MOD_CONTROL);
				require(opacity(b).getInt() == 100 && opacity(c).getInt() == 100, "Undo multi-paste");
				key(editor, InputConstants.KEY_Y, InputConstants.MOD_CONTROL);
				require(opacity(c).getInt() == 65, "Redo multi-paste");
				key(editor, InputConstants.KEY_G, InputConstants.MOD_CONTROL);
				require(b.editorGroup() != null && b.editorGroup().equals(c.editorGroup()) && a.editorGroup() == null,
						"Shift selection and grouping");
				click(editor, a, false);
				int distance = c.getX() - b.getX();
				var start = mouse(b.getX() + 3, b.getY() + 3, 0);
				var end = mouse(editor.width + 140, editor.height + 80, 0);
				editor.mouseClicked(start, false);
				editor.mouseDragged(mouse(b.getX() + 18, b.getY() + 4, 0), 15, 1);
				editor.mouseDragged(end, 140, 80);
				editor.mouseReleased(end);
				require(b.getFracX() != x && c.naturalLeft(editor.width) - b.naturalLeft(editor.width) == distance
						&& c.naturalLeft(editor.width) + c.getWidth() <= editor.width, "Group clamped as one");
				key(editor, InputConstants.KEY_Z, InputConstants.MOD_CONTROL);
				require(b.getFracX() == x, "One undo for the entire drag");
				key(editor, InputConstants.KEY_Z, InputConstants.MOD_CONTROL | InputConstants.MOD_SHIFT);
				require(b.getFracX() != x, "Ctrl+Shift+Z");
				key(editor, InputConstants.KEY_Z, InputConstants.MOD_CONTROL);
				key(editor, InputConstants.KEY_G, InputConstants.MOD_CONTROL | InputConstants.MOD_SHIFT);
				require(b.editorGroup() == null && c.editorGroup() == null, "Ungroup");
				click(editor, a, true);
				key(editor, InputConstants.KEY_TAB, 0);
			});
			context.waitTicks(3);
			context.takeScreenshot("hud_selection");
			context.runOnClient(mc -> {
				var editor = (HudEditorScreen) mc.gui.screen();
				layout(manager, widgets, editor.width, editor.height);
				key(editor, InputConstants.KEY_R, 0);
			});
			context.waitTicks(3);
			context.takeScreenshot("hud_1080p");
			context.runOnClient(mc -> {
				var editor = (HudEditorScreen) mc.gui.screen();
				key(editor, InputConstants.KEY_RIGHT, 0);
				key(editor, InputConstants.KEY_RIGHT, 0);
			});
			context.waitTicks(3);
			context.takeScreenshot("hud_ultrawide");
			context.runOnClient(mc -> {
				var editor = (HudEditorScreen) mc.gui.screen();
				key(editor, InputConstants.KEY_ESCAPE, 0);
				require(mc.gui.screen() == editor, "Escape returns to the editor");
				require(a.naturalLeft(editor.width) == b.naturalLeft(editor.width) && b.naturalLeft(editor.width) == c.naturalLeft(editor.width), "Preview preserves positions");
				var selection = new HudSelection(manager);
				selection.select(a, false);
				selection.select(b, true);
				selection.group(false);
				var profile = new JsonObject();
				profile.add("hud", client.config.toJson().getAsJsonObject("hud"));
				client.config.apply(profile);
				var restored = manager.widgets().stream().filter(w -> a.editorGroup().equals(w.editorGroup())).toList();
				require(restored.size() == 2 && restored.getFirst().getInstanceId().equals(a.getInstanceId()), "Saved group");
				for (var item : profile.getAsJsonObject("hud").entrySet()) item.getValue().getAsJsonObject().remove("group");
				client.config.apply(profile);
				require(manager.widgets().stream().allMatch(w -> w.editorGroup() == null), "Legacy layout clears groups");
			});
		} finally {
			context.runOnClient(mc -> {
				manager.widgets().clear();
				manager.widgets().addAll(original);
				for (int i = 0; i < original.size(); i++) original.get(i).setEditorGroup(groups.get(i));
				mc.gui.setScreen(null);
			});
		}
	}

	private static void layout(HudManager hud, List<CustomTextWidget> widgets, int width, int height) {
		var a = widgets.getFirst();
		var b = widgets.get(1);
		var c = widgets.getLast();
		var selection = new HudSelection(hud);
		selection.rectangle(widgets, c.getX() + 4, c.getY() + 4, a.getX(), a.getY(), false);
		require(selection.members.containsAll(widgets), "Reverse rectangle");
		selection.members.retainAll(widgets);
		selection.distribute(true, width, height);
		int firstGap = b.naturalLeft(width) - a.naturalLeft(width) - a.getWidth();
		int lastGap = c.naturalLeft(width) - b.naturalLeft(width) - b.getWidth();
		require(Math.abs(firstGap - lastGap) <= 1, "Equal horizontal gaps");
		selection.align(true, 0, width, height);
		require(a.naturalLeft(width) == c.naturalLeft(width), "Left alignment");
		selection.distribute(false, width, height);
		require(Math.abs(2 * b.naturalTop(height) - a.naturalTop(height) - c.naturalTop(height)) <= 1, "Equal vertical gaps");
		b.toggleLayoutLocked();
		double x = b.getFracX();
		selection.group(false);
		new HudSelection.Box(selection.members, width, height).move(110, 30, width, height);
		require(x == b.getFracX() && a.naturalLeft(width) == b.naturalLeft(width), "Locked group stays put");
		b.toggleLayoutLocked();
		selection.group(true);
		var history = new HudHistory(hud, selection);
		history.begin();
		var copy = hud.duplicate(a, width, height);
		history.commit();
		require(history.step(false) && !hud.widgets().contains(copy), "Undo duplicate");
		require(history.step(true) && hud.widgets().contains(copy), "Redo duplicate");
		history.step(false);
	}

	private static NumberSetting opacity(HudWidget w) {
		return (NumberSetting) w.settings().stream().filter(s -> w.isStyleSetting(s)
				&& s.getName().equals("Widget opacity")).findFirst().orElseThrow();
	}

	private static void filter(HudEditorScreen editor, boolean all) {
		var event = mouse((editor.width - 132) / 2 + (all ? 100 : 60), (editor.height - 190) / 2 + 7, 0);
		editor.mouseClicked(event, false);
		editor.mouseReleased(event);
	}

	private static void click(HudEditorScreen editor, HudWidget w, boolean shift) {
		var event = mouse(w.getX() + 3, w.getY() + 3, shift ? InputConstants.MOD_SHIFT : 0);
		editor.mouseClicked(event, false);
		editor.mouseReleased(event);
	}

	private static MouseButtonEvent mouse(int x, int y, int modifiers) {
		return new MouseButtonEvent(x, y, new MouseButtonInfo(InputConstants.MOUSE_BUTTON_LEFT, modifiers));
	}

	private static void key(HudEditorScreen editor, int key, int modifiers) {
		editor.keyPressed(new KeyEvent(key, 0, modifiers, false));
	}

	private static void require(boolean passed, String message) {
		if (!passed) throw new AssertionError(message);
	}
}
