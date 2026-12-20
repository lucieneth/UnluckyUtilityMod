package unlucky.utility.client.mixin;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.inventory.SlotWidget;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import unlucky.utility.client.UnluckyClient;
import unlucky.utility.client.module.modules.render.ItemHighlight;
import unlucky.utility.client.module.modules.world.ChestManager;

/**
 * ItemHighlight and ChestManager's found-item tint. 26.4 made every container slot a
 * {@link SlotWidget} and removed {@code AbstractContainerScreen.extractSlot}, so the hook
 * moved here: one widget per slot, in every menu, the creative tabs included. HEAD, so the
 * fill lands under the item rather than over it. The widget is 18x18 with a 1px border; the
 * item sits at +1, which is the 16x16 square filled.
 */
@Mixin(SlotWidget.class)
public abstract class SlotWidgetMixin {
	@Inject(method = "extractWidgetRenderState", at = @At("HEAD"))
	private void unlucky$itemHighlight(GuiGraphicsExtractor graphics, CallbackInfo ci) {
		SlotWidget self = (SlotWidget) (Object) this;
		if (!self.slot().isActive()) {
			return;
		}
		ItemStack stack = self.slot().getItem();
		int x = self.getX() + 1;
		int y = self.getY() + 1;
		int color = UnluckyClient.INSTANCE.modules.get(ItemHighlight.class).highlight(stack);
		if (color != 0) {
			graphics.fill(x, y, x + 16, y + 16, color);
		}
		int found = ChestManager.slotColor(stack);
		if (found != 0) {
			graphics.fill(x, y, x + 16, y + 16, found);
		}
	}
}
