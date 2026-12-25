package unlucky.utility.client.config;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;

import com.google.gson.JsonParser;
import unlucky.utility.client.UnluckyClient;
import unlucky.utility.client.module.modules.render.BlockOutline;

/** Exercise real atomic replaces and rotation without touching the player's profile directory. */
public final class ConfigHistoryCheck {
	private ConfigHistoryCheck() {}

	public static void run() {
		try {
			Path dir = Files.createTempDirectory("unlucky-config-test");
			var config = new ConfigManager(dir);
			var original = config.toJson();
			try {
				var opacity = UnluckyClient.INSTANCE.modules.get(BlockOutline.class).ghostOpacity;
				for (int i = 20; i <= 80; i += 5) {
					opacity.set((double) i);
					config.save();
				}
				config.save();
				var backups = config.listBackups();
				require(backups.size() == 10, "Keep ten backups, got " + backups.size());
				for (int i = 0; i < backups.size(); i++) {
					var json = JsonParser.parseString(Files.readString(backups.get(i))).getAsJsonObject();
					require(!json.has("seedFinderSeeds") && !json.has("recentModules"), "Local data in backup");
					require(json.getAsJsonObject("modules").getAsJsonObject("BlockOutline").getAsJsonObject("settings")
							.getAsJsonObject("Ghost opacity").get("value").getAsInt() == 75 - 5 * i, "Rotation order");
				}
				opacity.set(70.0);
				config.loadProfile(backups.getLast());
				require(opacity.getInt() == 30, "Restore oldest before rotation");
				config.loadProfile(config.listBackups().getFirst());
				require(opacity.getInt() == 70, "Preserve unsaved changes before restoring");
				config.saveProfile("test");
				opacity.set(60.0);
				Path named = config.listProfiles().getFirst();
				var history = config.listBackups();
				var review = config.preview(named);
				require(opacity.getInt() == 60 && history.equals(config.listBackups()), "Preview cannot apply or rotate");
				require(review.changes().size() == 1 && review.changes().getFirst().label().equals("BlockOutline / Ghost opacity")
						&& review.changes().getFirst().after().equals("70"), "Preview named profile " + review.changes());
				Files.writeString(named, "{}");
				require(!config.confirm(review, false).startsWith("§c") && opacity.getInt() == 70, "Apply reviewed snapshot");
				require(config.preview(config.listBackups().getFirst()).changes().size() == 1, "Compare history");
				config.loadProfile(config.listBackups().getFirst());
				require(opacity.getInt() == 60, "Before profile load");
				var sample = config.toJson();
				var block = sample.getAsJsonObject("modules").getAsJsonObject("BlockOutline");
				var module = UnluckyClient.INSTANCE.modules.get(BlockOutline.class);
				boolean active = module.isEnabled();
				block.addProperty("enabled", !active);
				block.getAsJsonObject("settings").getAsJsonObject("Ghost opacity").addProperty("value", 88);
				sample.addProperty("seedFinderSeed", "private");
				Path imported = dir.resolve("sample.json");
				Files.writeString(imported, sample.toString());
				var partial = config.preview(imported);
				require(partial.count() == 2, "Toggle and opacity changes");
				partial.selectAll(false);
				require(partial.count() == 0, "Deselect all");
				partial.toggle(1);
				require(!config.confirm(partial, true).startsWith("§c") && opacity.getInt() == 90
						&& module.isEnabled() == active, "Selective import and numeric step");
				var shared = JsonParser.parseString(Files.readString(config.configsDir().resolve("sample.json"))).getAsJsonObject();
				require(!shared.has("seedFinderSeed") && shared.getAsJsonObject("modules").getAsJsonObject("BlockOutline")
						.get("enabled").getAsBoolean() != active, "Full import stored without private fields");
				config.loadProfile(config.listBackups().getFirst());
				require(opacity.getInt() == 60, "Selective import backed up current settings");
				Path invalid = dir.resolve("invalid.json");
				Files.writeString(invalid, "{}");
				require(config.loadProfile(invalid).startsWith("§c") && opacity.getInt() == 60, "Reject unrelated JSON");
				try (var paths = Files.walk(dir)) {
					require(paths.noneMatch(p -> p.toString().endsWith(".tmp")), "Leaked temporary file");
				}
			} finally {
				config.apply(original);
				try (var paths = Files.walk(dir)) {
					for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) Files.delete(path);
				}
			}
		} catch (IOException e) {
			throw new AssertionError(e);
		}
	}

	private static void require(boolean passed, String message) {
		if (!passed) throw new AssertionError(message);
	}
}
