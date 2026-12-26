package unlucky.utility.client.module.modules.render;

import com.mojang.blaze3d.platform.InputConstants;
import unlucky.utility.client.UnluckyClient;
import unlucky.utility.client.gui.atlas.AtlasScreen;
import unlucky.utility.client.gui.atlas.AtlasTerrain;
import unlucky.utility.client.module.Category;
import unlucky.utility.client.module.Module;
import unlucky.utility.client.module.ServerVisibility;
import unlucky.utility.client.settings.BooleanSetting;
import unlucky.utility.client.settings.NumberSetting;

public final class Atlas extends Module {
	public final BooleanSetting markers = add(new BooleanSetting("Waypoints", "Show saved waypoints and deaths", true));
	public final NumberSetting budget = add(new NumberSetting("Chunks per tick",
			"Background scan limit. Opening the map prioritizes visible terrain for up to 1.6 ms per tick", 12, 1, 16, 1));
	public final AtlasTerrain terrain = new AtlasTerrain();

	public Atlas() {
		super("Atlas", "Extend Radar recording to the full render distance. Press the bind to open the map", Category.RENDER,
				ServerVisibility.CLIENT_ONLY, InputConstants.KEY_M);
	}

	@Override public void onKeyBind() {
		if (mc().level == null || mc().player == null) return;
		setEnabled(true);
		mc().gui.setScreen(new AtlasScreen(this));
	}

	/** The client runs this same pass for Radar while the extra Atlas range is off. */
	public void tickRadar() {
		terrain.tick(mc(), budget.getInt(), UnluckyClient.INSTANCE.hud.radarRange(), isEnabled());
	}

	@Override public void onTick() { tickRadar(); }
	@Override protected void onDisable() { terrain.flush(); }
}
