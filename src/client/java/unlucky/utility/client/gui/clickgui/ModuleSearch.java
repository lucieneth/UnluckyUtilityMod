package unlucky.utility.client.gui.clickgui;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import unlucky.utility.client.module.Module;
import unlucky.utility.client.settings.PreviewSetting;
import unlucky.utility.client.settings.Setting;
import unlucky.utility.client.util.BindConflicts;
import unlucky.utility.client.util.Keys;

/** A module heading followed by the individual rows matching the same query. */
final class ModuleSearch {
	record Hit(Module module, Setting<?> setting) {}

	static List<Hit> find(List<Module> modules, String input) {
		List<String> filters = new ArrayList<>();
		List<String> words = new ArrayList<>();
		for (String token : input.strip().toLowerCase(Locale.ROOT).split("\\s+")) {
			if (token.startsWith("@")) filters.add(token.substring(1));
			else if (!token.isEmpty()) words.add(token);
		}
		Map<Integer, Integer> binds = new HashMap<>();
		if (filters.contains("conflicts")) {
			for (Module module : modules) {
				if (module.getKeyBind() != Keys.NONE) binds.merge(module.getKeyBind(), 1, Integer::sum);
			}
		}

		QuickAccess quick = QuickAccess.current();
		boolean pins = filters.contains("pinned");
		if (filters.contains("recent")) {
			modules = modules.stream().filter(m -> quick.recentIndex(m) >= 0)
					.sorted(java.util.Comparator.comparingInt(quick::recentIndex)).toList();
		}
		List<Hit> results = new ArrayList<>();
		for (Module module : modules) {
			String category = module.getCategory().displayName().toLowerCase(Locale.ROOT);
			if (!filters.stream().allMatch(f -> switch (f) {
				case "recent", "pinned" -> true;
				case "enabled" -> module.isEnabled();
				case "disabled" -> !module.isEnabled();
				case "bound" -> module.getKeyBind() != Keys.NONE;
				case "modified" -> module.modified();
				case "favorite" -> module.isFavorite();
				case "conflicts" -> module.getKeyBind() != Keys.NONE && (binds.get(module.getKeyBind()) > 1
						|| !BindConflicts.inGame(module.getKeyBind()).isEmpty());
				default -> f.equals(category);
			})) continue;

			String name = module.getName().toLowerCase(Locale.ROOT);
			String metadata = name + " " + category + " " + module.getDescription().toLowerCase(Locale.ROOT);
			boolean heading = !pins && words.stream().allMatch(metadata::contains);
			if (heading) results.add(new Hit(module, null));
			if (!pins && words.isEmpty()) continue;
			var rows = module.getSettings();
			if (pins) {
				rows = new ArrayList<>(rows);
				rows.add(module.bindSetting());
			}
			for (Setting<?> setting : rows) {
				if (pins && !quick.pinned(module, setting)) continue;
				if (setting instanceof PreviewSetting) continue;
				String label = setting.getName().toLowerCase(Locale.ROOT);
				boolean matchedSetting = pins;
				boolean matches = true;
				for (String word : words) {
					if (label.contains(word)) matchedSetting = true;
					else if (!name.contains(word) && !category.contains(word)) {
						matches = false;
						break;
					}
				}
				if (!matches || !matchedSetting) continue;
				if (!heading) results.add(new Hit(module, null));
				heading = true;
				results.add(new Hit(module, setting));
			}
		}
		return results;
	}
}
