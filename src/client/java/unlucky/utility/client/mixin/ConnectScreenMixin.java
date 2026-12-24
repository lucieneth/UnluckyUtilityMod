package unlucky.utility.client.mixin;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.TransferState;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import unlucky.utility.client.module.modules.misc.AutoReconnect;

/**
 * Tells AutoReconnect which server is being joined. Taken here rather than once in the world,
 * so a connection that fails before joining still has somewhere to retry.
 */
@Mixin(ConnectScreen.class)
public class ConnectScreenMixin {
	/** After vanilla's "already connecting" bail-out, so an ignored attempt records nothing. */
	@Inject(method = "startConnecting", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/client/Minecraft;prepareForMultiplayer()V"))
	private static void unlucky$rememberServer(Screen parent, Minecraft minecraft, ServerAddress address,
			ServerData server, boolean quickPlay, TransferState transfer, CallbackInfo ci) {
		AutoReconnect.onConnecting(server);
	}
}
