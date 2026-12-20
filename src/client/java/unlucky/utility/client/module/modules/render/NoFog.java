package unlucky.utility.client.module.modules.render;

import unlucky.utility.client.module.Category;
import unlucky.utility.client.module.Module;
import unlucky.utility.client.module.ServerVisibility;
import unlucky.utility.client.settings.BooleanSetting;
import unlucky.utility.client.settings.ModeSetting;

/**
 * Clears the fog that comes from where you are — render distance and the two
 * hazy dimensions (applied in {@code FogRendererMixin}).
 *
 * <p>Fog that comes from what's <em>happening to you</em> — water, lava, powder
 * snow, blindness, darkness — lives on <b>NoRender</b> instead.
 *
 * <p>"Improved fog" drives 26.4's video option of that name while the module is on (it blends
 * the sky into the distance fog) and puts your own value back when the module is turned off.
 * It sets the real option, as the video settings screen would, because the option picks which
 * terrain shaders are built; faking the value at its read sites would leave them mismatched.
 */
public class NoFog extends Module {
	public final BooleanSetting distance = add(new BooleanSetting("Distance",
			"Far render-distance fog", true));
	public final BooleanSetting nether = add(new BooleanSetting("Nether",
			"The thick red haze of the Nether", true));
	public final BooleanSetting end = add(new BooleanSetting("End",
			"The murky haze of the End", true));
	public final ModeSetting improvedFog = add(new ModeSetting("Improved fog",
			"26.4's sky-blended fog: leave your video setting, or force it on or off", "Keep",
			"Keep", "On", "Off"));

	/** Your own value of the option, while we hold a forced one; null when we hold none. */
	private Boolean savedImprovedFog;

	public NoFog() {
		super("NoFog", "Removes distance and dimension fog", Category.RENDER, ServerVisibility.CLIENT_ONLY);
	}

	@Override
	public void onTick() {
		var option = mc().options.improvedFog();
		if (improvedFog.is("Keep")) {
			restoreImprovedFog();
			return;
		}
		boolean wanted = improvedFog.is("On");
		if (option.get() != wanted) {
			if (savedImprovedFog == null) {
				savedImprovedFog = option.get();
			}
			option.set(wanted);
		}
	}

	@Override
	protected void onDisable() {
		restoreImprovedFog();
	}

	private void restoreImprovedFog() {
		if (savedImprovedFog != null) {
			mc().options.improvedFog().set(savedImprovedFog);
			savedImprovedFog = null;
		}
	}
}
