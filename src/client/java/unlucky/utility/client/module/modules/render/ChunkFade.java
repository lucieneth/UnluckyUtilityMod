package unlucky.utility.client.module.modules.render;

import unlucky.utility.client.module.Category;
import unlucky.utility.client.module.Module;
import unlucky.utility.client.module.ServerVisibility;
import unlucky.utility.client.settings.NumberSetting;

public final class ChunkFade extends Module {
	public final NumberSetting duration = add(new NumberSetting("Duration", "Vanilla section fade in milliseconds",
			650, 50, 3000, 50));

	public ChunkFade() {
		super("ChunkFade", "Fade newly drawn terrain in with the vanilla renderer", Category.RENDER, ServerVisibility.CLIENT_ONLY);
	}
}
