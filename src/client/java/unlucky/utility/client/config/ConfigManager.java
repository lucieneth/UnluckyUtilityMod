package unlucky.utility.client.config;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.fabricmc.loader.api.FabricLoader;
import unlucky.utility.client.UnluckyClient;
import unlucky.utility.client.UnluckyClientMod;
import unlucky.utility.client.gui.clickgui.FutureClickGuiScreen;
import unlucky.utility.client.gui.hud.HudWidget;
import unlucky.utility.client.gui.seeds.SeedPanel;
import unlucky.utility.client.module.Module;
import unlucky.utility.client.settings.ActionSetting;
import unlucky.utility.client.settings.BlockListSetting;
import unlucky.utility.client.settings.BooleanSetting;
import unlucky.utility.client.settings.ColorSetting;
import unlucky.utility.client.settings.KeybindSetting;
import unlucky.utility.client.util.Keys;
import unlucky.utility.client.settings.ModeSetting;
import unlucky.utility.client.settings.NumberSetting;
import unlucky.utility.client.settings.Setting;

public final class ConfigManager {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

	/** Shipped in the jar; see {@link #applyBundledDefaults}. */
	private static final String DEFAULT_CONFIG = "/assets/unlucky/default_config.json";

	private final Path directory;
	private final ConfigFiles files;
	private String lastSaved;

	public ConfigManager() {
		this(FabricLoader.getInstance().getConfigDir().resolve("unlucky"));
	}

	ConfigManager(Path directory) {
		this.directory = directory;
		this.files = new ConfigFiles(directory);
	}

	/** Everything client-side lives under config/unlucky/: config, friends, cape cache. */
	private Path file() {
		return directory.resolve("config.json");
	}

	/** Pre-2026-07 location; moved into the unlucky folder on first load, then unused. */
	private Path legacyFile() {
		return directory.resolveSibling("unlucky.json");
	}

	/** Where named profiles live; the active config stays {@code config.json} beside it. */
	public Path configsDir() {
		return directory.resolve("configs");
	}

	public synchronized void save() {
		try {
			JsonObject profile = toJson();
			String json = GSON.toJson(profile);
			if (lastSaved != null && !lastSaved.equals(json)) files.backup(lastSaved);
			saveActive(profile, json);
		} catch (IOException | RuntimeException e) {
			UnluckyClientMod.LOGGER.error("Failed to save config", e);
		}
	}

	private void saveActive(JsonObject profile, String json) throws IOException {
		// Local fields stay out of shared profiles and the configuration history.
		profile.addProperty("seedFinderSeed", SeedPanel.savedSeed());
		profile.add("seedFinderSeeds", SeedPanel.savedSeeds());
		UnluckyClient.INSTANCE.quickAccess.save(profile);
		ConfigFiles.write(file(), GSON.toJson(profile));
		lastSaved = json;
	}

	public java.util.List<Path> listBackups() {
		try {
			return files.list();
		} catch (IOException e) {
			UnluckyClientMod.LOGGER.error("Failed to list configuration backups", e);
			return java.util.List.of();
		}
	}

	public void exportProfile(Path destination) throws IOException {
		ConfigFiles.write(destination, GSON.toJson(toJson()));
	}

	/** The full client state as one JsonObject — the active config and every profile share this shape. */
	public JsonObject toJson() {
		UnluckyClient client = UnluckyClient.INSTANCE;
		JsonObject root = new JsonObject();
		// Marks the key codes below as SDL (26.3+) rather than GLFW. Its absence is what
		// tells apply() to run migrateSdlKeyCodes once; see Keys#fromGlfw.
		root.addProperty("keyCodes", "sdl");
		root.addProperty("clickGuiKey", client.clickGuiKey);
		root.addProperty("hudEditorKey", client.hudEditorKey);
		root.addProperty("consoleKey", client.consoleKey);

		JsonObject modules = new JsonObject();
		for (Module module : client.modules.all()) {
			JsonObject moduleJson = new JsonObject();
			if (module.persistsEnabled()) {
				moduleJson.addProperty("enabled", module.isEnabled());
			}
			moduleJson.addProperty("bind", module.getKeyBind());
			JsonObject settings = new JsonObject();
			for (Setting<?> setting : module.getSettings()) {
				if (setting instanceof ActionSetting || setting instanceof unlucky.utility.client.settings.PreviewSetting) {
					continue;
				}
				settings.add(setting.getName(), serialize(setting));
			}
			moduleJson.add("settings", settings);
			modules.add(module.getName(), moduleJson);
		}
		root.add("modules", modules);

		JsonObject hud = new JsonObject();
		for (HudWidget widget : client.hud.widgets()) {
			JsonObject widgetJson = new JsonObject();
			if (!widget.isPrimaryInstance()) {
				widgetJson.addProperty("duplicate", true);
				widgetJson.addProperty("instanceId", widget.getInstanceId());
				widgetJson.addProperty("type", widget.getWidgetTypeId());
				widgetJson.addProperty("displayName", widget.getDisplayName());
			}
			if (widget.editorGroup() != null) widgetJson.addProperty("group", widget.editorGroup());
			widgetJson.addProperty("fx", widget.getFracX());
			widgetJson.addProperty("fy", widget.getFracY());
			JsonObject widgetSettings = new JsonObject();
			for (Setting<?> setting : widget.settings()) {
				widgetSettings.add(widget.settingKey(setting), serialize(setting));
			}
			widgetJson.add("settings", widgetSettings);
			// Primary widgets deliberately retain their legacy name keys. A copy's
			// stable ID is its key, so multiple instances never overwrite each other.
			hud.add(widget.getConfigKey(), widgetJson);
		}
		root.add("hud", hud);
		root.add("futureClickGui", FutureClickGuiScreen.positionsJson());
		return root;
	}

	/** Capture first-install preferences once, before reading any user config. Do not
	 * apply the profile itself here, since that also starts modules and changes the HUD. */
	public void captureDefaults() {
		JsonObject modules = new JsonObject();
		try (InputStream in = ConfigManager.class.getResourceAsStream(DEFAULT_CONFIG)) {
			if (in != null) {
				JsonObject root = JsonParser.parseString(new String(in.readAllBytes(), StandardCharsets.UTF_8)).getAsJsonObject();
				if (root.has("modules")) modules = root.getAsJsonObject("modules");
			}
		} catch (IOException | RuntimeException e) {
			UnluckyClientMod.LOGGER.warn("Using code defaults for setting resets", e);
		}
		for (Module module : UnluckyClient.INSTANCE.modules.all()) {
			JsonObject entry = object(modules, module.getName());
			JsonObject settings = entry == null ? null : object(entry, "settings");
			for (Setting<?> setting : module.getSettings()) {
				if (!setting.editable()) continue;
				if (settings == null || !settings.has(setting.getName())) {
					setting.captureDefault();
					continue;
				}
				var original = setting.snapshot();
				try {
					deserialize(setting, settings.get(setting.getName()));
					setting.captureDefault();
				} catch (RuntimeException e) {
					UnluckyClientMod.LOGGER.warn("Ignoring invalid default for {} / {}", module.getName(), setting.getName(), e);
				} finally {
					original.restore();
				}
			}
		}
	}

	public void load() {
		if (!Files.exists(file()) && Files.exists(legacyFile())) {
			try {
				Files.createDirectories(file().getParent());
				Files.move(legacyFile(), file());
			} catch (IOException e) {
				UnluckyClientMod.LOGGER.error("Failed to migrate config into the unlucky folder", e);
			}
		}
		if (!Files.exists(file())) {
			applyBundledDefaults();
			lastSaved = GSON.toJson(toJson());
			return;
		}
		try {
			JsonObject root = JsonParser.parseString(Files.readString(file())).getAsJsonObject();
			apply(root);
			UnluckyClient.INSTANCE.quickAccess.load(root);
			lastSaved = GSON.toJson(toJson());
			if (root.has("seedFinderSeed")) {
				SeedPanel.restoreSeed(root.get("seedFinderSeed").getAsString());
			}
			if (root.has("seedFinderSeeds")) {
				SeedPanel.restoreSeeds(root.getAsJsonObject("seedFinderSeeds"));
			}
		} catch (Exception e) {
			UnluckyClientMod.LOGGER.error("Failed to load config", e);
			// The shutdown save replaces config.json with whatever did load, so keep the original.
			try {
				Files.copy(file(), file().resolveSibling("config.failed-" + System.currentTimeMillis() + ".json"));
			} catch (IOException copyError) {
				UnluckyClientMod.LOGGER.error("Failed to back up the config that did not load", copyError);
			}
		}
	}

	/**
	 * The first-run baseline: theme colors, the modules a new install starts with, and the HUD
	 * layout. Applied only when there is no {@code config.json} at all, so it can never overwrite
	 * a returning user's settings.
	 *
	 * <p>It is the ordinary {@link #apply} contract doing the work, which is what keeps the file
	 * maintainable: unknown keys are ignored and absent keys leave the code default alone, so a
	 * baseline written against an older build still applies cleanly and simply says nothing about
	 * modules added since. That is also why the shipped copy carries <b>no {@code Hidden}
	 * entries</b> — hiding is a code default ({@code Module.hiddenByDefault()}), and a stale
	 * baseline listing every module as visible would silently undo it.
	 *
	 * <p>A copy is dropped into {@code configs/basic.json} so the baseline is also a profile you
	 * can return to from the Configs screen. Never overwritten — if one is already there it is
	 * the user's, whatever it now contains.
	 */
	private void applyBundledDefaults() {
		try (InputStream in = ConfigManager.class.getResourceAsStream(DEFAULT_CONFIG)) {
			if (in == null) {
				UnluckyClientMod.LOGGER.warn("No bundled default config at {}", DEFAULT_CONFIG);
				return;
			}
			String json = new String(in.readAllBytes(), StandardCharsets.UTF_8);
			apply(JsonParser.parseString(json).getAsJsonObject());
			Path profile = configsDir().resolve("basic.json");
			if (!Files.exists(profile)) {
				Files.createDirectories(configsDir());
				ConfigFiles.write(profile, json);
			}
			UnluckyClientMod.LOGGER.info("First run: applied the bundled default config");
		} catch (Exception e) {
			UnluckyClientMod.LOGGER.error("Failed to apply the bundled default config", e);
		}
	}

	// ---- named profiles (config/unlucky/configs/<name>.json) ----------------

	/** Profile names (no extension), newest first — what the Configs screen lists. */
	public java.util.List<Path> listProfiles() {
		try {
			if (!Files.isDirectory(configsDir())) {
				return java.util.List.of();
			}
			try (var stream = Files.list(configsDir())) {
				return stream.filter(p -> p.getFileName().toString().endsWith(".json"))
						.sorted(java.util.Comparator.comparing((Path p) -> {
							try {
								return Files.getLastModifiedTime(p);
							} catch (IOException e) {
								return java.nio.file.attribute.FileTime.fromMillis(0);
							}
						}).reversed())
						.toList();
			}
		} catch (IOException e) {
			UnluckyClientMod.LOGGER.error("Failed to list configs", e);
			return java.util.List.of();
		}
	}

	/**
	 * Saves the live settings as a named profile. The name becomes the file name,
	 * so it's sanitised down to safe characters here rather than validated at
	 * every caller. Returns the message for the screen's status line.
	 */
	public String saveProfile(String name) {
		String safe = name.trim().replaceAll("[^\\w \\-]", "");
		if (safe.isEmpty()) {
			return "§cName needed";
		}
		try {
			Files.createDirectories(configsDir());
			Path target = configsDir().resolve(safe + ".json");
			boolean existed = Files.exists(target);
			exportProfile(target);
			return safe + (existed ? " overwritten" : " saved");
		} catch (IOException e) {
			UnluckyClientMod.LOGGER.error("Failed to save profile {}", safe, e);
			return "§cSave failed: " + e.getMessage();
		}
	}

	public String loadProfile(Path profile) {
		return switchProfile(profile, false);
	}

	public String importProfile(Path profile) {
		return switchProfile(profile, true);
	}

	/** The exact reviewed input, independent of later edits to the source file or backup rotation. */
	public static final class Preview {
		private final Path path;
		private final JsonObject data;
		private final java.util.List<ConfigComparison.Change> changes;
		private final java.util.BitSet selected = new java.util.BitSet();

		private Preview(Path path, JsonObject data, JsonObject live) {
			this.path = path;
			this.data = data;
			this.changes = ConfigComparison.compare(live, data);
			selectAll(true);
		}

		public java.util.List<ConfigComparison.Change> changes() { return changes; }
		public int count() { return selected.cardinality(); }
		public boolean selected(int index) { return selected.get(index); }
		public void selectAll(boolean on) { selected.set(0, changes.size(), on); }
		public void toggle(int index) {
			if (index >= 0 && index < changes.size()) selected.flip(index);
		}
	}

	private static JsonObject readProfile(Path profile) throws IOException {
		JsonObject data = JsonParser.parseString(Files.readString(profile)).getAsJsonObject();
		if (object(data, "modules") == null && object(data, "hud") == null) {
			throw new IllegalArgumentException("Missing modules or HUD");
		}
		migrate(data);
		return data;
	}

	public Preview preview(Path profile) throws IOException {
		return new Preview(profile, readProfile(profile), toJson());
	}

	public String confirm(Preview preview, boolean importing) {
		if (preview.count() == preview.changes.size()) {
			return switchProfile(preview.path, importing, preview.data.deepCopy());
		}
		if (preview.count() == 0) return "No changes selected";
		// Start from current values, including edits made while the preview was open.
		JsonObject merged = toJson();
		preview.selected.stream().forEach(i -> preview.changes.get(i).applyTo().accept(merged));
		return switchProfile(preview.path, importing, merged, preview.data.deepCopy());
	}

	private String switchProfile(Path profile, boolean importing) {
		try {
			return switchProfile(profile, importing, readProfile(profile));
		} catch (IOException | RuntimeException e) {
			UnluckyClientMod.LOGGER.error("Failed to read profile {}", profile, e);
			return e instanceof IOException ? "§cConfig file operation failed" : "§cInvalid config";
		}
	}

	/** Read before rotating so the oldest backup can itself be restored. */
	private String switchProfile(Path profile, boolean importing, JsonObject next) {
		return switchProfile(profile, importing, next, next);
	}

	private synchronized String switchProfile(Path profile, boolean importing, JsonObject next, JsonObject source) {
		JsonObject previous = null;
		try {
			JsonObject live = toJson();
			files.backup(GSON.toJson(live));
			previous = live;
			applyPrepared(next);
			if (importing) {
				// Never copy private fields (e.g. seeds) from an active config into a profile.
				source.remove("seedFinderSeed");
				source.remove("seedFinderSeeds");
				source.remove("favoriteModules");
				source.remove("recentModules");
				source.remove("pinnedSettings");
				ConfigFiles.write(configsDir().resolve(profile.getFileName()), GSON.toJson(source));
			}
			JsonObject active = toJson();
			saveActive(active, GSON.toJson(active));
			return profileName(profile) + " loaded";
		} catch (Exception e) {
			UnluckyClientMod.LOGGER.error("Failed to load profile {}", profile, e);
			if (previous != null) apply(previous);
			return e instanceof IOException ? "§cConfig file operation failed" : "§cInvalid config";
		}
	}

	public static String profileName(Path profile) {
		String file = profile.getFileName().toString();
		return file.endsWith(".json") ? file.substring(0, file.length() - 5) : file;
	}

	/**
	 * Applies a config JsonObject to the live client — the other half of
	 * {@link #toJson()}. Unknown keys are ignored and missing keys leave current
	 * values alone, so configs from older versions apply cleanly.
	 */
	public void apply(JsonObject root) {
		migrate(root);
		applyPrepared(root);
	}

	private static void migrate(JsonObject root) {
		migrateSdlKeyCodes(root);
		root.addProperty("keyCodes", "sdl");
		if (root.has("modules")) {
			JsonObject modules = root.getAsJsonObject("modules");
			// 2026-07-10 rename: carry old "Cape" entries into "Capes" (self-heals
			// on the next save, drop this once configs in the wild have cycled)
			if (modules.has("Cape") && !modules.has("Capes")) {
				modules.add("Capes", modules.get("Cape"));
			}
			migrateWeather(modules);
			migrateNoSlow(modules);
			migrateSpeed(modules);
			migrateOffhandFallback(modules);
		}
	}

	private void applyPrepared(JsonObject root) {
		UnluckyClient client = UnluckyClient.INSTANCE;
		if (root.has("clickGuiKey")) {
			client.clickGuiKey = root.get("clickGuiKey").getAsInt();
		}
		if (root.has("hudEditorKey")) {
			client.hudEditorKey = root.get("hudEditorKey").getAsInt();
		}
		if (root.has("consoleKey")) {
			client.consoleKey = root.get("consoleKey").getAsInt();
		}
		if (root.has("futureClickGui") && root.get("futureClickGui").isJsonObject()) {
			FutureClickGuiScreen.loadPositions(root.getAsJsonObject("futureClickGui"));
		}

		if (root.has("modules")) {
			JsonObject modules = root.getAsJsonObject("modules");
			for (Module module : client.modules.all()) {
				if (!modules.has(module.getName())) {
					continue;
				}
				JsonObject moduleJson = modules.getAsJsonObject(module.getName());
				if (moduleJson.has("bind")) {
					module.setKeyBind(moduleJson.get("bind").getAsInt());
				}
				if (moduleJson.has("settings")) {
					JsonObject settings = moduleJson.getAsJsonObject("settings");
					for (Setting<?> setting : module.getSettings()) {
						if (settings.has(setting.getName())) {
							deserialize(setting, settings.get(setting.getName()));
						}
					}
				}
				// The persists check is repeated on load, not just on save: configs written
				// before a module opted out still carry the key, and Panic must not come back
				// spent from one of them.
				if (module.persistsEnabled() && moduleJson.has("enabled")) {
					// One module failing to start must not cost every module after it, and the
					// HUD, their settings: the shutdown save would write the defaults back.
					try {
						module.setEnabledSilently(moduleJson.get("enabled").getAsBoolean());
					} catch (RuntimeException e) {
						UnluckyClientMod.LOGGER.error("Failed to restore module {}", module.getName(), e);
					}
				}
			}
		}

		// 2026-07-30: widget settings moved out of the HUD module and onto the widgets.
		// Names did not change, so an older config's HUD settings still apply — read as
		// a fallback for any widget the new section does not carry yet.
		JsonObject legacyHud = root.has("modules")
				&& root.getAsJsonObject("modules").has("HUD")
				&& root.getAsJsonObject("modules").getAsJsonObject("HUD").has("settings")
						? root.getAsJsonObject("modules").getAsJsonObject("HUD").getAsJsonObject("settings")
						: null;
		if (root.has("hud") && root.get("hud").isJsonObject()) {
			client.hud.clearDuplicates();
			for (HudWidget widget : client.hud.widgets()) widget.setEditorGroup(null);
			JsonObject hud = root.getAsJsonObject("hud");
			// Copies must exist before the ordinary settings pass below. Only types
			// already registered as primary widgets can be reconstructed by HudManager.
			for (var entry : hud.entrySet()) {
				if (!entry.getValue().isJsonObject()) continue;
				JsonObject json = entry.getValue().getAsJsonObject();
				if (!json.has("duplicate") || !json.get("duplicate").getAsBoolean() || !json.has("type")) continue;
				String storedId = json.has("instanceId") ? json.get("instanceId").getAsString() : entry.getKey();
				// The object key is authoritative. Reject mismatched metadata rather than
				// creating an instance whose settings could never be found in this file.
				if (!entry.getKey().equals(storedId)) continue;
				String label = json.has("displayName") ? json.get("displayName").getAsString() : null;
				client.hud.restoreDuplicate(json.get("type").getAsString(), storedId, label);
			}
			for (HudWidget widget : client.hud.widgets()) {
				String configKey = widget.getConfigKey();
				if (!hud.has(configKey) || !hud.get(configKey).isJsonObject()) {
					if (widget.isPrimaryInstance()) applyLegacyWidgetSettings(widget, legacyHud);
					continue;
				}
				JsonObject widgetJson = hud.getAsJsonObject(configKey);
				JsonElement group = widgetJson.get("group");
				if (group != null && group.isJsonPrimitive() && group.getAsJsonPrimitive().isString()) {
					widget.setEditorGroup(group.getAsString());
				}
				if (widgetJson.has("fx") && widgetJson.has("fy")) {
					widget.setFractions(widgetJson.get("fx").getAsDouble(), widgetJson.get("fy").getAsDouble());
				}
				if (widgetJson.has("settings")) {
					JsonObject settings = widgetJson.getAsJsonObject("settings");
					for (Setting<?> setting : widget.settings()) {
						String key = widget.settingKey(setting);
						if (!settings.has(key)) key = setting.getName();
						if (settings.has(key)) deserialize(setting, settings.get(key));
					}
				} else if (widget.isPrimaryInstance()) {
					applyLegacyWidgetSettings(widget, legacyHud);
				}
			}
		} else {
			// Very old configs had widget controls only in the HUD module block.
			for (HudWidget widget : client.hud.widgets()) {
				applyLegacyWidgetSettings(widget, legacyHud);
			}
		}
	}

	/**
	 * 26.3 replaced GLFW with SDL and renumbered every key: A went from 65 to 4, ESCAPE
	 * from 256 to 41. Configs written before that hold GLFW numbers, and the danger is
	 * that each one is still a perfectly valid SDL code for some <em>other</em> key —
	 * nothing errors, binds just quietly move. The {@code keyCodes} marker written by
	 * {@link #toJson()} is what separates the two, and its absence means "this predates
	 * SDL"; the rewrite is in place, so the next save stamps the marker and this never
	 * runs again.
	 *
	 * <p>Only keyboard codes are touched. Binds are keyboard-only — mouse buttons are
	 * read live and never stored — so there is no ambiguity about which scheme an int
	 * belongs to.
	 */
	private static void migrateSdlKeyCodes(JsonObject root) {
		if (root.has("keyCodes")) {
			return;
		}
		for (String key : new String[]{"clickGuiKey", "hudEditorKey", "consoleKey"}) {
			if (root.has(key)) {
				root.addProperty(key, Keys.fromGlfw(root.get(key).getAsInt()));
			}
		}
		if (!root.has("modules")) {
			return;
		}
		JsonObject modules = root.getAsJsonObject("modules");
		for (Module module : UnluckyClient.INSTANCE.modules.all()) {
			JsonObject moduleJson = object(modules, module.getName());
			if (moduleJson == null) {
				continue;
			}
			if (moduleJson.has("bind")) {
				moduleJson.addProperty("bind", Keys.fromGlfw(moduleJson.get("bind").getAsInt()));
			}
			JsonObject settings = object(moduleJson, "settings");
			if (settings == null) {
				continue;
			}
			// Which settings are key codes comes from the live module, not from the JSON:
			// an int in a config file carries no clue that it is a key.
			for (Setting<?> setting : module.getSettings()) {
				if (!(setting instanceof KeybindSetting) || !settings.has(setting.getName())) {
					continue;
				}
				JsonElement stored = settings.get(setting.getName());
				if (stored.isJsonObject() && stored.getAsJsonObject().has("value")) {
					JsonObject holder = stored.getAsJsonObject();
					holder.addProperty("value", Keys.fromGlfw(holder.get("value").getAsInt()));
				}
			}
		}
		UnluckyClientMod.LOGGER.info("Migrated config key codes from GLFW to SDL (26.3)");
	}

	/**
	 * 2026-08-10: Weather supersedes the old clear-only NoWeather module. Keep the legacy
	 * instance registered for old binds, but move its enabled state into Weather and hide it so
	 * a migrated profile cannot leave two weather owners competing.
	 */
	private static void migrateWeather(JsonObject modules) {
		JsonObject noWeather = object(modules, "NoWeather");
		JsonObject weather = object(modules, "Weather");
		if (noWeather != null) {
			boolean legacyEnabled = noWeather.has("enabled") && noWeather.get("enabled").getAsBoolean();
			boolean weatherEnabled = weather != null && weather.has("enabled")
					&& weather.get("enabled").getAsBoolean();
			if (legacyEnabled && !weatherEnabled) {
				if (weather == null) {
					weather = new JsonObject();
					modules.add("Weather", weather);
					if (noWeather.has("bind")) {
						weather.add("bind", noWeather.get("bind").deepCopy());
					}
				}
				weather.addProperty("enabled", true);
				JsonObject settings = object(weather, "settings");
				if (settings == null) {
					settings = new JsonObject();
					weather.add("settings", settings);
				}
				JsonObject mode = new JsonObject();
				mode.addProperty("value", "Clear");
				settings.add("Mode", mode);
			}
			// A legacy row must never become a second owner after the Weather handoff.
			noWeather.addProperty("enabled", false);
			JsonObject settings = object(noWeather, "settings");
			if (settings == null) {
				settings = new JsonObject();
				noWeather.add("settings", settings);
			}
			JsonObject hidden = new JsonObject();
			hidden.addProperty("value", true);
			settings.add("Hidden", hidden);
		}

		if (weather == null) return;
		JsonObject settings = object(weather, "settings");
		if (settings == null || !settings.has("Particles and sound")) return;
		JsonElement legacyEffects = settings.remove("Particles and sound");
		if (!settings.has("Particles")) settings.add("Particles", legacyEffects.deepCopy());
		if (!settings.has("Ambient weather sound")) {
			settings.add("Ambient weather sound", legacyEffects.deepCopy());
		}
	}

	/**
	 * 2026-08-10: NoSlow's three broad switches became individual source toggles. Existing
	 * profiles must keep their previous all-or-nothing choice rather than unexpectedly enabling
	 * or disabling part of the feature set after upgrade.
	 */
	private static void migrateNoSlow(JsonObject modules) {
		JsonObject noSlow = object(modules, "NoSlow");
		JsonObject settings = noSlow == null ? null : object(noSlow, "settings");
		if (settings == null) return;
		copySetting(settings, "Items", "Consumables", "Bows", "Crossbows", "Shields",
				"Tridents / Spears", "Spyglass", "Other use items");
		copySetting(settings, "Webs", "Cobweb", "Sweet berry bush", "Powder snow");
		copySetting(settings, "Blocks", "Honey", "Soul sand / soul soil");
	}

	/**
	 * 2026-08-11: AutoTotem's "Preferred fallback" became the Offhand module's "Normal item".
	 *
	 * <p>Recreating the <em>outcome</em>, not just the value — a profile that asked for a shield
	 * in the offhand between fights kept getting one because AutoTotem was on, so the new owner
	 * has to be switched on for that to still be true. Anything already answered in the Offhand
	 * block is left alone; a player who has configured the new module has said what they want
	 * more recently than the old setting did.
	 *
	 * <p>Both "Previous item" and "None" map to Previous. Neither issued a request, and with
	 * nobody asking the offhand manager puts back whatever it displaced — which is what both of
	 * those settings actually did.
	 */
	private static void migrateOffhandFallback(JsonObject modules) {
		JsonObject totem = object(modules, "AutoTotem");
		JsonObject totemSettings = totem == null ? null : object(totem, "settings");
		if (totemSettings == null || !totemSettings.has("Preferred fallback")) {
			return;
		}
		JsonElement fallbackSetting = totemSettings.get("Preferred fallback");
		JsonElement fallbackValue = fallbackSetting.isJsonObject()
				? fallbackSetting.getAsJsonObject().get("value") : fallbackSetting;
		if (fallbackValue == null || !fallbackValue.isJsonPrimitive()) return;
		String fallback = fallbackValue.getAsString();
		String normal = switch (fallback) {
			case "Golden apple" -> "Golden apple";
			case "Shield" -> "Shield";
			default -> "Previous";
		};
		JsonObject offhand = modules.has("Offhand") ? modules.getAsJsonObject("Offhand") : new JsonObject();
		JsonObject settings = offhand.has("settings")
				? offhand.getAsJsonObject("settings") : new JsonObject();
		if (!settings.has("Normal item")) {
			addStringSettingIfAbsent(settings, "Normal item", normal);
			// The old fallback had no contextual overrides at all, so the migrated profile must
			// not gain any — otherwise a config that asked for a shield starts holding gapples
			// the moment a sword is drawn, which nobody consented to.
			addStringSettingIfAbsent(settings, "Sword override", "Off");
			addStringSettingIfAbsent(settings, "Low-health override", "Off");
			addStringSettingIfAbsent(settings, "CrystalAura override", "Off");
		}
		offhand.add("settings", settings);
		// Only switch it on for a fallback that was actually doing something. "Previous" was the
		// default and is also the no-op, so enabling a module to reproduce it would be turning
		// something on for every profile in existence.
		if (!offhand.has("enabled") && !normal.equals("Previous")) {
			offhand.addProperty("enabled", true);
		}
		modules.add("Offhand", offhand);
	}

	/** Writes a string setting in the same {"value": ...} shape used by serialization. */
	private static void addStringSettingIfAbsent(JsonObject settings, String name, String value) {
		if (settings.has(name)) return;
		JsonObject setting = new JsonObject();
		setting.addProperty("value", value);
		settings.add(name, setting);
	}

	/** 2026-08-10: Speed's one value split into matching grounded and airborne speeds. */
	private static void migrateSpeed(JsonObject modules) {
		JsonObject speed = object(modules, "Speed");
		JsonObject settings = speed == null ? null : object(speed, "settings");
		if (settings != null) copySetting(settings, "Speed", "Ground speed", "Air speed");
	}

	/** Copies a legacy value only when the new setting does not already have an explicit answer. */
	private static void copySetting(JsonObject settings, String oldName, String... newNames) {
		if (!settings.has(oldName)) return;
		for (String newName : newNames) {
			if (!settings.has(newName)) settings.add(newName, settings.get(oldName).deepCopy());
		}
	}

	private static JsonObject object(JsonObject parent, String name) {
		return parent.has(name) && parent.get(name).isJsonObject()
				? parent.getAsJsonObject(name) : null;
	}

	/** Only shared presentation controls are portable across widget types. Use the
	 * shared name even if a widget has a private setting with the same label. */
	public static JsonObject widgetStyle(HudWidget source) {
		JsonObject style = new JsonObject();
		for (Setting<?> setting : source.settings()) {
			if (source.isStyleSetting(setting)) style.add(setting.getName(), serialize(setting));
		}
		return style;
	}

	public static void applyWidgetStyle(HudWidget target, JsonObject style) {
		for (Setting<?> setting : target.settings()) {
			if (target.isStyleSetting(setting) && style.has(setting.getName())) {
				deserialize(setting, style.get(setting.getName()));
			}
		}
	}

	/** Copies settings that share both a name and a concrete setting type. */
	public static void copyCompatibleWidgetSettings(HudWidget source, HudWidget target) {
		java.util.Map<String, Setting<?>> sourceSettings = new java.util.HashMap<>();
		for (Setting<?> setting : source.settings()) {
			sourceSettings.put(source.settingKey(setting), setting);
		}
		for (Setting<?> targetSetting : target.settings()) {
			Setting<?> sourceSetting = sourceSettings.get(target.settingKey(targetSetting));
			if (sourceSetting == null || sourceSetting.getClass() != targetSetting.getClass()) continue;
			deserialize(targetSetting, serialize(sourceSetting));
		}
	}

	/** Pulls a widget's values out of a pre-move config's HUD module block, by name. */
	private static void applyLegacyWidgetSettings(HudWidget widget, JsonObject legacyHud) {
		if (legacyHud == null) {
			return;
		}
		for (Setting<?> setting : widget.settings()) {
			if (legacyHud.has(setting.getName())) {
				deserialize(setting, legacyHud.get(setting.getName()));
			}
		}
	}

	private static JsonElement serialize(Setting<?> setting) {
		JsonObject json = new JsonObject();
		switch (setting) {
			case BooleanSetting s -> json.addProperty("value", s.get());
			case NumberSetting s -> json.addProperty("value", s.get());
			case ModeSetting s -> json.addProperty("value", s.get());
			case ColorSetting s -> json.addProperty("value", s.get());
			case KeybindSetting s -> json.addProperty("value", s.get());
			case unlucky.utility.client.settings.StringSetting s -> json.addProperty("value", s.get());
			case unlucky.utility.client.settings.StringListSetting s -> {
				com.google.gson.JsonArray array = new com.google.gson.JsonArray();
				s.get().forEach(array::add);
				json.add("value", array);
			}
			case BlockListSetting s -> {
				com.google.gson.JsonArray array = new com.google.gson.JsonArray();
				s.get().forEach(array::add);
				json.add("value", array);
			}
			case unlucky.utility.client.settings.EntityListSetting s -> {
				com.google.gson.JsonArray array = new com.google.gson.JsonArray();
				s.get().forEach(array::add);
				json.add("value", array);
			}
			case unlucky.utility.client.settings.ItemListSetting s -> {
				com.google.gson.JsonArray array = new com.google.gson.JsonArray();
				s.get().forEach(array::add);
				json.add("value", array);
			}
			case unlucky.utility.client.settings.BrewQueueSetting s -> {
				com.google.gson.JsonArray array = new com.google.gson.JsonArray();
				s.get().forEach(array::add);
				json.add("value", array);
			}
			case unlucky.utility.client.settings.PatternSetting s -> {
				com.google.gson.JsonArray array = new com.google.gson.JsonArray();
				s.get().forEach(array::add);
				json.add("value", array);
			}
			default -> {
			}
		}
		return json;
	}

	private static void deserialize(Setting<?> setting, JsonElement element) {
		if (!element.isJsonObject() || !element.getAsJsonObject().has("value")) {
			return;
		}
		JsonElement value = element.getAsJsonObject().get("value");
		switch (setting) {
			case BooleanSetting s -> s.set(value.getAsBoolean());
			case NumberSetting s -> s.set(value.getAsDouble());
			case ModeSetting s -> s.set(value.getAsString());
			case ColorSetting s -> s.set(value.getAsInt());
			case KeybindSetting s -> s.set(value.getAsInt());
			case unlucky.utility.client.settings.StringSetting s -> s.set(value.getAsString());
			case unlucky.utility.client.settings.StringListSetting s -> {
				java.util.List<String> entries = new java.util.ArrayList<>();
				if (value.isJsonArray()) value.getAsJsonArray().forEach(entry -> entries.add(entry.getAsString()));
				if (value.isJsonArray()) s.setAll(entries);
				else if (value.isJsonPrimitive()) s.setLegacyCommaSeparated(value.getAsString());
			}
			case BlockListSetting s -> {
				java.util.Set<String> ids = new java.util.TreeSet<>();
				value.getAsJsonArray().forEach(id -> ids.add(id.getAsString()));
				s.setAll(ids);
			}
			case unlucky.utility.client.settings.EntityListSetting s -> {
				java.util.Set<String> ids = new java.util.TreeSet<>();
				value.getAsJsonArray().forEach(id -> ids.add(id.getAsString()));
				s.setAll(ids);
			}
			case unlucky.utility.client.settings.ItemListSetting s -> {
				java.util.Set<String> ids = new java.util.TreeSet<>();
				value.getAsJsonArray().forEach(id -> ids.add(id.getAsString()));
				s.setAll(ids);
			}
			// a List, not a sorted Set like the others: this queue is worked in order
			case unlucky.utility.client.settings.BrewQueueSetting s -> {
				java.util.List<String> entries = new java.util.ArrayList<>();
				value.getAsJsonArray().forEach(entry -> entries.add(entry.getAsString()));
				s.setAll(entries);
			}
			case unlucky.utility.client.settings.PatternSetting s -> {
				java.util.List<String> entries = new java.util.ArrayList<>();
				value.getAsJsonArray().forEach(entry -> entries.add(entry.getAsString()));
				s.setAll(entries);
			}
			default -> {
			}
		}
	}
}
