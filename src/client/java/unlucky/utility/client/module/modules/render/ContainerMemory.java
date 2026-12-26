package unlucky.utility.client.module.modules.render;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import unlucky.utility.client.UnluckyClient;
import unlucky.utility.client.module.Category;
import unlucky.utility.client.module.Module;
import unlucky.utility.client.module.ServerVisibility;
import unlucky.utility.client.module.modules.world.ChestManager;
import unlucky.utility.client.settings.BooleanSetting;
import unlucky.utility.client.ui.Theme;
import unlucky.utility.client.util.ChestDatabase;
import unlucky.utility.client.util.Render2D;

public final class ContainerMemory extends Module {
	public final BooleanSetting sneak = add(new BooleanSetting("Sneak only", "Only preview while sneaking", false));
	private ChestDatabase.Entry shown;
	private ItemStack[] slots;

	public ContainerMemory() {
		super("ContainerMemory", "Remember opened chests, barrels and shulkers. Aim to see their last contents",
				Category.RENDER, ServerVisibility.CLIENT_ONLY);
	}

	@Override public void onTick() {
		UnluckyClient.INSTANCE.modules.get(ChestManager.class).passiveTick();
		if (mc().player == null || mc().level == null || sneak.get() && !mc().player.isShiftKeyDown()
				|| !(mc().hitResult instanceof BlockHitResult hit) || hit.getType() != HitResult.Type.BLOCK) {
			shown = null;
			return;
		}
		var entry = ChestDatabase.at(hit.getBlockPos());
		if (entry != null && (!entry.block().equals(ChestDatabase.blockId(mc().level.getBlockState(hit.getBlockPos())))
				|| !java.util.Objects.equals(entry.other(), ChestDatabase.partner(mc().level, entry.pos())))) entry = null;
		if (entry == shown) return;
		shown = entry;
		if (shown == null) return;
		slots = new ItemStack[shown.isDouble() ? 54 : 27];
		for (var stored : shown.items()) {
			var item = ChestDatabase.item(stored.id());
			if (item != null && stored.slot() >= 0 && stored.slot() < slots.length)
				slots[stored.slot()] = new ItemStack(item, stored.count());
		}
	}

	@Override protected void onDisable() {
		shown = null;
		ChestDatabase.flush();
	}

	public boolean render(GuiGraphicsExtractor g) {
		if (!isEnabled() || shown == null) return false;
		int w = 170, h = slots.length / 9 * 18 + 20;
		int x = Math.min(g.guiWidth() - w - 3, g.guiWidth() / 2 + 22), y = (g.guiHeight() - h) / 2;
		Render2D.rect(g, x, y, w, h, 0xED101015);
		Render2D.rect(g, x, y, w, 1, Theme.accent1);
		long age = Math.max(0, System.currentTimeMillis() - shown.scanned()) / 1000;
		String when = age < 60 ? age + "s" : age < 3600 ? age / 60 + "m" : age / 3600 + "h";
		Render2D.text(g, "Last seen " + when + " ago", x + 5, y + 5, Theme.text);
		for (int i = 0; i < slots.length; i++) {
			int sx = x + 5 + i % 9 * 18, sy = y + 16 + i / 9 * 18;
			Render2D.rect(g, sx, sy, 16, 16, 0xFF26262B);
			if (slots[i] == null) continue;
			g.item(slots[i], sx, sy);
			g.itemDecorations(Render2D.font(), slots[i], sx, sy);
		}
		return true;
	}
}
