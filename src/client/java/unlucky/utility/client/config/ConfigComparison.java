package unlucky.utility.client.config;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import unlucky.utility.client.UnluckyClient;
import unlucky.utility.client.gui.clickgui.component.BindComponent;
import unlucky.utility.client.settings.ColorSetting;
import unlucky.utility.client.settings.KeybindSetting;
import unlucky.utility.client.settings.NumberSetting;
import unlucky.utility.client.settings.Setting;

/** Compare migrated input with the live schema without toggling a module or running a setting callback. */
public final class ConfigComparison {
	public enum Kind { MODULE, SETTING, HUD, LAYOUT }
	public record Change(Kind kind, String label, String before, String after,
			java.util.function.Consumer<JsonObject> applyTo) {}

	/** Paths are separate keys, never split on dots in module names or widget IDs. */
	private void add(Kind kind, String label, String before, String after, JsonElement value, String... path) {
		changes.add(new Change(kind, label, before, after, root -> {
			JsonObject parent = root;
			for (int i = 0; i < path.length - 1; i++) parent = parent.getAsJsonObject(path[i]);
			String key = path[path.length - 1];
			if (value == null) parent.remove(key);
			else parent.add(key, value.deepCopy());
		}));
	}
	private final List<Change> changes = new ArrayList<>();

	private ConfigComparison() {}

	static List<Change> compare(JsonObject live, JsonObject next) {
		var diff = new ConfigComparison();
		var client = UnluckyClient.INSTANCE;
		JsonObject modules = object(next, "modules");
		for (var module : client.modules.all()) {
			String name = module.getName();
			if (!modules.has(name)) continue;
			var old = live.getAsJsonObject("modules").getAsJsonObject(name);
			var target = modules.getAsJsonObject(name);
			if (module.persistsEnabled()) diff.field(Kind.MODULE, name, old, target, "enabled", false, "modules", name, "enabled");
			diff.field(Kind.SETTING, name + " / Bind", old, target, "bind", true, "modules", name, "bind");
			var settings = object(target, "settings");
			for (var s : module.getSettings()) {
				diff.setting(Kind.SETTING, name, s, old.getAsJsonObject("settings").get(s.getName()), settings.get(s.getName()), "modules", name, "settings", s.getName(), "value");
			}
		}
		for (String key : List.of("clickGuiKey", "hudEditorKey", "consoleKey")) {
			String label = switch (key) {
				case "clickGuiKey" -> "ClickGUI";
				case "hudEditorKey" -> "HUD editor";
				default -> "Console";
			};
			diff.field(Kind.SETTING, label + " / Bind", live, next, key, true, key);
		}
		var legacy = object(object(modules, "HUD"), "settings");
		var hud = object(next, "hud");
		for (var widget : client.hud.widgets()) {
			String key = widget.getConfigKey(), name = widget.getDisplayName();
			var current = live.getAsJsonObject("hud").getAsJsonObject(key);
			if (!widget.isPrimaryInstance() && next.has("hud") && !object(hud, key).has("duplicate")) {
				diff.add(Kind.HUD, name, "Present", "Removed", null, "hud", key);
				continue;
			}
			var target = object(hud, key);
			if (target.has("fx") && target.has("fy")) {
				diff.field(Kind.HUD, name + " / X", current, target, "fx", false, "hud", key, "fx");
				diff.field(Kind.HUD, name + " / Y", current, target, "fy", false, "hud", key, "fy");
			}
			if (next.has("hud") && !Objects.equals(current.get("group"), target.get("group"))) {
				diff.add(Kind.HUD, name + " / Group", current.has("group") ? "Grouped" : "Single",
						target.has("group") ? (current.has("group") ? "New group" : "Grouped") : "Single", target.get("group"), "hud", key, "group");
			}
			var settings = target.has("settings") ? object(target, "settings") : widget.isPrimaryInstance() ? legacy : new JsonObject();
			for (var s : widget.settings()) {
				String id = widget.settingKey(s);
				diff.setting(Kind.HUD, name, s, current.getAsJsonObject("settings").get(id),
						settings.has(id) ? settings.get(id) : settings.get(s.getName()), "hud", key, "settings", id, "value");
			}
		}
		for (var entry : hud.entrySet()) {
			var item = object(hud, entry.getKey());
			if (live.getAsJsonObject("hud").has(entry.getKey()) || !item.has("duplicate") || !item.get("duplicate").getAsBoolean()
					|| !item.has("type") || client.hud.widgets().stream().noneMatch(w -> w.getWidgetTypeId().equals(item.get("type").getAsString())
					&& client.hud.canDuplicate(w))) continue;
			String name = item.has("displayName") ? item.get("displayName").getAsString() : item.get("type").getAsString();
			diff.add(Kind.HUD, name, "Absent", "Added", item, "hud", entry.getKey());
		}
		if (next.has("futureClickGui")) {
			var old = live.getAsJsonObject("futureClickGui");
			var layout = object(next, "futureClickGui").deepCopy();
			if (!old.get("version").equals(layout.get("version"))) {
				diff.add(Kind.LAYOUT, "Future panels", "Current", "Reset", layout, "futureClickGui");
			} else {
				for (String key : List.of("previewWide", "chestsWide", "seedsWide")) {
					if (!layout.has(key) && old.has(key) && (!key.equals("seedsWide") || layout.has("seeds"))) {
						layout.addProperty(key, true);
					}
				}
				for (var entry : layout.entrySet()) {
					String key = entry.getKey();
					if (key.equals("version") || Objects.equals(old.get(key), entry.getValue())) continue;
					boolean size = key.equals("previewWide") || key.equals("chestsWide") || key.equals("seedsWide") && layout.has("seeds");
					boolean panel = List.of("search", "preview", "chests", "seeds").contains(key)
							|| java.util.Arrays.stream(unlucky.utility.client.module.Category.values()).anyMatch(category -> category.name().equals(key));
					var point = object(layout, key);
					if (size || panel && point.has("x") && point.has("y")) {
						diff.add(Kind.LAYOUT, "Future / " + key, position(old.get(key)), position(entry.getValue()),
								entry.getValue(), "futureClickGui", key);
					}
				}
			}
		}
		diff.changes.sort(java.util.Comparator.comparing(Change::kind));
		return List.copyOf(diff.changes);
	}

	private static JsonObject object(JsonObject parent, String key) {
		return parent.has(key) && parent.get(key).isJsonObject() ? parent.getAsJsonObject(key) : new JsonObject();
	}

	private static String position(JsonElement value) {
		if (value == null) return "Default";
		if (!value.isJsonObject()) return display(value);
		var point = value.getAsJsonObject();
		return point.get("x") + ", " + point.get("y");
	}

	private void field(Kind kind, String label, JsonObject old, JsonObject next, String key, boolean bind, String... path) {
		if (!next.has(key) || !old.has(key) || old.get(key).equals(next.get(key))) return;
		var a = old.get(key);
		var b = next.get(key);
		add(kind, label, bind ? BindComponent.keyName(a.getAsInt()) : display(a),
				bind ? BindComponent.keyName(b.getAsInt()) : display(b), b, path);
	}

	private void setting(Kind kind, String name, Setting<?> setting, JsonElement old, JsonElement next, String... path) {
		if (old == null || !old.isJsonObject() || next == null || !next.isJsonObject()) return;
		var a = old.getAsJsonObject().get("value");
		var b = next.getAsJsonObject().get("value");
		if (a == null || b == null || a.equals(b)) return;
		if (setting instanceof NumberSetting number) b = new JsonPrimitive(number.normalized(b.getAsDouble()));
		if (!a.equals(b)) add(kind, name + " / " + setting.getName(), format(setting, a), format(setting, b), b, path);
	}

	private static String format(Setting<?> setting, JsonElement v) {
		if (setting instanceof ColorSetting) return String.format(Locale.ROOT, "#%08X", v.getAsInt());
		if (setting instanceof KeybindSetting) return BindComponent.keyName(v.getAsInt());
		return display(v);
	}

	private static String display(JsonElement v) {
		if (v.isJsonArray()) return v.getAsJsonArray().size() + " items " + v;
		var p = v.getAsJsonPrimitive();
		if (p.isBoolean()) return p.getAsBoolean() ? "ON" : "OFF";
		if (p.isNumber()) {
			var value = p.getAsBigDecimal().stripTrailingZeros();
			return Math.abs((long) value.scale()) > 10 ? value.toString() : value.toPlainString();
		}
		return p.getAsString().isBlank() ? "(empty)" : p.getAsString().replace('\n', ' ');
	}
}
