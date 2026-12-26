package unlucky.utility.client.gui.clickgui;

import static unlucky.utility.test.InputTest.moveCursorToGui;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import com.google.gson.JsonObject;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.MouseButtonInfo;
import unlucky.utility.client.UnluckyClient;
import unlucky.utility.client.gui.clickgui.component.ColorComponent;
import unlucky.utility.client.gui.clickgui.component.ModeComponent;
import unlucky.utility.client.gui.clickgui.component.SliderComponent;
import unlucky.utility.client.module.Category;
import unlucky.utility.client.module.modules.client.ThemeModule;
import unlucky.utility.client.module.modules.movement.AutoWalk;
import unlucky.utility.client.module.modules.render.BlockOutline;
import unlucky.utility.client.settings.BlockListSetting;
import unlucky.utility.client.settings.ColorSetting;
import unlucky.utility.client.settings.ModeSetting;
import unlucky.utility.client.settings.NumberSetting;
import unlucky.utility.client.settings.Setting;

public final class SearchCheck {
	private SearchCheck() {}

	public static void run(ClientGameTestContext context) {
		var client = UnluckyClient.INSTANCE;
		var outline = client.modules.get(BlockOutline.class);
		var theme = client.modules.get(ThemeModule.class);
		var original = new ArrayList<Setting.Snapshot<?>>();
		var personal = new com.google.gson.JsonObject();
		var positions = context.computeOnClient(mc -> {
			client.quickAccess.save(personal);
			unlucky.utility.client.config.ConfigHistoryCheck.run();
			original.add(theme.clickGuiStyle.snapshot());
			original.add(outline.bindSetting().snapshot());
			for (var s : outline.getSettings()) original.add(s.snapshot());
			return FutureClickGuiScreen.positionsJson();
		});
		boolean favorite = outline.isFavorite();
		try {
			context.runOnClient(mc -> {
				checkPickerHistory();
				checkPanelLayout();
				checkMotion();
				outline.resetSettings();
				require(!outline.modified() && outline.colorMode.is("Static"), "First-run defaults");
				outline.setFavorite(true);
				outline.setKeyBind(InputConstants.KEY_W);
				var modules = List.of(outline, client.modules.get(AutoWalk.class));
				var quick = client.quickAccess;
				var all = client.modules.all();
				for (int i = 0; i < 12; i++) quick.touch(all.get(i));
				quick.touch(all.get(8));
				var recent = ModuleSearch.find(all, "@recent");
				require(recent.size() == 10 && recent.getFirst().module() == all.get(8)
						&& recent.getLast().module() == all.get(2), "Recent order, deduplication and limit");
				quick.load(personal);
				outline.setFavorite(true);
				var hits = ModuleSearch.find(modules, "@render @modified @favorite @bound @conflicts ghost opacity");
				require(hits.size() == 2 && hits.getLast().setting() == outline.ghostOpacity, "Hidden setting and filters");
				require(ModuleSearch.find(modules, "@enabled @disabled").isEmpty(), "Contradictory filters");
				outline.ghostOpacity.set(80.0);
				var layout = positions.deepCopy();
				layout.getAsJsonObject("search").addProperty("x", 8);
				layout.getAsJsonObject("search").addProperty("y", 20);
				FutureClickGuiScreen.loadPositions(layout);
			});
			// Let the module-toggle toasts from the input checks leave the search field.
			context.waitTicks(75);
			for (String style : List.of("Skeet", "Future")) {
				context.runOnClient(mc -> {
					theme.clickGuiStyle.set(style);
					mc.gui.setScreen(ClickGuiScreen.create(null));
					ctrl(mc.gui.screen(), InputConstants.KEY_F);
				});
				context.waitTicks(6);
				context.takeScreenshot("shortcuts_" + style);
				context.getInput().typeChars("@render ghost opacity");
				context.waitTicks(2);
				context.takeScreenshot("search_" + style);
				context.getInput().pressKey(InputConstants.KEY_RETURN);
				context.waitTicks(3);
				context.takeScreenshot("setting_" + style);
				require(!outline.placementGhost.get(), "Revealing opacity activated its parent");
				if (style.equals("Future")) {
					context.runOnClient(mc -> {
						var screen = (FutureClickGuiScreen) mc.gui.screen();
						var area = screen.searchBounds();
						screen.mouseScrolled(area.x() + 10, area.y() + 30, 0, -100);
					});
					context.waitTicks(2);
					context.runOnClient(mc -> {
						var screen = (FutureClickGuiScreen) mc.gui.screen();
						// Opacity is followed by Hidden and Bind, just above the list's bottom edge.
						var area = screen.searchBounds();
						int y = area.bottom() - 34;
						var left = new MouseButtonInfo(InputConstants.MOUSE_BUTTON_LEFT, 0);
						screen.mouseClicked(new MouseButtonEvent(area.x() + 22, y, left), false);
						screen.mouseDragged(new MouseButtonEvent(area.x() + 56, y, left), 34, 0);
						screen.mouseDragged(new MouseButtonEvent(area.x() + 88, y, left), 32, 0);
						screen.mouseReleased(new MouseButtonEvent(area.x() + 88, y, left));
						require(outline.ghostOpacity.getInt() != 80, "Opacity drag");
						ctrl(screen, InputConstants.KEY_Z);
						require(outline.ghostOpacity.getInt() == 80, "Complete drag should undo in one step");
					});
				}
				context.getInput().pressKey(InputConstants.KEY_ESCAPE);
				context.waitTick();
				context.runOnClient(mc -> {
					require(mc.gui.screen() != null, "Esc should return to results");
					ctrl(mc.gui.screen(), InputConstants.KEY_F);
				});
				context.getInput().typeChars("blockoutline box mode");
				context.waitTicks(2);
				if (style.equals("Future")) {
					context.runOnClient(mc -> {
						var area = ((FutureClickGuiScreen) mc.gui.screen()).searchBounds();
						click(mc.gui.screen(), area.x() + 32, area.y() + 49);
					});
				} else {
					context.getInput().pressKey(InputConstants.KEY_UP);
					context.getInput().pressKey(InputConstants.KEY_DOWN);
					context.getInput().pressKey(InputConstants.KEY_RETURN);
				}
				context.waitTicks(2);
				if (style.equals("Future")) {
					var area = context.computeOnClient(mc -> ((FutureClickGuiScreen) mc.gui.screen()).searchBounds());
					moveCursorToGui(context, area.right() - 20, area.y() + 33);
					context.takeScreenshot("module_actions");
					moveCursorToGui(context, area.right() - 6, area.y() + 33);
					context.runOnClient(mc -> {
						var screen = mc.gui.screen();
						boolean enabled = outline.isEnabled();
						var pin = new MouseButtonEvent(area.x() + 34, area.y() + 46, new MouseButtonInfo(InputConstants.MOUSE_BUTTON_MIDDLE, 0));
						if (client.quickAccess.pinned(outline, outline.boxMode)) client.quickAccess.togglePin(outline, outline.boxMode);
						screen.mouseClicked(pin, false);
						screen.mouseReleased(pin);
						require(client.quickAccess.pinned(outline, outline.boxMode), "Pin mode without editing");
						require(ModuleSearch.find(List.of(outline), "@pinned box mode").getLast().setting() == outline.boxMode, "Pinned setting");
						click(screen, area.right() - 6, area.y() + 33);
						require(!outline.isFavorite() && outline.isEnabled() == enabled, "Remove favorite without toggling");
						click(screen, area.right() - 6, area.y() + 33);
						require(outline.isFavorite(), "Restore favorite from title");
						click(screen, area.x() + 32, area.y() + 58);
						require(outline.boxMode.modified(), "Mode click");
						click(screen, area.right() - 11, area.y() + 47);
						require(!outline.boxMode.modified(), "Row reset");
						ctrl(screen, InputConstants.KEY_Z);
						require(outline.boxMode.modified(), "Undo reset");
						click(screen, area.right() - 20, area.y() + 33);
						require(!outline.modified() && enabled == outline.isEnabled(), "Whole module reset");
						ctrl(screen, InputConstants.KEY_Z);
						require(outline.getKeyBind() == InputConstants.KEY_W && outline.ghostOpacity.getInt() == 80
								&& outline.boxMode.modified(), "Grouped undo");
						require(ModuleSearch.find(client.modules.all(), "@recent").getFirst().module() == outline, "Recently edited");
						var local = new com.google.gson.JsonObject();
						client.quickAccess.save(local);
						client.quickAccess.load(new com.google.gson.JsonObject());
						client.quickAccess.load(local);
						require(client.quickAccess.pinned(outline, outline.boxMode) && outline.isFavorite()
								&& client.quickAccess.recentIndex(outline) == 0, "Shortcut persistence");
					});
					context.getInput().pressKey(InputConstants.KEY_ESCAPE);
					context.getInput().pressKey(InputConstants.KEY_ESCAPE);
					context.waitTicks(2);
					moveCursorToGui(context, 4, 4);
					context.runOnClient(mc -> click(mc.gui.screen(), area.right() - 15, area.y() + 20));
					context.waitTicks(2);
					context.takeScreenshot("pinned_Future");
				}
				context.getInput().pressKey(InputConstants.KEY_ESCAPE);
				context.getInput().pressKey(InputConstants.KEY_ESCAPE);
				context.setScreen(() -> null);
			}
			checkEditor(context);
			checkStackedPanels(context);
		} finally {
			context.runOnClient(mc -> {
				mc.gui.setScreen(null);
				original.forEach(Setting.Snapshot::restore);
				client.quickAccess.load(personal);
				outline.setFavorite(favorite);
				FutureClickGuiScreen.loadPositions(positions);
			});
		}
	}

	private static void checkEditor(ClientGameTestContext context) {
		var widget = UnluckyClient.INSTANCE.hud.widgets().stream()
				.filter(w -> w.getName().equals("ArrayList")).findFirst().orElseThrow();
		require(widget.settings().stream().map(widget::settingKey).distinct().count() == widget.settings().size(),
				"Independent widget and style keys");
		context.setScreen(() -> {
			var editor = new unlucky.utility.client.gui.hud.HudEditorScreen();
			editor.openSettings(widget);
			return editor;
		});
		context.waitTicks(3);
		context.takeScreenshot("widget_settings");
		context.runOnClient(mc -> click(mc.gui.screen(), 66, 29));
		context.waitTicks(2);
		context.takeScreenshot("widget_layout");
		context.runOnClient(mc -> {
			boolean locked = widget.isLayoutLocked();
			click(mc.gui.screen(), 14, 40);
			require(locked != widget.isLayoutLocked(), "Layout toggle");
			ctrl(mc.gui.screen(), InputConstants.KEY_Z);
			require(locked == widget.isLayoutLocked(), "Undo in settings");
			ctrl(mc.gui.screen(), InputConstants.KEY_Y);
			require(locked != widget.isLayoutLocked(), "Redo in settings");
			click(mc.gui.screen(), 14, 40);
			click(mc.gui.screen(), 111, 29);
		});
		context.waitTicks(2);
		context.takeScreenshot("widget_style");
		context.runOnClient(mc -> click(mc.gui.screen(), 147, 29));
		context.waitTicks(2);
		context.takeScreenshot("widget_text");
		context.runOnClient(mc -> click(mc.gui.screen(), 194, 29));
		context.waitTicks(2);
		context.takeScreenshot("widget_motion");
		context.runOnClient(mc -> {
			var screen = mc.gui.screen();
			var left = new MouseButtonInfo(InputConstants.MOUSE_BUTTON_LEFT, 0);
			screen.mouseClicked(new MouseButtonEvent(20, 10, left), false);
			screen.mouseDragged(new MouseButtonEvent(90, 50, left), 70, 40);
			screen.mouseReleased(new MouseButtonEvent(90, 50, left));
		});
		context.waitTicks(2);
		context.takeScreenshot("moved_panel");
		context.getInput().pressKey(InputConstants.KEY_ESCAPE);
		context.runOnClient(mc -> require(mc.gui.screen() instanceof unlucky.utility.client.gui.hud.HudEditorScreen,
				"Esc closes the popup before the editor"));
		context.setScreen(unlucky.utility.client.gui.configs.ConfigsScreen::new);
		context.waitTicks(2);
		context.runOnClient(mc -> {
			var screen = mc.gui.screen();
			click(screen, (screen.width - 280) / 2 + 72, (screen.height - Math.min(240, screen.height - 60)) / 2 + 18);
		});
		context.waitTicks(2);
		context.takeScreenshot("config_backups");
	}

	private static void point(JsonObject layout, String key, int x, int y) {
		var point = new JsonObject();
		point.addProperty("x", x);
		point.addProperty("y", y);
		layout.add(key, point);
	}

	private static void checkStackedPanels(ClientGameTestContext context) {
		var previous = context.computeOnClient(mc -> FutureClickGuiScreen.positionsJson());
		int scale = context.computeOnClient(mc -> mc.options.guiScale().get());
		try {
			var layout = previous.deepCopy();
			point(layout, "search", 6, 6);
			point(layout, "seeds", 6, 212);
			point(layout, "chests", 312, 224);
			point(layout, "preview", 620, 214);
			layout.addProperty("seedsWide", true);
			layout.addProperty("chestsWide", true);
			layout.addProperty("previewWide", false);
			int x = 210;
			for (Category category : Category.values()) {
				if (category == Category.CLIENT) point(layout, category.name(), 722, 214);
				else {
					point(layout, category.name(), x, 6);
					x += 102;
				}
			}
			context.runOnClient(mc -> {
				mc.gui.setScreen(null);
				mc.options.guiScale().set(1);
				FutureClickGuiScreen.loadPositions(layout);
			});
			context.waitTicks(2);
			context.setScreen(FutureClickGuiScreen::new);
			context.waitTicks(2);
			context.runOnClient(mc -> ctrl(mc.gui.screen(), InputConstants.KEY_F));
			context.getInput().typeChars("a");
			context.waitTicks(3);
			context.takeScreenshot("stacked_lists");
			context.runOnClient(mc -> {
				var screen = (FutureClickGuiScreen) mc.gui.screen();
				require(screen.searchBounds().bottom() == 208, "Search above Seed Finder");
				require(screen.categoryBounds(Category.RENDER).bottom() == 220, "Render above Chests");
				require(FutureClickGuiScreen.positionsJson().equals(layout), "Layout changed stored positions");
				screen.mouseScrolled(36, 90, 0, -10000);
				screen.mouseScrolled(539, 90, 0, -10000);
			});
			context.waitTicks(2);
			context.takeScreenshot("stacked_scrolled");
			context.runOnClient(mc -> {
				var screen = (FutureClickGuiScreen) mc.gui.screen();
				var left = new MouseButtonInfo(InputConstants.MOUSE_BUTTON_LEFT, 0);
				screen.mouseClicked(new MouseButtonEvent(20, 217, left), false);
				screen.mouseDragged(new MouseButtonEvent(20, 185, left), 0, -32);
				screen.mouseReleased(new MouseButtonEvent(20, 185, left));
			});
			context.waitTicks(2);
			context.runOnClient(mc -> {
				var screen = (FutureClickGuiScreen) mc.gui.screen();
				require(screen.searchBounds().bottom() == 176, "Search follows dragged Seed Finder");
				require(screen.categoryBounds(Category.RENDER).bottom() == 220, "Other columns stay put");
			});
		} finally {
			context.runOnClient(mc -> {
				mc.gui.setScreen(null);
				mc.options.guiScale().set(scale);
				FutureClickGuiScreen.loadPositions(previous);
			});
		}
	}

	private static void checkMotionTiming(int millis, float rate, int expectedMillis) {
		GuiMotion.frame(0, rate);
		var motion = new GuiMotion(millis, 0);
		motion.toward(true);
		// The first frame includes 8 ms of progress. Cubic ease-out reaches 7/8 at halfway.
		GuiMotion.frame((expectedMillis / 2 - 8) * 1_000_000L, rate);
		require(motion.toward(true) == 0.875f, "Unexpected timing for " + millis + " ms at " + rate);
		GuiMotion.frame((expectedMillis - 8) * 1_000_000L, rate);
		require(motion.toward(true) == 1, "Transition did not finish at " + rate);
	}

	private static void checkMotion() {
		try {
			checkMotionTiming(80, 1, 160);
			checkMotionTiming(125, 1, 180);
			checkMotionTiming(125, 0.5f, 360);
			checkMotionTiming(125, 1.5f, 120);
			checkMotionTiming(125, 2, 90);
			GuiMotion.frame(0, 1);
			var motion = new GuiMotion(100);
			require(motion.toward(false) == 0, "No transition on first display");
			float first = motion.toward(true);
			var sparse = new GuiMotion(100, 0);
			sparse.toward(true);
			GuiMotion.frame(16_000_000, 1);
			motion.toward(true);
			GuiMotion.frame(32_000_000, 1);
			float second = motion.toward(true);
			require(second == sparse.toward(true), "Timing is independent of frame count");
			require(first > 0 && first < second && second < 1, "Immediate, progressive toggle feedback");
			float reversed = motion.toward(false);
			require(reversed > 0 && reversed < second, "Reverse from the visible value");
			GuiMotion.frame(212_000_000, 1);
			require(motion.toward(false) == 0, "Transition finishes exactly");
			var wheel = new GuiMotion.Scroll();
			GuiMotion.frame(220_000_000, 1);
			motion.toward(true);
			wheel.move(24, 80);
			int shown = wheel.display(80);
			require(shown >= 20 && shown < 24, "Wheel moves immediately");
			wheel.move(-24, 80);
			require(wheel.display(80) <= 4, "No queued wheel motion");
			GuiMotion.frame(221_000_000, 0);
			require(wheel.display(80) == 0 && motion.toward(false) == 0, "Zero speed snaps active transitions");
			wheel.move(30, 80);
			require(wheel.display(80) == 30, "Disabled wheel animation");
			wheel.jump(40);
			require(wheel.display(10) == 10 && wheel.target() == 10, "Reclamp after panel resize");

			GuiMotion.frame(222_000_000, 1);
			var setting = new ModeSetting("Test", "", "a", "a", "b", "c", "d");
			var dropdown = new ModeComponent(setting);
			dropdown.setBounds(0, 0, 100);
			int closed = dropdown.getHeight();
			require(dropdown.mouseClicked(10, 15, InputConstants.MOUSE_BUTTON_LEFT) && dropdown.getHeight() > closed, "Immediate dropdown layout");
			require(dropdown.mouseClicked(10, 60, InputConstants.MOUSE_BUTTON_LEFT) && setting.is("d") && dropdown.getHeight() == closed,
					"Last option clickable and dropdown closed without waiting for a frame");
			var color = new ColorComponent(new ColorSetting("Test", "", 0xFFFFFFFF));
			color.setBounds(0, 0, 100);
			closed = color.getHeight();
			require(color.mouseClicked(5, 5, InputConstants.MOUSE_BUTTON_LEFT) && color.getHeight() > closed, "Immediate picker layout");
			require(color.mouseClicked(5, 5, InputConstants.MOUSE_BUTTON_LEFT) && color.getHeight() == closed && !color.isExpanded(), "Immediate picker close");
			var number = new NumberSetting("Test", "", 0, 0, 100, 1);
			var slider = new SliderComponent(number);
			slider.setBounds(0, 0, 100);
			slider.mouseClicked(20, 10, InputConstants.MOUSE_BUTTON_LEFT);
			require(number.getInt() == 20, "Immediate slider press");
			slider.mouseDragged(90, 10);
			require(number.getInt() == 90, "Immediate slider drag");
			slider.mouseReleased();
		} finally {
			GuiMotion.beginFrame();
		}
	}

	private static void checkPanelLayout() {
		var layout = new FuturePanelLayout(1280, 716);
		var chest = layout.place(940, 470, 304, 240);
		var seeds = layout.place(634, 420, 304, 240);
		var search = layout.place(820, 10, 202, 73);
		var world = layout.place(680, 10, 100, 28);
		var adjacent = layout.place(534, 10, 100, 28);
		require(search.bottom() <= seeds.y() && layout.available(search) == seeds.y() - search.y() - 4,
				"Expanded search stops at the nearer of two lower panels");
		require(layout.available(world) == seeds.y() - world.y() - 4, "Category stops above seed map");
		require(layout.available(adjacent) == 706, "Adjacent columns keep full height");
		var lower = layout.place(680, 200, 100, 28);
		require(layout.available(world) == lower.y() - world.y() - 4, "Stacked module lists");
		var underChest = layout.place(chest.x() + 90, 12, 100, 28);
		require(layout.available(underChest) == chest.y() - underChest.y() - 4, "Leave chest controls clear");
	}

	private static void checkPickerHistory() {
		var blocks = new BlockListSetting("Blocks", "", Set.of("minecraft:stone"));
		var edits = new ArrayList<Setting.Snapshot<?>>();
		Setting.recording(s -> edits.add(s.snapshot()), () -> blocks.get().add("minecraft:glass"));
		require(blocks.modified() && edits.size() == 1, "In-place picker edit");
		edits.getFirst().restore();
		require(!blocks.modified() && blocks.get().size() == 1, "Picker undo");
		blocks.get().clear();
		blocks.reset();
		require(blocks.get().contains("minecraft:stone") && !edits.getFirst().changed(), "Independent picker defaults");
	}

	private static void click(net.minecraft.client.gui.screens.Screen screen, int x, int y) {
		var event = new MouseButtonEvent(x, y, new MouseButtonInfo(InputConstants.MOUSE_BUTTON_LEFT, 0));
		screen.mouseClicked(event, false);
		screen.mouseReleased(event);
	}

	private static void ctrl(net.minecraft.client.gui.screens.Screen screen, int key) {
		screen.keyPressed(new KeyEvent(key, 0, InputConstants.MOD_CONTROL, false));
	}

	private static void require(boolean passed, String message) {
		if (!passed) throw new AssertionError(message);
	}
}
