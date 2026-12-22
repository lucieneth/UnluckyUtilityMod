package unlucky.utility.test;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.entrypoint.PreLaunchEntrypoint;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import unlucky.utility.client.UnluckyClient;
import unlucky.utility.client.gui.hud.HudWidget;
import unlucky.utility.client.gui.seeds.SeedPanel;
import unlucky.utility.client.module.Module;
import unlucky.utility.client.settings.NumberSetting;
import unlucky.utility.client.settings.Setting;

/**
 * A config saved with Freecam and Line on has to load whole.
 *
 * <p>Both used to throw when switched on during startup, before the game has its options and
 * renderer. That dropped every module after them and the HUD, and the save on exit made it
 * permanent. It only happens while the client initialises, so the config is written before
 * launch and the test looks at what came of it. The rest of the file is the bundled default, so
 * the other tests still start from what a new install has. Runs whatever the filter says.
 */
public class ConfigTest implements PreLaunchEntrypoint, FabricClientGameTest {
	private static final Logger LOGGER = LoggerFactory.getLogger("unlucky-test");
	private static final List<String> CRASHED = List.of("Freecam", "Line");
	private static final double ZOOM = 7.5;
	private static final double WIDGET_Y = 0.25;
	private static final String SEED = "config test";

	private static JsonObject bundled() {
		Path path = FabricLoader.getInstance().getModContainer("unlucky").orElseThrow()
				.findPath("assets/unlucky/default_config.json").orElseThrow();
		try {
			return JsonParser.parseString(Files.readString(path)).getAsJsonObject();
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	private static Path folder() {
		return FabricLoader.getInstance().getConfigDir().resolve("unlucky");
	}

	private static JsonObject module(JsonObject root, String name) {
		JsonObject modules = root.getAsJsonObject("modules");
		if (!modules.has(name)) {
			modules.add(name, new JsonObject());
		}
		return modules.getAsJsonObject(name);
	}

	private static JsonObject zoomFactor(JsonObject root) {
		return module(root, "Zoom").getAsJsonObject("settings").getAsJsonObject("Factor");
	}

	@Override
	public void onPreLaunch() {
		try {
			JsonObject root = bundled();
			for (String name : CRASHED) {
				module(root, name).addProperty("enabled", true);
			}
			zoomFactor(root).addProperty("value", ZOOM);
			root.getAsJsonObject("hud").getAsJsonObject("Coords").addProperty("fy", WIDGET_Y);
			root.addProperty("seedFinderSeed", SEED);
			Files.createDirectories(folder());
			Files.writeString(folder().resolve("config.json"), root.toString());
		} catch (IOException e) {
			throw new IllegalStateException("Could not write the test config", e);
		}
	}

	@Override
	public void runTest(ClientGameTestContext context) {
		context.runOnClient(mc -> {
			JsonObject defaults = bundled();
			UnluckyClient client = UnluckyClient.INSTANCE;
			Module zoom = byName("Zoom");
			NumberSetting factor = null;
			for (Setting<?> setting : zoom.getSettings()) {
				if (setting.getName().equals("Factor")) {
					factor = (NumberSetting) setting;
				}
			}
			expect("Zoom's Factor, after the modules that crashed", ZOOM, factor.get().doubleValue());
			HudWidget coords = client.hud.widgets().stream()
					.filter(widget -> widget.getConfigKey().equals("Coords")).findFirst().orElseThrow();
			expect("the Coords widget's position", (float) WIDGET_Y, (float) coords.getFracY());
			expect("the Seed Finder seed", SEED, SeedPanel.savedSeed());
			if (client.config.toJson().has("seedFinderSeed")) {
				throw new AssertionError("Profiles would carry the Seed Finder seed");
			}

			Set<String> wanted = new TreeSet<>();
			defaults.getAsJsonObject("modules").entrySet().forEach(entry -> {
				JsonObject module = entry.getValue().getAsJsonObject();
				if (module.has("enabled") && module.get("enabled").getAsBoolean()) {
					wanted.add(entry.getKey());
				}
			});
			Set<String> enabled = new TreeSet<>();
			for (Module module : client.modules.all()) {
				if (module.persistsEnabled() && module.isEnabled() && !CRASHED.contains(module.getName())) {
					enabled.add(module.getName());
				}
			}
			expect("the modules a new install starts with", wanted, enabled);

			// back to the plain default for the tests after this one
			factor.set(zoomFactor(defaults).get("value").getAsDouble());
			CRASHED.forEach(name -> byName(name).setEnabledSilently(false));
			SeedPanel.restoreSeed("");
		});
		LOGGER.info("[config] a config with {} on loads whole", CRASHED);
	}

	private static Module byName(String name) {
		return UnluckyClient.INSTANCE.modules.all().stream()
				.filter(module -> module.getName().equals(name)).findFirst().orElseThrow();
	}

	private static void expect(String what, Object wanted, Object found) {
		if (!wanted.equals(found)) {
			throw new AssertionError("Loading the config: " + what + " should be " + wanted + ", got " + found);
		}
	}
}
