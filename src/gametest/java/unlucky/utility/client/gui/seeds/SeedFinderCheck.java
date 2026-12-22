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

			style(context, "Skeet");
			context.runOnClient(mc -> ClickGuiScreen.selectSeeds());
			context.setScreen(() -> ClickGuiScreen.create(null));
			context.waitTicks(5);
			context.getInput().typeChars("12345");
			context.waitFor(mc -> SeedPanel.MAP.seed() != null && SeedPanel.MAP.seed() == 12345L
					&& !SeedPanel.MAP.biomes().isEmpty() && !SeedPanel.MAP.loading(), 600);
			context.waitTicks(5);
			context.takeScreenshot("seed-finder-skeet");
			context.getInput().pressKey(InputConstants.KEY_TAB);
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

			style(context, "Future");
			context.setScreen(() -> ClickGuiScreen.create(null));
			context.waitTicks(10);
			JsonObject at = context.computeOnClient(mc -> FutureClickGuiScreen.positionsJson().getAsJsonObject("seeds"));
			click(context, at.get("x").getAsInt() + 20, at.get("y").getAsInt() + 22);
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
