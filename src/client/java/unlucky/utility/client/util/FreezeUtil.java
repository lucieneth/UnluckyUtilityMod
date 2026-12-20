package unlucky.utility.client.util;

import net.minecraft.tags.ItemTags;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.EquipmentSlotGroup;
import net.minecraft.world.entity.LivingEntity;

/** The freezing rules 26.4 uses, read from the client's synced copy of an entity. */
public final class FreezeUtil {
	private FreezeUtil() {
	}

	/** One piece from {@code #freeze_immune_wearables} in any armour slot is enough. */
	public static boolean immune(LivingEntity entity) {
		for (EquipmentSlot slot : EquipmentSlotGroup.ARMOR) {
			if (entity.getItemBySlot(slot).is(ItemTags.FREEZE_IMMUNE_WEARABLES)) {
				return true;
			}
		}
		return false;
	}

	/** The frost meter, 0 to 1; full means freeze damage every two seconds. */
	public static float frostFraction(LivingEntity entity) {
		int required = Math.max(1, entity.getTicksRequiredToFreeze());
		return Math.min(1.0f, entity.getTicksFrozen() / (float) required);
	}

	/** Anything that is filling the meter right now. */
	public static boolean freezing(LivingEntity entity) {
		return entity.hasEffect(MobEffects.FREEZING) || entity.isInPowderSnow || entity.getTicksFrozen() > 0;
	}

	public static String clock(int ticks) {
		int seconds = Math.max(0, ticks) / 20;
		return seconds / 60 + ":" + String.format("%02d", seconds % 60);
	}
}
