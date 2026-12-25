package unlucky.utility.client.gui.clickgui;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import unlucky.utility.client.UnluckyClient;
import unlucky.utility.client.module.Module;
import unlucky.utility.client.settings.Setting;

/** Personal shortcuts belong to the installation, independently of shared profiles. */
public final class QuickAccess {
	private static final int LIMIT = 10;
	private final List<String> recent = new ArrayList<>();
	private final Map<String, Set<String>> pins = new HashMap<>();

	static QuickAccess current() { return UnluckyClient.INSTANCE.quickAccess; }

	void touch(Module module) {
		recent.remove(module.getName());
		recent.addFirst(module.getName());
		if (recent.size() > LIMIT) recent.removeLast();
	}

	void edited(List<Setting.Snapshot<?>> edits) {
		for (Module module : UnluckyClient.INSTANCE.modules.all()) {
			for (var edit : edits) {
				if (module.bindSetting() == edit.owner() || module.getSettings().contains(edit.owner())) {
					touch(module);
					break;
				}
			}
		}
	}

	static void toggle(Module module) {
		if (!module.isToggleable()) return;
		module.toggle();
		current().touch(module);
	}

	int recentIndex(Module module) { return recent.indexOf(module.getName()); }

	boolean pinned(Module module, Setting<?> setting) {
		return pins.getOrDefault(module.getName(), Set.of()).contains(setting.getName());
	}

	void togglePin(Module module, Setting<?> setting) {
		var names = pins.computeIfAbsent(module.getName(), key -> new LinkedHashSet<>());
		if (!names.add(setting.getName())) names.remove(setting.getName());
		if (names.isEmpty()) pins.remove(module.getName());
	}

	public void save(JsonObject root) {
		var favorites = new JsonArray();
		var settings = new JsonObject();
		for (Module module : UnluckyClient.INSTANCE.modules.all()) {
			if (module.isFavorite()) favorites.add(module.getName());
			var names = pins.get(module.getName());
			if (names == null) continue;
			var array = new JsonArray();
			names.forEach(array::add);
			settings.add(module.getName(), array);
		}
		var history = new JsonArray();
		recent.forEach(history::add);
		root.add("recentModules", history);
		root.add("favoriteModules", favorites);
		root.add("pinnedSettings", settings);
	}

	private static Set<String> names(JsonObject root, String key) {
		Set<String> result = new LinkedHashSet<>();
		if (root.has(key) && root.get(key).isJsonArray()) {
			for (var item : root.getAsJsonArray(key)) {
				if (item.isJsonPrimitive()) result.add(item.getAsString());
			}
		}
		return result;
	}

	public void load(JsonObject root) {
		recent.clear();
		pins.clear();
		var favorites = names(root, "favoriteModules");
		var settings = root.has("pinnedSettings") && root.get("pinnedSettings").isJsonObject()
				? root.getAsJsonObject("pinnedSettings") : new JsonObject();
		Set<String> available = new LinkedHashSet<>();
		for (Module module : UnluckyClient.INSTANCE.modules.all()) {
			available.add(module.getName());
			module.setFavorite(favorites.contains(module.getName()));
			var labels = names(settings, module.getName());
			if (!labels.isEmpty()) pins.put(module.getName(), labels);
		}
		names(root, "recentModules").stream().filter(available::contains).limit(LIMIT).forEach(recent::add);
	}
}
