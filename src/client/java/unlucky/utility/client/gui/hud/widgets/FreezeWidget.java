package unlucky.utility.client.gui.hud.widgets;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import unlucky.utility.client.gui.hud.HudManager;
import unlucky.utility.client.gui.hud.HudWidget;
import unlucky.utility.client.settings.BooleanSetting;
import unlucky.utility.client.ui.Theme;
import unlucky.utility.client.util.FreezeUtil;
import unlucky.utility.client.util.Render2D;

/**
 * How frozen you are: the 26.4 Freezing effect's time left, and the frost meter itself.
 *
 * <p>The meter is vanilla's {@code ticksFrozen}, which is synced to the client. It climbs
 * while you stand in powder snow or have Freezing, and once it is full you take damage
 * every two seconds: 1, or 1.5 while the effect is on. One leather piece anywhere on you
 * stops all of it, so the widget says so instead of showing a meter that cannot fill.
 */
public class FreezeWidget extends HudWidget {
	private static final int BAR_WIDTH = 64;
	private static final int FROST = 0xFF8FD8FF;
	private static final int DANGER = 0xFFFF5555;

	public final BooleanSetting enabled = add(new BooleanSetting("Freeze", "Freezing timer and frost meter", false));
	public final BooleanSetting bg = add(new BooleanSetting("Freeze bg", "Backing behind the freeze widget", true));
	public final BooleanSetting alwaysShow = add(new BooleanSetting("Freeze always",
			"Show even when you are not freezing", false));

	public FreezeWidget() {
		super("Freeze");
	}

	@Override
	public boolean isVisible() {
		return enabled.get();
	}

	@Override
	protected void applyDefaultPosition() {
		setFractions(0.5, 0.78);
	}

	@Override
	protected void draw(GuiGraphicsExtractor g, boolean editing) {
		LocalPlayer player = Minecraft.getInstance().player;
		boolean preview = editing && (player == null || HudManager.isPreviewData());

		int effectTicks;
		boolean infinite;
		float frost;
		boolean immune;
		if (preview) {
			effectTicks = 20 * 3;
			infinite = false;
			frost = 0.65f;
			immune = false;
		} else {
			if (player == null) {
				setSize(0, 0);
				return;
			}
			MobEffectInstance effect = player.getEffect(MobEffects.FREEZING);
			effectTicks = effect == null ? 0 : effect.getDuration();
			infinite = effect != null && effect.isInfiniteDuration();
			frost = FreezeUtil.frostFraction(player);
			immune = FreezeUtil.immune(player);
		}
		boolean active = effectTicks > 0 || infinite || frost > 0.0f;
		if (!active && !alwaysShow.get() && !editing) {
			setSize(0, 0);
			return;
		}

		String head;
		if (immune) {
			head = "Freeze immune (leather)";
		} else if (infinite) {
			head = "Freezing ∞";
		} else if (effectTicks > 0) {
			head = "Freezing " + FreezeUtil.clock(effectTicks);
		} else {
			head = frost >= 1.0f ? "Frozen" : "Frost";
		}
		int textWidth = Render2D.width(head);
		int width = Math.max(textWidth, BAR_WIDTH) + 10;
		int rowHeight = styledLineHeight(9);
		boolean bar = !immune;
		int height = rowHeight + (bar ? 6 : 0) + 4;
		setSize(width, height);
		Render2D.hudPanel(g, getX(), getY(), width, height, bg.get());

		int headColor = immune ? Theme.text : frost >= 1.0f ? DANGER : FROST;
		Render2D.text(g, head, alignedX(textWidth, 5), getY() + 3, headColor);
		if (bar) {
			int barX = getX() + 5;
			int barY = getY() + 3 + rowHeight;
			int barW = width - 10;
			Render2D.rect(g, barX, barY, barW, 3, 0x60000000);
			Render2D.rect(g, barX, barY, Math.round(barW * Math.min(1.0f, frost)), 3,
					frost >= 1.0f ? DANGER : FROST);
		}
	}
}
