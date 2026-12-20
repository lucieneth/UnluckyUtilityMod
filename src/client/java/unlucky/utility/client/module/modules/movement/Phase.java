package unlucky.utility.client.module.modules.movement;

import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.world.phys.Vec3;
import unlucky.utility.client.module.Category;
import unlucky.utility.client.module.Module;
import unlucky.utility.client.module.ServerVisibility;
import unlucky.utility.client.settings.ModeSetting;
import unlucky.utility.client.settings.BooleanSetting;
import unlucky.utility.client.settings.NumberSetting;
import unlucky.utility.client.util.InputActionCoordinator;

/** Client no-clip with either live packets or one deferred teleport on disable. */
public class Phase extends Module {
	public final ModeSetting mode = add(new ModeSetting("Mode",
			"TP suppresses movement packets until disable; NoClip sends normally", "TP", "TP", "NoClip"));
	public final NumberSetting horizontalSpeed = add(new NumberSetting("Horizontal speed",
			"Horizontal no-clip speed in blocks per tick", 0.1, 0.01, 1, 0.01));
	public final NumberSetting verticalSpeed = add(new NumberSetting("Vertical speed",
			"Vertical no-clip speed in blocks per tick", 0.1, 0.01, 1, 0.01));
	public final NumberSetting sprintMultiplier = add(new NumberSetting("Sprint multiplier",
			"Speed multiplier while holding sprint", 3, 1, 10, 0.5));
	public final NumberSetting maxDistance = add(new NumberSetting("Max distance",
			"Maximum distance from the activation point; 0 disables the limit", 0, 0, 64, 0.5));
	public final BooleanSetting requireSneak = add(new BooleanSetting("Require sneak",
			"Only phase while holding sneak", false));

	private boolean finishing;
	private Vec3 startPos;

	public Phase() {
		super("Phase", "Move through blocks, optionally deferring the server teleport", Category.MOVEMENT, ServerVisibility.SERVER_OBSERVABLE);
	}

	public boolean suppressesMovementPackets() {
		return isEnabled() && mode.is("TP") && !finishing;
	}

	@Override
	protected void onEnable() {
		startPos = mc().player == null ? null : mc().player.position();
	}

	@Override
	public void onTick() {
		LocalPlayer player = mc().player;
		if (player == null) {
			return;
		}
		if (requireSneak.get() && !InputActionCoordinator.bodyDown(mc().options.keyShift)) {
			player.noPhysics = false;
			player.setDeltaMovement(Vec3.ZERO);
			return;
		}
		player.noPhysics = true;
		double multiplier = InputActionCoordinator.bodyDown(mc().options.keySprint) ? sprintMultiplier.get() : 1.0;
		double yaw = Math.toRadians(player.getYRot());
		Vec3 forward = new Vec3(-Math.sin(yaw), 0, Math.cos(yaw));
		Vec3 right = new Vec3(forward.z, 0, -forward.x);
		Vec3 movement = Vec3.ZERO;
		if (InputActionCoordinator.bodyDown(mc().options.keyUp)) movement = movement.add(forward.scale(horizontalSpeed.get()));
		if (InputActionCoordinator.bodyDown(mc().options.keyDown)) movement = movement.subtract(forward.scale(horizontalSpeed.get()));
		if (InputActionCoordinator.bodyDown(mc().options.keyRight)) movement = movement.add(right.scale(horizontalSpeed.get()));
		if (InputActionCoordinator.bodyDown(mc().options.keyLeft)) movement = movement.subtract(right.scale(horizontalSpeed.get()));
		if (InputActionCoordinator.bodyDown(mc().options.keyJump)) movement = movement.add(0, verticalSpeed.get(), 0);
		if (InputActionCoordinator.bodyDown(mc().options.keyShift)) movement = movement.add(0, -verticalSpeed.get(), 0);
		if (maxDistance.get() > 0.0 && startPos != null
				&& startPos.distanceTo(player.position().add(movement)) > maxDistance.get()) movement = Vec3.ZERO;
		player.setDeltaMovement(movement.scale(multiplier));
		player.fallDistance = 0.0;
	}

	@Override
	protected void onDisable() {
		LocalPlayer player = mc().player;
		if (player == null) {
			return;
		}
		player.noPhysics = false;
		player.setDeltaMovement(Vec3.ZERO);
		if (mode.is("TP")) {
			finishing = true;
			try {
				double distance = startPos == null ? 0.0 : startPos.distanceTo(player.position());
				int fillers = Math.min(19, Math.max(0, (int) Math.ceil(distance / 10.0) - 1));
				for (int i = 0; i < fillers; i++) {
					player.connection.send(new ServerboundMovePlayerPacket.StatusOnly(true, player.horizontalCollision));
				}
				player.connection.send(new ServerboundMovePlayerPacket.Pos(player.getX(), player.getY(), player.getZ(),
						true, player.horizontalCollision));
			} finally {
				finishing = false;
			}
		}
		startPos = null;
	}
}
