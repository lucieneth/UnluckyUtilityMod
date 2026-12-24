package unlucky.utility.client.mixin;

import java.util.Map;

import net.minecraft.client.renderer.rendertype.RenderSetup;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Sampler name to binding; the values are {@link TextureBindingAccessor}s (their class is package-private). */
@Mixin(RenderSetup.class)
public interface RenderSetupAccessor {
	@Accessor("textures")
	Map<String, ?> unlucky$textures();
}
