package unlucky.utility.test.module;

import java.util.List;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.BlockHitResult;
import unlucky.utility.client.UnluckyClient;
import unlucky.utility.client.module.Module;
import unlucky.utility.client.module.modules.misc.ChatWaypoints;
import unlucky.utility.client.module.modules.render.ContainerMemory;
import unlucky.utility.client.module.modules.render.MiningInfo;
import unlucky.utility.client.util.ChestDatabase;
import unlucky.utility.client.util.waypoints.NavigationPin;

public final class ExplorerTest implements ModuleTest {
	@Override public List<Class<? extends Module>> covers() {
		return List.of(ChatWaypoints.class, ContainerMemory.class, MiningInfo.class);
	}

	@Override public void run(ClientGameTestContext context, TestServerContext server) {
		var modules = UnluckyClient.INSTANCE.modules;
		var chat = modules.get(ChatWaypoints.class);
		var memory = modules.get(ContainerMemory.class);
		var mining = modules.get(MiningInfo.class);
		boolean beforeChat = chat.isEnabled(), beforeMemory = memory.isEnabled(), beforeMining = mining.isEnabled();
		String home = context.computeOnClient(mc -> mc.player.getX() + " " + mc.player.getY() + " "
				+ mc.player.getZ() + " " + mc.player.getYRot() + " " + mc.player.getXRot());
		var pos = context.computeOnClient(mc -> mc.player.blockPosition().offset(18, 8, 0));
		String at = pos.getX() + " " + pos.getY() + " " + pos.getZ();
		try {
			context.runOnClient(mc -> {
				chat.setEnabledSilently(true);
				memory.setEnabledSilently(true);
				mining.setEnabledSilently(true);
				var message = chat.decorate(Component.literal("Meet at X: -120, Y: 64, Z: 301"));
				if (message.getSiblings().size() != 2 || !chat.click(message.getSiblings().getLast().getStyle())
						|| !NavigationPin.current().pos.equals(new net.minecraft.core.BlockPos(-120, 64, 301)))
					throw new AssertionError("Chat waypoint");
				NavigationPin.clear();
			});
			server.runCommand("setblock " + at + " barrel");
			server.runCommand("item replace block " + at + " container.3 with diamond 17");
			server.runCommand("tp @p " + (pos.getX() + .5) + " " + (pos.getY() + 2) + " " + (pos.getZ() + .5) + " 0 90");
			context.waitTicks(10);
			context.takeScreenshot("mining-info");
			context.runOnClient(mc -> {
				if (!(mc.hitResult instanceof BlockHitResult hit) || !hit.getBlockPos().equals(pos))
					throw new AssertionError("Barrel not under crosshair");
				mc.gameMode.useItemOn(mc.player, InteractionHand.MAIN_HAND, hit);
			});
			context.waitFor(mc -> ChestDatabase.at(pos) != null && ChestDatabase.at(pos).items().stream()
					.anyMatch(item -> item.slot() == 3 && item.count() == 17), 80);
			context.runOnClient(mc -> mc.player.closeContainer());
			context.waitTicks(5);
			context.takeScreenshot("container-memory");
		} finally {
			context.runOnClient(mc -> {
				NavigationPin.clear();
				ChestDatabase.remove(pos);
				memory.setEnabledSilently(beforeMemory);
				mining.setEnabledSilently(beforeMining);
				chat.setEnabledSilently(beforeChat);
			});
			server.runCommand("setblock " + at + " air");
			server.runCommand("tp @p " + home);
			context.waitTicks(5);
		}
	}
}
