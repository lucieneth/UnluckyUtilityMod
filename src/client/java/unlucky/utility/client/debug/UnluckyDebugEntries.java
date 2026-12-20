package unlucky.utility.client.debug;

import net.minecraft.client.Minecraft;
import net.minecraft.client.core.registries.BuiltInClientRegistries;
import net.minecraft.client.gui.components.debug.DebugColumn;
import net.minecraft.client.gui.components.debug.DebugGroup;
import net.minecraft.client.gui.components.debug.DebugScreenEntry;
import net.minecraft.core.Registry;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.phys.Vec3;
import unlucky.utility.client.UnluckyClient;
import unlucky.utility.client.UnluckyClientMod;
import unlucky.utility.client.module.Module;
import unlucky.utility.client.module.modules.world.CaveFinder;
import unlucky.utility.client.util.FreezeUtil;
import unlucky.utility.client.util.ServerStats;

/**
 * Our lines on the F3 screen, in 26.4's titled debug groups.
 *
 * <p>Each one is a real {@link DebugScreenEntry}, so it shows up by its id ({@code unlucky:…})
 * in vanilla's Debug Options screen and is switched on there like any vanilla entry. They are
 * registered from client init: Fabric keeps the client registries open until every client
 * entrypoint has run.
 */
public final class UnluckyDebugEntries {
	private static final DebugGroup CLIENT = DebugGroup.Builder.titled("Unlucky")
			.withAccentColor(0xB05CFF).withPreferredColumn(DebugColumn.Side.RIGHT).build();
	private static final DebugGroup FREEZING = DebugGroup.Builder.titled("Freezing")
			.withAccentColor(0x8FD8FF).withPreferredColumn(DebugColumn.Side.LEFT).build();
	private static final DebugGroup CAVES = DebugGroup.Builder.titled("Cave Finder")
			.withAccentColor(0x78DCFF).build();

	private UnluckyDebugEntries() {
	}

	public static void register() {
		entry("client", (displayer, level, clientChunk, serverChunk) -> {
			var modules = UnluckyClient.INSTANCE.modules.all();
			long on = modules.stream().filter(Module::isEnabled).count();
			displayer.addFactToGroup(CLIENT, "Modules", fact -> fact.value(on + "/" + modules.size()));
			displayer.addFactToGroup(CLIENT, "Server TPS",
					fact -> fact.value(String.format("%.1f", ServerStats.tps)));
		});
		entry("freezing", (displayer, level, clientChunk, serverChunk) -> {
			var player = Minecraft.getInstance().player;
			if (player == null) {
				return;
			}
			displayer.addFactToGroup(FREEZING, "Frost", fact -> fact.value(player.getTicksFrozen() + "/"
					+ player.getTicksRequiredToFreeze()
					+ String.format(" (%d%%)", Math.round(FreezeUtil.frostFraction(player) * 100))));
			MobEffectInstance effect = player.getEffect(MobEffects.FREEZING);
			displayer.addFactToGroup(FREEZING, "Effect", fact -> fact.value(effect == null ? "none"
					: effect.isInfiniteDuration() ? "infinite" : FreezeUtil.clock(effect.getDuration())));
			displayer.addFactToGroup(FREEZING, "Immune", fact -> fact.value(FreezeUtil.immune(player)
					? "yes (leather)" : player.canFreeze() ? "no" : "yes"));
		});
		entry("cave_finder", (displayer, level, clientChunk, serverChunk) -> {
			CaveFinder finder = UnluckyClient.INSTANCE.modules.get(CaveFinder.class);
			var player = Minecraft.getInstance().player;
			if (!finder.isEnabled() || player == null) {
				return;
			}
			displayer.addFactToGroup(CAVES, "Looking for", fact -> fact.value(finder.cave.get()));
			displayer.addFactToGroup(CAVES, "Chunks found", fact -> fact.value(finder.findCount()));
			Vec3 nearest = finder.nearestCentre();
			displayer.addFactToGroup(CAVES, "Nearest", fact -> fact.value(nearest == null ? "none"
					: (int) nearest.x + " " + (int) nearest.y + " " + (int) nearest.z + " ("
							+ Math.round(player.position().distanceTo(nearest)) + "m)"));
		});
	}

	private static void entry(String path, DebugScreenEntry entry) {
		Registry.register(BuiltInClientRegistries.DEBUG_SCREEN_ENTRY, UnluckyClientMod.id(path), entry);
	}
}
