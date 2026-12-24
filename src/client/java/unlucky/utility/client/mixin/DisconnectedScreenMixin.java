package unlucky.utility.client.mixin;

import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.layouts.LinearLayout;
import net.minecraft.client.gui.screens.DisconnectedScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.DisconnectionDetails;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import unlucky.utility.client.UnluckyClient;
import unlucky.utility.client.module.modules.misc.AutoReconnect;

/**
 * AutoReconnect's buttons, on the screen you land on when a server drops you: reconnect (with
 * the countdown on it), the module's own on/off switch, and cancel.
 *
 * <p>This is where the disconnect <em>reason</em> first exists in a form we can read, so the
 * classification happens here too. The buttons show while the module is off as well: this
 * screen is where you find out you wanted it.
 *
 * <p>They join vanilla's own layout just before it is arranged, so they sit under "Back to
 * Server List" and follow it when the window is resized.
 */
@Mixin(DisconnectedScreen.class)
public abstract class DisconnectedScreenMixin extends Screen {
	/** The width of vanilla's own button, which the second row adds up to. */
	@Unique
	private static final int unlucky$WIDTH = 200;
	@Unique
	private static final int unlucky$TOGGLE_WIDTH = 126;
	@Unique
	private static final int unlucky$GAP = 4;

	@Shadow
	@Final
	private DisconnectionDetails details;
	@Shadow
	@Final
	private LinearLayout layout;

	/** Classification consumes the "a module asked for this" mark, so it must run only once. */
	@Unique
	private boolean unlucky$classified;
	@Unique
	private Button unlucky$reconnect;
	@Unique
	private Button unlucky$toggle;
	@Unique
	private Button unlucky$cancel;

	protected DisconnectedScreenMixin(Component title) {
		super(title);
	}

	@Inject(method = "init", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/client/gui/layouts/LinearLayout;arrangeElements()V"))
	private void unlucky$autoReconnect(CallbackInfo ci) {
		AutoReconnect module = UnluckyClient.INSTANCE.modules.get(AutoReconnect.class);
		if (!unlucky$classified) {
			unlucky$classified = true;
			module.onDisconnected(details.reason());
		}
		if (!module.showCountdown.get() || !module.hasTarget()) {
			return;
		}

		unlucky$reconnect = layout.addChild(Button
				.builder(Component.empty(), button -> module.reconnect())
				.width(unlucky$WIDTH)
				.build());
		LinearLayout row = layout.addChild(LinearLayout.horizontal().spacing(unlucky$GAP));
		unlucky$toggle = row.addChild(Button
				.builder(Component.empty(), button -> {
					module.toggle();
					UnluckyClient.INSTANCE.config.save();
					if (module.isEnabled()) {
						module.schedule();
					}
					unlucky$refresh(module);
				})
				.width(unlucky$TOGGLE_WIDTH)
				.build());
		unlucky$cancel = row.addChild(Button
				.builder(Component.literal("Cancel"), button -> {
					module.cancel();
					unlucky$refresh(module);
				})
				.width(unlucky$WIDTH - unlucky$TOGGLE_WIDTH - unlucky$GAP)
				.build());
		unlucky$refresh(module);
	}

	@Override
	public void tick() {
		super.tick();
		if (unlucky$reconnect != null) {
			unlucky$refresh(UnluckyClient.INSTANCE.modules.get(AutoReconnect.class));
		}
	}

	@Unique
	private void unlucky$refresh(AutoReconnect module) {
		unlucky$reconnect.setMessage(Component.literal(module.isScheduled()
				? "Reconnecting in " + module.secondsLeft() + "s"
				: "Reconnect now"));
		unlucky$toggle.setMessage(Component.literal(
				"AutoReconnect: " + (module.isEnabled() ? "ON" : "OFF")));
		unlucky$cancel.active = module.isScheduled();
	}
}
