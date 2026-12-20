package unlucky.utility.client.mixin;

import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Line's jump simulator needs the double-tap-forward sprint window as it stands. */
@Mixin(LocalPlayer.class)
public interface LocalPlayerAccessor {
	@Accessor("sprintTriggerTime")
	int unlucky$sprintTriggerTime();
}
