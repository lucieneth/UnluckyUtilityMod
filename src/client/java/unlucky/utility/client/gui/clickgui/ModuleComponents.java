package unlucky.utility.client.gui.clickgui;

import java.util.ArrayList;
import java.util.List;

import unlucky.utility.client.gui.clickgui.component.ActionComponent;
import unlucky.utility.client.gui.clickgui.component.BindComponent;
import unlucky.utility.client.gui.clickgui.component.BlockListComponent;
import unlucky.utility.client.gui.clickgui.component.BooleanComponent;
import unlucky.utility.client.gui.clickgui.component.BrewQueueComponent;
import unlucky.utility.client.gui.clickgui.component.ColorComponent;
import unlucky.utility.client.gui.clickgui.component.EntityListComponent;
import unlucky.utility.client.gui.clickgui.component.GroupComponent;
import unlucky.utility.client.gui.clickgui.component.GuiComponent;
import unlucky.utility.client.gui.clickgui.component.ItemListComponent;
import unlucky.utility.client.gui.clickgui.component.ModeComponent;
import unlucky.utility.client.gui.clickgui.component.PatternComponent;
import unlucky.utility.client.gui.clickgui.component.PreviewComponent;
import unlucky.utility.client.gui.clickgui.component.SliderComponent;
import unlucky.utility.client.gui.clickgui.component.StringComponent;
import unlucky.utility.client.gui.clickgui.component.StringListComponent;
import unlucky.utility.client.gui.clickgui.component.ToggleGroupComponent;
import unlucky.utility.client.module.Module;
import unlucky.utility.client.settings.ActionSetting;
import unlucky.utility.client.settings.BlockListSetting;
import unlucky.utility.client.settings.BooleanSetting;
import unlucky.utility.client.settings.BrewQueueSetting;
import unlucky.utility.client.settings.ColorSetting;
import unlucky.utility.client.settings.EntityListSetting;
import unlucky.utility.client.settings.GroupSetting;
import unlucky.utility.client.settings.ItemListSetting;
import unlucky.utility.client.settings.KeybindSetting;
import unlucky.utility.client.settings.ModeSetting;
import unlucky.utility.client.settings.NumberSetting;
import unlucky.utility.client.settings.PatternSetting;
import unlucky.utility.client.settings.PreviewSetting;
import unlucky.utility.client.settings.Setting;
import unlucky.utility.client.settings.StringListSetting;
import unlucky.utility.client.settings.StringSetting;
import unlucky.utility.client.settings.ToggleGroupSetting;

public final class ModuleComponents {
	private ModuleComponents() {}

	static List<GuiComponent> create(Module module, Setting<?> target) {
		List<GuiComponent> components = new ArrayList<>();
		for (Setting<?> setting : module.getSettings()) {
			GuiComponent component = componentFor(setting);
			if (setting instanceof EntityListSetting list && setting == target) {
				Boolean hostile = null;
				for (Setting<?> other : module.getSettings()) {
					if (other instanceof BooleanSetting toggle && toggle.getMobList() == list) {
						hostile = toggle.isMobListHostile();
					}
				}
				component = new EntityListComponent(list, hostile);
			}
			if (component != null) {
				component.owns(setting);
				components.add(component);
			}
		}
		return components;
	}

	public static GuiComponent componentFor(Setting<?> setting) {
		return switch (setting) {
			case ActionSetting s -> new ActionComponent(s);
			case PreviewSetting s -> new PreviewComponent(s);
			case GroupSetting s -> new GroupComponent(s);
			case ToggleGroupSetting s -> new ToggleGroupComponent(s);
			case BooleanSetting s -> new BooleanComponent(s);
			case NumberSetting s -> new SliderComponent(s);
			case ModeSetting s -> new ModeComponent(s);
			case ColorSetting s -> new ColorComponent(s);
			case KeybindSetting s -> new BindComponent(s);
			case BlockListSetting s -> new BlockListComponent(s);
			case ItemListSetting s -> new ItemListComponent(s);
			case BrewQueueSetting s -> new BrewQueueComponent(s);
			case PatternSetting s -> new PatternComponent(s);
			case StringSetting s -> new StringComponent(s);
			case StringListSetting s -> new StringListComponent(s);
			default -> null;
		};
	}
}
