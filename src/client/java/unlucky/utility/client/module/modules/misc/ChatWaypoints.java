package unlucky.utility.client.module.modules.misc;

import java.util.ArrayDeque;
import java.util.Optional;
import java.util.regex.Pattern;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.Style;
import unlucky.utility.client.module.Category;
import unlucky.utility.client.module.Module;
import unlucky.utility.client.module.ServerVisibility;
import unlucky.utility.client.ui.Theme;
import unlucky.utility.client.util.waypoints.NavigationPin;
import unlucky.utility.client.util.waypoints.WaypointManager;

public final class ChatWaypoints extends Module {
	private static final String SEP = "(?:\\s*[,;]\\s*|\\s+)";
	private static final Pattern COORDS = Pattern.compile("(?i)(?<![\\w.:/-])(?:x\\s*[:=]?\\s*)?(-?\\d{1,8})"
			+ SEP + "(?:(?:y\\s*[:=]?\\s*)?(-?\\d{1,4})" + SEP + ")?(?:z\\s*[:=]?\\s*)?(-?\\d{1,8})(?![\\w.:/])");
	private record Link(ClickEvent event, String dimension, int x, Integer y, int z) {}
	private final ArrayDeque<Link> links = new ArrayDeque<>();

	public ChatWaypoints() {
		super("ChatWaypoints", "Click coordinates in chat to follow a temporary waypoint", Category.MISC, ServerVisibility.CLIENT_ONLY);
	}

	public Component decorate(Component line) {
		if (!isEnabled() || mc().level == null || !COORDS.matcher(line.getString()).find()) return line;
		var out = Component.empty();
		line.visitUnbounded((style, text) -> {
			var matcher = COORDS.matcher(text);
			int last = 0;
			while (style.getClickEvent() == null && matcher.find()) {
				int x = Integer.parseInt(matcher.group(1)), z = Integer.parseInt(matcher.group(3));
				Integer y = matcher.group(2) == null ? null : Integer.valueOf(matcher.group(2));
				if (Math.abs(x) > 29999984 || Math.abs(z) > 29999984 || y != null && (y < -2048 || y > 2048)) continue;
				if (last < matcher.start()) out.append(Component.literal(text.substring(last, matcher.start())).setStyle(style));
				var event = new ClickEvent.CopyToClipboard(matcher.group());
				if (links.size() >= 512) links.removeFirst();
				links.addLast(new Link(event, WaypointManager.currentDimension(), x, y, z));
				out.append(Component.literal(matcher.group()).setStyle(style.withColor(Theme.accent1 & 0xFFFFFF)
						.withUnderlined(true).withClickEvent(event)
						.withHoverEvent(new HoverEvent.ShowText(Component.literal("Track waypoint")))));
				last = matcher.end();
			}
			if (last < text.length()) out.append(Component.literal(text.substring(last)).setStyle(style));
			return Optional.empty();
		}, Style.EMPTY);
		return out;
	}

	/** Only consume the exact events we attached. No commands or server callbacks. */
	public boolean click(Style style) {
		if (!isEnabled() || style == null || style.getClickEvent() == null) return false;
		for (Link link : links) {
			if (link.event == style.getClickEvent()) {
				NavigationPin.set("Chat", link.dimension, link.x, link.y, link.z);
				mc().gui.setScreen(null);
				return true;
			}
		}
		return false;
	}

	@Override protected void onDisable() { links.clear(); }
	@Override public void onTick() { if (mc().level == null) links.clear(); }
}
