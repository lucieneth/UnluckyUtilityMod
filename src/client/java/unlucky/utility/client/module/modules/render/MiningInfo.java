package unlucky.utility.client.module.modules.render;

import java.util.ArrayList;
import java.util.Map;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import unlucky.utility.client.module.Category;
import unlucky.utility.client.module.Module;
import unlucky.utility.client.module.ServerVisibility;
import unlucky.utility.client.settings.BooleanSetting;
import unlucky.utility.client.ui.Theme;
import unlucky.utility.client.util.GhostFeedback;
import unlucky.utility.client.util.MiningTracker;

public final class MiningInfo extends Module {
	public final BooleanSetting drops = add(new BooleanSetting("Common drops", "Show the usual yield for known blocks", true));
	public final BooleanSetting miningOnly = add(new BooleanSetting("While mining", "Hide until you start breaking a block", false));
	private final GhostFeedback panel = new GhostFeedback();
	private static final Map<String, Item> YIELDS = Map.ofEntries(
			Map.entry("stone", Items.COBBLESTONE), Map.entry("deepslate", Items.COBBLED_DEEPSLATE),
			Map.entry("grass_block", Items.DIRT), Map.entry("coal_ore", Items.COAL),
			Map.entry("diamond_ore", Items.DIAMOND), Map.entry("emerald_ore", Items.EMERALD),
			Map.entry("redstone_ore", Items.REDSTONE), Map.entry("lapis_ore", Items.LAPIS_LAZULI),
			Map.entry("copper_ore", Items.RAW_COPPER), Map.entry("iron_ore", Items.RAW_IRON),
			Map.entry("gold_ore", Items.RAW_GOLD), Map.entry("nether_gold_ore", Items.GOLD_NUGGET),
			Map.entry("nether_quartz_ore", Items.QUARTZ), Map.entry("ender_chest", Items.OBSIDIAN),
			Map.entry("obsidian", Items.OBSIDIAN), Map.entry("ancient_debris", Items.ANCIENT_DEBRIS),
			Map.entry("sand", Items.SAND), Map.entry("dirt", Items.DIRT), Map.entry("cobblestone", Items.COBBLESTONE));

	public MiningInfo() {
		super("MiningInfo", "Break time, tool suitability and common drops beside the crosshair", Category.RENDER, ServerVisibility.CLIENT_ONLY);
	}

	@Override public void onTick() {
		panel.clear();
		var player = mc().player;
		if (player == null || mc().level == null || player.isSpectator()
				|| !(mc().hitResult instanceof BlockHitResult hit) || hit.getType() != HitResult.Type.BLOCK) return;
		var pos = hit.getBlockPos();
		boolean active = MiningTracker.isBreaking() && pos.equals(MiningTracker.target());
		if (miningOnly.get() && !active) return;
		BlockState state = mc().level.getBlockState(pos);
		if (state.isAir()) return;
		float rate = MiningTracker.tickProgress(player, mc().level, pos);
		int ticks = active ? MiningTracker.remainingTicks() : rate <= 0 ? -1 : (int)Math.ceil(1 / rate);
		boolean correct = player.hasCorrectToolForDrops(state);
		var rows = new ArrayList<String>();
		if (player.getAbilities().instabuild) rows.add("Creative  /  No drops");
		else if (ticks < 0) rows.add(state.getDestroySpeed(mc().level, pos) < 0 ? "Unbreakable" : "No progress");
		else {
			rows.add((ticks <= 1 ? "Instant" : ticks / 20.0 + " s") + (correct ? "  /  Harvestable" : "  /  Wrong tool"));
			if (correct && drops.get()) {
				var key = BuiltInRegistries.BLOCK.getKey(state.getBlock());
				String path = key.getPath();
				Item yield = YIELDS.get(path.startsWith("deepslate_") ? path.substring(10) : path);
				if (yield != null && key.getNamespace().equals("minecraft")) {
					boolean silk = player.getMainHandItem().getEnchantments().entrySet().stream().anyMatch(e ->
							e.getKey().unwrapKey().map(k -> k.identifier().getPath().equals("silk_touch")).orElse(false));
					rows.add("Drop  " + (silk ? state.getBlock().asItem() : yield).getDefaultInstance().getHoverName().getString());
				}
			}
		}
		panel.show(state.getBlock().getName().getString(), correct ? Theme.accent1 : 0xFFFF8764, rows);
	}

	public void render(GuiGraphicsExtractor g) {
		if (isEnabled()) panel.render(g);
	}
}
