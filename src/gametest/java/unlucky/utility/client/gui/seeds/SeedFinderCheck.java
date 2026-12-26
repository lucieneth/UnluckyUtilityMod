package unlucky.utility.client.gui.seeds;

import com.google.gson.JsonObject;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.Window;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.biome.NoiseBiomeResolver;
import unlucky.utility.client.UnluckyClient;
import unlucky.utility.client.module.modules.render.Atlas;
import unlucky.utility.client.util.waypoints.NavigationPin;
import unlucky.utility.client.util.PerformanceMonitor;
import unlucky.utility.client.gui.atlas.AtlasScreen;
import unlucky.utility.client.gui.clickgui.ClickGuiPalette;
import unlucky.utility.client.gui.configs.ConfigsScreen;
import unlucky.utility.client.gui.console.ConsoleScreen;
import unlucky.utility.client.gui.friends.FriendsScreen;
import unlucky.utility.client.gui.hud.HudEditorScreen;
import unlucky.utility.client.gui.clickgui.ClickGuiScreen;
import unlucky.utility.client.gui.clickgui.FutureClickGuiScreen;
import unlucky.utility.client.gui.seeds.SeedWorld.Dimension;
import unlucky.utility.client.module.modules.client.ThemeModule;

/**
 * Seed Finder against the game: its biomes have to match what a real, normally generated world
 * with the same seed reports, and typing, searching and both ClickGUIs have to work on top of it.
 */
public final class SeedFinderCheck {
	private SeedFinderCheck() {
	}

	public static void run(ClientGameTestContext context) {
		try (TestSingleplayerContext world = context.worldBuilder().setUseConsistentSettings(false).create()) {
			world.getServer().runOnServer(server -> {
				long seed = server.getWorldGenSettings().options().seed();
				for (Dimension dimension : Dimension.values()) {
					for (int y : new int[] {SeedWorld.SURFACE_Y, 0, -52}) {
						compare(server.getLevel(dimension.level), new SeedWorld(seed, dimension, y), dimension, y);
					}
				}
			});

			var atlas = context.computeOnClient(mc -> UnluckyClient.INSTANCE.modules.get(Atlas.class));
			boolean wasOn = atlas.isEnabled();
			context.getInput().pressKey(atlas.getKeyBind());
			context.waitFor(mc -> mc.gui.screen() instanceof unlucky.utility.client.gui.atlas.AtlasScreen, 60);
			context.waitTicks(90);
			context.runOnClient(mc -> PerformanceMonitor.start(false));
			context.waitTicks(40);
			context.runOnClient(mc -> {
				PerformanceMonitor.stop();
				var report = PerformanceMonitor.report();
				var row = report.rows().stream().filter(r -> r.name().equals("Atlas")).findFirst().orElseThrow();
				System.out.println("[atlas] map open, " + report.frames() + " frames, CPU ms " + row);
			});
			context.takeScreenshot("atlas-terrain");
			click(context, 12, 75);
			if (context.computeOnClient(mc -> NavigationPin.current() != null)) throw new AssertionError("Pin outside Atlas");
			click(context, 60, 75);
			var point = context.computeOnClient(mc -> NavigationPin.current());
			if (point == null) throw new AssertionError("Atlas pin");
			int headerY = context.computeOnClient(mc -> ClickGuiPalette.future() ? 36 : 44);
			// At the test GUI size (427 x 240), zoom out around the center, then select the same pixel.
			click(context, 288, headerY);
			if (!context.computeOnClient(mc -> NavigationPin.current() == point)) throw new AssertionError("Header set a pin");
			click(context, 60, 75);
			if (!context.computeOnClient(mc -> NavigationPin.current().pos.getX() < point.pos.getX() - 50))
				throw new AssertionError("Atlas zoom out");
			click(context, 363, headerY);
			context.waitFor(mc -> mc.gui.screen() == null, 30);
			context.runOnClient(mc -> {
				NavigationPin.clear();
				mc.gui.setScreen(null);
				atlas.setEnabledSilently(wasOn);
			});
			style(context, "Skeet");
			context.runOnClient(mc -> ClickGuiScreen.selectSeeds());
			context.setScreen(() -> ClickGuiScreen.create(null));
			context.waitTicks(5);
			context.getInput().typeChars("12345");
			context.waitFor(mc -> SeedPanel.MAP.seed() != null && SeedPanel.MAP.seed() == 12345L
					&& !SeedPanel.MAP.biomes().isEmpty() && !SeedPanel.MAP.loading(), 600);
			context.waitTicks(5);
			context.takeScreenshot("seed-finder-skeet");
			// Exercise the real Biomes switch on the default 427 x 240 gametest layout.
			boolean standard = context.computeOnClient(mc -> mc.gui.screen().width == 427 && mc.gui.screen().height == 240);
			if (standard) {
				click(context, 364, 160);
				click(context, 206, 178);
				if (!"#villages".equals(SeedPanel.MAP.selected())) throw new AssertionError("Structure filter");
				click(context, 84, 216);
			} else {
				context.runOnClient(mc -> {
					SeedPanel.MAP.select("#villages");
					SeedPanel.MAP.findNearest(0, 0);
				});
			}
			context.waitFor(mc -> SeedPanel.MAP.result() != null && !SeedPanel.MAP.sites().isEmpty(), 400);
			if (!SeedPanel.MAP.result().found()) throw new AssertionError("Village search");
			context.waitFor(mc -> !SeedPanel.MAP.loading(), 600);
			context.waitTicks(3);
			context.takeScreenshot("seed-villages");
			if (standard) {
				click(context, 231, 91);
				if (!context.computeOnClient(mc -> NavigationPin.current() != null
						&& NavigationPin.current().pos.getX() == SeedPanel.MAP.result().x()
						&& NavigationPin.current().pos.getZ() == SeedPanel.MAP.result().z()))
					throw new AssertionError("Pin must snap to village center");
				context.runOnClient(mc -> NavigationPin.clear());
				click(context, 364, 160);
			} else {
				context.runOnClient(mc -> SeedPanel.MAP.select(null));
				context.getInput().pressKey(InputConstants.KEY_TAB);
			}
			context.getInput().typeChars("cherry");
			context.getInput().pressKey(InputConstants.KEY_RETURN);
			context.getInput().pressKey(InputConstants.KEY_RETURN);
			context.waitFor(mc -> SeedPanel.MAP.result() != null && !SeedPanel.MAP.loading(), 1200);
			SeedMap.Result result = SeedPanel.MAP.result();
			int index = new SeedWorld(12345L, Dimension.OVERWORLD, SeedWorld.SURFACE_Y).sample(result.x(), result.z());
			if (!result.found() || !"cherry_grove".equals(SeedPanel.MAP.biomes().get(index))) {
				throw new AssertionError("Nearest cherry grove went to " + result);
			}
			context.waitTicks(5);
			context.takeScreenshot("seed-finder-skeet-nearest");

			checkPanels(context, atlas);
			style(context, "Future");
			context.setScreen(() -> ClickGuiScreen.create(null));
			context.waitTicks(10);
			var at = context.computeOnClient(mc -> ((FutureClickGuiScreen) mc.gui.screen()).seedPanelBounds());
			click(context, at.left() + 20, at.top() + 22);
			if (!context.computeOnClient(mc -> mc.gui.screen() instanceof FutureClickGuiScreen gui && gui.isTyping())) {
				throw new AssertionError("Clicking the seed field in the Future GUI did not focus it");
			}
			context.waitFor(mc -> !SeedPanel.MAP.loading(), 600);
			context.waitTicks(5);
			context.takeScreenshot("seed-finder-future");

			// a window large enough for the map beside Chests, laid out from scratch
			JsonObject layout = context.computeOnClient(mc -> FutureClickGuiScreen.positionsJson());
			int scale = context.computeOnClient(mc -> mc.options.guiScale().get());
			context.runOnClient(mc -> {
				FutureClickGuiScreen.loadPositions(new JsonObject());
				mc.options.guiScale().set(1);
			});
			context.waitTicks(2);
			context.setScreen(() -> ClickGuiScreen.create(null));
			context.waitTicks(10);
			context.waitFor(mc -> !SeedPanel.MAP.loading(), 600);
			context.waitTicks(5);
			context.takeScreenshot("seed-finder-future-wide");
			context.runOnClient(mc -> {
				mc.options.guiScale().set(scale);
				FutureClickGuiScreen.loadPositions(layout);
			});
			context.setScreen(() -> null);
		}
		context.setScreen(TitleScreen::new);
		context.waitTick();
	}

	private static void compare(ServerLevel level, SeedWorld ours, Dimension dimension, int y) {
		var source = level.getChunkSource();
		NoiseBiomeResolver world = source.getGenerator().getBiomeSource().createUncachedResolver(source.randomState());
		for (int x = -6000; x <= 6000; x += 444) {
			for (int z = -6000; z <= 6000; z += 444) {
				String real = world.getNoiseBiome(x >> 2, y >> 2, z >> 2)
						.unwrapKey().orElseThrow().identifier().getPath();
				int index = ours.sample(x, z);
				String found = index < 0 ? "nothing" : ours.biomes.get(index);
				if (!real.equals(found)) {
					throw new AssertionError(dimension + " " + x + " " + y + " " + z + ": the world has "
							+ real + ", Seed Finder says " + found);
				}
			}
		}
	}

	private static void checkPanels(ClientGameTestContext context, Atlas atlas) {
		var theme = UnluckyClient.INSTANCE.modules.get(ThemeModule.class);
		var color = theme.futureColor.get();
		var blur = theme.blur.get();
		var opacity = theme.panelOpacity.get();
		var dim = theme.backgroundDim.get();
		try {
			context.runOnClient(mc -> {
				theme.futureColor.set(0xFF2CBCD4);
				theme.blur.set(true);
			});
			style(context, "Future");
			context.setScreen(() -> new AtlasScreen(atlas));
			context.waitTicks(4);
			if (!context.computeOnClient(mc -> ClickGuiPalette.accent1() == 0xFF2CBCD4
					&& ClickGuiPalette.accent2() == 0xFF2CBCD4)) throw new AssertionError("Future colors");
			context.takeScreenshot("atlas-future");
			context.setScreen(FriendsScreen::new);
			context.waitTicks(3);
			context.takeScreenshot("friends-future");
			context.setScreen(ConfigsScreen::new);
			context.waitTicks(3);
			context.takeScreenshot("configs-future");
			context.runOnClient(mc -> {
				theme.futureColor.set(0xFFDA506A);
				theme.panelOpacity.set(85.0);
				theme.backgroundDim.set(25.0);
				theme.blur.set(false);
			});
			context.waitTicks(3);
			context.takeScreenshot("configs-future-changed");
			context.setScreen(ConsoleScreen::new);
			context.waitTicks(3);
			context.takeScreenshot("console-future");
			context.setScreen(HudEditorScreen::new);
			context.waitTicks(3);
			context.takeScreenshot("hud-future");
			context.setScreen(FriendsScreen::new);
			style(context, "Skeet");
			context.waitTicks(3);
			context.takeScreenshot("friends-skeet");
		} finally {
			context.runOnClient(mc -> {
				mc.gui.setScreen(null);
				theme.futureColor.set(color);
				theme.blur.set(blur);
				theme.panelOpacity.set(opacity);
				theme.backgroundDim.set(dim);
				theme.clickGuiStyle.set("Skeet");
			});
		}
	}

	private static void style(ClientGameTestContext context, String style) {
		context.runOnClient(mc -> UnluckyClient.INSTANCE.modules.get(ThemeModule.class).clickGuiStyle.set(style));
	}

	private static void click(ClientGameTestContext context, int guiX, int guiY) {
		double[] window = context.computeOnClient(mc -> {
			Window w = mc.getWindow();
			return new double[] {
					(guiX + 0.5) * w.getScreenWidth() / w.getGuiScaledWidth(),
					(guiY + 0.5) * w.getScreenHeight() / w.getGuiScaledHeight()};
		});
		context.getInput().setCursorPos(window[0], window[1]);
		context.waitTick();
		context.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
		context.waitTicks(2);
	}
}
