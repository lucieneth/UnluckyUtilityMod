package unlucky.utility.client.module.modules.render;

import unlucky.utility.client.util.MathUtil;
import net.minecraft.world.phys.Vec3;
import unlucky.utility.client.module.Category;
import unlucky.utility.client.module.Module;
import unlucky.utility.client.module.ServerVisibility;
import unlucky.utility.client.settings.NumberSetting;
import unlucky.utility.client.settings.BooleanSetting;
import unlucky.utility.client.util.InputActionCoordinator;
import unlucky.utility.client.util.InputActionCoordinator.Key;

/**
 * Detaches the camera and lets it fly free while your body stays put.
 * Movement keys steer the camera; the player is frozen while enabled.
 */
public class Freecam extends Module {
	public final NumberSetting verticalMultiplier = add(new NumberSetting("Vertical multiplier", "Camera ascent/descent speed relative to horizontal flight", 1.0, 0.1, 5.0, 0.1));
	public final BooleanSetting pauseInGui = add(new BooleanSetting("Pause in GUI", "Do not move the camera while a screen is open", true));
	public final NumberSetting speed = add(new NumberSetting("Speed", "Flight speed", 1.0, 0.2, 5.0, 0.1));

	private Vec3 position = Vec3.ZERO;
	private float yaw;
	private float pitch;
	private long lastMoveNanos;

	public Freecam() {
		// Unbound like every other module: a fresh install claims only the ClickGUI and HUD
		// editor keys, so nothing of ours answers a key the player has not chosen to give it.
		super("Freecam", "Fly the camera around freely", Category.RENDER, ServerVisibility.SERVER_OBSERVABLE);
	}

	@Override
	protected void onEnable() {
		// Null while the config is applied during startup; onTick switches us off there anyway.
		if (mc().gameRenderer != null) {
			position = mc().gameRenderer.mainCamera().position();
		}
		if (mc().player != null) {
			yaw = mc().player.getYRot();
			pitch = mc().player.getXRot();
		}
		lastMoveNanos = System.nanoTime();
	}

	@Override
	public void onTick() {
		if (mc().level == null) {
			setEnabledSilently(false);
		}
	}

	/** Mouse rotation, same 0.15 scale as vanilla {@code Entity.turn}. */
	public void turn(double dx, double dy) {
		yaw += (float) (dx * 0.15);
		pitch = MathUtil.clamp(pitch + (float) (dy * 0.15), -90.0f, 90.0f);
	}

	public float getYaw() {
		return yaw;
	}

	public float getPitch() {
		return pitch;
	}

	/**
	 * The virtual eye position that the camera flies around.  It is deliberately
	 * kept separate from the real player position so Freecam never sends a
	 * movement packet just to satisfy a visual effect.
	 */
	public Vec3 getPosition() {
		return position;
	}

	/**
	 * Vanilla spectator F5 renders only the player's head.  Freecam uses the
	 * same presentation only for a detached camera; in first person the proxy
	 * must stay absent exactly like vanilla's camera entity.
	 */
	public boolean shouldRenderSpectatorHead() {
		return isEnabled() && mc().player != null && !mc().options.getCameraType().isFirstPerson();
	}

	/** Advances movement (frame-rate independent) and returns the camera position. */
	public Vec3 advance() {
		long now = System.nanoTime();
		double dt = Math.min((now - lastMoveNanos) / 1.0e9, 0.1);
		lastMoveNanos = now;

		if (!pauseInGui.get() || mc().gui.screen() == null) {
			// The hand on the keyboard only: a module holding a key is walking the body, not the camera.
			double forward = axis(Key.FORWARD, Key.BACK);
			double strafe = axis(Key.RIGHT, Key.LEFT);
			double vertical = axis(Key.JUMP, Key.SNEAK);
			if (forward != 0 || strafe != 0 || vertical != 0) {
				double yawRad = Math.toRadians(yaw);
				Vec3 forwardVec = new Vec3(-Math.sin(yawRad), 0, Math.cos(yawRad));
				// right hand of a south-facing (yaw 0) player points west (-X)
				Vec3 rightVec = new Vec3(-Math.cos(yawRad), 0, -Math.sin(yawRad));
				double blocksPerSecond = speed.get() * 10.0;
				position = position
						.add(forwardVec.scale(forward * blocksPerSecond * dt))
						.add(rightVec.scale(strafe * blocksPerSecond * dt))
						.add(0, vertical * blocksPerSecond * verticalMultiplier.get() * dt, 0);
			}
		}
		return position;
	}

	private static double axis(Key positive, Key negative) {
		return (InputActionCoordinator.cameraDown(positive) ? 1 : 0) - (InputActionCoordinator.cameraDown(negative) ? 1 : 0);
	}
}
