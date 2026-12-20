package unlucky.utility.client.util;

import java.util.ArrayList;
import java.util.List;

import com.mojang.blaze3d.platform.InputConstants;

import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingContext;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import unlucky.utility.client.module.Module;

/**
 * Warns when a module bind lands on a key that a vanilla or mod key mapping also uses in game.
 *
 * <p>Our binds only fire with no screen open, so they can clash only with mappings that are
 * active in game. Fabric's {@link KeyMappingContext} (new in its 26.4 key-mapping API) says
 * which those are: a screen-only mapping on the same key is no conflict and is not reported.
 */
public final class BindConflicts {
	private BindConflicts() {
	}

	/** The names of in-game mappings bound to this keyboard key. */
	public static List<String> inGame(int key) {
		List<String> names = new ArrayList<>();
		if (key == Keys.NONE) {
			return names;
		}
		for (KeyMapping mapping : Minecraft.getInstance().options.keyMappings) {
			if (mapping.isUnbound()) {
				continue;
			}
			InputConstants.Key bound = KeyMappingHelper.getBoundKeyOf(mapping);
			if (bound.getType() != InputConstants.Type.KEYBOARD || bound.getValue() != key) {
				continue;
			}
			if (KeyMappingContext.of(mapping).conflicts(KeyMappingContext.IN_GAME)) {
				names.add(Component.translatable(mapping.getName()).getString());
			}
		}
		return names;
	}

	/** A chat line when the module's new bind shares a key with an in-game mapping. */
	public static void warn(Module module) {
		List<String> clashes = inGame(module.getKeyBind());
		if (!clashes.isEmpty()) {
			ChatUtil.info("§e" + module.getName() + "'s bind also triggers: §f" + String.join(", ", clashes));
		}
	}
}
