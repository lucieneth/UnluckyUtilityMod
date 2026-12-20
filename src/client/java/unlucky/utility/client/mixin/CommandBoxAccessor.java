package unlucky.utility.client.mixin;

import com.mojang.brigadier.CommandDispatcher;
import net.minecraft.commands.CommandBox;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * 26.4 wraps the server's command tree in a CommandBox and keeps the dispatcher
 * protected. The .server command lists plugin namespaces from the tree's root.
 */
@Mixin(CommandBox.class)
public interface CommandBoxAccessor {
	@Accessor("dispatcher")
	CommandDispatcher<?> unlucky$dispatcher();
}
