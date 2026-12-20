package unlucky.utility.client.module.modules.render;

import unlucky.utility.client.util.MathUtil;
import java.util.ArrayList;
import java.util.List;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import unlucky.utility.client.module.Category;
import unlucky.utility.client.module.Module;
import unlucky.utility.client.module.ServerVisibility;
import unlucky.utility.client.settings.BooleanSetting;
import unlucky.utility.client.settings.ColorSetting;
import unlucky.utility.client.settings.ModeSetting;
import unlucky.utility.client.settings.NumberSetting;
import unlucky.utility.client.util.ColorUtil;
import unlucky.utility.client.util.FriendManager;
import unlucky.utility.client.util.Render2D;
import unlucky.utility.client.util.Render3D;

/**
 * Player ESP with stacking layers, CS-style customization: 2D screen boxes with
 * HP/armor bars, skeleton, tracers, names, distance.
 *
 * <p>Silhouette highlighting is not here — {@link Shader} owns the ESP mask for every
 * category, so this module is purely the screen-space overlays that were never part of
 * it. Its own range, friend colors and invisible-player handling still gate those.
 */
public class PlayerESP extends Module {
	public final BooleanSetting invisible = add(new BooleanSetting("Invisible players", "Include invisible players in ESP", true));
	public final NumberSetting range = add(new NumberSetting("Range", "Max target distance", 128, 16, 256, 8));
	public final BooleanSetting self = add(new BooleanSetting("Self", "Include yourself (visible in Freecam)", false));
	public final BooleanSetting friendColors = add(new BooleanSetting("Friend color", "Use a distinct ESP color for friends", true));
	public final ColorSetting friendColor = add(new ColorSetting("Friend ESP color", "Outline, box, tracer and name color for friends", 0xFF61C9FF),
			friendColors::get);
	// 2D box layer
	public final BooleanSetting box2d = add(new BooleanSetting("Box 2D", "CS-style screen-space box", true));
	public final ModeSetting boxStyle = add(new ModeSetting("Box style", "Full frame or corners", "Corners", "Full", "Corners"));
	public final BooleanSetting stableWidth = add(new BooleanSetting("Stable width",
			"Keep the box the same width whatever angle you view someone from", true));
	public final ColorSetting boxColor = add(new ColorSetting("Box color", "2D box color", 0xFFF2F2F2));
	public final BooleanSetting boxShadow = add(new BooleanSetting("Box shadow", "Black backing line for crispness", true));
	public final BooleanSetting healthBar = add(new BooleanSetting("Health bar", "HP bar left of the box", true));
	public final BooleanSetting armorBar = add(new BooleanSetting("Armor bar", "Armor bar right of the box", true));
	public final BooleanSetting names = add(new BooleanSetting("Names", "Player name above the box", true));
	public final BooleanSetting distance = add(new BooleanSetting("Distance", "Distance below the box", false));
	// skeleton layer
	public final BooleanSetting skeleton = add(new BooleanSetting("Skeleton", "Bone lines on the model", false));
	public final ColorSetting skeletonColor = add(new ColorSetting("Skeleton color", "Bone line color", 0xFF6FD9FF));
	// tracers
	public final BooleanSetting tracers = add(new BooleanSetting("Tracers", "Line from screen bottom to target", false));
	public final ColorSetting tracerColor = add(new ColorSetting("Tracer color", "Tracer line color", 0xFF87B93D));

	/** Per-tick cached target with its pre-measured name (Phase 10 Tier 2). */
	private record Target(AbstractClientPlayer player, String name, int nameWidth) {
	}

	private final List<Target> cached = new ArrayList<>();
	// scratch for the allocation-free corner projection (main thread only)
	private final double[] proj = new double[3];

	public PlayerESP() {
		super("2DESP", "Screen-space player overlays", Category.RENDER, ServerVisibility.CLIENT_ONLY);
	}

	private List<AbstractClientPlayer> targets() {
		List<AbstractClientPlayer> result = new ArrayList<>();
		if (mc().level == null || mc().player == null) {
			return result;
		}
		for (AbstractClientPlayer player : mc().level.players()) {
			if (player == mc().player) {
				// own body is only visible when the camera is detached (freecam / third person)
				if (self.get() && mc().gameRenderer.mainCamera().isDetached()) {
					result.add(player);
				}
			} else if ((invisible.get() || !player.isInvisible()) && player.distanceTo(mc().player) <= range.get()) {
				result.add(player);
			}
		}
		return result;
	}

	@Override
	protected void onDisable() {
		cached.clear();
	}

	@Override
	public void onTick() {
		// selection + name measuring happen once per tick; frames just project and draw
		cached.clear();
		for (AbstractClientPlayer player : targets()) {
			String name = player.getName().getString();
			cached.add(new Target(player, name, Render2D.width(name)));
		}
		// silhouette highlighting belongs to the Shader module now; this module only
		// draws the screen-space overlays below
	}

	/** Called from the HUD layer every frame — including while the module is off, so gate here. */
	public void renderOverlay(GuiGraphicsExtractor g, float partialTick) {
		if (!isEnabled() || (!box2d.get() && !skeleton.get() && !tracers.get())) {
			return;
		}
		int guiWidth = g.guiWidth();
		int guiHeight = g.guiHeight();

		for (Target target : cached) {
			AbstractClientPlayer player = target.player;
			if (player.isRemoved()) {
				continue; // logged off since the cache tick
			}
			Vec3 base = player.getPosition(partialTick);
			float halfWidth = player.getBbWidth() / 2.0f + 0.1f;
			float height = player.getBbHeight() + 0.1f;

			double minX = Double.MAX_VALUE;
			double minY = Double.MAX_VALUE;
			double maxX = -Double.MAX_VALUE;
			double maxY = -Double.MAX_VALUE;
			boolean visible = true;

			// A player's hitbox is square in plan view, so its screen-space extent is widest
			// across the diagonal — a full 41% wider viewed from a corner than face-on. Boxing
			// the eight projected corners inherits that, and the box visibly fattens and thins
			// as you or they turn, which reads as the overlay being unstable rather than as
			// geometry being honest.
			//
			// Stable width projects a camera-facing billboard instead: two verticals offset
			// along the horizontal perpendicular to the line of sight. That is the same width
			// from every angle, which is what a screen-space marker should be.
			double offsetX;
			double offsetZ;
			int corners;
			if (stableWidth.get()) {
				Vec3 camera = mc().gameRenderer.mainCamera().position();
				double dx = base.x - camera.x;
				double dz = base.z - camera.z;
				double length = Math.sqrt(dx * dx + dz * dz);
				if (length < 1.0e-4) {
					continue; // standing inside them; there is no meaningful perpendicular
				}
				offsetX = -dz / length * halfWidth;
				offsetZ = dx / length * halfWidth;
				corners = 4;
			} else {
				offsetX = halfWidth;
				offsetZ = halfWidth;
				corners = 8;
			}

			for (int i = 0; i < corners && visible; i++) {
				double cx = base.x + ((i & 1) == 0 ? -offsetX : offsetX);
				double cy = base.y + ((i & 2) == 0 ? 0 : height);
				// The billboard's two verticals move in X and Z together, so the sign that
				// picks a side is the same one; the axis-aligned box needs its own third bit.
				double cz = base.z + (corners == 4
						? ((i & 1) == 0 ? -offsetZ : offsetZ)
						: ((i & 4) == 0 ? -offsetZ : offsetZ));
				if (!Render3D.worldToScreen(cx, cy, cz, guiWidth, guiHeight, proj)) {
					visible = false;
				} else {
					minX = Math.min(minX, proj[0]);
					minY = Math.min(minY, proj[1]);
					maxX = Math.max(maxX, proj[0]);
					maxY = Math.max(maxY, proj[1]);
				}
			}
			if (!visible || maxX < 0 || maxY < 0 || minX > guiWidth || minY > guiHeight) {
				continue;
			}

			int x = (int) Math.round(minX);
			int y = (int) Math.round(minY);
			int w = Math.max((int) Math.round(maxX - minX), 2);
			int h = Math.max((int) Math.round(maxY - minY), 2);
			int targetBoxColor = colorFor(player, boxColor.get());

			if (tracers.get()) {
				Render2D.line(g, guiWidth / 2.0f, guiHeight, x + w / 2.0f, y + h, 1,
						colorFor(player, tracerColor.get()));
			}
			if (skeleton.get()) {
				drawSkeleton(g, player, base, partialTick, guiWidth, guiHeight,
						colorFor(player, skeletonColor.get()));
			}
			if (box2d.get()) {
				drawBox(g, x, y, w, h, targetBoxColor);
			}
			if (healthBar.get()) {
				float fraction = MathUtil.clamp(player.getHealth() / player.getMaxHealth(), 0.0f, 1.0f);
				int barHeight = (int) (h * fraction);
				Render2D.rect(g, x - 4, y - 1, 2, h + 2, 0xC0101010);
				Render2D.rect(g, x - 4, y + h + 1 - barHeight, 2, barHeight,
						ColorUtil.lerp(0xFFFF4040, 0xFF40FF60, fraction));
			}
			if (armorBar.get()) {
				float fraction = MathUtil.clamp(player.getArmorValue() / 20.0f, 0.0f, 1.0f);
				if (fraction > 0) {
					int barHeight = (int) (h * fraction);
					Render2D.rect(g, x + w + 2, y - 1, 2, h + 2, 0xC0101010);
					Render2D.rect(g, x + w + 2, y + h + 1 - barHeight, 2, barHeight, 0xFF6F9FFF);
				}
			}
			if (names.get()) {
				Render2D.text(g, target.name, x + w / 2 - target.nameWidth / 2, y - 11,
						colorFor(player, 0xFFF2F2F2));
			}
			if (distance.get()) {
				String text = (int) player.distanceTo(mc().player) + "m";
				Render2D.text(g, text, x + w / 2 - Render2D.width(text) / 2, y + h + 3, 0xFFB8B8C0);
			}
		}
	}

	private void drawBox(GuiGraphicsExtractor g, int x, int y, int w, int h, int color) {
		if (boxStyle.is("Full")) {
			if (boxShadow.get()) {
				g.outline(x - 1, y - 1, w + 2, h + 2, 0xC0000000);
				g.outline(x + 1, y + 1, w - 2, h - 2, 0xC0000000);
			}
			g.outline(x, y, w, h, color);
		} else {
			int len = Math.max(Math.min(w, h) / 4, 3);
			if (boxShadow.get()) {
				drawCorners(g, x - 1, y - 1, w + 2, h + 2, len, 3, 0xC0000000);
			}
			drawCorners(g, x, y, w, h, len, 1, color);
		}
	}

	private static void drawCorners(GuiGraphicsExtractor g, int x, int y, int w, int h, int len, int thickness, int color) {
		// top left
		Render2D.rect(g, x, y, len, thickness, color);
		Render2D.rect(g, x, y, thickness, len, color);
		// top right
		Render2D.rect(g, x + w - len, y, len, thickness, color);
		Render2D.rect(g, x + w - thickness, y, thickness, len, color);
		// bottom left
		Render2D.rect(g, x, y + h - thickness, len, thickness, color);
		Render2D.rect(g, x, y + h - len, thickness, len, color);
		// bottom right
		Render2D.rect(g, x + w - len, y + h - thickness, len, thickness, color);
		Render2D.rect(g, x + w - thickness, y + h - len, thickness, len, color);
	}

	private void drawSkeleton(GuiGraphicsExtractor g, Player player, Vec3 base, float partialTick, int guiWidth,
			int guiHeight, int color) {
		float bodyYaw = (float) Math.toRadians(Mth.lerp(partialTick, player.yBodyRotO, player.yBodyRot));
		Vec3 forward = new Vec3(-Math.sin(bodyYaw), 0, Math.cos(bodyYaw));
		Vec3 right = new Vec3(Math.cos(bodyYaw), 0, Math.sin(bodyYaw));

		float h = player.getBbHeight();
		double swing = Math.cos(player.walkAnimation.position(partialTick) * 0.6662)
				* 0.9 * player.walkAnimation.speed(partialTick);

		Vec3 hipCenter = base.add(0, h * 0.45, 0);
		Vec3 neck = base.add(0, h * 0.78, 0);
		Vec3 headTop = base.add(0, h * 0.94, 0);
		Vec3 shoulderL = neck.subtract(right.scale(h * 0.17));
		Vec3 shoulderR = neck.add(right.scale(h * 0.17));
		Vec3 handL = shoulderL.add(forward.scale(Math.sin(-swing) * h * 0.2)).add(0, -h * 0.3, 0);
		Vec3 handR = shoulderR.add(forward.scale(Math.sin(swing) * h * 0.2)).add(0, -h * 0.3, 0);
		Vec3 hipL = hipCenter.subtract(right.scale(h * 0.09));
		Vec3 hipR = hipCenter.add(right.scale(h * 0.09));
		Vec3 footL = base.subtract(right.scale(h * 0.09)).add(forward.scale(Math.sin(swing) * h * 0.22));
		Vec3 footR = base.add(right.scale(h * 0.09)).add(forward.scale(Math.sin(-swing) * h * 0.22));

		boneLine(g, headTop, neck, color, guiWidth, guiHeight);
		boneLine(g, neck, hipCenter, color, guiWidth, guiHeight);
		boneLine(g, shoulderL, shoulderR, color, guiWidth, guiHeight);
		boneLine(g, shoulderL, handL, color, guiWidth, guiHeight);
		boneLine(g, shoulderR, handR, color, guiWidth, guiHeight);
		boneLine(g, hipL, hipR, color, guiWidth, guiHeight);
		boneLine(g, hipL, footL, color, guiWidth, guiHeight);
		boneLine(g, hipR, footR, color, guiWidth, guiHeight);
	}

	private int colorFor(Player player, int ordinary) {
		return friendColors.get() && FriendManager.isFriend(player.getUUID()) ? friendColor.get() : ordinary;
	}

	private static void boneLine(GuiGraphicsExtractor g, Vec3 from, Vec3 to, int color, int guiWidth, int guiHeight) {
		Vec3 a = Render3D.worldToScreen(from, guiWidth, guiHeight);
		Vec3 b = Render3D.worldToScreen(to, guiWidth, guiHeight);
		if (a != null && b != null) {
			Render2D.line(g, (float) a.x, (float) a.y, (float) b.x, (float) b.y, 1, color);
		}
	}
}
