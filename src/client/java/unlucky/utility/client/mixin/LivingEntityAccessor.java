package unlucky.utility.client.mixin;

import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Line's jump simulator needs the ticks left before the game allows another held jump. */
@Mixin(LivingEntity.class)
public interface LivingEntityAccessor {
	@Accessor("noJumpDelay")
	int unlucky$noJumpDelay();
}
