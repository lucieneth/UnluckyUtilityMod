package unlucky.utility.client.mixin;

import java.util.UUID;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.friends.AbstractFriendsEntryContainerWidget;
import net.minecraft.client.gui.screens.friends.FriendEntry;
import net.minecraft.client.gui.screens.social.PlayerEntry;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import unlucky.utility.client.UnluckyClient;
import unlucky.utility.client.util.FriendManager;

/**
 * Our friends on 26.4's Other Players screen (P). The rows there are {@link PlayerEntry}s, a
 * subclass of the new vanilla friends list's {@link FriendEntry}: a friend's row gets our
 * friend colour around the face and a "• Friend" tag after the name, and middle-clicking a
 * row adds or removes that player, the same gesture Friends uses on a player in the world.
 * Rows on vanilla's own Friends screen are left alone; those are Mojang friends, not ours.
 */
@Mixin(FriendEntry.class)
public abstract class FriendEntryMixin extends AbstractFriendsEntryContainerWidget {
	private FriendEntryMixin(Minecraft minecraft, int width, UUID playerId, String playerName) {
		super(minecraft, width, playerId, playerName);
	}

	@Inject(method = "extractWidgetRenderState", at = @At("TAIL"))
	private void unlucky$markFriend(GuiGraphicsExtractor graphics, CallbackInfo ci) {
		if (!((Object) this instanceof PlayerEntry) || !FriendManager.isFriend(playerId)) {
			return;
		}
		int x = playerFaceWidget.getX();
		int y = playerFaceWidget.getY();
		graphics.outline(x, y, 26, 26, FriendManager.COLOR);
		int nameEnd = nameWidget.getX() + Math.min(minecraft.font.width(playerName), nameWidget.getWidth());
		graphics.text(minecraft.font, FriendManager.DOT + " Friend", nameEnd + 4, nameWidget.getY(),
				FriendManager.COLOR);
	}

	@Inject(method = "mouseClicked", at = @At("HEAD"), cancellable = true)
	private void unlucky$middleClickFriend(MouseButtonEvent event, boolean doubleClick,
			CallbackInfoReturnable<Boolean> cir) {
		if (!event.isMiddleMouse() || !((Object) this instanceof PlayerEntry)
				|| playerId.equals(minecraft.getUser().getProfileId())) {
			return;
		}
		boolean added = FriendManager.toggle(playerId, playerName);
		UnluckyClient.INSTANCE.notifications.add("Friends", playerName + (added ? " added" : " removed"),
				new ItemStack(added ? Items.PLAYER_HEAD : Items.SKELETON_SKULL));
		cir.setReturnValue(true);
	}
}
